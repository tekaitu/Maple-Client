//! Maple Core (`maple_core`): mandatory built-in Fabric mod managed automatically by
//! Maple Launcher. Separate from third-party user mods: cannot be disabled or removed
//! through mod management, verified via SHA-256 and `fabric.mod.json` compatibility before
//! every Fabric launch, and automatically repaired or explained cleanly on mismatch.

use crate::mod_upload::matches_range;
use crate::mods::{self, Provider};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::fs;
use std::io::{Cursor, Read};
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex};

/// What the build found of Maple: the bundle with the mod files of all releases (made by the `bundle` task in
/// `fabric-mod/versions/ports`), a single mod file, or nothing. Use [`embedded_for`].
pub const EMBEDDED: &[u8] = include_bytes!(concat!(env!("OUT_DIR"), "/maple-core.jar"));
/// Canonical built-in Core file name inside an instance's `mods` directory.
pub const CORE_FILE_NAME: &str = "maple-core.jar";
/// Legacy Cirrus file name automatically replaced on upgrade.
pub const LEGACY_FILE_NAME: &str = "cirrus-client-fabric.jar";
/// Backward-compatible alias.
pub const FILE_NAME: &str = CORE_FILE_NAME;
/// Built-in mod IDs protected across third-party mod management and uploads.
pub const CORE_MOD_IDS: &[&str] = &["maple_core", "maple_client_legacy", "cirrus_fabric"];

/// Shown when this launcher was built without the mod, so there is nothing to install or repair.
pub const NOT_BUNDLED_MESSAGE: &str = "This copy of the launcher was built without the Maple mod, so Minecraft would start without Maple. Install the official launcher again, or choose Vanilla to play without Maple.";

#[derive(Debug, PartialEq, Eq)]
pub enum SyncOutcome {
    /// Neither a cached/external jar nor a bundled jar is available.
    NotBundled,
    /// The installed copy already matched the verified bytes.
    Unchanged,
    /// A new, repaired, or migrated copy was written atomically.
    Written,
}

#[derive(Serialize, Deserialize, Clone, Debug, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct CoreCacheManifest {
    pub version: String,
    pub minecraft: String,
    pub min_fabric_loader: Option<String>,
    pub sha256: String,
    pub file_name: String,
    pub updated_at: String,
}

#[derive(Debug, Clone, PartialEq)]
pub struct CoreMetadata {
    pub mod_id: String,
    pub name: String,
    pub version: String,
    pub minecraft_range: Option<String>,
    pub loader_range: Option<String>,
    pub sha256: String,
}

#[derive(Serialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct CoreStatus {
    pub bundled: bool,
    pub installed: bool,
    pub verified: bool,
    pub compatible: bool,
    pub fabric_api_present: bool,
    pub mod_id: Option<String>,
    pub version: Option<String>,
    pub minecraft_range: Option<String>,
    pub sha256: Option<String>,
    /// `"ready"`, `"needsRepair"`, `"incompatible"`, or `"notBundled"`.
    pub status: &'static str,
    pub message: String,
}

pub fn is_bundled() -> bool {
    !EMBEDDED.is_empty()
}

/// The bundled mod file for a release; empty when there is none.
pub fn embedded_for(minecraft: &str) -> Arc<Vec<u8>> {
    // The interface asks for the state of an instance often, and always for the same one.
    static LAST: Mutex<Option<(String, Arc<Vec<u8>>)>> = Mutex::new(None);
    let mut last = LAST.lock().unwrap_or_else(|poisoned| poisoned.into_inner());
    if let Some((_, jar)) = last.as_ref().filter(|(known, _)| known == minecraft) {
        return jar.clone();
    }
    let jar = Arc::new(from_bundle(EMBEDDED, minecraft));
    *last = Some((minecraft.to_string(), jar.clone()));
    jar
}

/// Puts the mod file of a release together. The mod files share most of what is in them, so the bundle holds every
/// content once, and `builds.json` lists the names and contents of each file. The contents stay compressed on the way.
fn from_bundle(bundle: &[u8], minecraft: &str) -> Vec<u8> {
    let Ok(mut zip) = zip::ZipArchive::new(Cursor::new(bundle)) else { return bundle.to_vec() };
    let Ok(list) = zip.by_name("builds.json") else { return bundle.to_vec() };
    type Builds = std::collections::HashMap<String, Vec<(String, u32)>>;
    let Ok(builds) = serde_json::from_reader::<_, Builds>(list) else { return Vec::new() };
    let Some(files) = crate::releases::find(minecraft).and_then(|r| builds.get(&r.build)) else { return Vec::new() };
    let mut jar = zip::ZipWriter::new(Cursor::new(Vec::new()));
    for (name, content) in files {
        let Ok(entry) = zip.by_name(&format!("files/{content}")) else { return Vec::new() };
        if jar.raw_copy_file_rename(entry, name.as_str()).is_err() {
            return Vec::new();
        }
    }
    jar.finish().map(Cursor::into_inner).unwrap_or_default()
}

/// Whether Maple's mod file for this release needs Fabric API beside it.
fn needs_fabric_api(minecraft: &str) -> bool {
    crate::releases::find(minecraft).map_or(true, |r| r.needs_fabric_api())
}

pub fn is_core_mod_id(id: &str) -> bool {
    let trimmed = id.trim().to_ascii_lowercase();
    CORE_MOD_IDS.iter().any(|core| *core == trimmed)
}

pub fn is_core_file_name(file_name: &str) -> bool {
    let lower = file_name.trim().to_ascii_lowercase();
    let base = lower.strip_suffix(mods::DISABLED_SUFFIX).unwrap_or(&lower);
    base == CORE_FILE_NAME || base == LEGACY_FILE_NAME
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

fn read_range(value: Option<&serde_json::Value>) -> Option<String> {
    match value? {
        serde_json::Value::String(s) => {
            let trimmed = s.trim();
            (!trimmed.is_empty()).then(|| trimmed.to_string())
        }
        serde_json::Value::Array(list) => {
            let parts: Vec<&str> = list
                .iter()
                .filter_map(serde_json::Value::as_str)
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .collect();
            (!parts.is_empty()).then(|| parts.join(" || "))
        }
        _ => None,
    }
}

/// Validates a Core JAR buffer as a zip containing `fabric.mod.json` with a Core mod id.
pub fn inspect_core_bytes(bytes: &[u8]) -> Result<CoreMetadata, String> {
    if bytes.is_empty() {
        return Err("Maple Core package is empty.".to_string());
    }
    let cursor = Cursor::new(bytes);
    let mut zip = zip::ZipArchive::new(cursor)
        .map_err(|_| "Maple Core archive is corrupted or not a valid JAR file.".to_string())?;
    let entry = zip
        .by_name("fabric.mod.json")
        .map_err(|_| "Maple Core archive is missing fabric.mod.json.".to_string())?;
    let mut meta_bytes = Vec::new();
    entry
        .take(512 * 1024)
        .read_to_end(&mut meta_bytes)
        .map_err(|_| "Could not read Maple Core metadata.".to_string())?;
    let json: serde_json::Value =
        serde_json::from_slice(&meta_bytes).map_err(|_| "Maple Core fabric.mod.json is invalid JSON.".to_string())?;
    let mod_id = json
        .get("id")
        .and_then(serde_json::Value::as_str)
        .map(str::trim)
        .unwrap_or("")
        .to_string();
    if !is_core_mod_id(&mod_id) {
        return Err(format!("Unexpected built-in mod id “{mod_id}”; expected Maple Core."));
    }
    let name = json
        .get("name")
        .and_then(serde_json::Value::as_str)
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "Maple Core".to_string());
    let version = json
        .get("version")
        .and_then(serde_json::Value::as_str)
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "unknown".to_string());
    let depends = json.get("depends");
    let minecraft_range = read_range(depends.and_then(|d| d.get("minecraft")));
    let loader_range = read_range(depends.and_then(|d| d.get("fabricloader").or_else(|| d.get("fabric-loader"))));

    Ok(CoreMetadata {
        mod_id,
        name,
        version,
        minecraft_range,
        loader_range,
        sha256: sha256_hex(bytes),
    })
}

pub fn is_compatible_mc(meta: &CoreMetadata, minecraft: &str) -> bool {
    match meta.minecraft_range.as_deref() {
        Some(range) => matches_range(range, minecraft),
        None => true,
    }
}

/// Resolves the authoritative Core bytes for `minecraft`: checks signed/verified cache on disk
/// first only when its manifest SHA-256 matches and it is strictly newer than the compile-time
/// bundled JAR (or when no JAR is bundled), falling back to the compile-time bundled JAR.
pub fn resolve_source_bytes(cache_dir: Option<&Path>, minecraft: &str) -> Result<Option<Vec<u8>>, String> {
    resolve_source_bytes_with_embedded(cache_dir, minecraft, &embedded_for(minecraft))
}

pub fn resolve_source_bytes_with_embedded(
    cache_dir: Option<&Path>,
    minecraft: &str,
    embedded: &[u8],
) -> Result<Option<Vec<u8>>, String> {
    let embedded_meta = (!embedded.is_empty())
        .then(|| inspect_core_bytes(embedded).ok())
        .flatten();

    if let Some(dir) = cache_dir {
        let mc_dir = dir.join(minecraft);
        let jar_path = mc_dir.join(CORE_FILE_NAME);
        let manifest_path = mc_dir.join("core-manifest.json");
        if jar_path.is_file() {
            if let Ok(bytes) = fs::read(&jar_path) {
                if let Ok(meta) = inspect_core_bytes(&bytes) {
                    let hash_ok = fs::read_to_string(&manifest_path)
                        .ok()
                        .and_then(|s| serde_json::from_str::<CoreCacheManifest>(&s).ok())
                        .map(|m| m.sha256.eq_ignore_ascii_case(&meta.sha256))
                        .unwrap_or(false);
                    let newer_than_embedded = match embedded_meta.as_ref() {
                        Some(emb) => crate::updater::is_newer(&meta.version, &emb.version),
                        None => true,
                    };
                    if hash_ok && is_compatible_mc(&meta, minecraft) && newer_than_embedded {
                        return Ok(Some(bytes));
                    }
                }
            }
        }
    }
    if embedded.is_empty() {
        return Ok(None);
    }
    Ok(Some(embedded.to_vec()))
}

fn cleanup_legacy_and_disabled(mods_dir: &Path) {
    for stale in [
        format!("{CORE_FILE_NAME}{}", mods::DISABLED_SUFFIX),
        LEGACY_FILE_NAME.to_string(),
        format!("{LEGACY_FILE_NAME}{}", mods::DISABLED_SUFFIX),
    ] {
        let path = mods_dir.join(stale);
        if path.is_file() {
            let _ = fs::remove_file(path);
        }
    }
    // Remove any renamed third-party-looking copies claiming a Core mod ID (except canonical CORE_FILE_NAME).
    if let Ok(entries) = fs::read_dir(mods_dir) {
        for entry in entries.flatten() {
            let name = entry.file_name().to_string_lossy().to_string();
            let lower = name.to_ascii_lowercase();
            if lower == CORE_FILE_NAME {
                continue;
            }
            if lower.ends_with(".jar") || lower.ends_with(".jar.disabled") {
                let meta = mods::read_meta(&entry.path());
                if meta.id.as_deref().map(is_core_mod_id).unwrap_or(false) {
                    let _ = fs::remove_file(entry.path());
                }
            }
        }
    }
}

/// Low-level sync kept compatible with unit tests; writes `bytes` atomically as `maple-core.jar`
/// and cleans up legacy/disabled copies.
pub fn sync(mods_dir: &Path, bytes: &[u8]) -> Result<SyncOutcome, String> {
    if bytes.is_empty() {
        return Ok(SyncOutcome::NotBundled);
    }
    fs::create_dir_all(mods_dir).map_err(|e| format!("Could not create the mods folder: {e}"))?;
    cleanup_legacy_and_disabled(mods_dir);

    let target = mods_dir.join(CORE_FILE_NAME);
    if fs::read(&target).map(|existing| existing == bytes).unwrap_or(false) {
        return Ok(SyncOutcome::Unchanged);
    }
    let partial = mods_dir.join(format!("{CORE_FILE_NAME}.part"));
    fs::write(&partial, bytes).map_err(|e| format!("Could not write Maple Core: {e}"))?;
    fs::rename(&partial, &target).map_err(|e| {
        let _ = fs::remove_file(&partial);
        format!("Could not install Maple Core: {e}")
    })?;
    Ok(SyncOutcome::Written)
}

/// Validates Core bytes (when real zip metadata is present) and refuses installing an
/// incompatible build onto a mismatched Minecraft version.
pub fn sync_verified(mods_dir: &Path, minecraft: &str, bytes: &[u8]) -> Result<SyncOutcome, String> {
    if bytes.is_empty() {
        return Ok(SyncOutcome::NotBundled);
    }
    let meta = inspect_core_bytes(bytes)?;
    if !is_compatible_mc(&meta, minecraft) {
        // Ensure no incompatible Core jar stays behind to crash Fabric Loader.
        for candidate in [CORE_FILE_NAME, LEGACY_FILE_NAME] {
            let p = mods_dir.join(candidate);
            if p.is_file() {
                let _ = fs::remove_file(p);
            }
        }
        return Err(format!(
            "Maple Core {} targets Minecraft {} and is not compatible with Minecraft {}. Switch this instance to a compatible version before launching.",
            meta.version,
            meta.minecraft_range.as_deref().unwrap_or("unknown"),
            minecraft
        ));
    }
    sync(mods_dir, bytes)
}

/// True when some Fabric API jar (enabled) is already in the folder.
pub fn has_fabric_api(mods_dir: &Path) -> bool {
    fs::read_dir(mods_dir)
        .map(|entries| {
            entries.flatten().any(|e| {
                let name = e.file_name().to_string_lossy().to_ascii_lowercase();
                if !name.ends_with(".jar") {
                    return false;
                }
                if name.starts_with("fabric-api-") {
                    return true;
                }
                mods::read_meta(&e.path())
                    .id
                    .as_deref()
                    .map(|id| id.eq_ignore_ascii_case("fabric-api"))
                    .unwrap_or(false)
            })
        })
        .unwrap_or(false)
}

fn enable_disabled_fabric_api(mods_dir: &Path) -> bool {
    let Ok(entries) = fs::read_dir(mods_dir) else { return false };
    for entry in entries.flatten() {
        let name = entry.file_name().to_string_lossy().to_string();
        let lower = name.to_ascii_lowercase();
        if lower.starts_with("fabric-api-") && lower.ends_with(".jar.disabled") {
            let target = mods_dir.join(&name[..name.len() - mods::DISABLED_SUFFIX.len()]);
            if !target.exists() && fs::rename(entry.path(), &target).is_ok() {
                return true;
            }
        }
    }
    false
}

/// Inspects the installed & available Maple Core state for an instance without modifying files.
pub fn status(mods_dir: &Path, cache_dir: Option<&Path>, minecraft: &str) -> CoreStatus {
    let source = resolve_source_bytes(cache_dir, minecraft).ok().flatten();
    let fabric_api_present = !needs_fabric_api(minecraft) || has_fabric_api(mods_dir);
    let installed_path = mods_dir.join(CORE_FILE_NAME);
    let installed_bytes = fs::read(&installed_path).ok();

    let Some(ref src) = source else {
        return CoreStatus {
            bundled: false,
            installed: installed_bytes.is_some(),
            verified: false,
            compatible: false,
            fabric_api_present,
            mod_id: None,
            version: None,
            minecraft_range: None,
            sha256: None,
            status: "notBundled",
            message: NOT_BUNDLED_MESSAGE.to_string(),
        };
    };

    let Ok(src_meta) = inspect_core_bytes(src) else {
        return CoreStatus {
            bundled: true,
            installed: installed_bytes.is_some(),
            verified: false,
            compatible: false,
            fabric_api_present,
            mod_id: None,
            version: None,
            minecraft_range: None,
            sha256: Some(sha256_hex(src)),
            status: "needsRepair",
            message: "The built-in Maple Core package failed integrity validation.".to_string(),
        };
    };

    let compatible = is_compatible_mc(&src_meta, minecraft);
    if !compatible {
        return CoreStatus {
            bundled: true,
            installed: installed_bytes.is_some(),
            verified: false,
            compatible: false,
            fabric_api_present,
            mod_id: Some(src_meta.mod_id),
            version: Some(src_meta.version),
            minecraft_range: src_meta.minecraft_range.clone(),
            sha256: Some(src_meta.sha256),
            status: "incompatible",
            message: format!(
                "Maple Core targets Minecraft {} (this instance is {}).",
                src_meta.minecraft_range.as_deref().unwrap_or("unknown"),
                minecraft
            ),
        };
    }

    let hash_matches = installed_bytes
        .as_deref()
        .map(|b| sha256_hex(b) == src_meta.sha256)
        .unwrap_or(false);
    let legacy_disabled = mods_dir.join(format!("{CORE_FILE_NAME}{}", mods::DISABLED_SUFFIX)).is_file()
        || mods_dir.join(LEGACY_FILE_NAME).is_file();

    let ready = hash_matches && fabric_api_present && !legacy_disabled;
    CoreStatus {
        bundled: true,
        installed: installed_bytes.is_some(),
        verified: hash_matches,
        compatible: true,
        fabric_api_present,
        mod_id: Some(src_meta.mod_id),
        version: Some(src_meta.version),
        minecraft_range: src_meta.minecraft_range,
        sha256: Some(src_meta.sha256),
        status: if ready { "ready" } else { "needsRepair" },
        message: if ready {
            "Maple Core is verified and active.".to_string()
        } else if !hash_matches {
            "Maple Core is missing or modified and will be repaired before launch.".to_string()
        } else {
            "Fabric API required by Maple Core is missing and will be restored.".to_string()
        },
    }
}

/// Everything a Fabric launch needs for Maple Core. Blocking; call from a worker thread.
pub fn prepare_with_cache(mods_dir: &Path, cache_dir: Option<&Path>, minecraft: &str) -> Result<(), String> {
    prepare_with_embedded(mods_dir, cache_dir, minecraft, &embedded_for(minecraft))
}

fn prepare_with_embedded(
    mods_dir: &Path,
    cache_dir: Option<&Path>,
    minecraft: &str,
    embedded: &[u8],
) -> Result<(), String> {
    let Some(bytes) = resolve_source_bytes_with_embedded(cache_dir, minecraft, embedded)? else {
        // Starting anyway would open plain Fabric without a word about the missing Maple features.
        return Err(NOT_BUNDLED_MESSAGE.to_string());
    };
    sync_verified(mods_dir, minecraft, &bytes)?;
    if needs_fabric_api(minecraft) && !has_fabric_api(mods_dir) && !enable_disabled_fabric_api(mods_dir) {
        mods::install(Provider::Modrinth, "fabric-api", minecraft, mods_dir, None).map_err(|e| {
            format!("Maple Core requires Fabric API and could not download it ({e}). Check your internet connection and try again.")
        })?;
    }
    Ok(())
}

/// Backward-compatible launcher helper when no Core update cache folder is passed.
pub fn prepare(mods_dir: &Path, minecraft: &str) -> Result<(), String> {
    prepare_with_cache(mods_dir, None, minecraft)
}

/// Repairs/restores Maple Core and returns the refreshed CoreStatus.
pub fn repair(mods_dir: &Path, cache_dir: Option<&Path>, minecraft: &str) -> Result<CoreStatus, String> {
    prepare_with_cache(mods_dir, cache_dir, minecraft)?;
    Ok(status(mods_dir, cache_dir, minecraft))
}

/// Stores a newly downloaded verified Core JAR into the local cache (`cache_dir/<mc>/maple-core.jar`),
/// keeping the prior verified JAR as `maple-core.jar.bak` for rollback.
pub fn write_cached_core(
    cache_dir: &Path,
    minecraft: &str,
    bytes: &[u8],
    manifest: &CoreCacheManifest,
) -> Result<PathBuf, String> {
    let meta = inspect_core_bytes(bytes)?;
    if !meta.sha256.eq_ignore_ascii_case(&manifest.sha256) {
        return Err("Downloaded Maple Core SHA-256 checksum does not match its manifest.".to_string());
    }
    if !is_compatible_mc(&meta, minecraft) {
        return Err(format!("Downloaded Maple Core is not compatible with Minecraft {minecraft}."));
    }
    let dir = cache_dir.join(minecraft);
    fs::create_dir_all(&dir).map_err(|e| format!("Could not create Core cache folder: {e}"))?;
    let target = dir.join(CORE_FILE_NAME);
    let backup = dir.join(format!("{CORE_FILE_NAME}.bak"));
    let part = dir.join(format!("{CORE_FILE_NAME}.part"));
    fs::write(&part, bytes).map_err(|e| format!("Could not stage Maple Core update: {e}"))?;
    if target.is_file() {
        let _ = fs::copy(&target, &backup);
    }
    fs::rename(&part, &target).map_err(|e| {
        let _ = fs::remove_file(&part);
        format!("Could not install Maple Core update: {e}")
    })?;
    let manifest_part = dir.join("core-manifest.json.part");
    let manifest_target = dir.join("core-manifest.json");
    let manifest_json = serde_json::to_string_pretty(manifest).map_err(|e| e.to_string())?;
    fs::write(&manifest_part, manifest_json).map_err(|e| format!("Could not write Core manifest: {e}"))?;
    let _ = fs::rename(&manifest_part, &manifest_target);
    Ok(target)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;

    fn fake_core_jar(id: &str, version: &str, mc_range: &str) -> Vec<u8> {
        let mut cursor = Cursor::new(Vec::new());
        {
            let mut zip = zip::ZipWriter::new(&mut cursor);
            let options = zip::write::SimpleFileOptions::default();
            zip.start_file("fabric.mod.json", options).unwrap();
            let json = serde_json::json!({
                "schemaVersion": 1,
                "id": id,
                "version": version,
                "name": "Maple Core",
                "depends": {
                    "minecraft": mc_range,
                    "fabricloader": ">=0.20.1"
                }
            })
            .to_string();
            zip.write_all(json.as_bytes()).unwrap();
            zip.finish().unwrap();
        }
        cursor.into_inner()
    }

    /// A bundle as the mod's `bundle` task writes it.
    fn fake_bundle() -> Vec<u8> {
        let mut zip = zip::ZipWriter::new(Cursor::new(Vec::new()));
        let mut put = |name: &str, text: &str| {
            zip.start_file(name, zip::write::SimpleFileOptions::default()).unwrap();
            zip.write_all(text.as_bytes()).unwrap();
        };
        put("files/0", r#"{"id":"maple_core","version":"0.1.0","depends":{"minecraft":["1.21.11"]}}"#);
        put("files/1", "shared");
        put("files/2", r#"{"id":"maple_client_legacy","version":"0.1.0","depends":{"minecraft":[">=1.12 <=1.12.2"]}}"#);
        put(
            "builds.json",
            r#"{"1.21.11":[["fabric.mod.json",0],["core/A.class",1]],"1.12.2":[["fabric.mod.json",2],["core/A.class",1]]}"#,
        );
        zip.finish().unwrap().into_inner()
    }

    #[test]
    fn each_release_gets_its_own_mod_file_from_the_bundle() {
        let bundle = fake_bundle();
        let jar = from_bundle(&bundle, "1.12.1");
        let meta = inspect_core_bytes(&jar).unwrap();
        assert_eq!(meta.mod_id, "maple_client_legacy");
        assert!(is_compatible_mc(&meta, "1.12.1") && !is_compatible_mc(&meta, "1.21.11"));
        let mut zip = zip::ZipArchive::new(Cursor::new(&jar)).unwrap();
        assert_eq!(std::io::read_to_string(zip.by_name("core/A.class").unwrap()).unwrap(), "shared");
        assert_eq!(jar, from_bundle(&bundle, "1.12.2"), "always the same bytes, or the file would be repaired on every start");
        assert!(from_bundle(&bundle, "1.20.1").is_empty(), "a release this bundle has no mod file for");
        let single = fake_core_jar("maple_core", "0.1.0", "1.21.11");
        assert_eq!(from_bundle(&single, "1.21.11"), single, "a build with one mod file");
    }

    #[test]
    fn old_releases_do_not_ask_for_fabric_api() {
        let mods = tempfile::tempdir().unwrap();
        let jar = from_bundle(&fake_bundle(), "1.12.2");
        prepare_with_embedded(mods.path(), None, "1.12.2", &jar).unwrap();
        assert!(mods.path().join(CORE_FILE_NAME).is_file());
    }

    /// Runs when the launcher is built with the real bundle, as releases are.
    #[test]
    fn the_real_bundle_covers_every_listed_release() {
        if zip::ZipArchive::new(Cursor::new(EMBEDDED)).map_or(true, |zip| zip.index_for_name("builds.json").is_none()) {
            return;
        }
        for release in crate::releases::all() {
            let meta = inspect_core_bytes(&embedded_for(&release.minecraft)).unwrap_or_else(|e| panic!("{}: {e}", release.minecraft));
            assert!(is_compatible_mc(&meta, &release.minecraft), "{} got a file for {:?}", release.minecraft, meta.minecraft_range);
        }
    }

    #[test]
    fn nothing_is_written_when_no_jar_is_embedded() {
        let dir = tempfile::tempdir().unwrap();
        assert_eq!(sync(dir.path(), &[]).unwrap(), SyncOutcome::NotBundled);
        assert!(!dir.path().join(CORE_FILE_NAME).exists());
    }

    #[test]
    fn a_launcher_without_the_mod_refuses_instead_of_starting_plain_fabric() {
        let dir = tempfile::tempdir().unwrap();
        let err = prepare_with_embedded(dir.path(), None, "1.21.11", &[]).unwrap_err();
        assert!(err.contains("without the Maple mod"), "{err}");
    }

    #[test]
    fn a_verified_downloaded_core_is_enough_without_a_bundled_one() {
        let cache = tempfile::tempdir().unwrap();
        let mods = tempfile::tempdir().unwrap();
        fs::write(mods.path().join("fabric-api-0.141.6+1.21.11.jar"), b"x").unwrap();
        write_manifest(cache.path(), "1.21.11", &fake_core_jar("maple_core", "0.2.0", "~1.21.11"), "0.2.0");
        prepare_with_embedded(mods.path(), Some(cache.path()), "1.21.11", &[]).unwrap();
        assert!(mods.path().join(CORE_FILE_NAME).is_file());
    }

    #[test]
    fn installs_then_leaves_an_identical_copy_alone() {
        let dir = tempfile::tempdir().unwrap();
        assert_eq!(sync(dir.path(), b"jar-v1").unwrap(), SyncOutcome::Written);
        assert_eq!(fs::read(dir.path().join(CORE_FILE_NAME)).unwrap(), b"jar-v1");
        assert_eq!(sync(dir.path(), b"jar-v1").unwrap(), SyncOutcome::Unchanged);
    }

    #[test]
    fn replaces_legacy_cirrus_copy_and_disabled_copy() {
        let dir = tempfile::tempdir().unwrap();
        fs::write(dir.path().join(LEGACY_FILE_NAME), b"legacy").unwrap();
        fs::write(dir.path().join(format!("{CORE_FILE_NAME}{}", mods::DISABLED_SUFFIX)), b"off").unwrap();
        let jar = fake_core_jar("maple_core", "0.2.0", "~1.21.11");
        assert_eq!(sync_verified(dir.path(), "1.21.11", &jar).unwrap(), SyncOutcome::Written);
        assert!(dir.path().join(CORE_FILE_NAME).is_file());
        assert!(!dir.path().join(LEGACY_FILE_NAME).exists());
        assert!(!dir.path().join(format!("{CORE_FILE_NAME}{}", mods::DISABLED_SUFFIX)).exists());
    }

    #[test]
    fn rejects_incompatible_minecraft_version_and_cleans_up_stale_core() {
        let dir = tempfile::tempdir().unwrap();
        fs::write(dir.path().join(CORE_FILE_NAME), b"stale").unwrap();
        let jar = fake_core_jar("maple_core", "0.2.0", "~1.21.11");
        let err = sync_verified(dir.path(), "1.20.4", &jar).unwrap_err();
        assert!(err.contains("1.20.4"), "{err}");
        assert!(!dir.path().join(CORE_FILE_NAME).exists());
    }

    #[test]
    fn rejects_tampered_non_core_jar() {
        let jar = fake_core_jar("other_mod", "1.0.0", "~1.21.11");
        assert!(inspect_core_bytes(&jar).is_err());
    }

    #[test]
    fn detects_fabric_api_only_when_enabled() {
        let dir = tempfile::tempdir().unwrap();
        assert!(!has_fabric_api(dir.path()));
        fs::write(dir.path().join(format!("fabric-api-0.141.6+1.21.11.jar{}", mods::DISABLED_SUFFIX)), b"x").unwrap();
        assert!(!has_fabric_api(dir.path()));
        fs::write(dir.path().join("fabric-api-0.141.6+1.21.11.jar"), b"x").unwrap();
        assert!(has_fabric_api(dir.path()));
    }

    #[test]
    fn identifies_core_mod_ids_and_filenames() {
        assert!(is_core_mod_id("maple_core"));
        assert!(is_core_mod_id("CIRRUS_FABRIC"));
        assert!(!is_core_mod_id("sodium"));
        assert!(is_core_file_name("maple-core.jar"));
        assert!(is_core_file_name("cirrus-client-fabric.jar.disabled"));
        assert!(!is_core_file_name("sodium.jar"));
    }

    fn write_manifest(cache_dir: &Path, mc: &str, jar: &[u8], version: &str) {
        let manifest = CoreCacheManifest {
            version: version.to_string(),
            minecraft: mc.to_string(),
            min_fabric_loader: None,
            sha256: sha256_hex(jar),
            file_name: CORE_FILE_NAME.to_string(),
            updated_at: "2026-12-14T00:00:00Z".to_string(),
        };
        write_cached_core(cache_dir, mc, jar, &manifest).unwrap();
    }

    #[test]
    fn equal_or_older_cached_core_does_not_shadow_embedded_build() {
        let cache = tempfile::tempdir().unwrap();
        let cached_equal = fake_core_jar("maple_core", "0.1.0", "~1.21.11");
        // Distinct embedded bytes at the same 0.1.0 version (e.g. local rebuild without version bump).
        let embedded = fake_core_jar("maple_core", "0.1.0", ">=1.21.11");
        write_manifest(cache.path(), "1.21.11", &cached_equal, "0.1.0");

        let resolved = resolve_source_bytes_with_embedded(Some(cache.path()), "1.21.11", &embedded)
            .unwrap()
            .unwrap();
        assert_eq!(resolved, embedded);
    }

    #[test]
    fn strictly_newer_verified_cached_core_overrides_embedded_build() {
        let cache = tempfile::tempdir().unwrap();
        let embedded = fake_core_jar("maple_core", "0.1.0", "~1.21.11");
        let cached_newer = fake_core_jar("maple_core", "0.2.0", "~1.21.11");
        write_manifest(cache.path(), "1.21.11", &cached_newer, "0.2.0");

        let resolved = resolve_source_bytes_with_embedded(Some(cache.path()), "1.21.11", &embedded)
            .unwrap()
            .unwrap();
        assert_eq!(resolved, cached_newer);
    }

    #[test]
    fn cached_core_without_valid_manifest_never_shadows_embedded_build() {
        let cache = tempfile::tempdir().unwrap();
        let embedded = fake_core_jar("maple_core", "0.1.0", "~1.21.11");
        let cached_newer = fake_core_jar("maple_core", "9.9.9", "~1.21.11");
        let mc_dir = cache.path().join("1.21.11");
        fs::create_dir_all(&mc_dir).unwrap();
        fs::write(mc_dir.join(CORE_FILE_NAME), &cached_newer).unwrap();

        let resolved = resolve_source_bytes_with_embedded(Some(cache.path()), "1.21.11", &embedded)
            .unwrap()
            .unwrap();
        assert_eq!(resolved, embedded);
    }

    #[test]
    fn empty_embedded_falls_back_to_verified_cache_or_none() {
        let cache = tempfile::tempdir().unwrap();
        assert_eq!(
            resolve_source_bytes_with_embedded(Some(cache.path()), "1.21.11", &[]).unwrap(),
            None
        );
        let cached = fake_core_jar("maple_core", "0.1.0", "~1.21.11");
        write_manifest(cache.path(), "1.21.11", &cached, "0.1.0");
        assert_eq!(
            resolve_source_bytes_with_embedded(Some(cache.path()), "1.21.11", &[]).unwrap(),
            Some(cached)
        );
    }
}
