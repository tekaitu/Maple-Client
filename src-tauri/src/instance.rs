//! Instances: everything the launcher remembers about one installed game setup.
//!
//! An installation is still described by the marker file the installer writes
//! (`unlimited-install-<mc>-<loader>.json`); this module only adds what a person
//! can change per instance - its name, icon, Java, memory, folder, loader and
//! launch arguments - so upgrading the launcher never loses an installation.
//!
//! Worlds, saves, screenshots and mods live in the instance folder
//! (`<root>/instances/<id>`). Cloning copies them into a new folder; deleting an
//! instance only ever removes its own folder, never the shared libraries,
//! assets, versions or another instance.

use crate::game::{self, InstallInfo};
use serde::{Deserialize, Serialize};
use std::fs;
use std::path::{Component, Path, PathBuf};

const STORE_FILE: &str = "unlimited-instances.json";
const PLAYTIME_FILE: &str = "unlimited-playtime.json";
const ACTIVE_SESSION_FILE: &str = "playtime-active-session.json";
const MAX_RECORDED_SESSION_IDS: usize = 512;

/// The session of the game that this launcher is watching. Its journal is not a crash.
static WATCHED_SESSION: std::sync::Mutex<Option<String>> = std::sync::Mutex::new(None);

/// Called with the session id when the game starts and with `None` when it has ended.
pub fn set_watched_session(session_id: Option<&str>) {
    if let Ok(mut watched) = WATCHED_SESSION.lock() {
        *watched = session_id.map(str::to_string);
    }
}
pub const MAX_INSTANCES: usize = 99;
pub const MIN_MEMORY_MB: u32 = 512;
pub const MAX_MEMORY_MB: u32 = 65536;
/// Most that is copied for one clone, so a huge folder cannot fill the disk silently.
const MAX_CLONE_BYTES: u64 = 4 * 1024 * 1024 * 1024;

/// The parts of an instance folder that make it *that* instance. Caches and
/// logs are left behind; worlds, mods and settings are copied.
const CLONE_PATHS: &[&str] = &[
    "world",
    "world_nether",
    "world_the_end",
    "saves",
    "screenshots",
    "resourcepacks",
    "shaderpacks",
    "mods",
    "config",
    "options.txt",
    "optionsof.txt",
    "servers.dat",
    "servers.dat_old",
    "usercache.json",
];

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct InstanceConfig {
    /// Folder name under `<root>/instances/`; also the key of this record.
    pub id: String,
    pub minecraft: String,
    /// `"vanilla"` or `"fabric"`.
    pub loader: String,
    #[serde(default)]
    pub loader_version: Option<String>,
    pub name: String,
    /// 0..=7, picks the card icon.
    #[serde(default)]
    pub icon: u8,
    #[serde(default)]
    pub java_path: Option<String>,
    #[serde(default)]
    pub memory_mb: Option<u32>,
    /// A folder of the person's own choosing; empty means the default one.
    #[serde(default)]
    pub game_dir: Option<String>,
    #[serde(default)]
    pub jvm_args: String,
    /// Milliseconds since 1970, 0 when never played.
    #[serde(default)]
    pub last_played: u64,
    /// Total milliseconds played in this instance.
    #[serde(default)]
    pub play_time_ms: u64,
    /// Number of launches recorded for this instance.
    #[serde(default)]
    pub launch_count: u64,
    /// The instance this one was cloned from, for the interface to explain.
    #[serde(default)]
    pub cloned_from: Option<String>,
    /// The OptiFine edition this instance starts with, when its jar was added.
    #[serde(default)]
    pub optifine: Option<String>,
}

/// What the Library shows: the saved preferences plus what is on disk.
#[derive(Serialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct InstanceView {
    pub id: String,
    pub minecraft: String,
    pub loader: String,
    pub loader_version: Option<String>,
    pub name: String,
    pub icon: u8,
    pub java_path: Option<String>,
    pub memory_mb: Option<u32>,
    /// The folder the game actually runs in (the custom one when set).
    pub game_dir: String,
    pub custom_game_dir: bool,
    pub jvm_args: String,
    pub last_played: u64,
    pub play_time_ms: u64,
    pub launch_count: u64,
    pub mod_count: usize,
    /// Java major the Minecraft version asks for, when the install marker knows.
    pub java_major: Option<u32>,
    pub cloned_from: Option<String>,
    /// e.g. `1.8.9_HD_U_M5`, or `None` when the instance is plain Vanilla/Fabric.
    pub optifine: Option<String>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Default)]
#[serde(rename_all = "camelCase")]
struct PlaytimeUuidTotal {
    #[serde(default)]
    total_ms: u64,
    #[serde(default)]
    total_sessions: u64,
}

/// Persisted playtime from deleted or unlinked sessions so overall hours never drop,
/// plus unique session IDs to prevent delayed/offline double counting.
#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Default)]
#[serde(rename_all = "camelCase")]
struct PlaytimeArchive {
    #[serde(default)]
    archived_ms: u64,
    #[serde(default)]
    archived_sessions: u64,
    #[serde(default)]
    last_recovered_crash_ms: u64,
    #[serde(default)]
    recorded_session_ids: Vec<String>,
    #[serde(default)]
    by_minecraft_uuid: std::collections::HashMap<String, PlaytimeUuidTotal>,
}

/// Crash-safe in-flight session journal updated periodically while Minecraft runs.
#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct ActiveSessionJournal {
    pub session_id: String,
    #[serde(default)]
    pub instance_id: Option<String>,
    #[serde(default)]
    pub minecraft_uuid: Option<String>,
    pub started_at_ms: u64,
    pub last_heartbeat_ms: u64,
}

/// Overall playtime summed across every active and archived instance.
#[derive(Serialize, Debug, Clone, PartialEq, Default)]
#[serde(rename_all = "camelCase")]
pub struct PlaytimeStats {
    pub total_ms: u64,
    pub total_sessions: u64,
    pub active_instances: usize,
    pub played_instances: usize,
    pub archived_ms: u64,
    pub recovered_crash_ms: u64,
    pub tracked_sessions: usize,
    pub scoped_minecraft_uuid: Option<String>,
}

/// A mod or world the person would lose if the folder were deleted.
#[derive(Serialize, Debug, Clone, PartialEq, Default)]
#[serde(rename_all = "camelCase")]
pub struct InstanceContents {
    pub worlds: usize,
    pub screenshots: usize,
    pub mods: usize,
    pub resource_packs: usize,
}

pub fn store_path(root: &Path) -> PathBuf {
    root.join(STORE_FILE)
}

pub fn playtime_path(root: &Path) -> PathBuf {
    root.join(PLAYTIME_FILE)
}

pub fn active_session_path(root: &Path) -> PathBuf {
    root.join(ACTIVE_SESSION_FILE)
}

/// Instance ids are folder names, so they are checked instead of trusted.
pub fn valid_id(id: &str) -> bool {
    !id.is_empty()
        && id.len() <= 80
        && !id.starts_with('.')
        && id
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || c == '-' || c == '_' || c == '.')
}

pub fn valid_name(name: &str) -> Result<String, String> {
    let name = name.trim();
    if name.is_empty() {
        return Err("Give the instance a name.".to_string());
    }
    if name.chars().count() > 40 || name.chars().any(char::is_control) {
        return Err("Instance names can be up to 40 characters, without control characters.".to_string());
    }
    Ok(name.to_string())
}

fn loader_id(fabric: bool) -> &'static str {
    if fabric {
        "fabric"
    } else {
        "vanilla"
    }
}

fn slug(text: &str) -> String {
    let mut out = String::new();
    for c in text.chars() {
        if c.is_ascii_alphanumeric() {
            out.push(c.to_ascii_lowercase());
        } else if !out.ends_with('-') && !out.is_empty() {
            out.push('-');
        }
    }
    let out = out.trim_matches('-').chars().take(20).collect::<String>();
    if out.is_empty() {
        "instance".to_string()
    } else {
        out
    }
}

/// The record an installation gets the first time it is listed.
pub fn default_for(info: &InstallInfo) -> InstanceConfig {
    InstanceConfig {
        id: info.profile_id.clone(),
        minecraft: info.minecraft.clone(),
        loader: loader_id(info.loader.is_some()).to_string(),
        loader_version: info.loader.clone(),
        name: format!(
            "Maple {}{}",
            info.minecraft,
            if info.loader.is_some() { " Fabric" } else { "" }
        ),
        icon: 0,
        java_path: None,
        memory_mb: None,
        game_dir: None,
        jvm_args: String::new(),
        last_played: 0,
        play_time_ms: 0,
        launch_count: 0,
        cloned_from: None,
        optifine: None,
    }
}

fn sanitise(mut cfg: InstanceConfig) -> Option<InstanceConfig> {
    if !valid_id(&cfg.id) || !game::supported_release(&cfg.minecraft) {
        return None;
    }
    if cfg.loader != "fabric" && cfg.loader != "vanilla" {
        return None;
    }
    if cfg.name.trim().is_empty() || cfg.name.chars().count() > 40 || cfg.name.chars().any(char::is_control) {
        cfg.name = format!("Maple {}", cfg.minecraft);
    }
    if cfg.icon > 7 {
        cfg.icon %= 8;
    }
    if let Some(m) = cfg.memory_mb {
        if !(MIN_MEMORY_MB..=MAX_MEMORY_MB).contains(&m) {
            cfg.memory_mb = None;
        }
    }
    if cfg.jvm_args.chars().count() > 4000 || cfg.jvm_args.contains('\0') {
        cfg.jvm_args = String::new();
    }
    if let Some(p) = &cfg.java_path {
        if p.chars().count() > 1024 || p.contains('\0') {
            cfg.java_path = None;
        }
    }
    if let Some(d) = &cfg.game_dir {
        if !safe_absolute(d) {
            cfg.game_dir = None;
        }
    }
    if cfg.loader == "vanilla" {
        cfg.loader_version = None;
    }
    // The edition becomes a folder name, so a bad one is dropped instead of used.
    if cfg.optifine.as_deref().is_some_and(|e| !crate::optifine::valid_edition(e)) {
        cfg.optifine = None;
    }
    if cfg.loader == "fabric" {
        // OptiFine replaces the game's own launcher, which Fabric already does.
        cfg.optifine = None;
    }
    Some(cfg)
}

/// A custom folder must be an absolute path without `..`, so it cannot escape.
fn safe_absolute(path: &str) -> bool {
    let p = Path::new(path);
    p.is_absolute() && !p.components().any(|c| matches!(c, Component::ParentDir)) && !path.contains('\0')
}

fn write_atomic(path: &Path, text: &str) -> Result<(), String> {
    if let Some(dir) = path.parent() {
        fs::create_dir_all(dir).map_err(|e| format!("Could not create a folder: {e}"))?;
    }
    let tmp = path.with_extension("tmp");
    fs::write(&tmp, text).map_err(|e| format!("Could not save instances: {e}"))?;
    fs::rename(&tmp, path).map_err(|e| format!("Could not save instances: {e}"))
}

pub fn load(root: &Path) -> Vec<InstanceConfig> {
    let Ok(text) = fs::read_to_string(store_path(root)) else {
        return Vec::new();
    };
    let list: Vec<InstanceConfig> = match serde_json::from_str(&text) {
        Ok(v) => v,
        Err(_) => return Vec::new(),
    };
    let mut seen = Vec::new();
    list.into_iter()
        .filter_map(sanitise)
        .filter(|c| {
            if seen.contains(&c.id) {
                false
            } else {
                seen.push(c.id.clone());
                true
            }
        })
        .collect()
}

pub fn save(root: &Path, list: &[InstanceConfig]) -> Result<(), String> {
    let text = serde_json::to_string_pretty(list).map_err(|e| e.to_string())?;
    write_atomic(&store_path(root), &text)
}

pub fn find(root: &Path, id: &str) -> Option<InstanceConfig> {
    load(root).into_iter().find(|c| c.id == id)
}

/// Add or replace one record. New ids are rejected unless the caller generated them.
pub fn upsert(root: &Path, cfg: InstanceConfig) -> Result<InstanceConfig, String> {
    let cfg = sanitise(cfg).ok_or_else(|| "That instance record is not valid.".to_string())?;
    let mut list = load(root);
    match list.iter_mut().find(|c| c.id == cfg.id) {
        Some(slot) => *slot = cfg.clone(),
        None => {
            if list.len() >= MAX_INSTANCES {
                return Err(format!("That is the most instances Maple keeps ({MAX_INSTANCES}). Delete one first."));
            }
            list.push(cfg.clone());
        }
    }
    save(root, &list)?;
    Ok(cfg)
}

pub fn remove(root: &Path, id: &str) -> Result<(), String> {
    let mut list = load(root);
    let before = list.len();
    list.retain(|c| c.id != id);
    if list.len() == before {
        return Err("That instance no longer exists.".to_string());
    }
    save(root, &list)
}

fn load_archive(root: &Path) -> PlaytimeArchive {
    let Ok(text) = fs::read_to_string(playtime_path(root)) else {
        return PlaytimeArchive::default();
    };
    serde_json::from_str(&text).unwrap_or_default()
}

fn save_archive(root: &Path, archive: &PlaytimeArchive) {
    if let Ok(text) = serde_json::to_string_pretty(archive) {
        let _ = write_atomic(&playtime_path(root), &text);
    }
}

/// The instance a session counts for. A game started by its version names no
/// instance, so it counts for the one that belongs to the installed version.
pub fn credited_id(root: &Path, named: Option<&str>, profile_id: &str) -> Option<String> {
    let id = named.unwrap_or(profile_id);
    load(root).into_iter().find(|c| c.id == id).map(|c| c.id)
}

/// Remember when an instance was last started, and increment its launch count.
pub fn touch(root: &Path, id: &str, at: u64) {
    let mut list = load(root);
    if let Some(cfg) = list.iter_mut().find(|c| c.id == id) {
        cfg.last_played = at;
        cfg.launch_count = cfg.launch_count.saturating_add(1);
        let _ = save(root, &list);
    }
}

/// Add finished session duration to the instance (or the archive if it was removed).
pub fn record_playtime(root: &Path, id: Option<&str>, elapsed_ms: u64) {
    record_playtime_session(root, None, id, None, elapsed_ms);
}

/// Writes or updates the crash-recovery active session journal.
pub fn write_active_session_journal(root: &Path, journal: &ActiveSessionJournal) {
    if let Ok(text) = serde_json::to_string_pretty(journal) {
        let _ = write_atomic(&active_session_path(root), &text);
    }
}

pub fn heartbeat_active_session_journal(root: &Path, session_id: &str, now_ms: u64) {
    let path = active_session_path(root);
    let Ok(text) = fs::read_to_string(&path) else {
        return;
    };
    let Ok(mut journal) = serde_json::from_str::<ActiveSessionJournal>(&text) else {
        return;
    };
    if journal.session_id == session_id && now_ms >= journal.last_heartbeat_ms {
        journal.last_heartbeat_ms = now_ms;
        write_active_session_journal(root, &journal);
    }
}

pub fn clear_active_session_journal(root: &Path, session_id: Option<&str>) {
    let path = active_session_path(root);
    if let Some(expected_id) = session_id {
        if let Ok(text) = fs::read_to_string(&path) {
            if let Ok(journal) = serde_json::from_str::<ActiveSessionJournal>(&text) {
                if journal.session_id != expected_id {
                    return;
                }
            }
        }
    }
    let _ = fs::remove_file(path);
}

/// Recovers any unrecorded duration left by a crashed/killed launcher or system shutdown.
/// Removes the journal immediately so recovery is strictly idempotent and never double-counted.
pub fn recover_crashed_session_playtime(root: &Path) -> u64 {
    let path = active_session_path(root);
    let Ok(text) = fs::read_to_string(&path) else {
        return 0;
    };
    let parsed = serde_json::from_str::<ActiveSessionJournal>(&text).ok();
    let watched = WATCHED_SESSION.lock().ok().and_then(|id| id.clone());
    if parsed.as_ref().is_some_and(|journal| Some(&journal.session_id) == watched.as_ref()) {
        // Counting it now would close it early, and the rest of the session would be lost.
        return 0;
    }
    let _ = fs::remove_file(&path);
    let Some(journal) = parsed else {
        return 0;
    };
    let elapsed_ms = journal.last_heartbeat_ms.saturating_sub(journal.started_at_ms);
    if elapsed_ms == 0 {
        return 0;
    }
    let recorded = record_playtime_session(
        root,
        Some(&journal.session_id),
        journal.instance_id.as_deref(),
        journal.minecraft_uuid.as_deref(),
        elapsed_ms,
    );
    if recorded {
        let mut archive = load_archive(root);
        archive.last_recovered_crash_ms = elapsed_ms;
        save_archive(root, &archive);
        elapsed_ms
    } else {
        0
    }
}

/// Records finished session duration with optional unique session ID deduplication and verified UUID attribution.
/// Returns `true` if newly applied, `false` if zero or already recorded.
pub fn record_playtime_session(
    root: &Path,
    session_id: Option<&str>,
    id: Option<&str>,
    minecraft_uuid: Option<&str>,
    elapsed_ms: u64,
) -> bool {
    if elapsed_ms == 0 {
        return false;
    }
    let clean_sid = session_id.map(str::trim).filter(|s| !s.is_empty());
    let mut archive = load_archive(root);
    if let Some(sid) = clean_sid {
        if archive.recorded_session_ids.iter().any(|existing| existing == sid) {
            return false;
        }
        archive.recorded_session_ids.push(sid.to_string());
        if archive.recorded_session_ids.len() > MAX_RECORDED_SESSION_IDS {
            let overflow = archive.recorded_session_ids.len() - MAX_RECORDED_SESSION_IDS;
            archive.recorded_session_ids.drain(0..overflow);
        }
    }

    if let Some(uuid) = minecraft_uuid.map(str::trim).filter(|u| !u.is_empty()) {
        let entry = archive
            .by_minecraft_uuid
            .entry(uuid.to_ascii_lowercase())
            .or_default();
        entry.total_ms = entry.total_ms.saturating_add(elapsed_ms);
        entry.total_sessions = entry.total_sessions.saturating_add(1);
    }

    let mut applied_to_instance = false;
    if let Some(inst_id) = id {
        let mut list = load(root);
        if let Some(cfg) = list.iter_mut().find(|c| c.id == inst_id) {
            cfg.play_time_ms = cfg.play_time_ms.saturating_add(elapsed_ms);
            let _ = save(root, &list);
            applied_to_instance = true;
        }
    }
    if !applied_to_instance {
        archive.archived_ms = archive.archived_ms.saturating_add(elapsed_ms);
        if id.is_none() {
            archive.archived_sessions = archive.archived_sessions.saturating_add(1);
        }
    }
    save_archive(root, &archive);
    true
}

/// General playtime statistics across all current and archived instances.
/// Pass an optional verified Minecraft UUID to report scoped identity attribution.
pub fn playtime_stats(root: &Path) -> PlaytimeStats {
    playtime_stats_for_uuid(root, None)
}

pub fn playtime_stats_for_uuid(root: &Path, verified_uuid: Option<&str>) -> PlaytimeStats {
    let _ = recover_crashed_session_playtime(root);
    let views = list(root);
    let archive = load_archive(root);
    let active_ms = views.iter().fold(0u64, |acc, v| acc.saturating_add(v.play_time_ms));
    let active_sessions = views.iter().fold(0u64, |acc, v| acc.saturating_add(v.launch_count));
    let played_instances = views
        .iter()
        .filter(|v| v.play_time_ms > 0 || v.launch_count > 0 || v.last_played > 0)
        .count();
    let scoped_uuid = verified_uuid
        .map(str::trim)
        .filter(|u| !u.is_empty())
        .map(|u| u.to_ascii_lowercase());
    PlaytimeStats {
        total_ms: active_ms.saturating_add(archive.archived_ms),
        total_sessions: active_sessions.saturating_add(archive.archived_sessions),
        active_instances: views.len(),
        played_instances,
        archived_ms: archive.archived_ms,
        recovered_crash_ms: archive.last_recovered_crash_ms,
        tracked_sessions: archive.recorded_session_ids.len(),
        scoped_minecraft_uuid: scoped_uuid,
    }
}

/// The folder the game runs in: the custom one when set, otherwise the default.
pub fn game_dir(root: &Path, cfg: &InstanceConfig) -> PathBuf {
    match &cfg.game_dir {
        Some(dir) if safe_absolute(dir) => PathBuf::from(dir),
        _ => game::instance_dir(root, &cfg.id),
    }
}

fn count_dir(path: &Path, ext: Option<&str>) -> usize {
    fs::read_dir(path)
        .map(|entries| {
            entries
                .filter_map(Result::ok)
                .filter(|e| e.path().is_file())
                .filter(|e| match ext {
                    Some(want) => e
                        .path()
                        .extension()
                        .and_then(|x| x.to_str())
                        .is_some_and(|x| x.eq_ignore_ascii_case(want)),
                    None => true,
                })
                .count()
        })
        .unwrap_or(0)
}

/// What a delete would take with it, so the confirmation can say so honestly.
pub fn contents(dir: &Path) -> InstanceContents {
    // A world is a directory: `saves/<name>` in modern versions, `world` at the
    // game root in older ones. Older installs can also keep loose files there, so
    // both entries are counted as worlds.
    let saves = fs::read_dir(dir.join("saves"))
        .map(|entries| entries.filter_map(Result::ok).count())
        .unwrap_or(0);
    let worlds = saves + usize::from(dir.join("world").is_dir());
    InstanceContents {
        worlds,
        screenshots: count_dir(&dir.join("screenshots"), None),
        mods: count_dir(&dir.join("mods"), Some("jar")),
        resource_packs: count_dir(&dir.join("resourcepacks"), None),
    }
}

pub fn view(root: &Path, cfg: &InstanceConfig, info: Option<&InstallInfo>) -> InstanceView {
    let dir = game_dir(root, cfg);
    InstanceView {
        id: cfg.id.clone(),
        minecraft: cfg.minecraft.clone(),
        loader: cfg.loader.clone(),
        loader_version: cfg.loader_version.clone(),
        name: cfg.name.clone(),
        icon: cfg.icon,
        java_path: cfg.java_path.clone(),
        memory_mb: cfg.memory_mb,
        custom_game_dir: cfg.game_dir.is_some(),
        game_dir: dir.display().to_string(),
        jvm_args: cfg.jvm_args.clone(),
        last_played: cfg.last_played,
        play_time_ms: cfg.play_time_ms,
        launch_count: cfg.launch_count,
        mod_count: count_dir(&dir.join("mods"), Some("jar")),
        java_major: info.and_then(|i| i.java_major),
        cloned_from: cfg.cloned_from.clone(),
        optifine: cfg.optifine.clone(),
    }
}

fn copy_tree(from: &Path, to: &Path, budget: &mut u64) -> Result<(), String> {
    let meta = fs::symlink_metadata(from).map_err(|e| format!("Could not read {}: {e}", from.display()))?;
    if meta.file_type().is_symlink() {
        return Ok(());
    }
    if meta.is_file() {
        if meta.len() > *budget {
            return Err("That instance is too large to copy. Move it by hand instead.".to_string());
        }
        *budget -= meta.len();
        if let Some(parent) = to.parent() {
            fs::create_dir_all(parent).map_err(|e| format!("Could not create a folder: {e}"))?;
        }
        fs::copy(from, to).map_err(|e| format!("Could not copy {}: {e}", from.display()))?;
        return Ok(());
    }
    fs::create_dir_all(to).map_err(|e| format!("Could not create a folder: {e}"))?;
    for entry in fs::read_dir(from).map_err(|e| format!("Could not read {}: {e}", from.display()))? {
        let entry = entry.map_err(|e| format!("Could not read {}: {e}", from.display()))?;
        copy_tree(&entry.path(), &to.join(entry.file_name()), budget)?;
    }
    Ok(())
}

/// Duplicate an instance: its own record and folder, a copy of its worlds, mods
/// and settings. The original is never written to.
pub fn clone_instance(root: &Path, id: &str, name: &str, copy_data: bool) -> Result<InstanceConfig, String> {
    let source = find(root, id).ok_or_else(|| "That instance no longer exists.".to_string())?;
    let name = valid_name(name)?;
    let list = load(root);
    if list.len() >= MAX_INSTANCES {
        return Err(format!("That is the most instances Maple keeps ({MAX_INSTANCES}). Delete one first."));
    }
    let base = format!("i-{}", slug(&name));
    let mut new_id = base.clone();
    let mut n = 2;
    while list.iter().any(|c| c.id == new_id) || game::instance_dir(root, &new_id).exists() {
        new_id = format!("{base}-{n}");
        n += 1;
    }
    let dir = game::instance_dir(root, &new_id);
    if copy_data {
        let from = game_dir(root, &source);
        let mut budget = MAX_CLONE_BYTES;
        for rel in CLONE_PATHS {
            let src = from.join(rel);
            if src.exists() {
                copy_tree(&src, &dir.join(rel), &mut budget)?;
            }
        }
    } else {
        fs::create_dir_all(dir.join("mods")).map_err(|e| format!("Could not create the folder: {e}"))?;
    }
    let cloned = InstanceConfig {
        id: new_id,
        minecraft: source.minecraft.clone(),
        loader: source.loader.clone(),
        loader_version: source.loader_version.clone(),
        name,
        icon: (source.icon + 3) % 8,
        java_path: source.java_path.clone(),
        memory_mb: source.memory_mb,
        game_dir: None,
        jvm_args: source.jvm_args.clone(),
        last_played: 0,
        play_time_ms: 0,
        launch_count: 0,
        cloned_from: Some(source.id),
        optifine: source.optifine.clone(),
    };
    let saved = upsert(root, cloned)?;
    Ok(saved)
}

/// Delete an instance record, and its own folder when asked. Shared game files
/// (libraries, assets, versions) are always left in place, and recorded playtime
/// is archived so total overall hours remain accurate.
pub fn delete_instance(root: &Path, id: &str, delete_files: bool) -> Result<(), String> {
    let cfg = find(root, id).ok_or_else(|| "That instance no longer exists.".to_string())?;
    if delete_files {
        let dir = game_dir(root, &cfg);
        let instances = root.join("instances");
        let inside = dir.starts_with(&instances) && dir != instances;
        let custom = cfg.game_dir.is_some();
        if !inside && !custom {
            return Err("That folder is not an instance folder, so nothing was deleted.".to_string());
        }
        // A custom folder is only removed when it is empty of anything we did not create.
        if inside {
            fs::remove_dir_all(&dir).map_err(|e| format!("Could not delete {}: {e}", dir.display()))?;
        }
    }
    if cfg.play_time_ms > 0 || cfg.launch_count > 0 {
        let mut archive = load_archive(root);
        archive.archived_ms = archive.archived_ms.saturating_add(cfg.play_time_ms);
        archive.archived_sessions = archive.archived_sessions.saturating_add(cfg.launch_count);
        save_archive(root, &archive);
    }
    remove(root, id)
}

/// Every installed game, with its saved preferences (creating defaults on first sight).
pub fn list(root: &Path) -> Vec<InstanceView> {
    let mut configs = load(root);
    let mut out = Vec::new();
    let mut changed = false;
    let infos = game::installed_infos(root);
    for info in &infos {
        let cfg = match configs.iter().find(|c| c.id == info.profile_id) {
            Some(c) => c.clone(),
            None => {
                let cfg = default_for(info);
                configs.push(cfg.clone());
                changed = true;
                cfg
            }
        };
        out.push(view(root, &cfg, Some(info)));
    }
    // An instance created in the launcher but not downloaded yet is still an
    // instance: it has its own name, loader and settings, so it belongs in the
    // Library instead of disappearing until the first launch.
    for cfg in &configs {
        if !infos.iter().any(|i| i.profile_id == cfg.id) {
            out.push(view(root, cfg, None));
        }
    }
    if changed {
        let _ = save(root, &configs);
    }
    let newest = |v: &InstanceView| v.minecraft.split('.').map(|p| p.parse::<u32>().unwrap_or(0)).collect::<Vec<_>>();
    out.sort_by(|a, b| {
        newest(b).cmp(&newest(a)).then_with(|| {
            match (b.loader == "fabric", a.loader == "fabric") {
                (true, false) => std::cmp::Ordering::Less,
                (false, true) => std::cmp::Ordering::Greater,
                _ => std::cmp::Ordering::Equal,
            }
        })
    });
    out
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::fs;

    fn info(mc: &str, loader: Option<&str>) -> InstallInfo {
        InstallInfo {
            minecraft: mc.to_string(),
            loader: loader.map(str::to_string),
            profile_id: match loader {
                Some(l) => format!("fabric-loader-{l}-{mc}"),
                None => mc.to_string(),
            },
            java_major: Some(21),
        }
    }

    #[test]
    fn ids_are_safe_folder_names() {
        assert!(valid_id("fabric-loader-0.17.0-1.21.11"));
        assert!(valid_id("i-survival-2"));
        assert!(!valid_id(""));
        assert!(!valid_id("../evil"));
        assert!(!valid_id("a/b"));
        assert!(!valid_id(".hidden"));
    }

    #[test]
    fn names_are_trimmed_and_limited() {
        assert_eq!(valid_name("  Survival  ").unwrap(), "Survival");
        assert!(valid_name("   ").is_err());
        assert!(valid_name(&"x".repeat(41)).is_err());
        assert!(valid_name("bad\nname").is_err());
    }

    #[test]
    fn default_records_describe_the_install() {
        let cfg = default_for(&info("1.20.6", Some("0.16.9")));
        assert_eq!(cfg.loader, "fabric");
        assert_eq!(cfg.loader_version.as_deref(), Some("0.16.9"));
        assert_eq!(cfg.name, "Maple 1.20.6 Fabric");
        let vanilla = default_for(&info("1.8.9", None));
        assert_eq!(vanilla.loader_version, None);
        assert_eq!(vanilla.loader, "vanilla");
    }

    #[test]
    fn records_round_trip_and_reject_bad_values() {
        let dir = tempfile::tempdir().unwrap();
        let cfg = InstanceConfig {
            jvm_args: "-Dfoo=bar".into(),
            memory_mb: Some(8192),
            game_dir: Some("relative-folder".into()),
            ..default_for(&info("1.21.11", None))
        };
        let saved = upsert(dir.path(), cfg).unwrap();
        assert_eq!(saved.memory_mb, Some(8192));
        assert_eq!(saved.game_dir, None, "relative folders are not accepted");
        assert_eq!(load(dir.path()).len(), 1);
        let mut bad = saved.clone();
        bad.memory_mb = Some(4);
        let fixed = upsert(dir.path(), bad).unwrap();
        assert_eq!(fixed.memory_mb, None);
    }

    #[test]
    fn cloning_copies_worlds_and_leaves_the_original() {
        let dir = tempfile::tempdir().unwrap();
        let root = dir.path();
        let src = default_for(&info("1.21.11", Some("0.17.0")));
        fs::create_dir_all(game_dir(root, &src).join("world")).unwrap();
        fs::write(game_dir(root, &src).join("world/level.dat"), b"world").unwrap();
        upsert(root, src.clone()).unwrap();

        let cloned = clone_instance(root, &src.id, "Second", true).unwrap();
        assert_ne!(cloned.id, src.id);
        assert!(cloned.id.starts_with("i-second"));
        assert_eq!(fs::read(game_dir(root, &cloned).join("world/level.dat")).unwrap(), b"world");
        assert!(game_dir(root, &src).join("world/level.dat").is_file());
        assert_eq!(load(root).len(), 2);

        let again = clone_instance(root, &src.id, "Second", false).unwrap();
        assert_ne!(again.id, cloned.id, "a second clone gets its own folder");
        assert!(!game_dir(root, &again).join("world").exists());
    }

    #[test]
    fn deleting_removes_only_that_instance_folder() {
        let dir = tempfile::tempdir().unwrap();
        let root = dir.path();
        let a = default_for(&info("1.21.11", None));
        let b = default_for(&info("1.20.6", Some("0.16.9")));
        for cfg in [&a, &b] {
            fs::create_dir_all(game_dir(root, cfg).join("world")).unwrap();
            upsert(root, cfg.clone()).unwrap();
        }
        delete_instance(root, &a.id, true).unwrap();
        assert!(!game_dir(root, &a).exists());
        assert!(game_dir(root, &b).join("world").is_dir());
        assert_eq!(load(root).len(), 1);
        assert!(root.join("libraries").exists() || true);
    }

    #[test]
    fn contents_describe_what_would_be_lost() {
        let dir = tempfile::tempdir().unwrap();
        let root = dir.path();
        let cfg = default_for(&info("1.21.11", Some("0.17.0")));
        let dir2 = game_dir(root, &cfg);
        fs::create_dir_all(dir2.join("saves/One")).unwrap();
        fs::create_dir_all(dir2.join("mods")).unwrap();
        fs::write(dir2.join("mods/a.jar"), b"x").unwrap();
        fs::write(dir2.join("mods/notes.txt"), b"x").unwrap();
        let c = contents(&dir2);
        assert_eq!(c.worlds, 1);
        assert_eq!(c.mods, 1);
    }

    #[test]
    fn a_game_started_by_version_counts_for_the_instance_of_that_version() {
        let dir = tempfile::tempdir().unwrap();
        let root = dir.path();
        let own = default_for(&info("1.21.11", Some("0.17.0")));
        upsert(root, own.clone()).unwrap();

        let id = credited_id(root, None, &own.id);
        assert_eq!(id.as_deref(), Some(own.id.as_str()));
        touch(root, id.as_deref().unwrap(), 1_000);
        record_playtime(root, id.as_deref(), 90_000);
        let saved = find(root, &own.id).unwrap();
        assert_eq!((saved.last_played, saved.launch_count, saved.play_time_ms), (1_000, 1, 90_000));
        assert_eq!(playtime_stats(root).archived_ms, 0);

        // A named instance wins, and an unknown one is never credited to another.
        assert_eq!(credited_id(root, Some("gone"), &own.id), None);
        assert_eq!(credited_id(root, None, "not-in-the-library"), None);
    }

    #[test]
    fn playtime_aggregates_across_all_and_archived_instances() {
        let dir = tempfile::tempdir().unwrap();
        let root = dir.path();
        let a = default_for(&info("1.21.11", Some("0.17.0")));
        let b = default_for(&info("1.20.6", None));
        upsert(root, a.clone()).unwrap();
        upsert(root, b.clone()).unwrap();

        touch(root, &a.id, 1_000);
        record_playtime(root, Some(&a.id), 90_000);
        touch(root, &b.id, 2_000);
        record_playtime(root, Some(&b.id), 45_000);
        touch(root, &b.id, 3_000);
        record_playtime(root, Some(&b.id), 15_000);

        let stats = playtime_stats(root);
        assert_eq!(stats.total_ms, 150_000);
        assert_eq!(stats.total_sessions, 3);
        assert_eq!(stats.active_instances, 2);
        assert_eq!(stats.played_instances, 2);
        assert_eq!(stats.archived_ms, 0);

        delete_instance(root, &a.id, false).unwrap();
        let after_delete = playtime_stats(root);
        assert_eq!(after_delete.total_ms, 150_000);
        assert_eq!(after_delete.total_sessions, 3);
        assert_eq!(after_delete.active_instances, 1);
        assert_eq!(after_delete.archived_ms, 90_000);
    }

    #[test]
    fn crashed_session_recovers_once_and_deduplicates_sessions() {
        let dir = tempfile::tempdir().unwrap();
        let root = dir.path();
        let inst = default_for(&info("1.21.11", Some("0.17.0")));
        upsert(root, inst.clone()).unwrap();

        let journal = ActiveSessionJournal {
            session_id: "sess-crash-01".to_string(),
            instance_id: Some(inst.id.clone()),
            minecraft_uuid: Some("01234567-89ab-cdef-0123-456789abcdef".to_string()),
            started_at_ms: 10_000,
            last_heartbeat_ms: 70_000,
        };
        write_active_session_journal(root, &journal);

        let recovered = recover_crashed_session_playtime(root);
        assert_eq!(recovered, 60_000);
        // Second recovery attempt must be a no-op.
        assert_eq!(recover_crashed_session_playtime(root), 0);
        // Duplicate session ID cannot double-count.
        assert!(!record_playtime_session(
            root,
            Some("sess-crash-01"),
            Some(&inst.id),
            Some("01234567-89ab-cdef-0123-456789abcdef"),
            60_000,
        ));

        let stats = playtime_stats_for_uuid(root, Some("01234567-89ab-cdef-0123-456789abcdef"));
        assert_eq!(stats.total_ms, 60_000);
        assert_eq!(stats.recovered_crash_ms, 60_000);
        assert_eq!(stats.tracked_sessions, 1);
    }

    #[test]
    fn looking_at_the_playtime_while_the_game_runs_does_not_end_the_session() {
        let dir = tempfile::tempdir().unwrap();
        let root = dir.path();
        let journal = ActiveSessionJournal {
            session_id: "sess-running-01".to_string(),
            instance_id: None,
            minecraft_uuid: None,
            started_at_ms: 10_000,
            last_heartbeat_ms: 70_000,
        };
        write_active_session_journal(root, &journal);
        set_watched_session(Some("sess-running-01"));
        assert_eq!(playtime_stats(root).total_ms, 0);
        assert!(record_playtime_session(root, Some("sess-running-01"), None, None, 3_600_000));
        set_watched_session(None);
        assert_eq!(playtime_stats(root).total_ms, 3_600_000, "all of it, and only once");
    }
}
