// Prevents an extra console window on Windows in release builds.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use cirrus_client_lib::{installer, AppInfo, InstallerState};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use tauri::State;

#[tauri::command]
fn get_app_info() -> AppInfo {
    cirrus_client_lib::app_info()
}

#[tauri::command]
fn quit_app(app: tauri::AppHandle) {
    app.exit(0);
}

#[tauri::command]
async fn validate_directory(path: String) -> Result<installer::DirectoryValidation, String> {
    tauri::async_runtime::spawn_blocking(move || installer::validate_directory_path(&path))
        .await
        .map_err(|e| format!("Directory validation failed: {e}"))
}

#[tauri::command]
async fn installer_inspect(
    target_dir: Option<String>,
) -> Result<installer::InstallerInspection, String> {
    tauri::async_runtime::spawn_blocking(move || installer::inspect_install(target_dir.as_deref()))
        .await
        .map_err(|e| format!("Installer inspection failed: {e}"))
}

#[tauri::command]
async fn installer_run(
    app: tauri::AppHandle,
    state: State<'_, InstallerState>,
    options: installer::InstallerOptions,
) -> Result<installer::InstallerOutcome, String> {
    let cancel = Arc::new(AtomicBool::new(false));
    {
        let mut slot = state
            .0
            .lock()
            .map_err(|_| "Installer state is unavailable.".to_string())?;
        if slot.is_some() {
            return Err("An installation is already in progress.".to_string());
        }
        *slot = Some(cancel.clone());
    }
    let handle = app.clone();
    let flag = cancel.clone();
    let result = tauri::async_runtime::spawn_blocking(move || {
        installer::run_install_with_payload(Some(&handle), &options, &flag, None)
    })
    .await;
    if let Ok(mut slot) = state.0.lock() {
        *slot = None;
    }
    result.map_err(|e| format!("Installer worker stopped unexpectedly: {e}"))
}

#[tauri::command]
fn installer_cancel(state: State<'_, InstallerState>) -> bool {
    match state.0.lock() {
        Ok(slot) => match slot.as_ref() {
            Some(flag) => {
                flag.store(true, Ordering::SeqCst);
                true
            }
            None => false,
        },
        Err(_) => false,
    }
}

#[tauri::command]
async fn installer_launch(executable_path: String) -> Result<(), String> {
    tauri::async_runtime::spawn_blocking(move || {
        installer::launch_installed_binary(&executable_path)
    })
    .await
    .map_err(|e| format!("Could not launch Maple Client: {e}"))?
}

fn main() {
    let mut context = tauri::generate_context!();
    // Prevent Tauri from auto-creating the main launcher window in setup mode.
    context.config_mut().app.windows.clear();

    tauri::Builder::default()
        .manage(InstallerState::default())
        .setup(|app| {
            let window = tauri::WebviewWindowBuilder::new(
                app,
                "installer",
                tauri::WebviewUrl::App("index.html?mode=installer".into()),
            )
            .title("Maple Client Setup")
            .inner_size(780.0, 560.0)
            .min_inner_size(680.0, 500.0)
            .resizable(false)
            .center()
            .decorations(false)
            .build()?;
            let _ = window.set_focus();
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            get_app_info,
            quit_app,
            validate_directory,
            installer_inspect,
            installer_run,
            installer_cancel,
            installer_launch
        ])
        .run(context)
        .expect("error while running Maple Client Setup");
}
