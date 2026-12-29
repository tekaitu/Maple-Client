//! Tauri-facing settings lifecycle: resolve application paths, validate and
//! persist settings, and shape the stable command response types.

use crate::settings::{self, FieldError, LoadStatus, Settings};
use crate::system;
use serde::Serialize;
use std::path::PathBuf;
use tauri::{AppHandle, Manager};

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct SettingsState {
    pub(crate) settings: Settings,
    pub(crate) status: LoadStatus,
    pub(crate) message: Option<String>,
    pub(crate) file_path: String,
    pub(crate) total_ram_mb: u64,
    pub(crate) min_memory_mb: u32,
    pub(crate) max_memory_mb: u32,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct SaveOutcome {
    pub(crate) ok: bool,
    pub(crate) errors: Vec<FieldError>,
    pub(crate) state: Option<SettingsState>,
}

pub(crate) fn settings_file(app: &AppHandle) -> Result<PathBuf, String> {
    app.path()
        .app_config_dir()
        .map(|dir| dir.join("settings.json"))
        .map_err(|e| format!("Could not find the settings folder: {e}"))
}

pub(crate) fn default_settings(app: &AppHandle, total_ram_mb: u64) -> Result<Settings, String> {
    let game_dir = app
        .path()
        .app_data_dir()
        .map_err(|e| format!("Could not find the app data folder: {e}"))?
        .join("game");
    Ok(settings::defaults(total_ram_mb, &game_dir))
}

pub(crate) fn build_state(
    app: &AppHandle,
    loaded: settings::Loaded,
    total_ram_mb: u64,
) -> Result<SettingsState, String> {
    Ok(SettingsState {
        settings: loaded.settings,
        status: loaded.status,
        message: loaded.message,
        file_path: settings_file(app)?.display().to_string(),
        total_ram_mb,
        min_memory_mb: settings::MIN_MEMORY_MB,
        max_memory_mb: settings::max_memory_mb(total_ram_mb),
    })
}

pub(crate) fn load(app: &AppHandle) -> Result<SettingsState, String> {
    let total_ram_mb = system::total_ram_mb();
    let defaults = default_settings(app, total_ram_mb)?;
    let loaded = settings::load(&settings_file(app)?, &defaults);
    build_state(app, loaded, total_ram_mb)
}

pub(crate) fn save(app: &AppHandle, incoming: Settings) -> Result<SaveOutcome, String> {
    let total_ram_mb = system::total_ram_mb();
    let cleaned = settings::normalize(incoming);
    let errors = settings::validate(&cleaned, total_ram_mb);
    if !errors.is_empty() {
        return Ok(SaveOutcome {
            ok: false,
            errors,
            state: None,
        });
    }

    settings::save(&settings_file(app)?, &cleaned)?;
    let loaded = settings::Loaded {
        settings: cleaned,
        status: LoadStatus::Loaded,
        message: None,
    };
    Ok(SaveOutcome {
        ok: true,
        errors: Vec::new(),
        state: Some(build_state(app, loaded, total_ram_mb)?),
    })
}

pub(crate) fn reset(app: &AppHandle) -> Result<SettingsState, String> {
    let total_ram_mb = system::total_ram_mb();
    let defaults = default_settings(app, total_ram_mb)?;
    settings::save(&settings_file(app)?, &defaults)?;
    build_state(
        app,
        settings::Loaded {
            settings: defaults,
            status: LoadStatus::Loaded,
            message: None,
        },
        total_ram_mb,
    )
}
