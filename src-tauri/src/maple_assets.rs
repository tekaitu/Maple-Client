//! Pre-launch provisioning for Maple Client visual assets (`<gameDir>/maple/assets/`).
//! Keeps `AssetManager.java` fast and 100% functional even on first offline launch:
//! verifies manifest paths, size, and SHA-256 before writing files atomically.

use serde::Deserialize;
use sha2::{Digest, Sha256};
use std::collections::HashSet;
use std::fs;
use std::io::{Cursor, Read};
use std::path::{Path, PathBuf};

/// Embedded uncompressed zip of `assets/maple-client/v1/`, built by `build.rs`.
pub const EMBEDDED_ASSETS_ZIP: &[u8] = include_bytes!(concat!(env!("OUT_DIR"), "/maple-assets-v1.zip"));

const ALLOWED_CATEGORIES: &[&str] = &[
    "textures",
    "icons",
    "backgrounds",
    "fonts",
    "animations",
    "illustrations",
];

const ALLOWED_EXTENSIONS: &[&str] = &[".png", ".webp", ".ttf", ".otf", ".json", ".mcmeta", ".gif"];
const FORBIDDEN_EXTENSIONS: &[&str] = &[
    ".jar", ".class", ".exe", ".dll", ".so", ".bat", ".cmd", ".ps1", ".sh", ".zip", ".7z", ".rar", ".js", ".py",
];
const MAX_MANIFEST_BYTES: usize = 256 * 1024;
const MAX_ASSET_BYTES: usize = 16 * 1024 * 1024;

#[derive(Debug, Default, PartialEq, Eq)]
pub struct AssetSyncReport {
    pub written: usize,
    pub verified: usize,
    pub skipped: usize,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct AssetManifest {
    manifest_version: u32,
    assets: Vec<ManifestEntry>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct ManifestEntry {
    id: String,
    path: String,
    sha256: String,
    size: u64,
    #[serde(default)]
    required: bool,
}

pub fn sha256_hex(bytes: &[u8]) -> String {
    let digest = Sha256::digest(bytes);
    let mut hex = String::with_capacity(64);
    for b in digest {
        use std::fmt::Write;
        let _ = write!(&mut hex, "{b:02x}");
    }
    hex
}

pub fn validate_relative_path(rel: &str) -> Result<(), String> {
    if rel.trim().is_empty() || rel.starts_with('/') || rel.contains('\\') || rel.contains(':') || rel.contains("..") {
        return Err(format!("Unsafe relative asset path: {rel}"));
    }
    let parts: Vec<&str> = rel.split('/').collect();
    if parts.len() < 2 || !ALLOWED_CATEGORIES.contains(&parts[0]) {
        return Err(format!("Unknown asset category in path: {rel}"));
    }
    for part in &parts {
        if part.trim().is_empty() || *part == "." || *part == ".." {
            return Err(format!("Unsafe path component in asset path: {rel}"));
        }
    }
    let lower = rel.to_ascii_lowercase();
    if FORBIDDEN_EXTENSIONS.iter().any(|ext| lower.ends_with(ext)) {
        return Err(format!("Forbidden asset extension: {rel}"));
    }
    if !ALLOWED_EXTENSIONS.iter().any(|ext| lower.ends_with(ext)) {
        return Err(format!("Unsupported asset file type: {rel}"));
    }
    Ok(())
}

/// Ensures `<gameDir>/maple/assets/` has verified Maple v1 artwork and fonts before launch.
pub fn prepare_assets(game_dir: &Path) -> Result<AssetSyncReport, String> {
    prepare_assets_from_zip(game_dir, EMBEDDED_ASSETS_ZIP)
}

pub fn prepare_assets_from_zip(game_dir: &Path, zip_bytes: &[u8]) -> Result<AssetSyncReport, String> {
    if zip_bytes.is_empty() {
        return Ok(AssetSyncReport::default());
    }
    let cursor = Cursor::new(zip_bytes);
    let mut archive = zip::ZipArchive::new(cursor)
        .map_err(|e| format!("Embedded Maple assets archive is invalid: {e}"))?;
    if archive.is_empty() {
        return Ok(AssetSyncReport::default());
    }

    let manifest_bytes = read_zip_entry(&mut archive, "manifest.json", MAX_MANIFEST_BYTES)?
        .ok_or_else(|| "Embedded Maple assets archive is missing manifest.json.".to_string())?;
    let manifest: AssetManifest = serde_json::from_slice(&manifest_bytes)
        .map_err(|e| format!("Embedded Maple assets manifest is invalid: {e}"))?;
    if manifest.manifest_version != 1 {
        return Err(format!("Unsupported Maple asset manifest version {}", manifest.manifest_version));
    }

    let root = game_dir.join("maple").join("assets");
    fs::create_dir_all(&root).map_err(|e| format!("Could not create Maple assets directory: {e}"))?;
    for category in ALLOWED_CATEGORIES {
        fs::create_dir_all(root.join(category))
            .map_err(|e| format!("Could not create Maple asset category folder: {e}"))?;
    }

    let mut seen_ids = HashSet::new();
    let mut report = AssetSyncReport::default();

    for entry in &manifest.assets {
        if entry.id.trim().is_empty() {
            return Err("Maple asset manifest contains an empty asset id.".to_string());
        }
        if !seen_ids.insert(entry.id.as_str()) {
            return Err(format!("Duplicate asset id in manifest: {}", entry.id));
        }
        validate_relative_path(&entry.path)?;
        let expected_sha = entry.sha256.trim().to_ascii_lowercase();
        if expected_sha.len() != 64 || !expected_sha.bytes().all(|b| b.is_ascii_hexdigit()) {
            return Err(format!("Invalid SHA-256 checksum for asset {}", entry.id));
        }
        let dest = safe_join(&root, &entry.path)?;

        if is_valid_installed(&dest, entry.size, &expected_sha) {
            report.verified += 1;
            continue;
        }

        match read_zip_entry(&mut archive, &entry.path, MAX_ASSET_BYTES)? {
            Some(bytes) => {
                if bytes.len() as u64 != entry.size || sha256_hex(&bytes) != expected_sha {
                    return Err(format!("Embedded asset {} failed SHA-256 verification.", entry.id));
                }
                write_atomically(&dest, &bytes)?;
                report.written += 1;
            }
            None => {
                if entry.required {
                    return Err(format!("Required Maple asset {} missing from embedded pack.", entry.id));
                }
                report.skipped += 1;
            }
        }
    }

    let manifest_dest = root.join("manifest.json");
    let manifest_unchanged = fs::read(&manifest_dest)
        .map(|existing| existing == manifest_bytes)
        .unwrap_or(false);
    if !manifest_unchanged {
        write_atomically(&manifest_dest, &manifest_bytes)?;
    }
    Ok(report)
}

fn safe_join(root: &Path, relative: &str) -> Result<PathBuf, String> {
    let mut path = root.to_path_buf();
    for part in relative.split('/') {
        path.push(part);
    }
    Ok(path)
}

fn read_zip_entry(
    archive: &mut zip::ZipArchive<Cursor<&[u8]>>,
    name: &str,
    max_bytes: usize,
) -> Result<Option<Vec<u8>>, String> {
    let entry = match archive.by_name(name) {
        Ok(file) => file,
        Err(zip::result::ZipError::FileNotFound) => return Ok(None),
        Err(e) => return Err(format!("Failed reading embedded asset {name}: {e}")),
    };
    let mut buf = Vec::new();
    entry
        .take((max_bytes + 1) as u64)
        .read_to_end(&mut buf)
        .map_err(|e| format!("Failed decompressing embedded asset {name}: {e}"))?;
    if buf.len() > max_bytes {
        return Err(format!("Embedded asset {name} exceeds size limit"));
    }
    Ok(Some(buf))
}

fn is_valid_installed(path: &Path, expected_size: u64, expected_sha256: &str) -> bool {
    let Ok(meta) = fs::symlink_metadata(path) else {
        return false;
    };
    if meta.file_type().is_symlink() || !meta.is_file() || meta.len() != expected_size {
        return false;
    }
    fs::read(path)
        .map(|bytes| sha256_hex(&bytes) == expected_sha256)
        .unwrap_or(false)
}

fn write_atomically(dest: &Path, bytes: &[u8]) -> Result<(), String> {
    if let Some(parent) = dest.parent() {
        fs::create_dir_all(parent).map_err(|e| format!("Could not create asset folder: {e}"))?;
    }
    let file_name = dest
        .file_name()
        .and_then(|s| s.to_str())
        .ok_or_else(|| "Invalid asset filename".to_string())?;
    let part = dest.with_file_name(format!("{file_name}.part"));
    fs::write(&part, bytes).map_err(|e| format!("Could not stage Maple asset: {e}"))?;
    fs::rename(&part, dest).map_err(|e| {
        let _ = fs::remove_file(&part);
        format!("Could not install Maple asset: {e}")
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;

    fn build_zip(files: &[(&str, &[u8])]) -> Vec<u8> {
        let mut cursor = Cursor::new(Vec::new());
        {
            let mut zip = zip::ZipWriter::new(&mut cursor);
            let options = zip::write::SimpleFileOptions::default();
            for (name, content) in files {
                zip.start_file(name, options).unwrap();
                zip.write_all(content).unwrap();
            }
            zip.finish().unwrap();
        }
        cursor.into_inner()
    }

    fn manifest_for(entries: &[(&str, &str, &[u8], bool)]) -> Vec<u8> {
        let assets: Vec<serde_json::Value> = entries
            .iter()
            .map(|(id, path, bytes, required)| {
                serde_json::json!({
                    "id": id,
                    "path": path,
                    "version": "1.0.0",
                    "url": format!("https://raw.githubusercontent.com/tekaitu/Maple-Client/main/assets/maple-client/v1/{path}"),
                    "sha256": sha256_hex(bytes),
                    "size": bytes.len(),
                    "required": required,
                })
            })
            .collect();
        serde_json::to_vec(&serde_json::json!({
            "manifestVersion": 1,
            "assets": assets,
        }))
        .unwrap()
    }

    #[test]
    fn installs_verified_assets_then_skips_unchanged_and_repairs_corruption() {
        let game_dir = tempfile::tempdir().unwrap();
        let mark_bytes = b"fake-png-maple-mark";
        let bg_bytes = b"fake-png-main-menu";
        let manifest = manifest_for(&[
            ("maple-mark", "icons/maple-mark.png", mark_bytes, true),
            ("main-menu-ambient", "backgrounds/main-menu-ambient.png", bg_bytes, true),
        ]);
        let zip = build_zip(&[
            ("manifest.json", &manifest),
            ("icons/maple-mark.png", mark_bytes),
            ("backgrounds/main-menu-ambient.png", bg_bytes),
        ]);

        let first = prepare_assets_from_zip(game_dir.path(), &zip).unwrap();
        assert_eq!(first, AssetSyncReport { written: 2, verified: 0, skipped: 0 });
        assert!(game_dir.path().join("maple/assets/manifest.json").is_file());

        let second = prepare_assets_from_zip(game_dir.path(), &zip).unwrap();
        assert_eq!(second, AssetSyncReport { written: 0, verified: 2, skipped: 0 });

        // Corrupt one installed file and confirm repair restores byte-for-byte fidelity.
        let installed_mark = game_dir.path().join("maple/assets/icons/maple-mark.png");
        fs::write(&installed_mark, b"corrupted").unwrap();
        let repaired = prepare_assets_from_zip(game_dir.path(), &zip).unwrap();
        assert_eq!(repaired, AssetSyncReport { written: 1, verified: 1, skipped: 0 });
        assert_eq!(fs::read(&installed_mark).unwrap(), mark_bytes);
    }

    #[test]
    fn rejects_path_traversal_in_manifest() {
        let game_dir = tempfile::tempdir().unwrap();
        let bytes = b"bad";
        let manifest = manifest_for(&[("evil", "icons/../escape.png", bytes, true)]);
        let zip = build_zip(&[("manifest.json", &manifest)]);
        assert!(prepare_assets_from_zip(game_dir.path(), &zip).is_err());
    }

    #[test]
    fn handles_empty_archive_gracefully() {
        let game_dir = tempfile::tempdir().unwrap();
        let empty = build_zip(&[]);
        assert_eq!(
            prepare_assets_from_zip(game_dir.path(), &empty).unwrap(),
            AssetSyncReport::default()
        );
    }
}
