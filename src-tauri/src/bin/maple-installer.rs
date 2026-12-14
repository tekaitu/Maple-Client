// Prevents an extra console window on Windows in release builds.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use maple_client_lib::{installer, AppInfo, InstallerState};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use tauri::State;

#[tauri::command]
fn get_app_info() -> AppInfo {
    maple_client_lib::app_info()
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

fn parse_cli_dir_flag(args: &[String]) -> Option<std::path::PathBuf> {
    let mut iter = args.iter().skip(1);
    while let Some(arg) = iter.next() {
        if arg == "--install-dir" {
            if let Some(dir) = iter.next() {
                if !dir.trim().is_empty() {
                    return Some(std::path::PathBuf::from(dir.trim()));
                }
            }
        } else if let Some(val) = arg.strip_prefix("--install-dir=") {
            if !val.trim().is_empty() {
                return Some(std::path::PathBuf::from(val.trim()));
            }
        }
    }
    None
}

fn main() {
    let args: Vec<String> = std::env::args().collect();

    if args.iter().any(|a| a == "--verify-bundle") {
        let custom_proto = installer::has_custom_protocol_enabled();
        let has_payload = installer::has_embedded_payload();
        if !custom_proto || !has_payload {
            eprintln!(
                "Maple Client Setup bundle verification failed (custom-protocol={custom_proto}, embedded-payload={has_payload})."
            );
            std::process::exit(1);
        }
        println!("Maple Client Setup verified: custom-protocol enabled and payload embedded.");
        return;
    }

    if args.iter().any(|a| a == "--uninstall") {
        let no_browser = args.iter().any(|a| a == "--no-browser");
        let dir = parse_cli_dir_flag(&args);
        let outcome = installer::run_uninstall(&installer::UninstallOptions {
            install_dir: dir,
            open_feedback_browser: !no_browser,
            register_shortcuts_dirs: None,
        });
        if outcome.success {
            println!("{}", outcome.message.unwrap_or_else(|| "Uninstalled.".to_string()));
            std::process::exit(0);
        } else {
            eprintln!("{}", outcome.message.unwrap_or_else(|| "Uninstall failed.".to_string()));
            std::process::exit(1);
        }
    }

    if args.iter().any(|a| a == "--silent-install") {
        let target_dir = parse_cli_dir_flag(&args)
            .unwrap_or_else(installer::default_install_dir)
            .display()
            .to_string();
        let create_shortcuts = !args.iter().any(|a| a == "--no-shortcuts");
        let cancel = Arc::new(AtomicBool::new(false));
        let outcome = installer::run_install_with_payload(
            None,
            &installer::InstallerOptions {
                install_dir: target_dir,
                create_desktop_shortcut: create_shortcuts,
                create_start_menu_shortcut: create_shortcuts,
            },
            &cancel,
            None,
        );
        if outcome.status == "installed" {
            println!("Installed Maple Client to {}", outcome.install_dir.unwrap_or_default());
            std::process::exit(0);
        } else {
            eprintln!("{}", outcome.message.unwrap_or_else(|| "Installation failed.".to_string()));
            std::process::exit(1);
        }
    }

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
