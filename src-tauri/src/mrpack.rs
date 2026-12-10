//! Modrinth `.mrpack` modpack archive inspection and installation.
//!
//! A `.mrpack` is a ZIP archive containing `modrinth.index.json` plus optional
//! `overrides/` and `client-overrides/` directories. Every relative path is
//! checked against traversal and executable file extensions, and every remote
//! download must come from an allowed mod host over HTTPS and match its
//! published SHA-512 or SHA-1 checksum before being kept.

use reqwest::Url;
use serde::Serialize;
use serde_json::Value;
use sha1::{Digest, Sha1};
use sha2::Sha512;
use std::collections::HashSet;
use std::fs::{self, File};
use std::io::{Cursor, Read, Seek, Write};
use std::path::{Component, Path, PathBuf};
use std::time::{SystemTime, UNIX_EPOCH};

use crate::game;
use crate::instance::{self, InstanceConfig, InstanceView};
use crate::mod_upload::UploadIssue;
use crate::mods;

pub const MAX_MRPACK_BYTES: u64 = 64 * 1024 * 1024;
const MAX_INDEX_BYTES: u64 = 8 * 1024 * 1024;
const MAX_SINGLE_DOWNLOAD_BYTES: u64 = 128 * 1024 * 1024;
const MAX_DOWNLOAD_FILES: usize = 1500;
const MAX_OVERRIDE_FILES: usize = 4000;
const MAX_OVERRIDE_TOTAL_BYTES: u64 = 512 * 1024 * 1024;

const ALLOWED_FILE_ROOTS: &[&str] = &[
    "mods",
    "resourcepacks",
    "shaderpacks",
    "config",
    "datapacks",
    "options.txt",
    "servers.dat",
];

const BLOCKED_EXTENSIONS: &[&str] = &[
    "exe", "bat", "cmd", "ps1", "vbs", "vbe", "js", "jse", "wsf", "wsh", "msi", "msp", "dll", "sh", "com", "scr",
    "pif",
];

#[derive(Serialize, Debug, Clone, PartialEq, Default)]
#[serde(rename_all = "camelCase")]
pub struct MrpackInspection {
    pub file_name: String,
    pub size: u64,
    pub installable: bool,
    pub name: Option<String>,
    pub summary: Option<String>,
    pub version_id: Option<String>,
    pub minecraft: Option<String>,
    pub loader: Option<String>,
    pub loader_version: Option<String>,
    pub mod_count: usize,
    pub file_count: usize,
    pub override_count: usize,
    pub download_bytes: u64,
    pub unsupported_loader: Option<String>,
    pub problems: Vec<UploadIssue>,
}

#[derive(Serialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct MrpackInstallResult {
    pub instance: InstanceView,
    pub installed_files: usize,
    pub override_files: usize,
}

#[derive(Debug, Clone)]
struct ParsedDownload {
    rel_path: PathBuf,
    urls: Vec<String>,
    sha512: Option<String>,
    sha1: Option<String>,
    file_size: u64,
}

struct ParsedPack {
    inspection: MrpackInspection,
    downloads: Vec<ParsedDownload>,
}

fn error(message: impl Into<String>) -> UploadIssue {
    UploadIssue {
        severity: "error",
        message: message.into(),
    }
}

fn warning(message: impl Into<String>) -> UploadIssue {
    UploadIssue {
        severity: "warning",
        message: message.into(),
    }
}

fn hex(bytes: &[u8]) -> String {
    bytes.iter().map(|b| format!("{b:02x}")).collect()
}

/// Validates a relative path inside a `.mrpack` so it cannot escape the instance root
/// or write Windows/Unix executables.
pub fn safe_relative_path(raw: &str, allowed_roots: Option<&[&str]>) -> Option<PathBuf> {
    let clean = raw.trim();
    if clean.is_empty()
        || clean.len() > 240
        || clean.contains('\0')
        || clean.contains('\\')
        || clean.contains(':')
        || clean.starts_with('/')
    {
        return None;
    }
    let mut out = PathBuf::new();
    let mut first_segment: Option<&str> = None;
    for seg in clean.split('/') {
        if seg.is_empty() || seg == "." || seg == ".." || seg.chars().any(char::is_control) {
            return None;
        }
        if first_segment.is_none() {
            first_segment = Some(seg);
        }
        out.push(seg);
    }
    let first = first_segment?;
    if let Some(roots) = allowed_roots {
        if !roots.contains(&first) {
            return None;
        }
    }
    if let Some(ext) = out.extension().and_then(|e| e.to_str()) {
        let lower = ext.to_ascii_lowercase();
        if BLOCKED_EXTENSIONS.contains(&lower.as_str()) {
            return None;
        }
    }
    Some(out)
}

fn ensure_clean_join(base: &Path, rel: &Path) -> Result<PathBuf, String> {
    let mut path = base.to_path_buf();
    for comp in rel.components() {
        match comp {
            Component::Normal(part) => path.push(part),
            _ => return Err("The modpack contains an unsafe file path.".to_string()),
        }
    }
    Ok(path)
}

fn parse_archive<R: Read + Seek>(file_name: &str, size: u64, reader: R) -> ParsedPack {
    let mut out = MrpackInspection {
        file_name: file_name.to_string(),
        size,
        ..Default::default()
    };

    if !file_name.to_ascii_lowercase().ends_with(".mrpack") {
        out.problems.push(error("Choose a .mrpack file exported from Modrinth."));
        return ParsedPack {
            inspection: out,
            downloads: Vec::new(),
        };
    }

    if size == 0 || size > MAX_MRPACK_BYTES {
        out.problems.push(error(format!(
            "Modpack archives must be between 1 byte and {} MB.",
            MAX_MRPACK_BYTES / (1024 * 1024)
        )));
        return ParsedPack {
            inspection: out,
            downloads: Vec::new(),
        };
    }

    let mut zip = match zip::ZipArchive::new(reader) {
        Ok(z) => z,
        Err(_) => {
            out.problems.push(error("That file could not be opened as a .mrpack archive."));
            return ParsedPack {
                inspection: out,
                downloads: Vec::new(),
            };
        }
    };

    let index_bytes = {
        let Ok(entry) = zip.by_name("modrinth.index.json") else {
            out.problems
                .push(error("That archive does not contain modrinth.index.json, so it is not a Modrinth modpack."));
            return ParsedPack {
                inspection: out,
                downloads: Vec::new(),
            };
        };
        if entry.size() > MAX_INDEX_BYTES {
            out.problems.push(error("The modrinth.index.json manifest is larger than expected."));
            return ParsedPack {
                inspection: out,
                downloads: Vec::new(),
            };
        }
        let mut buf = Vec::new();
        if entry.take(MAX_INDEX_BYTES + 1).read_to_end(&mut buf).is_err() || buf.len() as u64 > MAX_INDEX_BYTES {
            out.problems.push(error("Could not read modrinth.index.json from the archive."));
            return ParsedPack {
                inspection: out,
                downloads: Vec::new(),
            };
        }
        buf
    };

    let json: Value = match serde_json::from_slice(&index_bytes) {
        Ok(v) => v,
        Err(_) => {
            out.problems.push(error("modrinth.index.json is not valid JSON."));
            return ParsedPack {
                inspection: out,
                downloads: Vec::new(),
            };
        }
    };

    let format_version = json.get("formatVersion").and_then(Value::as_u64);
    if format_version != Some(1) {
        out.problems.push(error("Unsupported .mrpack format version (expected formatVersion 1)."));
    }

    let game_id = json.get("game").and_then(Value::as_str).unwrap_or("");
    if game_id != "minecraft" {
        out.problems.push(error("This .mrpack is not for Minecraft."));
    }

    let text_field = |key: &str| -> Option<String> {
        json.get(key)
            .and_then(Value::as_str)
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_string)
    };
    out.name = text_field("name");
    out.summary = text_field("summary");
    out.version_id = text_field("versionId");

    if out.name.is_none() {
        out.problems.push(warning("This modpack does not declare a name; the file name will be used."));
    }

    let deps = json.get("dependencies").and_then(Value::as_object);
    if let Some(deps) = deps {
        if let Some(mc) = deps.get("minecraft").and_then(Value::as_str).map(str::trim).filter(|s| !s.is_empty()) {
            out.minecraft = Some(mc.to_string());
            if !game::supported_release(mc) {
                out.problems.push(error(format!(
                    "Minecraft {mc} is not supported by this launcher yet."
                )));
            }
        } else {
            out.problems.push(error("The modpack does not declare a Minecraft version."));
        }

        let unsupported = [
            ("neoforge", "NeoForge"),
            ("forge", "Forge"),
            ("quilt-loader", "Quilt"),
        ]
        .into_iter()
        .find_map(|(key, label)| deps.contains_key(key).then_some(label));

        if let Some(label) = unsupported {
            out.unsupported_loader = Some(label.to_string());
            out.loader = Some(label.to_ascii_lowercase());
            out.problems.push(error(format!(
                "This modpack requires {label}, which Maple Client cannot launch yet (Vanilla and Fabric are supported)."
            )));
        } else if let Some(fl) = deps.get("fabric-loader").and_then(Value::as_str).map(str::trim).filter(|s| !s.is_empty()) {
            out.loader = Some("fabric".to_string());
            out.loader_version = Some(fl.to_string());
        } else {
            out.loader = Some("vanilla".to_string());
        }
    } else {
        out.problems.push(error("The modpack is missing its dependencies section."));
    }

    let mut downloads = Vec::new();
    let mut seen_paths = HashSet::new();
    if let Some(files) = json.get("files").and_then(Value::as_array) {
        if files.len() > MAX_DOWNLOAD_FILES {
            out.problems.push(error(format!(
                "This modpack lists more than {MAX_DOWNLOAD_FILES} files, which exceeds the safety limit."
            )));
        }
        for item in files.iter().take(MAX_DOWNLOAD_FILES) {
            if item
                .get("env")
                .and_then(|e| e.get("client"))
                .and_then(Value::as_str)
                == Some("unsupported")
            {
                continue;
            }
            let raw_path = item.get("path").and_then(Value::as_str).unwrap_or("");
            let Some(rel_path) = safe_relative_path(raw_path, Some(ALLOWED_FILE_ROOTS)) else {
                out.problems.push(error(format!(
                    "The modpack includes an unsafe or unsupported file path: {raw_path}"
                )));
                continue;
            };
            if !seen_paths.insert(rel_path.clone()) {
                continue;
            }

            let hashes = item.get("hashes");
            let sha512 = hashes
                .and_then(|h| h.get("sha512"))
                .and_then(Value::as_str)
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(str::to_string);
            let sha1 = hashes
                .and_then(|h| h.get("sha1"))
                .and_then(Value::as_str)
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(str::to_string);
            if sha512.is_none() && sha1.is_none() {
                out.problems.push(error(format!(
                    "File “{raw_path}” has no SHA-512 or SHA-1 checksum, so it was refused."
                )));
                continue;
            }

            let urls: Vec<String> = item
                .get("downloads")
                .and_then(Value::as_array)
                .map(|arr| {
                    arr.iter()
                        .filter_map(Value::as_str)
                        .filter(|u| Url::parse(u).ok().as_ref().is_some_and(mods::is_allowed_url))
                        .map(str::to_string)
                        .collect()
                })
                .unwrap_or_default();

            if urls.is_empty() {
                out.problems.push(error(format!(
                    "File “{raw_path}” has no download URL from an allowed mod CDN."
                )));
                continue;
            }

            let file_size = item.get("fileSize").and_then(Value::as_u64).unwrap_or(0);
            if file_size > MAX_SINGLE_DOWNLOAD_BYTES {
                out.problems.push(error(format!(
                    "File “{raw_path}” exceeds the per-file size limit."
                )));
                continue;
            }

            out.file_count += 1;
            out.download_bytes = out.download_bytes.saturating_add(file_size);
            if raw_path.starts_with("mods/") && raw_path.to_ascii_lowercase().ends_with(".jar") {
                out.mod_count += 1;
            }
            downloads.push(ParsedDownload {
                rel_path,
                urls,
                sha512,
                sha1,
                file_size,
            });
        }
    } else {
        out.problems.push(error("The modpack manifest has no files list."));
    }

    let mut overrides = 0usize;
    let mut unsafe_override = false;
    for i in 0..zip.len() {
        let Ok(entry) = zip.by_index(i) else { continue };
        let name = entry.name();
        if name.ends_with('/') {
            continue;
        }
        let stripped = name
            .strip_prefix("overrides/")
            .or_else(|| name.strip_prefix("client-overrides/"));
        if let Some(rel) = stripped {
            if safe_relative_path(rel, None).is_none() {
                unsafe_override = true;
            } else {
                overrides += 1;
            }
        }
    }
    if unsafe_override {
        out.problems.push(error("An override file inside the archive uses an unsafe path or blocked file type."));
    }
    if overrides > MAX_OVERRIDE_FILES {
        out.problems.push(error(format!(
            "The archive contains more than {MAX_OVERRIDE_FILES} override files."
        )));
    }
    out.override_count = overrides;

    if out.file_count == 0 && out.override_count == 0 {
        out.problems.push(warning("This modpack does not include any mods or override files."));
    }

    out.installable = !out.problems.iter().any(|p| p.severity == "error");
    ParsedPack {
        inspection: out,
        downloads,
    }
}

pub fn inspect(file_name: &str, bytes: &[u8]) -> MrpackInspection {
    parse_archive(file_name, bytes.len() as u64, Cursor::new(bytes)).inspection
}

fn slug_of(text: &str) -> String {
    let mut out = String::new();
    for c in text.chars() {
        if c.is_ascii_alphanumeric() {
            out.push(c.to_ascii_lowercase());
        } else if !out.ends_with('-') && !out.is_empty() {
            out.push('-');
        }
    }
    let trimmed = out.trim_matches('-').chars().take(20).collect::<String>();
    if trimmed.is_empty() {
        "modpack".to_string()
    } else {
        trimmed
    }
}

fn unique_instance_id(root: &Path, name: &str) -> String {
    let existing = instance::load(root);
    let stamp = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs() % 100_000)
        .unwrap_or(0);
    let base = format!("i-{}-{:x}", slug_of(name), stamp);
    let mut candidate = base.clone();
    let mut n = 2usize;
    while existing.iter().any(|c| c.id == candidate) || game::instance_dir(root, &candidate).exists() {
        candidate = format!("{base}-{n}");
        n += 1;
    }
    candidate
}

fn download_verified(c: &reqwest::blocking::Client, spec: &ParsedDownload, dest: &Path) -> Result<(), String> {
    if let Some(parent) = dest.parent() {
        fs::create_dir_all(parent).map_err(|e| format!("Could not create folder: {e}"))?;
    }
    let part = dest.with_extension("mrpack.part");
    let mut last_err: Option<String> = None;

    for raw_url in &spec.urls {
        let Ok(url) = Url::parse(raw_url) else { continue };
        if !mods::is_allowed_url(&url) {
            continue;
        }
        let resp = match c.get(url).send() {
            Ok(r) => r,
            Err(e) => {
                last_err = Some(mods::net_error(&e));
                continue;
            }
        };
        if !resp.status().is_success() {
            last_err = Some(format!("Download returned HTTP {}", resp.status()));
            continue;
        }
        if !mods::is_allowed_url(resp.url()) {
            last_err = Some("Download redirected to an untrusted host.".to_string());
            continue;
        }
        let limit = spec.file_size.max(MAX_SINGLE_DOWNLOAD_BYTES).min(MAX_SINGLE_DOWNLOAD_BYTES);
        if resp.content_length().is_some_and(|n| n > limit) {
            last_err = Some("A downloaded modpack file exceeded the size limit.".to_string());
            continue;
        }

        let write_attempt = (|| -> Result<(), String> {
            let mut out = File::create(&part).map_err(|e| format!("Could not create file: {e}"))?;
            let mut resp = resp.take(limit + 1);
            let mut h1 = Sha1::new();
            let mut h512 = Sha512::new();
            let mut buf = vec![0u8; 64 * 1024];
            let mut total: u64 = 0;
            loop {
                let n = resp.read(&mut buf).map_err(|e| format!("Download interrupted: {e}"))?;
                if n == 0 {
                    break;
                }
                total += n as u64;
                if total > limit {
                    return Err("A downloaded modpack file exceeded the size limit.".to_string());
                }
                h1.update(&buf[..n]);
                h512.update(&buf[..n]);
                out.write_all(&buf[..n]).map_err(|e| format!("Could not save file: {e}"))?;
            }
            out.flush().map_err(|e| format!("Could not save file: {e}"))?;
            if let Some(expected) = &spec.sha512 {
                if !hex(&h512.finalize()).eq_ignore_ascii_case(expected) {
                    return Err(format!("Checksum mismatch while downloading {}.", spec.rel_path.display()));
                }
            } else if let Some(expected) = &spec.sha1 {
                if !hex(&h1.finalize()).eq_ignore_ascii_case(expected) {
                    return Err(format!("Checksum mismatch while downloading {}.", spec.rel_path.display()));
                }
            }
            Ok(())
        })();

        match write_attempt {
            Ok(()) => {
                fs::rename(&part, dest).map_err(|e| {
                    let _ = fs::remove_file(&part);
                    format!("Could not finish saving {}: {e}", spec.rel_path.display())
                })?;
                return Ok(());
            }
            Err(e) => {
                let _ = fs::remove_file(&part);
                last_err = Some(e);
            }
        }
    }

    Err(last_err.unwrap_or_else(|| format!("Could not download {}.", spec.rel_path.display())))
}

fn extract_overrides(bytes: &[u8], inst_dir: &Path) -> Result<usize, String> {
    let mut zip = zip::ZipArchive::new(Cursor::new(bytes))
        .map_err(|_| "Could not re-open the .mrpack archive.".to_string())?;
    let mut total_written: u64 = 0;
    let mut count = 0usize;

    // Extract common `overrides/` first, then `client-overrides/` so client files take precedence.
    for prefix in ["overrides/", "client-overrides/"] {
        for i in 0..zip.len() {
            let entry = zip.by_index(i).map_err(|_| "Could not read override entry.".to_string())?;
            let name = entry.name().to_string();
            if name.ends_with('/') {
                continue;
            }
            let Some(rel_raw) = name.strip_prefix(prefix) else {
                continue;
            };
            let rel = safe_relative_path(rel_raw, None)
                .ok_or_else(|| format!("Unsafe override path in modpack: {rel_raw}"))?;
            let dest = ensure_clean_join(inst_dir, &rel)?;
            if let Some(parent) = dest.parent() {
                fs::create_dir_all(parent).map_err(|e| format!("Could not create override folder: {e}"))?;
            }
            let mut out = File::create(&dest).map_err(|e| format!("Could not write override file: {e}"))?;
            let mut buf = vec![0u8; 32 * 1024];
            let mut limited = entry.take(MAX_SINGLE_DOWNLOAD_BYTES + 1);
            loop {
                let n = limited.read(&mut buf).map_err(|e| format!("Could not read override file: {e}"))?;
                if n == 0 {
                    break;
                }
                total_written = total_written.saturating_add(n as u64);
                if total_written > MAX_OVERRIDE_TOTAL_BYTES {
                    return Err("Modpack overrides exceed the maximum allowed extraction size.".to_string());
                }
                out.write_all(&buf[..n]).map_err(|e| format!("Could not write override file: {e}"))?;
            }
            count += 1;
        }
    }
    Ok(count)
}

pub fn install(
    root: &Path,
    file_name: &str,
    bytes: &[u8],
    custom_name: Option<&str>,
    icon: Option<u8>,
) -> Result<MrpackInstallResult, String> {
    let parsed = parse_archive(file_name, bytes.len() as u64, Cursor::new(bytes));
    if !parsed.inspection.installable {
        let msg = parsed
            .inspection
            .problems
            .iter()
            .find(|p| p.severity == "error")
            .map(|p| p.message.clone())
            .unwrap_or_else(|| "This .mrpack archive cannot be installed.".to_string());
        return Err(msg);
    }

    let minecraft = parsed
        .inspection
        .minecraft
        .clone()
        .ok_or_else(|| "Missing Minecraft version in modpack.".to_string())?;
    let loader = parsed
        .inspection
        .loader
        .clone()
        .unwrap_or_else(|| "fabric".to_string());
    if loader != "fabric" && loader != "vanilla" {
        return Err("Only Vanilla and Fabric modpacks can be installed right now.".to_string());
    }

    let fallback_name = file_name
        .strip_suffix(".mrpack")
        .or_else(|| file_name.strip_suffix(".MRPACK"))
        .unwrap_or(file_name);
    let raw_name = custom_name
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .or(parsed.inspection.name.as_deref())
        .unwrap_or(fallback_name);
    let clean_name: String = raw_name
        .chars()
        .filter(|c| !c.is_control())
        .take(40)
        .collect::<String>()
        .trim()
        .to_string();
    let final_name = instance::valid_name(if clean_name.is_empty() { "Modpack" } else { &clean_name })?;

    let id = unique_instance_id(root, &final_name);
    let inst_dir = game::instance_dir(root, &id);
    fs::create_dir_all(inst_dir.join("mods")).map_err(|e| format!("Could not create instance folder: {e}"))?;

    let setup_result = (|| -> Result<(usize, usize), String> {
        let client = mods::client()?;
        let mut installed_files = 0usize;
        for spec in &parsed.downloads {
            let dest = ensure_clean_join(&inst_dir, &spec.rel_path)?;
            download_verified(&client, spec, &dest)?;
            installed_files += 1;
        }
        let override_files = extract_overrides(bytes, &inst_dir)?;
        Ok((installed_files, override_files))
    })();

    let (installed_files, override_files) = match setup_result {
        Ok(counts) => counts,
        Err(err) => {
            let _ = fs::remove_dir_all(&inst_dir);
            return Err(err);
        }
    };

    let cfg = InstanceConfig {
        id: id.clone(),
        minecraft,
        loader: loader.clone(),
        loader_version: if loader == "fabric" {
            parsed.inspection.loader_version.clone()
        } else {
            None
        },
        name: final_name,
        icon: icon.unwrap_or(0) % 8,
        java_path: None,
        memory_mb: None,
        game_dir: None,
        jvm_args: String::new(),
        last_played: 0,
        play_time_ms: 0,
        launch_count: 0,
        cloned_from: None,
        optifine: None,
    };

    let saved = match instance::upsert(root, cfg) {
        Ok(s) => s,
        Err(e) => {
            let _ = fs::remove_dir_all(&inst_dir);
            return Err(e);
        }
    };

    let info = game::installed_infos(root).into_iter().find(|i| i.profile_id == saved.id);
    Ok(MrpackInstallResult {
        instance: instance::view(root, &saved, info.as_ref()),
        installed_files,
        override_files,
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn make_mrpack(manifest: Value, extra: &[(&str, &[u8])]) -> Vec<u8> {
        let mut buf = Cursor::new(Vec::new());
        {
            let mut zip = zip::ZipWriter::new(&mut buf);
            let opts = zip::write::SimpleFileOptions::default();
            zip.start_file("modrinth.index.json", opts).unwrap();
            zip.write_all(manifest.to_string().as_bytes()).unwrap();
            for (path, data) in extra {
                zip.start_file(*path, opts).unwrap();
                zip.write_all(data).unwrap();
            }
            zip.finish().unwrap();
        }
        buf.into_inner()
    }

    #[test]
    fn inspects_valid_fabric_mrpack_and_counts_mods_and_overrides() {
        let bytes = make_mrpack(
            json!({
                "formatVersion": 1,
                "game": "minecraft",
                "versionId": "1.2.0",
                "name": "Maple Optimize",
                "summary": "Fast Fabric setup",
                "dependencies": {
                    "minecraft": "1.21.11",
                    "fabric-loader": "0.17.0"
                },
                "files": [
                    {
                        "path": "mods/sodium.jar",
                        "hashes": { "sha512": "abc", "sha1": "def" },
                        "env": { "client": "required", "server": "unsupported" },
                        "downloads": ["https://cdn.modrinth.com/data/A/versions/1/sodium.jar"],
                        "fileSize": 1024
                    },
                    {
                        "path": "mods/server-only.jar",
                        "hashes": { "sha512": "xyz" },
                        "env": { "client": "unsupported", "server": "required" },
                        "downloads": ["https://cdn.modrinth.com/data/B/versions/1/server.jar"],
                        "fileSize": 512
                    }
                ]
            }),
            &[
                ("overrides/config/sodium-options.json", b"{}"),
                ("client-overrides/options.txt", b"fov:90"),
            ],
        );

        let info = inspect("optimize.mrpack", &bytes);
        assert!(info.installable, "{:?}", info.problems);
        assert_eq!(info.name.as_deref(), Some("Maple Optimize"));
        assert_eq!(info.minecraft.as_deref(), Some("1.21.11"));
        assert_eq!(info.loader.as_deref(), Some("fabric"));
        assert_eq!(info.loader_version.as_deref(), Some("0.17.0"));
        assert_eq!(info.file_count, 1);
        assert_eq!(info.mod_count, 1);
        assert_eq!(info.override_count, 2);
        assert_eq!(info.download_bytes, 1024);
    }

    #[test]
    fn rejects_path_traversal_and_unsupported_loaders() {
        let bytes = make_mrpack(
            json!({
                "formatVersion": 1,
                "game": "minecraft",
                "name": "Evil Pack",
                "dependencies": {
                    "minecraft": "1.21.11",
                    "neoforge": "21.1.0"
                },
                "files": [
                    {
                        "path": "../evil.jar",
                        "hashes": { "sha512": "abc" },
                        "downloads": ["https://cdn.modrinth.com/evil.jar"],
                        "fileSize": 100
                    }
                ]
            }),
            &[("overrides/payload.exe", b"mz")],
        );

        let info = inspect("evil.mrpack", &bytes);
        assert!(!info.installable);
        assert_eq!(info.unsupported_loader.as_deref(), Some("NeoForge"));
        assert!(info.problems.len() >= 3);
    }

    #[test]
    fn path_sanitizer_blocks_traversal_and_scripts() {
        assert!(safe_relative_path("mods/sodium.jar", Some(ALLOWED_FILE_ROOTS)).is_some());
        assert!(safe_relative_path("../mods/a.jar", Some(ALLOWED_FILE_ROOTS)).is_none());
        assert!(safe_relative_path("mods\\a.jar", Some(ALLOWED_FILE_ROOTS)).is_none());
        assert!(safe_relative_path("C:/a.jar", None).is_none());
        assert!(safe_relative_path("mods/run.bat", Some(ALLOWED_FILE_ROOTS)).is_none());
        assert!(safe_relative_path("evil/payload.jar", Some(ALLOWED_FILE_ROOTS)).is_none());
    }
}
