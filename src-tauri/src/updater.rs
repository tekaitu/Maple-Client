//! Launcher updates: asks GitHub for the newest official Maple Client release
//! and reports whether it is newer than the running build.
//!
//! Only release *checking* lives here. Installing an update needs a signed
//! release (a private signing key in CI and the matching public key in the app),
//! and this build has no key, so the interface says so plainly instead of
//! downloading and running an unverified file. Everything here is limited to
//! HTTPS on GitHub's own hosts, and a version is only offered when it is newer,
//! so a stale or hostile answer cannot trigger a downgrade.

use crate::maple_core::{self, CoreCacheManifest};
use reqwest::Url;
use serde::{Deserialize, Serialize};
use std::io::Read;
use std::path::Path;
use std::time::Duration;

/// Official releases only: Maple Client CDN/API first, plus GitHub public release endpoints.
const MAPLE_LAUNCHER_FEED: Option<&str> = option_env!("MAPLE_RELEASE_FEED_URL");
const MAPLE_CORE_MANIFEST: Option<&str> = option_env!("MAPLE_CORE_MANIFEST_URL");
const API_URL: &str = "https://api.github.com/repos/tekaitu/Maple-Client/releases/latest";
const ALLOWED_HOSTS: &[&str] = &[
    "mapleclient.net",
    "cdn.mapleclient.net",
    "api.mapleclient.net",
    "api.github.com",
    "github.com",
    "objects.githubusercontent.com",
    "release-assets.githubusercontent.com",
];
const MAX_BODY_BYTES: u64 = 512 * 1024;
/// The project's own paths on GitHub. The repository was renamed from
/// `Cirrus-Client` to `Maple-Client`, and GitHub redirects the old name, so both
/// are accepted; anything else on the same host is not a project page.
const PROJECT_PATHS: &[&str] = &["/tekaitu/maple-client", "/tekaitu/cirrus-client"];

#[derive(Serialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct UpdateCheck {
    pub current: String,
    pub latest: String,
    pub available: bool,
    /// The release notes, trimmed for the notification.
    pub notes: String,
    /// The official release page (also the changelog).
    pub page_url: Option<String>,
    /// A Windows installer asset, when the release has one.
    pub download_url: Option<String>,
    pub published_at: Option<String>,
    /// Why downloading can or cannot happen in this build.
    pub install_ready: bool,
    pub install_message: String,
}

#[derive(Deserialize, Debug, Clone)]
#[serde(rename_all = "camelCase")]
pub struct CoreManifestTarget {
    pub version: String,
    pub url: String,
    pub sha256: String,
    pub min_fabric_loader: Option<String>,
    #[serde(default)]
    pub file_name: Option<String>,
}

#[derive(Deserialize, Debug, Clone)]
#[serde(rename_all = "camelCase")]
pub struct RemoteCoreManifest {
    pub targets: std::collections::HashMap<String, CoreManifestTarget>,
}

#[derive(Serialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct CoreUpdateOutcome {
    pub checked: bool,
    pub updated: bool,
    pub current_version: Option<String>,
    pub latest_version: Option<String>,
    pub message: String,
}

fn host_allowed(url: &Url) -> bool {
    url.scheme() == "https"
        && url.username().is_empty()
        && url.password().is_none()
        && url
            .host_str()
            .map(|h| ALLOWED_HOSTS.contains(&h.to_ascii_lowercase().as_str()))
            .unwrap_or(false)
}

/// True for the project's own release pages, the only addresses the update
/// notification is allowed to open.
pub fn allowed_page(url: &str) -> bool {
    match Url::parse(url) {
        Ok(u) => {
            if !host_allowed(&u) {
                return false;
            }
            let path = u.path().to_ascii_lowercase();
            PROJECT_PATHS.iter().any(|prefix| {
                path.strip_prefix(prefix)
                    .map(|rest| rest.is_empty() || rest.starts_with('/'))
                    .unwrap_or(false)
            })
        }
        Err(_) => false,
    }
}

/// A dotted version as numbers, ignoring a leading `v` and any suffix.
pub fn version_parts(text: &str) -> Vec<u64> {
    text.trim()
        .trim_start_matches('v')
        .trim_start_matches('V')
        .split(|c: char| !(c.is_ascii_digit()))
        .take_while(|p| !p.is_empty())
        .filter_map(|p| p.parse::<u64>().ok())
        .collect()
}

/// True only when `latest` is strictly newer than `current`, so a release page
/// that lists an older build (or a rollback) is never offered as an update.
pub fn is_newer(latest: &str, current: &str) -> bool {
    let a = version_parts(latest);
    let b = version_parts(current);
    if a.is_empty() || b.is_empty() {
        return false;
    }
    let len = a.len().max(b.len());
    for i in 0..len {
        let x = a.get(i).copied().unwrap_or(0);
        let y = b.get(i).copied().unwrap_or(0);
        if x != y {
            return x > y;
        }
    }
    false
}

fn trim_notes(body: &str) -> String {
    let mut out = String::new();
    for line in body.lines() {
        let line = line.trim_end();
        if line.starts_with("## ") || line.starts_with("# ") {
            // Markdown headings read badly in a small panel; keep the words.
            out.push_str(line.trim_start_matches('#').trim());
        } else {
            out.push_str(line);
        }
        out.push('\n');
        if out.chars().count() > 1200 {
            out.push_str("…\n");
            break;
        }
    }
    out.trim().to_string()
}

fn pick_installer(assets: &serde_json::Value) -> Option<String> {
    let list = assets.as_array()?;
    for asset in list {
        let name = asset.get("name").and_then(|n| n.as_str()).unwrap_or("");
        let lower = name.to_ascii_lowercase();
        // The NSIS installer is what can replace the running launcher; a bare exe
        // is not an installer.
        if !(lower.ends_with(".exe") || lower.ends_with(".msi")) {
            continue;
        }
        if lower.contains("setup") || lower.contains("installer") || lower.ends_with(".msi") {
            let url = asset.get("browser_download_url").and_then(|u| u.as_str())?;
            if let Ok(parsed) = Url::parse(url) {
                if host_allowed(&parsed) {
                    return Some(url.to_string());
                }
            }
        }
    }
    None
}

/// Turn GitHub's release answer into a check result.
pub fn from_release_json(json: &str, current: &str) -> Result<UpdateCheck, String> {
    let value: serde_json::Value =
        serde_json::from_str(json).map_err(|e| format!("GitHub's answer was not understood ({e})."))?;
    let latest = value
        .get("tag_name")
        .and_then(|t| t.as_str())
        .or_else(|| value.get("name").and_then(|t| t.as_str()))
        .ok_or("That release has no version tag.")?
        .trim()
        .trim_start_matches('v')
        .to_string();
    if latest.is_empty() {
        return Err("That release has no version tag.".to_string());
    }
    let page = value
        .get("html_url")
        .and_then(|u| u.as_str())
        .filter(|u| allowed_page(u))
        .map(str::to_string);
    let notes = value
        .get("body")
        .and_then(|b| b.as_str())
        .map(trim_notes)
        .unwrap_or_default();
    let download = value.get("assets").and_then(pick_installer);
    let available = is_newer(&latest, current);
    Ok(UpdateCheck {
        current: current.to_string(),
        latest,
        available,
        notes,
        page_url: page,
        download_url: download,
        published_at: value
            .get("published_at")
            .and_then(|d| d.as_str())
            .map(str::to_string),
        // Signed installs are not configured in this build (see the docs).
        install_ready: false,
        install_message:
            "Open the official release page to download the latest installer. Running it updates your existing Maple Client installation in place while keeping your accounts, settings, and instances."
                .to_string(),
    })
}

/// Parse a Maple Core release manifest JSON document and select the target for `minecraft`.
pub fn from_core_manifest_json(json: &str, minecraft: &str) -> Result<Option<CoreManifestTarget>, String> {
    let manifest: RemoteCoreManifest =
        serde_json::from_str(json).map_err(|e| format!("Maple Core manifest was not understood ({e})."))?;
    Ok(manifest.targets.get(minecraft).cloned())
}

fn fetch_limited_bytes(client: &reqwest::blocking::Client, url: &Url, max_bytes: u64) -> Result<Vec<u8>, String> {
    if !host_allowed(url) {
        return Err("Refusing to download from an untrusted host.".to_string());
    }
    let response = client
        .get(url.clone())
        .send()
        .map_err(|e| format!("Download failed: {e}"))?;
    if !response.status().is_success() {
        return Err(format!("Update server answered with status {}.", response.status().as_u16()));
    }
    let mut out = Vec::new();
    response
        .take(max_bytes)
        .read_to_end(&mut out)
        .map_err(|e| format!("Could not read update download: {e}"))?;
    if out.is_empty() {
        return Err("Update server sent an empty file.".to_string());
    }
    Ok(out)
}

/// Checks the configured Maple Core release manifest for a newer verified JAR for `minecraft`,
/// downloads and verifies its SHA-256 + `fabric.mod.json`, and caches it atomically (preserving `.bak`).
pub fn check_core_update(cache_dir: &Path, minecraft: &str) -> Result<CoreUpdateOutcome, String> {
    let current_meta = maple_core::resolve_source_bytes(Some(cache_dir), minecraft)?
        .and_then(|bytes| maple_core::inspect_core_bytes(&bytes).ok());
    let current_version = current_meta.as_ref().map(|m| m.version.clone());

    let Some(manifest_url_str) = MAPLE_CORE_MANIFEST.filter(|u| !u.trim().is_empty()) else {
        return Ok(CoreUpdateOutcome {
            checked: false,
            updated: false,
            current_version,
            latest_version: None,
            message: "Remote Core manifest is not configured in this build; using the built-in Maple Core."
                .to_string(),
        });
    };

    let manifest_url = Url::parse(manifest_url_str).map_err(|e| format!("Invalid Core manifest URL: {e}"))?;
    if !host_allowed(&manifest_url) {
        return Err("Core update manifest URL is not on an official Maple host.".to_string());
    }

    let client = reqwest::blocking::Client::builder()
        .timeout(Duration::from_secs(20))
        .user_agent("MapleClient")
        .build()
        .map_err(|e| format!("Could not prepare Core update check: {e}"))?;

    let manifest_bytes = fetch_limited_bytes(&client, &manifest_url, MAX_BODY_BYTES)?;
    let manifest_text =
        String::from_utf8(manifest_bytes).map_err(|_| "Core manifest was not valid UTF-8.".to_string())?;
    let Some(target) = from_core_manifest_json(&manifest_text, minecraft)? else {
        return Ok(CoreUpdateOutcome {
            checked: true,
            updated: false,
            current_version,
            latest_version: None,
            message: format!("No remote Maple Core update published for Minecraft {minecraft}."),
        });
    };

    if let Some(ref cur) = current_version {
        if !is_newer(&target.version, cur) {
            return Ok(CoreUpdateOutcome {
                checked: true,
                updated: false,
                current_version,
                latest_version: Some(target.version),
                message: "Maple Core is already up to date.".to_string(),
            });
        }
    }

    let jar_url = Url::parse(&target.url).map_err(|e| format!("Invalid Core download URL: {e}"))?;
    let jar_bytes = fetch_limited_bytes(&client, &jar_url, 16 * 1024 * 1024)?;
    let cache_manifest = CoreCacheManifest {
        version: target.version.clone(),
        minecraft: minecraft.to_string(),
        min_fabric_loader: target.min_fabric_loader.clone(),
        sha256: target.sha256.clone(),
        file_name: target
            .file_name
            .clone()
            .unwrap_or_else(|| maple_core::CORE_FILE_NAME.to_string()),
        updated_at: "verified".to_string(),
    };
    maple_core::write_cached_core(cache_dir, minecraft, &jar_bytes, &cache_manifest)?;

    Ok(CoreUpdateOutcome {
        checked: true,
        updated: true,
        current_version,
        latest_version: Some(target.version.clone()),
        message: format!("Maple Core updated to {} and verified.", target.version),
    })
}

/// Ask Maple's configured release feed (or GitHub) for the newest release. Blocking; run off UI thread.
pub fn check(current: &str) -> Result<UpdateCheck, String> {
    let raw_url = MAPLE_LAUNCHER_FEED
        .filter(|u| !u.trim().is_empty())
        .unwrap_or(API_URL);
    let url = Url::parse(raw_url).map_err(|e| e.to_string())?;
    if !host_allowed(&url) {
        return Err("The update address is not an official one.".to_string());
    }
    let client = reqwest::blocking::Client::builder()
        .timeout(Duration::from_secs(20))
        .user_agent("MapleClient")
        .build()
        .map_err(|e| format!("Could not prepare the update check: {e}"))?;
    let response = client
        .get(url)
        .header("Accept", "application/vnd.github+json")
        .send()
        .map_err(|e| format!("Could not reach update feed: {e}"))?;
    if !response.status().is_success() {
        return Err(match response.status().as_u16() {
            404 => "Maple has no published releases yet, so there is nothing to update to.".to_string(),
            403 => "GitHub is limiting update checks right now. Try again later.".to_string(),
            code => format!("Update server answered with status {code}."),
        });
    }
    let mut body = String::new();
    let taken = response
        .take(MAX_BODY_BYTES)
        .read_to_string(&mut body)
        .map_err(|e| format!("Could not read the update answer: {e}"))?;
    if taken == 0 {
        return Err("Update server sent an empty answer.".to_string());
    }
    from_release_json(&body, current)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_project_pages_can_be_opened() {
        assert!(allowed_page("https://github.com/tekaitu/Maple-Client/releases/tag/v0.3.4"));
        assert!(!allowed_page("https://github.com/someone-else/Maple-Client"));
        assert!(!allowed_page("https://evil.example.com/tekaitu/Maple-Client"));
        assert!(!allowed_page("http://github.com/tekaitu/Maple-Client"));
        assert!(!allowed_page("javascript:alert(1)"));
    }

    #[test]
    fn versions_compare_as_numbers_not_text() {
        assert!(is_newer("0.3.4", "0.3.3"));
        assert!(is_newer("0.10.0", "0.9.9"));
        assert!(is_newer("1.0", "0.9.9.9"));
        assert!(is_newer("v0.3.3", "0.3.2"));
        assert!(!is_newer("0.3.3", "0.3.3"));
        assert!(!is_newer("0.3.2", "0.3.3"));
        assert!(!is_newer("", "0.3.3"));
        assert!(!is_newer("garbage", "0.3.3"));
    }

    #[test]
    fn a_newer_release_is_offered_with_its_notes_and_installer() {
        let json = serde_json::json!({
            "tag_name": "v0.3.4",
            "html_url": "https://github.com/tekaitu/Maple-Client/releases/tag/v0.3.4",
            "body": "## Fixes\n- Faster downloads\n- Java 17 support",
            "published_at": "2026-11-30T10:00:00Z",
            "assets": [
                {"name": "MapleClient_0.3.4_x64-setup.exe",
                 "browser_download_url": "https://github.com/tekaitu/Maple-Client/releases/download/v0.3.4/MapleClient_0.3.4_x64-setup.exe"}
            ]
        });
        let check = from_release_json(&json.to_string(), "0.3.3").unwrap();
        assert!(check.available);
        assert_eq!(check.latest, "0.3.4");
        assert!(check.notes.contains("Faster downloads"));
        assert!(check.download_url.unwrap().ends_with("-setup.exe"));
        assert!(!check.install_ready, "installing needs a signed release");
    }

    #[test]
    fn the_same_release_is_not_an_update() {
        let json = serde_json::json!({"tag_name": "v0.3.3", "assets": []});
        let check = from_release_json(&json.to_string(), "0.3.3").unwrap();
        assert!(!check.available);
        assert_eq!(check.download_url, None);
    }

    #[test]
    fn a_rollback_release_is_not_offered() {
        let json = serde_json::json!({"tag_name": "v0.3.2"});
        let check = from_release_json(&json.to_string(), "0.3.3").unwrap();
        assert!(!check.available, "downgrades are never offered");
    }

    #[test]
    fn installer_links_outside_github_are_ignored() {
        let json = serde_json::json!({
            "tag_name": "v9.0.0",
            "assets": [{"name": "setup.exe", "browser_download_url": "https://evil.example.com/setup.exe"}]
        });
        let check = from_release_json(&json.to_string(), "0.3.3").unwrap();
        assert_eq!(check.download_url, None);
    }

    #[test]
    fn release_pages_are_https_github_only() {
        let json = serde_json::json!({"tag_name": "v9.0.0", "html_url": "http://evil.example.com/x"});
        let check = from_release_json(&json.to_string(), "0.3.3").unwrap();
        assert_eq!(check.page_url, None);

        let wrong_repo = serde_json::json!({"tag_name": "v9.0.0", "html_url": "https://github.com/other/repo/releases/tag/v9.0.0"});
        let check_wrong = from_release_json(&wrong_repo.to_string(), "0.3.3").unwrap();
        assert_eq!(check_wrong.page_url, None);
    }

    #[test]
    fn notes_are_trimmed_for_a_small_panel() {
        let long = "line\n".repeat(2000);
        let json = serde_json::json!({"tag_name": "v9.0.0", "body": long});
        let check = from_release_json(&json.to_string(), "0.3.3").unwrap();
        assert!(check.notes.chars().count() < 1500);
    }
}
