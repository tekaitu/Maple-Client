//! One-time idempotent migration from legacy `com.limitedfps.app` / `unlimited-*`
//! launcher storage files into Maple Client storage paths. Never overwrites newer data.

use std::fs;
use std::path::Path;

const MIGRATION_MARKER: &str = ".maple-migrated-v1";

/// Copies a file only when `src` exists and `dst` does not exist yet.
fn copy_if_missing(src: &Path, dst: &Path) -> bool {
    if !src.is_file() || dst.exists() {
        return false;
    }
    if let Some(parent) = dst.parent() {
        let _ = fs::create_dir_all(parent);
    }
    fs::copy(src, dst).is_ok()
}

/// Ensures legacy `com.limitedfps.app` files inside `%APPDATA%` and `unlimited-instances.json`
/// inside `game_dir` are safely carried forward on startup without breaking existing setups.
pub fn migrate_legacy_layout(app_data_dir: &Path, app_config_dir: &Path, game_root: &Path) {
    let marker = app_config_dir.join(MIGRATION_MARKER);
    if marker.is_file() {
        return;
    }

    // Legacy sibling directory `%APPDATA%\com.limitedfps.app` when identifier shifts.
    if let Some(roaming) = app_data_dir.parent() {
        let legacy_dir = roaming.join("com.limitedfps.app");
        if legacy_dir.is_dir() && legacy_dir != app_data_dir {
            for file in [
                "settings.json",
                "accounts.json",
                "skins.json",
                "instances.json",
                "unlimited-instances.json",
                "servers.json",
                "playtime.json",
            ] {
                copy_if_missing(&legacy_dir.join(file), &app_config_dir.join(file));
            }
        }
    }

    // Cleanly remove obsolete legacy Cirrus core jar and stale temp files from instances if present.
    let instances_dir = game_root.join("instances");
    if let Ok(entries) = fs::read_dir(instances_dir) {
        for entry in entries.flatten() {
            let mods_dir = entry.path().join("mods");
            for stale in [
                "cirrus-client-fabric.jar",
                "cirrus-client-fabric.jar.disabled",
                "cirrus-client-fabric.jar.old",
                "maple-core.jar.tmp",
            ] {
                let p = mods_dir.join(stale);
                if p.is_file() {
                    let _ = fs::remove_file(p);
                }
            }
        }
    }

    let _ = fs::create_dir_all(app_config_dir);
    let _ = fs::write(marker, "v1\n");
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn migrates_legacy_config_only_when_missing_and_sets_marker() {
        let root = tempfile::tempdir().unwrap();
        let roaming = root.path();
        let legacy = roaming.join("com.limitedfps.app");
        let new_data = roaming.join("MapleClient");
        let new_cfg = roaming.join("MapleClient");
        let game = new_data.join("game");

        fs::create_dir_all(&legacy).unwrap();
        fs::write(legacy.join("settings.json"), r#"{"version":2}"#).unwrap();

        migrate_legacy_layout(&new_data, &new_cfg, &game);
        assert!(new_cfg.join("settings.json").is_file());
        assert!(new_cfg.join(MIGRATION_MARKER).is_file());

        // Subsequent edits are never overwritten by legacy copy.
        fs::write(new_cfg.join("settings.json"), r#"{"version":2,"memoryMb":8192}"#).unwrap();
        migrate_legacy_layout(&new_data, &new_cfg, &game);
        assert!(fs::read_to_string(new_cfg.join("settings.json")).unwrap().contains("8192"));
    }
}
