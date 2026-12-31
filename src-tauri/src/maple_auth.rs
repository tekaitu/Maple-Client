//! Unified Maple Client account, entitlements, Shards, Discord link, and cosmetics synchronization.
//!
//! Authoritative contract (`tekaitu/Maple-Website` OpenAPI 3.1 + `/api/v1/*` routes):
//! * `POST /api/v1/client/auth/exchange`      — exchange official Minecraft Services token
//! * `POST /api/v1/client/auth/pkce/exchange` — exchange S256 PKCE handoff code
//! * `POST /api/v1/client/auth/refresh`       — rotating single-use refresh token (`mpl_lr_*`)
//! * `POST /api/v1/client/auth/revoke`        — revoke active session family or token
//! * `GET  /api/v1/client/auth/sessions`      — list active sessions for this Minecraft account
//! * `DELETE /api/v1/client/auth/sessions/:id`— revoke one session remotely
//! * `POST /api/v1/client/auth/mod-token`     — mint least-privilege 15m `mpl_md_*` token
//! * `GET  /api/v1/launcher/me`               — authoritative owner snapshot
//! * `GET  /api/v1/launcher/settings`         — read synced launcher preferences
//! * `PUT  /api/v1/launcher/settings`         — update synced launcher preferences
//! * `GET  /api/v1/launcher/auth/discord-link-url` — Discord linking URL (or 409 link-required)
//! * `GET  /api/v1/launcher/transactions`     — Shards ledger entries
//! * `GET  /api/v1/client/cosmetics`          — fetch full cosmetic inventory
//! * `PATCH /api/v1/client/cosmetics/equipped`— equip/unequip owned cosmetics
//! * `POST /api/v1/client/cosmetics/refresh`  — recompute owned/equipped cosmetics
//! * `GET  /api/v1/client/mod/bootstrap`      — ETag-cached Mod bootstrap payload (`mod:read`)
//! * `POST /api/v1/client/mod/players/lookup` — batch verified player badges & cosmetics (<= 50 UUIDs)
//!
//! Security & token boundary rules:
//! * The Maple Backend (`mapleclient.net` / trusted `.mapleclient.net` hosts) is the sole authority
//!   for Maple+, Discord link, cosmetics ownership, authorized roles/badges, and verified players.
//! * Long-lived refresh tokens (`mpl_lr_*`) live ONLY in Windows Credential Manager (`keyring`) and
//!   Rust `MapleSession.refresh_token`.
//! * Full launcher access tokens (`mpl_la_*`) live ONLY in Rust `MapleSession.access_token`.
//! * Read-only mod tokens (`mpl_md_*`, scope `mod:read`) are minted on demand and passed only to the
//!   Rust `BridgeHandle` worker so Java (`MapleBridgeClient`) and React never receive `mpl_la_` or `mpl_lr_`.

use crate::auth::{b64url, pkce_challenge, Profile};
use reqwest::blocking::Client;
use reqwest::Url;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::collections::{HashMap, HashSet};
use std::fmt;
use std::io::{BufRead, BufReader, Read, Write};
use std::net::TcpListener;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex, OnceLock};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

pub const KEYRING_SERVICE: &str = "Maple Client";
pub const KEYRING_MAPLE_USER: &str = "maple-refresh-token";
pub const DEFAULT_WEBSITE_URL: &str = "https://mapleclient.net";
pub const DEFAULT_API_BASE: &str = "https://mapleclient.net/api/v1";
const ALLOWED_API_HOSTS: &[&str] = &[
    "mapleclient.net",
    "api.mapleclient.net",
    "staging.mapleclient.net",
    "staging-api.mapleclient.net",
    "cdn.mapleclient.net",
];
pub(crate) const MAX_BODY: u64 = 2 * 1024 * 1024;
pub const MAX_COSMETIC_ASSET_BYTES: u64 = 8 * 1024 * 1024;
pub const MAX_CAPE_DIMENSION: u32 = 8192;
pub const MAX_CAPE_PIXELS: u64 = 8_388_608;
pub const MAX_CAPE_FRAMES: u32 = 128;
pub const MAX_CAPE_SEQUENCE_LENGTH: usize = 512;
const ACCESS_EXPIRY_LEEWAY_SECS: u64 = 30;
const MOD_EXPIRY_LEEWAY_SECS: u64 = 60;
const DEFAULT_MOD_TOKEN_TTL_SECS: u64 = 15 * 60;
const MOD_RENEWAL_FAILURE_COOLDOWN_SECS: u64 = 15;
const GET_RETRY_DELAYS_MS: &[u64] = &[150, 300];
const DEFAULT_DEVICE_LABEL: &str = "Maple Launcher";
const DEFAULT_MOD_DEVICE_LABEL: &str = "Maple Fabric Mod";

static SHARED_HTTP_CLIENT: OnceLock<Result<Client, String>> = OnceLock::new();

pub fn is_trusted_maple_host(host: &str) -> bool {
    let clean = host.trim().to_ascii_lowercase();
    if ALLOWED_API_HOSTS.contains(&clean.as_str()) {
        return true;
    }
    if let Some(sub) = clean.strip_suffix(".mapleclient.net") {
        return !sub.is_empty()
            && !sub.starts_with('.')
            && !sub.ends_with('.')
            && !sub.contains("..")
            && sub
                .bytes()
                .all(|b| b.is_ascii_alphanumeric() || b == b'-' || b == b'.');
    }
    false
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum MapleApiErrorKind {
    Unauthorized,
    Forbidden,
    Conflict,
    RateLimited,
    Timeout,
    NetworkUnavailable,
    ServerError,
    InvalidResponse,
    ValidationFailed,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct MapleApiError {
    pub kind: MapleApiErrorKind,
    pub status: Option<u16>,
    pub code: Option<String>,
    pub retry_after_seconds: Option<u64>,
    pub message: String,
}

impl MapleApiError {
    pub fn new(kind: MapleApiErrorKind, status: Option<u16>, message: impl Into<String>) -> Self {
        Self {
            kind,
            status,
            code: None,
            retry_after_seconds: None,
            message: message.into(),
        }
    }

    pub fn with_code(
        kind: MapleApiErrorKind,
        status: Option<u16>,
        code: Option<String>,
        message: impl Into<String>,
    ) -> Self {
        Self {
            kind,
            status,
            code,
            retry_after_seconds: None,
            message: message.into(),
        }
    }

    pub fn with_envelope(
        kind: MapleApiErrorKind,
        status: Option<u16>,
        code: Option<String>,
        retry_after_seconds: Option<u64>,
        message: impl Into<String>,
    ) -> Self {
        Self {
            kind,
            status,
            code,
            retry_after_seconds,
            message: message.into(),
        }
    }

    pub fn is_auth_failure(&self) -> bool {
        matches!(
            self.kind,
            MapleApiErrorKind::Unauthorized | MapleApiErrorKind::Forbidden
        )
    }

    pub fn is_reuse_detected(&self) -> bool {
        self.code.as_deref() == Some("REFRESH_TOKEN_REUSE_DETECTED")
    }

    pub fn is_retryable_for_get(&self) -> bool {
        matches!(
            self.kind,
            MapleApiErrorKind::Timeout
                | MapleApiErrorKind::NetworkUnavailable
                | MapleApiErrorKind::RateLimited
                | MapleApiErrorKind::ServerError
        )
    }
}

impl fmt::Display for MapleApiError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(&self.message)
    }
}

impl std::error::Error for MapleApiError {}

impl From<MapleApiError> for String {
    fn from(value: MapleApiError) -> Self {
        value.message
    }
}

pub trait MapleSecretStore: Send + Sync {
    fn save(&self, secret: &str) -> Result<(), String>;
    fn load(&self) -> Result<Option<String>, String>;
    fn clear(&self) -> Result<(), String>;
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct MapleKeyringStore {
    account_key: String,
}

impl Default for MapleKeyringStore {
    fn default() -> Self {
        Self {
            account_key: KEYRING_MAPLE_USER.to_string(),
        }
    }
}

pub fn normalize_minecraft_uuid_key(raw: &str) -> Option<String> {
    let hex: String = raw
        .trim()
        .chars()
        .filter(|c| c.is_ascii_hexdigit())
        .collect::<String>()
        .to_ascii_lowercase();
    if hex.len() == 32 {
        Some(hex)
    } else {
        let trimmed = raw.trim().replace('-', "").to_ascii_lowercase();
        if trimmed.is_empty() {
            None
        } else {
            Some(trimmed)
        }
    }
}

impl MapleKeyringStore {
    pub fn for_account(uuid: Option<&str>) -> Self {
        let clean = uuid.and_then(normalize_minecraft_uuid_key);
        Self {
            account_key: match clean {
                Some(id) => format!("{KEYRING_MAPLE_USER}:{id}"),
                None => KEYRING_MAPLE_USER.to_string(),
            },
        }
    }

    pub fn account_key(&self) -> &str {
        &self.account_key
    }

    fn entry(&self) -> Result<keyring::Entry, String> {
        keyring::Entry::new(KEYRING_SERVICE, &self.account_key)
            .map_err(|e| format!("Credential Manager is not available: {e}"))
    }
}

impl MapleSecretStore for MapleKeyringStore {
    fn save(&self, secret: &str) -> Result<(), String> {
        self.entry()?
            .set_password(secret)
            .map_err(|e| format!("Could not save your Maple session: {e}"))
    }

    fn load(&self) -> Result<Option<String>, String> {
        match self.entry()?.get_password() {
            Ok(s) => Ok(Some(s)),
            Err(keyring::Error::NoEntry) => Ok(None),
            Err(e) => Err(format!("Could not read saved Maple session: {e}")),
        }
    }

    fn clear(&self) -> Result<(), String> {
        match self.entry()?.delete_credential() {
            Ok(()) | Err(keyring::Error::NoEntry) => Ok(()),
            Err(e) => Err(format!("Could not clear saved Maple session: {e}")),
        }
    }
}

#[derive(Default)]
pub struct MemoryMapleStore(Mutex<Option<String>>);

impl MapleSecretStore for MemoryMapleStore {
    fn save(&self, secret: &str) -> Result<(), String> {
        *self.0.lock().map_err(|_| "store poisoned".to_string())? = Some(secret.to_string());
        Ok(())
    }
    fn load(&self) -> Result<Option<String>, String> {
        Ok(self
            .0
            .lock()
            .map_err(|_| "store poisoned".to_string())?
            .clone())
    }
    fn clear(&self) -> Result<(), String> {
        *self.0.lock().map_err(|_| "store poisoned".to_string())? = None;
        Ok(())
    }
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Default)]
#[serde(rename_all = "camelCase")]
pub struct MapleDiscordLink {
    pub linked: bool,
    pub discord_id: Option<String>,
    pub username: Option<String>,
    pub linked_at: Option<String>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct MapleEntitlement {
    pub maple_plus: bool,
    pub tier: String,
    #[serde(default)]
    pub plan_id: Option<String>,
    pub expires_at: Option<String>,
    pub badge: String,
}

impl Default for MapleEntitlement {
    fn default() -> Self {
        Self {
            maple_plus: false,
            tier: "free".to_string(),
            plan_id: None,
            expires_at: None,
            badge: "none".to_string(),
        }
    }
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Default)]
#[serde(rename_all = "camelCase")]
pub struct CapeAnimationSpec {
    #[serde(default)]
    pub format: Option<String>,
    #[serde(default)]
    pub layout: Option<String>,
    #[serde(default)]
    pub frame_width: Option<u32>,
    #[serde(default)]
    pub frame_height: Option<u32>,
    #[serde(default)]
    pub frame_count: Option<u32>,
    #[serde(default)]
    pub columns: Option<u32>,
    #[serde(default)]
    pub rows: Option<u32>,
    #[serde(default)]
    pub fps: Option<f64>,
    #[serde(default)]
    pub frame_time_ms: Option<f64>,
    /// How long each frame stays, when the frames of the original GIF differ.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub frame_delays_ms: Option<Vec<f64>>,
    #[serde(default)]
    pub playback_order: Option<String>,
    #[serde(default)]
    pub frames: Option<Vec<u32>>,
    #[serde(rename = "loop", default)]
    pub loop_anim: Option<bool>,
    #[serde(default)]
    pub animated: Option<bool>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Default)]
#[serde(rename_all = "camelCase")]
pub struct MapleCosmeticItem {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub cosmetic_id: Option<String>,
    #[serde(alias = "category", default)]
    pub kind: String,
    #[serde(default)]
    pub name: String,
    #[serde(default)]
    pub cosmetic_name: Option<String>,
    #[serde(default)]
    pub equipped: bool,
    /// Present on the shared catalog endpoint; account snapshots contain owned items only.
    #[serde(default)]
    pub owned: bool,
    #[serde(default)]
    pub texture_url: Option<String>,
    #[serde(default)]
    pub model_format: Option<String>,
    #[serde(default)]
    pub asset_version: Option<String>,
    #[serde(default)]
    pub model_url: Option<String>,
    #[serde(default)]
    pub model_sha256: Option<String>,
    /// Immutable package revision published by Maple-Website, if this cosmetic has one.
    #[serde(default)]
    pub runtime_package_version: Option<String>,
    #[serde(default)]
    pub texture_sha256: Option<String>,
    #[serde(default)]
    pub granted_at_iso: Option<String>,
    #[serde(default)]
    pub animation: Option<CapeAnimationSpec>,
    #[serde(default)]
    pub metadata: Option<serde_json::Value>,
    /// A small picture of the cosmetic for lists.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub thumbnail_url: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub preview_url: Option<String>,
    /// The next three are how the website describes an animated cape. They are read once and
    /// folded into `texture_url` and `animation`, which is what the launcher and the game use.
    #[serde(default, skip_serializing)]
    pub animation_sprite_url: Option<String>,
    #[serde(default, skip_serializing)]
    pub animation_sprite_sha256: Option<String>,
    #[serde(default, skip_serializing)]
    pub animation_metadata: Option<CapeAnimationSpec>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Default)]
#[serde(rename_all = "camelCase")]
pub struct MapleCosmeticCatalogResponse {
    pub catalog: Vec<MapleCosmeticItem>,
    pub owned_cosmetics: Vec<MapleCosmeticItem>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct MapleCosmeticRuntimePackageResponse {
    pub cosmetic_id: String,
    pub package_version: String,
    pub package_sha256: String,
    pub package: serde_json::Value,
    #[serde(default)]
    pub asset_urls: HashMap<String, String>,
}

#[derive(Debug, Clone, PartialEq)]
pub struct MapleCosmeticRuntimeAsset {
    pub cosmetic_id: String,
    pub package_version: String,
    pub asset_id: String,
    pub sha256: String,
    pub content_type: String,
    pub bytes: Vec<u8>,
}

pub fn normalize_sha256_hex(raw: &str) -> Option<String> {
    let trimmed = raw.trim();
    if trimmed.len() == 64 && trimmed.bytes().all(|b| b.is_ascii_hexdigit()) {
        Some(trimmed.to_ascii_lowercase())
    } else {
        None
    }
}

pub fn validate_cosmetic_asset_url(
    raw: &str,
    approved_cdn_hosts: Option<&[String]>,
) -> Option<String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() || trimmed.len() > 2048 || trimmed.chars().any(char::is_control) {
        return None;
    }
    if trimmed.contains("..") {
        return None;
    }
    let url = Url::parse(trimmed).ok()?;
    let host = url.host_str()?.to_ascii_lowercase();
    let is_loopback_test = cfg!(test) && (host == "127.0.0.1" || host == "localhost");
    if url.scheme() != "https" && !is_loopback_test {
        return None;
    }
    if !url.username().is_empty() || url.password().is_some() {
        return None;
    }
    let extra_approved = approved_cdn_hosts
        .map(|hosts| hosts.iter().any(|h| h.trim().eq_ignore_ascii_case(&host)))
        .unwrap_or(false);
    if !is_loopback_test && !is_trusted_maple_host(&host) && !extra_approved {
        return None;
    }
    Some(trimmed.to_string())
}

pub fn compute_sha256_hex(bytes: &[u8]) -> String {
    let digest = Sha256::digest(bytes);
    let mut out = String::with_capacity(64);
    for byte in digest {
        use std::fmt::Write;
        let _ = write!(&mut out, "{byte:02x}");
    }
    out
}

pub fn verify_cosmetic_asset_sha256(
    bytes: &[u8],
    expected_sha256: &str,
) -> Result<String, MapleApiError> {
    let expected = normalize_sha256_hex(expected_sha256).ok_or_else(|| {
        MapleApiError::new(
            MapleApiErrorKind::ValidationFailed,
            None,
            "Invalid cosmetic SHA-256 checksum descriptor.",
        )
    })?;
    let actual = compute_sha256_hex(bytes);
    if actual != expected {
        return Err(MapleApiError::new(
            MapleApiErrorKind::ValidationFailed,
            None,
            "Cosmetic asset checksum mismatch; rejecting potentially tampered asset.",
        ));
    }
    Ok(actual)
}

pub fn is_allowed_cape_frame_size(width: u32, height: u32) -> bool {
    matches!((width, height), (64, 32) | (128, 64) | (256, 128))
}

/// Frame sizes the website accepts for capes: 2:1, the bare 22:17 cape, or a square,
/// at any resolution up to 1024 pixels wide.
pub fn is_known_cape_frame(width: u32, height: u32) -> bool {
    (22..=1024).contains(&width)
        && (17..=1024).contains(&height)
        && (width == height * 2 || width * 17 == height * 22 || width == height)
}

fn is_gif_url(raw: &str) -> bool {
    let lower = raw.trim().to_ascii_lowercase();
    if lower.starts_with("data:image/gif") {
        return true;
    }
    let path = lower
        .split('?')
        .next()
        .unwrap_or(&lower)
        .split('#')
        .next()
        .unwrap_or(&lower);
    path.ends_with(".gif")
}

fn contains_apng_actl(bytes: &[u8]) -> bool {
    let mut offset = 8usize;
    while offset.saturating_add(8) <= bytes.len() {
        let len = u32::from_be_bytes([
            bytes[offset],
            bytes[offset + 1],
            bytes[offset + 2],
            bytes[offset + 3],
        ]) as usize;
        let chunk_type = &bytes[offset + 4..offset + 8];
        if chunk_type == b"acTL" {
            return true;
        }
        if chunk_type == b"IDAT" || chunk_type == b"IEND" {
            return false;
        }
        let next = match offset.checked_add(12).and_then(|v| v.checked_add(len)) {
            Some(v) if v > offset && v <= bytes.len() => v,
            _ => return false,
        };
        offset = next;
    }
    false
}

/// Validates PNG signature, IHDR metadata, container safety (rejecting GIF/WebP/APNG),
/// and exact frame/sprite-sheet geometry for static and animated Maple capes.
pub fn validate_cape_png_bytes(
    bytes: &[u8],
    animation: Option<&CapeAnimationSpec>,
) -> Result<(u32, u32), MapleApiError> {
    let fail =
        |msg: &str| MapleApiError::new(MapleApiErrorKind::ValidationFailed, None, msg.to_string());
    if bytes.is_empty() {
        return Err(fail("Cape PNG file is empty."));
    }
    if (bytes.len() as u64) > MAX_COSMETIC_ASSET_BYTES {
        return Err(fail("Cape PNG exceeds the 8 MiB size limit."));
    }
    if bytes.len() >= 6 && (&bytes[..6] == b"GIF87a" || &bytes[..6] == b"GIF89a") {
        return Err(fail(
            "GIF files are not supported. Upload a static PNG or PNG sprite sheet.",
        ));
    }
    if bytes.len() >= 12 && &bytes[..4] == b"RIFF" && &bytes[8..12] == b"WEBP" {
        return Err(fail(
            "WebP files are not supported. Upload a static PNG or PNG sprite sheet.",
        ));
    }
    const PNG_SIG: [u8; 8] = [0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A];
    if bytes.len() < 29 || bytes[..8] != PNG_SIG {
        return Err(fail("Invalid PNG signature."));
    }
    let ihdr_len = u32::from_be_bytes([bytes[8], bytes[9], bytes[10], bytes[11]]);
    if &bytes[12..16] != b"IHDR" || ihdr_len != 13 {
        return Err(fail("Malformed PNG IHDR chunk."));
    }
    let width = u32::from_be_bytes([bytes[16], bytes[17], bytes[18], bytes[19]]);
    let height = u32::from_be_bytes([bytes[20], bytes[21], bytes[22], bytes[23]]);
    let bit_depth = bytes[24];
    let color_type = bytes[25];
    if width < 1 || height < 1 || width > MAX_CAPE_DIMENSION || height > MAX_CAPE_DIMENSION {
        return Err(fail("PNG dimensions exceed the 8192px safety limit."));
    }
    if (width as u64) * (height as u64) > MAX_CAPE_PIXELS {
        return Err(fail("PNG pixel count exceeds the 8 MP safety limit."));
    }
    if !matches!(bit_depth, 1 | 2 | 4 | 8 | 16) || !matches!(color_type, 0 | 2 | 3 | 4 | 6) {
        return Err(fail("Unsupported PNG bit depth or color format."));
    }
    if contains_apng_actl(bytes) {
        return Err(fail(
            "APNG files are not supported. Use a PNG sprite sheet with frame metadata.",
        ));
    }

    let is_sprite = animation
        .map(|a| {
            a.format
                .as_deref()
                .map(|f| f.eq_ignore_ascii_case("sprite_sheet"))
                .unwrap_or(false)
                || a.animated.unwrap_or(false)
                || a.frame_count.unwrap_or(0) > 1
        })
        .unwrap_or(false);

    if !is_sprite {
        if !is_allowed_cape_frame_size(width, height) {
            return Err(fail("Static cape PNG must be 64x32, 128x64, or 256x128."));
        }
        return Ok((width, height));
    }

    let spec = animation.unwrap();
    let layout = spec
        .layout
        .as_deref()
        .unwrap_or("vertical")
        .trim()
        .to_ascii_lowercase();
    let frame_w = spec
        .frame_width
        .unwrap_or(if layout == "vertical" { width } else { 0 });
    let frame_h = spec
        .frame_height
        .unwrap_or(if layout == "horizontal" { height } else { 0 });
    if !is_allowed_cape_frame_size(frame_w, frame_h) {
        return Err(fail(
            "Sprite sheet frame dimensions must be 64x32, 128x64, or 256x128.",
        ));
    }
    let frame_count = spec.frame_count.unwrap_or(0);
    if !(1..=MAX_CAPE_FRAMES).contains(&frame_count) {
        return Err(fail("Sprite sheet frameCount must be between 1 and 128."));
    }
    match layout.as_str() {
        "horizontal" => {
            if height != frame_h || width != frame_w.saturating_mul(frame_count) {
                return Err(fail(
                    "Horizontal sprite sheet dimensions do not match frameWidth * frameCount x frameHeight.",
                ));
            }
        }
        "grid" => {
            let cols = spec.columns.unwrap_or(0);
            let rows = spec.rows.unwrap_or(0);
            if cols < 1 || rows < 1 || cols.saturating_mul(rows) < frame_count {
                return Err(fail(
                    "Grid sprite sheet columns * rows must cover frameCount.",
                ));
            }
            if width != frame_w.saturating_mul(cols) || height != frame_h.saturating_mul(rows) {
                return Err(fail(
                    "Grid sprite sheet dimensions do not match frameWidth * columns x frameHeight * rows.",
                ));
            }
        }
        _ => {
            if width != frame_w || height != frame_h.saturating_mul(frame_count) {
                return Err(fail(
                    "Vertical sprite sheet dimensions do not match frameWidth x frameHeight * frameCount.",
                ));
            }
        }
    }
    Ok((width, height))
}

fn normalize_cape_animation(raw: Option<CapeAnimationSpec>) -> Option<CapeAnimationSpec> {
    let spec = raw?;
    let is_sprite = spec
        .format
        .as_deref()
        .map(|f| f.trim().eq_ignore_ascii_case("sprite_sheet"))
        .unwrap_or(false)
        || spec.animated.unwrap_or(false)
        || spec.frame_count.unwrap_or(0) > 1;
    if !is_sprite {
        return None;
    }
    let layout = match spec
        .layout
        .as_deref()
        .unwrap_or("vertical")
        .trim()
        .to_ascii_lowercase()
        .as_str()
    {
        "horizontal" => "horizontal",
        "grid" => "grid",
        _ => "vertical",
    };
    let frame_count = spec.frame_count.unwrap_or(0);
    if !(1..=MAX_CAPE_FRAMES).contains(&frame_count) {
        return None;
    }
    let (frame_width, frame_height) = match (spec.frame_width, spec.frame_height) {
        (Some(w), Some(h)) if is_known_cape_frame(w, h) => (Some(w), Some(h)),
        (None, None) => (None, None),
        _ => return None,
    };
    let (columns, rows) = if layout == "grid" {
        let c = spec.columns.unwrap_or(0);
        let r = spec.rows.unwrap_or(0);
        if c < 1 || r < 1 || c.saturating_mul(r) < frame_count {
            return None;
        }
        (Some(c), Some(r))
    } else if layout == "horizontal" {
        (Some(frame_count), Some(1))
    } else {
        (Some(1), Some(frame_count))
    };
    let fps = spec
        .fps
        .filter(|v| v.is_finite() && *v > 0.0)
        .or_else(|| {
            spec.frame_time_ms
                .filter(|v| v.is_finite() && *v > 0.0)
                .map(|ms| 1000.0 / ms)
        })
        .map(|v| v.round().clamp(1.0, 60.0))
        .unwrap_or(10.0);
    let playback_order = match spec
        .playback_order
        .as_deref()
        .unwrap_or("forward")
        .trim()
        .to_ascii_lowercase()
        .as_str()
    {
        "reverse" => "reverse",
        "ping_pong" | "ping-pong" | "pingpong" => "ping_pong",
        _ => "forward",
    };
    let frames = match spec.frames {
        Some(list) if !list.is_empty() => {
            if list.len() > MAX_CAPE_SEQUENCE_LENGTH || list.iter().any(|&idx| idx >= frame_count) {
                return None;
            }
            Some(list)
        }
        _ => None,
    };
    let frame_delays_ms = spec.frame_delays_ms.filter(|delays| {
        delays.len() == frame_count as usize && delays.iter().all(|d| d.is_finite() && *d > 0.0)
    });
    let animated = frame_count > 1 || frames.as_ref().map(|v| v.len() > 1).unwrap_or(false);
    Some(CapeAnimationSpec {
        format: Some("sprite_sheet".to_string()),
        layout: Some(layout.to_string()),
        frame_width,
        frame_height,
        frame_count: Some(frame_count),
        columns,
        rows,
        fps: Some(fps),
        frame_time_ms: None,
        frame_delays_ms,
        playback_order: Some(playback_order.to_string()),
        frames,
        loop_anim: Some(spec.loop_anim.unwrap_or(true)),
        animated: Some(animated),
    })
}

fn normalize_cosmetic_item(mut c: MapleCosmeticItem) -> MapleCosmeticItem {
    if c.id.trim().is_empty() {
        if let Some(ref cid) = c.cosmetic_id {
            c.id = cid.clone();
        }
    }
    if c.name.trim().is_empty() {
        if let Some(ref cname) = c.cosmetic_name {
            c.name = cname.clone();
        }
    }
    c.model_format = c
        .model_format
        .as_deref()
        .map(str::trim)
        .filter(|s| {
            s.eq_ignore_ascii_case("bbmodel")
                || s.eq_ignore_ascii_case("png")
                || s.eq_ignore_ascii_case("cape")
                || s.eq_ignore_ascii_case("sprite_sheet")
        })
        .map(|s| s.to_ascii_lowercase());
    c.asset_version = c
        .asset_version
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_string);

    let had_raw_model_sha = c
        .model_sha256
        .as_deref()
        .map(|s| !s.trim().is_empty())
        .unwrap_or(false);
    c.model_sha256 = c.model_sha256.as_deref().and_then(normalize_sha256_hex);
    c.model_url = if had_raw_model_sha && c.model_sha256.is_none() {
        None
    } else {
        c.model_url
            .as_deref()
            .and_then(|u| validate_cosmetic_asset_url(u, None))
    };

    let had_raw_texture_sha = c
        .texture_sha256
        .as_deref()
        .map(|s| !s.trim().is_empty())
        .unwrap_or(false);
    c.texture_sha256 = c.texture_sha256.as_deref().and_then(normalize_sha256_hex);
    let sheet = c
        .animation_sprite_url
        .take()
        .filter(|u| !is_gif_url(u))
        .and_then(|u| validate_cosmetic_asset_url(&u, None));
    let sheet_sha256 = c
        .animation_sprite_sha256
        .take()
        .as_deref()
        .and_then(normalize_sha256_hex);
    c.texture_url = if had_raw_texture_sha && c.texture_sha256.is_none() {
        None
    } else {
        c.texture_url
            .as_deref()
            .filter(|u| !is_gif_url(u))
            .and_then(|u| validate_cosmetic_asset_url(u, None))
    };

    let described = c.animation_metadata.take();
    if let (Some(url), Some(sha), true) = (sheet, sheet_sha256, described.is_some()) {
        c.texture_url = Some(url);
        c.texture_sha256 = Some(sha);
    }
    for url in [&mut c.thumbnail_url, &mut c.preview_url] {
        *url = url
            .as_deref()
            .and_then(|u| validate_cosmetic_asset_url(u, None));
    }

    let raw_anim = c.animation.take().or(described).or_else(|| {
        c.metadata
            .as_ref()
            .and_then(|m| m.get("animation"))
            .and_then(|v| serde_json::from_value::<CapeAnimationSpec>(v.clone()).ok())
    });
    c.animation = normalize_cape_animation(raw_anim);
    c
}

fn normalize_cosmetic_items(items: Vec<MapleCosmeticItem>) -> Vec<MapleCosmeticItem> {
    items.into_iter().map(normalize_cosmetic_item).collect()
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct MapleShardTransaction {
    pub id: String,
    pub amount: i64,
    pub reason: String,
    #[serde(alias = "createdAtIso", default)]
    pub created_at: String,
    #[serde(default)]
    pub entry_type: Option<String>,
    #[serde(default)]
    pub balance_after: Option<i64>,
    #[serde(default)]
    pub reference_id: Option<String>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Default)]
#[serde(rename_all = "camelCase")]
pub struct MapleSyncedSettings {
    pub reduce_motion: Option<bool>,
    pub performance_pack_choice: Option<String>,
    #[serde(default)]
    pub language: Option<String>,
    #[serde(alias = "updatedAtIso", default)]
    pub updated_at: Option<String>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Default)]
#[serde(rename_all = "camelCase")]
pub struct OptionalMapleAccount {
    pub linked: bool,
    pub user_id: Option<String>,
    pub handle: Option<String>,
    #[serde(default)]
    pub maple_account_completed: bool,
    #[serde(default)]
    pub discord_linked: bool,
    pub discord_username: Option<String>,
    #[serde(default)]
    pub pending_legacy_claims_count: u64,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct MapleClientSessionInfo {
    pub id: String,
    pub family_id: String,
    pub token_scope: String,
    pub device_label: String,
    pub created_at_iso: String,
    pub last_seen_at_iso: String,
    pub access_expires_at_iso: String,
    pub refresh_expires_at_iso: String,
    #[serde(default)]
    pub current: bool,
}

/// Authorized role, partner, or subscription badge normalized from backend authority.
#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct MapleBadgeInfo {
    pub id: String,
    pub label: String,
    pub category: String,
    pub color: String,
    #[serde(default)]
    pub color_hex: String,
    #[serde(default)]
    pub color_token: String,
    #[serde(default)]
    pub icon_key: String,
    #[serde(default = "default_badge_priority")]
    pub priority: u32,
    #[serde(default)]
    pub source: Option<String>,
    #[serde(default = "default_true")]
    pub equipped: bool,
    #[serde(default)]
    pub expires_at_iso: Option<String>,
}

fn default_badge_priority() -> u32 {
    100
}

fn default_true() -> bool {
    true
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct MapleAccountSnapshot {
    pub signed_in: bool,
    pub website_url: String,
    pub account_id: Option<String>,
    pub username: Option<String>,
    pub minecraft_uuid: Option<String>,
    #[serde(default)]
    pub skin_url: Option<String>,
    #[serde(default)]
    pub skin_variant: Option<String>,
    pub minecraft_verified: bool,
    pub verified_badge: bool,
    pub role: Option<String>,
    #[serde(default)]
    pub badges: Vec<String>,
    #[serde(default)]
    pub badge_details: Vec<MapleBadgeInfo>,
    pub discord: MapleDiscordLink,
    pub entitlement: MapleEntitlement,
    #[serde(default)]
    pub maple_plus_plan_id: Option<String>,
    #[serde(default)]
    pub maple_plus_expires_at_iso: Option<String>,
    #[serde(default)]
    pub beta_access: bool,
    pub shards_balance: i64,
    #[serde(default)]
    pub pending_shards_balance: i64,
    pub cosmetics: Vec<MapleCosmeticItem>,
    pub synced_settings: Option<MapleSyncedSettings>,
    #[serde(default)]
    pub optional_maple_account: Option<OptionalMapleAccount>,
    pub synced_at: Option<String>,
    pub message: Option<String>,
}

impl Default for MapleAccountSnapshot {
    fn default() -> Self {
        Self {
            signed_in: false,
            website_url: DEFAULT_WEBSITE_URL.to_string(),
            account_id: None,
            username: None,
            minecraft_uuid: None,
            skin_url: None,
            skin_variant: None,
            minecraft_verified: false,
            verified_badge: false,
            role: None,
            badges: Vec::new(),
            badge_details: Vec::new(),
            discord: MapleDiscordLink::default(),
            entitlement: MapleEntitlement::default(),
            maple_plus_plan_id: None,
            maple_plus_expires_at_iso: None,
            beta_access: false,
            shards_balance: 0,
            pending_shards_balance: 0,
            cosmetics: Vec::new(),
            synced_settings: None,
            optional_maple_account: None,
            synced_at: None,
            message: None,
        }
    }
}

/// Wire badge item matching `PlayerBadge` from `tekaitu/Maple-Website` OR legacy string badge ID.
#[derive(Deserialize, Debug, Clone)]
#[serde(untagged)]
enum WireBadge {
    String(String),
    Object {
        id: String,
        #[serde(default)]
        name: Option<String>,
        #[serde(default)]
        label: Option<String>,
        #[serde(default)]
        category: Option<String>,
        #[serde(rename = "colorHex", default)]
        color_hex: Option<String>,
        #[serde(rename = "colorToken", default)]
        color_token: Option<String>,
        #[serde(rename = "iconKey", default)]
        icon_key: Option<String>,
        #[serde(default)]
        priority: Option<u32>,
        #[serde(default)]
        source: Option<String>,
        #[serde(default = "default_true")]
        equipped: bool,
        #[serde(rename = "expiresAtIso", default)]
        expires_at_iso: Option<String>,
    },
}

#[derive(Deserialize, Debug, Clone, Default)]
#[serde(rename_all = "camelCase")]
struct WireLauncherSnapshot {
    #[serde(default)]
    signed_in: bool,
    #[serde(default)]
    website_url: Option<String>,
    #[serde(alias = "userId", default)]
    account_id: Option<String>,
    #[serde(default)]
    username: Option<String>,
    #[serde(default)]
    minecraft_username: Option<String>,
    #[serde(default)]
    minecraft_uuid: Option<String>,
    #[serde(default)]
    skin_url: Option<String>,
    #[serde(default)]
    skin_variant: Option<String>,
    #[serde(default)]
    minecraft_verified: Option<bool>,
    #[serde(default)]
    verified_badge: Option<bool>,
    #[serde(default)]
    role: Option<String>,
    #[serde(default)]
    badges: Vec<WireBadge>,
    #[serde(default)]
    discord: Option<MapleDiscordLink>,
    #[serde(default)]
    entitlement: Option<MapleEntitlement>,
    #[serde(default)]
    maple_plus: Option<bool>,
    #[serde(default)]
    maple_plus_plan_id: Option<String>,
    #[serde(default)]
    maple_plus_expires_at_iso: Option<String>,
    #[serde(default)]
    beta_access: bool,
    #[serde(default)]
    shards_balance: i64,
    #[serde(default)]
    pending_shards_balance: i64,
    #[serde(default)]
    cosmetics: Vec<MapleCosmeticItem>,
    #[serde(default)]
    synced_settings: Option<MapleSyncedSettings>,
    #[serde(default)]
    optional_maple_account: Option<OptionalMapleAccount>,
    #[serde(alias = "syncedAtIso", default)]
    synced_at: Option<String>,
    #[serde(default)]
    message: Option<String>,
}

impl WireLauncherSnapshot {
    fn into_snapshot(self, now_secs: u64) -> MapleAccountSnapshot {
        let entitlement_from_top = self.maple_plus.map(|active| MapleEntitlement {
            maple_plus: active,
            tier: if active {
                "maple_plus".to_string()
            } else {
                "free".to_string()
            },
            plan_id: self.maple_plus_plan_id.clone(),
            expires_at: self.maple_plus_expires_at_iso.clone(),
            badge: if active {
                "maple_plus".to_string()
            } else {
                "none".to_string()
            },
        });

        let mut entitlement = self
            .entitlement
            .or(entitlement_from_top)
            .unwrap_or_default();
        if entitlement.plan_id.is_none() {
            entitlement.plan_id = self.maple_plus_plan_id.clone();
        }
        if entitlement.expires_at.is_none() {
            entitlement.expires_at = self.maple_plus_expires_at_iso.clone();
        }

        let mut badge_ids: Vec<String> = Vec::new();
        let mut badge_details: Vec<MapleBadgeInfo> = Vec::new();
        let mut seen = HashSet::new();

        // Parse rich badge objects or raw badge IDs against backend authority + allowlist.
        for item in self.badges {
            if let Some(info) = normalize_wire_badge(item, now_secs) {
                if seen.insert(info.id.clone()) {
                    badge_ids.push(info.id.clone());
                    badge_details.push(info);
                }
            }
        }
        if let Some(ref r) = self.role {
            if let Some(info) = canonical_badge_entry(r) {
                if seen.insert(info.id.clone()) {
                    badge_ids.push(info.id.clone());
                    badge_details.push(info);
                }
            }
        }
        badge_details.sort_by(|a, b| {
            a.priority
                .cmp(&b.priority)
                .then_with(|| a.label.cmp(&b.label))
        });
        badge_ids = badge_details.iter().map(|b| b.id.clone()).collect();

        let mc_verified = self
            .minecraft_verified
            .unwrap_or(self.minecraft_uuid.is_some());
        let verified_badge = self.verified_badge.unwrap_or(mc_verified);

        let cosmetics = normalize_cosmetic_items(self.cosmetics);

        let discord = self.discord.unwrap_or_else(|| {
            if let Some(ref opt) = self.optional_maple_account {
                MapleDiscordLink {
                    linked: opt.discord_linked,
                    discord_id: None,
                    username: opt.discord_username.clone(),
                    linked_at: None,
                }
            } else {
                MapleDiscordLink::default()
            }
        });

        let account_id = self.account_id.or_else(|| {
            self.optional_maple_account
                .as_ref()
                .and_then(|o| o.user_id.clone())
        });

        MapleAccountSnapshot {
            signed_in: self.signed_in,
            website_url: self
                .website_url
                .unwrap_or_else(|| DEFAULT_WEBSITE_URL.to_string()),
            account_id,
            username: self.username.or(self.minecraft_username),
            minecraft_uuid: self.minecraft_uuid,
            skin_url: self.skin_url,
            skin_variant: self.skin_variant,
            minecraft_verified: mc_verified,
            verified_badge,
            role: self.role,
            badges: badge_ids,
            badge_details,
            discord,
            entitlement: entitlement.clone(),
            maple_plus_plan_id: self.maple_plus_plan_id.or(entitlement.plan_id),
            maple_plus_expires_at_iso: self.maple_plus_expires_at_iso.or(entitlement.expires_at),
            beta_access: self.beta_access,
            shards_balance: self.shards_balance,
            pending_shards_balance: self.pending_shards_balance,
            cosmetics,
            synced_settings: self.synced_settings,
            optional_maple_account: self.optional_maple_account,
            synced_at: self.synced_at,
            message: self.message,
        }
    }
}

/// Live in-memory Maple session (secrets never cross to the UI or Fabric Mod).
#[derive(Clone)]
pub struct MapleSession {
    pub access_token: String,
    pub refresh_token: Option<String>,
    pub mod_token: Option<String>,
    pub mod_token_expires_at_epoch: Option<u64>,
    pub expires_at_epoch: Option<u64>,
    pub refresh_expires_at_epoch: Option<u64>,
    pub snapshot: MapleAccountSnapshot,
}

impl MapleSession {
    pub fn is_access_expired_at(&self, now_secs: u64) -> bool {
        match self.expires_at_epoch {
            Some(exp) => now_secs.saturating_add(ACCESS_EXPIRY_LEEWAY_SECS) >= exp,
            None => false,
        }
    }

    pub fn is_mod_token_valid_at(&self, now_secs: u64) -> bool {
        match (&self.mod_token, self.mod_token_expires_at_epoch) {
            (Some(tok), Some(exp)) if !tok.is_empty() => {
                now_secs.saturating_add(MOD_EXPIRY_LEEWAY_SECS) < exp
            }
            _ => false,
        }
    }
}

impl std::fmt::Debug for MapleSession {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("MapleSession")
            .field("access_token", &"<hidden>")
            .field("refresh_token", &"<hidden>")
            .field("mod_token", &"<hidden>")
            .field("expires_at_epoch", &self.expires_at_epoch)
            .field("refresh_expires_at_epoch", &self.refresh_expires_at_epoch)
            .field(
                "mod_token_expires_at_epoch",
                &self.mod_token_expires_at_epoch,
            )
            .field("snapshot", &self.snapshot)
            .finish()
    }
}

#[derive(Clone, Debug)]
pub struct PendingPkceState {
    pub code_verifier: String,
    pub redirect_uri: String,
    pub state: String,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct ModBootstrapPayload {
    pub minecraft_uuid: String,
    #[serde(default)]
    pub username: Option<String>,
    #[serde(default)]
    pub maple_verified: bool,
    #[serde(default)]
    pub token_scope: Option<String>,
    #[serde(default)]
    pub scopes: Vec<String>,
    pub maple_plus: bool,
    #[serde(default)]
    pub maple_plus_expires_at: Option<String>,
    #[serde(default)]
    pub badge: Option<String>,
    #[serde(default)]
    pub role: Option<String>,
    #[serde(default)]
    pub badges: Vec<MapleBadgeInfo>,
    #[serde(default)]
    pub equipped_cosmetics: Vec<MapleCosmeticItem>,
    #[serde(default)]
    pub features: HashMap<String, bool>,
    #[serde(default)]
    pub language: Option<String>,
    #[serde(default)]
    pub synced_at_iso: Option<String>,
}

#[derive(Debug, Clone, PartialEq)]
pub struct CachedModBootstrap {
    pub payload: ModBootstrapPayload,
    pub etag: Option<String>,
}

#[derive(Debug, Clone, PartialEq)]
pub enum ModBootstrapFetchOutcome {
    Updated {
        payload: ModBootstrapPayload,
        etag: Option<String>,
    },
    NotModified(CachedModBootstrap),
}

#[derive(Default)]
pub struct MapleAuthState {
    pub session: Mutex<Option<MapleSession>>,
    pub last_message: Mutex<Option<String>>,
    pub refresh_lock: Mutex<()>,
    pub mod_token_lock: Mutex<()>,
    pub mod_token_backoff_until: Mutex<Option<Instant>>,
    pub mod_bootstrap_cache: Mutex<Option<CachedModBootstrap>>,
    pub last_known_sessions: Mutex<Vec<MapleClientSessionInfo>>,
    pub pending_pkce: Mutex<Option<PendingPkceState>>,
    pub pkce_cancel: Mutex<Option<Arc<AtomicBool>>>,
}

impl MapleAuthState {
    pub fn snapshot(&self) -> MapleAccountSnapshot {
        if let Ok(guard) = self.session.lock() {
            if let Some(session) = guard.as_ref() {
                return session.snapshot.clone();
            }
        }
        let mut out = MapleAccountSnapshot::default();
        if let Ok(msg) = self.last_message.lock() {
            out.message = msg.clone();
        }
        out
    }

    pub fn access_token(&self) -> Option<String> {
        self.session
            .lock()
            .ok()?
            .as_ref()
            .map(|s| s.access_token.clone())
    }

    pub fn set_session(&self, session: MapleSession) {
        if let Ok(mut msg) = self.last_message.lock() {
            *msg = session.snapshot.message.clone();
        }
        if let Ok(mut guard) = self.session.lock() {
            *guard = Some(session);
        }
        crate::playtime_sync::wake();
        if let Ok(mut backoff) = self.mod_token_backoff_until.lock() {
            *backoff = None;
        }
    }

    pub fn update_snapshot(&self, snapshot: MapleAccountSnapshot) {
        if let Ok(mut msg) = self.last_message.lock() {
            *msg = snapshot.message.clone();
        }
        if let Ok(mut guard) = self.session.lock() {
            if let Some(ref mut session) = *guard {
                session.snapshot = snapshot;
            }
        }
    }

    pub fn set_mod_token(&self, token: String, expires_at_epoch: Option<u64>) {
        if let Ok(mut guard) = self.session.lock() {
            if let Some(ref mut session) = *guard {
                session.mod_token = Some(token);
                session.mod_token_expires_at_epoch = expires_at_epoch;
            }
        }
        if let Ok(mut backoff) = self.mod_token_backoff_until.lock() {
            *backoff = None;
        }
    }

    pub fn clear_mod_token(&self) {
        if let Ok(mut guard) = self.session.lock() {
            if let Some(ref mut session) = *guard {
                session.mod_token = None;
                session.mod_token_expires_at_epoch = None;
            }
        }
        if let Ok(mut cache) = self.mod_bootstrap_cache.lock() {
            *cache = None;
        }
    }

    pub fn record_known_sessions(&self, sessions: &[MapleClientSessionInfo]) {
        if let Ok(mut guard) = self.last_known_sessions.lock() {
            *guard = sessions.to_vec();
        }
    }

    pub fn cached_session_info(&self, session_id: &str) -> Option<MapleClientSessionInfo> {
        self.last_known_sessions
            .lock()
            .ok()
            .and_then(|list| list.iter().find(|s| s.id == session_id).cloned())
    }

    pub fn cached_mod_bootstrap(&self) -> Option<CachedModBootstrap> {
        self.mod_bootstrap_cache.lock().ok().and_then(|g| g.clone())
    }

    pub fn set_cached_mod_bootstrap(&self, cached: CachedModBootstrap) {
        if let Ok(mut guard) = self.mod_bootstrap_cache.lock() {
            *guard = Some(cached);
        }
    }

    pub fn clear(&self, message: Option<String>) {
        if let Ok(mut guard) = self.session.lock() {
            *guard = None;
        }
        if let Ok(mut backoff) = self.mod_token_backoff_until.lock() {
            *backoff = None;
        }
        if let Ok(mut cache) = self.mod_bootstrap_cache.lock() {
            *cache = None;
        }
        if let Ok(mut sessions) = self.last_known_sessions.lock() {
            sessions.clear();
        }
        if let Ok(mut pkce) = self.pending_pkce.lock() {
            *pkce = None;
        }
        if let Ok(mut msg) = self.last_message.lock() {
            *msg = message;
        }
    }
}

/// Minimal payload handed to the Fabric Mod via the local IPC bridge.
/// Contains zero account secrets, zero Microsoft tokens, zero refresh/launcher tokens.
#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct ModIdentityPayload {
    pub signed_in: bool,
    pub account_id: Option<String>,
    pub username: Option<String>,
    pub minecraft_uuid: Option<String>,
    pub verified_player: bool,
    pub maple_plus: bool,
    #[serde(default)]
    pub maple_plus_expires_at: Option<String>,
    pub badge: String,
    #[serde(default)]
    pub role: Option<String>,
    #[serde(default)]
    pub equipped_badge_id: Option<String>,
    #[serde(default)]
    pub equipped_badge: Option<MapleBadgeInfo>,
    #[serde(default)]
    pub badges: Vec<MapleBadgeInfo>,
    pub cosmetics: Vec<MapleCosmeticItem>,
    pub verified_uuids: Vec<String>,
    #[serde(default)]
    pub token_scope: Option<String>,
    #[serde(default)]
    pub scopes: Vec<String>,
    #[serde(default)]
    pub features: HashMap<String, bool>,
    #[serde(default)]
    pub language: Option<String>,
    #[serde(default)]
    pub synced_at_iso: Option<String>,
}

/// Public mod rendering metadata returned per verified player by `/api/v1/client/mod/players/lookup`.
#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct ModVerifiedPlayerInfo {
    pub minecraft_uuid: String,
    pub username: Option<String>,
    pub maple_verified: bool,
    pub maple_plus_active: bool,
    #[serde(default)]
    pub maple_plus_plan_id: Option<String>,
    #[serde(default)]
    pub role: Option<String>,
    #[serde(default)]
    pub equipped_badge_id: Option<String>,
    #[serde(default)]
    pub equipped_badge: Option<MapleBadgeInfo>,
    #[serde(default)]
    pub badges: Vec<MapleBadgeInfo>,
    #[serde(default)]
    pub equipped_cosmetics: Vec<MapleCosmeticItem>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Default)]
#[serde(rename_all = "camelCase")]
pub struct VerifiedPlayersLookupResult {
    pub verified_uuids: Vec<String>,
    /// Those who are in game with Maple now; `None` when the website did not say. Only they may get the Maple leaf.
    #[serde(default)]
    pub active_uuids: Option<Vec<String>>,
    #[serde(default)]
    pub players: HashMap<String, ModVerifiedPlayerInfo>,
}

pub fn now_unix_secs() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

/// Parses an RFC3339 / ISO-8601 UTC or fixed-offset timestamp into Unix epoch seconds.
pub fn parse_rfc3339_epoch_secs(raw: &str) -> Option<u64> {
    let trimmed = raw.trim();
    let (date_part, rest) = trimmed
        .split_once('T')
        .or_else(|| trimmed.split_once('t'))?;
    let mut date_segs = date_part.split('-');
    let year: i64 = date_segs.next()?.parse().ok()?;
    let month: u32 = date_segs.next()?.parse().ok()?;
    let day: u32 = date_segs.next()?.parse().ok()?;
    if date_segs.next().is_some()
        || !(1..=12).contains(&month)
        || !(1..=31).contains(&day)
        || year < 1970
    {
        return None;
    }

    let (time_and_frac, tz_offset_secs): (&str, i64) =
        if let Some(stripped) = rest.strip_suffix('Z').or_else(|| rest.strip_suffix('z')) {
            (stripped, 0)
        } else if let Some(idx) = rest.rfind(['+', '-']) {
            let (t, tz) = rest.split_at(idx);
            let sign: i64 = if tz.starts_with('-') { -1 } else { 1 };
            let tz_body = &tz[1..];
            let (hh_str, mm_str) = tz_body.split_once(':')?;
            let hh: i64 = hh_str.parse().ok()?;
            let mm: i64 = mm_str.parse().ok()?;
            if !(0..=23).contains(&hh) || !(0..=59).contains(&mm) {
                return None;
            }
            (t, sign * (hh * 3600 + mm * 60))
        } else {
            return None;
        };

    let time_part = time_and_frac.split('.').next().unwrap_or(time_and_frac);
    let mut time_segs = time_part.split(':');
    let hour: u32 = time_segs.next()?.parse().ok()?;
    let minute: u32 = time_segs.next()?.parse().ok()?;
    let second: u32 = time_segs.next()?.parse().ok()?;
    if time_segs.next().is_some() || hour > 23 || minute > 59 || second > 60 {
        return None;
    }

    // Howard Hinnant civil-from-epoch algorithm (days since 1970-01-01).
    let y = year - if month <= 2 { 1 } else { 0 };
    let era = if y >= 0 { y } else { y - 399 } / 400;
    let yoe = y - era * 400;
    let m = month as i64;
    let doy = (153 * (m + if m > 2 { -3 } else { 9 }) + 2) / 5 + day as i64 - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    let days = era * 146097 + doe - 719468;
    let local_secs = days * 86400 + (hour as i64) * 3600 + (minute as i64) * 60 + (second as i64);
    let utc_secs = local_secs - tz_offset_secs;
    if utc_secs < 0 {
        None
    } else {
        Some(utc_secs as u64)
    }
}

/// Fail-closed check for Maple+ entitlement activity including expiration date verification.
pub fn is_entitlement_active_at(entitlement: &MapleEntitlement, now_secs: u64) -> bool {
    if !entitlement.maple_plus {
        return false;
    }
    match entitlement
        .expires_at
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
    {
        Some(raw) => match parse_rfc3339_epoch_secs(raw) {
            Some(exp) => exp > now_secs,
            None => false,
        },
        None => true,
    }
}

fn canonical_badge_entry(raw: &str) -> Option<MapleBadgeInfo> {
    let norm = raw.trim().to_ascii_lowercase().replace([' ', '-'], "_");
    match norm.as_str() {
        "owner" => Some(MapleBadgeInfo {
            id: "owner".to_string(),
            label: "Owner".to_string(),
            category: "staff".to_string(),
            color: "red".to_string(),
            color_hex: "#EF4444".to_string(),
            color_token: "red".to_string(),
            icon_key: "crown".to_string(),
            priority: 10,
            source: Some("system_role".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "manager" => Some(MapleBadgeInfo {
            id: "manager".to_string(),
            label: "Manager".to_string(),
            category: "staff".to_string(),
            color: "red".to_string(),
            color_hex: "#EF4444".to_string(),
            color_token: "red".to_string(),
            icon_key: "shield-alert".to_string(),
            priority: 20,
            source: Some("system_role".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "admin" | "administrator" | "administration" => Some(MapleBadgeInfo {
            id: "admin".to_string(),
            label: "Admin".to_string(),
            category: "staff".to_string(),
            color: "red".to_string(),
            color_hex: "#EF4444".to_string(),
            color_token: "red".to_string(),
            icon_key: "shield".to_string(),
            priority: 30,
            source: Some("system_role".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "head" => Some(MapleBadgeInfo {
            id: "head".to_string(),
            label: "Head".to_string(),
            category: "role".to_string(),
            color: "yellow".to_string(),
            color_hex: "#E3DF74".to_string(),
            color_token: "yellow".to_string(),
            icon_key: "crown".to_string(),
            priority: 35,
            source: Some("system_role".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "developer" | "dev" => Some(MapleBadgeInfo {
            id: "developer".to_string(),
            label: "Developer".to_string(),
            category: "staff".to_string(),
            color: "blue".to_string(),
            color_hex: "#3B82F6".to_string(),
            color_token: "blue".to_string(),
            icon_key: "code".to_string(),
            priority: 40,
            source: Some("system_role".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "development" | "developement" => Some(MapleBadgeInfo {
            id: "development".to_string(),
            label: "Development".to_string(),
            category: "role".to_string(),
            color: "blue".to_string(),
            color_hex: "#617AEB".to_string(),
            color_token: "blue".to_string(),
            icon_key: "code".to_string(),
            priority: 42,
            source: Some("system_role".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "moderation" | "mod" => Some(MapleBadgeInfo {
            id: "moderation".to_string(),
            label: "Moderation".to_string(),
            category: "role".to_string(),
            color: "cyan".to_string(),
            color_hex: "#73E6CF".to_string(),
            color_token: "cyan".to_string(),
            icon_key: "shield".to_string(),
            priority: 45,
            source: Some("system_role".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "production" => Some(MapleBadgeInfo {
            id: "production".to_string(),
            label: "Production".to_string(),
            category: "role".to_string(),
            color: "green".to_string(),
            color_hex: "#5EF072".to_string(),
            color_token: "green".to_string(),
            icon_key: "leaf".to_string(),
            priority: 48,
            source: Some("system_role".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "maple_team" | "team" | "staff" | "moderator" => Some(MapleBadgeInfo {
            id: "maple_team".to_string(),
            label: "Maple Team".to_string(),
            category: "staff".to_string(),
            color: "green".to_string(),
            color_hex: "#22C55E".to_string(),
            color_token: "green".to_string(),
            icon_key: "leaf".to_string(),
            priority: 50,
            source: Some("system_role".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "creator_partner" | "creator" => Some(MapleBadgeInfo {
            id: "creator_partner".to_string(),
            label: "Creator Partner".to_string(),
            category: "partner".to_string(),
            color: "purple".to_string(),
            color_hex: "#A855F7".to_string(),
            color_token: "purple".to_string(),
            icon_key: "video".to_string(),
            priority: 60,
            source: Some("admin_grant".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "partner" => Some(MapleBadgeInfo {
            id: "partner".to_string(),
            label: "Partner".to_string(),
            category: "partner".to_string(),
            color: "purple".to_string(),
            color_hex: "#7A00B6".to_string(),
            color_token: "purple".to_string(),
            icon_key: "leaf".to_string(),
            priority: 65,
            source: Some("admin_grant".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "server_partner" => Some(MapleBadgeInfo {
            id: "server_partner".to_string(),
            label: "Server Partner".to_string(),
            category: "partner".to_string(),
            color: "partner".to_string(),
            color_hex: "#F59E0B".to_string(),
            color_token: "amber".to_string(),
            icon_key: "server".to_string(),
            priority: 70,
            source: Some("admin_grant".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "booster" => Some(MapleBadgeInfo {
            id: "booster".to_string(),
            label: "Booster".to_string(),
            category: "earned".to_string(),
            color: "pink".to_string(),
            color_hex: "#FF74DC".to_string(),
            color_token: "pink".to_string(),
            icon_key: "sparkles".to_string(),
            priority: 75,
            source: Some("discord_boost".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "maple_plus" | "maple+" => Some(MapleBadgeInfo {
            id: "maple_plus".to_string(),
            label: "Maple+".to_string(),
            category: "subscription".to_string(),
            color: "orange".to_string(),
            color_hex: "#E25303".to_string(),
            color_token: "orange".to_string(),
            icon_key: "sparkles".to_string(),
            priority: 80,
            source: Some("tebex".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        _ => None,
    }
}

fn normalize_wire_badge(wire: WireBadge, now_secs: u64) -> Option<MapleBadgeInfo> {
    match wire {
        WireBadge::String(s) => canonical_badge_entry(&s),
        WireBadge::Object {
            id,
            name,
            label,
            category,
            color_hex,
            color_token,
            icon_key,
            priority,
            source,
            equipped,
            expires_at_iso,
        } => {
            if !equipped {
                return None;
            }
            if let Some(ref exp) = expires_at_iso {
                let trimmed = exp.trim();
                if !trimmed.is_empty() {
                    match parse_rfc3339_epoch_secs(trimmed) {
                        Some(secs) if secs > now_secs => {}
                        _ => return None,
                    }
                }
            }
            if let Some(mut base) = canonical_badge_entry(&id) {
                if let Some(n) = name
                    .or(label)
                    .map(|s| s.trim().to_string())
                    .filter(|s| !s.is_empty())
                {
                    base.label = n;
                }
                if let Some(c) = color_hex
                    .map(|s| s.trim().to_string())
                    .filter(|s| !s.is_empty())
                {
                    base.color_hex = c;
                }
                if let Some(tok) = color_token
                    .map(|s| s.trim().to_string())
                    .filter(|s| !s.is_empty())
                {
                    base.color_token = tok;
                }
                if let Some(icon) = icon_key
                    .map(|s| s.trim().to_string())
                    .filter(|s| !s.is_empty())
                {
                    base.icon_key = icon;
                }
                if let Some(p) = priority {
                    base.priority = p;
                }
                if source.is_some() {
                    base.source = source;
                }
                base.expires_at_iso = expires_at_iso;
                return Some(base);
            }
            // Also preserve valid catalog badges (purchasable/earned) returned by the authoritative backend.
            let clean_id = id.trim().to_ascii_lowercase().replace([' ', '-'], "_");
            let clean_cat = category.unwrap_or_default().trim().to_ascii_lowercase();
            let allowed_cat = matches!(
                clean_cat.as_str(),
                "partner"
                    | "subscription"
                    | "purchasable"
                    | "earned"
                    | "badge"
                    | "event"
                    | "special"
                    | "creator"
                    | "community"
            );
            if clean_id.is_empty() || !allowed_cat {
                return None;
            }
            let display_name = name
                .or(label)
                .map(|s| s.trim().to_string())
                .filter(|s| !s.is_empty())
                .unwrap_or_else(|| clean_id.clone());
            let token = color_token.unwrap_or_else(|| "orange".to_string());
            let hex = color_hex.unwrap_or_else(|| "#E25303".to_string());
            Some(MapleBadgeInfo {
                id: clean_id,
                label: display_name,
                category: clean_cat,
                color: token.clone(),
                color_hex: hex,
                color_token: token,
                icon_key: icon_key.unwrap_or_else(|| "badge".to_string()),
                priority: priority.unwrap_or(100),
                source,
                equipped: true,
                expires_at_iso,
            })
        }
    }
}

/// Normalizes authorized role and partner badges using the closed allowlist.
/// Unknown strings or missing backend confirmation yield an empty list (fail-closed).
pub fn normalize_badges(role: Option<&str>, raw_badges: &[String]) -> Vec<MapleBadgeInfo> {
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    if let Some(r) = role {
        if let Some(info) = canonical_badge_entry(r) {
            if seen.insert(info.id.clone()) {
                out.push(info);
            }
        }
    }
    for raw in raw_badges {
        if let Some(info) = canonical_badge_entry(raw) {
            if seen.insert(info.id.clone()) {
                out.push(info);
            }
        }
    }
    out.sort_by(|a, b| {
        a.priority
            .cmp(&b.priority)
            .then_with(|| a.label.cmp(&b.label))
    });
    out
}

pub fn build_mod_payload(
    maple: Option<&MapleSession>,
    ms_profile: Option<&Profile>,
) -> ModIdentityPayload {
    build_mod_payload_at(maple, ms_profile, now_unix_secs())
}

pub fn build_mod_payload_at(
    maple: Option<&MapleSession>,
    ms_profile: Option<&Profile>,
    now_secs: u64,
) -> ModIdentityPayload {
    if let Some(session) = maple {
        let snap = &session.snapshot;
        let uuid = snap
            .minecraft_uuid
            .clone()
            .or_else(|| ms_profile.map(|p| p.id.clone()));
        let verified_player = snap.signed_in && snap.verified_badge && snap.minecraft_verified;
        let mut verified_uuids = Vec::new();
        if snap.signed_in && (snap.verified_badge || snap.minecraft_verified) {
            if let Some(ref u) = uuid {
                if !u.trim().is_empty() {
                    verified_uuids.push(u.trim().to_string());
                }
            }
        }
        let maple_plus = snap.signed_in && is_entitlement_active_at(&snap.entitlement, now_secs);
        let badges = if snap.signed_in {
            if !snap.badge_details.is_empty() {
                let mut filtered: Vec<MapleBadgeInfo> = snap
                    .badge_details
                    .iter()
                    .filter(|b| b.equipped && (b.id != "maple_plus" || maple_plus))
                    .cloned()
                    .collect();
                filtered.sort_by(|a, b| {
                    a.priority
                        .cmp(&b.priority)
                        .then_with(|| a.label.cmp(&b.label))
                });
                filtered
            } else {
                normalize_badges(snap.role.as_deref(), &snap.badges)
            }
        } else {
            Vec::new()
        };
        let normalized_role = snap
            .role
            .as_deref()
            .and_then(canonical_badge_entry)
            .map(|b| b.id)
            .or_else(|| {
                badges
                    .iter()
                    .find(|b| b.category == "staff" || b.category == "role")
                    .map(|b| b.id.clone())
            });
        let equipped_badge = if snap.signed_in {
            badges
                .iter()
                .find(|b| {
                    b.equipped
                        && Some(b.id.as_str()) != normalized_role.as_deref()
                        && !matches!(b.category.as_str(), "role" | "staff" | "subscription")
                })
                .cloned()
        } else {
            None
        };
        let equipped_badge_id = equipped_badge.as_ref().map(|b| b.id.clone());
        return ModIdentityPayload {
            signed_in: snap.signed_in,
            account_id: snap.account_id.clone(),
            username: snap
                .username
                .clone()
                .or_else(|| ms_profile.map(|p| p.name.clone())),
            minecraft_uuid: uuid,
            verified_player,
            maple_plus,
            maple_plus_expires_at: if maple_plus {
                snap.entitlement.expires_at.clone()
            } else {
                None
            },
            badge: if maple_plus && snap.entitlement.badge != "none" {
                snap.entitlement.badge.clone()
            } else if maple_plus {
                "maple_plus".to_string()
            } else {
                "none".to_string()
            },
            role: normalized_role,
            equipped_badge_id,
            equipped_badge,
            badges,
            cosmetics: if snap.signed_in {
                snap.cosmetics
                    .iter()
                    .filter(|c| c.equipped)
                    .cloned()
                    .collect()
            } else {
                Vec::new()
            },
            verified_uuids,
            token_scope: Some("mod:read".to_string()),
            scopes: vec!["mod:read".to_string()],
            features: HashMap::new(),
            language: snap
                .synced_settings
                .as_ref()
                .and_then(|s| s.language.clone()),
            synced_at_iso: snap.synced_at.clone(),
        };
    }

    ModIdentityPayload {
        signed_in: false,
        account_id: None,
        username: ms_profile.map(|p| p.name.clone()),
        minecraft_uuid: ms_profile.map(|p| p.id.clone()),
        verified_player: false,
        maple_plus: false,
        maple_plus_expires_at: None,
        badge: "none".to_string(),
        role: None,
        equipped_badge_id: None,
        equipped_badge: None,
        badges: Vec::new(),
        cosmetics: Vec::new(),
        verified_uuids: Vec::new(),
        token_scope: None,
        scopes: Vec::new(),
        features: HashMap::new(),
        language: None,
        synced_at_iso: None,
    }
}

pub fn api_base() -> String {
    if let Ok(runtime) = std::env::var("MAPLE_API_BASE") {
        let trimmed = runtime.trim().trim_end_matches('/');
        if !trimmed.is_empty() && validate_api_url(trimmed).is_ok() {
            return trimmed.to_string();
        }
    }
    option_env!("MAPLE_API_BASE")
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or(DEFAULT_API_BASE)
        .trim_end_matches('/')
        .to_string()
}

pub fn website_base_from_api(api_base_url: &str) -> String {
    Url::parse(api_base_url)
        .ok()
        .and_then(|u| {
            let host = u.host_str()?;
            let scheme = u.scheme();
            if let Some(port) = u.port() {
                Some(format!("{scheme}://{host}:{port}"))
            } else {
                Some(format!("{scheme}://{host}"))
            }
        })
        .unwrap_or_else(|| DEFAULT_WEBSITE_URL.to_string())
}

pub fn validate_api_url(raw: &str) -> Result<Url, MapleApiError> {
    let url = Url::parse(raw).map_err(|e| {
        MapleApiError::new(
            MapleApiErrorKind::ValidationFailed,
            None,
            format!("Invalid Maple backend URL: {e}"),
        )
    })?;
    let host = url
        .host_str()
        .map(|h| h.to_ascii_lowercase())
        .unwrap_or_default();
    let is_loopback_test = cfg!(test) && (host == "127.0.0.1" || host == "localhost");
    if url.scheme() != "https" && !is_loopback_test {
        return Err(MapleApiError::new(
            MapleApiErrorKind::ValidationFailed,
            None,
            "Maple account communication requires HTTPS.",
        ));
    }
    if !url.username().is_empty() || url.password().is_some() {
        return Err(MapleApiError::new(
            MapleApiErrorKind::ValidationFailed,
            None,
            "Maple backend URL must not embed credentials.",
        ));
    }
    if !is_loopback_test && !is_trusted_maple_host(&host) {
        return Err(MapleApiError::new(
            MapleApiErrorKind::ValidationFailed,
            None,
            format!("Refusing untrusted Maple backend host “{host}”."),
        ));
    }
    Ok(url)
}

pub(crate) fn shared_http_client() -> Result<&'static Client, MapleApiError> {
    let res = SHARED_HTTP_CLIENT.get_or_init(|| {
        Client::builder()
            .timeout(Duration::from_secs(15))
            .user_agent("MapleClient")
            .build()
            .map_err(|e| format!("Could not initialize Maple network client: {e}"))
    });
    res.as_ref()
        .map_err(|msg| MapleApiError::new(MapleApiErrorKind::NetworkUnavailable, None, msg.clone()))
}

pub(crate) fn classify_reqwest_error(prefix: &str, err: &reqwest::Error) -> MapleApiError {
    if err.is_timeout() {
        MapleApiError::new(
            MapleApiErrorKind::Timeout,
            None,
            format!("{prefix}: request timed out."),
        )
    } else {
        MapleApiError::new(
            MapleApiErrorKind::NetworkUnavailable,
            None,
            format!("{prefix}: {err}"),
        )
    }
}

pub(crate) fn classify_http_status(status: u16) -> MapleApiErrorKind {
    match status {
        401 => MapleApiErrorKind::Unauthorized,
        403 => MapleApiErrorKind::Forbidden,
        409 => MapleApiErrorKind::Conflict,
        429 => MapleApiErrorKind::RateLimited,
        400..=499 => MapleApiErrorKind::ValidationFailed,
        _ => MapleApiErrorKind::ServerError,
    }
}

pub(crate) fn parse_error_envelope(status: u16, body: &str) -> MapleApiError {
    let parsed = serde_json::from_str::<serde_json::Value>(body).ok();
    let code = parsed.as_ref().and_then(|v| {
        v.get("code")
            .and_then(|c| c.as_str())
            .or_else(|| {
                v.get("error")
                    .and_then(|e| e.get("code"))
                    .and_then(|c| c.as_str())
            })
            .map(str::to_string)
    });
    let server_msg = parsed.as_ref().and_then(|v| {
        v.get("error")
            .and_then(|e| {
                e.as_str().or_else(|| {
                    e.get("message")
                        .or_else(|| e.get("error"))
                        .and_then(|m| m.as_str())
                })
            })
            .or_else(|| v.get("message").and_then(|m| m.as_str()))
            .map(str::to_string)
    });
    let effective_status = parsed
        .as_ref()
        .and_then(|v| v.get("status").and_then(|s| s.as_u64()))
        .and_then(|s| u16::try_from(s).ok())
        .unwrap_or(status);
    let retry_after = parsed
        .as_ref()
        .and_then(|v| v.get("retryAfterSeconds").and_then(|r| r.as_u64()));
    MapleApiError::with_envelope(
        classify_http_status(status),
        Some(effective_status),
        code,
        retry_after,
        server_msg.unwrap_or_else(|| format!("Maple account service answered with HTTP {status}.")),
    )
}

pub(crate) fn read_json_response<T: for<'de> Deserialize<'de>>(
    response: reqwest::blocking::Response,
) -> Result<T, MapleApiError> {
    let status = response.status();
    let mut body = String::new();
    response
        .take(MAX_BODY)
        .read_to_string(&mut body)
        .map_err(|e| {
            MapleApiError::new(
                MapleApiErrorKind::InvalidResponse,
                Some(status.as_u16()),
                format!("Could not read Maple backend response: {e}"),
            )
        })?;
    if !status.is_success() {
        return Err(parse_error_envelope(status.as_u16(), &body));
    }
    serde_json::from_str(&body).map_err(|e| {
        MapleApiError::new(
            MapleApiErrorKind::InvalidResponse,
            Some(status.as_u16()),
            format!("Unexpected answer from Maple account service: {e}"),
        )
    })
}

pub(crate) fn send_get_with_retry<T: for<'de> Deserialize<'de>>(
    url: &Url,
    access_token: &str,
    error_prefix: &str,
) -> Result<T, MapleApiError> {
    get_json_with_retry(url, Some(access_token), error_prefix)
}

/// For what the website shows to everyone.
pub(crate) fn send_get_without_account<T: for<'de> Deserialize<'de>>(
    url: &Url,
    error_prefix: &str,
) -> Result<T, MapleApiError> {
    get_json_with_retry(url, None, error_prefix)
}

fn get_json_with_retry<T: for<'de> Deserialize<'de>>(
    url: &Url,
    access_token: Option<&str>,
    error_prefix: &str,
) -> Result<T, MapleApiError> {
    let client = shared_http_client()?;
    let max_attempts = 1 + GET_RETRY_DELAYS_MS.len();
    for attempt in 0..max_attempts {
        let mut request = client.get(url.clone());
        if let Some(token) = access_token {
            request = request.bearer_auth(token);
        }
        let res = request
            .send()
            .map_err(|e| classify_reqwest_error(error_prefix, &e));
        match res {
            Ok(resp) => match read_json_response::<T>(resp) {
                Ok(parsed) => return Ok(parsed),
                Err(err) if attempt + 1 < max_attempts && err.is_retryable_for_get() => {
                    std::thread::sleep(Duration::from_millis(GET_RETRY_DELAYS_MS[attempt]));
                }
                Err(err) => return Err(err),
            },
            Err(err) if attempt + 1 < max_attempts && err.is_retryable_for_get() => {
                std::thread::sleep(Duration::from_millis(GET_RETRY_DELAYS_MS[attempt]));
            }
            Err(err) => return Err(err),
        }
    }
    unreachable!("retry loop always returns on final attempt")
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct AuthExchangeResponse {
    access_token: String,
    refresh_token: Option<String>,
    mod_token: Option<String>,
    #[serde(default)]
    access_expires_at_iso: Option<String>,
    #[serde(default)]
    refresh_expires_at_iso: Option<String>,
    #[serde(default)]
    token_type: Option<String>,
    #[serde(alias = "expiresInSec", default)]
    expires_in: Option<u64>,
    #[serde(default)]
    expires_at: Option<String>,
    #[serde(default)]
    snapshot: Option<WireLauncherSnapshot>,
    #[serde(default)]
    account: Option<WireLauncherSnapshot>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct SnapshotEnvelope {
    #[serde(default)]
    snapshot: Option<WireLauncherSnapshot>,
    #[serde(default)]
    account: Option<WireLauncherSnapshot>,
    #[serde(flatten)]
    flat: Option<WireLauncherSnapshot>,
}

impl SnapshotEnvelope {
    fn into_snapshot(self, now_secs: u64) -> Result<MapleAccountSnapshot, MapleApiError> {
        let chosen = self
            .snapshot
            .or(self.account)
            .or(self.flat)
            .ok_or_else(|| {
                MapleApiError::new(
                    MapleApiErrorKind::InvalidResponse,
                    None,
                    "Maple backend omitted launcher account snapshot.",
                )
            })?;
        let mut out = chosen.into_snapshot(now_secs);
        out.signed_in = true;
        Ok(out)
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct CosmeticsListResponse {
    #[serde(default)]
    cosmetics: Vec<MapleCosmeticItem>,
    #[serde(default)]
    equipped_cosmetics: Vec<MapleCosmeticItem>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct CosmeticsCatalogWireResponse {
    #[serde(default)]
    catalog: Vec<MapleCosmeticItem>,
    #[serde(default)]
    owned_cosmetics: Vec<MapleCosmeticItem>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct CosmeticsEquipResponse {
    #[serde(default)]
    snapshot: Option<WireLauncherSnapshot>,
    #[serde(default)]
    account: Option<WireLauncherSnapshot>,
    #[serde(default)]
    cosmetics: Option<Vec<MapleCosmeticItem>>,
    #[serde(default)]
    equipped_cosmetics: Option<Vec<MapleCosmeticItem>>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct CosmeticsRefreshResponse {
    #[serde(default)]
    snapshot: Option<WireLauncherSnapshot>,
    #[serde(default)]
    account: Option<WireLauncherSnapshot>,
    #[serde(default)]
    owned_cosmetics: Option<Vec<MapleCosmeticItem>>,
    #[serde(default)]
    cosmetics: Option<Vec<MapleCosmeticItem>>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct SettingsEnvelopeResponse {
    settings: MapleSyncedSettings,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct TransactionsResponse {
    transactions: Vec<MapleShardTransaction>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct SessionsListResponse {
    sessions: Vec<MapleClientSessionInfo>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct DiscordLinkStartResponse {
    #[serde(default)]
    authorize_url: Option<String>,
    #[serde(default)]
    url: Option<String>,
}

#[derive(Deserialize, Debug, Clone)]
#[serde(rename_all = "camelCase")]
pub struct MintedModToken {
    pub access_token: String,
    #[serde(default)]
    pub access_expires_at_iso: Option<String>,
    #[serde(default)]
    pub token_type: Option<String>,
    #[serde(default)]
    pub scope: Option<String>,
    #[serde(default)]
    pub scopes: Option<Vec<String>>,
}

#[derive(Deserialize)]
#[serde(untagged)]
enum WireMaplePlusValue {
    Bool(bool),
    Object {
        active: bool,
        #[serde(default)]
        expires_at_iso: Option<String>,
    },
}

#[derive(Deserialize)]
#[serde(untagged)]
enum WireFeatureFlags {
    Map(HashMap<String, serde_json::Value>),
    List(Vec<String>),
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WireModBootstrapResponse {
    minecraft_uuid: String,
    #[serde(default)]
    username: Option<String>,
    #[serde(default)]
    maple_verified: bool,
    #[serde(default)]
    token_scope: Option<String>,
    #[serde(default)]
    scopes: Vec<String>,
    #[serde(default)]
    maple_plus: Option<WireMaplePlusValue>,
    #[serde(default)]
    maple_plus_expires_at: Option<String>,
    #[serde(default)]
    badge: Option<String>,
    #[serde(default)]
    role: Option<String>,
    #[serde(default)]
    badges: Vec<WireBadge>,
    #[serde(default)]
    equipped_cosmetics: Vec<MapleCosmeticItem>,
    #[serde(default)]
    features: Option<WireFeatureFlags>,
    #[serde(default)]
    language: Option<String>,
    #[serde(default)]
    synced_at_iso: Option<String>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WirePrimaryRoleRef {
    #[serde(default)]
    slug: Option<String>,
    #[serde(default)]
    id: Option<String>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WireVerifiedPlayerInfo {
    minecraft_uuid: String,
    #[serde(default)]
    username: Option<String>,
    #[serde(default = "default_true")]
    maple_verified: bool,
    #[serde(default)]
    maple_plus_active: bool,
    #[serde(default)]
    maple_plus_plan_id: Option<String>,
    #[serde(default)]
    role: Option<String>,
    #[serde(default)]
    rank: Option<String>,
    #[serde(default)]
    primary_role: Option<WirePrimaryRoleRef>,
    #[serde(default)]
    equipped_badge_id: Option<String>,
    #[serde(default)]
    equipped_badge: Option<WireBadge>,
    #[serde(default)]
    badges: Vec<WireBadge>,
    #[serde(default)]
    equipped_cosmetics: Vec<MapleCosmeticItem>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct VerifiedPlayersResponse {
    #[serde(default)]
    verified_uuids: Vec<String>,
    #[serde(default)]
    active_uuids: Option<Vec<String>>,
    #[serde(default)]
    players: HashMap<String, WireVerifiedPlayerInfo>,
}

fn constant_time_eq_str(a: &str, b: &str) -> bool {
    let ab = a.as_bytes();
    let bb = b.as_bytes();
    if ab.len() != bb.len() {
        return false;
    }
    let mut diff = 0u8;
    for (&x, &y) in ab.iter().zip(bb.iter()) {
        diff |= x ^ y;
    }
    diff == 0
}

fn session_from_exchange(
    parsed: AuthExchangeResponse,
    fallback_refresh_token: Option<String>,
    now_secs: u64,
) -> Result<MapleSession, MapleApiError> {
    if let Some(ref tt) = parsed.token_type {
        if !tt.trim().eq_ignore_ascii_case("Bearer") {
            return Err(MapleApiError::new(
                MapleApiErrorKind::InvalidResponse,
                None,
                format!("Unsupported tokenType returned by Maple backend: {tt}"),
            ));
        }
    }
    let wire_snap = parsed.snapshot.or(parsed.account).ok_or_else(|| {
        MapleApiError::new(
            MapleApiErrorKind::InvalidResponse,
            None,
            "Maple authentication response omitted LauncherSnapshot.",
        )
    })?;

    let expires_at_epoch = parsed
        .access_expires_at_iso
        .as_deref()
        .or(parsed.expires_at.as_deref())
        .and_then(parse_rfc3339_epoch_secs)
        .or_else(|| parsed.expires_in.map(|ttl| now_secs.saturating_add(ttl)));

    let refresh_expires_at_epoch = parsed
        .refresh_expires_at_iso
        .as_deref()
        .and_then(parse_rfc3339_epoch_secs);

    let mod_token = parsed
        .mod_token
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty());
    let mod_token_expires_at_epoch = mod_token
        .as_ref()
        .map(|_| now_secs.saturating_add(DEFAULT_MOD_TOKEN_TTL_SECS));

    let mut snapshot = wire_snap.into_snapshot(now_secs);
    snapshot.signed_in = true;
    Ok(MapleSession {
        access_token: parsed.access_token,
        refresh_token: parsed.refresh_token.or(fallback_refresh_token),
        mod_token,
        mod_token_expires_at_epoch,
        expires_at_epoch,
        refresh_expires_at_epoch,
        snapshot,
    })
}

/// Option A: Exchanges an official Minecraft Services access token directly for a Maple Launcher session.
/// The Website Backend verifies Mojang ownership server-side and never trusts client-submitted UUIDs.
pub fn exchange_minecraft_session(
    base: &str,
    minecraft_access_token: &str,
    device_label: Option<&str>,
    store: &dyn MapleSecretStore,
) -> Result<MapleSession, String> {
    let trimmed = minecraft_access_token.trim();
    if trimmed.is_empty() {
        return Err(
            "Sign in with Microsoft first so Minecraft can verify your Maple session.".to_string(),
        );
    }
    let url = validate_api_url(&format!("{base}/client/auth/exchange"))?;
    let client = shared_http_client()?;
    let clean_label = device_label
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or(DEFAULT_DEVICE_LABEL);
    let res = client
        .post(url)
        .json(&serde_json::json!({
            "minecraftAccessToken": trimmed,
            "deviceLabel": clean_label,
        }))
        .send()
        .map_err(|e| classify_reqwest_error("Could not reach mapleclient.net", &e))?;
    let parsed: AuthExchangeResponse = read_json_response(res)?;
    if let Some(ref rt) = parsed.refresh_token {
        let _ = store.save(rt);
    }
    session_from_exchange(parsed, None, now_unix_secs()).map_err(Into::into)
}

/// Generates a random PKCE (`S256`) handoff descriptor + ephemeral loopback HTTP listener
/// pointing at `/auth/launcher-handoff` with `state` and `device_label`.
pub fn begin_pkce_browser_handoff(
    website_url: &str,
) -> Result<(String, PendingPkceState, TcpListener), String> {
    begin_pkce_browser_handoff_with_label(website_url, Some(DEFAULT_DEVICE_LABEL))
}

pub fn begin_pkce_browser_handoff_with_label(
    website_url: &str,
    device_label: Option<&str>,
) -> Result<(String, PendingPkceState, TcpListener), String> {
    let validated_site = validate_api_url(website_url).map_err(String::from)?;
    let mut verifier_bytes = [0u8; 48];
    getrandom::getrandom(&mut verifier_bytes)
        .map_err(|e| format!("Could not initialize PKCE verifier: {e}"))?;
    let mut state_bytes = [0u8; 24];
    getrandom::getrandom(&mut state_bytes)
        .map_err(|e| format!("Could not initialize PKCE state: {e}"))?;
    let code_verifier = b64url(&verifier_bytes);
    let code_challenge = pkce_challenge(&code_verifier);
    let state = b64url(&state_bytes);

    let listener = TcpListener::bind("127.0.0.1:0")
        .map_err(|e| format!("Could not start local PKCE callback listener: {e}"))?;
    let port = listener
        .local_addr()
        .map_err(|e| format!("Could not inspect PKCE callback port: {e}"))?
        .port();
    let redirect_uri = format!("http://127.0.0.1:{port}/callback");
    let clean_label: String = device_label
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or(DEFAULT_DEVICE_LABEL)
        .chars()
        .take(80)
        .collect();

    let base_site = validated_site.as_str().trim_end_matches('/');
    let parsed = Url::parse_with_params(
        &format!("{base_site}/auth/launcher-handoff"),
        &[
            ("redirect_uri", redirect_uri.as_str()),
            ("code_challenge", code_challenge.as_str()),
            ("code_challenge_method", "S256"),
            ("state", state.as_str()),
            ("device_label", clean_label.as_str()),
            ("client", "maple-launcher"),
        ],
    )
    .map_err(|e| format!("Could not construct Maple handoff URL: {e}"))?;

    Ok((
        parsed.to_string(),
        PendingPkceState {
            code_verifier,
            redirect_uri,
            state,
        },
        listener,
    ))
}

/// Waits on the ephemeral `127.0.0.1:<port>/callback` listener until a single-use PKCE `code`
/// arrives, or cancellation / timeout occurs. Rejects missing or mismatched `state` (fail-closed).
pub fn wait_for_pkce_callback(
    listener: TcpListener,
    expected_state: &str,
    cancel: &AtomicBool,
    timeout: Duration,
) -> Result<String, String> {
    listener
        .set_nonblocking(true)
        .map_err(|e| format!("Could not configure PKCE listener: {e}"))?;
    let deadline = Instant::now() + timeout;
    while !cancel.load(Ordering::SeqCst) {
        if Instant::now() >= deadline {
            return Err(
                "Timed out waiting for browser authorization on mapleclient.net.".to_string(),
            );
        }
        match listener.accept() {
            Ok((mut stream, _)) => {
                let _ = stream.set_nonblocking(false);
                let _ = stream.set_read_timeout(Some(Duration::from_secs(3)));
                let mut reader = BufReader::new(
                    stream
                        .try_clone()
                        .map_err(|e| format!("PKCE socket error: {e}"))?,
                );
                let mut req_line = String::new();
                if reader.read_line(&mut req_line).is_err() {
                    continue;
                }
                let raw_target = req_line.split_whitespace().nth(1).unwrap_or("/");
                let path_only = raw_target.split('?').next().unwrap_or(raw_target);
                if path_only != "/callback" {
                    let body = "Not found";
                    let _ = stream.write_all(
                        format!("HTTP/1.1 404 Not Found\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}", body.len()).as_bytes(),
                    );
                    continue;
                }
                let parsed = Url::parse(&format!("http://127.0.0.1{raw_target}"));
                let mut code: Option<String> = None;
                let mut state: Option<String> = None;
                let mut err_param: Option<String> = None;
                if let Ok(u) = parsed {
                    for (k, v) in u.query_pairs() {
                        match k.as_ref() {
                            "code" => code = Some(v.into_owned()),
                            "state" => state = Some(v.into_owned()),
                            "error" => err_param = Some(v.into_owned()),
                            _ => {}
                        }
                    }
                }
                let state_valid = state
                    .as_deref()
                    .map(|s| !expected_state.is_empty() && constant_time_eq_str(s, expected_state))
                    .unwrap_or(false);
                if !state_valid {
                    let body = "<html><body><h2>State mismatch</h2><p>Authorization state was missing or invalid. Please retry from Maple Client.</p></body></html>";
                    let _ = stream.write_all(
                        format!(
                            "HTTP/1.1 400 Bad Request\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                            body.len()
                        ).as_bytes(),
                    );
                    let _ = stream.flush();
                    return Err("Maple PKCE callback state mismatch: the state was missing or did not match.".to_string());
                }
                if let Some(err) = err_param {
                    let body = "<html><body><h2>Maple Launcher authorization declined</h2><p>You may return to Maple Client.</p></body></html>";
                    let _ = stream.write_all(
                        format!(
                            "HTTP/1.1 400 Bad Request\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                            body.len()
                        ).as_bytes(),
                    );
                    let _ = stream.flush();
                    if err == "access_denied" {
                        return Err(
                            "Maple account sign-in was cancelled (access_denied).".to_string()
                        );
                    }
                    return Err(format!("Authorization was declined ({err})."));
                }
                if let Some(c) = code.filter(|s| !s.trim().is_empty()) {
                    let body = "<html><body><h2>Maple Client connected</h2><p>You can close this browser tab and return to Maple Client.</p></body></html>";
                    let _ = stream.write_all(
                        format!(
                            "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                            body.len()
                        ).as_bytes(),
                    );
                    let _ = stream.flush();
                    return Ok(c);
                }
                let body = "<html><body><h2>Missing authorization code</h2><p>Please retry from Maple Client.</p></body></html>";
                let _ = stream.write_all(
                    format!(
                        "HTTP/1.1 400 Bad Request\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                        body.len()
                    ).as_bytes(),
                );
                let _ = stream.flush();
                return Err(
                    "Maple PKCE callback did not include an authorization code.".to_string()
                );
            }
            Err(ref e) if e.kind() == std::io::ErrorKind::WouldBlock => {
                std::thread::sleep(Duration::from_millis(80));
            }
            Err(e) => return Err(format!("PKCE callback listener failed: {e}")),
        }
    }
    Err("Maple account sign-in was cancelled.".to_string())
}

/// Option B: Exchanges a single-use `mpl_pk_*` PKCE code + `codeVerifier` + `redirectUri`
/// at `POST /api/v1/client/auth/pkce/exchange`.
pub fn exchange_pkce_code(
    base: &str,
    code: &str,
    code_verifier: &str,
    redirect_uri: &str,
    device_label: Option<&str>,
    store: &dyn MapleSecretStore,
) -> Result<MapleSession, String> {
    let trimmed = code.trim();
    if trimmed.is_empty() {
        return Err("Enter or complete a valid Maple PKCE authorization code first.".to_string());
    }
    let url = validate_api_url(&format!("{base}/client/auth/pkce/exchange"))?;
    let client = shared_http_client()?;
    let clean_label = device_label
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or(DEFAULT_DEVICE_LABEL);
    let res = client
        .post(url)
        .json(&serde_json::json!({
            "code": trimmed,
            "codeVerifier": code_verifier.trim(),
            "redirectUri": redirect_uri.trim(),
            "deviceLabel": clean_label,
        }))
        .send()
        .map_err(|e| classify_reqwest_error("Could not complete Maple PKCE exchange", &e))?;
    let parsed: AuthExchangeResponse = read_json_response(res)?;
    if let Some(ref rt) = parsed.refresh_token {
        let _ = store.save(rt);
    }
    session_from_exchange(parsed, None, now_unix_secs()).map_err(Into::into)
}

fn refresh_session_with_token_err(
    base: &str,
    refresh_token: &str,
    store: &dyn MapleSecretStore,
) -> Result<MapleSession, MapleApiError> {
    let url = validate_api_url(&format!("{base}/client/auth/refresh"))?;
    let client = shared_http_client()?;
    let res = client
        .post(url)
        .json(&serde_json::json!({ "refreshToken": refresh_token }))
        .send()
        .map_err(|e| classify_reqwest_error("Could not refresh Maple session", &e))?;
    let status = res.status().as_u16();
    if status == 401 || status == 403 {
        let mut body = String::new();
        let _ = res.take(MAX_BODY).read_to_string(&mut body);
        let err = parse_error_envelope(status, &body);
        let _ = store.clear();
        let message = if err.is_reuse_detected() {
            "For your security, your Maple session was revoked because a rotated sign-in token was reused. Please sign in again."
                .to_string()
        } else {
            "Your Maple session expired. Please sign in again.".to_string()
        };
        return Err(MapleApiError::with_envelope(
            classify_http_status(status),
            Some(status),
            err.code,
            err.retry_after_seconds,
            message,
        ));
    }
    let parsed: AuthExchangeResponse = read_json_response(res)?;
    if let Some(ref rt) = parsed.refresh_token {
        let _ = store.save(rt);
    }
    session_from_exchange(parsed, Some(refresh_token.to_string()), now_unix_secs())
}

/// Revokes the active launcher session family (`POST /api/v1/client/auth/revoke`).
pub fn revoke_session(
    base: &str,
    access_token: Option<&str>,
    refresh_token: Option<&str>,
    revoke_all: bool,
) -> Result<(), MapleApiError> {
    if access_token.is_none() && refresh_token.is_none() {
        return Ok(());
    }
    let url = validate_api_url(&format!("{base}/client/auth/revoke"))?;
    let client = shared_http_client()?;
    let mut req = client.post(url).json(&serde_json::json!({
        "refreshToken": refresh_token,
        "revokeAll": revoke_all,
    }));
    if let Some(tok) = access_token {
        req = req.bearer_auth(tok);
    }
    let res = req
        .send()
        .map_err(|e| classify_reqwest_error("Could not revoke Maple session", &e))?;
    let _: serde_json::Value = read_json_response(res)?;
    Ok(())
}

/// Mints a scoped read-only Mod access token (`mpl_md_*`, 15m TTL) from a full Launcher session.
pub fn mint_mod_token_err(
    base: &str,
    session: &MapleSession,
) -> Result<MintedModToken, MapleApiError> {
    let url = validate_api_url(&format!("{base}/client/auth/mod-token"))?;
    let client = shared_http_client()?;
    let res = client
        .post(url)
        .bearer_auth(&session.access_token)
        .json(&serde_json::json!({ "deviceLabel": DEFAULT_MOD_DEVICE_LABEL }))
        .send()
        .map_err(|e| classify_reqwest_error("Could not mint Maple Mod token", &e))?;
    read_json_response(res)
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum ModTokenRenewalOutcome {
    Ready {
        token: String,
        expires_at_epoch: u64,
    },
    /// Session is signed out, expired, or revoked (refresh/mint unauthorized).
    /// Callers MUST fail closed immediately.
    Unauthorized(String),
    /// Transient network, server, or cooldown condition; session itself is not revoked.
    Unavailable(String),
}

/// Ensures `MapleAuthState` holds a valid `mpl_md_*` read-only mod token for `bridge.rs`,
/// using single-flight locking, proactive expiry leeway, failure cooldowns, and launcher refresh
/// rotation when needed. Fails closed (`Unauthorized`) if the session was revoked or expired.
pub fn renew_mod_token_for_bridge(
    state: &MapleAuthState,
    base: &str,
    store: &dyn MapleSecretStore,
    rejected_token: Option<&str>,
) -> ModTokenRenewalOutcome {
    let Ok(_mod_guard) = state.mod_token_lock.lock() else {
        return ModTokenRenewalOutcome::Unavailable(
            "Maple mod token lock is unavailable.".to_string(),
        );
    };

    let now = now_unix_secs();
    let current = state.session.lock().ok().and_then(|g| g.clone());
    let Some(sess) = current else {
        return ModTokenRenewalOutcome::Unauthorized(
            "Sign in with Microsoft first to use Maple features.".to_string(),
        );
    };
    if !sess.snapshot.signed_in {
        return ModTokenRenewalOutcome::Unauthorized(
            "Sign in with Microsoft first to use Maple features.".to_string(),
        );
    }

    let same_as_rejected = rejected_token
        .map(|bad| sess.mod_token.as_deref() == Some(bad))
        .unwrap_or(false);

    if !same_as_rejected && sess.is_mod_token_valid_at(now) {
        if let (Some(tok), Some(exp)) = (sess.mod_token.clone(), sess.mod_token_expires_at_epoch) {
            return ModTokenRenewalOutcome::Ready {
                token: tok,
                expires_at_epoch: exp,
            };
        }
    }

    if rejected_token.is_some() && same_as_rejected {
        state.clear_mod_token();
    }

    if let Ok(guard) = state.mod_token_backoff_until.lock() {
        if let Some(until) = *guard {
            if Instant::now() < until {
                return ModTokenRenewalOutcome::Unavailable(
                    "Mod token renewal is temporarily cooling down after an earlier failure."
                        .to_string(),
                );
            }
        }
    }

    match execute_with_refresh(state, base, store, |s| mint_mod_token_err(base, s)) {
        Ok(res) => {
            let now_after = now_unix_secs();
            let exp_epoch = res
                .access_expires_at_iso
                .as_deref()
                .and_then(parse_rfc3339_epoch_secs)
                .unwrap_or_else(|| now_after.saturating_add(DEFAULT_MOD_TOKEN_TTL_SECS));
            state.set_mod_token(res.access_token.clone(), Some(exp_epoch));
            ModTokenRenewalOutcome::Ready {
                token: res.access_token,
                expires_at_epoch: exp_epoch,
            }
        }
        Err(err) if err.is_auth_failure() => {
            let _ = store.clear();
            state.clear(Some(err.message.clone()));
            ModTokenRenewalOutcome::Unauthorized(err.message)
        }
        Err(err) => {
            if let Ok(mut backoff) = state.mod_token_backoff_until.lock() {
                *backoff =
                    Some(Instant::now() + Duration::from_secs(MOD_RENEWAL_FAILURE_COOLDOWN_SECS));
            }
            ModTokenRenewalOutcome::Unavailable(err.message)
        }
    }
}

/// Ensures `MapleAuthState` holds a valid `mpl_md_*` read-only mod token for `bridge.rs`,
/// refreshing the launcher session or minting a fresh mod token when needed.
pub fn ensure_mod_token(
    state: &MapleAuthState,
    base: &str,
    store: &dyn MapleSecretStore,
) -> Option<String> {
    match renew_mod_token_for_bridge(state, base, store, None) {
        ModTokenRenewalOutcome::Ready { token, .. } => Some(token),
        ModTokenRenewalOutcome::Unauthorized(_) | ModTokenRenewalOutcome::Unavailable(_) => None,
    }
}

/// Restore saved Maple account session from Credential Manager if one exists.
pub fn restore_session(
    base: &str,
    store: &dyn MapleSecretStore,
) -> Result<Option<MapleSession>, String> {
    let Some(refresh_token) = store.load()? else {
        return Ok(None);
    };
    match refresh_session_with_token_err(base, &refresh_token, store) {
        Ok(session) => Ok(Some(session)),
        Err(err) if err.is_reuse_detected() => Err(err.message),
        Err(err) if err.is_auth_failure() => Ok(None),
        Err(err) => Err(err.message),
    }
}

/// Runs an authenticated operation against `MapleAuthState`, performing single-flight token
/// refresh when the access token is near expiry or returns HTTP 401.
pub fn execute_with_refresh<T, F>(
    state: &MapleAuthState,
    base: &str,
    store: &dyn MapleSecretStore,
    op: F,
) -> Result<T, MapleApiError>
where
    F: Fn(&MapleSession) -> Result<T, MapleApiError>,
{
    let initial = state
        .session
        .lock()
        .ok()
        .and_then(|g| g.clone())
        .ok_or_else(|| {
            MapleApiError::new(
                MapleApiErrorKind::Unauthorized,
                Some(401),
                "Sign in with Microsoft first to use Maple features.",
            )
        })?;

    let mut active = if initial.is_access_expired_at(now_unix_secs()) {
        refresh_if_needed_single_flight(state, base, &initial.access_token, store)?
    } else {
        initial
    };

    let attempted_token = active.access_token.clone();
    match op(&active) {
        Ok(val) => Ok(val),
        Err(err) if err.kind == MapleApiErrorKind::Unauthorized => {
            active = refresh_if_needed_single_flight(state, base, &attempted_token, store)?;
            op(&active)
        }
        Err(err) => Err(err),
    }
}

fn refresh_if_needed_single_flight(
    state: &MapleAuthState,
    base: &str,
    stale_token: &str,
    store: &dyn MapleSecretStore,
) -> Result<MapleSession, MapleApiError> {
    let _refresh_guard = state.refresh_lock.lock().map_err(|_| {
        MapleApiError::new(
            MapleApiErrorKind::ServerError,
            None,
            "Maple session lock is unavailable.",
        )
    })?;

    let current = state
        .session
        .lock()
        .ok()
        .and_then(|g| g.clone())
        .ok_or_else(|| {
            MapleApiError::new(
                MapleApiErrorKind::Unauthorized,
                Some(401),
                "Sign in with Microsoft first to use Maple features.",
            )
        })?;

    if current.access_token != stale_token && !current.is_access_expired_at(now_unix_secs()) {
        return Ok(current);
    }

    let refresh_token = current
        .refresh_token
        .clone()
        .or_else(|| store.load().ok().flatten())
        .ok_or_else(|| {
            let _ = store.clear();
            state.clear(Some(
                "Your Maple session expired. Please sign in again.".to_string(),
            ));
            MapleApiError::new(
                MapleApiErrorKind::Unauthorized,
                Some(401),
                "Your Maple session expired. Please sign in again.",
            )
        })?;

    match refresh_session_with_token_err(base, &refresh_token, store) {
        Ok(refreshed) => {
            // Rotating the parent `mpl_la_*` session invalidates derived `mpl_md_*` Mod tokens
            // server-side; never carry over a stale pre-rotation mod token unless the refresh
            // payload explicitly returned a fresh one.
            state.set_session(refreshed.clone());
            Ok(refreshed)
        }
        Err(err) => {
            if err.is_auth_failure() || err.is_reuse_detected() {
                let _ = store.clear();
                state.clear(Some(err.message.clone()));
            }
            Err(err)
        }
    }
}

pub fn sync_account_err(
    base: &str,
    session: &MapleSession,
) -> Result<MapleAccountSnapshot, MapleApiError> {
    let url = validate_api_url(&format!("{base}/launcher/me"))?;
    let parsed: SnapshotEnvelope =
        send_get_with_retry(&url, &session.access_token, "Could not sync Maple account")?;
    parsed.into_snapshot(now_unix_secs())
}

pub fn sync_account(base: &str, session: &MapleSession) -> Result<MapleAccountSnapshot, String> {
    sync_account_err(base, session).map_err(Into::into)
}

pub fn list_sessions_err(
    base: &str,
    session: &MapleSession,
) -> Result<Vec<MapleClientSessionInfo>, MapleApiError> {
    let url = validate_api_url(&format!("{base}/client/auth/sessions"))?;
    let parsed: SessionsListResponse = send_get_with_retry(
        &url,
        &session.access_token,
        "Could not load active sessions",
    )?;
    Ok(parsed.sessions)
}

pub fn revoke_session_by_id_err(
    base: &str,
    session: &MapleSession,
    session_id: &str,
) -> Result<u64, MapleApiError> {
    revoke_session_by_id_detailed_err(base, session, session_id).map(|(count, _, _)| count)
}

fn revoke_session_by_id_detailed_err(
    base: &str,
    session: &MapleSession,
    session_id: &str,
) -> Result<(u64, bool, bool), MapleApiError> {
    let clean_id = session_id.trim();
    if clean_id.is_empty() || clean_id.contains('/') || clean_id.contains("..") {
        return Err(MapleApiError::new(
            MapleApiErrorKind::ValidationFailed,
            Some(400),
            "Invalid session identifier.",
        ));
    }
    let url = validate_api_url(&format!("{base}/client/auth/sessions/{clean_id}"))?;
    let client = shared_http_client()?;
    let res = client
        .delete(url)
        .bearer_auth(&session.access_token)
        .send()
        .map_err(|e| classify_reqwest_error("Could not revoke device session", &e))?;
    let val: serde_json::Value = read_json_response(res)?;
    let count = val
        .get("revokedCount")
        .and_then(|v| v.as_u64())
        .unwrap_or(1);
    let scope_is_mod = val
        .get("tokenScope")
        .or_else(|| val.get("revokedScope"))
        .and_then(|v| v.as_str())
        .map(|s| s.to_ascii_lowercase().starts_with("mod"))
        .unwrap_or(false)
        || val
            .get("invalidateModToken")
            .and_then(|v| v.as_bool())
            .unwrap_or(false);
    let revoked_current = val
        .get("current")
        .or_else(|| val.get("revokedCurrent"))
        .and_then(|v| v.as_bool())
        .unwrap_or(false);
    Ok((count, scope_is_mod, revoked_current))
}

/// Revokes a specific session ID and enforces Mod token / session invalidation locally
/// whenever the deleted session is the current launcher session or a `mod`-scoped session.
pub fn revoke_session_with_state_err(
    state: &MapleAuthState,
    base: &str,
    store: &dyn MapleSecretStore,
    session_id: &str,
) -> Result<u64, MapleApiError> {
    let clean_id = session_id.trim();
    let cached_info = state.cached_session_info(clean_id);
    let known_current = cached_info.as_ref().map(|s| s.current).unwrap_or(false);
    let known_mod = cached_info
        .as_ref()
        .map(|s| s.token_scope.to_ascii_lowercase().starts_with("mod"))
        .unwrap_or(false);

    let (count, resp_mod, resp_current) = execute_with_refresh(state, base, store, |sess| {
        revoke_session_by_id_detailed_err(base, sess, clean_id)
    })?;

    if known_current || resp_current {
        let _ = store.clear();
        state.clear(Some("Active Maple session was revoked.".to_string()));
    } else if known_mod || resp_mod || cached_info.is_none() {
        // Session deletion for a `mod:read` session (or an unknown session ID when sessions weren't
        // cached yet) must fail-closed on any locally cached Mod token so a deleted mod session is
        // never reused. If a launcher session remains active, bridge re-mints cleanly when needed.
        state.clear_mod_token();
    }
    if let Ok(mut guard) = state.last_known_sessions.lock() {
        guard.retain(|s| s.id != clean_id);
    }
    Ok(count)
}

pub fn fetch_mod_bootstrap_err(
    base: &str,
    mod_token: &str,
    cached: Option<&CachedModBootstrap>,
) -> Result<ModBootstrapFetchOutcome, MapleApiError> {
    let clean_tok = mod_token.trim();
    if clean_tok.is_empty() {
        return Err(MapleApiError::new(
            MapleApiErrorKind::Unauthorized,
            Some(401),
            "Missing Maple mod read token.",
        ));
    }
    let url = validate_api_url(&format!("{base}/client/mod/bootstrap"))?;
    let client = shared_http_client()?;
    let mut req = client.get(url).bearer_auth(clean_tok);
    if let Some(prev) = cached {
        if let Some(ref etag) = prev.etag {
            if !etag.trim().is_empty() {
                req = req.header("If-None-Match", etag.trim());
            }
        }
    }
    let res = req
        .send()
        .map_err(|e| classify_reqwest_error("Could not fetch Maple Mod bootstrap", &e))?;
    let status = res.status().as_u16();
    if status == 304 {
        let Some(prev) = cached else {
            return Err(MapleApiError::new(
                MapleApiErrorKind::InvalidResponse,
                Some(304),
                "Received HTTP 304 Not Modified without cached bootstrap payload.",
            ));
        };
        return Ok(ModBootstrapFetchOutcome::NotModified(prev.clone()));
    }
    let next_etag = res
        .headers()
        .get("etag")
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_string);
    let wire: WireModBootstrapResponse = read_json_response(res)?;
    let now_secs = now_unix_secs();

    let (maple_plus_raw, maple_plus_exp_from_obj) = match wire.maple_plus {
        Some(WireMaplePlusValue::Bool(b)) => (b, None),
        Some(WireMaplePlusValue::Object {
            active,
            expires_at_iso,
        }) => (active, expires_at_iso),
        None => (false, None),
    };
    let effective_exp = wire.maple_plus_expires_at.or(maple_plus_exp_from_obj);
    let entitlement = MapleEntitlement {
        maple_plus: maple_plus_raw,
        tier: if maple_plus_raw {
            "maple_plus".to_string()
        } else {
            "free".to_string()
        },
        plan_id: None,
        expires_at: effective_exp.clone(),
        badge: if maple_plus_raw {
            "maple_plus".to_string()
        } else {
            "none".to_string()
        },
    };
    let maple_plus_active = wire.maple_verified && is_entitlement_active_at(&entitlement, now_secs);

    let mut badge_details: Vec<MapleBadgeInfo> = if wire.maple_verified {
        wire.badges
            .into_iter()
            .filter_map(|b| normalize_wire_badge(b, now_secs))
            .filter(|b| b.id != "maple_plus" || maple_plus_active)
            .collect()
    } else {
        Vec::new()
    };
    if wire.maple_verified {
        if let Some(ref r) = wire.role {
            if let Some(info) = canonical_badge_entry(r) {
                if !badge_details.iter().any(|b| b.id == info.id) {
                    badge_details.push(info);
                }
            }
        }
    }
    badge_details.sort_by(|a, b| {
        a.priority
            .cmp(&b.priority)
            .then_with(|| a.label.cmp(&b.label))
    });

    let equipped_cosmetics = if wire.maple_verified {
        normalize_cosmetic_items(wire.equipped_cosmetics)
            .into_iter()
            .map(|mut c| {
                c.equipped = true;
                c
            })
            .collect()
    } else {
        Vec::new()
    };

    let mut features = HashMap::new();
    match wire.features {
        Some(WireFeatureFlags::Map(map)) => {
            for (k, v) in map {
                if let Some(b) = v.as_bool() {
                    features.insert(k, b);
                } else if let Some(b) = v.get("enabled").and_then(|x| x.as_bool()) {
                    features.insert(k, b);
                }
            }
        }
        Some(WireFeatureFlags::List(list)) => {
            for k in list {
                if !k.trim().is_empty() {
                    features.insert(k, true);
                }
            }
        }
        None => {}
    }

    let badge_val = wire.badge.unwrap_or_else(|| {
        if maple_plus_active {
            "maple_plus".to_string()
        } else {
            "none".to_string()
        }
    });

    Ok(ModBootstrapFetchOutcome::Updated {
        payload: ModBootstrapPayload {
            minecraft_uuid: wire.minecraft_uuid,
            username: wire.username,
            maple_verified: wire.maple_verified,
            token_scope: wire.token_scope,
            scopes: wire.scopes,
            maple_plus: maple_plus_active,
            maple_plus_expires_at: if maple_plus_active {
                effective_exp
            } else {
                None
            },
            badge: Some(badge_val),
            role: wire.role,
            badges: badge_details,
            equipped_cosmetics,
            features,
            language: wire.language,
            synced_at_iso: wire.synced_at_iso,
        },
        etag: next_etag,
    })
}

pub fn fetch_cosmetics_err(
    base: &str,
    session: &MapleSession,
) -> Result<Vec<MapleCosmeticItem>, MapleApiError> {
    let url = validate_api_url(&format!("{base}/client/cosmetics"))?;
    let parsed: CosmeticsListResponse = send_get_with_retry(
        &url,
        &session.access_token,
        "Could not load Maple cosmetics",
    )?;
    let mut items = normalize_cosmetic_items(parsed.cosmetics);
    if items.is_empty() && !parsed.equipped_cosmetics.is_empty() {
        items = normalize_cosmetic_items(parsed.equipped_cosmetics);
    }
    Ok(items)
}

pub fn fetch_cosmetic_catalog_err(
    base: &str,
    session: &MapleSession,
) -> Result<MapleCosmeticCatalogResponse, MapleApiError> {
    let url = validate_api_url(&format!("{base}/client/cosmetics"))?;
    let parsed: CosmeticsCatalogWireResponse = send_get_with_retry(
        &url,
        &session.access_token,
        "Could not load Maple cosmetics",
    )?;
    Ok(MapleCosmeticCatalogResponse {
        catalog: normalize_cosmetic_items(parsed.catalog),
        owned_cosmetics: normalize_cosmetic_items(parsed.owned_cosmetics),
    })
}

pub fn fetch_cosmetic_runtime_package_err(
    base: &str,
    session: &MapleSession,
    cosmetic_id: &str,
) -> Result<MapleCosmeticRuntimePackageResponse, MapleApiError> {
    let id = cosmetic_id.trim();
    if id.is_empty()
        || id.len() > 96
        || !id
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'-' || b == b'_')
    {
        return Err(MapleApiError::new(
            MapleApiErrorKind::ValidationFailed,
            None,
            "Invalid cosmetic identifier.",
        ));
    }
    let url = validate_api_url(&format!("{base}/client/cosmetics/{id}/package"))?;
    send_get_with_retry(
        &url,
        &session.access_token,
        "Could not load Maple cosmetic package",
    )
}

/// Retrieves an asset only when its ID, hash, and content type are referenced by the requested
/// immutable published package. The Launcher session remains inside Tauri; the game receives
/// bytes over its per-launch authenticated loopback bridge.
pub fn fetch_cosmetic_runtime_asset_err(
    base: &str,
    session: &MapleSession,
    cosmetic_id: &str,
    package_version: &str,
    asset_id: &str,
) -> Result<MapleCosmeticRuntimeAsset, MapleApiError> {
    let package = fetch_cosmetic_runtime_package_err(base, session, cosmetic_id)?;
    fetch_cosmetic_runtime_asset_from_package_err(
        base,
        session,
        &package,
        package_version,
        asset_id,
    )
}

pub fn fetch_cosmetic_runtime_asset_from_package_err(
    base: &str,
    session: &MapleSession,
    package: &MapleCosmeticRuntimePackageResponse,
    package_version: &str,
    asset_id: &str,
) -> Result<MapleCosmeticRuntimeAsset, MapleApiError> {
    let cosmetic_id = package.cosmetic_id.as_str();
    if package_version.trim().len() != 71
        || !package_version.starts_with("sha256:")
        || normalize_sha256_hex(&package_version[7..]).is_none()
        || asset_id.is_empty()
        || asset_id.len() > 96
        || !asset_id
            .bytes()
            .all(|byte| byte.is_ascii_alphanumeric() || b"_.:-".contains(&byte))
    {
        return Err(MapleApiError::new(
            MapleApiErrorKind::ValidationFailed,
            None,
            "Invalid runtime package asset reference.",
        ));
    }
    if package.cosmetic_id != cosmetic_id || package.package_version != package_version {
        return Err(MapleApiError::new(
            MapleApiErrorKind::Conflict,
            Some(409),
            "The requested runtime package revision is not available.",
        ));
    }
    let assets = package
        .package
        .get("assets")
        .and_then(serde_json::Value::as_object)
        .ok_or_else(|| {
            MapleApiError::new(
                MapleApiErrorKind::InvalidResponse,
                None,
                "Runtime package omitted its asset references.",
            )
        })?;
    let mut refs = Vec::new();
    if let Some(model) = assets.get("model") {
        refs.push(model);
    }
    if let Some(textures) = assets.get("textures").and_then(serde_json::Value::as_array) {
        refs.extend(textures);
    }
    if let Some(preview) = assets.get("preview") {
        refs.push(preview);
    }
    let reference = refs
        .iter()
        .find(|asset| asset.get("id").and_then(serde_json::Value::as_str) == Some(asset_id))
        .ok_or_else(|| {
            MapleApiError::new(
                MapleApiErrorKind::Forbidden,
                Some(403),
                "Runtime package does not reference this asset.",
            )
        })?;
    let expected_sha = reference
        .get("sha256")
        .and_then(serde_json::Value::as_str)
        .and_then(normalize_sha256_hex)
        .ok_or_else(|| {
            MapleApiError::new(
                MapleApiErrorKind::InvalidResponse,
                None,
                "Runtime asset hash is invalid.",
            )
        })?;
    let content_type = reference
        .get("contentType")
        .and_then(serde_json::Value::as_str)
        .filter(|value| {
            value.len() <= 128
                && !value
                    .chars()
                    .any(|ch| ch == '\r' || ch == '\n' || ch.is_control())
        })
        .ok_or_else(|| {
            MapleApiError::new(
                MapleApiErrorKind::InvalidResponse,
                None,
                "Runtime asset content type is invalid.",
            )
        })?
        .to_string();
    let url = package.asset_urls.get(asset_id).ok_or_else(|| {
        MapleApiError::new(
            MapleApiErrorKind::InvalidResponse,
            None,
            "Runtime package omitted the asset delivery URL.",
        )
    })?;
    let (bytes, _) = fetch_verified_cosmetic_asset(
        base,
        Some(&session.access_token),
        url,
        &expected_sha,
        None,
        None,
    )?
    .ok_or_else(|| {
        MapleApiError::new(
            MapleApiErrorKind::InvalidResponse,
            Some(304),
            "Runtime asset unexpectedly returned no body.",
        )
    })?;
    Ok(MapleCosmeticRuntimeAsset {
        cosmetic_id: package.cosmetic_id.clone(),
        package_version: package.package_version.clone(),
        asset_id: asset_id.to_string(),
        sha256: expected_sha,
        content_type,
        bytes,
    })
}

pub fn fetch_remote_settings_err(
    base: &str,
    session: &MapleSession,
) -> Result<MapleSyncedSettings, MapleApiError> {
    let url = validate_api_url(&format!("{base}/launcher/settings"))?;
    let parsed: SettingsEnvelopeResponse =
        send_get_with_retry(&url, &session.access_token, "Could not load Maple settings")?;
    Ok(parsed.settings)
}

pub fn fetch_verified_cosmetic_asset(
    base: &str,
    bearer_token: Option<&str>,
    url_or_path: &str,
    expected_sha256: &str,
    if_none_match: Option<&str>,
    approved_cdn_hosts: Option<&[String]>,
) -> Result<Option<(Vec<u8>, Option<String>)>, MapleApiError> {
    let full_url = if url_or_path.starts_with("http://") || url_or_path.starts_with("https://") {
        url_or_path.to_string()
    } else {
        let rel = url_or_path.trim_start_matches('/');
        format!("{}/{rel}", base.trim_end_matches('/'))
    };
    let clean_url =
        validate_cosmetic_asset_url(&full_url, approved_cdn_hosts).ok_or_else(|| {
            MapleApiError::new(
                MapleApiErrorKind::ValidationFailed,
                None,
                "Refusing cosmetic asset from untrusted host or non-HTTPS URL.",
            )
        })?;
    let parsed_url = Url::parse(&clean_url).map_err(|e| {
        MapleApiError::new(
            MapleApiErrorKind::ValidationFailed,
            None,
            format!("Invalid cosmetic asset URL: {e}"),
        )
    })?;
    let client = shared_http_client()?;
    let mut req = client.get(parsed_url);
    if let Some(tok) = bearer_token.map(str::trim).filter(|t| !t.is_empty()) {
        req = req.bearer_auth(tok);
    }
    if let Some(etag) = if_none_match.map(str::trim).filter(|e| !e.is_empty()) {
        req = req.header("If-None-Match", etag);
    }
    let res = req
        .send()
        .map_err(|e| classify_reqwest_error("Could not download Maple cosmetic asset", &e))?;
    let status = res.status().as_u16();
    if status == 304 {
        return Ok(None);
    }
    if !res.status().is_success() {
        let mut body = String::new();
        let _ = res.take(MAX_BODY).read_to_string(&mut body);
        return Err(parse_error_envelope(status, &body));
    }
    let etag = res
        .headers()
        .get("etag")
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_string);
    if let Some(hdr_sha) = res
        .headers()
        .get("x-maple-asset-sha256")
        .and_then(|v| v.to_str().ok())
    {
        let expected_norm = normalize_sha256_hex(expected_sha256).ok_or_else(|| {
            MapleApiError::new(
                MapleApiErrorKind::ValidationFailed,
                None,
                "Invalid expected cosmetic SHA-256 checksum.",
            )
        })?;
        let header_norm = normalize_sha256_hex(hdr_sha).ok_or_else(|| {
            MapleApiError::new(
                MapleApiErrorKind::ValidationFailed,
                None,
                "Malformed X-Maple-Asset-Sha256 header.",
            )
        })?;
        if header_norm != expected_norm {
            return Err(MapleApiError::new(
                MapleApiErrorKind::ValidationFailed,
                None,
                "X-Maple-Asset-Sha256 header did not match expected asset checksum.",
            ));
        }
    }
    let mut bytes = Vec::new();
    res.take(MAX_COSMETIC_ASSET_BYTES + 1)
        .read_to_end(&mut bytes)
        .map_err(|e| {
            MapleApiError::new(
                MapleApiErrorKind::InvalidResponse,
                Some(status),
                format!("Could not read cosmetic asset bytes: {e}"),
            )
        })?;
    if (bytes.len() as u64) > MAX_COSMETIC_ASSET_BYTES {
        return Err(MapleApiError::new(
            MapleApiErrorKind::ValidationFailed,
            Some(status),
            "Cosmetic asset exceeds the 8 MiB size limit.",
        ));
    }
    verify_cosmetic_asset_sha256(&bytes, expected_sha256)?;
    Ok(Some((bytes, etag)))
}

pub fn start_discord_link_err(base: &str, session: &MapleSession) -> Result<String, MapleApiError> {
    let url = validate_api_url(&format!("{base}/launcher/auth/discord-link-url"))?;
    let parsed: DiscordLinkStartResponse = send_get_with_retry(
        &url,
        &session.access_token,
        "Could not start Discord linking",
    )?;
    let raw_url = parsed.authorize_url.or(parsed.url).ok_or_else(|| {
        MapleApiError::new(
            MapleApiErrorKind::InvalidResponse,
            None,
            "Maple did not return a Discord link address.",
        )
    })?;
    let link_url = Url::parse(&raw_url).map_err(|_| {
        MapleApiError::new(
            MapleApiErrorKind::InvalidResponse,
            None,
            "Maple returned an invalid Discord authorization link.",
        )
    })?;
    let host = link_url
        .host_str()
        .map(|h| h.to_ascii_lowercase())
        .unwrap_or_default();
    let is_loopback_test = cfg!(test) && (host == "127.0.0.1" || host == "localhost");
    if (link_url.scheme() != "https" && !is_loopback_test)
        || (!is_loopback_test && !is_trusted_maple_host(&host) && host != "discord.com")
    {
        return Err(MapleApiError::new(
            MapleApiErrorKind::ValidationFailed,
            None,
            "Refusing unexpected Discord link redirect host.",
        ));
    }
    Ok(raw_url)
}

pub fn start_discord_link(base: &str, session: &MapleSession) -> Result<String, String> {
    start_discord_link_err(base, session).map_err(Into::into)
}

pub fn fetch_transactions_err(
    base: &str,
    session: &MapleSession,
) -> Result<Vec<MapleShardTransaction>, MapleApiError> {
    let url = validate_api_url(&format!("{base}/launcher/transactions"))?;
    let parsed: TransactionsResponse = send_get_with_retry(
        &url,
        &session.access_token,
        "Could not fetch Maple Shards history",
    )?;
    Ok(parsed.transactions)
}

pub fn fetch_transactions(
    base: &str,
    session: &MapleSession,
) -> Result<Vec<MapleShardTransaction>, String> {
    fetch_transactions_err(base, session).map_err(Into::into)
}

pub fn refresh_cosmetics_err(
    base: &str,
    session: &MapleSession,
) -> Result<MapleAccountSnapshot, MapleApiError> {
    let url = validate_api_url(&format!("{base}/client/cosmetics/refresh"))?;
    let client = shared_http_client()?;
    let res = client
        .post(url)
        .bearer_auth(&session.access_token)
        .send()
        .map_err(|e| classify_reqwest_error("Could not refresh Maple cosmetics", &e))?;
    let parsed: CosmeticsRefreshResponse = read_json_response(res)?;
    if let Some(wire) = parsed.snapshot.or(parsed.account) {
        let mut snap = wire.into_snapshot(now_unix_secs());
        snap.signed_in = true;
        return Ok(snap);
    }
    let mut updated = session.snapshot.clone();
    updated.signed_in = true;
    if let Some(list) = parsed.owned_cosmetics.or(parsed.cosmetics) {
        updated.cosmetics = normalize_cosmetic_items(list);
    }
    updated.synced_at = Some(now_unix_secs().to_string());
    Ok(updated)
}

pub fn equip_cosmetic_err(
    base: &str,
    session: &MapleSession,
    cosmetic_id: &str,
    equipped: bool,
) -> Result<MapleAccountSnapshot, MapleApiError> {
    send_equipped(
        base,
        session,
        serde_json::json!({ "cosmeticId": cosmetic_id, "equipped": equipped }),
    )
}

fn send_equipped(
    base: &str,
    session: &MapleSession,
    wanted: serde_json::Value,
) -> Result<MapleAccountSnapshot, MapleApiError> {
    let url = validate_api_url(&format!("{base}/client/cosmetics/equipped"))?;
    let client = shared_http_client()?;
    let res = client
        .patch(url)
        .bearer_auth(&session.access_token)
        .json(&wanted)
        .send()
        .map_err(|e| classify_reqwest_error("Could not update equipped cosmetic", &e))?;
    let parsed: CosmeticsEquipResponse = read_json_response(res)?;
    if let Some(wire) = parsed.snapshot.or(parsed.account) {
        let mut snap = wire.into_snapshot(now_unix_secs());
        snap.signed_in = true;
        return Ok(snap);
    }
    let mut updated = session.snapshot.clone();
    updated.signed_in = true;
    if let Some(list) = parsed.cosmetics {
        updated.cosmetics = normalize_cosmetic_items(list);
    } else if let Some(equipped_list) = parsed.equipped_cosmetics {
        let normalized_equipped = normalize_cosmetic_items(equipped_list);
        let equipped_ids: HashSet<String> = normalized_equipped.into_iter().map(|c| c.id).collect();
        for c in &mut updated.cosmetics {
            c.equipped = equipped_ids.contains(&c.id);
        }
    }
    Ok(updated)
}

/// Wears exactly these cosmetics and takes everything else off. The website checks that the
/// account owns them all and keeps one of each kind.
pub fn wear_cosmetics_err(
    base: &str,
    session: &MapleSession,
    cosmetic_ids: &[String],
) -> Result<MapleAccountSnapshot, MapleApiError> {
    send_equipped(
        base,
        session,
        serde_json::json!({ "cosmeticIds": cosmetic_ids }),
    )
}

pub fn equip_cosmetic(
    base: &str,
    session: &MapleSession,
    cosmetic_id: &str,
    equipped: bool,
) -> Result<MapleAccountSnapshot, String> {
    equip_cosmetic_err(base, session, cosmetic_id, equipped).map_err(Into::into)
}

pub fn sync_remote_settings_err(
    base: &str,
    session: &MapleSession,
    reduce_motion: bool,
    performance_pack_choice: &str,
) -> Result<MapleAccountSnapshot, MapleApiError> {
    let url = validate_api_url(&format!("{base}/launcher/settings"))?;
    let client = shared_http_client()?;
    let res = client
        .put(url)
        .bearer_auth(&session.access_token)
        .json(&serde_json::json!({
            "reduceMotion": reduce_motion,
            "performancePackChoice": performance_pack_choice,
        }))
        .send()
        .map_err(|e| classify_reqwest_error("Could not sync settings with Maple account", &e))?;
    let parsed: SnapshotEnvelope = read_json_response(res)?;
    parsed.into_snapshot(now_unix_secs())
}

pub fn sync_remote_settings(
    base: &str,
    session: &MapleSession,
    reduce_motion: bool,
    performance_pack_choice: &str,
) -> Result<MapleAccountSnapshot, String> {
    sync_remote_settings_err(base, session, reduce_motion, performance_pack_choice)
        .map_err(Into::into)
}

/// Queries `POST /api/v1/client/mod/players/lookup` using a scoped read-only `mpl_md_*` token
/// (or launcher session token when in direct unit-test harnesses). Preserves typed `MapleApiError`
/// so callers (`bridge.rs`) can detect `401`/`403` and trigger single-flight token renewal.
pub fn lookup_verified_players_err(
    base: &str,
    mod_or_access_token: Option<&str>,
    uuids: &[String],
) -> Result<VerifiedPlayersLookupResult, MapleApiError> {
    if uuids.is_empty() {
        return Ok(VerifiedPlayersLookupResult::default());
    }
    let batch: Vec<String> = uuids
        .iter()
        .map(|u| u.trim().to_string())
        .filter(|u| !u.is_empty())
        .take(50)
        .collect();
    if batch.is_empty() {
        return Ok(VerifiedPlayersLookupResult::default());
    }
    let Some(token) = mod_or_access_token.map(str::trim).filter(|t| !t.is_empty()) else {
        return Err(MapleApiError::new(
            MapleApiErrorKind::Unauthorized,
            Some(401),
            "Missing Maple mod read token.",
        ));
    };

    let url = validate_api_url(&format!("{base}/client/mod/players/lookup"))?;
    let client = shared_http_client()?;
    let res = client
        .post(url)
        .bearer_auth(token)
        .json(&serde_json::json!({ "uuids": batch }))
        .send()
        .map_err(|e| classify_reqwest_error("Could not query verified Maple players", &e))?;
    let parsed: VerifiedPlayersResponse = read_json_response(res)?;
    let now_secs = now_unix_secs();

    let mut players = HashMap::new();
    for (k, v) in parsed.players {
        let norm_key = k.replace('-', "").trim().to_ascii_lowercase();
        let resolved_role = v
            .rank
            .as_deref()
            .or(v.role.as_deref())
            .or_else(|| {
                v.primary_role
                    .as_ref()
                    .and_then(|pr| pr.slug.as_deref().or(pr.id.as_deref()))
            })
            .and_then(canonical_badge_entry)
            .map(|b| b.id);
        let badges: Vec<MapleBadgeInfo> = v
            .badges
            .into_iter()
            .filter_map(|b| normalize_wire_badge(b, now_secs))
            .collect();
        let explicit_equipped_badge = v
            .equipped_badge
            .and_then(|b| normalize_wire_badge(b, now_secs))
            .filter(|b| !matches!(b.category.as_str(), "role" | "staff" | "subscription"))
            .or_else(|| {
                if let Some(ref wanted_id) = v.equipped_badge_id {
                    let clean = wanted_id.trim();
                    if clean.is_empty() {
                        return None;
                    }
                    return badges
                        .iter()
                        .find(|b| {
                            b.equipped
                                && b.id.eq_ignore_ascii_case(clean)
                                && !matches!(b.category.as_str(), "role" | "staff" | "subscription")
                        })
                        .cloned();
                }
                None
            });
        let equipped_badge_id = explicit_equipped_badge
            .as_ref()
            .map(|b| b.id.clone())
            .or_else(|| v.equipped_badge_id.filter(|s| !s.trim().is_empty()));
        let equipped_cosmetics = normalize_cosmetic_items(v.equipped_cosmetics)
            .into_iter()
            .map(|mut c| {
                c.equipped = true;
                c
            })
            .collect();
        players.insert(
            norm_key,
            ModVerifiedPlayerInfo {
                minecraft_uuid: v.minecraft_uuid,
                username: v.username,
                maple_verified: v.maple_verified,
                maple_plus_active: v.maple_plus_active,
                maple_plus_plan_id: v.maple_plus_plan_id,
                role: resolved_role,
                equipped_badge_id,
                equipped_badge: explicit_equipped_badge,
                badges,
                equipped_cosmetics,
            },
        );
    }

    Ok(VerifiedPlayersLookupResult {
        verified_uuids: parsed.verified_uuids,
        active_uuids: parsed.active_uuids,
        players,
    })
}

/// Queries `POST /api/v1/client/mod/players/lookup` using a scoped read-only `mpl_md_*` token
/// (or launcher session token when in direct unit-test harnesses). Returns BOTH verified UUIDs
/// and full verified player rendering metadata (`badges` + `equippedCosmetics`).
pub fn lookup_verified_players(
    base: &str,
    mod_or_access_token: Option<&str>,
    uuids: &[String],
) -> Result<VerifiedPlayersLookupResult, String> {
    let Some(token) = mod_or_access_token.map(str::trim).filter(|t| !t.is_empty()) else {
        return Ok(VerifiedPlayersLookupResult::default());
    };
    lookup_verified_players_err(base, Some(token), uuids).map_err(Into::into)
}

pub fn query_verified_players(
    base: &str,
    mod_or_access_token: Option<&str>,
    uuids: &[String],
) -> Result<Vec<String>, String> {
    lookup_verified_players(base, mod_or_access_token, uuids).map(|r| r.verified_uuids)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;
    use std::net::TcpListener;
    use std::sync::atomic::{AtomicUsize, Ordering};

    fn sample_snapshot() -> MapleAccountSnapshot {
        MapleAccountSnapshot {
            signed_in: true,
            website_url: DEFAULT_WEBSITE_URL.to_string(),
            account_id: Some("maple-1".to_string()),
            username: Some("Steve".to_string()),
            minecraft_uuid: Some("0123456789abcdef0123456789abcdef".to_string()),
            skin_url: Some(
                "https://mc-heads.net/avatar/0123456789abcdef0123456789abcdef/96".to_string(),
            ),
            skin_variant: Some("classic".to_string()),
            minecraft_verified: true,
            verified_badge: true,
            role: Some("developer".to_string()),
            badges: vec!["developer".to_string(), "creator_partner".to_string()],
            badge_details: normalize_badges(Some("developer"), &["creator_partner".to_string()]),
            discord: MapleDiscordLink {
                linked: true,
                discord_id: Some("12345".to_string()),
                username: Some("steve#0".to_string()),
                linked_at: None,
            },
            entitlement: MapleEntitlement {
                maple_plus: true,
                tier: "maple_plus".to_string(),
                plan_id: Some("12m".to_string()),
                expires_at: Some("2099-01-01T00:00:00Z".to_string()),
                badge: "maple_plus".to_string(),
            },
            maple_plus_plan_id: Some("12m".to_string()),
            maple_plus_expires_at_iso: Some("2099-01-01T00:00:00Z".to_string()),
            beta_access: true,
            shards_balance: 500,
            pending_shards_balance: 0,
            cosmetics: vec![
                MapleCosmeticItem {
                    id: "maple-cape-autumn".to_string(),
                    cosmetic_id: Some("maple-cape-autumn".to_string()),
                    kind: "cloaks".to_string(),
                    name: "Autumn Cape".to_string(),
                    cosmetic_name: Some("Autumn Cape".to_string()),
                    equipped: true,
                    texture_url: None,
                    model_format: Some("bbmodel".to_string()),
                    asset_version: Some("v1".to_string()),
                    model_url: None,
                    model_sha256: None,
                    texture_sha256: None,
                    granted_at_iso: None,
                    animation: None,
                    metadata: None,
                    ..Default::default()
                },
                MapleCosmeticItem {
                    id: "maple-wings-frost".to_string(),
                    cosmetic_id: Some("maple-wings-frost".to_string()),
                    kind: "wings".to_string(),
                    name: "Frost Wings".to_string(),
                    cosmetic_name: Some("Frost Wings".to_string()),
                    equipped: false,
                    texture_url: None,
                    model_format: None,
                    asset_version: None,
                    model_url: None,
                    model_sha256: None,
                    texture_sha256: None,
                    granted_at_iso: None,
                    animation: None,
                    metadata: None,
                    ..Default::default()
                },
            ],
            synced_settings: None,
            optional_maple_account: None,
            synced_at: None,
            message: None,
        }
    }

    fn backend_snapshot_json() -> String {
        serde_json::json!({
            "signedIn": true,
            "websiteUrl": "https://mapleclient.net",
            "minecraftUuid": "0123456789abcdef0123456789abcdef",
            "minecraftUsername": "Steve",
            "username": "Steve",
            "skinUrl": "https://mc-heads.net/avatar/0123456789abcdef0123456789abcdef/96",
            "skinVariant": "classic",
            "minecraftVerified": true,
            "verifiedBadge": true,
            "accountId": "maple-1",
            "role": "developer",
            "discord": { "linked": true, "discordId": "12345", "username": "steve#0", "linkedAt": null },
            "entitlement": {
                "maplePlus": true,
                "tier": "maple_plus",
                "planId": "12m",
                "expiresAt": "2099-01-01T00:00:00Z",
                "badge": "maple_plus"
            },
            "maplePlus": true,
            "maplePlusPlanId": "12m",
            "maplePlusExpiresAtIso": "2099-01-01T00:00:00Z",
            "betaAccess": true,
            "shardsBalance": 500,
            "pendingShardsBalance": 25,
            "cosmetics": [
                { "id": "maple-cape-autumn", "cosmeticId": "maple-cape-autumn", "kind": "cloaks", "name": "Autumn Cape", "cosmeticName": "Autumn Cape", "equipped": true, "textureUrl": null }
            ],
            "badges": [
                { "id": "developer", "name": "Developer", "category": "staff", "colorHex": "#3B82F6", "colorToken": "blue", "iconKey": "code", "priority": 40, "source": "system_role", "equipped": true, "expiresAtIso": null },
                { "id": "creator_partner", "name": "Creator Partner", "category": "partner", "colorHex": "#A855F7", "colorToken": "purple", "iconKey": "video", "priority": 60, "source": "admin_grant", "equipped": true, "expiresAtIso": null },
                { "id": "spoofed_role", "name": "Fake", "category": "unknown", "colorHex": "#000000", "colorToken": "x", "iconKey": "x", "priority": 1, "source": "admin_grant", "equipped": true, "expiresAtIso": null }
            ],
            "syncedAt": "2026-12-11T00:00:00Z"
        }).to_string()
    }

    fn read_http_request(stream: &mut std::net::TcpStream) -> (String, String, String) {
        let mut reader = std::io::BufReader::new(stream);
        let mut line = String::new();
        let _ = reader.read_line(&mut line);
        let mut auth = String::new();
        let mut content_len = 0usize;
        loop {
            let mut h = String::new();
            if reader.read_line(&mut h).is_err() || h.trim().is_empty() {
                break;
            }
            if let Some((k, v)) = h.split_once(':') {
                if k.trim().eq_ignore_ascii_case("authorization") {
                    auth = v.trim().to_string();
                } else if k.trim().eq_ignore_ascii_case("content-length") {
                    content_len = v.trim().parse().unwrap_or(0);
                }
            }
        }
        let mut body = String::new();
        if content_len > 0 {
            let mut buf = vec![0u8; content_len];
            let _ = reader.read_exact(&mut buf);
            body = String::from_utf8_lossy(&buf).to_string();
        }
        (line.trim().to_string(), auth, body)
    }

    fn write_http_json(stream: &mut std::net::TcpStream, status: &str, body: &str) {
        let resp = format!(
            "HTTP/1.1 {status}\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
            body.len()
        );
        let _ = stream.write_all(resp.as_bytes());
        let _ = stream.flush();
    }

    #[test]
    fn rejects_non_https_or_untrusted_backend_urls() {
        assert!(validate_api_url("http://mapleclient.net/api/v1").is_err());
        assert!(validate_api_url("https://evil.example.com/api/v1").is_err());
        assert!(validate_api_url("https://user:pass@mapleclient.net/api/v1").is_err());
        assert!(validate_api_url("https://mapleclient.net/api/v1").is_ok());
        assert!(validate_api_url("https://api.mapleclient.net/v1").is_ok());
    }

    #[test]
    fn mod_payload_never_exposes_tokens_and_filters_equipped_cosmetics() {
        let session = MapleSession {
            access_token: "mpl_la_secret_access".to_string(),
            refresh_token: Some("mpl_lr_secret_refresh".to_string()),
            mod_token: Some("mpl_md_secret_mod".to_string()),
            mod_token_expires_at_epoch: None,
            expires_at_epoch: None,
            refresh_expires_at_epoch: None,
            snapshot: sample_snapshot(),
        };

        let payload = build_mod_payload_at(Some(&session), None, 1_700_000_000);
        let serialized = serde_json::to_string(&payload).unwrap();
        assert!(!serialized.contains("mpl_la_secret_access"));
        assert!(!serialized.contains("mpl_lr_secret_refresh"));
        assert!(!serialized.contains("mpl_md_secret_mod"));
        assert!(payload.verified_player);
        assert!(payload.maple_plus);
        assert_eq!(payload.role.as_deref(), Some("developer"));
        assert_eq!(payload.badges.len(), 2);
        assert_eq!(payload.badges[0].color_hex, "#3B82F6");
        assert_eq!(payload.badges[1].id, "creator_partner");
        assert_eq!(payload.badges[1].color_hex, "#A855F7");
        assert_eq!(payload.cosmetics.len(), 1);
        assert_eq!(payload.cosmetics[0].id, "maple-cape-autumn");
    }

    #[test]
    fn expired_or_unparseable_maple_plus_fails_closed() {
        let now = parse_rfc3339_epoch_secs("2026-12-01T00:00:00Z").unwrap();
        let expired = MapleEntitlement {
            maple_plus: true,
            tier: "maple_plus".to_string(),
            plan_id: Some("3m".to_string()),
            expires_at: Some("2026-11-30T23:59:59Z".to_string()),
            badge: "maple_plus".to_string(),
        };
        assert!(!is_entitlement_active_at(&expired, now));

        let invalid = MapleEntitlement {
            maple_plus: true,
            tier: "maple_plus".to_string(),
            plan_id: None,
            expires_at: Some("not-a-date".to_string()),
            badge: "maple_plus".to_string(),
        };
        assert!(!is_entitlement_active_at(&invalid, now));

        let active = MapleEntitlement {
            maple_plus: true,
            tier: "maple_plus".to_string(),
            plan_id: Some("12m".to_string()),
            expires_at: Some("2027-01-01T00:00:00Z".to_string()),
            badge: "maple_plus".to_string(),
        };
        assert!(is_entitlement_active_at(&active, now));
    }

    #[test]
    fn role_and_partner_badges_map_strictly_to_backend_colors() {
        let badges = normalize_badges(
            Some("Owner"),
            &[
                "Manager".to_string(),
                "Admin".to_string(),
                "Developer".to_string(),
                "Maple Team".to_string(),
                "Creator Partner".to_string(),
                "Server Partner".to_string(),
                "Maple+".to_string(),
                "SuperHacker".to_string(),
            ],
        );
        let mapped: Vec<(&str, &str)> = badges
            .iter()
            .map(|b| (b.id.as_str(), b.color_hex.as_str()))
            .collect();
        assert_eq!(
            mapped,
            vec![
                ("owner", "#EF4444"),
                ("manager", "#EF4444"),
                ("admin", "#EF4444"),
                ("developer", "#3B82F6"),
                ("maple_team", "#22C55E"),
                ("creator_partner", "#A855F7"),
                ("server_partner", "#F59E0B"),
                ("maple_plus", "#E25303"),
            ]
        );
    }

    #[test]
    fn exchanges_minecraft_token_and_rotates_refresh_with_reuse_detection() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");
        let snap_json = backend_snapshot_json();
        let server = std::thread::spawn(move || {
            for i in 0..2 {
                let (mut stream, _) = listener.accept().unwrap();
                let (req_line, _auth, body) = read_http_request(&mut stream);
                if i == 0 {
                    assert!(req_line.starts_with("POST /client/auth/exchange"));
                    assert!(body.contains("mc-secret-token"));
                    let payload = format!(
                        r#"{{"accessToken":"mpl_la_1","refreshToken":"mpl_lr_1","accessExpiresAtIso":"2099-01-01T00:15:00Z","refreshExpiresAtIso":"2099-02-01T00:00:00Z","tokenType":"Bearer","snapshot":{snap_json}}}"#
                    );
                    write_http_json(&mut stream, "200 OK", &payload);
                } else {
                    assert!(req_line.starts_with("POST /client/auth/refresh"));
                    write_http_json(
                        &mut stream,
                        "401 Unauthorized",
                        r#"{"error":"Refresh token reuse detected","code":"REFRESH_TOKEN_REUSE_DETECTED","status":401}"#,
                    );
                }
            }
        });

        let store = MemoryMapleStore::default();
        let session =
            exchange_minecraft_session(&base, "mc-secret-token", Some("Test PC"), &store).unwrap();
        assert_eq!(session.access_token, "mpl_la_1");
        assert_eq!(store.load().unwrap().as_deref(), Some("mpl_lr_1"));
        assert_eq!(session.snapshot.pending_shards_balance, 25);
        assert_eq!(session.snapshot.badge_details.len(), 2);

        let err = refresh_session_with_token_err(&base, "mpl_lr_1", &store).unwrap_err();
        assert!(err.is_reuse_detected());
        assert!(store.load().unwrap().is_none());
        server.join().unwrap();
    }

    #[test]
    fn mints_mod_token_and_fetches_multiplayer_badges_and_cosmetics() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");
        let state = MapleAuthState::default();
        state.set_session(MapleSession {
            access_token: "mpl_la_owner".to_string(),
            refresh_token: Some("mpl_lr_owner".to_string()),
            mod_token: None,
            mod_token_expires_at_epoch: None,
            expires_at_epoch: Some(now_unix_secs() + 600),
            refresh_expires_at_epoch: None,
            snapshot: sample_snapshot(),
        });
        let hits = Arc::new(AtomicUsize::new(0));
        let hits_srv = hits.clone();
        let server = std::thread::spawn(move || {
            for _ in 0..2 {
                let (mut stream, _) = listener.accept().unwrap();
                let (req_line, auth, _body) = read_http_request(&mut stream);
                hits_srv.fetch_add(1, Ordering::SeqCst);
                if req_line.starts_with("POST /client/auth/mod-token") {
                    assert_eq!(auth, "Bearer mpl_la_owner");
                    write_http_json(
                        &mut stream,
                        "200 OK",
                        r#"{"ok":true,"accessToken":"mpl_md_scoped","tokenType":"Bearer","scope":"mod","scopes":["mod:read"],"accessExpiresAtIso":"2099-01-01T00:15:00Z"}"#,
                    );
                } else if req_line.starts_with("POST /client/mod/players/lookup") {
                    assert_eq!(auth, "Bearer mpl_md_scoped");
                    let body = serde_json::json!({
                        "verifiedUuids": ["aaaaaaaa000011112222333344445555"],
                        "players": {
                            "aaaaaaaa000011112222333344445555": {
                                "minecraftUuid": "aaaaaaaa000011112222333344445555",
                                "username": "Buddy",
                                "mapleVerified": true,
                                "maplePlusActive": true,
                                "maplePlusPlanId": "6m",
                                "badges": [{
                                    "id": "creator_partner",
                                    "name": "Creator Partner",
                                    "category": "partner",
                                    "colorHex": "#A855F7",
                                    "colorToken": "purple",
                                    "iconKey": "video",
                                    "priority": 60,
                                    "source": "admin_grant",
                                    "equipped": true,
                                    "expiresAtIso": null
                                }],
                                "equippedCosmetics": [{
                                    "id": "cape-2",
                                    "kind": "cloaks",
                                    "name": "Sky Cloak",
                                    "equipped": true,
                                    "textureUrl": null
                                }]
                            }
                        }
                    })
                    .to_string();
                    write_http_json(&mut stream, "200 OK", &body);
                }
            }
        });

        let store = MemoryMapleStore::default();
        let mod_tok = ensure_mod_token(&state, &base, &store).unwrap();
        assert_eq!(mod_tok, "mpl_md_scoped");

        let lookup = lookup_verified_players(
            &base,
            Some(&mod_tok),
            &["aaaaaaaa-0000-1111-2222-333344445555".to_string()],
        )
        .unwrap();
        assert_eq!(
            lookup.verified_uuids,
            vec!["aaaaaaaa000011112222333344445555".to_string()]
        );
        let buddy = lookup
            .players
            .get("aaaaaaaa000011112222333344445555")
            .unwrap();
        assert_eq!(buddy.username.as_deref(), Some("Buddy"));
        assert_eq!(buddy.badges[0].color_hex, "#A855F7");
        assert_eq!(buddy.equipped_cosmetics[0].name, "Sky Cloak");
        assert_eq!(hits.load(Ordering::SeqCst), 2);
        server.join().unwrap();
    }

    #[test]
    fn execute_with_refresh_refreshes_once_on_401_and_retries() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");
        let snap_json = backend_snapshot_json();
        let hits = Arc::new(AtomicUsize::new(0));
        let hits_srv = hits.clone();

        let server = std::thread::spawn(move || {
            for _ in 0..3 {
                let (mut stream, _) = listener.accept().unwrap();
                let (req_line, auth, _) = read_http_request(&mut stream);
                hits_srv.fetch_add(1, Ordering::SeqCst);
                if req_line.starts_with("GET /launcher/me") && auth == "Bearer stale-access" {
                    write_http_json(
                        &mut stream,
                        "401 Unauthorized",
                        r#"{"error":"expired","code":"UNAUTHORIZED"}"#,
                    );
                } else if req_line.starts_with("POST /client/auth/refresh") {
                    let body = format!(
                        r#"{{"accessToken":"fresh-access","refreshToken":"fresh-refresh","accessExpiresAtIso":"2099-01-01T01:00:00Z","snapshot":{snap_json}}}"#
                    );
                    write_http_json(&mut stream, "200 OK", &body);
                } else if req_line.starts_with("GET /launcher/me") && auth == "Bearer fresh-access"
                {
                    write_http_json(
                        &mut stream,
                        "200 OK",
                        &format!(r#"{{"snapshot":{snap_json}}}"#),
                    );
                }
            }
        });

        let state = MapleAuthState::default();
        state.set_session(MapleSession {
            access_token: "stale-access".to_string(),
            refresh_token: Some("old-refresh".to_string()),
            mod_token: None,
            mod_token_expires_at_epoch: None,
            expires_at_epoch: None,
            refresh_expires_at_epoch: None,
            snapshot: sample_snapshot(),
        });
        let store = MemoryMapleStore::default();
        let synced =
            execute_with_refresh(&state, &base, &store, |s| sync_account_err(&base, s)).unwrap();
        assert!(synced.signed_in);
        assert_eq!(store.load().unwrap().as_deref(), Some("fresh-refresh"));
        assert_eq!(hits.load(Ordering::SeqCst), 3);
        server.join().unwrap();
    }

    #[test]
    fn parses_openapi_and_documented_wire_aliases_for_transactions_settings_and_cosmetics() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");
        let snap_json = backend_snapshot_json();
        let server = std::thread::spawn(move || {
            for i in 0..3 {
                let (mut stream, _) = listener.accept().unwrap();
                let (req_line, _auth, _body) = read_http_request(&mut stream);
                if i == 0 {
                    assert!(req_line.starts_with("GET /launcher/transactions"));
                    write_http_json(
                        &mut stream,
                        "200 OK",
                        r#"{"transactions":[{"id":"tx-1","amount":1200,"reason":"Starter bundle","entryType":"credit","balanceAfter":1200,"referenceId":"tbx-1","createdAtIso":"2026-12-11T00:00:00Z"}]}"#,
                    );
                } else if i == 1 {
                    assert!(req_line.starts_with("POST /client/cosmetics/refresh"));
                    write_http_json(
                        &mut stream,
                        "200 OK",
                        &format!(r#"{{"snapshot":{snap_json}}}"#),
                    );
                } else {
                    assert!(req_line.starts_with("POST /client/cosmetics/refresh"));
                    write_http_json(
                        &mut stream,
                        "200 OK",
                        r#"{"ownedCosmetics":[{"cosmeticId":"halo-1","kind":"hats","cosmeticName":"Maple Halo","equipped":true}]}"#,
                    );
                }
            }
        });

        let session = MapleSession {
            access_token: "mpl_la_test".to_string(),
            refresh_token: None,
            mod_token: None,
            mod_token_expires_at_epoch: None,
            expires_at_epoch: None,
            refresh_expires_at_epoch: None,
            snapshot: sample_snapshot(),
        };

        let txs = fetch_transactions_err(&base, &session).unwrap();
        assert_eq!(txs.len(), 1);
        assert_eq!(txs[0].created_at, "2026-12-11T00:00:00Z");

        let from_snap = refresh_cosmetics_err(&base, &session).unwrap();
        assert_eq!(from_snap.cosmetics.len(), 1);
        assert_eq!(from_snap.cosmetics[0].id, "maple-cape-autumn");

        let from_owned = refresh_cosmetics_err(&base, &session).unwrap();
        assert_eq!(from_owned.cosmetics.len(), 1);
        assert_eq!(from_owned.cosmetics[0].id, "halo-1");
        assert_eq!(from_owned.cosmetics[0].name, "Maple Halo");

        let wire_aliases: AuthExchangeResponse = serde_json::from_str(
            r#"{"accessToken":"mpl_la_2","expiresInSec":900,"snapshot":{"userId":"u-9","username":"Aliased","syncedSettings":{"reduceMotion":true,"updatedAtIso":"2026-12-11T01:00:00Z"},"syncedAtIso":"2026-12-11T01:00:00Z"}}"#,
        )
        .unwrap();
        let aliased = session_from_exchange(wire_aliases, None, 1_700_000_000).unwrap();
        assert_eq!(aliased.expires_at_epoch, Some(1_700_000_900));
        assert_eq!(aliased.snapshot.account_id.as_deref(), Some("u-9"));
        assert_eq!(
            aliased.snapshot.synced_at.as_deref(),
            Some("2026-12-11T01:00:00Z")
        );
        assert_eq!(
            aliased
                .snapshot
                .synced_settings
                .and_then(|s| s.updated_at)
                .as_deref(),
            Some("2026-12-11T01:00:00Z")
        );
        server.join().unwrap();
    }

    #[test]
    fn renews_mod_token_proactively_when_within_leeway_and_rotates_expired_launcher_token() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");
        let snap_json = backend_snapshot_json();
        let now = now_unix_secs();

        let server = std::thread::spawn(move || {
            for _ in 0..2 {
                let (mut stream, _) = listener.accept().unwrap();
                let (req_line, auth, body) = read_http_request(&mut stream);
                if req_line.starts_with("POST /client/auth/refresh") {
                    assert!(body.contains("mpl_lr_old"));
                    let payload = format!(
                        r#"{{"accessToken":"mpl_la_rotated","refreshToken":"mpl_lr_rotated","accessExpiresAtIso":"2099-01-01T00:15:00Z","snapshot":{snap_json}}}"#
                    );
                    write_http_json(&mut stream, "200 OK", &payload);
                } else if req_line.starts_with("POST /client/auth/mod-token") {
                    assert_eq!(auth, "Bearer mpl_la_rotated");
                    write_http_json(
                        &mut stream,
                        "200 OK",
                        r#"{"ok":true,"accessToken":"mpl_md_fresh_proactive","tokenType":"Bearer","scope":"mod","scopes":["mod:read"],"accessExpiresAtIso":"2099-01-01T00:30:00Z"}"#,
                    );
                } else {
                    panic!("Unexpected request: {req_line}");
                }
            }
        });

        let state = MapleAuthState::default();
        state.set_session(MapleSession {
            access_token: "mpl_la_expired".to_string(),
            refresh_token: Some("mpl_lr_old".to_string()),
            mod_token: Some("mpl_md_near_expiry".to_string()),
            mod_token_expires_at_epoch: Some(now + 15),
            expires_at_epoch: Some(now.saturating_sub(5)),
            refresh_expires_at_epoch: None,
            snapshot: sample_snapshot(),
        });
        let store = MemoryMapleStore::default();
        store.save("mpl_lr_old").unwrap();

        match renew_mod_token_for_bridge(&state, &base, &store, None) {
            ModTokenRenewalOutcome::Ready { token, .. } => {
                assert_eq!(token, "mpl_md_fresh_proactive");
            }
            other => panic!("Expected Ready, got {other:?}"),
        }

        assert_eq!(store.load().unwrap().as_deref(), Some("mpl_lr_rotated"));
        let sess = state.session.lock().unwrap().clone().unwrap();
        assert_eq!(sess.access_token, "mpl_la_rotated");
        assert_eq!(sess.mod_token.as_deref(), Some("mpl_md_fresh_proactive"));
        assert!(sess.is_mod_token_valid_at(now));
        server.join().unwrap();
    }

    #[test]
    fn mod_token_renewal_single_flight_dedupes_and_cooldown_prevents_spam() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");
        let mint_hits = Arc::new(AtomicUsize::new(0));
        let mint_hits_srv = mint_hits.clone();

        let server = std::thread::spawn(move || {
            for i in 0..2 {
                let (mut stream, _) = listener.accept().unwrap();
                let (req_line, auth, _) = read_http_request(&mut stream);
                assert!(req_line.starts_with("POST /client/auth/mod-token"));
                assert_eq!(auth, "Bearer mpl_la_active");
                mint_hits_srv.fetch_add(1, Ordering::SeqCst);
                if i == 0 {
                    std::thread::sleep(Duration::from_millis(60));
                    write_http_json(
                        &mut stream,
                        "200 OK",
                        r#"{"accessToken":"mpl_md_deduped","accessExpiresAtIso":"2099-01-01T00:30:00Z"}"#,
                    );
                } else {
                    write_http_json(
                        &mut stream,
                        "503 Service Unavailable",
                        r#"{"error":"busy"}"#,
                    );
                }
            }
        });

        let now = now_unix_secs();
        let state = Arc::new(MapleAuthState::default());
        state.set_session(MapleSession {
            access_token: "mpl_la_active".to_string(),
            refresh_token: Some("mpl_lr_active".to_string()),
            mod_token: Some("mpl_md_stale".to_string()),
            mod_token_expires_at_epoch: Some(now + 600),
            expires_at_epoch: Some(now + 600),
            refresh_expires_at_epoch: None,
            snapshot: sample_snapshot(),
        });
        let store = Arc::new(MemoryMapleStore::default());

        let mut threads = Vec::new();
        for _ in 0..4 {
            let s = state.clone();
            let b = base.clone();
            let st = store.clone();
            threads.push(std::thread::spawn(move || {
                renew_mod_token_for_bridge(&s, &b, st.as_ref(), Some("mpl_md_stale"))
            }));
        }
        for th in threads {
            match th.join().unwrap() {
                ModTokenRenewalOutcome::Ready { token, .. } => {
                    assert_eq!(token, "mpl_md_deduped");
                }
                other => panic!("Expected Ready, got {other:?}"),
            }
        }
        assert_eq!(mint_hits.load(Ordering::SeqCst), 1);

        // Now force a transient 503 failure; immediate retry must hit cooldown without dialing server.
        let first_err =
            renew_mod_token_for_bridge(&state, &base, store.as_ref(), Some("mpl_md_deduped"));
        assert!(matches!(first_err, ModTokenRenewalOutcome::Unavailable(_)));
        assert_eq!(mint_hits.load(Ordering::SeqCst), 2);

        let second_err =
            renew_mod_token_for_bridge(&state, &base, store.as_ref(), Some("mpl_md_deduped"));
        assert!(matches!(second_err, ModTokenRenewalOutcome::Unavailable(_)));
        assert_eq!(mint_hits.load(Ordering::SeqCst), 2);
        server.join().unwrap();
    }

    #[test]
    fn revoked_or_reused_refresh_token_fails_closed_on_mod_token_renewal() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");

        let server = std::thread::spawn(move || {
            for _ in 0..2 {
                let (mut stream, _) = listener.accept().unwrap();
                let (req_line, _, _) = read_http_request(&mut stream);
                if req_line.starts_with("POST /client/auth/mod-token") {
                    write_http_json(&mut stream, "401 Unauthorized", r#"{"error":"revoked"}"#);
                } else if req_line.starts_with("POST /client/auth/refresh") {
                    write_http_json(
                        &mut stream,
                        "401 Unauthorized",
                        r#"{"error":"Reuse detected","code":"REFRESH_TOKEN_REUSE_DETECTED"}"#,
                    );
                } else {
                    panic!("Unexpected request: {req_line}");
                }
            }
        });

        let now = now_unix_secs();
        let state = MapleAuthState::default();
        state.set_session(MapleSession {
            access_token: "mpl_la_revoked".to_string(),
            refresh_token: Some("mpl_lr_reused".to_string()),
            mod_token: Some("mpl_md_old".to_string()),
            mod_token_expires_at_epoch: Some(now + 300),
            expires_at_epoch: Some(now + 300),
            refresh_expires_at_epoch: None,
            snapshot: sample_snapshot(),
        });
        let store = MemoryMapleStore::default();
        store.save("mpl_lr_reused").unwrap();

        let outcome = renew_mod_token_for_bridge(&state, &base, &store, Some("mpl_md_old"));
        assert!(matches!(outcome, ModTokenRenewalOutcome::Unauthorized(_)));
        assert!(store.load().unwrap().is_none());
        assert!(state.session.lock().unwrap().is_none());
        assert!(!state.snapshot().signed_in);
        server.join().unwrap();
    }

    fn read_http_with_headers(
        stream: &mut std::net::TcpStream,
    ) -> (String, HashMap<String, String>, String) {
        let mut reader = std::io::BufReader::new(stream);
        let mut line = String::new();
        let _ = reader.read_line(&mut line);
        let mut headers = HashMap::new();
        let mut content_len = 0usize;
        loop {
            let mut h = String::new();
            if reader.read_line(&mut h).is_err() || h.trim().is_empty() {
                break;
            }
            if let Some((k, v)) = h.split_once(':') {
                let lk = k.trim().to_ascii_lowercase();
                let val = v.trim().to_string();
                if lk == "content-length" {
                    content_len = val.parse().unwrap_or(0);
                }
                headers.insert(lk, val);
            }
        }
        let mut body = String::new();
        if content_len > 0 {
            let mut buf = vec![0u8; content_len];
            let _ = reader.read_exact(&mut buf);
            body = String::from_utf8_lossy(&buf).to_string();
        }
        (line.trim().to_string(), headers, body)
    }

    #[test]
    fn pkce_handoff_uses_launcher_handoff_route_and_enforces_state_and_cancel() {
        let (auth_url, pending, listener) = begin_pkce_browser_handoff_with_label(
            "https://staging.mapleclient.net",
            Some("Rig-Test"),
        )
        .unwrap();
        let parsed = Url::parse(&auth_url).unwrap();
        assert_eq!(parsed.path(), "/auth/launcher-handoff");
        let params: HashMap<String, String> = parsed
            .query_pairs()
            .map(|(k, v)| (k.to_string(), v.to_string()))
            .collect();
        assert_eq!(
            params.get("state").map(String::as_str),
            Some(pending.state.as_str())
        );
        assert_eq!(
            params.get("device_label").map(String::as_str),
            Some("Rig-Test")
        );
        assert_eq!(
            params.get("code_challenge_method").map(String::as_str),
            Some("S256")
        );
        assert_eq!(
            params.get("redirect_uri").map(String::as_str),
            Some(pending.redirect_uri.as_str())
        );

        let port = Url::parse(&pending.redirect_uri).unwrap().port().unwrap();
        let expected_state = pending.state.clone();
        let cancel = Arc::new(AtomicBool::new(false));
        let handle = std::thread::spawn(move || {
            wait_for_pkce_callback(listener, &expected_state, &cancel, Duration::from_secs(3))
        });

        // Wrong state must be rejected cleanly with HTTP 400 and fail closed.
        let mut bad_stream = std::net::TcpStream::connect(format!("127.0.0.1:{port}")).unwrap();
        let req = format!(
            "GET /callback?code=evil-code&state=wrong-state HTTP/1.1\r\nHost: 127.0.0.1:{port}\r\nConnection: close\r\n\r\n"
        );
        bad_stream.write_all(req.as_bytes()).unwrap();
        let mut bad_resp = String::new();
        let _ = std::io::Read::read_to_string(&mut bad_stream, &mut bad_resp);
        assert!(bad_resp.starts_with("HTTP/1.1 400"));
        let err = handle.join().unwrap().unwrap_err();
        assert!(
            err.to_ascii_lowercase().contains("state mismatch")
                || err.to_ascii_lowercase().contains("failed")
        );

        // Matching state + error=access_denied must fail cleanly as cancelled.
        let (_, pending2, listener2) =
            begin_pkce_browser_handoff("https://mapleclient.net").unwrap();
        let port2 = Url::parse(&pending2.redirect_uri).unwrap().port().unwrap();
        let cancel2 = Arc::new(AtomicBool::new(false));
        let st2 = pending2.state.clone();
        let handle2 = std::thread::spawn(move || {
            wait_for_pkce_callback(listener2, &st2, &cancel2, Duration::from_secs(3))
        });
        let mut cancel_stream = std::net::TcpStream::connect(format!("127.0.0.1:{port2}")).unwrap();
        let req2 = format!(
            "GET /callback?error=access_denied&state={} HTTP/1.1\r\nHost: 127.0.0.1:{port2}\r\nConnection: close\r\n\r\n",
            pending2.state
        );
        cancel_stream.write_all(req2.as_bytes()).unwrap();
        let err2 = handle2.join().unwrap().unwrap_err();
        assert!(err2.to_ascii_lowercase().contains("cancelled"));

        // Valid code + matching state succeeds.
        let (_, pending3, listener3) =
            begin_pkce_browser_handoff("https://mapleclient.net").unwrap();
        let port3 = Url::parse(&pending3.redirect_uri).unwrap().port().unwrap();
        let cancel3 = Arc::new(AtomicBool::new(false));
        let st3 = pending3.state.clone();
        let handle3 = std::thread::spawn(move || {
            wait_for_pkce_callback(listener3, &st3, &cancel3, Duration::from_secs(3))
        });
        let mut ok_stream = std::net::TcpStream::connect(format!("127.0.0.1:{port3}")).unwrap();
        let req3 = format!(
            "GET /callback?code=auth-code-123&state={} HTTP/1.1\r\nHost: 127.0.0.1:{port3}\r\nConnection: close\r\n\r\n",
            pending3.state
        );
        ok_stream.write_all(req3.as_bytes()).unwrap();
        assert_eq!(handle3.join().unwrap().unwrap(), "auth-code-123");
    }

    #[test]
    fn parent_launcher_refresh_clears_stale_derived_mod_token_unless_reissued() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");
        let snap_json = backend_snapshot_json();
        let server = std::thread::spawn(move || {
            // The session below is already expired locally, so the client refreshes first (1) and then
            // syncs with the rotated token (2); the expired token is never sent.
            for _ in 0..2 {
                let (mut stream, _) = listener.accept().unwrap();
                let (req_line, headers, _) = read_http_with_headers(&mut stream);
                let auth = headers
                    .get("authorization")
                    .map(String::as_str)
                    .unwrap_or("");
                if req_line.starts_with("GET /launcher/me") && auth == "Bearer mpl_la_expired" {
                    write_http_json(
                        &mut stream,
                        "401 Unauthorized",
                        r#"{"error":"expired","code":"UNAUTHORIZED"}"#,
                    );
                } else if req_line.starts_with("POST /client/auth/refresh") {
                    let payload = format!(
                        r#"{{"accessToken":"mpl_la_rotated","refreshToken":"mpl_lr_rotated","accessExpiresAtIso":"2099-01-01T00:30:00Z","refreshExpiresAtIso":"2099-02-01T00:00:00Z","tokenType":"Bearer","account":{snap_json},"snapshot":{snap_json}}}"#
                    );
                    write_http_json(&mut stream, "200 OK", &payload);
                } else if req_line.starts_with("GET /launcher/me")
                    && auth == "Bearer mpl_la_rotated"
                {
                    write_http_json(
                        &mut stream,
                        "200 OK",
                        &format!(r#"{{"snapshot":{snap_json}}}"#),
                    );
                }
            }
        });

        let now = now_unix_secs();
        let state = MapleAuthState::default();
        state.set_session(MapleSession {
            access_token: "mpl_la_expired".to_string(),
            refresh_token: Some("mpl_lr_old".to_string()),
            mod_token: Some("mpl_md_invalidated_by_rotation".to_string()),
            mod_token_expires_at_epoch: Some(now + 600),
            expires_at_epoch: Some(now.saturating_sub(10)),
            refresh_expires_at_epoch: None,
            snapshot: sample_snapshot(),
        });
        let store = MemoryMapleStore::default();
        let _ =
            execute_with_refresh(&state, &base, &store, |s| sync_account_err(&base, s)).unwrap();
        let updated = state.session.lock().unwrap().clone().unwrap();
        assert_eq!(updated.access_token, "mpl_la_rotated");
        assert!(updated.mod_token.is_none());
        assert!(updated.mod_token_expires_at_epoch.is_none());
        server.join().unwrap();
    }

    #[test]
    fn session_deletion_invalidates_mod_token_and_current_deletion_clears_session() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");
        let server = std::thread::spawn(move || {
            for i in 0..2 {
                let (mut stream, _) = listener.accept().unwrap();
                let (req_line, _, _) = read_http_with_headers(&mut stream);
                if i == 0 {
                    assert!(req_line.starts_with("DELETE /client/auth/sessions/sess-mod-1"));
                    write_http_json(&mut stream, "200 OK", r#"{"revokedCount":1}"#);
                } else {
                    assert!(req_line.starts_with("DELETE /client/auth/sessions/sess-cur-1"));
                    write_http_json(&mut stream, "200 OK", r#"{"revokedCount":1}"#);
                }
            }
        });

        let now = now_unix_secs();
        let state = MapleAuthState::default();
        state.set_session(MapleSession {
            access_token: "mpl_la_1".to_string(),
            refresh_token: Some("mpl_lr_1".to_string()),
            mod_token: Some("mpl_md_1".to_string()),
            mod_token_expires_at_epoch: Some(now + 600),
            expires_at_epoch: Some(now + 600),
            refresh_expires_at_epoch: None,
            snapshot: sample_snapshot(),
        });
        state.record_known_sessions(&[
            MapleClientSessionInfo {
                id: "sess-mod-1".to_string(),
                family_id: "fam-1".to_string(),
                token_scope: "mod".to_string(),
                device_label: "Maple Mod".to_string(),
                created_at_iso: "2026-12-13T00:00:00Z".to_string(),
                last_seen_at_iso: "2026-12-13T00:00:00Z".to_string(),
                access_expires_at_iso: "2026-12-13T00:15:00Z".to_string(),
                refresh_expires_at_iso: "2026-12-13T00:15:00Z".to_string(),
                current: false,
            },
            MapleClientSessionInfo {
                id: "sess-cur-1".to_string(),
                family_id: "fam-1".to_string(),
                token_scope: "launcher".to_string(),
                device_label: "Maple Launcher".to_string(),
                created_at_iso: "2026-12-13T00:00:00Z".to_string(),
                last_seen_at_iso: "2026-12-13T00:00:00Z".to_string(),
                access_expires_at_iso: "2026-12-13T00:15:00Z".to_string(),
                refresh_expires_at_iso: "2026-12-13T01:00:00Z".to_string(),
                current: true,
            },
        ]);
        let store = MemoryMapleStore::default();
        store.save("mpl_lr_1").unwrap();

        revoke_session_with_state_err(&state, &base, &store, "sess-mod-1").unwrap();
        let after_mod_del = state.session.lock().unwrap().clone().unwrap();
        assert!(after_mod_del.mod_token.is_none());
        assert_eq!(store.load().unwrap().as_deref(), Some("mpl_lr_1"));

        revoke_session_with_state_err(&state, &base, &store, "sess-cur-1").unwrap();
        assert!(state.session.lock().unwrap().is_none());
        assert!(store.load().unwrap().is_none());
        server.join().unwrap();
    }

    #[test]
    fn mod_bootstrap_supports_etag_304_cache_preservation_and_fails_closed_without_cache() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");
        let server = std::thread::spawn(move || {
            for i in 0..3 {
                let (mut stream, _) = listener.accept().unwrap();
                let (req_line, headers, _) = read_http_with_headers(&mut stream);
                assert!(req_line.starts_with("GET /client/mod/bootstrap"));
                if i == 0 {
                    assert!(!headers.contains_key("if-none-match"));
                    let body = serde_json::json!({
                        "minecraftUuid": "0123456789abcdef0123456789abcdef",
                        "username": "Steve",
                        "mapleVerified": true,
                        "tokenScope": "mod:read",
                        "scopes": ["mod:read"],
                        "maplePlus": { "active": true, "expiresAtIso": "2099-01-01T00:00:00Z" },
                        "badges": [
                            { "id": "developer", "name": "Developer", "category": "staff", "colorHex": "#3B82F6", "colorToken": "blue", "iconKey": "code", "priority": 40, "source": "system_role", "equipped": true }
                        ],
                        "equippedCosmetics": [
                            { "id": "cape-1", "kind": "cloaks", "name": "Autumn Cape", "modelFormat": "bbmodel", "assetVersion": "v2", "modelUrl": "https://cdn.mapleclient.net/models/cape-1.bbmodel", "modelSha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", "textureUrl": "https://cdn.mapleclient.net/textures/cape-1.png", "textureSha256": "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", "equipped": true }
                        ],
                        "features": { "wardrobe": true, "customCapes": true },
                        "syncedAtIso": "2026-12-11T12:00:00Z"
                    }).to_string();
                    let resp = format!(
                        "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nETag: \"boot-v1\"\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                        body.len()
                    );
                    let _ = stream.write_all(resp.as_bytes());
                } else if i == 1 {
                    assert_eq!(
                        headers.get("if-none-match").map(String::as_str),
                        Some("\"boot-v1\"")
                    );
                    let resp = "HTTP/1.1 304 Not Modified\r\nETag: \"boot-v1\"\r\nConnection: close\r\n\r\n";
                    let _ = stream.write_all(resp.as_bytes());
                } else {
                    let resp = "HTTP/1.1 304 Not Modified\r\nConnection: close\r\n\r\n";
                    let _ = stream.write_all(resp.as_bytes());
                }
            }
        });

        let first = match fetch_mod_bootstrap_err(&base, "mpl_md_1", None).unwrap() {
            ModBootstrapFetchOutcome::Updated { payload, etag } => {
                CachedModBootstrap { payload, etag }
            }
            other => panic!("Expected Updated, got {other:?}"),
        };
        assert_eq!(first.etag.as_deref(), Some("\"boot-v1\""));
        assert!(first.payload.maple_verified);
        assert!(first.payload.maple_plus);
        assert_eq!(first.payload.token_scope.as_deref(), Some("mod:read"));
        assert_eq!(first.payload.features.get("wardrobe"), Some(&true));
        assert_eq!(
            first.payload.equipped_cosmetics[0].model_format.as_deref(),
            Some("bbmodel")
        );
        assert_eq!(
            first.payload.equipped_cosmetics[0].model_sha256.as_deref(),
            Some("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa")
        );

        let second = fetch_mod_bootstrap_err(&base, "mpl_md_1", Some(&first)).unwrap();
        match second {
            ModBootstrapFetchOutcome::NotModified(preserved) => {
                assert_eq!(preserved, first);
            }
            other => panic!("Expected NotModified preserving cache, got {other:?}"),
        }

        // HTTP 304 without existing cache fails closed instead of returning empty data.
        assert!(fetch_mod_bootstrap_err(&base, "mpl_md_1", None).is_err());
        server.join().unwrap();
    }

    #[test]
    fn cosmetic_asset_integrity_validates_sha256_and_rejects_untrusted_or_tampered_assets() {
        let valid_bytes = br#"{"format":"bbmodel","cubes":[]}"#;
        let expected_sha = compute_sha256_hex(valid_bytes);
        assert!(verify_cosmetic_asset_sha256(valid_bytes, &expected_sha).is_ok());
        assert!(verify_cosmetic_asset_sha256(b"tampered", &expected_sha).is_err());
        assert!(verify_cosmetic_asset_sha256(valid_bytes, "not-sha256").is_err());

        // normalize_cosmetic_item clears untrusted hosts or malformed checksums fail-closed.
        let untrusted = normalize_cosmetic_item(MapleCosmeticItem {
            id: "bad-1".to_string(),
            cosmetic_id: None,
            kind: "hats".to_string(),
            name: "Bad Hat".to_string(),
            cosmetic_name: None,
            equipped: true,
            texture_url: Some("https://evil.example/hat.png".to_string()),
            model_format: Some("bbmodel".to_string()),
            asset_version: Some("1".to_string()),
            model_url: Some("https://cdn.mapleclient.net/m.bbmodel".to_string()),
            model_sha256: Some("short-bad-sha".to_string()),
            texture_sha256: None,
            granted_at_iso: None,
            animation: None,
            metadata: None,
            ..Default::default()
        });
        assert!(untrusted.texture_url.is_none());
        assert!(untrusted.model_sha256.is_none());
        assert!(untrusted.model_url.is_none());

        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");
        let expected_hdr = expected_sha.clone();
        let server = std::thread::spawn(move || {
            for i in 0..3 {
                let (mut stream, _) = listener.accept().unwrap();
                let (_req_line, headers, _) = read_http_with_headers(&mut stream);
                if i == 0 {
                    let resp = format!(
                        "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nETag: \"asset-1\"\r\nX-Maple-Asset-Sha256: {expected_hdr}\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                        valid_bytes.len()
                    );
                    let _ = stream.write_all(resp.as_bytes());
                    let _ = stream.write_all(valid_bytes);
                } else if i == 1 {
                    assert_eq!(
                        headers.get("if-none-match").map(String::as_str),
                        Some("\"asset-1\"")
                    );
                    let _ =
                        stream.write_all(b"HTTP/1.1 304 Not Modified\r\nConnection: close\r\n\r\n");
                } else {
                    let tampered = b"evil-tampered-bytes";
                    let resp = format!(
                        "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nX-Maple-Asset-Sha256: {expected_hdr}\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                        tampered.len()
                    );
                    let _ = stream.write_all(resp.as_bytes());
                    let _ = stream.write_all(tampered);
                }
            }
        });

        let downloaded = fetch_verified_cosmetic_asset(
            &base,
            Some("mpl_md_1"),
            "/client/cosmetics/cape-1/model",
            &expected_sha,
            None,
            None,
        )
        .unwrap()
        .unwrap();
        assert_eq!(downloaded.0, valid_bytes);
        assert_eq!(downloaded.1.as_deref(), Some("\"asset-1\""));

        let cached = fetch_verified_cosmetic_asset(
            &base,
            Some("mpl_md_1"),
            "/client/cosmetics/cape-1/model",
            &expected_sha,
            Some("\"asset-1\""),
            None,
        )
        .unwrap();
        assert!(cached.is_none());

        assert!(fetch_verified_cosmetic_asset(
            &base,
            Some("mpl_md_1"),
            "/client/cosmetics/cape-1/model",
            &expected_sha,
            None,
            None,
        )
        .is_err());
        server.join().unwrap();
    }

    #[test]
    fn supports_staging_urls_and_dedicated_cosmetics_and_settings_endpoints() {
        assert!(validate_api_url("https://staging.mapleclient.net/api/v1").is_ok());
        assert!(validate_api_url("https://staging-api.mapleclient.net/api/v1").is_ok());
        assert!(validate_api_url("https://mapleclient.net.evil.com/api/v1").is_err());
        assert_eq!(
            website_base_from_api("https://staging.mapleclient.net/api/v1"),
            "https://staging.mapleclient.net"
        );

        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");
        let server = std::thread::spawn(move || {
            for i in 0..2 {
                let (mut stream, _) = listener.accept().unwrap();
                let (req_line, _, _) = read_http_with_headers(&mut stream);
                if i == 0 {
                    assert!(req_line.starts_with("GET /client/cosmetics"));
                    write_http_json(
                        &mut stream,
                        "200 OK",
                        r#"{"cosmetics":[{"id":"hat-1","kind":"hats","name":"Leaf Cap","equipped":true}]}"#,
                    );
                } else {
                    assert!(req_line.starts_with("GET /launcher/settings"));
                    write_http_json(
                        &mut stream,
                        "200 OK",
                        r#"{"settings":{"reduceMotion":true,"performancePackChoice":"competitive"}}"#,
                    );
                }
            }
        });

        let session = MapleSession {
            access_token: "mpl_la_test".to_string(),
            refresh_token: None,
            mod_token: None,
            mod_token_expires_at_epoch: None,
            expires_at_epoch: None,
            refresh_expires_at_epoch: None,
            snapshot: sample_snapshot(),
        };
        let items = fetch_cosmetics_err(&base, &session).unwrap();
        assert_eq!(items.len(), 1);
        assert_eq!(items[0].id, "hat-1");

        let settings = fetch_remote_settings_err(&base, &session).unwrap();
        assert_eq!(settings.reduce_motion, Some(true));
        assert_eq!(
            settings.performance_pack_choice.as_deref(),
            Some("competitive")
        );
        server.join().unwrap();
    }

    #[test]
    fn shared_cosmetic_catalog_keeps_available_and_owned_state_separate() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");
        let server = std::thread::spawn(move || {
            let (mut stream, _) = listener.accept().unwrap();
            let (req_line, headers, _) = read_http_with_headers(&mut stream);
            assert!(req_line.starts_with("GET /client/cosmetics"));
            assert_eq!(
                headers.get("authorization").map(String::as_str),
                Some("Bearer mpl_la_test")
            );
            write_http_json(
                &mut stream,
                "200 OK",
                r#"{"catalog":[{"id":"crown-1","category":"hats","name":"Crown","owned":false},{"id":"cape-1","category":"cloaks","name":"Leaf Cape","owned":true,"equipped":true}],"ownedCosmetics":[{"id":"cape-1","category":"cloaks","name":"Leaf Cape","owned":true,"equipped":true}]}"#,
            );
        });

        let session = MapleSession {
            access_token: "mpl_la_test".to_string(),
            refresh_token: None,
            mod_token: None,
            mod_token_expires_at_epoch: None,
            expires_at_epoch: None,
            refresh_expires_at_epoch: None,
            snapshot: sample_snapshot(),
        };
        let result = fetch_cosmetic_catalog_err(&base, &session).unwrap();
        assert_eq!(result.catalog.len(), 2);
        assert_eq!(result.catalog[0].kind, "hats");
        assert!(!result.catalog[0].owned);
        assert_eq!(result.owned_cosmetics.len(), 1);
        assert_eq!(result.owned_cosmetics[0].id, "cape-1");
        assert!(result.owned_cosmetics[0].equipped);
        server.join().unwrap();
    }

    #[test]
    fn runtime_cosmetic_package_fetch_uses_the_launcher_token_and_validates_ids() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");
        let server = std::thread::spawn(move || {
            let (mut stream, _) = listener.accept().unwrap();
            let (request, headers, _) = read_http_with_headers(&mut stream);
            assert!(request.starts_with("GET /client/cosmetics/hat-1/package"));
            assert_eq!(
                headers.get("authorization").map(String::as_str),
                Some("Bearer mpl_la_test")
            );
            write_http_json(
                &mut stream,
                "200 OK",
                r#"{"cosmeticId":"hat-1","packageVersion":"sha256:bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","packageSha256":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","package":{"schema":"maple.cosmetic-package","schemaVersion":1,"cosmeticId":"hat-1"},"assetUrls":{"r2obj_cccccccccccccccccccc":"https://mapleclient.net/api/v1/client/cosmetics/hat-1/package/sha256%3Abbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb/assets/r2obj_cccccccccccccccccccc"}}"#,
            );
        });

        let session = MapleSession {
            access_token: "mpl_la_test".to_string(),
            refresh_token: None,
            mod_token: None,
            mod_token_expires_at_epoch: None,
            expires_at_epoch: None,
            refresh_expires_at_epoch: None,
            snapshot: sample_snapshot(),
        };
        let package = fetch_cosmetic_runtime_package_err(&base, &session, "hat-1").unwrap();
        assert_eq!(package.cosmetic_id, "hat-1");
        assert_eq!(package.package["schemaVersion"], 1);
        assert!(package
            .asset_urls
            .contains_key("r2obj_cccccccccccccccccccc"));
        server.join().unwrap();

        let invalid = fetch_cosmetic_runtime_package_err(&base, &session, "../other").unwrap_err();
        assert_eq!(invalid.kind, MapleApiErrorKind::ValidationFailed);
    }

    #[test]
    fn runtime_package_asset_download_requires_a_referenced_asset_and_checks_its_bytes() {
        let bytes = b"compiled-maple-model";
        let expected = compute_sha256_hex(bytes);
        let asset_id = "r2obj_cccccccccccccccccccc";
        let version = format!("sha256:{}", "b".repeat(64));
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");
        let expected_header = expected.clone();
        let server = std::thread::spawn(move || {
            let (mut stream, _) = listener.accept().unwrap();
            let (request, headers, _) = read_http_with_headers(&mut stream);
            assert!(request.starts_with("GET /client/cosmetics/hat-1/package/sha256%3Abbbbb"));
            assert_eq!(
                headers.get("authorization").map(String::as_str),
                Some("Bearer mpl_la_test")
            );
            let response = format!(
                "HTTP/1.1 200 OK\r\nContent-Type: application/vnd.maple.model+json\r\nETag: \"runtime-asset\"\r\nX-Maple-Asset-Sha256: {expected_header}\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                bytes.len()
            );
            let _ = stream.write_all(response.as_bytes());
            let _ = stream.write_all(bytes);
        });
        let asset_ref = serde_json::json!({
            "id": asset_id,
            "sha256": expected,
            "byteLength": bytes.len(),
            "contentType": "application/vnd.maple.model+json",
            "format": "maple-model-v1"
        });
        let package = MapleCosmeticRuntimePackageResponse {
            cosmetic_id: "hat-1".into(),
            package_version: version.clone(),
            package_sha256: "a".repeat(64),
            package: serde_json::json!({"assets":{"model":asset_ref,"textures":[]}}),
            asset_urls: HashMap::from([(
                asset_id.into(),
                format!(
                    "/client/cosmetics/hat-1/package/{}/assets/{asset_id}",
                    version.replace(':', "%3A")
                ),
            )]),
        };
        let session = MapleSession {
            access_token: "mpl_la_test".into(),
            refresh_token: None,
            mod_token: None,
            mod_token_expires_at_epoch: None,
            expires_at_epoch: None,
            refresh_expires_at_epoch: None,
            snapshot: sample_snapshot(),
        };
        let fetched = fetch_cosmetic_runtime_asset_from_package_err(
            &base, &session, &package, &version, asset_id,
        )
        .unwrap();
        assert_eq!(fetched.bytes, bytes);
        assert_eq!(fetched.sha256, expected);
        assert_eq!(fetched.content_type, "application/vnd.maple.model+json");
        server.join().unwrap();

        let rejected = fetch_cosmetic_runtime_asset_from_package_err(
            &base,
            &session,
            &package,
            &version,
            "r2obj_dddddddddddddddddddd",
        )
        .unwrap_err();
        assert_eq!(rejected.kind, MapleApiErrorKind::Forbidden);
    }

    #[test]
    fn keyring_store_scopes_credentials_by_normalized_minecraft_uuid() {
        let hyphenated =
            MapleKeyringStore::for_account(Some("550E8400-E29B-41D4-A716-446655440000"));
        let compact = MapleKeyringStore::for_account(Some("550e8400e29b41d4a716446655440000"));
        let other = MapleKeyringStore::for_account(Some("123e4567-e89b-12d3-a456-426614174000"));
        let fallback = MapleKeyringStore::for_account(None);

        assert_eq!(hyphenated.account_key(), compact.account_key());
        assert_eq!(
            hyphenated.account_key(),
            "maple-refresh-token:550e8400e29b41d4a716446655440000"
        );
        assert_ne!(hyphenated.account_key(), other.account_key());
        assert_eq!(fallback.account_key(), "maple-refresh-token");
    }

    #[test]
    fn expanded_roles_and_equipped_badge_separation_in_mod_payload() {
        let badges = normalize_badges(
            Some("partner"),
            &[
                "head".to_string(),
                "development".to_string(),
                "moderation".to_string(),
                "production".to_string(),
                "booster".to_string(),
            ],
        );
        assert_eq!(badges.len(), 6);
        let mut snap = sample_snapshot();
        snap.role = Some("partner".to_string());
        snap.badges = vec!["partner".to_string()];
        snap.badge_details = normalize_badges(Some("partner"), &[]);

        let session = MapleSession {
            access_token: "mpl_la_secret".to_string(),
            refresh_token: None,
            mod_token: None,
            mod_token_expires_at_epoch: None,
            expires_at_epoch: None,
            refresh_expires_at_epoch: None,
            snapshot: snap,
        };
        let payload = build_mod_payload_at(Some(&session), None, 1_700_000_000);
        assert_eq!(payload.role.as_deref(), Some("partner"));
        assert!(payload.equipped_badge.is_none());
        assert!(payload.equipped_badge_id.is_none());
    }

    #[test]
    fn cape_animation_normalization_and_png_validation_rejects_gif_and_bad_dims() {
        fn make_png(w: u32, h: u32) -> Vec<u8> {
            let mut out = vec![0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A];
            out.extend_from_slice(&13u32.to_be_bytes());
            out.extend_from_slice(b"IHDR");
            out.extend_from_slice(&w.to_be_bytes());
            out.extend_from_slice(&h.to_be_bytes());
            out.extend_from_slice(&[8, 6, 0, 0, 0, 0, 0, 0, 0]);
            out
        }

        // Static capes
        assert!(validate_cape_png_bytes(&make_png(64, 32), None).is_ok());
        assert!(validate_cape_png_bytes(&make_png(128, 64), None).is_ok());
        assert!(validate_cape_png_bytes(&make_png(256, 128), None).is_ok());
        assert!(validate_cape_png_bytes(&make_png(46, 22), None).is_err());
        assert!(validate_cape_png_bytes(b"GIF89a......", None).is_err());

        // Animated vertical sprite sheet
        let anim = CapeAnimationSpec {
            format: Some("sprite_sheet".to_string()),
            layout: Some("vertical".to_string()),
            frame_width: Some(64),
            frame_height: Some(32),
            frame_count: Some(4),
            columns: None,
            rows: None,
            fps: Some(12.0),
            frame_time_ms: None,
            frame_delays_ms: None,
            playback_order: Some("ping_pong".to_string()),
            frames: None,
            loop_anim: Some(true),
            animated: Some(true),
        };
        assert!(validate_cape_png_bytes(&make_png(64, 128), Some(&anim)).is_ok());
        assert!(validate_cape_png_bytes(&make_png(64, 96), Some(&anim)).is_err());

        // normalize_cosmetic_item preserves metadata.animation and rejects .gif URLs
        let item = normalize_cosmetic_item(MapleCosmeticItem {
            id: "cape-anim".to_string(),
            cosmetic_id: None,
            kind: "cape".to_string(),
            name: "Aurora".to_string(),
            cosmetic_name: None,
            equipped: true,
            texture_url: Some("https://cdn.mapleclient.net/aurora.png".to_string()),
            model_format: Some("png".to_string()),
            asset_version: Some("v2".to_string()),
            model_url: None,
            model_sha256: None,
            texture_sha256: None,
            granted_at_iso: None,
            animation: None,
            metadata: Some(serde_json::json!({
                "animation": {
                    "format": "sprite_sheet",
                    "layout": "vertical",
                    "frameWidth": 64,
                    "frameHeight": 32,
                    "frameCount": 4,
                    "fps": 12,
                    "playbackOrder": "ping_pong",
                    "loop": true
                }
            })),
            ..Default::default()
        });
        assert_eq!(item.model_format.as_deref(), Some("png"));
        assert!(item.texture_url.is_some());
        assert_eq!(item.animation.as_ref().and_then(|a| a.frame_count), Some(4));
        assert_eq!(
            item.animation
                .as_ref()
                .and_then(|a| a.playback_order.as_deref()),
            Some("ping_pong")
        );

        let gif_item = normalize_cosmetic_item(MapleCosmeticItem {
            texture_url: Some("https://cdn.mapleclient.net/bad.gif".to_string()),
            ..item
        });
        assert!(gif_item.texture_url.is_none());
    }

    /// Exactly what the website sends for an animated cape. Its animation used to be lost here.
    #[test]
    fn an_animated_cape_from_the_website_keeps_its_frames() {
        let sha = "b633917d352c7b1397fe66287df15734c3a05a9073546bacaa00f4eaf28eb4fc";
        let sheet = "https://assets.mapleclient.net/cosmetics/cos_1/sprites/0-b633917d352c.png";
        let mut wire = serde_json::json!({
            "id": "cos_1", "kind": "cloaks", "name": "Ghost", "equipped": true, "modelFormat": "bbmodel",
            "textureUrl": sheet, "textureSha256": sha, "isAnimated": true,
            "thumbnailUrl": "https://assets.mapleclient.net/cosmetics/cos_1/thumbnails/5.png",
            "previewUrl": "https://evil.example/p.png",
            "animationSpriteUrl": sheet, "animationSpriteSha256": sha,
            "animationMetadata": {"frameWidth": 256, "frameHeight": 128, "frameCount": 3, "frameTimeMs": 200, "loop": true, "frameDelaysMs": [100, 200, 300]}
        });
        let item = normalize_cosmetic_item(serde_json::from_value(wire.clone()).unwrap());
        let anim = item.animation.clone().unwrap();
        assert_eq!(
            (anim.frame_count, anim.frame_width, anim.frame_height),
            (Some(3), Some(256), Some(128))
        );
        assert_eq!(
            (anim.fps, anim.animated, anim.layout.as_deref()),
            (Some(5.0), Some(true), Some("vertical"))
        );
        assert_eq!(anim.frame_delays_ms, Some(vec![100.0, 200.0, 300.0]));
        assert_eq!(item.texture_sha256.as_deref(), Some(sha));
        assert!(item.thumbnail_url.is_some() && item.preview_url.is_none());

        // What goes on to the game says the same, without the website's own names for it.
        let sent = serde_json::to_value(&item).unwrap();
        assert_eq!(sent["animation"]["frameCount"], 3);
        assert!(sent.get("animationMetadata").is_none());
        assert_eq!(
            normalize_cosmetic_item(serde_json::from_value(sent).unwrap()),
            item
        );

        wire["animationMetadata"]["frameDelaysMs"] = serde_json::json!([100]);
        let item = normalize_cosmetic_item(serde_json::from_value(wire.clone()).unwrap());
        assert!(item.animation.unwrap().frame_delays_ms.is_none());
        wire["animationMetadata"]["frameWidth"] = serde_json::json!(4096);
        let item = normalize_cosmetic_item(serde_json::from_value(wire).unwrap());
        assert!(item.animation.is_none());
    }
}
