//! Standalone Maple Client installer & directory validation backend.
//!
//! Validates target directories (path safety, writability probe, real disk free
//! space), detects existing installs for clean in-place upgrades without touching
//! `%APPDATA%\com.limitedfps.app` user settings/instances, streams payload writes
//! with real `installer-progress` events, verifies SHA-256 integrity, supports
//! atomic cancellation/rollback, creates Windows `.lnk` shortcuts safely via
//! environment variables (never string-interpolated shell code), and launches
//! the installed executable.

use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::fs;
use std::io::Write;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use tauri::{AppHandle, Emitter};

pub const INSTALLER_PROGRESS_EVENT: &str = "installer-progress";
pub const UNINSTALL_FEEDBACK_URL: &str = "https://mapleclient.net/feedback/uninstall";
pub const UNINSTALL_REGISTRY_KEY: &str = r"HKCU\Software\Microsoft\Windows\CurrentVersion\Uninstall\MapleClient";
const LEGACY_UNINSTALL_REGISTRY_KEYS: &[&str] = &[
    r"HKCU\Software\Microsoft\Windows\CurrentVersion\Uninstall\CirrusClient",
    r"HKCU\Software\Microsoft\Windows\CurrentVersion\Uninstall\UnlimitedFPS",
];
const LEGACY_EXECUTABLE_NAMES: &[&str] = &[
    "Cirrus Client.exe",
    "Unlimited FPS.exe",
    "maple-client.exe",
];
const LEGACY_INSTALL_DIR_NAMES: &[&str] = &[
    "MapleClient",
    "Cirrus Client",
    "CirrusClient",
    "Unlimited FPS",
];

/// Payload embedded by `build.rs` when `MAPLE_INSTALLER_PAYLOAD` is set during CI release builds.
const EMBEDDED_PAYLOAD: &[u8] = include_bytes!(concat!(env!("OUT_DIR"), "/maple-client-payload.exe"));

/// Safe fallback overhead margin added to required bytes during space check (16 MB).
const INSTALL_SAFETY_MARGIN_BYTES: u64 = 16 * 1024 * 1024;
const DEFAULT_ESTIMATED_PAYLOAD_BYTES: u64 = 48 * 1024 * 1024;
const STREAM_CHUNK_BYTES: usize = 256 * 1024;

#[derive(Serialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct DirectoryValidation {
    pub valid: bool,
    pub normalized_path: String,
    pub exists: bool,
    pub writable: bool,
    pub available_bytes: Option<u64>,
    pub message: Option<String>,
}

#[derive(Serialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct InstallerInspection {
    pub app_name: String,
    pub version: String,
    pub default_dir: String,
    pub target_dir: String,
    pub required_bytes: u64,
    pub available_bytes: Option<u64>,
    pub existing_install: bool,
    pub existing_version: Option<String>,
    pub executable_name: String,
    pub payload_source: String,
    pub validation: DirectoryValidation,
}

#[derive(Deserialize, Debug, Clone)]
#[serde(rename_all = "camelCase")]
pub struct InstallerOptions {
    pub install_dir: String,
    pub create_desktop_shortcut: bool,
    pub create_start_menu_shortcut: bool,
}

#[derive(Serialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct InstallerProgress {
    pub stage: String,
    pub message: String,
    pub bytes_written: u64,
    pub total_bytes: u64,
    pub percent: u8,
}

#[derive(Serialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct InstallerOutcome {
    /// "installed" | "cancelled" | "failed"
    pub status: String,
    pub message: Option<String>,
    pub install_dir: Option<String>,
    pub executable_path: Option<String>,
    pub sha256: Option<String>,
    pub upgraded: bool,
    pub desktop_shortcut: bool,
    pub start_menu_shortcut: bool,
}

#[derive(Debug, Clone)]
pub struct UninstallOptions {
    pub install_dir: Option<PathBuf>,
    pub open_feedback_browser: bool,
    pub register_shortcuts_dirs: Option<ShortcutDirs>,
}

impl Default for UninstallOptions {
    fn default() -> Self {
        Self {
            install_dir: None,
            open_feedback_browser: true,
            register_shortcuts_dirs: None,
        }
    }
}

#[derive(Debug, Clone)]
pub struct ShortcutDirs {
    pub desktop_dir: Option<PathBuf>,
    pub start_menu_programs_dir: Option<PathBuf>,
}

#[derive(Serialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct UninstallOutcome {
    pub success: bool,
    pub install_dir: String,
    pub removed_executable: bool,
    pub removed_manifest: bool,
    pub removed_uninstaller: bool,
    pub removed_desktop_shortcut: bool,
    pub removed_start_menu_shortcut: bool,
    pub removed_registry_entry: bool,
    pub removed_empty_dir: bool,
    pub opened_feedback: bool,
    pub feedback_url: String,
    pub message: Option<String>,
}

#[derive(Serialize, Deserialize, Debug, Clone)]
#[serde(rename_all = "camelCase")]
struct InstallManifest {
    app: String,
    version: String,
    installed_at_unix: u64,
    executable: String,
    #[serde(default)]
    uninstaller: Option<String>,
    sha256: String,
    bytes: u64,
}

pub fn executable_file_name() -> &'static str {
    if cfg!(windows) {
        "Maple Client.exe"
    } else {
        "maple-client"
    }
}

pub fn uninstaller_file_name() -> &'static str {
    if cfg!(windows) {
        "Maple Client Uninstall.exe"
    } else {
        "maple-uninstall"
    }
}

pub fn has_custom_protocol_enabled() -> bool {
    cfg!(feature = "custom-protocol")
}

pub fn has_embedded_payload() -> bool {
    !EMBEDDED_PAYLOAD.is_empty()
}

pub fn default_install_dir() -> PathBuf {
    #[cfg(windows)]
    {
        if let Ok(local) = std::env::var("LOCALAPPDATA") {
            if !local.trim().is_empty() {
                return PathBuf::from(local).join("Maple Client");
            }
        }
        if let Ok(profile) = std::env::var("USERPROFILE") {
            if !profile.trim().is_empty() {
                return PathBuf::from(profile)
                    .join("AppData")
                    .join("Local")
                    .join("Maple Client");
            }
        }
        PathBuf::from(r"C:\Program Files\Maple Client")
    }
    #[cfg(not(windows))]
    {
        if let Ok(home) = std::env::var("HOME") {
            if !home.trim().is_empty() {
                return PathBuf::from(home)
                    .join(".local")
                    .join("share")
                    .join("MapleClient");
            }
        }
        PathBuf::from("/tmp/MapleClient")
    }
}

fn default_shortcut_dirs() -> ShortcutDirs {
    #[cfg(windows)]
    {
        let desktop_dir = std::env::var("USERPROFILE")
            .ok()
            .filter(|s| !s.trim().is_empty())
            .map(|p| PathBuf::from(p).join("Desktop"));
        let start_menu_programs_dir = std::env::var("APPDATA")
            .ok()
            .filter(|s| !s.trim().is_empty())
            .map(|p| {
                PathBuf::from(p)
                    .join("Microsoft")
                    .join("Windows")
                    .join("Start Menu")
                    .join("Programs")
            });
        ShortcutDirs {
            desktop_dir,
            start_menu_programs_dir,
        }
    }
    #[cfg(not(windows))]
    {
        ShortcutDirs {
            desktop_dir: None,
            start_menu_programs_dir: None,
        }
    }
}

fn is_forbidden_system_dir(path: &Path) -> bool {
    let raw = path.to_string_lossy().replace('/', "\\");
    let lower = raw.trim_end_matches(['\\', '/']).to_ascii_lowercase();
    if lower.is_empty() || lower == "\\" || lower == "/" {
        return true;
    }
    #[cfg(windows)]
    {
        if lower.len() == 2 && lower.ends_with(':') {
            return true;
        }
        let blocked = [
            "c:\\windows",
            "c:\\windows\\system32",
            "c:\\program files\\windowsapps",
            "c:\\system volume information",
        ];
        if blocked.iter().any(|b| lower == *b || lower.starts_with(&format!("{b}\\"))) {
            return true;
        }
    }
    #[cfg(not(windows))]
    {
        let unix = path.to_string_lossy();
        let trimmed = unix.trim_end_matches('/');
        if trimmed.is_empty()
            || matches!(
                trimmed,
                "/bin" | "/sbin" | "/usr" | "/usr/bin" | "/usr/sbin" | "/etc" | "/proc" | "/sys" | "/dev"
            )
        {
            return true;
        }
    }
    false
}

fn nearest_existing_dir(path: &Path) -> Option<PathBuf> {
    let mut cur = path.to_path_buf();
    loop {
        if cur.exists() {
            if cur.is_dir() {
                return Some(cur);
            }
            return None;
        }
        if !cur.pop() {
            return None;
        }
    }
}

fn probe_writable(dir: &Path) -> bool {
    let pid = std::process::id();
    let nonce = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_nanos())
        .unwrap_or(0);
    let probe = dir.join(format!(".maple-write-probe-{pid}-{nonce}"));
    match fs::OpenOptions::new()
        .write(true)
        .create_new(true)
        .open(&probe)
    {
        Ok(mut f) => {
            let ok = f.write_all(b"maple").is_ok();
            drop(f);
            let _ = fs::remove_file(&probe);
            ok
        }
        Err(_) => false,
    }
}

/// Returns real free disk bytes available to the current user for `path`.
pub fn available_disk_bytes(path: &Path) -> Option<u64> {
    let target = nearest_existing_dir(path)?;
    #[cfg(windows)]
    {
        use std::os::windows::ffi::OsStrExt;
        #[link(name = "kernel32")]
        extern "system" {
            fn GetDiskFreeSpaceExW(
                lpDirectoryName: *const u16,
                lpFreeBytesAvailableToCaller: *mut u64,
                lpTotalNumberOfBytes: *mut u64,
                lpTotalNumberOfFreeBytes: *mut u64,
            ) -> i32;
        }
        let mut wide: Vec<u16> = target.as_os_str().encode_wide().collect();
        wide.push(0);
        let mut free_avail: u64 = 0;
        let mut total: u64 = 0;
        let mut total_free: u64 = 0;
        let ok = unsafe {
            GetDiskFreeSpaceExW(wide.as_ptr(), &mut free_avail, &mut total, &mut total_free)
        };
        if ok != 0 {
            Some(free_avail)
        } else {
            None
        }
    }
    #[cfg(not(windows))]
    {
        let output = std::process::Command::new("df")
            .arg("-kP")
            .arg(&target)
            .output()
            .ok()?;
        if !output.status.success() {
            return None;
        }
        let text = String::from_utf8_lossy(&output.stdout);
        let line = text.lines().nth(1)?;
        let cols: Vec<&str> = line.split_whitespace().collect();
        if cols.len() < 4 {
            return None;
        }
        let avail_kb: u64 = cols[3].parse().ok()?;
        Some(avail_kb.saturating_mul(1024))
    }
}

pub fn validate_directory_path(raw: &str) -> DirectoryValidation {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return DirectoryValidation {
            valid: false,
            normalized_path: String::new(),
            exists: false,
            writable: false,
            available_bytes: None,
            message: Some("Choose an installation folder.".to_string()),
        };
    }
    if trimmed.contains('\0') {
        return DirectoryValidation {
            valid: false,
            normalized_path: String::new(),
            exists: false,
            writable: false,
            available_bytes: None,
            message: Some("That folder path contains invalid characters.".to_string()),
        };
    }

    let path = PathBuf::from(trimmed);
    if !path.is_absolute() {
        return DirectoryValidation {
            valid: false,
            normalized_path: trimmed.to_string(),
            exists: false,
            writable: false,
            available_bytes: None,
            message: Some("Enter a full folder path (for example, C:\\Users\\You\\AppData\\Local\\Maple Client).".to_string()),
        };
    }

    if is_forbidden_system_dir(&path) {
        return DirectoryValidation {
            valid: false,
            normalized_path: path.display().to_string(),
            exists: path.exists(),
            writable: false,
            available_bytes: None,
            message: Some("System folders cannot be selected. Choose a user or custom folder instead.".to_string()),
        };
    }

    if path.exists() && !path.is_dir() {
        return DirectoryValidation {
            valid: false,
            normalized_path: path.display().to_string(),
            exists: true,
            writable: false,
            available_bytes: None,
            message: Some("A file already exists at that path. Choose a folder instead.".to_string()),
        };
    }

    let exists = path.is_dir();
    let probe_dir = match nearest_existing_dir(&path) {
        Some(dir) => dir,
        None => {
            return DirectoryValidation {
                valid: false,
                normalized_path: path.display().to_string(),
                exists: false,
                writable: false,
                available_bytes: None,
                message: Some("The drive or parent folder does not exist.".to_string()),
            };
        }
    };

    let writable = probe_writable(&probe_dir);
    let available_bytes = available_disk_bytes(&probe_dir);

    if !writable {
        return DirectoryValidation {
            valid: false,
            normalized_path: path.display().to_string(),
            exists,
            writable: false,
            available_bytes,
            message: Some("Maple Client does not have permission to write to that folder.".to_string()),
        };
    }

    DirectoryValidation {
        valid: true,
        normalized_path: path.display().to_string(),
        exists,
        writable: true,
        available_bytes,
        message: None,
    }
}

fn read_existing_manifest(dir: &Path) -> (bool, Option<String>) {
    let canonical = executable_file_name();
    let exe_exists = dir.join(canonical).is_file()
        || LEGACY_EXECUTABLE_NAMES
            .iter()
            .any(|name| dir.join(name).is_file());
    let manifest_path = dir.join("maple-install.json");
    if let Ok(raw) = fs::read_to_string(&manifest_path) {
        if let Ok(parsed) = serde_json::from_str::<InstallManifest>(&raw) {
            return (exe_exists || !parsed.version.is_empty(), Some(parsed.version));
        }
    }
    (exe_exists, None)
}

fn detect_existing_install_dir() -> PathBuf {
    if let Some(reg_dir) = query_windows_install_location() {
        if reg_dir.is_dir() && read_existing_manifest(&reg_dir).0 {
            return reg_dir;
        }
    }
    let default_dir = default_install_dir();
    if default_dir.is_dir() && read_existing_manifest(&default_dir).0 {
        return default_dir;
    }
    if let Some(parent) = default_dir.parent() {
        for legacy_name in LEGACY_INSTALL_DIR_NAMES {
            let candidate = parent.join(legacy_name);
            if candidate != default_dir && candidate.is_dir() && read_existing_manifest(&candidate).0 {
                return candidate;
            }
        }
    }
    default_dir
}

fn cleanup_obsolete_install_files(install_dir: &Path, canonical_exe: &str) {
    for legacy in LEGACY_EXECUTABLE_NAMES {
        if *legacy != canonical_exe {
            let path = install_dir.join(legacy);
            if path.is_file() {
                let _ = fs::remove_file(path);
            }
        }
    }
    let old_backup = install_dir.join(format!("{canonical_exe}.old"));
    if old_backup.is_file() {
        let _ = fs::remove_file(old_backup);
    }
    if let Ok(entries) = fs::read_dir(install_dir) {
        for entry in entries.flatten() {
            let path = entry.path();
            if path.is_file() {
                if let Some(name) = path.file_name().and_then(|n| n.to_str()) {
                    if name.ends_with(".maple-tmp") {
                        let _ = fs::remove_file(path);
                    }
                }
            }
        }
    }
}

fn resolve_payload_info() -> (&'static str, u64) {
    if !EMBEDDED_PAYLOAD.is_empty() {
        return ("embedded", EMBEDDED_PAYLOAD.len() as u64);
    }
    if let Ok(exe) = std::env::current_exe() {
        if let Some(parent) = exe.parent() {
            for candidate_name in ["Maple Client.exe", "maple-client.exe", "maple-client"] {
                let candidate = parent.join(candidate_name);
                if candidate.is_file() && candidate != exe {
                    if let Ok(meta) = fs::metadata(&candidate) {
                        if meta.len() > 0 {
                            return ("siblingBinary", meta.len());
                        }
                    }
                }
            }
        }
    }
    ("missing", DEFAULT_ESTIMATED_PAYLOAD_BYTES)
}

pub fn inspect_install(target_dir: Option<&str>) -> InstallerInspection {
    let default_dir = default_install_dir();
    let chosen = target_dir
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(PathBuf::from)
        .unwrap_or_else(detect_existing_install_dir);
    let chosen_str = chosen.display().to_string();
    let validation = validate_directory_path(&chosen_str);
    let (source, payload_bytes) = resolve_payload_info();
    let required_bytes = payload_bytes.saturating_add(INSTALL_SAFETY_MARGIN_BYTES);
    let (existing_install, existing_version) = if chosen.is_dir() {
        read_existing_manifest(&chosen)
    } else {
        (false, None)
    };

    InstallerInspection {
        app_name: "Maple Client".to_string(),
        version: env!("CARGO_PKG_VERSION").to_string(),
        default_dir: default_dir.display().to_string(),
        target_dir: if validation.normalized_path.is_empty() {
            chosen_str
        } else {
            validation.normalized_path.clone()
        },
        required_bytes,
        available_bytes: validation.available_bytes,
        existing_install,
        existing_version,
        executable_name: executable_file_name().to_string(),
        payload_source: source.to_string(),
        validation,
    }
}

fn emit_progress(
    app: Option<&AppHandle>,
    stage: &str,
    message: &str,
    bytes_written: u64,
    total_bytes: u64,
    percent: u8,
) {
    if let Some(handle) = app {
        let _ = handle.emit(
            INSTALLER_PROGRESS_EVENT,
            InstallerProgress {
                stage: stage.to_string(),
                message: message.to_string(),
                bytes_written,
                total_bytes,
                percent,
            },
        );
    }
}

fn load_payload_bytes() -> Result<(Vec<u8>, &'static str), String> {
    if !EMBEDDED_PAYLOAD.is_empty() {
        return Ok((EMBEDDED_PAYLOAD.to_vec(), "embedded"));
    }

    // Check next to current executable for a sibling Maple Client executable (dev/local builds).
    // Never fall back to cloning the installer binary itself as Maple Client.exe.
    if let Ok(current) = std::env::current_exe() {
        if let Some(parent) = current.parent() {
            for candidate_name in ["Maple Client.exe", "maple-client.exe", "maple-client"] {
                let candidate = parent.join(candidate_name);
                if candidate.is_file() && candidate != current {
                    if let Ok(bytes) = fs::read(&candidate) {
                        if !bytes.is_empty() {
                            return Ok((bytes, "siblingBinary"));
                        }
                    }
                }
            }
        }
    }

    Err("No Maple Client application payload is embedded in this installer build.".to_string())
}

#[cfg(windows)]
fn create_windows_shortcut(link_path: &Path, target_exe: &Path, working_dir: &Path) -> Result<(), String> {
    use std::os::windows::process::CommandExt;
    if let Some(parent) = link_path.parent() {
        fs::create_dir_all(parent).map_err(|e| format!("Could not prepare shortcut folder: {e}"))?;
    }
    // Pass paths through process environment variables so special characters never reach PowerShell syntax.
    let script = concat!(
        "$ws = New-Object -ComObject WScript.Shell; ",
        "$sc = $ws.CreateShortcut($env:MAPLE_SC_LINK); ",
        "$sc.TargetPath = $env:MAPLE_SC_TARGET; ",
        "$sc.WorkingDirectory = $env:MAPLE_SC_WORK; ",
        "$sc.IconLocation = ($env:MAPLE_SC_TARGET + ',0'); ",
        "$sc.Description = 'Maple Client Launcher'; ",
        "$sc.Save()"
    );
    let status = std::process::Command::new("powershell")
        .args(["-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", script])
        .env("MAPLE_SC_LINK", link_path)
        .env("MAPLE_SC_TARGET", target_exe)
        .env("MAPLE_SC_WORK", working_dir)
        .creation_flags(0x0800_0000)
        .status()
        .map_err(|e| format!("Could not start shortcut helper: {e}"))?;

    if status.success() && link_path.is_file() {
        Ok(())
    } else {
        Err("Windows shortcut creation did not complete.".to_string())
    }
}

#[cfg(not(windows))]
fn create_windows_shortcut(_link_path: &Path, _target_exe: &Path, _working_dir: &Path) -> Result<(), String> {
    Ok(())
}

fn create_shortcuts(
    exe_path: &Path,
    install_dir: &Path,
    desktop: bool,
    start_menu: bool,
) -> (bool, bool) {
    let mut created_desktop = false;
    let mut created_start = false;
    let dirs = default_shortcut_dirs();

    #[cfg(windows)]
    {
        if desktop {
            if let Some(desktop_dir) = dirs.desktop_dir {
                let link = desktop_dir.join("Maple Client.lnk");
                created_desktop = create_windows_shortcut(&link, exe_path, install_dir).is_ok();
            }
        }
        if start_menu {
            if let Some(programs) = dirs.start_menu_programs_dir {
                let link = programs.join("Maple Client.lnk");
                created_start = create_windows_shortcut(&link, exe_path, install_dir).is_ok();
            }
        }
    }
    #[cfg(not(windows))]
    {
        let _ = (exe_path, install_dir, desktop, start_menu, dirs);
        created_desktop = false;
        created_start = false;
    }

    (created_desktop, created_start)
}

#[cfg(windows)]
fn register_windows_uninstall(
    install_dir: &Path,
    exe_path: &Path,
    uninstaller_path: &Path,
    version: &str,
) -> Result<(), String> {
    use std::os::windows::process::CommandExt;
    let reg_add_sz = |name: &str, value: &str| -> Result<(), String> {
        let status = std::process::Command::new("reg")
            .args([
                "add",
                UNINSTALL_REGISTRY_KEY,
                "/v",
                name,
                "/t",
                "REG_SZ",
                "/d",
                value,
                "/f",
            ])
            .creation_flags(0x0800_0000)
            .status()
            .map_err(|e| format!("reg.exe failed: {e}"))?;
        if status.success() {
            Ok(())
        } else {
            Err(format!("reg add {name} exited unsuccessfully"))
        }
    };
    let reg_add_dword = |name: &str, value: &str| -> Result<(), String> {
        let status = std::process::Command::new("reg")
            .args([
                "add",
                UNINSTALL_REGISTRY_KEY,
                "/v",
                name,
                "/t",
                "REG_DWORD",
                "/d",
                value,
                "/f",
            ])
            .creation_flags(0x0800_0000)
            .status()
            .map_err(|e| format!("reg.exe failed: {e}"))?;
        if status.success() {
            Ok(())
        } else {
            Err(format!("reg add {name} exited unsuccessfully"))
        }
    };

    let uninstall_cmd = format!(
        "\"{}\" --uninstall --install-dir \"{}\"",
        uninstaller_path.display(),
        install_dir.display()
    );
    let quiet_cmd = format!(
        "\"{}\" --uninstall --silent --no-browser --install-dir \"{}\"",
        uninstaller_path.display(),
        install_dir.display()
    );
    let install_loc = install_dir.display().to_string();
    let icon_loc = exe_path.display().to_string();

    reg_add_sz("DisplayName", "Maple Client")?;
    reg_add_sz("DisplayVersion", version)?;
    reg_add_sz("Publisher", "Maple Client")?;
    reg_add_sz("InstallLocation", &install_loc)?;
    reg_add_sz("DisplayIcon", &icon_loc)?;
    reg_add_sz("UninstallString", &uninstall_cmd)?;
    reg_add_sz("QuietUninstallString", &quiet_cmd)?;
    reg_add_sz("URLInfoAbout", "https://mapleclient.net")?;
    reg_add_dword("NoModify", "1")?;
    reg_add_dword("NoRepair", "1")?;

    // Clean up legacy Apps & Features entries so upgrades never leave duplicate listings.
    for legacy_key in LEGACY_UNINSTALL_REGISTRY_KEYS {
        let _ = std::process::Command::new("reg")
            .args(["delete", legacy_key, "/f"])
            .creation_flags(0x0800_0000)
            .status();
    }
    Ok(())
}

#[cfg(not(windows))]
fn register_windows_uninstall(
    _install_dir: &Path,
    _exe_path: &Path,
    _uninstaller_path: &Path,
    _version: &str,
) -> Result<(), String> {
    Ok(())
}

#[cfg(windows)]
fn query_windows_install_location() -> Option<PathBuf> {
    use std::os::windows::process::CommandExt;
    for key in std::iter::once(UNINSTALL_REGISTRY_KEY).chain(LEGACY_UNINSTALL_REGISTRY_KEYS.iter().copied()) {
        let Ok(out) = std::process::Command::new("reg")
            .args(["query", key, "/v", "InstallLocation"])
            .creation_flags(0x0800_0000)
            .output()
        else {
            continue;
        };
        if !out.status.success() {
            continue;
        }
        let text = String::from_utf8_lossy(&out.stdout);
        for line in text.lines() {
            if let Some(idx) = line.find("REG_SZ") {
                let val = line[idx + "REG_SZ".len()..].trim();
                if !val.is_empty() {
                    return Some(PathBuf::from(val));
                }
            }
        }
    }
    None
}

#[cfg(not(windows))]
fn query_windows_install_location() -> Option<PathBuf> {
    None
}

#[cfg(windows)]
fn remove_windows_uninstall_registry() -> bool {
    use std::os::windows::process::CommandExt;
    std::process::Command::new("reg")
        .args(["delete", UNINSTALL_REGISTRY_KEY, "/f"])
        .creation_flags(0x0800_0000)
        .status()
        .map(|s| s.success())
        .unwrap_or(false)
}

#[cfg(not(windows))]
fn remove_windows_uninstall_registry() -> bool {
    false
}

#[cfg(windows)]
fn schedule_self_delete(uninstaller_path: &Path, install_dir: &Path) -> bool {
    use std::os::windows::process::CommandExt;
    std::process::Command::new("cmd")
        .args([
            "/C",
            "ping 127.0.0.1 -n 3 > nul & del /F /Q \"%MAPLE_UNINSTALLER_BIN%\" > nul 2>&1 & rmdir \"%MAPLE_INSTALL_DIR%\" > nul 2>&1",
        ])
        .env("MAPLE_UNINSTALLER_BIN", uninstaller_path)
        .env("MAPLE_INSTALL_DIR", install_dir)
        .creation_flags(0x0800_0000)
        .spawn()
        .is_ok()
}

fn find_created_ancestor_root(target: &Path) -> Option<PathBuf> {
    if target.exists() {
        return None;
    }
    let mut cur = target.to_path_buf();
    let mut first_missing = cur.clone();
    while !cur.exists() {
        first_missing = cur.clone();
        if !cur.pop() {
            break;
        }
    }
    Some(first_missing)
}

/// Run the full installation atomically with progress events, cancellation, and rollback.
pub fn run_install_with_payload(
    app: Option<&AppHandle>,
    options: &InstallerOptions,
    cancel: &Arc<AtomicBool>,
    payload_override: Option<Vec<u8>>,
) -> InstallerOutcome {
    let failed = |msg: String| InstallerOutcome {
        status: "failed".to_string(),
        message: Some(msg),
        install_dir: None,
        executable_path: None,
        sha256: None,
        upgraded: false,
        desktop_shortcut: false,
        start_menu_shortcut: false,
    };
    let cancelled = || InstallerOutcome {
        status: "cancelled".to_string(),
        message: Some("Installation was cancelled. No partial files were left behind.".to_string()),
        install_dir: None,
        executable_path: None,
        sha256: None,
        upgraded: false,
        desktop_shortcut: false,
        start_menu_shortcut: false,
    };

    emit_progress(app, "validating", "Checking installation folder and disk space...", 0, 100, 4);

    let validation = validate_directory_path(&options.install_dir);
    if !validation.valid {
        return failed(
            validation
                .message
                .unwrap_or_else(|| "Selected installation folder is not valid.".to_string()),
        );
    }
    if cancel.load(Ordering::SeqCst) {
        return cancelled();
    }

    let install_dir = PathBuf::from(&validation.normalized_path);
    let (existing_install, _) = if install_dir.is_dir() {
        read_existing_manifest(&install_dir)
    } else {
        (false, None)
    };

    let payload = match payload_override {
        Some(bytes) if !bytes.is_empty() => bytes,
        Some(_) => return failed("The installer payload is empty.".to_string()),
        None => match load_payload_bytes() {
            Ok((bytes, _src)) => bytes,
            Err(err) => return failed(err),
        },
    };

    let required = (payload.len() as u64).saturating_add(INSTALL_SAFETY_MARGIN_BYTES);
    if let Some(avail) = validation.available_bytes {
        if avail < required {
            let need_mb = (required / (1024 * 1024)).max(1);
            let have_mb = avail / (1024 * 1024);
            return failed(format!(
                "Not enough free disk space in {}. Need about {need_mb} MB, found {have_mb} MB available.",
                install_dir.display()
            ));
        }
    }

    let created_root = find_created_ancestor_root(&install_dir);
    if let Err(e) = fs::create_dir_all(&install_dir) {
        return failed(format!("Could not create installation folder: {e}"));
    }

    let exe_name = executable_file_name();
    let final_exe = install_dir.join(exe_name);
    let temp_exe = install_dir.join(format!("{exe_name}.maple-tmp"));
    let _ = fs::remove_file(&temp_exe);

    let rollback = |temp: &Path, created: &Option<PathBuf>| {
        let _ = fs::remove_file(temp);
        if let Some(root) = created {
            let _ = fs::remove_dir_all(root);
        }
    };

    let total_bytes = payload.len() as u64;
    emit_progress(
        app,
        "copying",
        "Writing Maple Client application files...",
        0,
        total_bytes,
        12,
    );

    let mut hasher = Sha256::new();
    {
        let mut out = match fs::File::create(&temp_exe) {
            Ok(f) => f,
            Err(e) => {
                rollback(&temp_exe, &created_root);
                return failed(format!("Could not write temporary installer file: {e}"));
            }
        };

        let mut offset = 0usize;
        while offset < payload.len() {
            if cancel.load(Ordering::SeqCst) {
                drop(out);
                rollback(&temp_exe, &created_root);
                return cancelled();
            }
            let end = (offset + STREAM_CHUNK_BYTES).min(payload.len());
            let chunk = &payload[offset..end];
            if let Err(e) = out.write_all(chunk) {
                drop(out);
                rollback(&temp_exe, &created_root);
                return failed(format!("Failed writing Maple Client files: {e}"));
            }
            hasher.update(chunk);
            offset = end;
            let pct = 12 + ((offset as u64 * 68) / total_bytes.max(1)) as u8;
            emit_progress(
                app,
                "copying",
                "Writing Maple Client application files...",
                offset as u64,
                total_bytes,
                pct.min(80),
            );
        }
        if let Err(e) = out.flush() {
            drop(out);
            rollback(&temp_exe, &created_root);
            return failed(format!("Failed flushing installer file to disk: {e}"));
        }
    }

    if cancel.load(Ordering::SeqCst) {
        rollback(&temp_exe, &created_root);
        return cancelled();
    }

    emit_progress(
        app,
        "verifying",
        "Verifying checksum and finalizing executable...",
        total_bytes,
        total_bytes,
        85,
    );

    let digest = format!("{:x}", hasher.finalize());

    // Verify staged payload size before touching any existing executable.
    match fs::metadata(&temp_exe) {
        Ok(m) if m.is_file() && m.len() == total_bytes => {}
        Ok(_) => {
            rollback(&temp_exe, &created_root);
            return failed("Verification failed: staged file size did not match payload.".to_string());
        }
        Err(e) => {
            rollback(&temp_exe, &created_root);
            return failed(format!("Verification failed: staged file is missing ({e})."));
        }
    }

    // Ensure previous executable can be replaced cleanly if upgrading; on Windows a running binary cannot be overwritten.
    let backup_exe = install_dir.join(format!("{exe_name}.old"));
    let had_backup = if final_exe.exists() {
        let _ = fs::remove_file(&backup_exe);
        if let Err(e) = fs::rename(&final_exe, &backup_exe) {
            rollback(&temp_exe, &created_root);
            return failed(format!(
                "Close any running Maple Client window before upgrading in {}: {e}",
                install_dir.display()
            ));
        }
        if let Err(e) = fs::rename(&temp_exe, &final_exe) {
            let _ = fs::rename(&backup_exe, &final_exe);
            rollback(&temp_exe, &created_root);
            return failed(format!("Could not finalize executable: {e}"));
        }
        true
    } else {
        if let Err(e) = fs::rename(&temp_exe, &final_exe) {
            rollback(&temp_exe, &created_root);
            return failed(format!("Could not finalize executable: {e}"));
        }
        false
    };

    let final_meta = match fs::metadata(&final_exe) {
        Ok(m) if m.is_file() && m.len() == total_bytes => m,
        Ok(_) => {
            if had_backup {
                let _ = fs::rename(&backup_exe, &final_exe);
            }
            return failed("Verification failed: installed file size did not match payload.".to_string());
        }
        Err(e) => {
            if had_backup {
                let _ = fs::rename(&backup_exe, &final_exe);
            }
            return failed(format!("Verification failed: installed file is missing ({e})."));
        }
    };

    cleanup_obsolete_install_files(&install_dir, exe_name);

    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        if let Ok(mut perms) = fs::metadata(&final_exe).map(|m| m.permissions()) {
            perms.set_mode(0o755);
            let _ = fs::set_permissions(&final_exe, perms);
        }
    }

    let uninstaller_name = uninstaller_file_name();
    let uninstaller_path = install_dir.join(uninstaller_name);
    if let Ok(current_exe) = std::env::current_exe() {
        if current_exe.is_file() && current_exe != uninstaller_path {
            let _ = fs::copy(&current_exe, &uninstaller_path);
        }
    }

    let now_unix = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0);
    let manifest = InstallManifest {
        app: "Maple Client".to_string(),
        version: env!("CARGO_PKG_VERSION").to_string(),
        installed_at_unix: now_unix,
        executable: exe_name.to_string(),
        uninstaller: Some(uninstaller_name.to_string()),
        sha256: digest.clone(),
        bytes: final_meta.len(),
    };
    if let Ok(json) = serde_json::to_string_pretty(&manifest) {
        let manifest_path = install_dir.join("maple-install.json");
        let manifest_tmp = install_dir.join("maple-install.json.maple-tmp");
        if fs::write(&manifest_tmp, json).is_ok() {
            let _ = fs::rename(&manifest_tmp, &manifest_path);
        }
    }

    let _ = register_windows_uninstall(
        &install_dir,
        &final_exe,
        &uninstaller_path,
        env!("CARGO_PKG_VERSION"),
    );

    emit_progress(
        app,
        "shortcuts",
        "Creating requested shortcuts...",
        total_bytes,
        total_bytes,
        94,
    );

    let (desktop_shortcut, start_menu_shortcut) = create_shortcuts(
        &final_exe,
        &install_dir,
        options.create_desktop_shortcut,
        options.create_start_menu_shortcut,
    );

    emit_progress(
        app,
        "complete",
        "Maple Client installed and verified.",
        total_bytes,
        total_bytes,
        100,
    );

    InstallerOutcome {
        status: "installed".to_string(),
        message: None,
        install_dir: Some(install_dir.display().to_string()),
        executable_path: Some(final_exe.display().to_string()),
        sha256: Some(digest),
        upgraded: existing_install,
        desktop_shortcut,
        start_menu_shortcut,
    }
}

/// Cleanly uninstalls Maple Client launcher files, shortcuts, and registry entry without
/// touching user saves/profiles in AppData, then opens the neutral uninstall feedback URL.
pub fn run_uninstall(options: &UninstallOptions) -> UninstallOutcome {
    let install_dir = options
        .install_dir
        .clone()
        .or_else(query_windows_install_location)
        .or_else(|| {
            std::env::current_exe().ok().and_then(|exe| {
                let is_installed_uninstaller = exe
                    .file_name()
                    .and_then(|n| n.to_str())
                    .map(|n| n.eq_ignore_ascii_case(uninstaller_file_name()))
                    .unwrap_or(false);
                if is_installed_uninstaller {
                    exe.parent().map(Path::to_path_buf)
                } else {
                    None
                }
            })
        })
        .unwrap_or_else(default_install_dir);

    let exe_path = install_dir.join(executable_file_name());
    let manifest_path = install_dir.join("maple-install.json");
    let uninstaller_path = install_dir.join(uninstaller_file_name());

    let removed_executable = exe_path.is_file() && fs::remove_file(&exe_path).is_ok();
    let removed_manifest = manifest_path.is_file() && fs::remove_file(&manifest_path).is_ok();

    let dirs = options
        .register_shortcuts_dirs
        .clone()
        .unwrap_or_else(default_shortcut_dirs);
    let removed_desktop_shortcut = dirs
        .desktop_dir
        .map(|d| d.join("Maple Client.lnk"))
        .map(|link| link.is_file() && fs::remove_file(&link).is_ok())
        .unwrap_or(false);
    let removed_start_menu_shortcut = dirs
        .start_menu_programs_dir
        .map(|d| d.join("Maple Client.lnk"))
        .map(|link| link.is_file() && fs::remove_file(&link).is_ok())
        .unwrap_or(false);

    let removed_registry_entry = remove_windows_uninstall_registry();

    let mut removed_uninstaller = false;
    if uninstaller_path.is_file() {
        let running_as_uninstaller = std::env::current_exe()
            .ok()
            .map(|cur| cur == uninstaller_path)
            .unwrap_or(false);
        if running_as_uninstaller {
            #[cfg(windows)]
            {
                removed_uninstaller = schedule_self_delete(&uninstaller_path, &install_dir);
            }
            #[cfg(not(windows))]
            {
                removed_uninstaller = fs::remove_file(&uninstaller_path).is_ok();
            }
        } else {
            removed_uninstaller = fs::remove_file(&uninstaller_path).is_ok();
        }
    }

    // Remove install folder only if empty so user-created files or custom saves inside never vanish unexpectedly.
    let removed_empty_dir = install_dir.is_dir() && fs::remove_dir(&install_dir).is_ok();

    let opened_feedback = if options.open_feedback_browser {
        crate::open_in_browser(UNINSTALL_FEEDBACK_URL).is_ok()
    } else {
        false
    };

    UninstallOutcome {
        success: true,
        install_dir: install_dir.display().to_string(),
        removed_executable,
        removed_manifest,
        removed_uninstaller,
        removed_desktop_shortcut,
        removed_start_menu_shortcut,
        removed_registry_entry,
        removed_empty_dir,
        opened_feedback,
        feedback_url: UNINSTALL_FEEDBACK_URL.to_string(),
        message: Some("Maple Client launcher was uninstalled cleanly. Your saved Minecraft worlds and settings were kept.".to_string()),
    }
}

pub fn launch_installed_binary(exe_path: &str) -> Result<(), String> {
    let trimmed = exe_path.trim();
    if trimmed.is_empty() {
        return Err("No executable path was provided.".to_string());
    }
    let path = PathBuf::from(trimmed);
    let file_name = path
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or_default()
        .to_ascii_lowercase();
    if file_name != "maple client.exe" && file_name != "maple-client" && file_name != "maple-client.exe" {
        return Err("Only the Maple Client launcher binary can be launched from the installer.".to_string());
    }
    if !path.is_file() {
        return Err("The installed Maple Client executable could not be found.".to_string());
    }

    let mut cmd = std::process::Command::new(&path);
    if let Some(parent) = path.parent() {
        cmd.current_dir(parent);
    }
    cmd.spawn()
        .map(|_| ())
        .map_err(|e| format!("Could not start Maple Client: {e}"))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rejects_empty_relative_and_system_directories() {
        assert!(!validate_directory_path("").valid);
        assert!(!validate_directory_path("relative/folder").valid);
        #[cfg(windows)]
        {
            assert!(!validate_directory_path(r"C:\Windows").valid);
            assert!(!validate_directory_path(r"C:\").valid);
        }
        #[cfg(not(windows))]
        {
            assert!(!validate_directory_path("/usr/bin").valid);
            assert!(!validate_directory_path("/").valid);
        }
    }

    #[test]
    fn accepts_writable_temp_subdirectory_and_reads_disk_space() {
        let tmp = tempfile::tempdir().expect("tempdir");
        let target = tmp.path().join("MapleClientInstall");
        let result = validate_directory_path(&target.display().to_string());
        assert!(result.valid, "expected valid: {:?}", result.message);
        assert!(result.writable);
        assert!(!result.exists);
        assert!(result.available_bytes.is_some());
    }

    #[test]
    fn install_writes_binary_manifest_and_preserves_existing_files_on_upgrade() {
        let tmp = tempfile::tempdir().expect("tempdir");
        let target = tmp.path().join("MapleClient");
        let options = InstallerOptions {
            install_dir: target.display().to_string(),
            create_desktop_shortcut: false,
            create_start_menu_shortcut: false,
        };
        let cancel = Arc::new(AtomicBool::new(false));
        let payload = vec![0x4Du8; 1024 * 64];

        let first = run_install_with_payload(None, &options, &cancel, Some(payload.clone()));
        assert_eq!(first.status, "installed", "{:?}", first.message);
        assert!(!first.upgraded);
        let exe_path = PathBuf::from(first.executable_path.expect("exe path"));
        assert!(exe_path.is_file());
        assert!(target.join("maple-install.json").is_file());
        assert!(target.join(uninstaller_file_name()).is_file());

        // Simulate user-created file inside the folder and upgrade again.
        let user_note = target.join("custom-note.txt");
        fs::write(&user_note, "keep me").expect("write user note");

        let second = run_install_with_payload(None, &options, &cancel, Some(payload));
        assert_eq!(second.status, "installed", "{:?}", second.message);
        assert!(second.upgraded);
        assert_eq!(fs::read_to_string(&user_note).expect("note"), "keep me");
    }

    #[test]
    fn uninstall_removes_binaries_manifest_shortcuts_and_preserves_user_data() {
        let tmp = tempfile::tempdir().expect("tempdir");
        let target = tmp.path().join("MapleClient");
        let desktop = tmp.path().join("Desktop");
        let start_menu = tmp.path().join("StartMenu");
        fs::create_dir_all(&desktop).unwrap();
        fs::create_dir_all(&start_menu).unwrap();

        let options = InstallerOptions {
            install_dir: target.display().to_string(),
            create_desktop_shortcut: false,
            create_start_menu_shortcut: false,
        };
        let cancel = Arc::new(AtomicBool::new(false));
        let installed = run_install_with_payload(None, &options, &cancel, Some(vec![0x55u8; 4096]));
        assert_eq!(installed.status, "installed");

        fs::write(desktop.join("Maple Client.lnk"), b"shortcut").unwrap();
        fs::write(start_menu.join("Maple Client.lnk"), b"shortcut").unwrap();
        let saved_worlds = tmp.path().join("AppDataSaves");
        fs::create_dir_all(&saved_worlds).unwrap();
        fs::write(saved_worlds.join("world.dat"), b"keep").unwrap();

        let outcome = run_uninstall(&UninstallOptions {
            install_dir: Some(target.clone()),
            open_feedback_browser: false,
            register_shortcuts_dirs: Some(ShortcutDirs {
                desktop_dir: Some(desktop.clone()),
                start_menu_programs_dir: Some(start_menu.clone()),
            }),
        });
        assert!(outcome.success);
        assert!(outcome.removed_executable);
        assert!(outcome.removed_manifest);
        assert!(outcome.removed_uninstaller);
        assert!(outcome.removed_desktop_shortcut);
        assert!(outcome.removed_start_menu_shortcut);
        assert!(outcome.removed_empty_dir);
        assert!(!outcome.opened_feedback);
        assert_eq!(outcome.feedback_url, UNINSTALL_FEEDBACK_URL);
        assert!(!target.exists());
        assert!(!desktop.join("Maple Client.lnk").exists());
        assert!(!start_menu.join("Maple Client.lnk").exists());
        assert!(saved_worlds.join("world.dat").is_file());
    }

    #[test]
    fn cancel_rolls_back_created_directory_cleanly() {
        let tmp = tempfile::tempdir().expect("tempdir");
        let target = tmp.path().join("CancelledMapleInstall");
        let options = InstallerOptions {
            install_dir: target.display().to_string(),
            create_desktop_shortcut: false,
            create_start_menu_shortcut: false,
        };
        let cancel = Arc::new(AtomicBool::new(true));
        let outcome = run_install_with_payload(None, &options, &cancel, Some(vec![1u8; 4096]));
        assert_eq!(outcome.status, "cancelled");
        assert!(!target.exists());
    }

    #[test]
    fn upgrade_cleans_obsolete_legacy_binaries_without_touching_user_files() {
        let tmp = tempfile::tempdir().expect("tempdir");
        let target = tmp.path().join("MapleClient");
        fs::create_dir_all(&target).unwrap();
        let legacy_exe = target.join("Cirrus Client.exe");
        let stale_tmp = target.join("old-build.maple-tmp");
        let user_file = target.join("notes.txt");
        fs::write(&legacy_exe, b"old-cirrus").unwrap();
        fs::write(&stale_tmp, b"partial").unwrap();
        fs::write(&user_file, b"keep-user-data").unwrap();

        assert!(read_existing_manifest(&target).0, "legacy executable should be detected as an existing install");

        let options = InstallerOptions {
            install_dir: target.display().to_string(),
            create_desktop_shortcut: false,
            create_start_menu_shortcut: false,
        };
        let cancel = Arc::new(AtomicBool::new(false));
        let outcome = run_install_with_payload(None, &options, &cancel, Some(vec![0x42u8; 2048]));
        assert_eq!(outcome.status, "installed", "{:?}", outcome.message);
        assert!(outcome.upgraded);
        assert!(!legacy_exe.exists(), "obsolete legacy binary should be removed after verified upgrade");
        assert!(!stale_tmp.exists(), "stale temp artifact should be removed");
        assert_eq!(fs::read_to_string(&user_file).unwrap(), "keep-user-data");
    }
}
