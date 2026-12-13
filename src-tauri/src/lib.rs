pub mod accounts;
pub mod base64;
pub mod auth;
pub mod bridge;
pub mod crashfix;
pub mod maple_core;
pub mod crashlog;
pub mod discord;
pub mod game;
pub mod installer;
pub mod instance;
pub mod java;
pub mod maple_auth;
pub mod maple_social;
pub mod migration;
pub mod mod_upload;
pub mod mods;
pub mod mrpack;
pub mod optifine;
pub mod packs;
pub mod perf_pack;
pub mod runtime;
pub mod server_recognition;
pub mod servers;
pub mod settings;
pub mod skins;
pub mod system;
pub mod updater;

use serde::Serialize;
use auth::SecretStore;
use maple_auth::MapleSecretStore;
use settings::{FieldError, LoadStatus, Settings};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use tauri::{AppHandle, Emitter, Manager, State};

/// Event the installer sends to the window while it works.
pub const INSTALL_PROGRESS_EVENT: &str = "java-install-progress";

/// Progress of the Minecraft download, and the end of a game session.
pub const GAME_PROGRESS_EVENT: &str = "game-install-progress";
pub const GAME_EXITED_EVENT: &str = "game-exited";
pub const GAME_SERVER_EVENT: &str = "game-server-changed";

/// Event that carries the Microsoft sign-in code to show.
pub const AUTH_CODE_EVENT: &str = "auth-device-code";

/// Signed-in session (kept in memory only) and the cancel flag of a running sign-in.
#[derive(Default)]
struct AuthState {
    session: Mutex<Option<auth::Session>>,
    cancel: Mutex<Option<Arc<AtomicBool>>>,
}

/// Controls background tray persistence vs explicit app termination.
#[derive(Default)]
struct AppLifecycleState {
    quitting: AtomicBool,
    offline_heartbeat_sent: AtomicBool,
}

fn send_best_effort_launcher_offline_heartbeat(app: &AppHandle, once_for_exit: bool) {
    if once_for_exit {
        let already_sent = app
            .try_state::<AppLifecycleState>()
            .map(|life| life.offline_heartbeat_sent.swap(true, Ordering::SeqCst))
            .unwrap_or(false);
        if already_sent {
            return;
        }
    }
    let token = app.try_state::<maple_auth::MapleAuthState>().and_then(|maple| {
        maple
            .session
            .lock()
            .ok()
            .and_then(|g| g.as_ref().map(|s| s.access_token.clone()))
    });
    let Some(access_token) = token.filter(|t| !t.trim().is_empty()) else {
        return;
    };
    let base = maple_auth::api_base();
    let (tx, rx) = std::sync::mpsc::channel::<()>();
    std::thread::spawn(move || {
        let _ = maple_social::social_heartbeat_err(
            &base,
            Some(access_token.as_str()),
            Some("offline"),
            Some("launcher"),
            None,
        );
        let _ = tx.send(());
    });
    let _ = rx.recv_timeout(std::time::Duration::from_millis(850));
}

fn send_best_effort_mod_offline_heartbeat(app: &AppHandle) {
    let token = app.try_state::<maple_auth::MapleAuthState>().and_then(|maple| {
        maple
            .session
            .lock()
            .ok()
            .and_then(|g| g.as_ref().and_then(|s| s.mod_token.clone()))
    });
    let Some(mod_token) = token.filter(|t| !t.trim().is_empty()) else {
        return;
    };
    let base = maple_auth::api_base();
    std::thread::spawn(move || {
        let _ = maple_social::social_heartbeat_err(
            &base,
            Some(mod_token.as_str()),
            Some("offline"),
            Some("mod"),
            None,
        );
    });
}

/// Tracks the last Discord status requested by the UI plus active multiplayer server state
/// so Discord Rich Presence stays accurate and connected even while the window is hidden.
#[derive(Default)]
struct DiscordRuntimeState {
    enabled: AtomicBool,
    last_ui_presence: Mutex<Option<discord::Presence>>,
    active_server: Mutex<Option<String>>,
}

struct LauncherAppearance {
    theme: String,
    accent: String,
}

impl Default for LauncherAppearance {
    fn default() -> Self {
        Self {
            theme: "classic".to_string(),
            accent: "#e25303".to_string(),
        }
    }
}

#[derive(Default)]
struct LauncherAppearanceState(Mutex<LauncherAppearance>);

/// The Minecraft download that is running, and the game process, if any.
#[derive(Default)]
struct GameState {
    install_cancel: Mutex<Option<Arc<AtomicBool>>>,
    child: Arc<Mutex<Option<std::process::Child>>>,
    /// Set when the person pressed Stop, so that ending the game is not reported as a crash.
    stopped: Arc<AtomicBool>,
    /// The game folder of the last launch (where `crash-reports` lives).
    instance: Mutex<Option<PathBuf>>,
}

/// Cancel flag of the installation that is running right now, if any.
#[derive(Default)]
struct InstallState(Mutex<Option<Arc<AtomicBool>>>);

/// Cancel flag for standalone installer operations.
#[derive(Default)]
pub struct InstallerState(pub Mutex<Option<Arc<AtomicBool>>>);

pub const TARGET_MINECRAFT: &str = "1.21.11";

#[derive(Serialize, Debug, PartialEq)]
pub struct AppInfo {
    pub name: &'static str,
    pub version: &'static str,
    pub target_minecraft: &'static str,
    /// True once real Minecraft installation and launching are implemented.
    pub launcher_ready: bool,
}

pub fn app_info() -> AppInfo {
    AppInfo {
        name: "Maple Client",
        version: env!("CARGO_PKG_VERSION"),
        target_minecraft: TARGET_MINECRAFT,
        launcher_ready: true,
    }
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct SettingsState {
    settings: Settings,
    status: LoadStatus,
    message: Option<String>,
    file_path: String,
    total_ram_mb: u64,
    min_memory_mb: u32,
    max_memory_mb: u32,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct SaveOutcome {
    ok: bool,
    errors: Vec<FieldError>,
    state: Option<SettingsState>,
}

fn settings_file(app: &AppHandle) -> Result<PathBuf, String> {
    app.path()
        .app_config_dir()
        .map(|dir| dir.join("settings.json"))
        .map_err(|e| format!("Could not find the settings folder: {e}"))
}

fn default_settings(app: &AppHandle, total_ram_mb: u64) -> Result<Settings, String> {
    let game_dir = app
        .path()
        .app_data_dir()
        .map_err(|e| format!("Could not find the app data folder: {e}"))?
        .join("game");
    Ok(settings::defaults(total_ram_mb, &game_dir))
}

fn build_state(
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

#[tauri::command]
fn get_app_info() -> AppInfo {
    app_info()
}

#[tauri::command]
async fn get_system_info() -> Result<system::SystemInfo, String> {
    tauri::async_runtime::spawn_blocking(system::collect)
        .await
        .map_err(|e| format!("System information could not be read: {e}"))
}

fn runtime_dir(app: &AppHandle) -> Result<PathBuf, String> {
    app.path()
        .app_local_data_dir()
        .map(|dir| dir.join("runtime"))
        .map_err(|e| format!("Could not find the app data folder: {e}"))
}

#[tauri::command]
async fn detect_java(
    app: AppHandle,
    configured_path: Option<String>,
) -> Result<java::JavaDetection, String> {
    let roots = runtime::managed_roots(&runtime_dir(&app)?);
    tauri::async_runtime::spawn_blocking(move || java::detect(configured_path.as_deref(), &roots))
        .await
        .map_err(|e| format!("Java detection failed: {e}"))
}

#[tauri::command]
async fn inspect_java(path: String) -> Result<java::JavaInstall, String> {
    tauri::async_runtime::spawn_blocking(move || {
        java::inspect_user_path(&path, java::SRC_CONFIGURED)
    })
    .await
    .map_err(|e| format!("Java check failed: {e}"))
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct InstallResult {
    /// "installed", "alreadyInstalled", "cancelled" or "failed"
    status: &'static str,
    message: Option<String>,
    java_path: Option<String>,
    version: Option<String>,
    source: Option<String>,
    /// True when Settings now points at the runtime.
    configured: bool,
    settings: Option<SettingsState>,
}

impl InstallResult {
    fn bare(status: &'static str, message: Option<String>) -> InstallResult {
        InstallResult {
            status,
            message,
            java_path: None,
            version: None,
            source: None,
            configured: false,
            settings: None,
        }
    }
}

/// Point Settings at `java_path`, changing nothing else in the file.
fn configure_java_path(app: &AppHandle, java_path: &str) -> Result<SettingsState, String> {
    let total = system::total_ram_mb();
    let defaults = default_settings(app, total)?;
    let file = settings_file(app)?;
    let mut loaded = settings::load(&file, &defaults);
    loaded.settings.java_path = Some(java_path.to_string());
    settings::save(&file, &loaded.settings)?;
    build_state(app, loaded, total)
}

#[tauri::command]
async fn install_java(
    app: AppHandle,
    state: State<'_, InstallState>,
    major: Option<u32>,
) -> Result<InstallResult, String> {
    let major = major.unwrap_or(runtime::REQUIRED_MAJOR);
    let cancel = Arc::new(AtomicBool::new(false));
    {
        let mut slot = state.0.lock().map_err(|_| "Installer state is unavailable.".to_string())?;
        if slot.is_some() {
            return Err("A Java installation is already running.".to_string());
        }
        *slot = Some(cancel.clone());
    }

    let dir = runtime_dir(&app);
    let configured = dir
        .as_ref()
        .ok()
        .and_then(|_| settings_file(&app).ok())
        .map(|file| {
            let total = system::total_ram_mb();
            let defaults = default_settings(&app, total).unwrap_or_default();
            settings::load(&file, &defaults).settings.java_path
        })
        .flatten();

    let emitter = app.clone();
    let flag = cancel.clone();
    let worker = tauri::async_runtime::spawn_blocking(move || {
        let dir = dir?;
        Ok::<_, String>(runtime::install_java_major(
            &dir,
            configured.as_deref(),
            major,
            &flag,
            &move |p| {
                let _ = emitter.emit(INSTALL_PROGRESS_EVENT, p);
            },
        ))
    })
    .await;

    if let Ok(mut slot) = state.0.lock() {
        *slot = None;
    }

    let outcome = match worker {
        Err(e) => return Ok(InstallResult::bare("failed", Some(format!("The installer stopped unexpectedly: {e}")))),
        Ok(Err(e)) => return Ok(InstallResult::bare("failed", Some(e))),
        Ok(Ok(outcome)) => outcome,
    };
    match outcome {
        Err(runtime::InstallError::Cancelled) => Ok(InstallResult::bare("cancelled", None)),
        Err(runtime::InstallError::Failed(message)) => Ok(InstallResult::bare("failed", Some(message))),
        Ok(done) => {
            // Only Maple Client's own copy is written to Settings; an existing
            // system Java is left alone and reported. A Java older than 21 is
            // installed for an older instance and never becomes the launcher-wide
            // choice, because 1.20.5+ cannot run on it.
            let (configured, settings_state, note) = if done.managed && major >= runtime::REQUIRED_MAJOR {
                match configure_java_path(&app, &done.java_path) {
                    Ok(s) => (true, Some(s), None),
                    Err(e) => (false, None, Some(format!("Java is installed, but Settings could not be updated: {e}"))),
                }
            } else {
                (false, None, None)
            };
            Ok(InstallResult {
                status: done.status,
                message: note,
                java_path: Some(done.java_path),
                version: done.version,
                source: Some(done.source),
                configured,
                settings: settings_state,
            })
        }
    }
}

#[tauri::command]
fn cancel_java_install(state: State<'_, InstallState>) -> bool {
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

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct AuthStatus {
    /// "notConfigured" | "signedOut" | "signedIn" | "cancelled" | "failed"
    state: &'static str,
    /// True when this build has a usable Microsoft application ID.
    configured: bool,
    /// True when at least one login is saved in Windows Credential Manager.
    saved_login: bool,
    /// The account whose session is live right now. The interface shows this
    /// name and skin, never the profile id.
    profile: Option<auth::Profile>,
    message: Option<String>,
    /// Every account signed in on this PC, newest first.
    accounts: Vec<accounts::Account>,
    /// Which of them the session belongs to.
    active_id: Option<String>,
}

/// `accounts.json` sits next to settings.json in the app config folder.
fn accounts_path(app: &AppHandle) -> Result<PathBuf, String> {
    app.path()
        .app_config_dir()
        .map(|dir| accounts::accounts_file(&dir))
        .map_err(|e| format!("Could not find the account folder: {e}"))
}

/// The Settings override if there is one, otherwise the app ID built into this build.
fn client_id_from_settings(app: &AppHandle) -> Option<String> {
    let custom = (|| {
        let total = system::total_ram_mb();
        let defaults = default_settings(app, total).ok()?;
        let file = settings_file(app).ok()?;
        settings::load(&file, &defaults)
            .settings
            .ms_client_id
            .filter(|id| auth::is_valid_client_id(id))
    })();
    custom.or_else(|| auth::builtin_client_id().map(str::to_string))
}

fn status(
    app: &AppHandle,
    state: &'static str,
    configured: bool,
    profile: Option<auth::Profile>,
    message: Option<String>,
) -> AuthStatus {
    let known = accounts_path(app).map(|path| accounts::load(&path)).unwrap_or_default();
    AuthStatus {
        state,
        configured,
        saved_login: !known.accounts.is_empty() || auth::KeyringStore::default().legacy_saved(),
        profile,
        message,
        accounts: known.accounts,
        active_id: known.active,
    }
}

/// Current state without any network traffic.
#[tauri::command]
fn auth_status(app: AppHandle, state: State<'_, AuthState>) -> AuthStatus {
    let configured = client_id_from_settings(&app).is_some();
    let session = state.session.lock().ok().and_then(|s| s.as_ref().map(|s| s.profile.clone()));
    match session {
        Some(profile) => status(&app, "signedIn", configured, Some(profile), None),
        None if configured => status(&app, "signedOut", true, None, None),
        None => status(&app, "notConfigured", false, None, None),
    }
}

/// Silent sign-in from the saved login (needs the network).
#[tauri::command]
async fn auth_restore(app: AppHandle, state: State<'_, AuthState>) -> Result<AuthStatus, String> {
    let Some(client_id) = client_id_from_settings(&app) else {
        return Ok(status(&app, "notConfigured", false, None, None));
    };
    let path = accounts_path(&app)?;
    let known = accounts::load(&path);
    let target = known.active.clone().or_else(|| known.accounts.first().map(|a| a.id.clone()));
    // A known account restores from its own Credential Manager entry. With no
    // list yet, the single entry written by an older version is used once and
    // then copied to the account it belongs to.
    let legacy = target.is_none();
    let store = match &target {
        Some(id) => auth::KeyringStore::for_account(id),
        None => auth::KeyringStore::default(),
    };
    let result = tauri::async_runtime::spawn_blocking(move || {
        auth::restore(&auth::Endpoints::production(), &client_id, &store)
    })
    .await
    .map_err(|e| format!("Sign-in check stopped unexpectedly: {e}"))?;
    Ok(match result {
        Ok(Some(session)) => adopt_session(&app, &state, &path, session, legacy)?,
        Ok(None) if legacy => status(&app, "signedOut", true, None, None),
        Ok(None) => status(
            &app,
            "signedOut",
            true,
            None,
            Some("This account's saved sign-in is missing. Sign in again to keep using it.".to_string()),
        ),
        Err(e) => {
            // A revoked or expired login is deleted so it cannot fail again on every
            // start; a network problem leaves it in place for the next attempt.
            if matches!(e, auth::AuthError::Rejected(_)) {
                match target.as_deref() {
                    Some(id) => {
                        let _ = auth::KeyringStore::for_account(id).clear();
                    }
                    None => {
                        let _ = auth::KeyringStore::default().clear();
                    }
                }
            }
            status(&app, "signedOut", true, None, Some(e.to_string()))
        }
    })
}

/// Keeps a successful session: the token under this account's own entry, the
/// name in accounts.json, and the live session in memory. The interface never
/// receives the token, only the profile.
fn adopt_session(
    app: &AppHandle,
    state: &State<'_, AuthState>,
    path: &std::path::Path,
    session: auth::Session,
    clear_legacy: bool,
) -> Result<AuthStatus, String> {
    let id = session.profile.id.clone();
    let name = session.profile.name.clone();
    let saved = match session.refresh_token.as_deref() {
        Some(token) => auth::KeyringStore::for_account(&id).save(token).is_ok(),
        None => false,
    };
    if clear_legacy {
        let _ = auth::KeyringStore::default().clear();
    }
    accounts::upsert(path, &id, &name)?;
    let profile = session.profile.clone();
    if let Ok(mut slot) = state.session.lock() {
        *slot = Some(session);
    }
    let note = if saved {
        None
    } else {
        Some("Signed in, but the login could not be saved. You will need to sign in again next time.".to_string())
    };
    Ok(status(app, "signedIn", true, Some(profile), note))
}

/// Interactive device-code sign-in. Emits `auth-device-code` with the code to show,
/// then returns when the person finishes, cancels, or it fails.
#[tauri::command]
async fn auth_sign_in(app: AppHandle, state: State<'_, AuthState>) -> Result<AuthStatus, String> {
    let Some(client_id) = client_id_from_settings(&app) else {
        return Ok(status(
            &app,
            "notConfigured",
            false,
            None,
            Some("Sign-in is not available in this build of Maple Client.".to_string()),
        ));
    };
    let cancel = Arc::new(AtomicBool::new(false));
    {
        let mut slot = state.cancel.lock().map_err(|_| "Sign-in state is unavailable.".to_string())?;
        if slot.is_some() {
            return Err("A sign-in is already in progress.".to_string());
        }
        *slot = Some(cancel.clone());
    }
    let emitter = app.clone();
    let flag = cancel.clone();
    let worker = tauri::async_runtime::spawn_blocking(move || {
        // The Minecraft profile (and so the account id) is only known once the
        // exchange finishes, so this first save goes to the unscoped entry old
        // versions used. `adopt_session` immediately copies it to the account's
        // own entry and clears the unscoped one.
        let store = auth::KeyringStore::default();
        auth::sign_in(&auth::Endpoints::production(), &client_id, &store, &flag, &move |info| {
            let _ = emitter.emit(AUTH_CODE_EVENT, info.clone());
        })
    })
    .await;
    if let Ok(mut slot) = state.cancel.lock() {
        *slot = None;
    }
    let result = worker.map_err(|e| format!("Sign-in stopped unexpectedly: {e}"))?;
    let path = accounts_path(&app)?;
    Ok(match result {
        Ok(session) => adopt_session(&app, &state, &path, session, true)?,
        Err(auth::AuthError::Cancelled) => status(&app, "cancelled", true, None, None),
        Err(e) => status(&app, "failed", true, None, Some(e.to_string())),
    })
}

/// Sign in through Microsoft's own page in a pop-up window. The window can
/// only show Microsoft sign-in pages and has no access to the app's commands.
#[tauri::command]
async fn auth_sign_in_window(app: AppHandle, state: State<'_, AuthState>) -> Result<AuthStatus, String> {
    let Some(client_id) = client_id_from_settings(&app) else {
        return Ok(status(
            &app,
            "notConfigured",
            false,
            None,
            Some("Sign-in is not available in this build of Maple Client.".to_string()),
        ));
    };
    let cancel = Arc::new(AtomicBool::new(false));
    {
        let mut slot = state.cancel.lock().map_err(|_| "Sign-in state is unavailable.".to_string())?;
        if slot.is_some() {
            return Err("A sign-in is already in progress.".to_string());
        }
        *slot = Some(cancel.clone());
    }
    let handle = app.clone();
    let flag = cancel.clone();
    let worker = tauri::async_runtime::spawn_blocking(move || {
        // As in `auth_sign_in`: no profile id exists yet, so the token is first
        // written to the unscoped entry and then moved to the account entry by
        // `adopt_session`.
        let store = auth::KeyringStore::default();
        auth::sign_in_window(
            &auth::Endpoints::production(),
            &client_id,
            &store,
            &flag,
            &|url| show_login_window(&handle, url, &flag),
        )
    })
    .await;
    if let Ok(mut slot) = state.cancel.lock() {
        *slot = None;
    }
    let result = worker.map_err(|e| format!("Sign-in stopped unexpectedly: {e}"))?;
    let path = accounts_path(&app)?;
    Ok(match result {
        Ok(session) => adopt_session(&app, &state, &path, session, true)?,
        Err(auth::AuthError::Cancelled) => status(&app, "cancelled", true, None, None),
        Err(e) => status(&app, "failed", true, None, Some(e.to_string())),
    })
}

/// Show `url` in a window and wait for the redirect that ends sign-in.
fn show_login_window(app: &AppHandle, url: &str, cancel: &AtomicBool) -> Result<String, auth::AuthError> {
    use std::sync::mpsc;
    let parsed: tauri::Url = url
        .parse()
        .map_err(|_| auth::AuthError::Failed("Could not build the sign-in address.".to_string()))?;
    // A sign-in window left over from a crashed or interrupted attempt would make
    // building a new one fail with "a window with this label already exists".
    if let Some(stale) = app.get_webview_window("ms-login") {
        let _ = stale.destroy();
    }
    let (tx, rx) = mpsc::channel::<Result<String, auth::AuthError>>();
    let nav_tx = tx.clone();
    let window = tauri::WebviewWindowBuilder::new(app, "ms-login", tauri::WebviewUrl::External(parsed))
        .title("Sign in with Microsoft")
        .inner_size(480.0, 680.0)
        .center()
        .on_navigation(move |next| {
            if auth::is_redirect(next.as_str()) {
                let _ = nav_tx.send(Ok(next.to_string()));
                false
            } else {
                auth::is_login_page(next)
            }
        })
        .build()
        .map_err(|e| auth::AuthError::Failed(format!("Could not open the sign-in window: {e}")))?;
    let close_tx = tx;
    window.on_window_event(move |event| {
        if matches!(event, tauri::WindowEvent::Destroyed) {
            let _ = close_tx.send(Err(auth::AuthError::Cancelled));
        }
    });
    let outcome = loop {
        if cancel.load(Ordering::SeqCst) {
            break Err(auth::AuthError::Cancelled);
        }
        match rx.recv_timeout(std::time::Duration::from_millis(200)) {
            Ok(result) => break result,
            Err(mpsc::RecvTimeoutError::Timeout) => continue,
            Err(mpsc::RecvTimeoutError::Disconnected) => break Err(auth::AuthError::Cancelled),
        }
    };
    let _ = window.close();
    outcome
}

#[tauri::command]
fn auth_cancel(state: State<'_, AuthState>) -> bool {
    match state.cancel.lock() {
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

/// Switches to another saved account. The session is renewed from that
/// account's own token before it becomes active, so the name in the header and
/// the account the game launches with can never disagree.
#[tauri::command]
async fn auth_switch(app: AppHandle, state: State<'_, AuthState>, id: String) -> Result<AuthStatus, String> {
    let Some(client_id) = client_id_from_settings(&app) else {
        return Ok(status(&app, "notConfigured", false, None, None));
    };
    let path = accounts_path(&app)?;
    let known = accounts::load(&path);
    if !known.accounts.iter().any(|a| a.id == id) {
        return Err("That account is not signed in on this PC.".to_string());
    }
    accounts::set_active(&path, &id)?;
    let store = auth::KeyringStore::for_account(&id);
    let result = tauri::async_runtime::spawn_blocking(move || {
        auth::restore(&auth::Endpoints::production(), &client_id, &store)
    })
    .await
    .map_err(|e| format!("Switching accounts stopped unexpectedly: {e}"))?;
    Ok(match result {
        Ok(Some(session)) => adopt_session(&app, &state, &path, session, false)?,
        Ok(None) => status(
            &app,
            "signedOut",
            true,
            None,
            Some("That account has no saved sign-in left. Sign in again to use it.".to_string()),
        ),
        Err(e) => status(&app, "signedOut", true, None, Some(e.to_string())),
    })
}

/// Signs out one account (`id`), or the active account when no id is given.
/// Only that account's token and list entry are removed; other accounts stay.
#[tauri::command]
fn auth_sign_out(app: AppHandle, state: State<'_, AuthState>, id: Option<String>) -> AuthStatus {
    let configured = client_id_from_settings(&app).is_some();
    let path = accounts_path(&app).ok();
    let known = path.as_ref().map(|p| accounts::load(p)).unwrap_or_default();
    let target = id.or_else(|| known.active.clone());
    let session_id = state.session.lock().ok().and_then(|s| s.as_ref().map(|s| s.profile.id.clone()));
    if let Some(target) = target.as_deref() {
        let _ = auth::KeyringStore::for_account(target).clear();
        if let Some(path) = &path {
            let _ = accounts::remove(path, target);
        }
    } else {
        let _ = auth::KeyringStore::default().clear();
    }
    // Signing out the account that is actually in use (or the only one left)
    // ends the live session; removing another account must not.
    let ends_session = match (&target, &session_id) {
        (Some(target), Some(session)) => target == session,
        (_, None) => false,
        (None, _) => true,
    };
    if ends_session {
        if let Ok(mut slot) = state.session.lock() {
            *slot = None;
        }
    }
    status(&app, if configured { "signedOut" } else { "notConfigured" }, configured, None, None)
}

/// Open the Microsoft sign-in page in the default browser. Only Microsoft
/// pages are accepted, and no shell is involved.
/// The one non-Microsoft page the app can open: the Maple Client community server.
const COMMUNITY_URL: &str = "https://discord.gg/tWmvXNP7Af";

fn open_in_browser(url: &str) -> Result<(), String> {
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        std::process::Command::new("rundll32")
            .args(["url.dll,FileProtocolHandler", url])
            .creation_flags(0x0800_0000)
            .spawn()
            .map(|_| ())
            .map_err(|e| format!("Could not open the browser: {e}"))
    }
    #[cfg(not(windows))]
    {
        let _ = url;
        Err("Opening the browser is only supported on Windows.".to_string())
    }
}

#[tauri::command]
fn open_microsoft_link(url: String) -> Result<(), String> {
    if !auth::is_allowed_link(&url) {
        return Err("Only Microsoft sign-in pages can be opened from here.".to_string());
    }
    open_in_browser(&url)
}

#[tauri::command]
fn open_community() -> Result<(), String> {
    open_in_browser(COMMUNITY_URL)
}

/// Ask a Minecraft server for its status with the game's own Server List Ping.
/// It runs on a worker thread, and a server that stays silent is reported offline.
#[tauri::command]
async fn server_status(address: String) -> Result<servers::ServerStatus, String> {
    tauri::async_runtime::spawn_blocking(move || {
        servers::query(&address, std::time::Duration::from_secs(4))
    })
    .await
    .map_err(|e| format!("The server check stopped unexpectedly: {e}"))
}

/// The project page on GitHub (the repository was renamed to Maple-Client; GitHub redirects the old name).
const GITHUB_URL: &str = "https://github.com/tekaitu/Maple-Client";

#[tauri::command]
fn open_github() -> Result<(), String> {
    open_in_browser(GITHUB_URL)
}

/// The product page: the one address the header's Subscribe button opens.
const WEBSITE_URL: &str = "https://mapleclient.net";

#[tauri::command]
fn open_website() -> Result<(), String> {
    open_in_browser(WEBSITE_URL)
}

/// The newest official Maple Client release, compared with this build.
#[tauri::command]
async fn check_for_updates() -> Result<updater::UpdateCheck, String> {
    let fetched = tauri::async_runtime::spawn_blocking(|| updater::check(env!("CARGO_PKG_VERSION"))).await;
    match fetched {
        Ok(result) => result,
        Err(e) => Err(format!("The update check stopped unexpectedly: {e}")),
    }
}

/// Open a release page, but only the project's own pages.
#[tauri::command]
fn open_update_page(url: String) -> Result<(), String> {
    if !updater::allowed_page(&url) {
        return Err("Only official Maple Client release pages can be opened.".to_string());
    }
    open_in_browser(&url)
}

#[tauri::command]
async fn load_settings(app: AppHandle) -> Result<SettingsState, String> {
    let total = system::total_ram_mb();
    let defaults = default_settings(&app, total)?;
    let loaded = settings::load(&settings_file(&app)?, &defaults);
    build_state(&app, loaded, total)
}

#[tauri::command]
async fn save_settings(app: AppHandle, settings: Settings) -> Result<SaveOutcome, String> {
    let total = system::total_ram_mb();
    let cleaned = settings::normalize(settings);
    let errors = settings::validate(&cleaned, total);
    if !errors.is_empty() {
        return Ok(SaveOutcome {
            ok: false,
            errors,
            state: None,
        });
    }
    settings::save(&settings_file(&app)?, &cleaned)?;
    let loaded = settings::Loaded {
        settings: cleaned,
        status: LoadStatus::Loaded,
        message: None,
    };
    Ok(SaveOutcome {
        ok: true,
        errors: Vec::new(),
        state: Some(build_state(&app, loaded, total)?),
    })
}

#[tauri::command]
async fn reset_settings(app: AppHandle) -> Result<SettingsState, String> {
    let total = system::total_ram_mb();
    let defaults = default_settings(&app, total)?;
    settings::save(&settings_file(&app)?, &defaults)?;
    let loaded = settings::Loaded {
        settings: defaults,
        status: LoadStatus::Loaded,
        message: None,
    };
    build_state(&app, loaded, total)
}

#[tauri::command]
async fn validate_directory(path: String) -> Result<installer::DirectoryValidation, String> {
    tauri::async_runtime::spawn_blocking(move || installer::validate_directory_path(&path))
        .await
        .map_err(|e| format!("Directory validation failed: {e}"))
}

#[tauri::command]
async fn installer_inspect(target_dir: Option<String>) -> Result<installer::InstallerInspection, String> {
    tauri::async_runtime::spawn_blocking(move || installer::inspect_install(target_dir.as_deref()))
        .await
        .map_err(|e| format!("Installer inspection failed: {e}"))
}

#[tauri::command]
async fn installer_run(
    app: AppHandle,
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
    tauri::async_runtime::spawn_blocking(move || installer::launch_installed_binary(&executable_path))
        .await
        .map_err(|e| format!("Could not launch Maple Client: {e}"))?
}


// ---------------------------------------------------------------- game

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct GameStatus {
    installed: bool,
    minecraft: String,
    loader: Option<String>,
    game_dir: String,
    running: bool,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct GameInstallResult {
    /// "installed", "cancelled" or "failed"
    status: &'static str,
    message: Option<String>,
    loader: Option<String>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct LaunchResult {
    started: bool,
    message: Option<String>,
    log_path: Option<String>,
}

#[derive(Serialize, Clone)]
#[serde(rename_all = "camelCase")]
struct GameExit {
    code: Option<i32>,
    log_path: String,
    /// The person pressed Stop.
    stopped: bool,
    /// Set when the game ended unexpectedly: the end of the log, the crash report and a likely cause.
    crash: Option<crashlog::CrashInfo>,
}

fn game_root(app: &AppHandle) -> Result<(PathBuf, u32), String> {
    let total = system::total_ram_mb();
    let defaults = default_settings(app, total)?;
    let file = settings_file(app)?;
    let loaded = settings::load(&file, &defaults).settings;
    let dir = if loaded.game_dir.trim().is_empty() { defaults.game_dir } else { loaded.game_dir };
    Ok((PathBuf::from(dir), loaded.memory_mb))
}

/// "fabric" or "vanilla"; anything else is refused so a bad value never reaches a file path.
fn parse_loader(loader: &str) -> Result<bool, String> {
    match loader {
        "fabric" => Ok(true),
        "vanilla" => Ok(false),
        _ => Err("Unknown loader.".to_string()),
    }
}

fn check_version(version: &str) -> Result<(), String> {
    if game::supported_release(version) {
        Ok(())
    } else {
        Err(format!("Minecraft {version} is not supported by this launcher."))
    }
}

fn game_running(state: &GameState) -> bool {
    match state.child.lock() {
        Ok(mut slot) => match slot.as_mut() {
            Some(child) => matches!(child.try_wait(), Ok(None)),
            None => false,
        },
        Err(_) => false,
    }
}

/// Minecraft releases the launcher can set up, newest first. Falls back to the
/// built-in target when Mojang's list cannot be reached.
#[tauri::command]
async fn list_game_versions() -> Result<Vec<String>, String> {
    let fetched = tauri::async_runtime::spawn_blocking(game::list_versions).await;
    Ok(match fetched {
        Ok(Ok(list)) if !list.is_empty() => list,
        _ => vec![TARGET_MINECRAFT.to_string()],
    })
}

/// Mojang's whole version list, with snapshots and older releases marked as not
/// installable. Falls back to the built-in target when Mojang cannot be reached.
#[tauri::command]
async fn list_game_version_catalog() -> Result<Vec<game::VersionEntry>, String> {
    let fetched = tauri::async_runtime::spawn_blocking(game::list_catalog).await;
    Ok(match fetched {
        Ok(Ok(list)) if !list.is_empty() => list,
        _ => vec![game::VersionEntry {
            id: TARGET_MINECRAFT.to_string(),
            kind: "release".to_string(),
            released: None,
            supported: true,
            java_major: None,
        }],
    })
}

#[tauri::command]
fn game_status(
    app: AppHandle,
    state: State<'_, GameState>,
    version: String,
    loader: String,
) -> Result<GameStatus, String> {
    check_version(&version)?;
    let fabric = parse_loader(&loader)?;
    let (root, _) = game_root(&app)?;
    let info = game::installed(&root, &version, fabric);
    Ok(GameStatus {
        installed: info.is_some(),
        minecraft: version,
        loader: info.and_then(|i| i.loader),
        game_dir: root.display().to_string(),
        running: game_running(&state),
    })
}

#[tauri::command]
fn list_instances(app: AppHandle) -> Result<Vec<game::InstanceSummary>, String> {
    let (root, _) = game_root(&app)?;
    Ok(game::list_instances(&root))
}

#[tauri::command]
fn list_instance_views(app: AppHandle) -> Result<Vec<instance::InstanceView>, String> {
    let (root, _) = game_root(&app)?;
    Ok(instance::list(&root))
}

#[tauri::command]
fn instance_contents(app: AppHandle, id: String) -> Result<instance::InstanceContents, String> {
    let (root, _) = game_root(&app)?;
    let cfg = instance::find(&root, &id).ok_or_else(|| "That instance no longer exists.".to_string())?;
    Ok(instance::contents(&instance::game_dir(&root, &cfg)))
}

fn prepare_instance_core(app: &AppHandle, root: &Path, cfg: &instance::InstanceConfig) {
    if cfg.loader != "fabric" {
        return;
    }
    let mods_dir = instance::game_dir(root, cfg).join("mods");
    let cache = core_cache_dir(app).ok();
    let mc_version = cfg.minecraft.clone();
    let _ = maple_core::prepare_with_cache(&mods_dir, cache.as_deref(), &mc_version);
}

/// Save the instance's own settings. The previous file is kept next to the store
/// so a change made by a suggested fix can be undone by hand.
#[tauri::command]
fn save_instance(app: AppHandle, config: instance::InstanceConfig) -> Result<instance::InstanceView, String> {
    let (root, _) = game_root(&app)?;
    let existing = instance::find(&root, &config.id);
    if let Some(previous) = &existing {
        let backup = root.join("unlimited-instances.backup.json");
        if let Ok(text) = serde_json::to_string_pretty(previous) {
            let _ = std::fs::write(backup, text);
        }
    }
    // Editing the other settings must not drop an installed OptiFine or recorded playtime.
    let mut config = config;
    if let Some(previous) = &existing {
        if config.optifine.is_none() {
            config.optifine = previous.optifine.clone();
        }
        config.play_time_ms = config.play_time_ms.max(previous.play_time_ms);
        config.launch_count = config.launch_count.max(previous.launch_count);
    }
    let saved = instance::upsert(&root, config)?;
    prepare_instance_core(&app, &root, &saved);
    let info = game::installed_infos(&root).into_iter().find(|i| i.profile_id == saved.id);
    Ok(instance::view(&root, &saved, info.as_ref()))
}

#[tauri::command]
fn get_playtime_stats(app: AppHandle) -> Result<instance::PlaytimeStats, String> {
    let (root, _) = game_root(&app)?;
    Ok(instance::playtime_stats(&root))
}

#[tauri::command]
fn clone_instance(app: AppHandle, id: String, name: String, copy_data: bool) -> Result<instance::InstanceView, String> {
    let (root, _) = game_root(&app)?;
    let cloned = instance::clone_instance(&root, &id, &name, copy_data)?;
    prepare_instance_core(&app, &root, &cloned);
    let info = game::installed_infos(&root).into_iter().find(|i| i.profile_id == cloned.id);
    Ok(instance::view(&root, &cloned, info.as_ref()))
}

#[tauri::command]
fn delete_instance(app: AppHandle, id: String, delete_files: bool) -> Result<(), String> {
    let (root, _) = game_root(&app)?;
    instance::delete_instance(&root, &id, delete_files)
}

/// Fabric Loader versions Fabric lists for a Minecraft version, newest first.
#[tauri::command]
async fn fabric_loader_versions(version: String) -> Result<Vec<game::FabricLoader>, String> {
    check_version(&version)?;
    if !game::supports_fabric(&version) {
        return Err("Fabric requires Minecraft 1.14 or newer.".to_string());
    }
    let fetched = tauri::async_runtime::spawn_blocking(move || game::fabric_loaders(&version)).await;
    match fetched {
        Ok(Ok(list)) => Ok(list),
        Ok(Err(game::GameError::Failed(m))) => Err(m),
        Ok(Err(game::GameError::Cancelled)) => Err("The request was cancelled.".to_string()),
        Err(e) => Err(format!("Could not reach Fabric: {e}")),
    }
}

/// Work out why the game stopped, with the evidence it is based on.
#[tauri::command]
fn diagnose_crash(
    app: AppHandle,
    log_tail: String,
    report: Option<String>,
    version: String,
    loader: String,
    java_major: Option<u32>,
    instance_id: Option<String>,
) -> Result<crashfix::Diagnosis, String> {
    let (root, memory) = game_root(&app)?;
    let cfg = instance_id.as_deref().and_then(|id| instance::find(&root, id));
    let required = game::installed(&root, &version, loader == "fabric").and_then(|i| i.java_major);
    let context = crashfix::Context {
        minecraft: version,
        required_java: required,
        java_major,
        memory_mb: cfg.as_ref().and_then(|c| c.memory_mb).or(Some(memory)),
        total_ram_mb: Some(system::total_ram_mb()),
        fabric: loader == "fabric",
        loader_version: cfg.as_ref().and_then(|c| c.loader_version.clone()),
    };
    Ok(crashfix::diagnose(report.as_deref(), &log_tail, &context))
}

#[tauri::command]
fn list_skins(app: AppHandle) -> Result<Vec<skins::SkinView>, String> {
    let (root, _) = game_root(&app)?;
    Ok(skins::list(&root))
}

#[tauri::command]
fn add_skin_file(app: AppHandle, name: String, model: String, data_base64: String) -> Result<skins::SkinView, String> {
    let (root, _) = game_root(&app)?;
    let bytes = skins::b64_decode(&data_base64).ok_or("The skin file could not be read.")?;
    skins::add(&root, &name, &model, "file", &bytes)
}

#[tauri::command]
async fn add_skin_player(app: AppHandle, player: String) -> Result<skins::SkinView, String> {
    let (root, _) = game_root(&app)?;
    tauri::async_runtime::spawn_blocking(move || {
        let client = skins::http_client()?;
        let (name, png, model) = skins::fetch_player_skin(&client, &skins::Endpoints::production(), &player)?;
        skins::add(&root, &format!("{name}'s skin"), &model, &format!("player:{name}"), &png)
    })
    .await
    .map_err(|e| e.to_string())?
}

#[tauri::command]
async fn add_skin_url(app: AppHandle, url: String, name: String, model: String) -> Result<skins::SkinView, String> {
    let (root, _) = game_root(&app)?;
    tauri::async_runtime::spawn_blocking(move || {
        let client = skins::http_client()?;
        let png = skins::download_texture(&client, url.trim())?;
        skins::add(&root, &name, &model, "url", &png)
    })
    .await
    .map_err(|e| e.to_string())?
}

#[tauri::command]
fn set_skin_model(app: AppHandle, id: String, model: String) -> Result<skins::SkinView, String> {
    let (root, _) = game_root(&app)?;
    skins::set_model(&root, &id, &model)
}

#[tauri::command]
fn remove_skin(app: AppHandle, id: String) -> Result<(), String> {
    let (root, _) = game_root(&app)?;
    skins::remove(&root, &id)
}

/// Uploads a library skin to the signed-in Minecraft account.
#[tauri::command]
async fn apply_skin(
    app: AppHandle,
    auth: State<'_, AuthState>,
    cache: State<'_, AppearanceCache>,
    id: String,
) -> Result<(), String> {
    let (token, profile_id, profile_name) = auth
        .session
        .lock()
        .ok()
        .and_then(|s| {
            s.as_ref()
                .map(|s| (s.mc_token.clone(), s.profile.id.clone(), s.profile.name.clone()))
        })
        .ok_or("Sign in with Microsoft first. Offline players have no account to change.")?;
    let (root, _) = game_root(&app)?;
    tauri::async_runtime::spawn_blocking(move || {
        let (stored, png) = skins::get(&root, &id)?;
        let client = skins::http_client()?;
        skins::apply(&client, &skins::Endpoints::production(), &token, &stored.model, &png)
    })
    .await
    .map_err(|e| e.to_string())??;
    if let Ok(mut map) = cache.0.lock() {
        map.remove(&profile_id.trim().to_ascii_lowercase());
        map.remove(&profile_name.trim().to_ascii_lowercase());
    }
    Ok(())
}

/// Remembered appearances, so opening the account menu, the Accounts page and
/// the Skins page does not re-download the same skin three times. Bounded and
/// short-lived: a skin change shows up within five minutes.
const APPEARANCE_TTL: std::time::Duration = std::time::Duration::from_secs(300);

#[derive(Default)]
struct AppearanceCache(Mutex<std::collections::HashMap<String, (std::time::Instant, skins::Appearance)>>);

async fn appearance_for(cache: &AppearanceCache, player: String, force: bool) -> Result<skins::Appearance, String> {
    let key = player.trim().to_ascii_lowercase();
    if key.is_empty() {
        return Err("No player was given.".to_string());
    }
    if !force {
        if let Ok(map) = cache.0.lock() {
            if let Some((at, appearance)) = map.get(&key) {
                if at.elapsed() < APPEARANCE_TTL {
                    return Ok(appearance.clone());
                }
            }
        }
    }
    let lookup = player.clone();
    // Keep Mojang's reason (rate limit, rejected texture host, timeout) instead
    // of turning every failure into "could not be loaded".
    let appearance = tauri::async_runtime::spawn_blocking(move || {
        let client = skins::http_client()?;
        skins::fetch_appearance(&client, &skins::Endpoints::production(), &lookup)
    })
    .await
    .map_err(|e| e.to_string())??;
    if let Ok(mut map) = cache.0.lock() {
        if map.len() >= 32 {
            map.clear();
        }
        map.insert(key, (std::time::Instant::now(), appearance.clone()));
    }
    Ok(appearance)
}

/// Every cape the signed-in account owns, with the active one marked. Minecraft
/// offers no way for another launcher to equip a cape, so this only feeds the
/// library the Skins page shows and the preview it draws.
#[tauri::command]
async fn account_capes(auth: State<'_, AuthState>) -> Result<Vec<skins::OwnedCape>, String> {
    let token = auth
        .session
        .lock()
        .ok()
        .and_then(|s| s.as_ref().map(|s| s.mc_token.clone()))
        .ok_or("Sign in with Microsoft to see the capes your account owns.")?;
    tauri::async_runtime::spawn_blocking(move || {
        let client = skins::http_client()?;
        skins::fetch_owned_capes(&client, &token)
    })
    .await
    .map_err(|e| e.to_string())?
}

/// A player's skin, arm model and own cape, ready to draw. The window never
/// talks to Mojang's image host: the PNGs arrive as data addresses.
#[tauri::command]
async fn player_appearance(
    state: State<'_, AppearanceCache>,
    player: String,
    force: Option<bool>,
) -> Result<skins::Appearance, String> {
    appearance_for(&state, player, force.unwrap_or(false)).await
}

/// The current skin of a player (by id or name) as a PNG data address, for
/// avatars. A missing skin is an error rather than an empty success, so the
/// avatar falls back to the player's initial instead of an unusable address.
#[tauri::command]
async fn player_skin(state: State<'_, AppearanceCache>, player: String) -> Result<Option<String>, String> {
    let appearance = appearance_for(&state, player, false).await?;
    if appearance.skin.is_empty() {
        return Err("That player has no skin to show.".to_string());
    }
    Ok(Some(appearance.skin))
}

#[tauri::command]
fn list_profiles(app: AppHandle) -> Result<Vec<game::Profile>, String> {
    let (root, _) = game_root(&app)?;
    Ok(game::list_profiles(&root))
}

#[tauri::command]
fn create_profile(app: AppHandle, name: String, version: String, loader: String) -> Result<game::Profile, String> {
    check_version(&version)?;
    let fabric = parse_loader(&loader)?;
    let (root, _) = game_root(&app)?;
    game::create_profile(&root, &name, &version, fabric)
}

#[tauri::command]
fn delete_profile(app: AppHandle, id: String) -> Result<(), String> {
    let (root, _) = game_root(&app)?;
    game::delete_profile(&root, &id)
}

/// Shared by a first install, a repair and a loader change: one download at a
/// time, real progress events, and a cancel flag the interface can set.
async fn start_install(
    app: AppHandle,
    state: &GameState,
    version: String,
    loader: String,
    loader_version: Option<String>,
) -> Result<GameInstallResult, String> {
    let failed = |m: String| GameInstallResult { status: "failed", message: Some(m), loader: None };
    check_version(&version)?;
    let fabric = parse_loader(&loader)?;
    if fabric && !game::supports_fabric(&version) {
        return Ok(failed(
            "Fabric requires Minecraft 1.14 or newer. Switch the loader to Vanilla for classic versions.".to_string(),
        ));
    }
    let loader_version = loader_version.filter(|v| !v.trim().is_empty());
    if let Some(v) = &loader_version {
        if !v.chars().all(|c| c.is_ascii_alphanumeric() || c == '.' || c == '-' || c == '+') {
            return Err("That Fabric Loader version does not look right.".to_string());
        }
    }
    let cancel = Arc::new(AtomicBool::new(false));
    {
        let mut slot = state.install_cancel.lock().map_err(|_| "Installer state is unavailable.".to_string())?;
        if slot.is_some() {
            return Err("The game files are already being downloaded.".to_string());
        }
        *slot = Some(cancel.clone());
    }
    let (root, _) = match game_root(&app) {
        Ok(v) => v,
        Err(e) => {
            if let Ok(mut slot) = state.install_cancel.lock() {
                *slot = None;
            }
            return Ok(failed(e));
        }
    };

    let emitter = app.clone();
    let flag = cancel.clone();
    let install_root = root.clone();
    let worker = tauri::async_runtime::spawn_blocking(move || {
        game::install(&install_root, &version, fabric, loader_version.as_deref(), &flag, &move |p| {
            let _ = emitter.emit(GAME_PROGRESS_EVENT, p);
        })
    })
    .await;

    if let Ok(mut slot) = state.install_cancel.lock() {
        *slot = None;
    }
    Ok(match worker {
        Err(e) => failed(format!("The download stopped unexpectedly: {e}")),
        Ok(Err(game::GameError::Cancelled)) => GameInstallResult { status: "cancelled", message: None, loader: None },
        Ok(Err(game::GameError::Failed(m))) => failed(m),
        Ok(Ok(info)) => {
            if info.loader.is_some() {
                let cache = core_cache_dir(&app).ok();
                let mods_dir = game::instance_dir(&root, &info.profile_id).join("mods");
                let _ = maple_core::prepare_with_cache(&mods_dir, cache.as_deref(), &info.minecraft);
                for view in instance::list(&root) {
                    if view.loader == "fabric" && view.minecraft == info.minecraft {
                        if let Some(cfg) = instance::find(&root, &view.id) {
                            prepare_instance_core(&app, &root, &cfg);
                        }
                    }
                }
            }
            GameInstallResult { status: "installed", message: None, loader: info.loader }
        }
    })
}

#[tauri::command]
async fn install_game(
    app: AppHandle,
    state: State<'_, GameState>,
    version: String,
    loader: String,
    loader_version: Option<String>,
) -> Result<GameInstallResult, String> {
    start_install(app, &state, version, loader, loader_version).await
}

/// Download anything missing or damaged again, keeping worlds, mods and settings.
/// Install OptiFine from the jar the person downloaded from optifine.net.
///
/// The jar is checked before anything is written: it must be an OptiFine build
/// for this instance's Minecraft version, and it must be a Vanilla instance,
/// because OptiFine replaces the game's own launcher.
#[tauri::command]
async fn install_optifine(
    app: AppHandle,
    id: String,
    file_name: String,
    data_base64: String,
) -> Result<instance::InstanceView, String> {
    let (root, _) = game_root(&app)?;
    let mut cfg = instance::find(&root, &id).ok_or_else(|| "That instance no longer exists.".to_string())?;
    if cfg.loader != "vanilla" {
        return Err(
            "OptiFine replaces the game's own launcher, so it only works in a Vanilla instance. Create a Vanilla instance for it."
                .to_string(),
        );
    }
    let minecraft = cfg.minecraft.clone();
    let bytes = base64::decode(&data_base64)?;
    let install_root = root.clone();
    let edition = tauri::async_runtime::spawn_blocking(move || {
        optifine::install(&install_root, &minecraft, &file_name, &bytes)
    })
    .await
    .map_err(|e| format!("The install stopped unexpectedly: {e}"))??;
    cfg.optifine = Some(edition);
    let saved = instance::upsert(&root, cfg)?;
    let info = game::installed_infos(&root).into_iter().find(|i| i.profile_id == saved.id);
    Ok(instance::view(&root, &saved, info.as_ref()))
}

#[tauri::command]
async fn list_optifine_editions(minecraft: String) -> Result<Vec<optifine::OptifineEdition>, String> {
    check_version(&minecraft)?;
    tauri::async_runtime::spawn_blocking(move || optifine::list_editions(&minecraft))
        .await
        .map_err(|e| format!("Could not check OptiFine builds: {e}"))?
}

#[tauri::command]
async fn download_optifine(
    app: AppHandle,
    id: String,
    file_name: Option<String>,
) -> Result<instance::InstanceView, String> {
    let (root, _) = game_root(&app)?;
    let mut cfg = instance::find(&root, &id).ok_or_else(|| "That instance no longer exists.".to_string())?;
    if cfg.loader != "vanilla" {
        return Err(
            "OptiFine replaces the game's own launcher, so it only works in a Vanilla instance. Create a Vanilla instance for it."
                .to_string(),
        );
    }
    let minecraft = cfg.minecraft.clone();
    let install_root = root.clone();
    let edition = tauri::async_runtime::spawn_blocking(move || {
        optifine::download_edition(&install_root, &minecraft, file_name.as_deref())
    })
    .await
    .map_err(|e| format!("The download stopped unexpectedly: {e}"))??;
    cfg.optifine = Some(edition);
    let saved = instance::upsert(&root, cfg)?;
    let info = game::installed_infos(&root).into_iter().find(|i| i.profile_id == saved.id);
    Ok(instance::view(&root, &saved, info.as_ref()))
}

/// Stop starting the instance through OptiFine. Its jar stays in `libraries/`
/// so nothing has to be downloaded again, and no world or mod is touched.
#[tauri::command]
fn remove_optifine(app: AppHandle, id: String) -> Result<instance::InstanceView, String> {
    let (root, _) = game_root(&app)?;
    let mut cfg = instance::find(&root, &id).ok_or_else(|| "That instance no longer exists.".to_string())?;
    cfg.optifine = None;
    let saved = instance::upsert(&root, cfg)?;
    let info = game::installed_infos(&root).into_iter().find(|i| i.profile_id == saved.id);
    Ok(instance::view(&root, &saved, info.as_ref()))
}

#[tauri::command]
async fn repair_instance(
    app: AppHandle,
    state: State<'_, GameState>,
    id: String,
) -> Result<GameInstallResult, String> {
    let (root, _) = game_root(&app)?;
    let cfg = instance::find(&root, &id).ok_or_else(|| "That instance no longer exists.".to_string())?;
    start_install(app, &state, cfg.minecraft, cfg.loader, cfg.loader_version).await
}

/// Change the Fabric Loader of an instance without losing its worlds or mods.
#[tauri::command]
async fn switch_fabric_loader(
    app: AppHandle,
    state: State<'_, GameState>,
    id: String,
    loader_version: String,
) -> Result<GameInstallResult, String> {
    let (root, _) = game_root(&app)?;
    let cfg = instance::find(&root, &id).ok_or_else(|| "That instance no longer exists.".to_string())?;
    if cfg.loader != "fabric" {
        return Err("Only Fabric instances have a loader version.".to_string());
    }
    let old_dir = instance::game_dir(&root, &cfg);
    let result = start_install(
        app.clone(),
        &state,
        cfg.minecraft.clone(),
        "fabric".to_string(),
        Some(loader_version),
    )
    .await?;
    if result.status != "installed" {
        return Ok(result);
    }
    let Some(info) = game::installed(&root, &cfg.minecraft, true) else {
        return Ok(result);
    };
    let mut updated = cfg.clone();
    let new_dir = game::instance_dir(&root, &info.profile_id);
    if cfg.game_dir.is_none() && old_dir.is_dir() && old_dir != new_dir {
        // The game folder follows the loader profile so worlds and mods stay with it.
        if !new_dir.exists() {
            if std::fs::rename(&old_dir, &new_dir).is_err() {
                // A locked file (antivirus, a running game) keeps the old folder in use.
                updated.game_dir = Some(old_dir.display().to_string());
            }
        } else {
            updated.game_dir = Some(old_dir.display().to_string());
        }
    }
    updated.id = info.profile_id.clone();
    updated.loader_version = info.loader.clone();
    let _ = instance::remove(&root, &cfg.id);
    let saved = instance::upsert(&root, updated)?;
    prepare_instance_core(&app, &root, &saved);
    Ok(result)
}

#[tauri::command]
fn cancel_game_install(state: State<'_, GameState>) -> bool {
    match state.install_cancel.lock() {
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

/// Start Minecraft. `mode` is "offline" (needs `username`) or "microsoft"
/// (uses the account that is signed in right now). Offline play needs no
/// sign-in; it relies on the player owning the game (see the license).
#[tauri::command]
async fn launch_game(
    app: AppHandle,
    state: State<'_, GameState>,
    auth: State<'_, AuthState>,
    maple: State<'_, maple_auth::MapleAuthState>,
    appearance: State<'_, LauncherAppearanceState>,
    bridge_state: State<'_, bridge::BridgeState>,
    java_path: String,
    mode: String,
    username: Option<String>,
    version: String,
    loader: String,
    profile: Option<String>,
    instance_id: Option<String>,
    // A server to open straight away, used by the Servers page's Join.
    server: Option<String>,
) -> Result<LaunchResult, String> {
    let refuse = |m: &str| Ok(LaunchResult { started: false, message: Some(m.to_string()), log_path: None });
    check_version(&version)?;
    let fabric = parse_loader(&loader)?;
    if game_running(&state) {
        return refuse("Minecraft is already running.");
    }
    let session = auth.session.lock().ok().and_then(|s| s.clone());
    let player = match mode.as_str() {
        "offline" => match game::Player::offline(username.as_deref().unwrap_or("").trim()) {
            Ok(p) => p,
            Err(m) => return refuse(&m),
        },
        "microsoft" => match &session {
            Some(s) => game::Player {
                name: s.profile.name.clone(),
                uuid: s.profile.id.clone(),
                access_token: s.mc_token.clone(),
                user_type: "msa",
            },
            None => return refuse("Sign in with Microsoft first, or play offline."),
        },
        _ => return refuse("Unknown play mode."),
    };

    let mut java = PathBuf::from(java_path.trim());
    if !java.is_file() {
        return refuse("Java was not found at the saved location. Re-scan Java and try again.");
    }
    let (root, memory) = game_root(&app)?;
    // Per-instance choices win over the launcher-wide settings, and only when they
    // still match the install they belong to.
    let instance_cfg = match instance_id.as_deref().filter(|id| !id.is_empty()) {
        Some(id) => match instance::find(&root, id) {
            Some(cfg) if cfg.minecraft == version && cfg.loader == loader => Some(cfg),
            _ => return refuse("That instance no longer matches the selected game. Pick it again in the Library."),
        },
        None => None,
    };
    let mut memory = memory;
    if let Some(cfg) = &instance_cfg {
        if let Some(path) = cfg.java_path.as_deref().map(PathBuf::from) {
            if path.is_file() {
                java = path;
            }
        }
        if let Some(m) = cfg.memory_mb {
            memory = m;
        }
    }
    // Window size and extra JVM options come from the settings file. A settings
    // problem must not stop a launch, so defaults are used when loading fails.
    let stored = match default_settings(&app, system::total_ram_mb()) {
        Ok(defaults) => match settings_file(&app) {
            Ok(file) => settings::load(&file, &defaults).settings,
            Err(_) => defaults,
        },
        Err(_) => Settings::default(),
    };
    let mut jvm_args: Vec<String> = stored
        .jvm_args
        .split_whitespace()
        .filter(|a| a.len() <= 512 && !a.contains('\0'))
        .map(str::to_string)
        .collect();
    if let Some(cfg) = &instance_cfg {
        jvm_args.extend(
            cfg.jvm_args
                .split_whitespace()
                .filter(|a| a.len() <= 512 && !a.contains('\0'))
                .map(str::to_string),
        );
    }
    let launch_options = game::LaunchOptions {
        memory_mb: memory,
        window_width: stored.window_width,
        window_height: stored.window_height,
        jvm_args,
        quick_play: server
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty()),
    };
    let Some(info) = game::installed(&root, &version, fabric) else {
        return refuse("The game files are not installed yet.");
    };
    let needed_java = info
        .java_major
        .unwrap_or_else(|| game::required_java_for(&version));
    let inspected_java = java::inspect(&java, "");
    let actual_major = inspected_java
        .ran
        .then(|| java::parse_java_major(&inspected_java.output))
        .flatten();
    if !actual_major.map_or(false, |m| java::fits_requirement(m, needed_java)) {
        let roots = runtime::managed_roots(&runtime_dir(&app)?);
        let detection = java::detect(None, &roots);
        if let Some((better, _)) = java::best_for_requirement(&detection, needed_java) {
            java = PathBuf::from(better);
        } else {
            let detail = actual_major
                .map(|m| format!(" (selected Java is {m})"))
                .unwrap_or_default();
            return refuse(&format!(
                "Minecraft {version} requires Java {needed_java}{detail}. Install Java {needed_java} in Settings or press Set up & play."
            ));
        }
    }

    let instance_id = match profile.as_deref() {
        Some(id) => match game::list_profiles(&root).into_iter().find(|p| p.id == id) {
            Some(p) if p.minecraft == version && p.fabric == fabric => Some(p.id),
            _ => return refuse("That profile no longer matches the selected game. Pick it again in the Library."),
        },
        None => None,
    };
    let game_dir = instance_cfg.as_ref().map(|cfg| instance::game_dir(&root, cfg));
    if fabric {
        // Maple Core is a mandatory built-in component: verify/repair it (and Fabric API) before launch.
        let mods_dir = game_dir
            .as_ref()
            .map(|dir| dir.join("mods"))
            .unwrap_or_else(|| game::instance_dir(&root, instance_id.as_deref().unwrap_or(&info.profile_id)).join("mods"));
        let mc_version = version.clone();
        let cache_dir = core_cache_dir(&app).ok();
        match tauri::async_runtime::spawn_blocking(move || {
            maple_core::prepare_with_cache(&mods_dir, cache_dir.as_deref(), &mc_version)
        })
        .await
        {
            Ok(Ok(())) => {}
            Ok(Err(m)) => return refuse(&m),
            Err(_) => return refuse("Preparing Maple Core was interrupted. Try again."),
        }
    }
    let spec = match game::build_launch(
        &root,
        &info,
        &java,
        &launch_options,
        &player,
        env!("CARGO_PKG_VERSION"),
        instance_cfg.as_ref().map(|cfg| cfg.id.as_str()),
        game_dir.as_deref(),
        instance_cfg.as_ref().and_then(|cfg| cfg.optifine.as_deref()),
    ) {
        Ok(s) => s,
        Err(m) => return refuse(&m),
    };

    let log_dir = root.join("logs");
    let _ = std::fs::create_dir_all(&log_dir);
    let log_path = log_dir.join(crashlog::LAUNCH_LOG);
    let (out, err) = match std::fs::File::create(&log_path).and_then(|f| f.try_clone().map(|g| (f, g))) {
        Ok(pair) => pair,
        Err(e) => return refuse(&format!("Could not create the log file: {e}")),
    };
    {
        // The first lines say what is being started. The access token is never written here.
        use std::io::Write;
        let mut head = &out;
        let _ = writeln!(
            head,
            "[Maple Client {}] Starting Minecraft {} ({})",
            env!("CARGO_PKG_VERSION"),
            version,
            if fabric { "Fabric" } else { "Vanilla" }
        );
        let _ = writeln!(head, "[Maple Client] Java: {}", java.display());
        let _ = writeln!(head, "[Maple Client] Memory: {memory} MB");
        let _ = writeln!(head, "[Maple Client] Player: {} ({})", player.name, mode);
        let _ = writeln!(head, "[Maple Client] Game folder: {}", spec.cwd.display());
        let _ = writeln!(head, "----------------------------------------");
    }
    let started_at = std::time::SystemTime::now();
    let launch_clock = std::time::Instant::now();
    let token = player.access_token.clone();
    let instance_dir = spec.cwd.clone();
    state.stopped.store(false, Ordering::SeqCst);
    if let Ok(mut slot) = state.instance.lock() {
        *slot = Some(instance_dir.clone());
    }

    let initial_server = launch_options
        .quick_play
        .as_deref()
        .and_then(discord::normalize_server_address)
        .map(|(_, ip)| ip);
    update_active_server(&app, initial_server);

    // Start ephemeral loopback IPC bridge for Maple Core runtime identity/cosmetics and live server state.
    // Tokens are passed strictly through child process env vars and never written to launch logs.
    // The bridge receives ONLY a least-privilege read-only `mpl_md_*` token (never `mpl_la_*` or `mpl_lr_*`).
    bridge_state.stop_active();
    let app_for_mod_tok = app.clone();
    let mod_api_base = maple_auth::api_base();
    let (maple_mod_token, maple_mod_exp) = tauri::async_runtime::spawn_blocking(move || {
        let state = app_for_mod_tok.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        match maple_auth::renew_mod_token_for_bridge(&state, &mod_api_base, &store, None) {
            maple_auth::ModTokenRenewalOutcome::Ready {
                token,
                expires_at_epoch,
            } => {
                let cur_etag = state
                    .session
                    .lock()
                    .ok()
                    .and_then(|g| g.as_ref().and_then(|s| s.mod_bootstrap_etag.clone()));
                if let Ok(maple_auth::ModBootstrapFetchResult::Updated { payload: boot, etag }) =
                    maple_auth::fetch_mod_bootstrap_with_etag_err(
                        &mod_api_base,
                        Some(token.as_str()),
                        cur_etag.as_deref(),
                    )
                {
                    state.set_mod_bootstrap(boot, etag, maple_auth::now_unix_secs());
                }
                (Some(token), Some(expires_at_epoch))
            }
            maple_auth::ModTokenRenewalOutcome::Unauthorized(_)
            | maple_auth::ModTokenRenewalOutcome::Unavailable(_) => (None, None),
        }
    })
    .await
    .unwrap_or((None, None));
    let maple_session_opt = maple.session.lock().ok().and_then(|guard| guard.clone());
    let initial_boot_etag = maple_session_opt
        .as_ref()
        .and_then(|s| s.mod_bootstrap_etag.clone());
    let ms_profile = session.as_ref().map(|s| &s.profile);
    let mod_payload = maple_auth::build_mod_payload(maple_session_opt.as_ref(), ms_profile);
    let bridge_app = app.clone();
    let server_cb: bridge::ServerUpdateCallback = Arc::new(move |next_server| {
        update_active_server(&bridge_app, next_server);
    });
    let refresh_app = app.clone();
    let refresh_api_base = maple_auth::api_base();
    let mod_refresh_cb: bridge::ModTokenRefreshCallback = Arc::new(move |rejected_token| {
        let maple_state = refresh_app.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        match maple_auth::renew_mod_token_for_bridge(
            &maple_state,
            &refresh_api_base,
            &store,
            rejected_token,
        ) {
            maple_auth::ModTokenRenewalOutcome::Ready {
                token,
                expires_at_epoch,
            } => {
                let updated_sess = maple_state.session.lock().ok().and_then(|g| g.clone());
                let ms_prof = refresh_app
                    .try_state::<AuthState>()
                    .and_then(|s| s.session.lock().ok().and_then(|g| g.as_ref().map(|x| x.profile.clone())));
                let next_payload =
                    maple_auth::build_mod_payload(updated_sess.as_ref(), ms_prof.as_ref());
                bridge::ModTokenRefreshDecision::Ready {
                    token,
                    expires_at_epoch,
                    payload: Some(next_payload),
                }
            }
            maple_auth::ModTokenRenewalOutcome::Unauthorized(_) => {
                bridge::ModTokenRefreshDecision::Unauthorized
            }
            maple_auth::ModTokenRenewalOutcome::Unavailable(_) => {
                bridge::ModTokenRefreshDecision::Unavailable
            }
        }
    });
    let boot_app = app.clone();
    let mod_boot_cb: bridge::ModBootstrapUpdateCallback = Arc::new(move |boot, etag| {
        let maple_state = boot_app.state::<maple_auth::MapleAuthState>();
        maple_state.set_mod_bootstrap(
            boot.clone(),
            etag.map(str::to_string),
            maple_auth::now_unix_secs(),
        );
    });
    let asset_cache_dir = core_cache_dir(&app).ok().map(|d| d.join("cosmetic-assets"));
    let bridge_env = match bridge::start_with_bootstrap_and_cache(
        mod_payload,
        maple_auth::api_base(),
        maple_mod_token,
        maple_mod_exp,
        true,
        initial_boot_etag,
        asset_cache_dir,
        Some(server_cb),
        Some(mod_refresh_cb),
        Some(mod_boot_cb),
    ) {
        Ok(handle) => {
            let pair = (handle.url.clone(), handle.token.clone());
            if let Ok(mut slot) = bridge_state.0.lock() {
                *slot = Some(handle);
            }
            Some(pair)
        }
        Err(_) => None,
    };

    let mut command = std::process::Command::new(&spec.program);
    command
        .args(&spec.args)
        .current_dir(&spec.cwd)
        .stdin(std::process::Stdio::null())
        .stdout(out)
        .stderr(err);
    if let Some((url, bridge_token)) = bridge_env {
        command.env("MAPLE_BRIDGE_URL", url);
        command.env("MAPLE_BRIDGE_TOKEN", bridge_token);
    }
    if let Ok(look) = appearance.0.lock() {
        command.env("MAPLE_THEME", &look.theme);
        command.env("MAPLE_ACCENT", &look.accent);
    }
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        command.creation_flags(0x0800_0000); // no console window
    }
    let child = match command.spawn() {
        Ok(c) => c,
        Err(e) => {
            bridge_state.stop_active();
            update_active_server(&app, None);
            return refuse(&format!("Minecraft could not be started: {e}"));
        }
    };
    if let Ok(mut slot) = state.child.lock() {
        *slot = Some(child);
    }
    if let Some(cfg) = &instance_cfg {
        let now = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_millis() as u64)
            .unwrap_or(0);
        instance::touch(&root, &cfg.id, now);
    }

    // Report when the game closes, record playtime, watch latest.log for server changes, and shut down the bridge.
    let handle = app.clone();
    let slot = state.child.clone();
    let stopped = state.stopped.clone();
    let log_text = log_path.display().to_string();
    let mc_latest_log = spec.cwd.join("logs").join("latest.log");
    let stats_root = root.clone();
    let played_id = instance_cfg.as_ref().map(|c| c.id.clone());
    std::thread::spawn(move || {
        let mut mc_log_offset: u64 = std::fs::metadata(&mc_latest_log).map(|m| m.len()).unwrap_or(0);
        loop {
            std::thread::sleep(std::time::Duration::from_millis(700));
            for line in read_appended_log_lines(&mc_latest_log, &mut mc_log_offset) {
                if let Some(next_server) = discord::parse_log_server_transition(&line) {
                    update_active_server(&handle, next_server);
                }
            }
            let finished = match slot.lock() {
                Ok(mut guard) => match guard.as_mut() {
                    Some(child) => match child.try_wait() {
                        Ok(Some(status)) => Some(status.code()),
                        Ok(None) => None,
                        Err(_) => Some(None),
                    },
                    None => Some(None), // stopped from the app
                },
                Err(_) => Some(None),
            };
            if let Some(code) = finished {
                if let Ok(mut guard) = slot.lock() {
                    *guard = None;
                }
                if let Some(bs) = handle.try_state::<bridge::BridgeState>() {
                    bs.stop_active();
                }
                send_best_effort_mod_offline_heartbeat(&handle);
                update_active_server(&handle, None);
                let elapsed_ms = u64::try_from(launch_clock.elapsed().as_millis()).unwrap_or(u64::MAX);
                instance::record_playtime(&stats_root, played_id.as_deref(), elapsed_ms);
                let was_stopped = stopped.load(Ordering::SeqCst);
                let crash = (!was_stopped && code != Some(0)).then(|| {
                    crashlog::collect(&instance_dir, std::path::Path::new(&log_text), started_at, &[token.as_str()])
                });
                let _ = handle.emit(
                    GAME_EXITED_EVENT,
                    GameExit { code, log_path: log_text, stopped: was_stopped, crash },
                );
                return;
            }
        }
    });

    Ok(LaunchResult { started: true, message: None, log_path: Some(log_path.display().to_string()) })
}

#[tauri::command]
fn stop_game(app: AppHandle, state: State<'_, GameState>, bridge_state: State<'_, bridge::BridgeState>) -> bool {
    state.stopped.store(true, Ordering::SeqCst);
    let killed = match state.child.lock() {
        Ok(mut slot) => match slot.as_mut() {
            Some(child) => child.kill().is_ok(),
            None => false,
        },
        Err(_) => false,
    };
    bridge_state.stop_active();
    send_best_effort_mod_offline_heartbeat(&app);
    killed
}

/// New text of the game's launch log, from `offset` on (0 at the start). Access tokens are hidden.
#[tauri::command]
fn read_game_log(app: AppHandle, auth: State<'_, AuthState>, offset: u64) -> Result<crashlog::LogChunk, String> {
    let (root, _) = game_root(&app)?;
    let token = auth.session.lock().ok().and_then(|s| s.as_ref().map(|x| x.mc_token.clone()));
    let secrets: Vec<&str> = token.iter().map(String::as_str).collect();
    Ok(crashlog::read_chunk(&root.join("logs").join(crashlog::LAUNCH_LOG), offset, &secrets))
}

/// Opens one of the game's folders in the file explorer: "logs", "crash-reports" or "game".
#[tauri::command]
fn open_game_folder(app: AppHandle, state: State<'_, GameState>, kind: String) -> Result<(), String> {
    let (root, _) = game_root(&app)?;
    let instance = state.instance.lock().ok().and_then(|g| g.clone());
    let path = match kind.as_str() {
        "logs" => root.join("logs"),
        "crash-reports" => instance.clone().unwrap_or_else(|| root.clone()).join("crash-reports"),
        "resourcepacks" => instance.clone().unwrap_or_else(|| root.clone()).join("resourcepacks"),
        "game" => instance.unwrap_or(root),
        _ => return Err("Unknown folder.".to_string()),
    };
    std::fs::create_dir_all(&path).map_err(|e| format!("Could not create the folder: {e}"))?;
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        std::process::Command::new("explorer.exe")
            .arg(&path)
            .creation_flags(0x0800_0000)
            .spawn()
            .map(|_| ())
            .map_err(|e| format!("Could not open the folder: {e}"))
    }
    #[cfg(not(windows))]
    {
        Err(format!("Opening folders is only supported on Windows ({}).", path.display()))
    }
}

/// Open one instance's own game folder, not whichever ran last.
#[tauri::command]
fn open_instance_folder(app: AppHandle, id: String) -> Result<(), String> {
    let (root, _) = game_root(&app)?;
    let cfg = instance::find(&root, &id).ok_or_else(|| "That instance no longer exists.".to_string())?;
    let path = instance::game_dir(&root, &cfg);
    std::fs::create_dir_all(&path).map_err(|e| format!("Could not create the folder: {e}"))?;
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        std::process::Command::new("explorer.exe")
            .arg(&path)
            .creation_flags(0x0800_0000)
            .spawn()
            .map(|_| ())
            .map_err(|e| format!("Could not open the folder: {e}"))
    }
    #[cfg(not(windows))]
    {
        Err(format!("Opening folders is only supported on Windows ({}).", path.display()))
    }
}

#[tauri::command]
fn quit_app(app: AppHandle) {
    if let Some(life) = app.try_state::<AppLifecycleState>() {
        life.quitting.store(true, Ordering::SeqCst);
    }
    send_best_effort_launcher_offline_heartbeat(&app, true);
    if let Some(discord_state) = app.try_state::<discord::DiscordState>() {
        discord_state.clear();
    }
    app.exit(0);
}

// ---------------------------------------------------------------- mods

/// CurseForge's API needs a key; it is supplied when the launcher is built.
fn curseforge_key() -> Option<&'static str> {
    option_env!("LIMITEDFPS_CF_API_KEY").filter(|k| !k.trim().is_empty())
}

#[tauri::command]
fn curseforge_available() -> bool {
    curseforge_key().is_some()
}

/// The mods folder of the Fabric profile for `version`. Mods only apply to
/// Fabric, so the game has to be installed with Fabric first.
fn mods_folder(app: &AppHandle, version: &str, profile: Option<&str>) -> Result<PathBuf, String> {
    check_version(version)?;
    let (root, _) = game_root(app)?;
    let info = game::installed(&root, version, true)
        .ok_or_else(|| format!("Install Minecraft {version} with Fabric first (use Play on the Home page)."))?;
    // A selected instance owns its folder, which may be a custom one or a clone
    // that is not in the legacy profile list. Mods must go where that instance's
    // game actually looks, or an install would look successful and load nothing.
    let game_dir = match profile {
        Some(id) => {
            let cfg = instance::find(&root, id).ok_or("That instance no longer exists.")?;
            if cfg.minecraft != version {
                return Err(format!(
                    "This instance runs Minecraft {}, not {version}.",
                    cfg.minecraft
                ));
            }
            if cfg.loader != "fabric" {
                return Err("Mods need Fabric. Switch this instance to Fabric first.".to_string());
            }
            instance::game_dir(&root, &cfg)
        }
        None => game::instance_dir(&root, &info.profile_id),
    };
    let dir = game_dir.join("mods");
    std::fs::create_dir_all(&dir).map_err(|e| format!("Could not create the mods folder: {e}"))?;
    Ok(dir)
}

#[tauri::command]
async fn search_mods(
    provider: String,
    query: String,
    version: String,
    offset: u32,
    category: Option<String>,
    sort: Option<String>,
) -> Result<mods::SearchResult, String> {
    check_version(&version)?;
    let provider = mods::Provider::parse(&provider).ok_or("Unknown mod site.")?;
    tauri::async_runtime::spawn_blocking(move || {
        mods::search(provider, &query, &version, offset, category.as_deref(), sort.as_deref(), curseforge_key())
    })
        .await
        .map_err(|e| format!("The search stopped unexpectedly: {e}"))?
}

#[tauri::command]
async fn install_mod(
    app: AppHandle,
    provider: String,
    id: String,
    version: String,
    profile: Option<String>,
) -> Result<mods::InstallReport, String> {
    let provider = mods::Provider::parse(&provider).ok_or("Unknown mod site.")?;
    let dir = mods_folder(&app, &version, profile.as_deref())?;
    tauri::async_runtime::spawn_blocking(move || mods::install(provider, &id, &version, &dir, curseforge_key()))
        .await
        .map_err(|e| format!("The install stopped unexpectedly: {e}"))?
}

#[tauri::command]
fn list_mods(app: AppHandle, version: String, profile: Option<String>) -> Result<Vec<mods::InstalledMod>, String> {
    let dir = mods_folder(&app, &version, profile.as_deref())?;
    Ok(mods::list_installed(&dir))
}

#[tauri::command]
fn set_mod_enabled(
    app: AppHandle,
    version: String,
    file_name: String,
    enabled: bool,
    profile: Option<String>,
) -> Result<String, String> {
    let dir = mods_folder(&app, &version, profile.as_deref())?;
    mods::set_enabled(&dir, &file_name, enabled)
}

#[tauri::command]
fn remove_mod(app: AppHandle, version: String, file_name: String, profile: Option<String>) -> Result<(), String> {
    let dir = mods_folder(&app, &version, profile.as_deref())?;
    mods::remove(&dir, &file_name)
}

/// Every published version of one mod for a Minecraft version, so the version
/// can be changed from the launcher instead of only taking the newest build.
#[tauri::command]
async fn mod_versions(project: String, version: String, kind: Option<String>) -> Result<Vec<mods::ModVersion>, String> {
    check_version(&version)?;
    tauri::async_runtime::spawn_blocking(move || {
        mods::versions(&project, &version, kind.as_deref().unwrap_or("mod"))
    })
    .await
    .map_err(|e| format!("The request stopped unexpectedly: {e}"))?
}

/// Every published version of one mod across all Minecraft versions and loaders.
#[tauri::command]
async fn all_mod_versions(project: String) -> Result<Vec<mods::ModVersion>, String> {
    tauri::async_runtime::spawn_blocking(move || mods::all_versions(&project))
        .await
        .map_err(|e| format!("The request stopped unexpectedly: {e}"))?
}

/// Installs one chosen version of a mod into an instance, replacing the older
/// copy of the same mod once the new file is safely downloaded.
#[tauri::command]
async fn install_mod_version(
    app: AppHandle,
    id: String,
    version_id: String,
    version: String,
    profile: Option<String>,
    replace: Vec<String>,
) -> Result<mods::InstallReport, String> {
    let dir = mods_folder(&app, &version, profile.as_deref())?;
    tauri::async_runtime::spawn_blocking(move || mods::install_version(&id, &version_id, &dir, &replace))
        .await
        .map_err(|e| format!("The install stopped unexpectedly: {e}"))?
}

/// Modrinth's shader projects, which the Browse page lists in their own tab.
#[tauri::command]
async fn search_shaders(
    query: String,
    version: String,
    offset: u32,
    sort: Option<String>,
) -> Result<mods::SearchResult, String> {
    check_version(&version)?;
    tauri::async_runtime::spawn_blocking(move || mods::search_shaders(&query, &version, offset, sort.as_deref()))
        .await
        .map_err(|e| format!("The search stopped unexpectedly: {e}"))?
}

/// Puts a shader zip in the instance's `shaderpacks` folder. Iris (a Fabric mod)
/// or OptiFine is what draws it; the launcher only installs the file.
#[tauri::command]
async fn install_shader(
    app: AppHandle,
    id: String,
    version: String,
    profile: Option<String>,
) -> Result<String, String> {
    let mods = mods_folder(&app, &version, profile.as_deref())?;
    let dir = mods
        .parent()
        .map(|game| game.join("shaderpacks"))
        .ok_or("The instance folder could not be found.")?;
    tauri::async_runtime::spawn_blocking(move || mods::install_shader(&id, &version, &dir))
        .await
        .map_err(|e| format!("The install stopped unexpectedly: {e}"))?
}

// ------------------------------------------------------- local mod files

/// Checks a chosen mod jar and reports what it is, without installing anything.
#[tauri::command]
fn inspect_mod_file(
    app: AppHandle,
    file_name: String,
    data_base64: String,
    version: String,
    profile: Option<String>,
) -> Result<mod_upload::ModInspection, String> {
    let dir = mods_folder(&app, &version, profile.as_deref())?;
    let bytes = base64::decode(&data_base64)?;
    let installed = mods::list_installed(&dir);
    Ok(mod_upload::inspect(&file_name, &bytes, &version, &installed))
}

/// Installs one chosen mod jar. `overwrite` is only true after the person
/// confirmed replacing an existing file or an already installed mod.
#[tauri::command]
async fn install_uploaded_mod(
    app: AppHandle,
    file_name: String,
    data_base64: String,
    version: String,
    profile: Option<String>,
    overwrite: bool,
) -> Result<mod_upload::UploadOutcome, String> {
    let dir = mods_folder(&app, &version, profile.as_deref())?;
    let bytes = base64::decode(&data_base64)?;
    tauri::async_runtime::spawn_blocking(move || {
        let installed = mods::list_installed(&dir);
        mod_upload::install_upload(&file_name, &bytes, &version, &dir, &installed, overwrite)
    })
    .await
    .map_err(|e| format!("The install stopped unexpectedly: {e}"))
}

// ------------------------------------------------------- .mrpack modpacks

/// Inspects a chosen `.mrpack` modpack archive before anything is downloaded or written.
#[tauri::command]
fn inspect_mrpack(file_name: String, data_base64: String) -> Result<mrpack::MrpackInspection, String> {
    let bytes = base64::decode(&data_base64)?;
    Ok(mrpack::inspect(&file_name, &bytes))
}

/// Installs a `.mrpack` modpack into its own new instance folder, verifying every file hash.
#[tauri::command]
async fn install_mrpack(
    app: AppHandle,
    file_name: String,
    data_base64: String,
    name: Option<String>,
    icon: Option<u8>,
) -> Result<mrpack::MrpackInstallResult, String> {
    let (root, _) = game_root(&app)?;
    let bytes = base64::decode(&data_base64)?;
    let app_handle = app.clone();
    let install_root = root.clone();
    let outcome = tauri::async_runtime::spawn_blocking(move || {
        mrpack::install(&install_root, &file_name, &bytes, name.as_deref(), icon)
    })
    .await
    .map_err(|e| format!("Modpack installation stopped unexpectedly: {e}"))??;
    if let Some(cfg) = instance::find(&root, &outcome.instance.id) {
        prepare_instance_core(&app_handle, &root, &cfg);
    }
    Ok(outcome)
}

// ---------------------------------------------------------- texture packs

/// The instance of `version` (any loader) and its `resourcepacks` folder.
fn pack_folders(
    app: &AppHandle,
    version: &str,
    profile: Option<&str>,
) -> Result<(PathBuf, PathBuf), String> {
    check_version(version)?;
    let (root, _) = game_root(app)?;
    let info = game::installed(&root, version, true)
        .or_else(|| game::installed(&root, version, false))
        .ok_or_else(|| format!("Install Minecraft {version} first (use Play on the Home page)."))?;
    let instance = match profile {
        Some(id) => game::list_profiles(&root)
            .into_iter()
            .find(|p| p.id == id && p.minecraft == version)
            .map(|p| p.id)
            .ok_or("That profile is not for this Minecraft version.")?,
        None => info.profile_id,
    };
    let instance_dir = game::instance_dir(&root, &instance);
    let packs = instance_dir.join("resourcepacks");
    std::fs::create_dir_all(&packs)
        .map_err(|e| format!("Could not create the resourcepacks folder: {e}"))?;
    Ok((instance_dir, packs))
}

#[tauri::command]
async fn search_resource_packs(
    provider: String,
    query: String,
    version: String,
    offset: u32,
    resolution: Option<String>,
    sort: Option<String>,
) -> Result<packs::PackSearchResult, String> {
    check_version(&version)?;
    let provider = mods::Provider::parse(&provider).ok_or("Unknown pack site.")?;
    tauri::async_runtime::spawn_blocking(move || {
        packs::search(
            provider,
            &query,
            &version,
            offset,
            resolution.as_deref(),
            sort.as_deref(),
            curseforge_key(),
        )
    })
    .await
    .map_err(|e| format!("The search stopped unexpectedly: {e}"))?
}

#[tauri::command]
async fn resource_pack_details(provider: String, id: String, version: String) -> Result<packs::PackDetails, String> {
    check_version(&version)?;
    let provider = mods::Provider::parse(&provider).ok_or("Unknown pack site.")?;
    tauri::async_runtime::spawn_blocking(move || packs::details(provider, &id, &version, curseforge_key()))
        .await
        .map_err(|e| format!("The request stopped unexpectedly: {e}"))?
}

#[tauri::command]
async fn install_resource_pack(
    app: AppHandle,
    provider: String,
    id: String,
    version: String,
    profile: Option<String>,
) -> Result<packs::InstalledPack, String> {
    let provider = mods::Provider::parse(&provider).ok_or("Unknown pack site.")?;
    let (_, dir) = pack_folders(&app, &version, profile.as_deref())?;
    tauri::async_runtime::spawn_blocking(move || packs::install(provider, &id, &version, &dir, curseforge_key()))
        .await
        .map_err(|e| format!("The install stopped unexpectedly: {e}"))?
}

#[tauri::command]
fn list_resource_packs(
    app: AppHandle,
    version: String,
    profile: Option<String>,
) -> Result<Vec<packs::InstalledPack>, String> {
    let (instance, dir) = pack_folders(&app, &version, profile.as_deref())?;
    Ok(packs::list_installed(&dir, &instance))
}

#[tauri::command]
fn set_resource_pack_enabled(
    app: AppHandle,
    version: String,
    file_name: String,
    enabled: bool,
    profile: Option<String>,
) -> Result<bool, String> {
    let (instance, dir) = pack_folders(&app, &version, profile.as_deref())?;
    packs::set_enabled(&dir, &instance, &file_name, enabled)
}

#[tauri::command]
fn remove_resource_pack(
    app: AppHandle,
    version: String,
    file_name: String,
    profile: Option<String>,
) -> Result<(), String> {
    let (_, dir) = pack_folders(&app, &version, profile.as_deref())?;
    packs::remove(&dir, &file_name)
}

fn read_appended_log_lines(path: &std::path::Path, offset: &mut u64) -> Vec<String> {
    use std::io::{Read, Seek, SeekFrom};
    let Ok(mut file) = std::fs::File::open(path) else {
        return Vec::new();
    };
    let Ok(meta) = file.metadata() else {
        return Vec::new();
    };
    let len = meta.len();
    if len < *offset {
        *offset = 0;
    }
    if len == *offset {
        return Vec::new();
    }
    if file.seek(SeekFrom::Start(*offset)).is_err() {
        return Vec::new();
    }
    let to_read = (len - *offset).min(128 * 1024) as usize;
    let mut buf = vec![0u8; to_read];
    let Ok(n) = file.read(&mut buf) else {
        return Vec::new();
    };
    *offset += n as u64;
    String::from_utf8_lossy(&buf[..n])
        .lines()
        .map(str::to_string)
        .collect()
}

fn resolve_discord_presence(
    app: &AppHandle,
    presence: &discord::Presence,
) -> discord::Presence {
    let account = app.try_state::<AuthState>().and_then(|auth| {
        auth.session
            .lock()
            .ok()
            .and_then(|s| s.as_ref().map(|x| (x.profile.id.clone(), x.profile.name.clone())))
    });
    let cached_skin_hash = account.as_ref().and_then(|(id, name)| {
        app.try_state::<AppearanceCache>().and_then(|cache| {
            cache.0.lock().ok().and_then(|map| {
                map.get(&id.trim().to_ascii_lowercase())
                    .or_else(|| map.get(&name.trim().to_ascii_lowercase()))
                    .and_then(|(_, appearance)| appearance.skin_hash.clone())
            })
        })
    });
    let active_server = app.try_state::<DiscordRuntimeState>().and_then(|rt| {
        rt.active_server
            .lock()
            .ok()
            .and_then(|g| g.clone())
    });
    let mut effective = presence.clone();
    if effective.in_game && effective.server_address.is_none() {
        effective.server_address = active_server;
    }

    let server_identity = if effective.in_game {
        effective.server_address.as_deref().and_then(|addr| {
            let cache_dir = core_cache_dir(app).ok();
            let cb_app = app.clone();
            let expected_key =
                server_recognition::normalize_server_target(addr).map(|t| t.lookup_key);
            server_recognition::resolve_cached_or_spawn(addr, cache_dir, move |_| {
                let current_addr = cb_app.try_state::<DiscordRuntimeState>().and_then(|rt| {
                    let active = rt.active_server.lock().ok().and_then(|g| g.clone());
                    active.or_else(|| {
                        rt.last_ui_presence.lock().ok().and_then(|g| {
                            g.as_ref().and_then(|p| {
                                if p.in_game {
                                    p.server_address.clone()
                                } else {
                                    None
                                }
                            })
                        })
                    })
                });
                let current_key = current_addr
                    .as_deref()
                    .and_then(server_recognition::normalize_server_target)
                    .map(|t| t.lookup_key);
                if expected_key.is_some() && current_key == expected_key {
                    sync_discord_background(&cb_app);
                }
            })
        })
    } else {
        None
    };

    discord::normalize_presence_with_server(
        &effective,
        account.as_ref().map(|(id, _)| id.as_str()),
        account.as_ref().map(|(_, name)| name.as_str()),
        cached_skin_hash.as_deref(),
        server_identity.as_ref(),
    )
}

fn sync_discord_background(app: &AppHandle) {
    let Some(app_id) = discord::builtin_app_id() else { return };
    let Some(rt) = app.try_state::<DiscordRuntimeState>() else { return };
    if !rt.enabled.load(Ordering::SeqCst) {
        return;
    }
    let Some(base) = rt.last_ui_presence.lock().ok().and_then(|g| g.clone()) else {
        return;
    };
    let resolved = resolve_discord_presence(app, &base);
    if let Some(state) = app.try_state::<discord::DiscordState>() {
        let _ = state.set(app_id, &resolved);
    }
}

fn update_active_server(app: &AppHandle, next_server: Option<String>) {
    let next_server = next_server
        .as_deref()
        .and_then(discord::normalize_server_address)
        .map(|(_, ip)| ip);
    let changed = if let Some(rt) = app.try_state::<DiscordRuntimeState>() {
        let mut did_change = false;
        if let Ok(mut guard) = rt.active_server.lock() {
            if *guard != next_server {
                *guard = next_server.clone();
                did_change = true;
            }
        }
        if did_change {
            if let Ok(mut last) = rt.last_ui_presence.lock() {
                if let Some(p) = last.as_mut() {
                    if p.in_game {
                        p.server_address = next_server.clone();
                    }
                }
            }
        }
        did_change
    } else {
        false
    };
    if changed {
        let _ = app.emit(GAME_SERVER_EVENT, next_server);
        sync_discord_background(app);
    }
}

/// Show (or update) the Discord status. Returns "shown", "notConfigured" (this
/// build has no Discord application ID) or "discordClosed" (Discord is not running).
#[tauri::command]
async fn discord_set_presence(
    app: AppHandle,
    state: State<'_, discord::DiscordState>,
    runtime: State<'_, DiscordRuntimeState>,
    presence: discord::Presence,
) -> Result<String, String> {
    let Some(app_id) = discord::builtin_app_id() else {
        return Ok("notConfigured".to_string());
    };
    runtime.enabled.store(true, Ordering::SeqCst);
    if let Ok(mut guard) = runtime.last_ui_presence.lock() {
        *guard = Some(presence.clone());
    }
    let resolved = resolve_discord_presence(&app, &presence);
    let shown = state.set(app_id, &resolved)?;
    Ok(if shown { "shown".to_string() } else { "discordClosed".to_string() })
}

/// Remove the Discord status (the person switched it off).
#[tauri::command]
fn discord_clear_presence(
    state: State<'_, discord::DiscordState>,
    runtime: State<'_, DiscordRuntimeState>,
) {
    runtime.enabled.store(false, Ordering::SeqCst);
    if let Ok(mut guard) = runtime.last_ui_presence.lock() {
        *guard = None;
    }
    state.clear();
}

/// True when this build has a Discord application ID, i.e. the status can work.
#[tauri::command]
fn discord_available() -> bool {
    discord::builtin_app_id().is_some()
}

/// Resolves normalized multiplayer server identity & verified branding metadata asynchronously.
#[tauri::command]
async fn resolve_server_identity(
    app: AppHandle,
    address: String,
) -> Result<Option<server_recognition::ServerIdentity>, String> {
    let cache_dir = core_cache_dir(&app).ok();
    tauri::async_runtime::spawn_blocking(move || {
        server_recognition::resolve_blocking(&address, cache_dir.as_deref())
    })
    .await
    .map_err(|e| format!("Server metadata lookup stopped unexpectedly: {e}"))
}

// -------------------------------------------------- Maple Core / Perf / Account

fn core_cache_dir(app: &AppHandle) -> Result<PathBuf, String> {
    app.path()
        .app_local_data_dir()
        .map(|dir| dir.join("core-cache"))
        .map_err(|e| format!("Could not find app local data folder: {e}"))
}

fn instance_dirs_for_tools(
    app: &AppHandle,
    version: &str,
    loader: &str,
    profile: Option<&str>,
) -> Result<(PathBuf, PathBuf, bool, Option<String>, Option<u32>), String> {
    check_version(version)?;
    let fabric = parse_loader(loader)?;
    let (root, _) = game_root(app)?;
    let cfg = profile.and_then(|id| instance::find(&root, id));
    let info = game::installed(&root, version, fabric);
    let inst_dir = if let Some(ref c) = cfg {
        instance::game_dir(&root, c)
    } else if let Some(ref i) = info {
        game::instance_dir(&root, &i.profile_id)
    } else {
        let fallback_id = profile.unwrap_or(version);
        game::instance_dir(&root, fallback_id)
    };
    let mods_dir = inst_dir.join("mods");
    let loader_version = cfg
        .as_ref()
        .and_then(|c| c.loader_version.clone())
        .or_else(|| info.as_ref().and_then(|i| i.loader.clone()));
    let java_major = info.and_then(|i| i.java_major);
    Ok((inst_dir, mods_dir, fabric, loader_version, java_major))
}

#[tauri::command]
fn maple_core_status(app: AppHandle, version: String, profile: Option<String>) -> Result<maple_core::CoreStatus, String> {
    let (_inst, mods_dir, _fabric, _lv, _jm) = instance_dirs_for_tools(&app, &version, "fabric", profile.as_deref())?;
    let cache = core_cache_dir(&app).ok();
    Ok(maple_core::status(&mods_dir, cache.as_deref(), &version))
}

#[tauri::command]
async fn repair_maple_core(
    app: AppHandle,
    version: String,
    profile: Option<String>,
) -> Result<maple_core::CoreStatus, String> {
    let (_inst, mods_dir, _fabric, _lv, _jm) = instance_dirs_for_tools(&app, &version, "fabric", profile.as_deref())?;
    let cache = core_cache_dir(&app).ok();
    tauri::async_runtime::spawn_blocking(move || maple_core::repair(&mods_dir, cache.as_deref(), &version))
        .await
        .map_err(|e| format!("Maple Core repair stopped unexpectedly: {e}"))?
}

#[tauri::command]
async fn check_core_update(app: AppHandle, version: String) -> Result<updater::CoreUpdateOutcome, String> {
    check_version(&version)?;
    let cache = core_cache_dir(&app)?;
    tauri::async_runtime::spawn_blocking(move || updater::check_core_update(&cache, &version))
        .await
        .map_err(|e| format!("Core update check stopped unexpectedly: {e}"))?
}

#[tauri::command]
fn perf_pack_status(
    app: AppHandle,
    version: String,
    loader: String,
    profile: Option<String>,
    java_major: Option<u32>,
) -> Result<perf_pack::PerfPackStatus, String> {
    let (inst_dir, mods_dir, fabric, loader_version, detected_java) =
        instance_dirs_for_tools(&app, &version, &loader, profile.as_deref())?;
    Ok(perf_pack::inspect_status(
        &mods_dir,
        &inst_dir,
        &version,
        fabric,
        loader_version.as_deref(),
        java_major.or(detected_java),
    ))
}

#[tauri::command]
async fn install_perf_pack(
    app: AppHandle,
    version: String,
    loader: String,
    profile: Option<String>,
    java_major: Option<u32>,
) -> Result<perf_pack::PerfPackResult, String> {
    let (inst_dir, mods_dir, fabric, loader_version, detected_java) =
        instance_dirs_for_tools(&app, &version, &loader, profile.as_deref())?;
    let jm = java_major.or(detected_java);
    tauri::async_runtime::spawn_blocking(move || {
        perf_pack::install_or_update(&mods_dir, &inst_dir, &version, fabric, loader_version.as_deref(), jm)
    })
    .await
    .map_err(|e| format!("Performance modpack installation stopped unexpectedly: {e}"))
}

#[tauri::command]
async fn remove_perf_pack(
    app: AppHandle,
    version: String,
    loader: String,
    profile: Option<String>,
    java_major: Option<u32>,
) -> Result<perf_pack::PerfPackResult, String> {
    let (inst_dir, mods_dir, fabric, loader_version, detected_java) =
        instance_dirs_for_tools(&app, &version, &loader, profile.as_deref())?;
    let jm = java_major.or(detected_java);
    tauri::async_runtime::spawn_blocking(move || {
        perf_pack::remove_managed(&mods_dir, &inst_dir, &version, fabric, loader_version.as_deref(), jm)
    })
    .await
    .map_err(|e| format!("Removing performance mods stopped unexpectedly: {e}"))
}

fn push_bridge_update(app: &AppHandle) {
    let Some(bs) = app.try_state::<bridge::BridgeState>() else { return };
    let Ok(slot) = bs.0.lock() else { return };
    let Some(handle) = slot.as_ref() else { return };
    let maple_sess = app
        .try_state::<maple_auth::MapleAuthState>()
        .and_then(|s| s.session.lock().ok().and_then(|g| g.clone()));
    let ms_profile = app
        .try_state::<AuthState>()
        .and_then(|s| s.session.lock().ok().and_then(|g| g.as_ref().map(|x| x.profile.clone())));
    let now = maple_auth::now_unix_secs();
    let (scoped_mod_token, scoped_mod_exp) = maple_sess
        .as_ref()
        .filter(|s| s.is_mod_token_valid_at(now))
        .map(|s| (s.mod_token.clone(), s.mod_token_expires_at_epoch))
        .unwrap_or((None, None));
    handle.update_mod_token_with_expiry(scoped_mod_token, scoped_mod_exp);
    if maple_sess
        .as_ref()
        .and_then(|s| s.mod_bootstrap_etag.as_ref())
        .is_none()
    {
        handle.clear_bootstrap_etag();
    }
    handle.update_payload(maple_auth::build_mod_payload(maple_sess.as_ref(), ms_profile.as_ref()));
}

async fn ensure_mod_token_and_push(app: &AppHandle) {
    let bridge_active = app
        .try_state::<bridge::BridgeState>()
        .and_then(|bs| bs.0.lock().ok().map(|g| g.is_some()))
        .unwrap_or(false);
    if bridge_active {
        let app_clone = app.clone();
        let base = maple_auth::api_base();
        let _ = tauri::async_runtime::spawn_blocking(move || {
            let state = app_clone.state::<maple_auth::MapleAuthState>();
            let store = maple_auth::MapleKeyringStore;
            maple_auth::ensure_mod_token(&state, &base, &store)
        })
        .await;
    }
    push_bridge_update(app);
}

#[tauri::command]
fn maple_account_status(maple: State<'_, maple_auth::MapleAuthState>) -> maple_auth::MapleAccountSnapshot {
    maple.snapshot()
}

#[tauri::command]
async fn maple_restore_account(
    app: AppHandle,
    maple: State<'_, maple_auth::MapleAuthState>,
) -> Result<maple_auth::MapleAccountSnapshot, String> {
    let base = maple_auth::api_base();
    let res = tauri::async_runtime::spawn_blocking(move || {
        let store = maple_auth::MapleKeyringStore;
        maple_auth::restore_session(&base, &store)
    })
    .await
    .map_err(|e| format!("Maple session check stopped: {e}"))?;
    match res {
        Ok(Some(session)) => {
            let snap = session.snapshot.clone();
            maple.set_session(session);
            ensure_mod_token_and_push(&app).await;
            Ok(snap)
        }
        Ok(None) => {
            maple.clear(None);
            push_bridge_update(&app);
            Ok(maple.snapshot())
        }
        Err(e) => {
            maple.clear(Some(e));
            push_bridge_update(&app);
            Ok(maple.snapshot())
        }
    }
}

/// Option A (Recommended): Exchange the signed-in Microsoft/Minecraft Services access token
/// server-side via `POST /api/v1/client/auth/exchange` for a Maple Launcher session.
#[tauri::command]
async fn maple_sign_in_with_minecraft(
    app: AppHandle,
    auth: State<'_, AuthState>,
    maple: State<'_, maple_auth::MapleAuthState>,
) -> Result<maple_auth::MapleAccountSnapshot, String> {
    let (mc_token, owns_minecraft) = auth
        .session
        .lock()
        .ok()
        .and_then(|s| s.as_ref().map(|x| (x.mc_token.clone(), x.profile.owns_minecraft)))
        .ok_or("Sign in with Microsoft first so Minecraft can verify your Maple account.")?;
    if !owns_minecraft {
        return Err("Minecraft: Java Edition ownership was not confirmed on this Microsoft account.".to_string());
    }
    let base = maple_auth::api_base();
    let session = tauri::async_runtime::spawn_blocking(move || {
        let store = maple_auth::MapleKeyringStore;
        maple_auth::exchange_minecraft_session(&base, &mc_token, Some("Maple Launcher"), &store)
    })
    .await
    .map_err(|e| format!("Maple Minecraft sign-in stopped: {e}"))??;
    let snap = session.snapshot.clone();
    maple.set_session(session);
    ensure_mod_token_and_push(&app).await;
    Ok(snap)
}

/// Option B: Browser PKCE S256 handoff -> loopback listener -> `POST /api/v1/client/auth/pkce/exchange`.
#[tauri::command]
async fn maple_pkce_sign_in(
    app: AppHandle,
    maple: State<'_, maple_auth::MapleAuthState>,
) -> Result<maple_auth::MapleAccountSnapshot, String> {
    let base = maple_auth::api_base();
    let website = maple_auth::website_base_from_api(&base);
    let (auth_url, pending, listener) = maple_auth::begin_pkce_browser_handoff(&website)?;
    let cancel = Arc::new(AtomicBool::new(false));
    {
        let mut slot = maple
            .pkce_cancel
            .lock()
            .map_err(|_| "Maple PKCE sign-in state is unavailable.".to_string())?;
        if slot.is_some() {
            return Err("A browser Maple sign-in is already waiting to finish.".to_string());
        }
        *slot = Some(cancel.clone());
    }
    if let Ok(mut slot) = maple.pending_pkce.lock() {
        *slot = Some(pending.clone());
    }

    if let Err(err) = open_in_browser(&auth_url) {
        if let Ok(mut slot) = maple.pkce_cancel.lock() {
            *slot = None;
        }
        if let Ok(mut slot) = maple.pending_pkce.lock() {
            *slot = None;
        }
        return Err(err);
    }

    let expected_state = pending.state.clone();
    let flag = cancel.clone();
    let code_res = tauri::async_runtime::spawn_blocking(move || {
        maple_auth::wait_for_pkce_callback(
            listener,
            &expected_state,
            &flag,
            std::time::Duration::from_secs(180),
        )
    })
    .await
    .map_err(|e| format!("Maple browser sign-in stopped: {e}"));

    if let Ok(mut slot) = maple.pkce_cancel.lock() {
        *slot = None;
    }

    let code = match code_res {
        Ok(Ok(c)) => c,
        Ok(Err(e)) => {
            if let Ok(mut slot) = maple.pending_pkce.lock() {
                *slot = None;
            }
            return Err(e);
        }
        Err(e) => {
            if let Ok(mut slot) = maple.pending_pkce.lock() {
                *slot = None;
            }
            return Err(e);
        }
    };

    if let Ok(mut slot) = maple.pending_pkce.lock() {
        *slot = None;
    }

    let session = tauri::async_runtime::spawn_blocking(move || {
        let store = maple_auth::MapleKeyringStore;
        maple_auth::exchange_pkce_code(
            &base,
            &code,
            &pending.code_verifier,
            &pending.redirect_uri,
            Some("Maple Launcher"),
            &store,
        )
    })
    .await
    .map_err(|e| format!("Maple PKCE exchange stopped: {e}"))??;

    let snap = session.snapshot.clone();
    maple.set_session(session);
    ensure_mod_token_and_push(&app).await;
    Ok(snap)
}

#[tauri::command]
fn maple_pkce_cancel(maple: State<'_, maple_auth::MapleAuthState>) -> bool {
    if let Ok(mut pending) = maple.pending_pkce.lock() {
        *pending = None;
    }
    match maple.pkce_cancel.lock() {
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
async fn maple_sign_in(
    app: AppHandle,
    maple: State<'_, maple_auth::MapleAuthState>,
    code: String,
) -> Result<maple_auth::MapleAccountSnapshot, String> {
    let pending = maple
        .pending_pkce
        .lock()
        .ok()
        .and_then(|mut g| g.take())
        .ok_or_else(|| {
            "Start browser PKCE sign-in first or use Connect with Microsoft account to exchange a Maple session."
                .to_string()
        })?;
    let base = maple_auth::api_base();
    let session = tauri::async_runtime::spawn_blocking(move || {
        let store = maple_auth::MapleKeyringStore;
        maple_auth::exchange_pkce_code(
            &base,
            &code,
            &pending.code_verifier,
            &pending.redirect_uri,
            Some("Maple Launcher"),
            &store,
        )
    })
    .await
    .map_err(|e| format!("Maple sign-in stopped: {e}"))??;
    let snap = session.snapshot.clone();
    maple.set_session(session);
    ensure_mod_token_and_push(&app).await;
    Ok(snap)
}

#[tauri::command]
async fn maple_sign_out(
    app: AppHandle,
    maple: State<'_, maple_auth::MapleAuthState>,
) -> Result<maple_auth::MapleAccountSnapshot, String> {
    let tokens = maple.session.lock().ok().and_then(|g| {
        g.as_ref()
            .map(|s| (s.access_token.clone(), s.refresh_token.clone()))
    });
    let _ = maple_auth::MapleKeyringStore.clear();
    maple.clear(None);
    push_bridge_update(&app);

    if let Some((access_token, refresh_token)) = tokens {
        let base = maple_auth::api_base();
        let _ = tauri::async_runtime::spawn_blocking(move || {
            let _ = maple_social::social_heartbeat_err(
                &base,
                Some(&access_token),
                Some("offline"),
                Some("launcher"),
                None,
            );
            maple_auth::revoke_session(&base, Some(&access_token), refresh_token.as_deref(), false)
        })
        .await;
    }

    Ok(maple.snapshot())
}

#[tauri::command]
async fn maple_sync_account(
    app: AppHandle,
    maple: State<'_, maple_auth::MapleAuthState>,
) -> Result<maple_auth::MapleAccountSnapshot, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    let res = tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_auth::sync_account_err(&base, sess)
        })
        .map_err(String::from)
    })
    .await
    .map_err(|e| format!("Maple sync stopped: {e}"))?;
    match res {
        Ok(snap) => {
            maple.update_snapshot(snap.clone());
            ensure_mod_token_and_push(&app).await;
            Ok(snap)
        }
        Err(err) => {
            push_bridge_update(&app);
            Err(err)
        }
    }
}

#[tauri::command]
async fn maple_verify_minecraft(
    app: AppHandle,
    auth: State<'_, AuthState>,
    maple: State<'_, maple_auth::MapleAuthState>,
) -> Result<maple_auth::MapleAccountSnapshot, String> {
    let (mc_token, owns_minecraft) = auth
        .session
        .lock()
        .ok()
        .and_then(|s| s.as_ref().map(|x| (x.mc_token.clone(), x.profile.owns_minecraft)))
        .ok_or("Sign in with Microsoft first so your Minecraft account can be verified.")?;
    if !owns_minecraft {
        return Err("Minecraft: Java Edition ownership was not confirmed on this Microsoft account.".to_string());
    }
    let base = maple_auth::api_base();
    let res = tauri::async_runtime::spawn_blocking(move || {
        let store = maple_auth::MapleKeyringStore;
        maple_auth::exchange_minecraft_session(&base, &mc_token, Some("Maple Launcher"), &store)
    })
    .await
    .map_err(|e| format!("Minecraft verification stopped: {e}"))?;
    match res {
        Ok(session) => {
            let snap = session.snapshot.clone();
            maple.set_session(session);
            ensure_mod_token_and_push(&app).await;
            Ok(snap)
        }
        Err(err) => {
            push_bridge_update(&app);
            Err(err)
        }
    }
}

#[tauri::command]
async fn maple_start_discord_link(app: AppHandle) -> Result<String, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    let res = tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_auth::start_discord_link_err(&base, sess)
        })
        .map_err(String::from)
    })
    .await
    .map_err(|e| format!("Discord linking stopped: {e}"))?;
    push_bridge_update(&app);
    let url = res?;
    let _ = open_in_browser(&url);
    Ok(url)
}

#[tauri::command]
async fn maple_transactions(
    app: AppHandle,
) -> Result<Vec<maple_auth::MapleShardTransaction>, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    let res = tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_auth::fetch_transactions_err(&base, sess)
        })
        .map_err(String::from)
    })
    .await
    .map_err(|e| format!("Could not load Shards history: {e}"))?;
    push_bridge_update(&app);
    res
}

#[tauri::command]
async fn maple_sessions(
    app: AppHandle,
) -> Result<Vec<maple_auth::MapleClientSessionInfo>, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    let res = tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        let out = maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_auth::list_sessions_err(&base, sess)
        });
        if let Ok(ref list) = out {
            state.record_sessions_metadata(list);
        }
        out.map_err(String::from)
    })
    .await
    .map_err(|e| format!("Could not load active Maple sessions: {e}"))?;
    push_bridge_update(&app);
    res
}

#[tauri::command]
async fn maple_revoke_session(
    app: AppHandle,
    session_id: String,
) -> Result<u64, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    let res = tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::revoke_session_by_id_with_state(&state, &base, &store, &session_id)
            .map(|outcome| outcome.revoked_count)
            .map_err(String::from)
    })
    .await
    .map_err(|e| format!("Could not revoke Maple session: {e}"))?;
    push_bridge_update(&app);
    res
}

#[tauri::command]
async fn maple_refresh_cosmetics(
    app: AppHandle,
    maple: State<'_, maple_auth::MapleAuthState>,
) -> Result<maple_auth::MapleAccountSnapshot, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    let res = tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_auth::refresh_cosmetics_err(&base, sess)
        })
        .map_err(String::from)
    })
    .await
    .map_err(|e| format!("Cosmetics refresh stopped: {e}"))?;
    match res {
        Ok(snap) => {
            maple.update_snapshot(snap.clone());
            push_bridge_update(&app);
            Ok(snap)
        }
        Err(err) => {
            push_bridge_update(&app);
            Err(err)
        }
    }
}

#[tauri::command]
async fn maple_cosmetics_catalog(
    app: AppHandle,
    maple: State<'_, maple_auth::MapleAuthState>,
) -> Result<maple_auth::CosmeticsCatalogPayload, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    let res = tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_auth::fetch_cosmetics_catalog_err(&base, sess, None)
        })
        .map_err(String::from)
    })
    .await
    .map_err(|e| format!("Cosmetics catalog lookup stopped: {e}"))?;

    match res {
        Ok(maple_auth::CosmeticsCatalogFetchResult::Updated {
            asset_delivery,
            owned_cosmetics,
            equipped_cosmetics,
            catalog_cosmetics,
            etag,
        }) => {
            if let Ok(mut guard) = maple.session.lock() {
                if let Some(ref mut sess) = *guard {
                    if let Some(ref ad) = asset_delivery {
                        for h in &ad.approved_cdn_hosts {
                            let clean = h.trim().to_string();
                            if !clean.is_empty()
                                && !sess
                                    .approved_cdn_hosts
                                    .iter()
                                    .any(|e| e.eq_ignore_ascii_case(&clean))
                            {
                                sess.approved_cdn_hosts.push(clean.clone());
                            }
                            if !clean.is_empty()
                                && !sess
                                    .snapshot
                                    .approved_cdn_hosts
                                    .iter()
                                    .any(|e| e.eq_ignore_ascii_case(&clean))
                            {
                                sess.snapshot.approved_cdn_hosts.push(clean);
                            }
                        }
                    }
                    if !catalog_cosmetics.is_empty() {
                        sess.snapshot.catalog_cosmetics = catalog_cosmetics.clone();
                    }
                    if !owned_cosmetics.is_empty() {
                        sess.snapshot.cosmetics = owned_cosmetics.clone();
                    }
                }
            }
            push_bridge_update(&app);
            Ok(maple_auth::CosmeticsCatalogPayload {
                asset_delivery,
                owned_cosmetics,
                equipped_cosmetics,
                catalog_cosmetics,
                etag,
            })
        }
        Ok(maple_auth::CosmeticsCatalogFetchResult::NotModified) => {
            let snap = maple.snapshot();
            Ok(maple_auth::CosmeticsCatalogPayload {
                asset_delivery: None,
                owned_cosmetics: snap.cosmetics.clone(),
                equipped_cosmetics: snap.cosmetics.into_iter().filter(|c| c.equipped).collect(),
                catalog_cosmetics: snap.catalog_cosmetics,
                etag: None,
            })
        }
        Err(err) => {
            push_bridge_update(&app);
            Err(err)
        }
    }
}

#[tauri::command]
async fn maple_launcher_settings(
    app: AppHandle,
    maple: State<'_, maple_auth::MapleAuthState>,
) -> Result<maple_auth::MapleSyncedSettings, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    let res = tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_auth::fetch_launcher_settings_err(&base, sess)
        })
        .map_err(String::from)
    })
    .await
    .map_err(|e| format!("Launcher settings lookup stopped: {e}"))?;
    if let Ok(ref synced) = res {
        if let Ok(mut guard) = maple.session.lock() {
            if let Some(ref mut sess) = *guard {
                sess.snapshot.synced_settings = Some(synced.clone());
            }
        }
    }
    res
}

#[tauri::command]
async fn maple_equipped_badge(
    app: AppHandle,
) -> Result<Option<maple_auth::MapleBadgeInfo>, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_auth::fetch_equipped_badge_err(&base, sess)
        })
        .map_err(String::from)
    })
    .await
    .map_err(|e| format!("Equipped badge lookup stopped: {e}"))?
}

#[tauri::command]
async fn maple_fetch_verified_cosmetic_asset(
    app: AppHandle,
    maple: State<'_, maple_auth::MapleAuthState>,
    asset_url: String,
    expected_sha256: Option<String>,
    kind: Option<String>,
) -> Result<String, String> {
    let require_bbmodel = kind
        .as_deref()
        .map(|k| k.trim().eq_ignore_ascii_case("bbmodel") || k.trim().eq_ignore_ascii_case("model"))
        .unwrap_or_else(|| {
            let low = asset_url.to_ascii_lowercase();
            low.contains(".bbmodel") || low.contains("/model")
        });
    let approved_hosts = maple
        .session
        .lock()
        .ok()
        .and_then(|g| {
            g.as_ref().map(|s| {
                if !s.approved_cdn_hosts.is_empty() {
                    s.approved_cdn_hosts.clone()
                } else {
                    s.snapshot.approved_cdn_hosts.clone()
                }
            })
        })
        .unwrap_or_default();
    let has_session = maple
        .session
        .lock()
        .ok()
        .and_then(|g| g.as_ref().map(|_| ()))
        .is_some();
    let cache_dir = core_cache_dir(&app).ok().map(|d| d.join("cosmetic-assets"));
    let base = maple_auth::api_base();
    let app_clone = app.clone();

    let (bytes, _, _) = tauri::async_runtime::spawn_blocking(move || {
        if has_session {
            let state = app_clone.state::<maple_auth::MapleAuthState>();
            let store = maple_auth::MapleKeyringStore;
            maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
                maple_auth::fetch_verified_cosmetic_asset_cached(
                    cache_dir.as_deref(),
                    &asset_url,
                    &approved_hosts,
                    expected_sha256.as_deref(),
                    Some(sess.access_token.as_str()),
                    require_bbmodel,
                )
            })
            .map_err(String::from)
        } else {
            maple_auth::fetch_verified_cosmetic_asset_cached(
                cache_dir.as_deref(),
                &asset_url,
                &approved_hosts,
                expected_sha256.as_deref(),
                None,
                require_bbmodel,
            )
            .map_err(String::from)
        }
    })
    .await
    .map_err(|e| format!("Cosmetic asset download stopped: {e}"))??;

    if require_bbmodel {
        String::from_utf8(bytes).map_err(|_| "Cosmetic model JSON was not valid UTF-8.".to_string())
    } else {
        Ok(format!("data:image/png;base64,{}", crate::base64::encode(&bytes)))
    }
}

#[tauri::command]
async fn maple_social_search_players(
    app: AppHandle,
    query: String,
    limit: Option<u32>,
) -> Result<Vec<maple_social::SocialPlayerCard>, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_search_players_err(&base, Some(sess.access_token.as_str()), &query, limit)
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Player search stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_relationship(
    app: AppHandle,
    target_uuid: String,
) -> Result<maple_social::SocialRelationship, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_get_relationship_err(&base, Some(sess.access_token.as_str()), &target_uuid)
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Relationship lookup stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_friends(
    app: AppHandle,
) -> Result<Vec<maple_social::SocialFriendEntry>, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_list_friends_err(&base, Some(sess.access_token.as_str()))
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Friends lookup stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_friend_requests(
    app: AppHandle,
) -> Result<maple_social::SocialFriendRequestsList, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_list_friend_requests_err(&base, Some(sess.access_token.as_str()))
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Friend requests lookup stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_send_friend_request(
    app: AppHandle,
    target_uuid: Option<String>,
    target_username: Option<String>,
) -> Result<maple_social::SocialFriendRequestMutationResult, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_send_friend_request_err(
                &base,
                Some(sess.access_token.as_str()),
                target_uuid.as_deref(),
                target_username.as_deref(),
            )
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Friend request stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_accept_friend_request(
    app: AppHandle,
    request_id: String,
) -> Result<maple_social::SocialFriendRequestMutationResult, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_accept_friend_request_err(
                &base,
                Some(sess.access_token.as_str()),
                &request_id,
            )
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Accept friend request stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_reject_friend_request(
    app: AppHandle,
    request_id: String,
) -> Result<maple_social::SocialFriendRequestMutationResult, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_reject_friend_request_err(
                &base,
                Some(sess.access_token.as_str()),
                &request_id,
            )
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Decline friend request stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_cancel_friend_request(
    app: AppHandle,
    request_id: String,
) -> Result<maple_social::SocialCancelledRequestResult, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_cancel_friend_request_err(
                &base,
                Some(sess.access_token.as_str()),
                &request_id,
            )
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Cancel friend request stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_remove_friend(
    app: AppHandle,
    target_uuid: String,
) -> Result<maple_social::SocialRemovedFriendResult, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_remove_friend_err(
                &base,
                Some(sess.access_token.as_str()),
                &target_uuid,
            )
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Remove friend stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_blocks(
    app: AppHandle,
) -> Result<Vec<maple_social::SocialBlockEntry>, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_list_blocks_err(&base, Some(sess.access_token.as_str()))
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Blocked list lookup stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_block_player(
    app: AppHandle,
    target_uuid: Option<String>,
    target_username: Option<String>,
    reason: Option<String>,
) -> Result<maple_social::SocialBlockedPlayerResult, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_block_player_err(
                &base,
                Some(sess.access_token.as_str()),
                target_uuid.as_deref(),
                target_username.as_deref(),
                reason.as_deref(),
            )
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Block player stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_unblock_player(
    app: AppHandle,
    target_uuid: String,
) -> Result<maple_social::SocialUnblockedPlayerResult, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_unblock_player_err(
                &base,
                Some(sess.access_token.as_str()),
                &target_uuid,
            )
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Unblock player stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_heartbeat(
    app: AppHandle,
    discord_runtime: State<'_, DiscordRuntimeState>,
    status: Option<String>,
    client_surface: Option<String>,
    server_address: Option<String>,
) -> Result<maple_social::SocialPresence, String> {
    let active_srv = if status.as_deref().map(|s| s.eq_ignore_ascii_case("offline")).unwrap_or(false) {
        None
    } else if server_address.is_some() {
        server_address
    } else {
        discord_runtime
            .active_server
            .lock()
            .ok()
            .and_then(|g| g.clone())
    };
    let surface = client_surface.or_else(|| Some("launcher".to_string()));
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_heartbeat_err(
                &base,
                Some(sess.access_token.as_str()),
                status.as_deref(),
                surface.as_deref(),
                active_srv.as_deref(),
            )
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Presence heartbeat stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_presence(
    app: AppHandle,
    uuids: Vec<String>,
) -> Result<maple_social::SocialPresenceBatch, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_get_presence_err(&base, Some(sess.access_token.as_str()), &uuids)
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Presence lookup stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_conversations(
    app: AppHandle,
    limit: Option<u32>,
) -> Result<Vec<maple_social::DmConversation>, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_list_conversations_err(&base, Some(sess.access_token.as_str()), limit)
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Conversations lookup stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_open_conversation(
    app: AppHandle,
    peer_uuid: Option<String>,
    peer_username: Option<String>,
) -> Result<maple_social::SocialOpenConversationResult, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_open_conversation_err(
                &base,
                Some(sess.access_token.as_str()),
                peer_uuid.as_deref(),
                peer_username.as_deref(),
            )
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Open conversation stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_messages(
    app: AppHandle,
    conversation_id: String,
    before: Option<String>,
    after: Option<String>,
    limit: Option<u32>,
) -> Result<maple_social::SocialMessagesPage, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_list_messages_err(
                &base,
                Some(sess.access_token.as_str()),
                &conversation_id,
                before.as_deref(),
                after.as_deref(),
                limit,
            )
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Message history stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_send_message(
    app: AppHandle,
    conversation_id: String,
    body: String,
    client_nonce: Option<String>,
) -> Result<maple_social::SocialSendMessageResult, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_send_message_err(
                &base,
                Some(sess.access_token.as_str()),
                &conversation_id,
                &body,
                client_nonce.as_deref(),
            )
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Send direct message stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_mark_read(
    app: AppHandle,
    conversation_id: String,
    last_read_message_id: Option<String>,
) -> Result<maple_social::SocialReadResult, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_mark_read_err(
                &base,
                Some(sess.access_token.as_str()),
                &conversation_id,
                last_read_message_id.as_deref(),
            )
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Read receipt update stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_events(
    app: AppHandle,
    after_iso: Option<String>,
    limit: Option<u32>,
) -> Result<maple_social::SocialEventsPage, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_poll_events_err(
                &base,
                Some(sess.access_token.as_str()),
                after_iso.as_deref(),
                limit,
            )
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Social events poll stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_get_privacy(
    app: AppHandle,
) -> Result<maple_social::SocialPrivacySettings, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_get_privacy_err(&base, Some(sess.access_token.as_str()))
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Privacy settings lookup stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_update_privacy(
    app: AppHandle,
    friend_requests_policy: Option<String>,
    presence_policy: Option<String>,
    dm_policy: Option<String>,
) -> Result<maple_social::SocialPrivacySettings, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_update_privacy_err(
                &base,
                Some(sess.access_token.as_str()),
                friend_requests_policy.as_deref(),
                presence_policy.as_deref(),
                dm_policy.as_deref(),
            )
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Privacy update stopped: {e}"))?
}

#[tauri::command]
async fn maple_social_submit_report(
    app: AppHandle,
    reported_uuid: Option<String>,
    reported_username: Option<String>,
    category: String,
    reason: String,
    conversation_id: Option<String>,
    message_id: Option<String>,
) -> Result<maple_social::SocialReportSubmitResult, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_social::social_submit_report_err(
                &base,
                Some(sess.access_token.as_str()),
                reported_uuid.as_deref(),
                reported_username.as_deref(),
                &category,
                &reason,
                conversation_id.as_deref(),
                message_id.as_deref(),
            )
        })
        .map_err(maple_social::maple_api_error_to_ipc_string)
    })
    .await
    .map_err(|e| format!("Submit report stopped: {e}"))?
}

#[tauri::command]
async fn maple_equip_cosmetic(
    app: AppHandle,
    maple: State<'_, maple_auth::MapleAuthState>,
    cosmetic_id: String,
    equipped: bool,
) -> Result<maple_auth::MapleAccountSnapshot, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    let res = tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_auth::equip_cosmetic_err(&base, sess, &cosmetic_id, equipped)
        })
        .map_err(String::from)
    })
    .await
    .map_err(|e| format!("Cosmetic update stopped: {e}"))?;
    match res {
        Ok(snap) => {
            maple.update_snapshot(snap.clone());
            push_bridge_update(&app);
            Ok(snap)
        }
        Err(err) => {
            push_bridge_update(&app);
            Err(err)
        }
    }
}

#[tauri::command]
async fn maple_equip_badge(
    app: AppHandle,
    maple: State<'_, maple_auth::MapleAuthState>,
    badge_id: Option<String>,
) -> Result<maple_auth::MapleAccountSnapshot, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    let res = tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_auth::equip_badge_err(&base, sess, badge_id.as_deref())
        })
        .map_err(String::from)
    })
    .await
    .map_err(|e| format!("Badge update stopped: {e}"))?;
    match res {
        Ok(snap) => {
            maple.update_snapshot(snap.clone());
            push_bridge_update(&app);
            Ok(snap)
        }
        Err(err) => {
            push_bridge_update(&app);
            Err(err)
        }
    }
}

#[tauri::command]
async fn maple_report_partner_participation(
    app: AppHandle,
    maple: State<'_, maple_auth::MapleAuthState>,
    partner_id_or_address: String,
) -> Result<maple_auth::MapleAccountSnapshot, String> {
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    let res = tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_auth::report_partner_participation_err(&base, sess, &partner_id_or_address)
        })
        .map_err(String::from)
    })
    .await
    .map_err(|e| format!("Partner participation report stopped: {e}"))?;
    match res {
        Ok(snap) => {
            maple.update_snapshot(snap.clone());
            push_bridge_update(&app);
            Ok(snap)
        }
        Err(err) => {
            push_bridge_update(&app);
            Err(err)
        }
    }
}

#[tauri::command]
async fn fetch_partner_servers(
    maple: State<'_, maple_auth::MapleAuthState>,
) -> Result<Vec<maple_auth::PartnerServerItem>, String> {
    let base = maple_auth::api_base();
    let token = maple
        .session
        .lock()
        .ok()
        .and_then(|g| g.as_ref().map(|s| s.access_token.clone()));
    tauri::async_runtime::spawn_blocking(move || {
        maple_auth::fetch_partner_servers_err(&base, token.as_deref()).map_err(String::from)
    })
    .await
    .map_err(|e| format!("Partner server lookup stopped: {e}"))?
}

#[tauri::command]
async fn maple_sync_settings(
    app: AppHandle,
    maple: State<'_, maple_auth::MapleAuthState>,
) -> Result<maple_auth::MapleAccountSnapshot, String> {
    let total = system::total_ram_mb();
    let defaults = default_settings(&app, total)?;
    let loaded = settings::load(&settings_file(&app)?, &defaults).settings;
    let choice_str = match loaded.performance_pack_choice {
        settings::PerfPackChoice::Unset => "unset",
        settings::PerfPackChoice::Accepted => "accepted",
        settings::PerfPackChoice::Declined => "declined",
    }
    .to_string();
    let reduce = loaded.reduce_motion;
    let base = maple_auth::api_base();
    let app_clone = app.clone();
    let res = tauri::async_runtime::spawn_blocking(move || {
        let state = app_clone.state::<maple_auth::MapleAuthState>();
        let store = maple_auth::MapleKeyringStore;
        maple_auth::execute_with_refresh(&state, &base, &store, |sess| {
            maple_auth::sync_remote_settings_err(&base, sess, reduce, &choice_str)
        })
        .map_err(String::from)
    })
    .await
    .map_err(|e| format!("Settings sync stopped: {e}"))?;
    match res {
        Ok(snap) => {
            maple.update_snapshot(snap.clone());
            push_bridge_update(&app);
            Ok(snap)
        }
        Err(err) => {
            push_bridge_update(&app);
            Err(err)
        }
    }
}

#[tauri::command]
fn set_launcher_appearance(
    state: State<'_, LauncherAppearanceState>,
    theme: String,
    accent: String,
) {
    let norm_theme = match theme.trim().to_ascii_lowercase().as_str() {
        "dark" => "dark",
        "colorful" => "colorful",
        "light" => "light",
        _ => "classic",
    };
    let clean_accent = accent.trim();
    let valid_hex = clean_accent.len() == 7
        && clean_accent.starts_with('#')
        && clean_accent[1..].chars().all(|c| c.is_ascii_hexdigit());
    if let Ok(mut guard) = state.0.lock() {
        guard.theme = norm_theme.to_string();
        if valid_hex {
            guard.accent = clean_accent.to_ascii_lowercase();
        }
    }
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .manage(InstallState::default())
        .manage(InstallerState::default())
        .manage(AuthState::default())
        .manage(maple_auth::MapleAuthState::default())
        .manage(bridge::BridgeState::default())
        .manage(AppearanceCache::default())
        .manage(GameState::default())
        .manage(AppLifecycleState::default())
        .manage(discord::DiscordState::default())
        .manage(DiscordRuntimeState::default())
        .manage(LauncherAppearanceState::default())
        .on_window_event(|window, event| {
            if window.label() == "main" {
                if let tauri::WindowEvent::CloseRequested { api, .. } = event {
                    let quitting = window
                        .app_handle()
                        .try_state::<AppLifecycleState>()
                        .map(|s| s.quitting.load(Ordering::SeqCst))
                        .unwrap_or(false);
                    if !quitting {
                        api.prevent_close();
                        let _ = window.hide();
                    }
                }
            }
        })
        .setup(|app| {
            let handle = app.handle().clone();
            if let (Ok(data_dir), Ok(config_dir)) =
                (handle.path().app_data_dir(), handle.path().app_config_dir())
            {
                let game_dir = data_dir.join("game");
                let _ = migration::migrate_legacy_layout(&data_dir, &config_dir, &game_dir);
            }

            let show_item = tauri::menu::MenuItem::with_id(
                app,
                "tray_show",
                "Show Maple Client",
                true,
                None::<&str>,
            )?;
            let stop_item = tauri::menu::MenuItem::with_id(
                app,
                "tray_stop",
                "Stop Minecraft",
                true,
                None::<&str>,
            )?;
            let sep = tauri::menu::PredefinedMenuItem::separator(app)?;
            let quit_item = tauri::menu::MenuItem::with_id(
                app,
                "tray_quit",
                "Quit Maple Client",
                true,
                None::<&str>,
            )?;
            let tray_menu =
                tauri::menu::Menu::with_items(app, &[&show_item, &stop_item, &sep, &quit_item])?;

            let mut tray_builder = tauri::tray::TrayIconBuilder::with_id("maple-tray")
                .menu(&tray_menu)
                .tooltip("Maple Client — Running in background")
                .show_menu_on_left_click(false)
                .on_menu_event(|app, event| match event.id.as_ref() {
                    "tray_show" => {
                        if let Some(win) = app.get_webview_window("main") {
                            let _ = win.unminimize();
                            let _ = win.show();
                            let _ = win.set_focus();
                        }
                    }
                    "tray_stop" => {
                        if let Some(gs) = app.try_state::<GameState>() {
                            gs.stopped.store(true, Ordering::SeqCst);
                            if let Ok(mut slot) = gs.child.lock() {
                                if let Some(child) = slot.as_mut() {
                                    let _ = child.kill();
                                }
                            }
                        }
                        if let Some(bs) = app.try_state::<bridge::BridgeState>() {
                            bs.stop_active();
                        }
                        send_best_effort_mod_offline_heartbeat(app);
                    }
                    "tray_quit" => {
                        if let Some(life) = app.try_state::<AppLifecycleState>() {
                            life.quitting.store(true, Ordering::SeqCst);
                        }
                        send_best_effort_launcher_offline_heartbeat(app, true);
                        if let Some(discord_state) = app.try_state::<discord::DiscordState>() {
                            discord_state.clear();
                        }
                        app.exit(0);
                    }
                    _ => {}
                })
                .on_tray_icon_event(|tray, event| {
                    if let tauri::tray::TrayIconEvent::Click {
                        button: tauri::tray::MouseButton::Left,
                        button_state: tauri::tray::MouseButtonState::Up,
                        ..
                    } = event
                    {
                        let app = tray.app_handle();
                        if let Some(win) = app.get_webview_window("main") {
                            let _ = win.unminimize();
                            let _ = win.show();
                            let _ = win.set_focus();
                        }
                    }
                });
            if let Some(icon) = app.default_window_icon() {
                tray_builder = tray_builder.icon(icon.clone());
            }
            tray_builder.build(app)?;

            // Background Discord Rich Presence keep-alive so presence reconnects if Discord starts later.
            let bg_handle = handle.clone();
            std::thread::spawn(move || loop {
                std::thread::sleep(std::time::Duration::from_secs(15));
                let quitting = bg_handle
                    .try_state::<AppLifecycleState>()
                    .map(|s| s.quitting.load(Ordering::SeqCst))
                    .unwrap_or(false);
                if quitting {
                    break;
                }
                let enabled = bg_handle
                    .try_state::<DiscordRuntimeState>()
                    .map(|s| s.enabled.load(Ordering::SeqCst))
                    .unwrap_or(false);
                if enabled {
                    if let Some(ds) = bg_handle.try_state::<discord::DiscordState>() {
                        let _ = ds.ensure_connected();
                    }
                }
            });

            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            get_app_info,
            get_system_info,
            detect_java,
            inspect_java,
            install_java,
            cancel_java_install,
            auth_status,
            auth_restore,
            auth_sign_in,
            auth_sign_in_window,
            auth_cancel,
            auth_switch,
            auth_sign_out,
            maple_account_status,
            maple_restore_account,
            maple_sign_in_with_minecraft,
            maple_pkce_sign_in,
            maple_pkce_cancel,
            maple_sign_in,
            maple_sign_out,
            maple_sync_account,
            maple_verify_minecraft,
            maple_start_discord_link,
            maple_transactions,
            maple_sessions,
            maple_revoke_session,
            maple_refresh_cosmetics,
            maple_cosmetics_catalog,
            maple_equip_cosmetic,
            maple_equipped_badge,
            maple_equip_badge,
            maple_report_partner_participation,
            fetch_partner_servers,
            maple_launcher_settings,
            maple_sync_settings,
            maple_fetch_verified_cosmetic_asset,
            maple_social_search_players,
            maple_social_relationship,
            maple_social_friends,
            maple_social_friend_requests,
            maple_social_send_friend_request,
            maple_social_accept_friend_request,
            maple_social_reject_friend_request,
            maple_social_cancel_friend_request,
            maple_social_remove_friend,
            maple_social_blocks,
            maple_social_block_player,
            maple_social_unblock_player,
            maple_social_heartbeat,
            maple_social_presence,
            maple_social_conversations,
            maple_social_open_conversation,
            maple_social_messages,
            maple_social_send_message,
            maple_social_mark_read,
            maple_social_events,
            maple_social_get_privacy,
            maple_social_update_privacy,
            maple_social_submit_report,
            maple_core_status,
            repair_maple_core,
            check_core_update,
            perf_pack_status,
            install_perf_pack,
            remove_perf_pack,
            discord_set_presence,
            discord_clear_presence,
            discord_available,
            resolve_server_identity,
            open_microsoft_link,
            load_settings,
            save_settings,
            reset_settings,
            set_launcher_appearance,
            validate_directory,
            installer_inspect,
            installer_run,
            installer_cancel,
            installer_launch,
            game_status,
            list_instances,
            list_instance_views,
            instance_contents,
            save_instance,
            get_playtime_stats,
            clone_instance,
            delete_instance,
            repair_instance,
            install_optifine,
            list_optifine_editions,
            download_optifine,
            remove_optifine,
            switch_fabric_loader,
            fabric_loader_versions,
            diagnose_crash,
            list_profiles,
            create_profile,
            delete_profile,
            open_community,
            open_github,
            open_website,
            server_status,
            check_for_updates,
            open_update_page,
            install_game,
            cancel_game_install,
            launch_game,
            read_game_log,
            open_game_folder,
            open_instance_folder,
            stop_game,
            quit_app,
            list_game_versions,
            list_game_version_catalog,
            curseforge_available,
            search_mods,
            install_mod,
            list_mods,
            list_skins,
            add_skin_file,
            add_skin_player,
            add_skin_url,
            set_skin_model,
            remove_skin,
            apply_skin,
            player_skin,
            player_appearance,
            account_capes,
            set_mod_enabled,
            remove_mod,
            mod_versions,
            all_mod_versions,
            install_mod_version,
            search_shaders,
            install_shader,
            inspect_mod_file,
            install_uploaded_mod,
            inspect_mrpack,
            install_mrpack,
            search_resource_packs,
            resource_pack_details,
            install_resource_pack,
            list_resource_packs,
            set_resource_pack_enabled,
            remove_resource_pack
        ])
        .build(tauri::generate_context!())
        .expect("error while building Maple Client")
        .run(|app_handle, event| match event {
            tauri::RunEvent::ExitRequested { api, .. } => {
                let quitting = app_handle
                    .try_state::<AppLifecycleState>()
                    .map(|s| s.quitting.load(Ordering::SeqCst))
                    .unwrap_or(false);
                if !quitting {
                    api.prevent_exit();
                }
            }
            tauri::RunEvent::Exit => {
                send_best_effort_launcher_offline_heartbeat(app_handle, true);
                if let Some(discord_state) = app_handle.try_state::<discord::DiscordState>() {
                    discord_state.clear();
                }
            }
            _ => {}
        });
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn app_info_reports_target_version() {
        assert_eq!(app_info().target_minecraft, "1.21.11");
    }

    #[test]
    fn launcher_is_marked_ready() {
        assert!(app_info().launcher_ready);
    }

    #[test]
    fn version_comes_from_cargo() {
        assert!(!app_info().version.is_empty());
    }
}
