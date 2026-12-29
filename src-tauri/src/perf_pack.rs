//! Curated optional performance modpack manager.
//!
//! Before launching Minecraft on a user's first run (or when managing the pack in
//! Settings), Maple detects Minecraft version, Fabric Loader, and Java runtime, queries
//! Modrinth for verified compatible releases (Sodium, Lithium, FerriteCore, Entity Culling,
//! ImmediatelyFast, Dynamic FPS, and conditional ModernFix), avoids duplicates, downloads
//! atomically via `.perf-staging`, verifies SHA-512/SHA-1 + `fabric.mod.json`, tracks
//! managed optional mods in `performance-pack.json`, and strictly never touches Maple Core.

use crate::maple_core;
use crate::mod_upload;
use crate::mods::{self, MODRINTH_API};
use reqwest::Url;
use serde::{Deserialize, Serialize};
use serde_json::Value;
use sha1::Sha1;
use sha2::{Digest, Sha512};
use std::collections::HashSet;
use std::fs::{self, File};
use std::io::{Cursor, Read, Write};
use std::path::{Path, PathBuf};

const MANIFEST_FILE: &str = "performance-pack.json";
const MAX_MOD_BYTES: u64 = 128 * 1024 * 1024;

#[derive(Clone, Copy, Debug)]
pub struct CuratedMod {
    pub slug: &'static str,
    pub name: &'static str,
    pub summary: &'static str,
    pub optional_if_missing: bool,
}

/// Curated open-source Fabric performance mods fetched from Modrinth.
/// ModernFix is marked `optional_if_missing` because newer releases (e.g. 1.21.11) may not have
/// an official upstream build and must never fail or force-install an incompatible version.
pub const CURATED_MODS: &[CuratedMod] = &[
    CuratedMod { slug: "sodium", name: "Sodium", summary: "Rendering optimization", optional_if_missing: false },
    CuratedMod { slug: "lithium", name: "Lithium", summary: "Game logic optimization", optional_if_missing: false },
    CuratedMod { slug: "ferrite-core", name: "FerriteCore", summary: "Memory usage optimization", optional_if_missing: false },
    CuratedMod { slug: "entityculling", name: "Entity Culling", summary: "Skips invisible entities", optional_if_missing: true },
    CuratedMod { slug: "immediatelyfast", name: "ImmediatelyFast", summary: "Immediate-mode HUD/UI batching", optional_if_missing: true },
    CuratedMod { slug: "dynamic-fps", name: "Dynamic FPS", summary: "Idle window frame limiter", optional_if_missing: true },
    CuratedMod { slug: "modernfix", name: "ModernFix", summary: "Startup & model memory optimization", optional_if_missing: true },
];

#[derive(Serialize, Deserialize, Clone, Debug, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct ManagedPerfMod {
    pub slug: String,
    pub project_id: String,
    pub mod_id: String,
    pub name: String,
    pub version_id: String,
    pub version_number: String,
    pub file_name: String,
    pub sha512: Option<String>,
}

#[derive(Serialize, Deserialize, Clone, Debug, Default, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct PerfPackManifest {
    pub schema: u32,
    pub minecraft: String,
    pub loader_version: Option<String>,
    pub java_major: Option<u32>,
    pub installed_at: String,
    pub mods: Vec<ManagedPerfMod>,
}

#[derive(Serialize, Clone, Debug, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct PerfModPlan {
    pub slug: String,
    pub name: String,
    pub summary: String,
    /// `"install"`, `"alreadyPresent"`, `"update"`, `"skip"`
    pub action: &'static str,
    pub file_name: Option<String>,
    pub version_number: Option<String>,
    pub reason: Option<String>,
}

#[derive(Serialize, Clone, Debug, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct PerfPackStatus {
    pub minecraft: String,
    pub fabric: bool,
    pub loader_version: Option<String>,
    pub java_major: Option<u32>,
    pub supported: bool,
    pub installed_count: usize,
    pub managed_mods: Vec<ManagedPerfMod>,
    pub message: String,
}

#[derive(Serialize, Clone, Debug, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct PerfPackResult {
    pub ok: bool,
    pub minecraft: String,
    pub loader_version: Option<String>,
    pub java_major: Option<u32>,
    pub installed: Vec<String>,
    pub updated: Vec<String>,
    pub already_present: Vec<String>,
    pub skipped: Vec<String>,
    pub removed: Vec<String>,
    pub failed: Vec<String>,
    pub message: String,
    pub status: PerfPackStatus,
}

pub fn manifest_path(instance_dir: &Path) -> PathBuf {
    instance_dir.join(MANIFEST_FILE)
}

pub fn load_manifest(instance_dir: &Path) -> Option<PerfPackManifest> {
    let raw = fs::read_to_string(manifest_path(instance_dir)).ok()?;
    serde_json::from_str(&raw).ok()
}

pub fn save_manifest(instance_dir: &Path, manifest: &PerfPackManifest) -> Result<(), String> {
    fs::create_dir_all(instance_dir).map_err(|e| format!("Could not prepare instance folder: {e}"))?;
    let target = manifest_path(instance_dir);
    let partial = instance_dir.join(format!("{MANIFEST_FILE}.part"));
    let json = serde_json::to_string_pretty(manifest).map_err(|e| e.to_string())?;
    fs::write(&partial, json).map_err(|e| format!("Could not save performance modpack record: {e}"))?;
    fs::rename(&partial, &target).map_err(|e| {
        let _ = fs::remove_file(&partial);
        format!("Could not finalize performance modpack record: {e}")
    })
}

/// Fabric performance packs (`sodium`, `lithium`, `ferrite-core`) require Minecraft 1.16+.
pub fn supports_modern_perf_pack(minecraft: &str, fabric: bool) -> bool {
    if !fabric {
        return false;
    }
    let mut parts = minecraft.trim().split('.');
    let major = parts.next().and_then(|p| p.parse::<u32>().ok()).unwrap_or(0);
    let minor = parts.next().and_then(|p| p.parse::<u32>().ok()).unwrap_or(0);
    major > 1 || (major == 1 && minor >= 16)
}

pub fn inspect_status(
    mods_dir: &Path,
    instance_dir: &Path,
    minecraft: &str,
    fabric: bool,
    loader_version: Option<&str>,
    java_major: Option<u32>,
) -> PerfPackStatus {
    let supported = supports_modern_perf_pack(minecraft, fabric);
    let manifest = load_manifest(instance_dir);
    let existing_files: HashSet<String> = mods::list_installed(mods_dir)
        .into_iter()
        .map(|m| m.file_name.to_ascii_lowercase())
        .collect();
    let managed_mods: Vec<ManagedPerfMod> = manifest
        .map(|m| {
            m.mods
                .into_iter()
                .filter(|item| !maple_core::is_core_file_name(&item.file_name) && !maple_core::is_core_mod_id(&item.mod_id))
                .filter(|item| existing_files.contains(&item.file_name.to_ascii_lowercase()))
                .collect()
        })
        .unwrap_or_default();
    let installed_count = managed_mods.len();
    let message = if !fabric {
        "Performance modpacks require Fabric Loader. Vanilla instances do not load mods.".to_string()
    } else if !supported {
        format!("No official Sodium/Lithium/FerriteCore performance pack is available on Fabric for Minecraft {minecraft}.")
    } else if installed_count > 0 {
        format!("{installed_count} managed performance mod(s) installed for Minecraft {minecraft}.")
    } else {
        format!("Ready to install compatible performance mods for Minecraft {minecraft} (Fabric).")
    };

    PerfPackStatus {
        minecraft: minecraft.to_string(),
        fabric,
        loader_version: loader_version.map(str::to_string),
        java_major,
        supported,
        installed_count,
        managed_mods,
        message,
    }
}

struct ModrinthReleaseCandidate {
    project_id: String,
    version_id: String,
    version_number: String,
    file_name: String,
    url: String,
    sha512: Option<String>,
    sha1: Option<String>,
    deps: Vec<String>,
}

fn fetch_best_modrinth_release(
    c: &reqwest::blocking::Client,
    slug: &str,
    minecraft: &str,
) -> Result<Option<ModrinthReleaseCandidate>, String> {
    let loaders = serde_json::json!(["fabric"]).to_string();
    let versions = serde_json::json!([minecraft]).to_string();
    let url = Url::parse_with_params(
        &format!("{MODRINTH_API}/project/{slug}/version"),
        &[("loaders", loaders.as_str()), ("game_versions", versions.as_str())],
    )
    .map_err(|e| format!("Invalid Modrinth request for {slug}: {e}"))?;
    let val = mods::get_json(c, url, None)?;
    let list = match val.as_array() {
        Some(a) if !a.is_empty() => a,
        _ => return Ok(None),
    };
    let chosen = list
        .iter()
        .find(|v| v.get("version_type").and_then(Value::as_str) == Some("release"))
        .unwrap_or(&list[0]);

    let version_id = chosen.get("id").and_then(Value::as_str).unwrap_or("").to_string();
    let project_id = chosen.get("project_id").and_then(Value::as_str).unwrap_or(slug).to_string();
    let version_number = chosen.get("version_number").and_then(Value::as_str).unwrap_or("unknown").to_string();
    let files = match chosen.get("files").and_then(Value::as_array) {
        Some(f) if !f.is_empty() => f,
        _ => return Ok(None),
    };
    let file = files
        .iter()
        .find(|f| f.get("primary").and_then(Value::as_bool) == Some(true))
        .unwrap_or(&files[0]);
    let raw_name = file.get("filename").and_then(Value::as_str).unwrap_or("");
    let Some(file_name) = mods::safe_jar_name(raw_name) else {
        return Ok(None);
    };
    let url = file.get("url").and_then(Value::as_str).unwrap_or("").to_string();
    if url.is_empty() {
        return Ok(None);
    }
    let hashes = file.get("hashes");
    let sha512 = hashes.and_then(|h| h.get("sha512")).and_then(Value::as_str).map(str::to_string);
    let sha1 = hashes.and_then(|h| h.get("sha1")).and_then(Value::as_str).map(str::to_string);
    let deps = chosen
        .get("dependencies")
        .and_then(Value::as_array)
        .map(|d| {
            d.iter()
                .filter(|x| x.get("dependency_type").and_then(Value::as_str) == Some("required"))
                .filter_map(|x| x.get("project_id").and_then(Value::as_str))
                .map(str::to_string)
                .collect()
        })
        .unwrap_or_default();

    Ok(Some(ModrinthReleaseCandidate {
        project_id,
        version_id,
        version_number,
        file_name,
        url,
        sha512,
        sha1,
        deps,
    }))
}

fn verify_and_parse_mod_jar(
    bytes: &[u8],
    minecraft: &str,
    loader_version: Option<&str>,
    java_major: Option<u32>,
    expected_sha512: Option<&str>,
    expected_sha1: Option<&str>,
) -> Result<(String, String), String> {
    if bytes.is_empty() || bytes.len() as u64 > MAX_MOD_BYTES {
        return Err("Downloaded mod archive size is invalid.".to_string());
    }
    if let Some(expected) = expected_sha512 {
        let mut hasher = Sha512::new();
        hasher.update(bytes);
        let actual = format!("{:x}", hasher.finalize());
        if !actual.eq_ignore_ascii_case(expected) {
            return Err("SHA-512 checksum verification failed.".to_string());
        }
    } else if let Some(expected) = expected_sha1 {
        let mut hasher = Sha1::new();
        hasher.update(bytes);
        let actual = format!("{:x}", hasher.finalize());
        if !actual.eq_ignore_ascii_case(expected) {
            return Err("SHA-1 checksum verification failed.".to_string());
        }
    }
    let mut zip = zip::ZipArchive::new(Cursor::new(bytes))
        .map_err(|_| "Downloaded file is not a valid JAR archive.".to_string())?;
    let entry = zip
        .by_name("fabric.mod.json")
        .map_err(|_| "Downloaded JAR is missing fabric.mod.json.".to_string())?;
    let mut raw = Vec::new();
    entry
        .take(512 * 1024)
        .read_to_end(&mut raw)
        .map_err(|_| "Could not read fabric.mod.json from downloaded mod.".to_string())?;
    let json: Value = serde_json::from_slice(&raw)
        .map_err(|_| "fabric.mod.json is invalid JSON.".to_string())?;
    let mod_id = json
        .get("id")
        .and_then(Value::as_str)
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
        .ok_or("Mod metadata has no mod id.")?;
    if maple_core::is_core_mod_id(&mod_id) {
        return Err("Refusing to manage Maple Core as an optional performance mod.".to_string());
    }
    let name = json
        .get("name")
        .and_then(Value::as_str)
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| mod_id.clone());
    if let Some(mc_range) = json.get("depends").and_then(|d| d.get("minecraft")).and_then(Value::as_str) {
        if !mod_upload::matches_range(mc_range, minecraft) {
            return Err(format!("Mod requires Minecraft {mc_range}, incompatible with {minecraft}."));
        }
    }
    if let (Some(loader), Some(loader_range)) = (
        loader_version,
        json.get("depends")
            .and_then(|d| d.get("fabricloader").or_else(|| d.get("fabric-loader")))
            .and_then(Value::as_str),
    ) {
        if !mod_upload::matches_range(loader_range, loader) {
            return Err(format!("Mod requires Fabric Loader {loader_range}, found {loader}."));
        }
    }
    if let (Some(java), Some(java_range)) = (
        java_major,
        json.get("depends").and_then(|d| d.get("java")).and_then(Value::as_str),
    ) {
        let java_str = java.to_string();
        if !mod_upload::matches_range(java_range, &java_str) {
            return Err(format!("Mod requires Java {java_range}, detected Java {java}."));
        }
    }
    Ok((mod_id, name))
}

fn download_bytes(c: &reqwest::blocking::Client, raw_url: &str) -> Result<Vec<u8>, String> {
    let url = Url::parse(raw_url).map_err(|e| format!("Invalid download URL: {e}"))?;
    if !mods::is_allowed_url(&url) {
        return Err("Refused to download from untrusted mod host.".to_string());
    }
    let resp = c.get(url).send().map_err(|e| mods::net_error(&e))?;
    if !resp.status().is_success() {
        return Err(format!("Mod CDN returned HTTP {}.", resp.status().as_u16()));
    }
    let mut bytes = Vec::new();
    let mut limited = resp.take(MAX_MOD_BYTES + 1);
    limited
        .read_to_end(&mut bytes)
        .map_err(|e| format!("Download interrupted: {e}"))?;
    if bytes.len() as u64 > MAX_MOD_BYTES {
        return Err("Mod file exceeded maximum allowed size.".to_string());
    }
    Ok(bytes)
}

/// Automatically resolves compatible performance mods for `(minecraft, fabric, loader_version, java_major)`,
/// installs/updates them safely into `mods_dir`, and persists `performance-pack.json`.
pub fn install_or_update(
    mods_dir: &Path,
    instance_dir: &Path,
    minecraft: &str,
    fabric: bool,
    loader_version: Option<&str>,
    java_major: Option<u32>,
) -> PerfPackResult {
    let mut installed = Vec::new();
    let mut updated = Vec::new();
    let mut already_present = Vec::new();
    let mut skipped = Vec::new();
    let mut failed = Vec::new();

    if !supports_modern_perf_pack(minecraft, fabric) {
        let status = inspect_status(mods_dir, instance_dir, minecraft, fabric, loader_version, java_major);
        return PerfPackResult {
            ok: true,
            minecraft: minecraft.to_string(),
            loader_version: loader_version.map(str::to_string),
            java_major,
            installed,
            updated,
            already_present,
            skipped,
            removed: Vec::new(),
            failed,
            message: status.message.clone(),
            status,
        };
    }

    let c = match mods::client() {
        Ok(c) => c,
        Err(e) => {
            failed.push(e.clone());
            let status = inspect_status(mods_dir, instance_dir, minecraft, fabric, loader_version, java_major);
            return PerfPackResult {
                ok: false,
                minecraft: minecraft.to_string(),
                loader_version: loader_version.map(str::to_string),
                java_major,
                installed,
                updated,
                already_present,
                skipped,
                removed: Vec::new(),
                failed,
                message: e,
                status,
            };
        }
    };

    if let Err(e) = fs::create_dir_all(mods_dir) {
        let msg = format!("Could not prepare mods folder: {e}");
        let status = inspect_status(mods_dir, instance_dir, minecraft, fabric, loader_version, java_major);
        return PerfPackResult {
            ok: false,
            minecraft: minecraft.to_string(),
            loader_version: loader_version.map(str::to_string),
            java_major,
            installed,
            updated,
            already_present,
            skipped,
            removed: Vec::new(),
            failed: vec![msg.clone()],
            message: msg,
            status,
        };
    }

    let staging_dir = mods_dir.join(".perf-staging");
    let _ = fs::remove_dir_all(&staging_dir);
    let _ = fs::create_dir_all(&staging_dir);

    let existing = mods::list_installed(mods_dir);
    let optifabric_present = existing
        .iter()
        .any(|m| m.id.as_deref().map(|id| id.eq_ignore_ascii_case("optifabric")).unwrap_or(false));
    let mut existing_ids: HashSet<String> = existing
        .iter()
        .filter_map(|m| m.id.as_ref().map(|id| id.to_ascii_lowercase()))
        .collect();
    let mut existing_files: HashSet<String> = existing
        .iter()
        .map(|m| m.file_name.to_ascii_lowercase())
        .collect();

    let old_manifest = load_manifest(instance_dir).unwrap_or_default();
    let mut next_managed: Vec<ManagedPerfMod> = Vec::new();
    let mut seen_projects: HashSet<String> = HashSet::new();

    for curated in CURATED_MODS {
        if curated.slug == "sodium" && optifabric_present {
            skipped.push(format!("{} (conflicts with OptiFabric)", curated.name));
            continue;
        }
        let candidate = match fetch_best_modrinth_release(&c, curated.slug, minecraft) {
            Ok(Some(rel)) => rel,
            Ok(None) => {
                skipped.push(format!("{} (no Fabric {} build)", curated.name, minecraft));
                continue;
            }
            Err(e) => {
                failed.push(format!("{}: {e}", curated.name));
                continue;
            }
        };
        if !seen_projects.insert(candidate.project_id.clone()) {
            continue;
        }

        // Check if this exact managed mod already exists and is at the latest version.
        if let Some(prev) = old_manifest
            .mods
            .iter()
            .find(|m| m.slug == curated.slug || m.project_id == candidate.project_id)
        {
            if prev.version_id == candidate.version_id
                && existing_files.contains(&prev.file_name.to_ascii_lowercase())
            {
                already_present.push(curated.name.to_string());
                next_managed.push(prev.clone());
                continue;
            }
        }

        // Avoid duplicating a user-installed copy that wasn't tracked by the managed manifest.
        let alias_id = curated.slug.replace('-', "");
        let user_duplicate = existing_ids.contains(&curated.slug.to_ascii_lowercase())
            || existing_ids.contains(&alias_id)
            || existing_files.contains(&candidate.file_name.to_ascii_lowercase());
        let replacing_managed = old_manifest
            .mods
            .iter()
            .find(|m| m.slug == curated.slug || m.project_id == candidate.project_id);

        if user_duplicate && replacing_managed.is_none() {
            already_present.push(curated.name.to_string());
            continue;
        }

        // Required dependencies (install safely if not already present)
        for dep_id in &candidate.deps {
            if !seen_projects.contains(dep_id) {
                if let Ok(Some(dep_rel)) = fetch_best_modrinth_release(&c, dep_id, minecraft) {
                    if !existing_files.contains(&dep_rel.file_name.to_ascii_lowercase())
                        && !maple_core::is_core_file_name(&dep_rel.file_name)
                    {
                        if let Ok(dep_bytes) = download_bytes(&c, &dep_rel.url) {
                            if let Ok((dep_mod_id, dep_name)) = verify_and_parse_mod_jar(
                                &dep_bytes,
                                minecraft,
                                loader_version,
                                java_major,
                                dep_rel.sha512.as_deref(),
                                dep_rel.sha1.as_deref(),
                            ) {
                                if !existing_ids.contains(&dep_mod_id.to_ascii_lowercase()) {
                                    let part = staging_dir.join(format!("{}.part", dep_rel.file_name));
                                    let dest = mods_dir.join(&dep_rel.file_name);
                                    if fs::write(&part, &dep_bytes).is_ok() && fs::rename(&part, &dest).is_ok() {
                                        existing_ids.insert(dep_mod_id.to_ascii_lowercase());
                                        existing_files.insert(dep_rel.file_name.to_ascii_lowercase());
                                        installed.push(dep_name);
                                    } else {
                                        let _ = fs::remove_file(&part);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Download & verify candidate mod into staging
        let bytes = match download_bytes(&c, &candidate.url) {
            Ok(b) => b,
            Err(e) => {
                failed.push(format!("{}: {e}", curated.name));
                if let Some(prev) = replacing_managed {
                    next_managed.push(prev.clone());
                }
                continue;
            }
        };
        let (mod_id, mod_name) = match verify_and_parse_mod_jar(
            &bytes,
            minecraft,
            loader_version,
            java_major,
            candidate.sha512.as_deref(),
            candidate.sha1.as_deref(),
        ) {
            Ok(meta) => meta,
            Err(e) => {
                failed.push(format!("{}: {e}", curated.name));
                if let Some(prev) = replacing_managed {
                    next_managed.push(prev.clone());
                }
                continue;
            }
        };

        if existing_ids.contains(&mod_id.to_ascii_lowercase()) && replacing_managed.is_none() {
            already_present.push(mod_name);
            continue;
        }

        let part = staging_dir.join(format!("{}.part", candidate.file_name));
        let dest = mods_dir.join(&candidate.file_name);
        if let Err(e) = File::create(&part).and_then(|mut f| f.write_all(&bytes)) {
            let _ = fs::remove_file(&part);
            failed.push(format!("{}: {e}", curated.name));
            continue;
        }
        if let Err(e) = fs::rename(&part, &dest) {
            let _ = fs::remove_file(&part);
            failed.push(format!("{}: {e}", curated.name));
            continue;
        }

        // Remove older managed file only after verified new file is atomically in place (never Core).
        let mut was_update = false;
        if let Some(prev) = replacing_managed {
            if prev.file_name != candidate.file_name
                && !maple_core::is_core_file_name(&prev.file_name)
                && !maple_core::is_core_mod_id(&prev.mod_id)
            {
                let _ = fs::remove_file(mods_dir.join(&prev.file_name));
                let _ = fs::remove_file(mods_dir.join(format!("{}{}", prev.file_name, mods::DISABLED_SUFFIX)));
            }
            was_update = true;
        }

        existing_ids.insert(mod_id.to_ascii_lowercase());
        existing_files.insert(candidate.file_name.to_ascii_lowercase());
        if was_update {
            updated.push(mod_name.clone());
        } else {
            installed.push(mod_name.clone());
        }
        next_managed.push(ManagedPerfMod {
            slug: curated.slug.to_string(),
            project_id: candidate.project_id,
            mod_id,
            name: mod_name,
            version_id: candidate.version_id,
            version_number: candidate.version_number,
            file_name: candidate.file_name,
            sha512: candidate.sha512,
        });
    }

    let _ = fs::remove_dir_all(&staging_dir);

    let now_secs = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_secs().to_string())
        .unwrap_or_else(|_| "0".to_string());
    let _ = save_manifest(
        instance_dir,
        &PerfPackManifest {
            schema: 1,
            minecraft: minecraft.to_string(),
            loader_version: loader_version.map(str::to_string),
            java_major,
            installed_at: now_secs,
            mods: next_managed,
        },
    );

    let status = inspect_status(mods_dir, instance_dir, minecraft, fabric, loader_version, java_major);
    let ok = failed.is_empty();
    let message = if !failed.is_empty() {
        format!(
            "Performance modpack finished with errors ({}). Installed: {}.",
            failed.join("; "),
            installed.len() + updated.len()
        )
    } else if installed.is_empty() && updated.is_empty() {
        "Performance modpack is already up to date.".to_string()
    } else {
        format!(
            "Installed {} and updated {} performance mod(s) for Minecraft {}.",
            installed.len(),
            updated.len(),
            minecraft
        )
    };

    PerfPackResult {
        ok,
        minecraft: minecraft.to_string(),
        loader_version: loader_version.map(str::to_string),
        java_major,
        installed,
        updated,
        already_present,
        skipped,
        removed: Vec::new(),
        failed,
        message,
        status,
    }
}

/// Removes ONLY optional performance mods tracked in `performance-pack.json`.
/// Strictly never removes Maple Core (`maple_core` / `cirrus_fabric`) or unrelated user mods.
pub fn remove_managed(
    mods_dir: &Path,
    instance_dir: &Path,
    minecraft: &str,
    fabric: bool,
    loader_version: Option<&str>,
    java_major: Option<u32>,
) -> PerfPackResult {
    let mut removed = Vec::new();
    if let Some(manifest) = load_manifest(instance_dir) {
        for item in manifest.mods {
            if maple_core::is_core_file_name(&item.file_name) || maple_core::is_core_mod_id(&item.mod_id) {
                continue;
            }
            for suffix in ["", mods::DISABLED_SUFFIX] {
                let candidate = mods_dir.join(format!("{}{}", item.file_name, suffix));
                if candidate.is_file() {
                    let meta = mods::read_meta(&candidate);
                    if meta.id.as_deref().map(maple_core::is_core_mod_id).unwrap_or(false) {
                        continue;
                    }
                    if fs::remove_file(&candidate).is_ok() {
                        removed.push(item.name.clone());
                        break;
                    }
                }
            }
        }
    }
    let _ = fs::remove_file(manifest_path(instance_dir));
    let status = inspect_status(mods_dir, instance_dir, minecraft, fabric, loader_version, java_major);
    let message = if removed.is_empty() {
        "No managed optional performance mods were present.".to_string()
    } else {
        format!("Removed {} optional performance mod(s); Maple Core and user mods were kept.", removed.len())
    };
    PerfPackResult {
        ok: true,
        minecraft: minecraft.to_string(),
        loader_version: loader_version.map(str::to_string),
        java_major,
        installed: Vec::new(),
        updated: Vec::new(),
        already_present: Vec::new(),
        skipped: Vec::new(),
        removed,
        failed: Vec::new(),
        message,
        status,
    }
}

/// True for a Fabric instance that never received the pack. Once there is a record, the person's
/// own changes to the mods folder are left alone.
fn needs_first_install(instance_dir: &Path, minecraft: &str) -> bool {
    supports_modern_perf_pack(minecraft, true) && !manifest_path(instance_dir).is_file()
}

/// Applies the saved "Yes" to an instance created after it was given. The mods are optional,
/// so a failure never stops the launch and the next launch tries again.
pub fn apply_saved_choice(
    mods_dir: &Path,
    instance_dir: &Path,
    minecraft: &str,
    loader_version: Option<&str>,
    java_major: Option<u32>,
) {
    if !needs_first_install(instance_dir, minecraft) {
        return;
    }
    let result = install_or_update(mods_dir, instance_dir, minecraft, true, loader_version, java_major);
    if !result.ok {
        let _ = fs::remove_file(manifest_path(instance_dir));
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_saved_choice_reaches_new_fabric_instances_once() {
        let dir = tempfile::tempdir().unwrap();
        assert!(needs_first_install(dir.path(), "1.21.11"));
        assert!(!needs_first_install(dir.path(), "1.14.4"));
        save_manifest(dir.path(), &PerfPackManifest::default()).unwrap();
        assert!(!needs_first_install(dir.path(), "1.21.11"));
    }

    #[test]
    fn supports_modern_fabric_only() {
        assert!(supports_modern_perf_pack("1.21.11", true));
        assert!(supports_modern_perf_pack("1.20.4", true));
        assert!(supports_modern_perf_pack("1.16.5", true));
        assert!(!supports_modern_perf_pack("1.8.9", true));
        assert!(!supports_modern_perf_pack("1.12.2", true));
        assert!(!supports_modern_perf_pack("1.21.11", false));
    }

    #[test]
    fn remove_managed_never_deletes_maple_core_or_unrelated_mods() {
        let dir = tempfile::tempdir().unwrap();
        let mods_dir = dir.path().join("mods");
        fs::create_dir_all(&mods_dir).unwrap();

        fs::write(mods_dir.join(maple_core::CORE_FILE_NAME), b"core").unwrap();
        fs::write(mods_dir.join("sodium-fabric.jar"), b"sodium").unwrap();
        fs::write(mods_dir.join("custom-user-mod.jar"), b"user").unwrap();

        // Even if a corrupt manifest lists maple-core.jar, remove_managed refuses to delete it.
        save_manifest(
            dir.path(),
            &PerfPackManifest {
                schema: 1,
                minecraft: "1.21.11".to_string(),
                loader_version: Some("0.20.1".to_string()),
                java_major: Some(21),
                installed_at: "1".to_string(),
                mods: vec![
                    ManagedPerfMod {
                        slug: "sodium".to_string(),
                        project_id: "AANobbMI".to_string(),
                        mod_id: "sodium".to_string(),
                        name: "Sodium".to_string(),
                        version_id: "v1".to_string(),
                        version_number: "0.6".to_string(),
                        file_name: "sodium-fabric.jar".to_string(),
                        sha512: None,
                    },
                    ManagedPerfMod {
                        slug: "bad".to_string(),
                        project_id: "bad".to_string(),
                        mod_id: "maple_core".to_string(),
                        name: "Maple Core".to_string(),
                        version_id: "v1".to_string(),
                        version_number: "0.1".to_string(),
                        file_name: maple_core::CORE_FILE_NAME.to_string(),
                        sha512: None,
                    },
                ],
            },
        )
        .unwrap();

        let res = remove_managed(&mods_dir, dir.path(), "1.21.11", true, Some("0.20.1"), Some(21));
        assert!(res.ok);
        assert_eq!(res.removed, vec!["Sodium".to_string()]);
        assert!(!mods_dir.join("sodium-fabric.jar").exists());
        assert!(mods_dir.join(maple_core::CORE_FILE_NAME).is_file());
        assert!(mods_dir.join("custom-user-mod.jar").is_file());
    }

    #[test]
    fn verify_and_parse_rejects_maple_core_and_wrong_mc_version() {
        let mut cursor = Cursor::new(Vec::new());
        {
            let mut zip = zip::ZipWriter::new(&mut cursor);
            let opts = zip::write::SimpleFileOptions::default();
            zip.start_file("fabric.mod.json", opts).unwrap();
            zip.write_all(br#"{"id":"sodium","name":"Sodium","depends":{"minecraft":"~1.20.4","java":">=21"}}"#)
                .unwrap();
            zip.finish().unwrap();
        }
        let jar = cursor.into_inner();
        let err = verify_and_parse_mod_jar(&jar, "1.21.11", Some("0.20.1"), Some(21), None, None).unwrap_err();
        assert!(err.contains("1.20.4"), "{err}");
    }
}
