//! Unified Maple Client account, entitlements, Shards, Discord link, and cosmetics synchronization.
//!
//! Authoritative contract (`tekaitu/Maple-Website` OpenAPI 3.1 + `/api/v1/*` routes):
//! * `POST /api/v1/client/auth/exchange`      — exchange official Minecraft Services token
//! * `POST /api/v1/client/auth/pkce/exchange` — exchange S256 PKCE handoff code
//! * `POST /api/v1/client/auth/refresh`       — rotating single-use refresh token (`mpl_lr_*`)
//! * `POST /api/v1/client/auth/revoke`        — revoke active session family or token
//! * `GET  /api/v1/client/auth/sessions`      — list active Launcher & Mod sessions
//! * `DELETE /api/v1/client/auth/sessions/:id`— revoke one Launcher or Mod session remotely
//! * `POST /api/v1/client/auth/mod-token`     — mint least-privilege 15m `mpl_md_*` token
//! * `GET  /api/v1/client/mod/bootstrap`      — compact Mod startup payload (`ETag` / `304`)
//! * `GET  /api/v1/client/mod/players/lookup` -> `POST /api/v1/client/mod/players/lookup`
//! * `GET  /api/v1/launcher/me`               — authoritative owner snapshot
//! * `GET  /api/v1/launcher/auth/discord-link-url` — Discord linking URL (or 409 link-required)
//! * `GET  /api/v1/launcher/transactions`     — Shards ledger entries
//! * `GET  /api/v1/client/cosmetics`          — cosmetic catalog, ownership, equipped & `assetDelivery`
//! * `GET  /api/v1/client/cosmetics/:id/model` — Blockbench `.bbmodel` JSON with `X-Maple-Asset-Sha256` & `ETag`
//! * `GET  /api/v1/client/cosmetics/:id/textures/:index` — binary texture with `X-Maple-Asset-Sha256` & `ETag`
//! * `PATCH /api/v1/client/cosmetics/equipped`— equip/unequip owned cosmetics
//! * `POST /api/v1/client/cosmetics/refresh`  — recompute owned/equipped cosmetics
//! * `GET  /api/v1/launcher/settings`         — read synced launcher preferences
//! * `PUT  /api/v1/launcher/settings`         — update synced launcher preferences
//!
//! Security & token boundary rules:
//! * The Maple Backend (`mapleclient.net`) is the sole authority for Maple+, Shards, Discord link,
//!   cosmetics ownership, authorized roles/badges, and verified players.
//! * Long-lived refresh tokens (`mpl_lr_*`) live ONLY in Windows Credential Manager (`keyring`) and
//!   Rust `MapleSession.refresh_token`.
//! * Full launcher access tokens (`mpl_la_*`) live ONLY in Rust `MapleSession.access_token`.
//! * Read-only mod tokens (`mpl_md_*`, scope `mod:read`) are minted on demand and passed only to the
//!   Rust `BridgeHandle` worker so Java (`MapleBridgeClient`) and React never receive `mpl_la_` or `mpl_lr_`.

use crate::auth::{b64url, pkce_challenge, Profile};
use reqwest::blocking::Client;
use reqwest::header::ETAG;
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
];
const MAX_BODY: u64 = 2 * 1024 * 1024;
const MAX_COSMETIC_ASSET_BYTES: u64 = 8 * 1024 * 1024;
const ACCESS_EXPIRY_LEEWAY_SECS: u64 = 30;
const MOD_EXPIRY_LEEWAY_SECS: u64 = 60;
const DEFAULT_MOD_TOKEN_TTL_SECS: u64 = 15 * 60;
const MOD_RENEWAL_FAILURE_COOLDOWN_SECS: u64 = 15;
const GET_RETRY_DELAYS_MS: &[u64] = &[150, 300];
const DEFAULT_DEVICE_LABEL: &str = "Maple Launcher";
const DEFAULT_MOD_DEVICE_LABEL: &str = "Maple Fabric Mod";
pub const ASSET_CHECKSUM_HEADER: &str = "X-Maple-Asset-Sha256";

static SHARED_HTTP_CLIENT: OnceLock<Result<Client, String>> = OnceLock::new();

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
    pub message: String,
    pub retry_after_seconds: Option<u64>,
}

impl MapleApiError {
    pub fn new(kind: MapleApiErrorKind, status: Option<u16>, message: impl Into<String>) -> Self {
        Self {
            kind,
            status,
            code: None,
            message: message.into(),
            retry_after_seconds: None,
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
            message: message.into(),
            retry_after_seconds: None,
        }
    }

    pub fn with_retry_after(mut self, retry_after_seconds: Option<u64>) -> Self {
        self.retry_after_seconds = retry_after_seconds;
        self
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

#[derive(Default)]
pub struct MapleKeyringStore;

impl MapleKeyringStore {
    fn entry(&self) -> Result<keyring::Entry, String> {
        keyring::Entry::new(KEYRING_SERVICE, KEYRING_MAPLE_USER)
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
        Ok(self.0.lock().map_err(|_| "store poisoned".to_string())?.clone())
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
pub struct MapleCosmeticItem {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub cosmetic_id: Option<String>,
    #[serde(default)]
    pub kind: String,
    #[serde(default)]
    pub name: String,
    #[serde(default)]
    pub cosmetic_name: Option<String>,
    #[serde(default)]
    pub description: Option<String>,
    #[serde(default)]
    pub preview_url: Option<String>,
    #[serde(default)]
    pub owned: Option<bool>,
    #[serde(default)]
    pub equipped: bool,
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
    #[serde(default)]
    pub texture_sha256: Option<String>,
    #[serde(default)]
    pub animation: Option<serde_json::Value>,
    #[serde(default)]
    pub granted_at_iso: Option<String>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Eq, Default)]
#[serde(rename_all = "camelCase")]
pub struct MaplePrimaryRole {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub slug: Option<String>,
    #[serde(default)]
    pub name: String,
    #[serde(default)]
    pub icon_color_hex: Option<String>,
    #[serde(default)]
    pub icon_color_name: Option<String>,
    #[serde(default)]
    pub icon_asset_path: Option<String>,
    #[serde(default)]
    pub icon_asset_url: Option<String>,
    #[serde(default)]
    pub display_order: Option<u32>,
    #[serde(default)]
    pub is_staff_role: Option<bool>,
    #[serde(default)]
    pub staff_panel_role: Option<String>,
    #[serde(default)]
    pub description: Option<String>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Eq, Default)]
#[serde(rename_all = "camelCase")]
pub struct MapleIconInfo {
    #[serde(default)]
    pub permanent: bool,
    #[serde(default)]
    pub unequippable: Option<bool>,
    #[serde(default)]
    pub color_hex: Option<String>,
    #[serde(default)]
    pub color_name: Option<String>,
    #[serde(default)]
    pub icon_asset_path: Option<String>,
    #[serde(default)]
    pub icon_asset_url: Option<String>,
    #[serde(default)]
    pub source: Option<String>,
    #[serde(default)]
    pub role_id: Option<String>,
    #[serde(default)]
    pub role_name: Option<String>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Default)]
#[serde(rename_all = "camelCase")]
pub struct CosmeticsCatalogPayload {
    #[serde(default)]
    pub asset_delivery: Option<AssetDeliveryDescriptor>,
    #[serde(default)]
    pub owned_cosmetics: Vec<MapleCosmeticItem>,
    #[serde(default)]
    pub equipped_cosmetics: Vec<MapleCosmeticItem>,
    #[serde(default)]
    pub catalog_cosmetics: Vec<MapleCosmeticItem>,
    #[serde(default)]
    pub etag: Option<String>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Default)]
#[serde(rename_all = "camelCase")]
pub struct AssetDeliveryDescriptor {
    #[serde(default)]
    pub supported_model_formats: Vec<String>,
    #[serde(default)]
    pub approved_cdn_hosts: Vec<String>,
    #[serde(default)]
    pub asset_base_url: Option<String>,
    #[serde(default)]
    pub model_endpoint_template: Option<String>,
    #[serde(default)]
    pub texture_endpoint_template: Option<String>,
    #[serde(default)]
    pub checksum_header: Option<String>,
    #[serde(default)]
    pub version_query_param: Option<String>,
}

pub fn is_valid_sha256_hex(raw: &str) -> bool {
    let trimmed = raw.trim();
    trimmed.len() == 64 && trimmed.bytes().all(|b| b.is_ascii_hexdigit())
}

fn normalize_sha256_hex(raw: Option<String>) -> Option<String> {
    raw.and_then(|s| {
        let trimmed = s.trim().to_ascii_lowercase();
        if is_valid_sha256_hex(&trimmed) {
            Some(trimmed)
        } else {
            None
        }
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
        .map(|s| s.trim().to_ascii_lowercase())
        .filter(|s| !s.is_empty());
    c.description = c
        .description
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty());
    c.preview_url = c
        .preview_url
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty());
    c.asset_version = c
        .asset_version
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty());
    c.model_url = c
        .model_url
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty());
    c.texture_url = c
        .texture_url
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty());
    c.model_sha256 = normalize_sha256_hex(c.model_sha256);
    c.texture_sha256 = normalize_sha256_hex(c.texture_sha256);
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
    #[serde(default)]
    pub icon_url: Option<String>,
    #[serde(default)]
    pub preview_url: Option<String>,
    #[serde(default)]
    pub partner_id: Option<String>,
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
    pub primary_role: Option<MaplePrimaryRole>,
    #[serde(default)]
    pub maple_icon: Option<MapleIconInfo>,
    #[serde(default)]
    pub equipped_badge_id: Option<String>,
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
    #[serde(default)]
    pub catalog_cosmetics: Vec<MapleCosmeticItem>,
    pub synced_settings: Option<MapleSyncedSettings>,
    #[serde(default)]
    pub optional_maple_account: Option<OptionalMapleAccount>,
    #[serde(default)]
    pub approved_cdn_hosts: Vec<String>,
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
            primary_role: None,
            maple_icon: None,
            equipped_badge_id: None,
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
            catalog_cosmetics: Vec::new(),
            synced_settings: None,
            optional_maple_account: None,
            approved_cdn_hosts: Vec::new(),
            synced_at: None,
            message: None,
        }
    }
}

/// Wire badge item matching `PlayerBadge` from `tekaitu/Maple-Website` OR legacy string badge ID.
#[derive(Deserialize, Debug, Clone)]
#[serde(untagged)]
pub(crate) enum WireBadge {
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
        #[serde(rename = "iconUrl", default)]
        icon_url: Option<String>,
        #[serde(rename = "previewUrl", default)]
        preview_url: Option<String>,
        #[serde(rename = "partnerId", default)]
        partner_id: Option<String>,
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
    primary_role: Option<MaplePrimaryRole>,
    #[serde(default)]
    maple_icon: Option<MapleIconInfo>,
    #[serde(default)]
    equipped_badge_id: Option<String>,
    #[serde(default)]
    badges: Vec<WireBadge>,
    #[serde(default)]
    discord: Option<MapleDiscordLink>,
    #[serde(default)]
    entitlement: Option<MapleEntitlement>,
    #[serde(default)]
    maple_plus: Option<WireMaplePlusField>,
    #[serde(default)]
    maple_plus_active: Option<bool>,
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
    #[serde(alias = "catalog", default)]
    catalog_cosmetics: Vec<MapleCosmeticItem>,
    #[serde(default)]
    synced_settings: Option<MapleSyncedSettings>,
    #[serde(default)]
    optional_maple_account: Option<OptionalMapleAccount>,
    #[serde(default)]
    approved_cdn_hosts: Vec<String>,
    #[serde(alias = "syncedAtIso", default)]
    synced_at: Option<String>,
    #[serde(default)]
    message: Option<String>,
}

impl WireLauncherSnapshot {
    fn into_snapshot(self, now_secs: u64) -> MapleAccountSnapshot {
        let plus_active = match self.maple_plus {
            Some(WireMaplePlusField::Bool(b)) => Some(b || self.maple_plus_active.unwrap_or(false)),
            Some(WireMaplePlusField::Object { active, .. }) => {
                Some(active || self.maple_plus_active.unwrap_or(false))
            }
            None => self.maple_plus_active,
        };
        let entitlement_from_top = plus_active.map(|active| MapleEntitlement {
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

        let mut entitlement = self.entitlement.or(entitlement_from_top).unwrap_or_default();
        if entitlement.plan_id.is_none() {
            entitlement.plan_id = self.maple_plus_plan_id.clone();
        }
        if entitlement.expires_at.is_none() {
            entitlement.expires_at = self.maple_plus_expires_at_iso.clone();
        }

        let mut badge_details: Vec<MapleBadgeInfo> = Vec::new();
        let mut seen = HashSet::new();

        // Parse rich badge objects or raw badge IDs against backend authority + allowlist.
        for item in self.badges {
            if let Some(info) = normalize_wire_badge_preserving_owned(item, now_secs) {
                if seen.insert(info.id.clone()) {
                    badge_details.push(info);
                }
            }
        }
        if let Some(ref r) = self.role {
            if let Some(info) = canonical_badge_entry(r) {
                if seen.insert(info.id.clone()) {
                    badge_details.push(info);
                }
            }
        }
        badge_details.sort_by(|a, b| a.priority.cmp(&b.priority).then_with(|| a.label.cmp(&b.label)));
        let equipped_badge_id = normalize_equipped_badge_selection(
            &mut badge_details,
            self.equipped_badge_id.as_deref(),
        );
        let badge_ids = badge_details
            .iter()
            .filter(|b| b.equipped)
            .map(|b| b.id.clone())
            .collect();

        let mc_verified = self.minecraft_verified.unwrap_or(self.minecraft_uuid.is_some());
        let verified_badge = self.verified_badge.unwrap_or(mc_verified);

        let cosmetics = normalize_cosmetic_items(self.cosmetics);
        let catalog_cosmetics = normalize_cosmetic_items(self.catalog_cosmetics);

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

        let account_id = self
            .account_id
            .or_else(|| self.optional_maple_account.as_ref().and_then(|o| o.user_id.clone()));

        let effective_role = self
            .primary_role
            .as_ref()
            .map(|r| r.id.clone())
            .filter(|s| !s.trim().is_empty())
            .or(self.role);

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
            role: effective_role,
            primary_role: self.primary_role,
            maple_icon: self.maple_icon,
            equipped_badge_id,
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
            catalog_cosmetics,
            synced_settings: self.synced_settings,
            optional_maple_account: self.optional_maple_account,
            approved_cdn_hosts: self.approved_cdn_hosts,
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
    pub mod_bootstrap: Option<ModBootstrapPayload>,
    pub mod_bootstrap_etag: Option<String>,
    pub approved_cdn_hosts: Vec<String>,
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
            .field("mod_token_expires_at_epoch", &self.mod_token_expires_at_epoch)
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

#[derive(Default)]
pub struct MapleAuthState {
    pub session: Mutex<Option<MapleSession>>,
    pub last_message: Mutex<Option<String>>,
    pub refresh_lock: Mutex<()>,
    pub mod_token_lock: Mutex<()>,
    pub mod_token_backoff_until: Mutex<Option<Instant>>,
    pub pending_pkce: Mutex<Option<PendingPkceState>>,
    pub pkce_cancel: Mutex<Option<Arc<AtomicBool>>>,
    pub current_session_id: Mutex<Option<String>>,
    pub session_scopes: Mutex<HashMap<String, String>>,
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

    pub fn set_session(&self, session: MapleSession) {
        if let Ok(mut msg) = self.last_message.lock() {
            *msg = session.snapshot.message.clone();
        }
        if let Ok(mut guard) = self.session.lock() {
            *guard = Some(session);
        }
        if let Ok(mut backoff) = self.mod_token_backoff_until.lock() {
            *backoff = None;
        }
    }

    pub fn update_snapshot(&self, mut snapshot: MapleAccountSnapshot) {
        if let Ok(mut msg) = self.last_message.lock() {
            *msg = snapshot.message.clone();
        }
        if let Ok(mut guard) = self.session.lock() {
            if let Some(ref mut session) = *guard {
                let mut prior_by_id: HashMap<String, &MapleCosmeticItem> = HashMap::new();
                for c in &session.snapshot.cosmetics {
                    if !c.id.is_empty() {
                        prior_by_id.insert(c.id.clone(), c);
                    }
                }
                if let Some(ref boot) = session.mod_bootstrap {
                    for c in &boot.equipped_cosmetics {
                        if !c.id.is_empty() {
                            prior_by_id.insert(c.id.clone(), c);
                        }
                    }
                }
                for item in &mut snapshot.cosmetics {
                    if let Some(prev) = prior_by_id.get(&item.id) {
                        if item.description.is_none() {
                            item.description = prev.description.clone();
                        }
                        if item.preview_url.is_none() {
                            item.preview_url = prev.preview_url.clone();
                        }
                        if item.owned.is_none() {
                            item.owned = prev.owned;
                        }
                        if item.texture_url.is_none() {
                            item.texture_url = prev.texture_url.clone();
                        }
                        if item.model_format.is_none() {
                            item.model_format = prev.model_format.clone();
                        }
                        if item.asset_version.is_none() {
                            item.asset_version = prev.asset_version.clone();
                        }
                        if item.model_url.is_none() {
                            item.model_url = prev.model_url.clone();
                        }
                        if item.model_sha256.is_none() {
                            item.model_sha256 = prev.model_sha256.clone();
                        }
                        if item.texture_sha256.is_none() {
                            item.texture_sha256 = prev.texture_sha256.clone();
                        }
                    }
                }
                snapshot.cosmetics = normalize_cosmetic_items(snapshot.cosmetics);
                if snapshot.catalog_cosmetics.is_empty() && !session.snapshot.catalog_cosmetics.is_empty() {
                    snapshot.catalog_cosmetics = session.snapshot.catalog_cosmetics.clone();
                } else {
                    snapshot.catalog_cosmetics = normalize_cosmetic_items(snapshot.catalog_cosmetics);
                }
                let equipped_cosmetics: Vec<MapleCosmeticItem> = snapshot
                    .cosmetics
                    .iter()
                    .filter(|c| c.equipped)
                    .cloned()
                    .collect();
                let next_role = resolve_authoritative_rank(
                    snapshot.role.as_deref(),
                    is_entitlement_active_at(&snapshot.entitlement, now_unix_secs()),
                    snapshot.signed_in,
                );
                let next_equipped_badge = resolve_single_equipped_badge(
                    &snapshot.badge_details,
                    snapshot.equipped_badge_id.as_deref(),
                );
                session.snapshot = snapshot;
                if let Some(ref mut boot) = session.mod_bootstrap {
                    boot.equipped_cosmetics = equipped_cosmetics;
                    boot.rank = next_role;
                    boot.equipped_badge_id = session.snapshot.equipped_badge_id.clone();
                    boot.equipped_badge = next_equipped_badge;
                    if let Some(ref synced_at) = session.snapshot.synced_at {
                        boot.synced_at_iso = Some(synced_at.clone());
                    }
                }
                session.mod_bootstrap_etag = None;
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

    pub fn set_mod_bootstrap(
        &self,
        bootstrap: ModBootstrapPayload,
        etag: Option<String>,
        now_secs: u64,
    ) {
        if let Ok(mut guard) = self.session.lock() {
            if let Some(ref mut session) = *guard {
                apply_bootstrap_to_session(session, bootstrap, etag, now_secs);
            }
        }
    }

    pub fn record_sessions_metadata(&self, sessions: &[MapleClientSessionInfo]) {
        let mut current_id: Option<String> = None;
        let mut scopes = HashMap::new();
        for s in sessions {
            if s.current {
                current_id = Some(s.id.clone());
            }
            scopes.insert(s.id.clone(), s.token_scope.trim().to_ascii_lowercase());
        }
        if let Ok(mut cur) = self.current_session_id.lock() {
            *cur = current_id;
        }
        if let Ok(mut map) = self.session_scopes.lock() {
            *map = scopes;
        }
    }

    pub fn clear_mod_token(&self) {
        if let Ok(mut guard) = self.session.lock() {
            if let Some(ref mut session) = *guard {
                session.mod_token = None;
                session.mod_token_expires_at_epoch = None;
                session.mod_bootstrap = None;
                session.mod_bootstrap_etag = None;
            }
        }
    }

    pub fn clear(&self, message: Option<String>) {
        if let Ok(mut guard) = self.session.lock() {
            *guard = None;
        }
        if let Ok(mut backoff) = self.mod_token_backoff_until.lock() {
            *backoff = None;
        }
        if let Ok(mut pkce) = self.pending_pkce.lock() {
            *pkce = None;
        }
        if let Ok(mut cur) = self.current_session_id.lock() {
            *cur = None;
        }
        if let Ok(mut map) = self.session_scopes.lock() {
            map.clear();
        }
        if let Ok(mut msg) = self.last_message.lock() {
            *msg = message;
        }
    }
}

/// Compact Mod startup payload returned by `GET /api/v1/client/mod/bootstrap`.
#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Default)]
#[serde(rename_all = "camelCase")]
pub struct ModBootstrapPayload {
    #[serde(default)]
    pub minecraft_uuid: Option<String>,
    #[serde(default)]
    pub username: Option<String>,
    #[serde(default)]
    pub maple_verified: bool,
    #[serde(default)]
    pub token_scope: Option<String>,
    #[serde(default)]
    pub scopes: Vec<String>,
    #[serde(default)]
    pub maple_plus: bool,
    #[serde(default)]
    pub maple_plus_plan_id: Option<String>,
    #[serde(default)]
    pub maple_plus_expires_at_iso: Option<String>,
    #[serde(default)]
    pub rank: Option<String>,
    #[serde(default)]
    pub primary_role: Option<MaplePrimaryRole>,
    #[serde(default)]
    pub maple_icon: Option<MapleIconInfo>,
    #[serde(default)]
    pub equipped_badge_id: Option<String>,
    #[serde(default)]
    pub equipped_badge: Option<MapleBadgeInfo>,
    #[serde(default)]
    pub badges: Vec<MapleBadgeInfo>,
    #[serde(default)]
    pub equipped_cosmetics: Vec<MapleCosmeticItem>,
    #[serde(default)]
    pub features: HashMap<String, bool>,
    #[serde(default)]
    pub approved_cdn_hosts: Vec<String>,
    #[serde(default)]
    pub asset_delivery: Option<AssetDeliveryDescriptor>,
    #[serde(default)]
    pub synced_at_iso: Option<String>,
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
    pub rank: Option<String>,
    #[serde(default)]
    pub primary_role: Option<MaplePrimaryRole>,
    #[serde(default)]
    pub maple_icon: Option<MapleIconInfo>,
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
    pub approved_cdn_hosts: Vec<String>,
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
    pub rank: Option<String>,
    #[serde(default)]
    pub primary_role: Option<MaplePrimaryRole>,
    #[serde(default)]
    pub maple_icon: Option<MapleIconInfo>,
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
    let (date_part, rest) = trimmed.split_once('T').or_else(|| trimmed.split_once('t'))?;
    let mut date_segs = date_part.split('-');
    let year: i64 = date_segs.next()?.parse().ok()?;
    let month: u32 = date_segs.next()?.parse().ok()?;
    let day: u32 = date_segs.next()?.parse().ok()?;
    if date_segs.next().is_some() || !(1..=12).contains(&month) || !(1..=31).contains(&day) || year < 1970 {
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

fn sanitize_badge_icon_url(raw: Option<String>) -> Option<String> {
    let trimmed = raw?.trim().to_string();
    if trimmed.is_empty() {
        return None;
    }
    if trimmed.starts_with('/') && !trimmed.starts_with("//") {
        return Some(trimmed);
    }
    if let Ok(url) = Url::parse(&trimmed) {
        let host = url.host_str().map(|h| h.to_ascii_lowercase()).unwrap_or_default();
        let loopback = cfg!(test) && (host == "127.0.0.1" || host == "localhost");
        if (url.scheme() == "https" || loopback) && url.username().is_empty() && url.password().is_none() {
            return Some(trimmed);
        }
    }
    None
}

fn is_post_name_badge(b: &MapleBadgeInfo) -> bool {
    !matches!(b.category.as_str(), "staff" | "role" | "subscription")
}

pub fn resolve_authoritative_rank(role: Option<&str>, maple_plus: bool, signed_in: bool) -> Option<String> {
    if !signed_in {
        return None;
    }
    if let Some(raw) = role {
        let norm = raw.trim().to_ascii_lowercase().replace([' ', '-'], "_");
        match norm.as_str() {
            "owner" | "manager" | "admin" | "administration" | "administrator" => {
                return Some("admin".to_string());
            }
            "development" | "developement" | "developer" | "dev" => {
                return Some("development".to_string());
            }
            "head" => return Some("head".to_string()),
            "moderation" | "moderator" | "mod" => return Some("moderation".to_string()),
            "production" | "maple_team" | "team" | "staff" => {
                return Some("production".to_string());
            }
            "creator" | "creator_partner" => return Some("creator".to_string()),
            "partner" | "server_partner" => return Some("partner".to_string()),
            "booster" => return Some("booster".to_string()),
            _ => {}
        }
    }
    if maple_plus {
        Some("maple_plus".to_string())
    } else {
        Some("regular".to_string())
    }
}

fn normalize_equipped_badge_selection(
    badge_details: &mut [MapleBadgeInfo],
    requested_id: Option<&str>,
) -> Option<String> {
    let explicit_empty = matches!(requested_id, Some(raw) if raw.trim().is_empty());
    let clean_req = requested_id
        .map(|s| s.trim().to_ascii_lowercase().replace([' ', '-'], "_"))
        .filter(|s| !s.is_empty());

    let mut chosen: Option<String> = None;
    if let Some(ref req_id) = clean_req {
        for b in badge_details.iter_mut() {
            if is_post_name_badge(b) {
                let is_match = b.id == *req_id;
                b.equipped = is_match;
                if is_match {
                    chosen = Some(b.id.clone());
                }
            }
        }
        return chosen;
    }

    if explicit_empty {
        for b in badge_details.iter_mut() {
            if is_post_name_badge(b) {
                b.equipped = false;
            }
        }
        return None;
    }

    for b in badge_details.iter_mut() {
        if is_post_name_badge(b) && b.equipped {
            if chosen.is_none() {
                chosen = Some(b.id.clone());
            } else {
                b.equipped = false;
            }
        }
    }
    chosen
}

fn resolve_single_equipped_badge(
    badge_details: &[MapleBadgeInfo],
    equipped_badge_id: Option<&str>,
) -> Option<MapleBadgeInfo> {
    if let Some(req) = equipped_badge_id
        .map(|s| s.trim().to_ascii_lowercase().replace([' ', '-'], "_"))
        .filter(|s| !s.is_empty())
    {
        if let Some(found) = badge_details
            .iter()
            .find(|b| is_post_name_badge(b) && b.equipped && b.id == req)
        {
            return Some(found.clone());
        }
    }
    badge_details
        .iter()
        .find(|b| is_post_name_badge(b) && b.equipped)
        .cloned()
}

fn canonical_badge_entry(raw: &str) -> Option<MapleBadgeInfo> {
    let norm = raw
        .trim()
        .to_ascii_lowercase()
        .replace([' ', '-'], "_");
    match norm.as_str() {
        "owner" => Some(MapleBadgeInfo {
            id: "owner".to_string(),
            label: "Owner".to_string(),
            category: "staff".to_string(),
            color: "red".to_string(),
            color_hex: "#EF4444".to_string(),
            color_token: "red".to_string(),
            icon_key: "crown".to_string(),
            icon_url: None,
            preview_url: None,
            partner_id: None,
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
            icon_url: None,
            preview_url: None,
            partner_id: None,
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
            icon_url: None,
            preview_url: None,
            partner_id: None,
            priority: 30,
            source: Some("system_role".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "head" => Some(MapleBadgeInfo {
            id: "head".to_string(),
            label: "Head".to_string(),
            category: "staff".to_string(),
            color: "yellow".to_string(),
            color_hex: "#E3DF74".to_string(),
            color_token: "yellow".to_string(),
            icon_key: "crown".to_string(),
            icon_url: None,
            preview_url: None,
            partner_id: None,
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
            icon_url: None,
            preview_url: None,
            partner_id: None,
            priority: 40,
            source: Some("system_role".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "development" | "developement" => Some(MapleBadgeInfo {
            id: "development".to_string(),
            label: "Development".to_string(),
            category: "staff".to_string(),
            color: "blue".to_string(),
            color_hex: "#617AEB".to_string(),
            color_token: "blue".to_string(),
            icon_key: "code".to_string(),
            icon_url: None,
            preview_url: None,
            partner_id: None,
            priority: 40,
            source: Some("system_role".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "moderation" | "mod" => Some(MapleBadgeInfo {
            id: "moderation".to_string(),
            label: "Moderation".to_string(),
            category: "staff".to_string(),
            color: "cyan".to_string(),
            color_hex: "#73E6CF".to_string(),
            color_token: "cyan".to_string(),
            icon_key: "shield".to_string(),
            icon_url: None,
            preview_url: None,
            partner_id: None,
            priority: 45,
            source: Some("system_role".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "production" => Some(MapleBadgeInfo {
            id: "production".to_string(),
            label: "Production".to_string(),
            category: "staff".to_string(),
            color: "green".to_string(),
            color_hex: "#5EF072".to_string(),
            color_token: "green".to_string(),
            icon_key: "sparkles".to_string(),
            icon_url: None,
            preview_url: None,
            partner_id: None,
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
            icon_url: None,
            preview_url: None,
            partner_id: None,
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
            icon_url: None,
            preview_url: None,
            partner_id: None,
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
            icon_key: "server".to_string(),
            icon_url: None,
            preview_url: None,
            partner_id: None,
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
            icon_url: None,
            preview_url: None,
            partner_id: None,
            priority: 70,
            source: Some("admin_grant".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "booster" => Some(MapleBadgeInfo {
            id: "booster".to_string(),
            label: "Booster".to_string(),
            category: "partner".to_string(),
            color: "pink".to_string(),
            color_hex: "#FF74DC".to_string(),
            color_token: "pink".to_string(),
            icon_key: "zap".to_string(),
            icon_url: None,
            preview_url: None,
            partner_id: None,
            priority: 75,
            source: Some("discord_boost".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "maple_plus" | "maple+" | "maple_+" => Some(MapleBadgeInfo {
            id: "maple_plus".to_string(),
            label: "Maple+".to_string(),
            category: "subscription".to_string(),
            color: "orange".to_string(),
            color_hex: "#E25303".to_string(),
            color_token: "orange".to_string(),
            icon_key: "sparkles".to_string(),
            icon_url: None,
            preview_url: None,
            partner_id: None,
            priority: 80,
            source: Some("tebex".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        "regular" => Some(MapleBadgeInfo {
            id: "regular".to_string(),
            label: "Regular".to_string(),
            category: "role".to_string(),
            color: "orange".to_string(),
            color_hex: "#DF4D0E".to_string(),
            color_token: "orange".to_string(),
            icon_key: "leaf".to_string(),
            icon_url: None,
            preview_url: None,
            partner_id: None,
            priority: 95,
            source: Some("system_role".to_string()),
            equipped: true,
            expires_at_iso: None,
        }),
        _ => None,
    }
}

pub(crate) fn normalize_wire_badge(wire: WireBadge, now_secs: u64) -> Option<MapleBadgeInfo> {
    normalize_wire_badge_inner(wire, now_secs, false)
}

fn normalize_wire_badge_preserving_owned(wire: WireBadge, now_secs: u64) -> Option<MapleBadgeInfo> {
    normalize_wire_badge_inner(wire, now_secs, true)
}

fn normalize_wire_badge_inner(
    wire: WireBadge,
    now_secs: u64,
    keep_unequipped: bool,
) -> Option<MapleBadgeInfo> {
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
            icon_url,
            preview_url,
            partner_id,
            priority,
            source,
            equipped,
            expires_at_iso,
        } => {
            if !equipped && !keep_unequipped {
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
            let clean_icon_url = sanitize_badge_icon_url(icon_url);
            let clean_preview_url = sanitize_badge_icon_url(preview_url);
            let clean_partner_id = partner_id
                .map(|s| s.trim().to_string())
                .filter(|s| !s.is_empty());
            if let Some(mut base) = canonical_badge_entry(&id) {
                if let Some(n) = name.or(label).map(|s| s.trim().to_string()).filter(|s| !s.is_empty()) {
                    base.label = n;
                }
                if let Some(c) = color_hex.map(|s| s.trim().to_string()).filter(|s| !s.is_empty()) {
                    base.color_hex = c;
                }
                if let Some(tok) = color_token.map(|s| s.trim().to_string()).filter(|s| !s.is_empty()) {
                    base.color_token = tok;
                }
                if let Some(icon) = icon_key.map(|s| s.trim().to_string()).filter(|s| !s.is_empty()) {
                    base.icon_key = icon;
                }
                if clean_icon_url.is_some() {
                    base.icon_url = clean_icon_url;
                }
                if clean_preview_url.is_some() {
                    base.preview_url = clean_preview_url;
                }
                if clean_partner_id.is_some() {
                    base.partner_id = clean_partner_id;
                }
                if let Some(p) = priority {
                    base.priority = p;
                }
                if source.is_some() {
                    base.source = source;
                }
                base.equipped = equipped;
                base.expires_at_iso = expires_at_iso;
                return Some(base);
            }
            // Also preserve valid catalog badges (partner/earned/purchasable/event/special/creator/community) returned by the authoritative backend.
            let clean_id = id.trim().to_ascii_lowercase().replace([' ', '-'], "_");
            let clean_cat = category.unwrap_or_default().trim().to_ascii_lowercase();
            let allowed_cat = matches!(
                clean_cat.as_str(),
                "staff"
                    | "role"
                    | "partner"
                    | "subscription"
                    | "purchasable"
                    | "earned"
                    | "event"
                    | "special"
                    | "creator"
                    | "community"
                    | "badge"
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
                icon_url: clean_icon_url,
                preview_url: clean_preview_url,
                partner_id: clean_partner_id,
                priority: priority.unwrap_or(100),
                source,
                equipped,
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
    out.sort_by(|a, b| a.priority.cmp(&b.priority).then_with(|| a.label.cmp(&b.label)));
    out
}

fn apply_bootstrap_to_session(
    session: &mut MapleSession,
    bootstrap: ModBootstrapPayload,
    etag: Option<String>,
    now_secs: u64,
) {
    session.snapshot.signed_in = true;
    if bootstrap.username.is_some() {
        session.snapshot.username = bootstrap.username.clone();
    }
    if bootstrap.minecraft_uuid.is_some() {
        session.snapshot.minecraft_uuid = bootstrap.minecraft_uuid.clone();
    }
    if bootstrap.maple_verified {
        session.snapshot.minecraft_verified = true;
        session.snapshot.verified_badge = true;
    }
    let plus_active = bootstrap.maple_plus;
    session.snapshot.entitlement.maple_plus = plus_active;
    session.snapshot.entitlement.tier = if plus_active {
        "maple_plus".to_string()
    } else {
        "free".to_string()
    };
    session.snapshot.entitlement.badge = if plus_active {
        "maple_plus".to_string()
    } else {
        "none".to_string()
    };
    if bootstrap.maple_plus_plan_id.is_some() {
        session.snapshot.entitlement.plan_id = bootstrap.maple_plus_plan_id.clone();
        session.snapshot.maple_plus_plan_id = bootstrap.maple_plus_plan_id.clone();
    }
    if bootstrap.maple_plus_expires_at_iso.is_some() {
        session.snapshot.entitlement.expires_at = bootstrap.maple_plus_expires_at_iso.clone();
        session.snapshot.maple_plus_expires_at_iso = bootstrap.maple_plus_expires_at_iso.clone();
    }
    if !bootstrap.badges.is_empty() {
        let mut merged_badges = bootstrap.badges.clone();
        let req_id = bootstrap
            .equipped_badge_id
            .as_deref()
            .or_else(|| bootstrap.equipped_badge.as_ref().map(|b| b.id.as_str()));
        let chosen_id = normalize_equipped_badge_selection(&mut merged_badges, req_id);
        session.snapshot.equipped_badge_id = chosen_id;
        session.snapshot.badges = merged_badges
            .iter()
            .filter(|b| b.equipped)
            .map(|b| b.id.clone())
            .collect();
        session.snapshot.badge_details = merged_badges;
    } else if let Some(ref eq_badge) = bootstrap.equipped_badge {
        session.snapshot.equipped_badge_id = Some(eq_badge.id.clone());
    }
    if let Some(ref primary) = bootstrap.primary_role {
        if !primary.id.trim().is_empty() {
            session.snapshot.role = Some(primary.id.clone());
        }
        session.snapshot.primary_role = Some(primary.clone());
    }
    if bootstrap.maple_icon.is_some() {
        session.snapshot.maple_icon = bootstrap.maple_icon.clone();
    }
    if let Some(ref rank) = bootstrap.rank {
        if !rank.trim().is_empty() && session.snapshot.primary_role.is_none() {
            session.snapshot.role = Some(rank.clone());
        }
    }

    // Update equipped cosmetics state without clobbering unequipped owned catalog entries.
    {
        let mut by_id: HashMap<String, MapleCosmeticItem> = HashMap::new();
        for mut item in bootstrap.equipped_cosmetics.clone() {
            item.equipped = true;
            by_id.insert(item.id.clone(), item);
        }
        let mut merged = Vec::new();
        for existing in &session.snapshot.cosmetics {
            if let Some(fresh) = by_id.remove(&existing.id) {
                merged.push(fresh);
            } else {
                let mut copy = existing.clone();
                copy.equipped = false;
                merged.push(copy);
            }
        }
        for (_, added) in by_id {
            merged.push(added);
        }
        session.snapshot.cosmetics = normalize_cosmetic_items(merged);
    }

    if !bootstrap.approved_cdn_hosts.is_empty() {
        session.approved_cdn_hosts = bootstrap.approved_cdn_hosts.clone();
    } else if let Some(ref delivery) = bootstrap.asset_delivery {
        if !delivery.approved_cdn_hosts.is_empty() {
            session.approved_cdn_hosts = delivery.approved_cdn_hosts.clone();
        }
    }
    if let Some(ref ts) = bootstrap.synced_at_iso {
        session.snapshot.synced_at = Some(ts.clone());
    } else {
        session.snapshot.synced_at = Some(now_secs.to_string());
    }

    session.mod_bootstrap = Some(bootstrap);
    if etag.is_some() {
        session.mod_bootstrap_etag = etag;
    }
}

/// Applies a fresh `ModBootstrapPayload` directly onto a `ModIdentityPayload` without
/// ever toggling `signed_in` from `false` to `true`.
pub fn apply_bootstrap_to_mod_payload(payload: &mut ModIdentityPayload, boot: &ModBootstrapPayload) {
    if !payload.signed_in {
        return;
    }
    if let Some(ref name) = boot.username {
        payload.username = Some(name.clone());
    }
    if let Some(ref uuid) = boot.minecraft_uuid {
        payload.minecraft_uuid = Some(uuid.clone());
        if boot.maple_verified && !uuid.trim().is_empty() {
            let norm = uuid.replace('-', "").trim().to_ascii_lowercase();
            if !payload
                .verified_uuids
                .iter()
                .any(|u| u.replace('-', "").eq_ignore_ascii_case(&norm))
            {
                payload.verified_uuids.push(uuid.trim().to_string());
            }
        }
    }
    payload.verified_player = boot.maple_verified;
    payload.maple_plus = boot.maple_plus;
    if let Some(ref exp) = boot.maple_plus_expires_at_iso {
        payload.maple_plus_expires_at = Some(exp.clone());
    } else if !boot.maple_plus {
        payload.maple_plus_expires_at = None;
    }
    payload.badge = if boot.maple_plus {
        "maple_plus".to_string()
    } else {
        "none".to_string()
    };
    if !boot.badges.is_empty() {
        let mut filtered: Vec<MapleBadgeInfo> = boot
            .badges
            .iter()
            .filter(|b| b.equipped && (b.id != "maple_plus" || boot.maple_plus))
            .cloned()
            .collect();
        filtered.sort_by(|a, b| a.priority.cmp(&b.priority).then_with(|| a.label.cmp(&b.label)));
        payload.role = filtered
            .iter()
            .find(|b| b.category == "staff" || b.category == "role")
            .map(|b| b.id.clone());
        payload.badges = filtered;
    }
    let resolved_rank = resolve_authoritative_rank(
        boot.primary_role
            .as_ref()
            .map(|r| r.id.as_str())
            .filter(|s| !s.trim().is_empty())
            .or(boot.rank.as_deref())
            .or(payload.role.as_deref()),
        boot.maple_plus,
        true,
    );
    payload.rank = resolved_rank;
    if boot.primary_role.is_some() {
        payload.primary_role = boot.primary_role.clone();
    }
    if boot.maple_icon.is_some() {
        payload.maple_icon = boot.maple_icon.clone();
    }
    payload.equipped_badge = boot.equipped_badge.clone().or_else(|| {
        resolve_single_equipped_badge(&payload.badges, boot.equipped_badge_id.as_deref())
    });
    payload.cosmetics = boot
        .equipped_cosmetics
        .iter()
        .cloned()
        .map(|mut c| {
            c.equipped = true;
            c
        })
        .collect();
    if let Some(ref scope) = boot.token_scope {
        payload.token_scope = Some(scope.clone());
    }
    if !boot.scopes.is_empty() {
        payload.scopes = boot.scopes.clone();
    }
    if !boot.features.is_empty() {
        payload.features = boot.features.clone();
    }
    if !boot.approved_cdn_hosts.is_empty() {
        payload.approved_cdn_hosts = boot.approved_cdn_hosts.clone();
    } else if let Some(ref delivery) = boot.asset_delivery {
        if !delivery.approved_cdn_hosts.is_empty() {
            payload.approved_cdn_hosts = delivery.approved_cdn_hosts.clone();
        }
    }
    if let Some(ref ts) = boot.synced_at_iso {
        payload.synced_at_iso = Some(ts.clone());
    }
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
        let bootstrap = session.mod_bootstrap.as_ref();
        let uuid = bootstrap
            .and_then(|b| b.minecraft_uuid.clone())
            .or_else(|| snap.minecraft_uuid.clone())
            .or_else(|| ms_profile.map(|p| p.id.clone()));
        let verified_player = snap.signed_in
            && (bootstrap.map(|b| b.maple_verified).unwrap_or(false)
                || (snap.verified_badge && snap.minecraft_verified));
        let mut verified_uuids = Vec::new();
        if snap.signed_in && (verified_player || snap.verified_badge || snap.minecraft_verified) {
            if let Some(ref u) = uuid {
                if !u.trim().is_empty() {
                    verified_uuids.push(u.trim().to_string());
                }
            }
        }
        let maple_plus = snap.signed_in && is_entitlement_active_at(&snap.entitlement, now_secs);
        let badges = if snap.signed_in {
            if let Some(b_badges) = bootstrap.map(|b| &b.badges).filter(|v| !v.is_empty()) {
                let mut filtered: Vec<MapleBadgeInfo> = b_badges
                    .iter()
                    .filter(|b| b.equipped && (b.id != "maple_plus" || maple_plus))
                    .cloned()
                    .collect();
                filtered.sort_by(|a, b| a.priority.cmp(&b.priority).then_with(|| a.label.cmp(&b.label)));
                filtered
            } else if !snap.badge_details.is_empty() {
                let mut filtered: Vec<MapleBadgeInfo> = snap
                    .badge_details
                    .iter()
                    .filter(|b| b.equipped && (b.id != "maple_plus" || maple_plus))
                    .cloned()
                    .collect();
                filtered.sort_by(|a, b| a.priority.cmp(&b.priority).then_with(|| a.label.cmp(&b.label)));
                filtered
            } else {
                normalize_badges(snap.role.as_deref(), &snap.badges)
            }
        } else {
            Vec::new()
        };
        let normalized_role = badges
            .iter()
            .find(|b| b.category == "staff" || b.category == "role")
            .map(|b| b.id.clone());
        let rank = resolve_authoritative_rank(
            bootstrap
                .and_then(|b| b.primary_role.as_ref().map(|r| r.id.as_str()))
                .filter(|s| !s.trim().is_empty())
                .or_else(|| bootstrap.and_then(|b| b.rank.as_deref()))
                .or_else(|| snap.primary_role.as_ref().map(|r| r.id.as_str()))
                .or(snap.role.as_deref())
                .or(normalized_role.as_deref()),
            maple_plus,
            snap.signed_in,
        );
        let primary_role = if snap.signed_in {
            bootstrap
                .and_then(|b| b.primary_role.clone())
                .or_else(|| snap.primary_role.clone())
        } else {
            None
        };
        let maple_icon = if snap.signed_in {
            bootstrap
                .and_then(|b| b.maple_icon.clone())
                .or_else(|| snap.maple_icon.clone())
        } else {
            None
        };
        let equipped_badge = if snap.signed_in {
            bootstrap
                .and_then(|b| b.equipped_badge.clone())
                .or_else(|| {
                    resolve_single_equipped_badge(
                        &badges,
                        bootstrap
                            .and_then(|b| b.equipped_badge_id.as_deref())
                            .or(snap.equipped_badge_id.as_deref()),
                    )
                })
        } else {
            None
        };
        let cosmetics = if !snap.signed_in {
            Vec::new()
        } else if let Some(b) = bootstrap {
            b.equipped_cosmetics
                .iter()
                .cloned()
                .map(|mut c| {
                    c.equipped = true;
                    c
                })
                .collect()
        } else {
            snap.cosmetics.iter().filter(|c| c.equipped).cloned().collect()
        };
        let mut approved_cdn_hosts = session.approved_cdn_hosts.clone();
        if approved_cdn_hosts.is_empty() {
            if let Some(b) = bootstrap {
                if !b.approved_cdn_hosts.is_empty() {
                    approved_cdn_hosts = b.approved_cdn_hosts.clone();
                } else if let Some(ref ad) = b.asset_delivery {
                    approved_cdn_hosts = ad.approved_cdn_hosts.clone();
                }
            }
        }
        return ModIdentityPayload {
            signed_in: snap.signed_in,
            account_id: snap.account_id.clone(),
            username: bootstrap
                .and_then(|b| b.username.clone())
                .or_else(|| snap.username.clone())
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
            rank,
            primary_role,
            maple_icon,
            equipped_badge,
            badges,
            cosmetics,
            verified_uuids,
            token_scope: if snap.signed_in {
                bootstrap
                    .and_then(|b| b.token_scope.clone())
                    .or_else(|| Some("mod".to_string()))
            } else {
                None
            },
            scopes: if snap.signed_in {
                bootstrap
                    .map(|b| b.scopes.clone())
                    .filter(|s| !s.is_empty())
                    .unwrap_or_else(|| vec!["mod:read".to_string()])
            } else {
                Vec::new()
            },
            features: if snap.signed_in {
                bootstrap.map(|b| b.features.clone()).unwrap_or_default()
            } else {
                HashMap::new()
            },
            approved_cdn_hosts: if snap.signed_in { approved_cdn_hosts } else { Vec::new() },
            synced_at_iso: if snap.signed_in {
                bootstrap
                    .and_then(|b| b.synced_at_iso.clone())
                    .or_else(|| snap.synced_at.clone())
            } else {
                None
            },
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
        rank: None,
        primary_role: None,
        maple_icon: None,
        equipped_badge: None,
        badges: Vec::new(),
        cosmetics: Vec::new(),
        verified_uuids: Vec::new(),
        token_scope: None,
        scopes: Vec::new(),
        features: HashMap::new(),
        approved_cdn_hosts: Vec::new(),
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

fn is_allowed_maple_host(host: &str) -> bool {
    ALLOWED_API_HOSTS.contains(&host) || host.ends_with(".mapleclient.net")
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
    if !is_loopback_test && !is_allowed_maple_host(host.as_str()) {
        return Err(MapleApiError::new(
            MapleApiErrorKind::ValidationFailed,
            None,
            format!("Refusing untrusted Maple backend host “{host}”."),
        ));
    }
    Ok(url)
}

/// Validates a cosmetic geometry (`.bbmodel`) or texture URL against HTTPS, zero-userinfo,
/// allowlisted Maple hosts, and backend-declared `approvedCdnHosts`.
pub fn validate_cosmetic_asset_url(
    raw: &str,
    approved_cdn_hosts: &[String],
) -> Result<Url, MapleApiError> {
    let url = Url::parse(raw.trim()).map_err(|e| {
        MapleApiError::new(
            MapleApiErrorKind::ValidationFailed,
            None,
            format!("Invalid cosmetic asset URL: {e}"),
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
            "Cosmetic assets must use HTTPS.",
        ));
    }
    if !url.username().is_empty() || url.password().is_some() {
        return Err(MapleApiError::new(
            MapleApiErrorKind::ValidationFailed,
            None,
            "Cosmetic asset URL must not embed credentials.",
        ));
    }
    let in_approved_cdn = approved_cdn_hosts.iter().any(|allowed| {
        let norm = allowed.trim().to_ascii_lowercase();
        !norm.is_empty() && !norm.contains('*') && norm == host
    });
    if !is_loopback_test && !is_allowed_maple_host(host.as_str()) && !in_approved_cdn {
        return Err(MapleApiError::new(
            MapleApiErrorKind::ValidationFailed,
            None,
            format!("Refusing cosmetic asset from unapproved CDN host “{host}”."),
        ));
    }
    Ok(url)
}

pub fn sha256_hex_lowercase(bytes: &[u8]) -> String {
    let mut hasher = Sha256::new();
    hasher.update(bytes);
    let digest = hasher.finalize();
    let mut out = String::with_capacity(64);
    for b in digest {
        use std::fmt::Write;
        let _ = write!(&mut out, "{b:02x}");
    }
    out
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

fn classify_http_status(status: u16) -> MapleApiErrorKind {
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
    let code = parsed
        .as_ref()
        .and_then(|v| v.get("code").and_then(|c| c.as_str()).map(str::to_string));
    let retry_after_seconds = parsed
        .as_ref()
        .and_then(|v| v.get("retryAfterSeconds").and_then(|r| r.as_u64()));
    let server_msg = parsed.as_ref().and_then(|v| {
        v.get("error")
            .or_else(|| v.get("message"))
            .and_then(|m| m.as_str())
            .map(str::to_string)
    });
    MapleApiError::with_code(
        classify_http_status(status),
        Some(status),
        code,
        server_msg.unwrap_or_else(|| format!("Maple account service answered with HTTP {status}.")),
    )
    .with_retry_after(retry_after_seconds)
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
    let client = shared_http_client()?;
    let max_attempts = 1 + GET_RETRY_DELAYS_MS.len();
    for attempt in 0..max_attempts {
        let res = client
            .get(url.clone())
            .bearer_auth(access_token)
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
        let chosen = self.snapshot.or(self.account).or(self.flat).ok_or_else(|| {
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
struct WireCosmeticsCatalogResponse {
    #[serde(default)]
    asset_delivery: Option<AssetDeliveryDescriptor>,
    #[serde(default)]
    owned_cosmetics: Vec<MapleCosmeticItem>,
    #[serde(default)]
    equipped_cosmetics: Vec<MapleCosmeticItem>,
    #[serde(alias = "catalog", default)]
    catalog_cosmetics: Vec<MapleCosmeticItem>,
}

#[derive(Debug, Clone, PartialEq)]
pub enum CosmeticsCatalogFetchResult {
    NotModified,
    Updated {
        asset_delivery: Option<AssetDeliveryDescriptor>,
        owned_cosmetics: Vec<MapleCosmeticItem>,
        equipped_cosmetics: Vec<MapleCosmeticItem>,
        catalog_cosmetics: Vec<MapleCosmeticItem>,
        etag: Option<String>,
    },
}

#[derive(Deserialize)]
#[serde(untagged)]
enum WireMaplePlusField {
    Bool(bool),
    Object {
        #[serde(default)]
        active: bool,
        #[serde(default)]
        plan_id: Option<String>,
        #[serde(default)]
        expires_at_iso: Option<String>,
    },
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WireModBootstrap {
    #[serde(default)]
    minecraft_uuid: Option<String>,
    #[serde(default)]
    username: Option<String>,
    #[serde(default)]
    maple_verified: bool,
    #[serde(default)]
    token_scope: Option<String>,
    #[serde(default)]
    scopes: Vec<String>,
    #[serde(default)]
    maple_plus: Option<WireMaplePlusField>,
    #[serde(default)]
    maple_plus_active: Option<bool>,
    #[serde(default)]
    maple_plus_plan_id: Option<String>,
    #[serde(default)]
    maple_plus_expires_at_iso: Option<String>,
    #[serde(default)]
    rank: Option<String>,
    #[serde(default)]
    role: Option<String>,
    #[serde(default)]
    primary_role: Option<MaplePrimaryRole>,
    #[serde(default)]
    maple_icon: Option<MapleIconInfo>,
    #[serde(default)]
    equipped_badge_id: Option<String>,
    #[serde(default)]
    equipped_badge: Option<WireBadge>,
    #[serde(default)]
    badges: Vec<WireBadge>,
    #[serde(default)]
    equipped_cosmetics: Vec<MapleCosmeticItem>,
    #[serde(default)]
    features: HashMap<String, serde_json::Value>,
    #[serde(default)]
    approved_cdn_hosts: Vec<String>,
    #[serde(default)]
    asset_delivery: Option<AssetDeliveryDescriptor>,
    #[serde(default)]
    synced_at_iso: Option<String>,
}

#[derive(Debug, Clone, PartialEq)]
pub enum ModBootstrapFetchResult {
    NotModified,
    Updated {
        payload: ModBootstrapPayload,
        etag: Option<String>,
    },
}

#[derive(Debug, Clone, PartialEq)]
pub enum AssetFetchOutcome {
    NotModified,
    Modified {
        bytes: Vec<u8>,
        sha256_hex: String,
        etag: Option<String>,
        content_type: Option<String>,
    },
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct LauncherSettingsEnvelope {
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
    pub token_type: Option<String>,
    #[serde(default)]
    pub scope: Option<String>,
    #[serde(default)]
    pub scopes: Vec<String>,
    #[serde(alias = "expiresIn", default)]
    pub expires_in_sec: Option<u64>,
    #[serde(default)]
    pub access_expires_at_iso: Option<String>,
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
    rank: Option<String>,
    #[serde(default)]
    role: Option<String>,
    #[serde(default)]
    primary_role: Option<MaplePrimaryRole>,
    #[serde(default)]
    maple_icon: Option<MapleIconInfo>,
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
    players: HashMap<String, WireVerifiedPlayerInfo>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct RevokeSessionOutcome {
    pub revoked_count: u64,
    pub revoked_current_session: bool,
    pub revoked_mod_session: bool,
}

fn validate_exchange_response(parsed: &AuthExchangeResponse) -> Result<(), MapleApiError> {
    if parsed.access_token.trim().is_empty() {
        return Err(MapleApiError::new(
            MapleApiErrorKind::InvalidResponse,
            None,
            "Maple backend omitted launcher accessToken.",
        ));
    }
    if let Some(ref tt) = parsed.token_type {
        if !tt.trim().eq_ignore_ascii_case("Bearer") {
            return Err(MapleApiError::new(
                MapleApiErrorKind::InvalidResponse,
                None,
                format!("Unexpected tokenType “{tt}” from Maple backend."),
            ));
        }
    }
    Ok(())
}

fn session_from_exchange(
    parsed: AuthExchangeResponse,
    fallback_refresh_token: Option<String>,
    now_secs: u64,
) -> MapleSession {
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
        .filter(|s| !s.is_empty() && !s.starts_with("mpl_la_") && !s.starts_with("mpl_lr_"));
    let mod_token_expires_at_epoch = mod_token
        .as_ref()
        .map(|_| now_secs.saturating_add(DEFAULT_MOD_TOKEN_TTL_SECS));

    let wire_snap = parsed.snapshot.or(parsed.account).unwrap_or_default();
    let mut snapshot = wire_snap.into_snapshot(now_secs);
    snapshot.signed_in = true;
    MapleSession {
        access_token: parsed.access_token,
        refresh_token: parsed.refresh_token.or(fallback_refresh_token),
        mod_token,
        mod_token_expires_at_epoch,
        expires_at_epoch,
        refresh_expires_at_epoch,
        snapshot,
        mod_bootstrap: None,
        mod_bootstrap_etag: None,
        approved_cdn_hosts: Vec::new(),
    }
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
        return Err("Sign in with Microsoft first so Minecraft can verify your Maple session.".to_string());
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
    validate_exchange_response(&parsed)?;
    if let Some(ref rt) = parsed.refresh_token {
        let _ = store.save(rt);
    }
    Ok(session_from_exchange(parsed, None, now_unix_secs()))
}

fn sanitize_device_label(label: Option<&str>) -> String {
    let clean = label
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or(DEFAULT_DEVICE_LABEL);
    clean.chars().take(80).collect()
}

/// Generates a random PKCE (`S256`) handoff descriptor targeting `/auth/launcher-handoff`
/// + an ephemeral loopback HTTP listener.
pub fn begin_pkce_browser_handoff(
    website_url: &str,
) -> Result<(String, PendingPkceState, TcpListener), String> {
    begin_pkce_browser_handoff_with_label(website_url, None)
}

pub fn begin_pkce_browser_handoff_with_label(
    website_url: &str,
    device_label: Option<&str>,
) -> Result<(String, PendingPkceState, TcpListener), String> {
    let mut verifier_bytes = [0u8; 48];
    getrandom::getrandom(&mut verifier_bytes)
        .map_err(|e| format!("Could not initialize PKCE verifier: {e}"))?;
    let mut state_bytes = [0u8; 24];
    getrandom::getrandom(&mut state_bytes)
        .map_err(|e| format!("Could not initialize PKCE state: {e}"))?;
    let code_verifier = b64url(&verifier_bytes);
    let code_challenge = pkce_challenge(&code_verifier);
    let state = b64url(&state_bytes);
    let label = sanitize_device_label(device_label);

    let listener = TcpListener::bind("127.0.0.1:0")
        .map_err(|e| format!("Could not start local PKCE callback listener: {e}"))?;
    let port = listener
        .local_addr()
        .map_err(|e| format!("Could not inspect PKCE callback port: {e}"))?
        .port();
    let redirect_uri = format!("http://127.0.0.1:{port}/callback");

    let base_site = website_url.trim_end_matches('/');
    let parsed = Url::parse_with_params(
        &format!("{base_site}/auth/launcher-handoff"),
        &[
            ("redirect_uri", redirect_uri.as_str()),
            ("code_challenge", code_challenge.as_str()),
            ("code_challenge_method", "S256"),
            ("state", state.as_str()),
            ("device_label", label.as_str()),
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
/// with exact matching `state` arrives, or validated cancellation / timeout occurs.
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
            return Err("Timed out waiting for browser authorization on mapleclient.net.".to_string());
        }
        match listener.accept() {
            Ok((mut stream, _)) => {
                let _ = stream.set_nonblocking(false);
                let _ = stream.set_read_timeout(Some(Duration::from_secs(3)));
                let mut reader = BufReader::new(stream.try_clone().map_err(|e| format!("PKCE socket error: {e}"))?);
                let mut req_line = String::new();
                if reader.read_line(&mut req_line).is_err() {
                    continue;
                }
                let raw_target = req_line.split_whitespace().nth(1).unwrap_or("/");
                let req_path = raw_target.split('?').next().unwrap_or("");
                if req_path != "/callback" {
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
                // Enforce exact non-missing CSRF state match BEFORE handling either error or code.
                if state.as_deref() != Some(expected_state) {
                    let body = "<html><body><h2>State mismatch</h2><p>Please retry from Maple Client.</p></body></html>";
                    let _ = stream.write_all(
                        format!(
                            "HTTP/1.1 400 Bad Request\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                            body.len()
                        ).as_bytes(),
                    );
                    let _ = stream.flush();
                    continue;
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
    validate_exchange_response(&parsed).map_err(|e| e.message)?;
    if let Some(ref rt) = parsed.refresh_token {
        let _ = store.save(rt);
    }
    Ok(session_from_exchange(parsed, None, now_unix_secs()))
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
        return Err(MapleApiError::with_code(
            classify_http_status(status),
            Some(status),
            err.code,
            message,
        )
        .with_retry_after(err.retry_after_seconds));
    }
    let parsed: AuthExchangeResponse = read_json_response(res)?;
    validate_exchange_response(&parsed)?;
    if let Some(ref rt) = parsed.refresh_token {
        let _ = store.save(rt);
    }
    Ok(session_from_exchange(
        parsed,
        Some(refresh_token.to_string()),
        now_unix_secs(),
    ))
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
pub fn mint_mod_token_err(base: &str, session: &MapleSession) -> Result<MintedModToken, MapleApiError> {
    let url = validate_api_url(&format!("{base}/client/auth/mod-token"))?;
    let client = shared_http_client()?;
    let res = client
        .post(url)
        .bearer_auth(&session.access_token)
        .json(&serde_json::json!({ "deviceLabel": DEFAULT_MOD_DEVICE_LABEL }))
        .send()
        .map_err(|e| classify_reqwest_error("Could not mint Maple Mod token", &e))?;
    let parsed: MintedModToken = read_json_response(res)?;
    let trimmed = parsed.access_token.trim();
    if trimmed.is_empty() || trimmed.starts_with("mpl_la_") || trimmed.starts_with("mpl_lr_") {
        return Err(MapleApiError::new(
            MapleApiErrorKind::InvalidResponse,
            None,
            "Maple backend returned an invalid scoped mod token.",
        ));
    }
    if let Some(ref scope) = parsed.scope {
        let lower = scope.trim().to_ascii_lowercase();
        if lower.contains("launcher") {
            return Err(MapleApiError::new(
                MapleApiErrorKind::InvalidResponse,
                None,
                "Refusing overly broad launcher scope inside mod token.",
            ));
        }
    }
    Ok(parsed)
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
        return ModTokenRenewalOutcome::Unavailable("Maple mod token lock is unavailable.".to_string());
    };

    let now = now_unix_secs();
    let current = state.session.lock().ok().and_then(|g| g.clone());
    let Some(sess) = current else {
        return ModTokenRenewalOutcome::Unauthorized("Sign in with your Maple account first.".to_string());
    };
    if !sess.snapshot.signed_in {
        return ModTokenRenewalOutcome::Unauthorized("Sign in with your Maple account first.".to_string());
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
                    "Mod token renewal is temporarily cooling down after an earlier failure.".to_string(),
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
                .or_else(|| res.expires_in_sec.map(|ttl| now_after.saturating_add(ttl)))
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
            let cooldown_secs = err
                .retry_after_seconds
                .unwrap_or(MOD_RENEWAL_FAILURE_COOLDOWN_SECS)
                .clamp(MOD_RENEWAL_FAILURE_COOLDOWN_SECS, 300);
            if let Ok(mut backoff) = state.mod_token_backoff_until.lock() {
                *backoff = Some(Instant::now() + Duration::from_secs(cooldown_secs));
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
pub fn restore_session(base: &str, store: &dyn MapleSecretStore) -> Result<Option<MapleSession>, String> {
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
                "Sign in with your Maple account first.",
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
                "Sign in with your Maple account first.",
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
            state.clear(Some("Your Maple session expired. Please sign in again.".to_string()));
            MapleApiError::new(
                MapleApiErrorKind::Unauthorized,
                Some(401),
                "Your Maple session expired. Please sign in again.",
            )
        })?;

    match refresh_session_with_token_err(base, &refresh_token, store) {
        Ok(mut refreshed) => {
            // Normal launcher refresh rotation must NOT silently destroy an active,
            // unexpired read-only mod token or cached bootstrap state.
            let now = now_unix_secs();
            if refreshed.mod_token.is_none() {
                if let (Some(existing_mod), Some(existing_exp)) =
                    (current.mod_token.clone(), current.mod_token_expires_at_epoch)
                {
                    if now < existing_exp {
                        refreshed.mod_token = Some(existing_mod);
                        refreshed.mod_token_expires_at_epoch = Some(existing_exp);
                    }
                }
            }
            if refreshed.mod_bootstrap.is_none() {
                refreshed.mod_bootstrap = current.mod_bootstrap.clone();
                refreshed.mod_bootstrap_etag = current.mod_bootstrap_etag.clone();
            }
            if refreshed.approved_cdn_hosts.is_empty() {
                refreshed.approved_cdn_hosts = current.approved_cdn_hosts.clone();
            }
            state.set_session(refreshed.clone());
            Ok(refreshed)
        }
        Err(err) => {
            if err.is_auth_failure() {
                state.clear(Some(err.message.clone()));
            }
            Err(err)
        }
    }
}

pub fn sync_account_err(base: &str, session: &MapleSession) -> Result<MapleAccountSnapshot, MapleApiError> {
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
    let parsed: SessionsListResponse =
        send_get_with_retry(&url, &session.access_token, "Could not load active sessions")?;
    Ok(parsed.sessions)
}

pub fn revoke_session_by_id_err(
    base: &str,
    session: &MapleSession,
    session_id: &str,
) -> Result<u64, MapleApiError> {
    Ok(revoke_session_by_id_detailed_err(base, session, session_id)?.revoked_count)
}

pub fn revoke_session_by_id_detailed_err(
    base: &str,
    session: &MapleSession,
    session_id: &str,
) -> Result<RevokeSessionOutcome, MapleApiError> {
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
    let revoked_count = val.get("revokedCount").and_then(|v| v.as_u64()).unwrap_or(1);
    let revoked_current_session = val
        .get("revokedCurrentSession")
        .or_else(|| val.get("currentSessionRevoked"))
        .and_then(|v| v.as_bool())
        .unwrap_or(false);
    let revoked_scope = val
        .get("revokedScope")
        .or_else(|| val.get("tokenScope"))
        .and_then(|v| v.as_str())
        .map(|s| s.trim().to_ascii_lowercase())
        .unwrap_or_default();
    let revoked_mod_session = val
        .get("revokedModSession")
        .and_then(|v| v.as_bool())
        .unwrap_or_else(|| revoked_scope.starts_with("mod"));
    Ok(RevokeSessionOutcome {
        revoked_count,
        revoked_current_session,
        revoked_mod_session,
    })
}

/// Revokes a Launcher or Mod session by ID and clears affected local secrets immediately:
/// * Current Launcher session -> clears Credential Manager, `MapleAuthState`, and `mod_token`.
/// * Mod session (`mod` / `mod:read`) -> clears cached `mod_token` & `mod_bootstrap` so bridge updates immediately.
pub fn revoke_session_by_id_with_state(
    state: &MapleAuthState,
    base: &str,
    store: &dyn MapleSecretStore,
    session_id: &str,
) -> Result<RevokeSessionOutcome, MapleApiError> {
    let clean_id = session_id.trim();
    let known_current = state
        .current_session_id
        .lock()
        .ok()
        .and_then(|g| g.clone())
        .as_deref()
        == Some(clean_id);
    let known_scope = state
        .session_scopes
        .lock()
        .ok()
        .and_then(|m| m.get(clean_id).cloned())
        .unwrap_or_default();

    let mut outcome = execute_with_refresh(state, base, store, |sess| {
        revoke_session_by_id_detailed_err(base, sess, clean_id)
    })?;

    if known_current {
        outcome.revoked_current_session = true;
    }
    if known_scope.starts_with("mod") {
        outcome.revoked_mod_session = true;
    }
    if let Ok(mut map) = state.session_scopes.lock() {
        map.remove(clean_id);
    }

    if outcome.revoked_current_session {
        let _ = store.clear();
        state.clear(Some("This device session was revoked.".to_string()));
    } else if outcome.revoked_mod_session {
        state.clear_mod_token();
    }

    Ok(outcome)
}

/// Fetches compact Mod startup state from `GET /api/v1/client/mod/bootstrap` with `ETag`
/// / `If-None-Match` conditional caching (`304 Not Modified`).
pub fn fetch_mod_bootstrap_with_etag_err(
    base: &str,
    mod_or_access_token: Option<&str>,
    if_none_match: Option<&str>,
) -> Result<ModBootstrapFetchResult, MapleApiError> {
    let Some(token) = mod_or_access_token.map(str::trim).filter(|t| !t.is_empty()) else {
        return Err(MapleApiError::new(
            MapleApiErrorKind::Unauthorized,
            Some(401),
            "Missing Maple mod read token.",
        ));
    };
    let url = validate_api_url(&format!("{base}/client/mod/bootstrap"))?;
    let client = shared_http_client()?;
    let max_attempts = 1 + GET_RETRY_DELAYS_MS.len();

    for attempt in 0..max_attempts {
        let mut req = client.get(url.clone()).bearer_auth(token);
        if let Some(etag) = if_none_match.map(str::trim).filter(|s| !s.is_empty()) {
            req = req.header(reqwest::header::IF_NONE_MATCH, etag);
        }
        match req
            .send()
            .map_err(|e| classify_reqwest_error("Could not load Maple mod bootstrap", &e))
        {
            Ok(resp) => {
                if resp.status().as_u16() == 304 {
                    return Ok(ModBootstrapFetchResult::NotModified);
                }
                let etag = resp
                    .headers()
                    .get(ETAG)
                    .and_then(|v| v.to_str().ok())
                    .map(|s| s.trim().to_string())
                    .filter(|s| !s.is_empty());
                match read_json_response::<WireModBootstrap>(resp) {
                    Ok(wire) => {
                        let now_secs = now_unix_secs();
                        let (maple_plus, plus_plan, plus_exp) = match wire.maple_plus {
                            Some(WireMaplePlusField::Bool(b)) => {
                                (b || wire.maple_plus_active.unwrap_or(false), wire.maple_plus_plan_id, wire.maple_plus_expires_at_iso)
                            }
                            Some(WireMaplePlusField::Object { active, plan_id, expires_at_iso }) => {
                                (
                                    active || wire.maple_plus_active.unwrap_or(false),
                                    plan_id.or(wire.maple_plus_plan_id),
                                    expires_at_iso.or(wire.maple_plus_expires_at_iso),
                                )
                            }
                            None => (
                                wire.maple_plus_active.unwrap_or(false),
                                wire.maple_plus_plan_id,
                                wire.maple_plus_expires_at_iso,
                            ),
                        };
                        let mut badges: Vec<MapleBadgeInfo> = wire
                            .badges
                            .into_iter()
                            .filter_map(|b| normalize_wire_badge(b, now_secs))
                            .collect();
                        let explicit_eq = wire
                            .equipped_badge
                            .and_then(|b| normalize_wire_badge(b, now_secs));
                        if let Some(ref eq) = explicit_eq {
                            if !badges.iter().any(|b| b.id == eq.id) {
                                badges.push(eq.clone());
                            }
                        }
                        badges.sort_by(|a, b| a.priority.cmp(&b.priority).then_with(|| a.label.cmp(&b.label)));
                        let equipped_badge_id = normalize_equipped_badge_selection(
                            &mut badges,
                            wire.equipped_badge_id
                                .as_deref()
                                .or_else(|| explicit_eq.as_ref().map(|b| b.id.as_str())),
                        );
                        let equipped_badge = explicit_eq.or_else(|| {
                            resolve_single_equipped_badge(&badges, equipped_badge_id.as_deref())
                        });
                        let rank = resolve_authoritative_rank(
                            wire.primary_role
                                .as_ref()
                                .map(|r| r.id.as_str())
                                .filter(|s| !s.trim().is_empty())
                                .or(wire.rank.as_deref())
                                .or(wire.role.as_deref())
                                .or_else(|| {
                                    badges
                                        .iter()
                                        .find(|b| b.category == "staff" || b.category == "role")
                                        .map(|b| b.id.as_str())
                                }),
                            maple_plus,
                            true,
                        );
                        let equipped_cosmetics: Vec<MapleCosmeticItem> =
                            normalize_cosmetic_items(wire.equipped_cosmetics)
                                .into_iter()
                                .map(|mut c| {
                                    c.equipped = true;
                                    c
                                })
                                .collect();
                        let mut features = HashMap::new();
                        for (k, v) in wire.features {
                            if let Some(b) = v.as_bool() {
                                features.insert(k, b);
                            }
                        }
                        return Ok(ModBootstrapFetchResult::Updated {
                            payload: ModBootstrapPayload {
                                minecraft_uuid: wire.minecraft_uuid,
                                username: wire.username,
                                maple_verified: wire.maple_verified,
                                token_scope: wire.token_scope,
                                scopes: wire.scopes,
                                maple_plus,
                                maple_plus_plan_id: plus_plan,
                                maple_plus_expires_at_iso: plus_exp,
                                rank,
                                primary_role: wire.primary_role,
                                maple_icon: wire.maple_icon,
                                equipped_badge_id,
                                equipped_badge,
                                badges,
                                equipped_cosmetics,
                                features,
                                approved_cdn_hosts: wire.approved_cdn_hosts,
                                asset_delivery: wire.asset_delivery,
                                synced_at_iso: wire.synced_at_iso,
                            },
                            etag,
                        });
                    }
                    Err(err) if attempt + 1 < max_attempts && err.is_retryable_for_get() => {
                        std::thread::sleep(Duration::from_millis(GET_RETRY_DELAYS_MS[attempt]));
                    }
                    Err(err) => return Err(err),
                }
            }
            Err(err) if attempt + 1 < max_attempts && err.is_retryable_for_get() => {
                std::thread::sleep(Duration::from_millis(GET_RETRY_DELAYS_MS[attempt]));
            }
            Err(err) => return Err(err),
        }
    }
    unreachable!("retry loop always returns on final attempt")
}

/// Queries `GET /api/v1/client/cosmetics` with optional `If-None-Match` (`304 Not Modified`),
/// returning owned/equipped cosmetics plus `assetDelivery` CDN & checksum metadata.
pub fn fetch_cosmetics_catalog_err(
    base: &str,
    session: &MapleSession,
    if_none_match: Option<&str>,
) -> Result<CosmeticsCatalogFetchResult, MapleApiError> {
    let url = validate_api_url(&format!("{base}/client/cosmetics"))?;
    let client = shared_http_client()?;
    let max_attempts = 1 + GET_RETRY_DELAYS_MS.len();

    for attempt in 0..max_attempts {
        let mut req = client.get(url.clone()).bearer_auth(&session.access_token);
        if let Some(etag) = if_none_match.map(str::trim).filter(|s| !s.is_empty()) {
            req = req.header(reqwest::header::IF_NONE_MATCH, etag);
        }
        match req
            .send()
            .map_err(|e| classify_reqwest_error("Could not load Maple cosmetics catalog", &e))
        {
            Ok(resp) => {
                if resp.status().as_u16() == 304 {
                    return Ok(CosmeticsCatalogFetchResult::NotModified);
                }
                let etag = resp
                    .headers()
                    .get(ETAG)
                    .and_then(|v| v.to_str().ok())
                    .map(|s| s.trim().to_string())
                    .filter(|s| !s.is_empty());
                match read_json_response::<WireCosmeticsCatalogResponse>(resp) {
                    Ok(wire) => {
                        return Ok(CosmeticsCatalogFetchResult::Updated {
                            asset_delivery: wire.asset_delivery,
                            owned_cosmetics: normalize_cosmetic_items(wire.owned_cosmetics),
                            equipped_cosmetics: normalize_cosmetic_items(wire.equipped_cosmetics)
                                .into_iter()
                                .map(|mut c| {
                                    c.equipped = true;
                                    c
                                })
                                .collect(),
                            catalog_cosmetics: normalize_cosmetic_items(wire.catalog_cosmetics),
                            etag,
                        });
                    }
                    Err(err) if attempt + 1 < max_attempts && err.is_retryable_for_get() => {
                        std::thread::sleep(Duration::from_millis(GET_RETRY_DELAYS_MS[attempt]));
                    }
                    Err(err) => return Err(err),
                }
            }
            Err(err) if attempt + 1 < max_attempts && err.is_retryable_for_get() => {
                std::thread::sleep(Duration::from_millis(GET_RETRY_DELAYS_MS[attempt]));
            }
            Err(err) => return Err(err),
        }
    }
    unreachable!("retry loop always returns on final attempt")
}

/// Reads synced launcher settings directly from `GET /api/v1/launcher/settings`.
pub fn fetch_launcher_settings_err(
    base: &str,
    session: &MapleSession,
) -> Result<MapleSyncedSettings, MapleApiError> {
    let url = validate_api_url(&format!("{base}/launcher/settings"))?;
    let parsed: LauncherSettingsEnvelope = send_get_with_retry(
        &url,
        &session.access_token,
        "Could not read synced Maple launcher settings",
    )?;
    Ok(parsed.settings)
}

/// Downloads a cosmetic `.bbmodel` JSON or texture asset from a validated host, checking
/// `If-None-Match` (`304 Not Modified`), `X-Maple-Asset-Sha256`, and expected SHA-256 hex.
pub fn fetch_verified_cosmetic_asset_err(
    asset_url: &str,
    approved_cdn_hosts: &[String],
    expected_sha256: Option<&str>,
    if_none_match: Option<&str>,
    bearer_token: Option<&str>,
    require_bbmodel_json: bool,
) -> Result<AssetFetchOutcome, MapleApiError> {
    let url = validate_cosmetic_asset_url(asset_url, approved_cdn_hosts)?;
    if let Some(expected) = expected_sha256.map(str::trim).filter(|s| !s.is_empty()) {
        if !is_valid_sha256_hex(expected) {
            return Err(MapleApiError::new(
                MapleApiErrorKind::ValidationFailed,
                None,
                "Invalid cosmetic SHA-256 checksum descriptor.",
            ));
        }
    }

    let client = shared_http_client()?;
    let mut req = client.get(url);
    if let Some(tok) = bearer_token.map(str::trim).filter(|t| !t.is_empty()) {
        req = req.bearer_auth(tok);
    }
    if let Some(etag) = if_none_match.map(str::trim).filter(|s| !s.is_empty()) {
        req = req.header(reqwest::header::IF_NONE_MATCH, etag);
    }

    let res = req
        .send()
        .map_err(|e| classify_reqwest_error("Could not download cosmetic asset", &e))?;
    let status = res.status().as_u16();
    if status == 304 {
        return Ok(AssetFetchOutcome::NotModified);
    }
    if !(200..300).contains(&status) {
        let mut body = String::new();
        let _ = res.take(MAX_BODY).read_to_string(&mut body);
        return Err(parse_error_envelope(status, &body));
    }

    let header_sha = res
        .headers()
        .get(ASSET_CHECKSUM_HEADER)
        .and_then(|v| v.to_str().ok())
        .map(|s| s.trim().to_ascii_lowercase())
        .filter(|s| !s.is_empty());
    let etag = res
        .headers()
        .get(ETAG)
        .and_then(|v| v.to_str().ok())
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty());
    let content_type = res
        .headers()
        .get(reqwest::header::CONTENT_TYPE)
        .and_then(|v| v.to_str().ok())
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty());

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
    if bytes.len() as u64 > MAX_COSMETIC_ASSET_BYTES {
        return Err(MapleApiError::new(
            MapleApiErrorKind::InvalidResponse,
            Some(status),
            "Cosmetic asset exceeded maximum allowed size.",
        ));
    }

    let actual_sha = sha256_hex_lowercase(&bytes);
    if let Some(ref hdr) = header_sha {
        if !is_valid_sha256_hex(hdr) || hdr != &actual_sha {
            return Err(MapleApiError::new(
                MapleApiErrorKind::ValidationFailed,
                Some(status),
                "Cosmetic asset failed X-Maple-Asset-Sha256 integrity verification.",
            ));
        }
    }
    if let Some(expected) = expected_sha256.map(|s| s.trim().to_ascii_lowercase()).filter(|s| !s.is_empty()) {
        if expected != actual_sha {
            return Err(MapleApiError::new(
                MapleApiErrorKind::ValidationFailed,
                Some(status),
                "Cosmetic asset SHA-256 did not match expected manifest hash.",
            ));
        }
    }
    if require_bbmodel_json {
        serde_json::from_slice::<serde_json::Value>(&bytes).map_err(|e| {
            MapleApiError::new(
                MapleApiErrorKind::InvalidResponse,
                Some(status),
                format!("Invalid .bbmodel geometry JSON: {e}"),
            )
        })?;
    }

    Ok(AssetFetchOutcome::Modified {
        bytes,
        sha256_hex: actual_sha,
        etag,
        content_type,
    })
}

pub fn start_discord_link_err(base: &str, session: &MapleSession) -> Result<String, MapleApiError> {
    let url = validate_api_url(&format!("{base}/launcher/auth/discord-link-url"))?;
    let parsed: DiscordLinkStartResponse =
        send_get_with_retry(&url, &session.access_token, "Could not start Discord linking")?;
    let raw_url = parsed
        .authorize_url
        .or(parsed.url)
        .ok_or_else(|| {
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
        || (!is_loopback_test && !ALLOWED_API_HOSTS.contains(&host.as_str()) && host != "discord.com")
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
    let parsed: TransactionsResponse =
        send_get_with_retry(&url, &session.access_token, "Could not fetch Maple Shards history")?;
    Ok(parsed.transactions)
}

pub fn fetch_transactions(base: &str, session: &MapleSession) -> Result<Vec<MapleShardTransaction>, String> {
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
    let url = validate_api_url(&format!("{base}/client/cosmetics/equipped"))?;
    let client = shared_http_client()?;
    let res = client
        .patch(url)
        .bearer_auth(&session.access_token)
        .json(&serde_json::json!({
            "cosmeticId": cosmetic_id,
            "equipped": equipped,
        }))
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
        let mut equipped_by_id: HashMap<String, MapleCosmeticItem> = HashMap::new();
        for item in normalized_equipped {
            equipped_by_id.insert(item.id.clone(), item);
        }
        for c in &mut updated.cosmetics {
            if let Some(fresh) = equipped_by_id.remove(&c.id) {
                c.equipped = true;
                if fresh.description.is_some() {
                    c.description = fresh.description;
                }
                if fresh.preview_url.is_some() {
                    c.preview_url = fresh.preview_url;
                }
                if fresh.owned.is_some() {
                    c.owned = fresh.owned;
                }
                if fresh.texture_url.is_some() {
                    c.texture_url = fresh.texture_url;
                }
                if fresh.model_format.is_some() {
                    c.model_format = fresh.model_format;
                }
                if fresh.asset_version.is_some() {
                    c.asset_version = fresh.asset_version;
                }
                if fresh.model_url.is_some() {
                    c.model_url = fresh.model_url;
                }
                if fresh.model_sha256.is_some() {
                    c.model_sha256 = fresh.model_sha256;
                }
                if fresh.texture_sha256.is_some() {
                    c.texture_sha256 = fresh.texture_sha256;
                }
            } else {
                c.equipped = false;
            }
        }
        for (_, mut added) in equipped_by_id {
            added.equipped = true;
            updated.cosmetics.push(added);
        }
    }
    Ok(updated)
}

pub fn equip_cosmetic(
    base: &str,
    session: &MapleSession,
    cosmetic_id: &str,
    equipped: bool,
) -> Result<MapleAccountSnapshot, String> {
    equip_cosmetic_err(base, session, cosmetic_id, equipped).map_err(Into::into)
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct BadgeEquipResponse {
    #[serde(default)]
    snapshot: Option<WireLauncherSnapshot>,
    #[serde(default)]
    account: Option<WireLauncherSnapshot>,
    #[serde(default)]
    equipped_badge_id: Option<String>,
    #[serde(default)]
    badges: Option<Vec<WireBadge>>,
}

/// Equips or clears the user's single post-name badge (`PATCH /api/v1/client/badges/equipped`).
pub fn equip_badge_err(
    base: &str,
    session: &MapleSession,
    badge_id: Option<&str>,
) -> Result<MapleAccountSnapshot, MapleApiError> {
    let clean_id = badge_id
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(|s| s.to_string());
    let url = validate_api_url(&format!("{base}/client/badges/equipped"))?;
    let client = shared_http_client()?;
    let res = client
        .patch(url)
        .bearer_auth(&session.access_token)
        .json(&serde_json::json!({
            "badgeId": clean_id,
        }))
        .send()
        .map_err(|e| classify_reqwest_error("Could not update equipped badge", &e))?;
    let parsed: BadgeEquipResponse = read_json_response(res)?;
    let now_secs = now_unix_secs();
    if let Some(wire) = parsed.snapshot.or(parsed.account) {
        let mut snap = wire.into_snapshot(now_secs);
        snap.signed_in = true;
        return Ok(snap);
    }
    let mut updated = session.snapshot.clone();
    updated.signed_in = true;
    if let Some(list) = parsed.badges {
        let mut normalized: Vec<MapleBadgeInfo> = list
            .into_iter()
            .filter_map(|b| normalize_wire_badge_preserving_owned(b, now_secs))
            .collect();
        normalized.sort_by(|a, b| a.priority.cmp(&b.priority).then_with(|| a.label.cmp(&b.label)));
        updated.badge_details = normalized;
    }
    let req_selection = parsed
        .equipped_badge_id
        .or_else(|| Some(clean_id.unwrap_or_default()));
    updated.equipped_badge_id = normalize_equipped_badge_selection(
        &mut updated.badge_details,
        req_selection.as_deref(),
    );
    updated.badges = updated
        .badge_details
        .iter()
        .filter(|b| b.equipped)
        .map(|b| b.id.clone())
        .collect();
    updated.synced_at = Some(now_secs.to_string());
    Ok(updated)
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct PartnerParticipationResponse {
    #[serde(default)]
    snapshot: Option<WireLauncherSnapshot>,
    #[serde(default)]
    account: Option<WireLauncherSnapshot>,
}

/// Reports participation on a partner server to the Maple backend (`POST /api/v1/client/partners/participation`).
/// The backend is the sole authority for whether a partner badge is unlocked or updated.
pub fn report_partner_participation_err(
    base: &str,
    session: &MapleSession,
    partner_id_or_address: &str,
) -> Result<MapleAccountSnapshot, MapleApiError> {
    let clean = partner_id_or_address.trim();
    if clean.is_empty() {
        return Err(MapleApiError::new(
            MapleApiErrorKind::ValidationFailed,
            Some(400),
            "Missing partner identifier or server address.",
        ));
    }
    let url = validate_api_url(&format!("{base}/client/partners/participation"))?;
    let client = shared_http_client()?;
    let res = client
        .post(url)
        .bearer_auth(&session.access_token)
        .json(&serde_json::json!({
            "partnerIdOrAddress": clean,
        }))
        .send()
        .map_err(|e| classify_reqwest_error("Could not verify partner participation", &e))?;
    let parsed: PartnerParticipationResponse = read_json_response(res)?;
    let now_secs = now_unix_secs();
    if let Some(wire) = parsed.snapshot.or(parsed.account) {
        let mut snap = wire.into_snapshot(now_secs);
        snap.signed_in = true;
        return Ok(snap);
    }
    let mut updated = session.snapshot.clone();
    updated.signed_in = true;
    updated.synced_at = Some(now_secs.to_string());
    Ok(updated)
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct PartnerServerItem {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub name: String,
    #[serde(alias = "ip", alias = "host", default)]
    pub address: String,
    #[serde(default)]
    pub description: Option<String>,
    #[serde(alias = "iconUrl", default)]
    pub logo_url: Option<String>,
    #[serde(default)]
    pub banner_url: Option<String>,
    #[serde(default)]
    pub tags: Vec<String>,
    #[serde(default)]
    pub website_url: Option<String>,
    #[serde(default)]
    pub discord_url: Option<String>,
    #[serde(default)]
    pub featured: bool,
    #[serde(default)]
    pub partner_tag: Option<String>,
}

#[derive(Deserialize)]
#[serde(untagged)]
enum WirePartnerServersResponse {
    List(Vec<PartnerServerItem>),
    Envelope {
        #[serde(default)]
        servers: Option<Vec<PartnerServerItem>>,
        #[serde(default)]
        partners: Option<Vec<PartnerServerItem>>,
        #[serde(default)]
        items: Option<Vec<PartnerServerItem>>,
    },
}

fn sanitize_https_url(raw: Option<String>) -> Option<String> {
    let trimmed = raw?.trim().to_string();
    if trimmed.is_empty() {
        return None;
    }
    let url = Url::parse(&trimmed).ok()?;
    let host = url.host_str().map(|h| h.to_ascii_lowercase()).unwrap_or_default();
    let loopback = cfg!(test) && (host == "127.0.0.1" || host == "localhost");
    if (url.scheme() == "https" || loopback)
        && url.username().is_empty()
        && url.password().is_none()
        && !host.is_empty()
    {
        Some(trimmed)
    } else {
        None
    }
}

/// Fetches backend-published partnered servers (`GET /api/v1/client/servers/partners`).
/// Never invents local partner servers or player counts; validates addresses and HTTPS URLs.
pub fn fetch_partner_servers_err(
    base: &str,
    access_token: Option<&str>,
) -> Result<Vec<PartnerServerItem>, MapleApiError> {
    let url = validate_api_url(&format!("{base}/client/servers/partners"))?;
    let client = shared_http_client()?;
    let mut req = client.get(url);
    if let Some(tok) = access_token.map(str::trim).filter(|t| !t.is_empty()) {
        req = req.bearer_auth(tok);
    }
    let res = req
        .send()
        .map_err(|e| classify_reqwest_error("Could not load Maple partnered servers", &e))?;
    let parsed: WirePartnerServersResponse = read_json_response(res)?;
    let raw_items = match parsed {
        WirePartnerServersResponse::List(items) => items,
        WirePartnerServersResponse::Envelope {
            servers,
            partners,
            items,
        } => servers.or(partners).or(items).unwrap_or_default(),
    };
    let mut out = Vec::with_capacity(raw_items.len());
    for mut item in raw_items {
        item.id = item.id.trim().to_string();
        item.name = item.name.trim().to_string();
        item.address = item.address.trim().to_string();
        if item.name.is_empty() || !crate::servers::valid_address(&item.address) {
            continue;
        }
        if item.id.is_empty() {
            item.id = item.address.to_ascii_lowercase();
        }
        item.description = item
            .description
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty());
        item.logo_url = sanitize_https_url(item.logo_url);
        item.banner_url = sanitize_https_url(item.banner_url);
        item.website_url = sanitize_https_url(item.website_url);
        item.discord_url = sanitize_https_url(item.discord_url);
        item.partner_tag = item
            .partner_tag
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty());
        item.tags = item
            .tags
            .into_iter()
            .map(|t| t.trim().to_string())
            .filter(|t| !t.is_empty())
            .collect();
        out.push(item);
    }
    Ok(out)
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
    sync_remote_settings_err(base, session, reduce_motion, performance_pack_choice).map_err(Into::into)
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
        let mut badges: Vec<MapleBadgeInfo> = v
            .badges
            .into_iter()
            .filter_map(|b| normalize_wire_badge(b, now_secs))
            .collect();
        let explicit_eq = v
            .equipped_badge
            .and_then(|b| normalize_wire_badge(b, now_secs));
        if let Some(ref eq) = explicit_eq {
            if !badges.iter().any(|b| b.id == eq.id) {
                badges.push(eq.clone());
            }
        }
        badges.sort_by(|a, b| a.priority.cmp(&b.priority).then_with(|| a.label.cmp(&b.label)));
        let equipped_badge_id = normalize_equipped_badge_selection(
            &mut badges,
            v.equipped_badge_id
                .as_deref()
                .or_else(|| explicit_eq.as_ref().map(|b| b.id.as_str())),
        );
        let equipped_badge = explicit_eq.or_else(|| {
            resolve_single_equipped_badge(&badges, equipped_badge_id.as_deref())
        });
        let rank = resolve_authoritative_rank(
            v.primary_role
                .as_ref()
                .map(|r| r.id.as_str())
                .filter(|s| !s.trim().is_empty())
                .or(v.rank.as_deref())
                .or(v.role.as_deref())
                .or_else(|| {
                    badges
                        .iter()
                        .find(|b| b.category == "staff" || b.category == "role")
                        .map(|b| b.id.as_str())
                }),
            v.maple_plus_active,
            v.maple_verified,
        );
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
                rank,
                primary_role: v.primary_role,
                maple_icon: v.maple_icon,
                equipped_badge,
                badges,
                equipped_cosmetics,
            },
        );
    }

    Ok(VerifiedPlayersLookupResult {
        verified_uuids: parsed.verified_uuids,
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
            skin_url: Some("https://mc-heads.net/avatar/0123456789abcdef0123456789abcdef/96".to_string()),
            skin_variant: Some("classic".to_string()),
            minecraft_verified: true,
            verified_badge: true,
            role: Some("developer".to_string()),
            primary_role: None,
            maple_icon: None,
            equipped_badge_id: Some("creator_partner".to_string()),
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
                    description: None,
                    preview_url: None,
                    owned: Some(true),
                    equipped: true,
                    texture_url: None,
                    model_format: Some("bbmodel".to_string()),
                    asset_version: Some("v1".to_string()),
                    model_url: None,
                    model_sha256: None,
                    texture_sha256: None,
                    animation: None,
                    granted_at_iso: None,
                },
                MapleCosmeticItem {
                    id: "maple-wings-frost".to_string(),
                    cosmetic_id: Some("maple-wings-frost".to_string()),
                    kind: "wings".to_string(),
                    name: "Frost Wings".to_string(),
                    cosmetic_name: Some("Frost Wings".to_string()),
                    description: None,
                    preview_url: None,
                    owned: Some(true),
                    equipped: false,
                    texture_url: None,
                    model_format: Some("bbmodel".to_string()),
                    asset_version: Some("v1".to_string()),
                    model_url: None,
                    model_sha256: None,
                    texture_sha256: None,
                    animation: None,
                    granted_at_iso: None,
                },
            ],
            catalog_cosmetics: Vec::new(),
            synced_settings: None,
            optional_maple_account: None,
            approved_cdn_hosts: Vec::new(),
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
        assert!(validate_api_url("https://staging.mapleclient.net/api/v1").is_ok());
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
            mod_bootstrap: None,
            mod_bootstrap_etag: None,
            approved_cdn_hosts: vec!["cdn.mapleclient.net".to_string()],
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
        assert_eq!(payload.approved_cdn_hosts, vec!["cdn.mapleclient.net".to_string()]);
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
                        r#"{"error":"Refresh token reuse detected","code":"REFRESH_TOKEN_REUSE_DETECTED","status":401,"retryAfterSeconds":30}"#,
                    );
                }
            }
        });

        let store = MemoryMapleStore::default();
        let session = exchange_minecraft_session(&base, "mc-secret-token", Some("Test PC"), &store).unwrap();
        assert_eq!(session.access_token, "mpl_la_1");
        assert!(session.refresh_expires_at_epoch.is_some());
        assert_eq!(store.load().unwrap().as_deref(), Some("mpl_lr_1"));
        assert_eq!(session.snapshot.pending_shards_balance, 25);
        assert_eq!(session.snapshot.badge_details.len(), 2);

        let err = refresh_session_with_token_err(&base, "mpl_lr_1", &store).unwrap_err();
        assert!(err.is_reuse_detected());
        assert_eq!(err.retry_after_seconds, Some(30));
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
            mod_bootstrap: None,
            mod_bootstrap_etag: None,
            approved_cdn_hosts: Vec::new(),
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
                    write_http_json(
                        &mut stream,
                        "200 OK",
                        r##"{"verifiedUuids":["aaaaaaaa000011112222333344445555"],"players":{"aaaaaaaa000011112222333344445555":{"minecraftUuid":"aaaaaaaa000011112222333344445555","username":"Buddy","mapleVerified":true,"maplePlusActive":true,"maplePlusPlanId":"6m","badges":[{"id":"creator_partner","name":"Creator Partner","category":"partner","colorHex":"#A855F7","colorToken":"purple","iconKey":"video","priority":60,"source":"admin_grant","equipped":true,"expiresAtIso":null}],"equippedCosmetics":[{"id":"cape-2","kind":"cloaks","name":"Sky Cloak","equipped":true,"modelFormat":"bbmodel","assetVersion":"v2","modelUrl":"https://cdn.mapleclient.net/cape-2.bbmodel","modelSha256":"0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef","textureUrl":null}]}}}"##,
                    );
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
        assert_eq!(lookup.verified_uuids, vec!["aaaaaaaa000011112222333344445555".to_string()]);
        let buddy = lookup.players.get("aaaaaaaa000011112222333344445555").unwrap();
        assert_eq!(buddy.username.as_deref(), Some("Buddy"));
        assert_eq!(buddy.badges[0].color_hex, "#A855F7");
        assert_eq!(buddy.equipped_cosmetics[0].name, "Sky Cloak");
        assert_eq!(buddy.equipped_cosmetics[0].model_format.as_deref(), Some("bbmodel"));
        assert_eq!(buddy.equipped_cosmetics[0].asset_version.as_deref(), Some("v2"));
        assert_eq!(hits.load(Ordering::SeqCst), 2);
        server.join().unwrap();
    }

    #[test]
    fn execute_with_refresh_refreshes_once_on_401_and_preserves_valid_mod_token() {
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
                    write_http_json(&mut stream, "401 Unauthorized", r#"{"error":"expired","code":"UNAUTHORIZED"}"#);
                } else if req_line.starts_with("POST /client/auth/refresh") {
                    let body = format!(
                        r#"{{"accessToken":"fresh-access","refreshToken":"fresh-refresh","accessExpiresAtIso":"2099-01-01T01:00:00Z","tokenType":"Bearer","snapshot":{snap_json}}}"#
                    );
                    write_http_json(&mut stream, "200 OK", &body);
                } else if req_line.starts_with("GET /launcher/me") && auth == "Bearer fresh-access" {
                    write_http_json(&mut stream, "200 OK", &format!(r#"{{"snapshot":{snap_json}}}"#));
                }
            }
        });

        let state = MapleAuthState::default();
        let valid_mod_exp = now_unix_secs() + 600;
        state.set_session(MapleSession {
            access_token: "stale-access".to_string(),
            refresh_token: Some("old-refresh".to_string()),
            mod_token: Some("mpl_md_still_valid".to_string()),
            mod_token_expires_at_epoch: Some(valid_mod_exp),
            expires_at_epoch: None,
            refresh_expires_at_epoch: None,
            snapshot: sample_snapshot(),
            mod_bootstrap: None,
            mod_bootstrap_etag: Some("\"etag-boot-1\"".to_string()),
            approved_cdn_hosts: vec!["cdn.mapleclient.net".to_string()],
        });
        let store = MemoryMapleStore::default();
        let synced = execute_with_refresh(&state, &base, &store, |s| sync_account_err(&base, s)).unwrap();
        assert!(synced.signed_in);
        assert_eq!(store.load().unwrap().as_deref(), Some("fresh-refresh"));
        let sess_after = state.session.lock().unwrap().clone().unwrap();
        assert_eq!(sess_after.mod_token.as_deref(), Some("mpl_md_still_valid"));
        assert_eq!(sess_after.mod_token_expires_at_epoch, Some(valid_mod_exp));
        assert_eq!(sess_after.mod_bootstrap_etag.as_deref(), Some("\"etag-boot-1\""));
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
                    write_http_json(&mut stream, "200 OK", &format!(r#"{{"snapshot":{snap_json}}}"#));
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
            mod_bootstrap: None,
            mod_bootstrap_etag: None,
            approved_cdn_hosts: Vec::new(),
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
            r#"{"accessToken":"mpl_la_2","expiresInSec":900,"tokenType":"Bearer","snapshot":{"userId":"u-9","username":"Aliased","syncedSettings":{"reduceMotion":true,"updatedAtIso":"2026-12-11T01:00:00Z"},"syncedAtIso":"2026-12-11T01:00:00Z"}}"#,
        )
        .unwrap();
        let aliased = session_from_exchange(wire_aliases, None, 1_700_000_000);
        assert_eq!(aliased.expires_at_epoch, Some(1_700_000_900));
        assert_eq!(aliased.snapshot.account_id.as_deref(), Some("u-9"));
        assert_eq!(aliased.snapshot.synced_at.as_deref(), Some("2026-12-11T01:00:00Z"));
        assert_eq!(
            aliased.snapshot.synced_settings.and_then(|s| s.updated_at).as_deref(),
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
            mod_bootstrap: None,
            mod_bootstrap_etag: None,
            approved_cdn_hosts: Vec::new(),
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
                    write_http_json(&mut stream, "503 Service Unavailable", r#"{"error":"busy"}"#);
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
            mod_bootstrap: None,
            mod_bootstrap_etag: None,
            approved_cdn_hosts: Vec::new(),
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

        let first_err = renew_mod_token_for_bridge(
            &state,
            &base,
            store.as_ref(),
            Some("mpl_md_deduped"),
        );
        assert!(matches!(first_err, ModTokenRenewalOutcome::Unavailable(_)));
        assert_eq!(mint_hits.load(Ordering::SeqCst), 2);

        let second_err = renew_mod_token_for_bridge(
            &state,
            &base,
            store.as_ref(),
            Some("mpl_md_deduped"),
        );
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
            mod_bootstrap: None,
            mod_bootstrap_etag: None,
            approved_cdn_hosts: Vec::new(),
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

    #[test]
    fn pkce_handoff_targets_launcher_handoff_and_rejects_missing_or_forged_state() {
        let (url, pending, listener) =
            begin_pkce_browser_handoff_with_label("https://mapleclient.net", Some("Gaming Rig"))
                .unwrap();
        let parsed = Url::parse(&url).unwrap();
        assert_eq!(parsed.path(), "/auth/launcher-handoff");
        let params: HashMap<String, String> = parsed.query_pairs().into_owned().collect();
        assert_eq!(params.get("state").map(String::as_str), Some(pending.state.as_str()));
        assert_eq!(params.get("code_challenge_method").map(String::as_str), Some("S256"));
        assert_eq!(params.get("device_label").map(String::as_str), Some("Gaming Rig"));
        assert!(!params.contains_key("client"));

        let port = listener.local_addr().unwrap().port();
        let expected_state = pending.state.clone();
        let sender = std::thread::spawn(move || {
            // 1. Forged cancellation without matching state must be rejected with 400 and not cancel.
            let mut s1 = std::net::TcpStream::connect(("127.0.0.1", port)).unwrap();
            let _ = s1.write_all(b"GET /callback?error=access_denied HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n");
            let mut r1 = String::new();
            let _ = s1.read_to_string(&mut r1);
            assert!(r1.starts_with("HTTP/1.1 400"));

            // 2. Omitted state with code must be rejected with 400.
            let mut s2 = std::net::TcpStream::connect(("127.0.0.1", port)).unwrap();
            let _ = s2.write_all(b"GET /callback?code=forged HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n");
            let mut r2 = String::new();
            let _ = s2.read_to_string(&mut r2);
            assert!(r2.starts_with("HTTP/1.1 400"));

            // 3. Valid state + code succeeds with 200 OK.
            let mut s3 = std::net::TcpStream::connect(("127.0.0.1", port)).unwrap();
            let _ = s3.write_all(
                format!("GET /callback?code=mpl_pk_valid&state={expected_state} HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n")
                    .as_bytes(),
            );
            let mut r3 = String::new();
            let _ = s3.read_to_string(&mut r3);
            assert!(r3.starts_with("HTTP/1.1 200"));
        });

        let cancel = AtomicBool::new(false);
        let code = wait_for_pkce_callback(
            listener,
            &pending.state,
            &cancel,
            Duration::from_secs(5),
        )
        .unwrap();
        assert_eq!(code, "mpl_pk_valid");
        sender.join().unwrap();
    }

    #[test]
    fn pkce_cancellation_with_valid_state_aborts_cleanly() {
        let (_url, pending, listener) = begin_pkce_browser_handoff("https://mapleclient.net").unwrap();
        let port = listener.local_addr().unwrap().port();
        let expected_state = pending.state.clone();
        let sender = std::thread::spawn(move || {
            let mut s = std::net::TcpStream::connect(("127.0.0.1", port)).unwrap();
            let _ = s.write_all(
                format!("GET /callback?error=access_denied&state={expected_state} HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n")
                    .as_bytes(),
            );
        });
        let cancel = AtomicBool::new(false);
        let err = wait_for_pkce_callback(
            listener,
            &pending.state,
            &cancel,
            Duration::from_secs(5),
        )
        .unwrap_err();
        assert!(err.contains("access_denied"));
        sender.join().unwrap();
    }

    #[test]
    fn mod_bootstrap_supports_etag_304_and_updates_payload_without_clobbering_settings() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");

        let server = std::thread::spawn(move || {
            for i in 0..2 {
                let (mut stream, _) = listener.accept().unwrap();
                let mut reader = BufReader::new(&stream);
                let mut req_line = String::new();
                let _ = reader.read_line(&mut req_line);
                assert!(req_line.starts_with("GET /client/mod/bootstrap"));
                let mut if_none_match = String::new();
                loop {
                    let mut h = String::new();
                    if reader.read_line(&mut h).is_err() || h.trim().is_empty() {
                        break;
                    }
                    if let Some((k, v)) = h.split_once(':') {
                        if k.trim().eq_ignore_ascii_case("if-none-match") {
                            if_none_match = v.trim().to_string();
                        }
                    }
                }
                if i == 0 {
                    let body = serde_json::json!({
                        "minecraftUuid": "0123456789abcdef0123456789abcdef",
                        "username": "BootstrapUser",
                        "mapleVerified": true,
                        "tokenScope": "mod",
                        "scopes": ["mod:read"],
                        "maplePlus": { "active": true, "planId": "12m", "expiresAtIso": "2099-01-01T00:00:00Z" },
                        "badges": [{ "id": "developer", "name": "Developer", "category": "staff", "colorToken": "blue", "priority": 40, "equipped": true }],
                        "equippedCosmetics": [{
                            "id": "cape-3d",
                            "kind": "cloaks",
                            "name": "Ember 3D Cape",
                            "modelFormat": "bbmodel",
                            "assetVersion": "v3",
                            "modelUrl": "https://cdn.mapleclient.net/models/cape-3d.bbmodel",
                            "modelSha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
                        }],
                        "features": { "cosmetics3d": true, "waypoints": false },
                        "approvedCdnHosts": ["cdn.mapleclient.net"],
                        "syncedAtIso": "2026-12-11T12:00:00Z"
                    }).to_string();
                    let resp = format!(
                        "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nETag: \"boot-v1\"\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                        body.len()
                    );
                    let _ = stream.write_all(resp.as_bytes());
                } else {
                    assert_eq!(if_none_match, "\"boot-v1\"");
                    let _ = stream.write_all(
                        b"HTTP/1.1 304 Not Modified\r\nETag: \"boot-v1\"\r\nConnection: close\r\n\r\n",
                    );
                }
            }
        });

        let first = fetch_mod_bootstrap_with_etag_err(&base, Some("mpl_md_1"), None).unwrap();
        let (boot, etag) = match first {
            ModBootstrapFetchResult::Updated { payload, etag } => (payload, etag),
            other => panic!("Expected Updated, got {other:?}"),
        };
        assert_eq!(etag.as_deref(), Some("\"boot-v1\""));
        assert!(boot.maple_plus);
        assert_eq!(boot.features.get("cosmetics3d"), Some(&true));
        assert_eq!(boot.features.get("waypoints"), Some(&false));

        let second = fetch_mod_bootstrap_with_etag_err(&base, Some("mpl_md_1"), etag.as_deref()).unwrap();
        assert_eq!(second, ModBootstrapFetchResult::NotModified);

        let mut sess = MapleSession {
            access_token: "mpl_la_1".to_string(),
            refresh_token: Some("mpl_lr_1".to_string()),
            mod_token: Some("mpl_md_1".to_string()),
            mod_token_expires_at_epoch: Some(now_unix_secs() + 600),
            expires_at_epoch: Some(now_unix_secs() + 600),
            refresh_expires_at_epoch: None,
            snapshot: sample_snapshot(),
            mod_bootstrap: None,
            mod_bootstrap_etag: None,
            approved_cdn_hosts: Vec::new(),
        };
        sess.snapshot.synced_settings = Some(MapleSyncedSettings {
            reduce_motion: Some(true),
            performance_pack_choice: Some("accepted".to_string()),
            updated_at: Some("2026-12-10T00:00:00Z".to_string()),
        });
        apply_bootstrap_to_session(&mut sess, boot, etag, now_unix_secs());
        assert_eq!(sess.snapshot.synced_settings.as_ref().unwrap().reduce_motion, Some(true));
        let payload = build_mod_payload(Some(&sess), None);
        assert_eq!(payload.username.as_deref(), Some("BootstrapUser"));
        assert_eq!(payload.features.get("cosmetics3d"), Some(&true));
        assert_eq!(payload.approved_cdn_hosts, vec!["cdn.mapleclient.net".to_string()]);
        assert_eq!(payload.cosmetics[0].model_format.as_deref(), Some("bbmodel"));
        server.join().unwrap();
    }

    #[test]
    fn revoking_mod_or_current_session_invalidates_local_tokens_immediately() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");

        let server = std::thread::spawn(move || {
            for i in 0..3 {
                let (mut stream, _) = listener.accept().unwrap();
                let (req_line, _, _) = read_http_request(&mut stream);
                if i == 0 {
                    assert!(req_line.starts_with("GET /client/auth/sessions"));
                    write_http_json(
                        &mut stream,
                        "200 OK",
                        r#"{"sessions":[
                            {"id":"sess-launcher","familyId":"fam-1","tokenScope":"launcher:full","deviceLabel":"Maple Launcher","createdAtIso":"2026-12-01T00:00:00Z","lastSeenAtIso":"2026-12-11T00:00:00Z","accessExpiresAtIso":"2026-12-11T01:00:00Z","refreshExpiresAtIso":"2027-01-11T00:00:00Z","current":true},
                            {"id":"sess-mod","familyId":"fam-2","tokenScope":"mod:read","deviceLabel":"Maple Fabric Mod","createdAtIso":"2026-12-11T00:00:00Z","lastSeenAtIso":"2026-12-11T00:00:00Z","accessExpiresAtIso":"2026-12-11T00:15:00Z","refreshExpiresAtIso":"2026-12-11T00:15:00Z","current":false}
                        ]}"#,
                    );
                } else if i == 1 {
                    assert!(req_line.starts_with("DELETE /client/auth/sessions/sess-mod"));
                    write_http_json(&mut stream, "200 OK", r#"{"revokedCount":1}"#);
                } else {
                    assert!(req_line.starts_with("DELETE /client/auth/sessions/sess-launcher"));
                    write_http_json(&mut stream, "200 OK", r#"{"revokedCount":1}"#);
                }
            }
        });

        let now = now_unix_secs();
        let state = MapleAuthState::default();
        let sess = MapleSession {
            access_token: "mpl_la_main".to_string(),
            refresh_token: Some("mpl_lr_main".to_string()),
            mod_token: Some("mpl_md_live".to_string()),
            mod_token_expires_at_epoch: Some(now + 600),
            expires_at_epoch: Some(now + 600),
            refresh_expires_at_epoch: None,
            snapshot: sample_snapshot(),
            mod_bootstrap: None,
            mod_bootstrap_etag: None,
            approved_cdn_hosts: Vec::new(),
        };
        state.set_session(sess.clone());
        let store = MemoryMapleStore::default();
        store.save("mpl_lr_main").unwrap();

        let listed = list_sessions_err(&base, &sess).unwrap();
        state.record_sessions_metadata(&listed);

        let mod_outcome = revoke_session_by_id_with_state(&state, &base, &store, "sess-mod").unwrap();
        assert!(mod_outcome.revoked_mod_session);
        assert!(!mod_outcome.revoked_current_session);
        assert!(state.session.lock().unwrap().as_ref().unwrap().mod_token.is_none());
        assert_eq!(store.load().unwrap().as_deref(), Some("mpl_lr_main"));

        let cur_outcome = revoke_session_by_id_with_state(&state, &base, &store, "sess-launcher").unwrap();
        assert!(cur_outcome.revoked_current_session);
        assert!(state.session.lock().unwrap().is_none());
        assert!(store.load().unwrap().is_none());
        server.join().unwrap();
    }

    #[test]
    fn verifies_bbmodel_asset_sha256_etag_and_rejects_unapproved_hosts() {
        let model_bytes = br#"{"name":"autumn_cape","elements":[]}"#;
        let actual_sha = sha256_hex_lowercase(model_bytes);
        assert!(validate_cosmetic_asset_url(
            "https://untrusted.attacker.example/cape.bbmodel",
            &["cdn.mapleclient.net".to_string()]
        )
        .is_err());
        assert!(validate_cosmetic_asset_url(
            "https://cdn.mapleclient.net/cape.bbmodel",
            &["cdn.mapleclient.net".to_string()]
        )
        .is_ok());

        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let asset_url = format!("http://127.0.0.1:{port}/cosmetics/cape-1/model?v=1");
        let sha_for_srv = actual_sha.clone();
        let server = std::thread::spawn(move || {
            for i in 0..3 {
                let (mut stream, _) = listener.accept().unwrap();
                let mut reader = BufReader::new(&stream);
                let mut line = String::new();
                let _ = reader.read_line(&mut line);
                loop {
                    let mut h = String::new();
                    if reader.read_line(&mut h).is_err() || h.trim().is_empty() {
                        break;
                    }
                }
                if i == 0 {
                    let resp = format!(
                        "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nETag: \"m-1\"\r\nX-Maple-Asset-Sha256: {sha_for_srv}\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                        model_bytes.len()
                    );
                    let _ = stream.write_all(resp.as_bytes());
                    let _ = stream.write_all(model_bytes);
                } else if i == 1 {
                    let _ = stream.write_all(
                        b"HTTP/1.1 304 Not Modified\r\nETag: \"m-1\"\r\nConnection: close\r\n\r\n",
                    );
                } else {
                    let bad_body = br#"{"name":"tampered"}"#;
                    let resp = format!(
                        "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nX-Maple-Asset-Sha256: {sha_for_srv}\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                        bad_body.len()
                    );
                    let _ = stream.write_all(resp.as_bytes());
                    let _ = stream.write_all(bad_body);
                }
            }
        });

        let ok = fetch_verified_cosmetic_asset_err(
            &asset_url,
            &[],
            Some(&actual_sha),
            None,
            None,
            true,
        )
        .unwrap();
        assert!(matches!(ok, AssetFetchOutcome::Modified { .. }));

        let not_mod = fetch_verified_cosmetic_asset_err(
            &asset_url,
            &[],
            Some(&actual_sha),
            Some("\"m-1\""),
            None,
            true,
        )
        .unwrap();
        assert_eq!(not_mod, AssetFetchOutcome::NotModified);

        let err = fetch_verified_cosmetic_asset_err(
            &asset_url,
            &[],
            Some(&actual_sha),
            None,
            None,
            true,
        )
        .unwrap_err();
        assert_eq!(err.kind, MapleApiErrorKind::ValidationFailed);
        server.join().unwrap();
    }

    #[test]
    fn update_snapshot_synchronizes_equipped_cosmetics_into_mod_bootstrap_and_clears_etag() {
        let state = MapleAuthState::default();
        let initial_hat = MapleCosmeticItem {
            id: "hat-maple".to_string(),
            cosmetic_id: None,
            kind: "hats".to_string(),
            name: "Maple Crown".to_string(),
            cosmetic_name: None,
            description: None,
            preview_url: None,
            owned: Some(true),
            equipped: true,
            texture_url: Some("https://cdn.mapleclient.net/hat.png".to_string()),
            model_format: Some("bbmodel".to_string()),
            asset_version: Some("v2".to_string()),
            model_url: Some("https://cdn.mapleclient.net/hat.bbmodel".to_string()),
            model_sha256: Some("a".repeat(64)),
            texture_sha256: Some("b".repeat(64)),
            animation: None,
            granted_at_iso: None,
        };
        let spare_wings = MapleCosmeticItem {
            id: "wings-amber".to_string(),
            cosmetic_id: None,
            kind: "wings".to_string(),
            name: "Amber Wings".to_string(),
            cosmetic_name: None,
            description: None,
            preview_url: None,
            owned: Some(true),
            equipped: false,
            texture_url: Some("https://cdn.mapleclient.net/wings.png".to_string()),
            model_format: Some("bbmodel".to_string()),
            asset_version: Some("v1".to_string()),
            model_url: Some("https://cdn.mapleclient.net/wings.bbmodel".to_string()),
            model_sha256: Some("c".repeat(64)),
            texture_sha256: Some("d".repeat(64)),
            animation: None,
            granted_at_iso: None,
        };

        let mut snap = sample_snapshot();
        snap.cosmetics = vec![initial_hat.clone(), spare_wings.clone()];
        let boot = ModBootstrapPayload {
            equipped_cosmetics: vec![initial_hat.clone()],
            ..ModBootstrapPayload::default()
        };
        state.set_session(MapleSession {
            access_token: "mpl_la_1".to_string(),
            refresh_token: Some("mpl_lr_1".to_string()),
            mod_token: Some("mpl_md_1".to_string()),
            mod_token_expires_at_epoch: Some(now_unix_secs() + 600),
            expires_at_epoch: Some(now_unix_secs() + 600),
            refresh_expires_at_epoch: None,
            snapshot: snap.clone(),
            mod_bootstrap: Some(boot),
            mod_bootstrap_etag: Some("\"etag-initial\"".to_string()),
            approved_cdn_hosts: vec!["cdn.mapleclient.net".to_string()],
        });

        // Swap to wings while unequipping hat (with wings omitting modelUrl in brief equip response)
        let mut updated = snap.clone();
        updated.cosmetics = vec![
            MapleCosmeticItem { equipped: false, ..initial_hat.clone() },
            MapleCosmeticItem {
                equipped: true,
                model_url: None,
                texture_url: None,
                model_sha256: None,
                texture_sha256: None,
                ..spare_wings.clone()
            },
        ];
        state.update_snapshot(updated);

        let guard = state.session.lock().unwrap();
        let sess = guard.as_ref().unwrap();
        assert!(sess.mod_bootstrap_etag.is_none());
        let payload = build_mod_payload(Some(sess), None);
        assert_eq!(payload.cosmetics.len(), 1);
        assert_eq!(payload.cosmetics[0].id, "wings-amber");
        assert_eq!(
            payload.cosmetics[0].model_url.as_deref(),
            Some("https://cdn.mapleclient.net/wings.bbmodel")
        );
        drop(guard);

        // Unequip all cosmetics
        let mut none_equipped = snap;
        none_equipped.cosmetics = vec![
            MapleCosmeticItem { equipped: false, ..initial_hat },
            MapleCosmeticItem { equipped: false, ..spare_wings },
        ];
        state.update_snapshot(none_equipped);
        let guard2 = state.session.lock().unwrap();
        let payload2 = build_mod_payload(guard2.as_ref(), None);
        assert!(payload2.cosmetics.is_empty());
    }
}
