//! Unified Maple Client account, entitlements, Shards, Discord link, and cosmetics synchronization.
//!
//! Security & authority rules:
//! * The Maple Backend (`mapleclient.net`) is the single source of truth for Maple+,
//!   Maple Shards, Discord linking, cosmetics ownership, and verified player badges.
//! * Long-lived refresh tokens are stored only in Windows Credential Manager (via `keyring`),
//!   never in `settings.json`, logs, or renderer state.
//! * The Fabric Mod never receives launcher refresh tokens or Microsoft OAuth tokens;
//!   it only receives a minimal, short-lived identity/cosmetics snapshot over the loopback bridge.

use crate::auth::Profile;
use reqwest::blocking::Client;
use reqwest::Url;
use serde::{Deserialize, Serialize};
use std::io::Read;
use std::sync::Mutex;
use std::time::Duration;

pub const KEYRING_SERVICE: &str = "Maple Client";
pub const KEYRING_MAPLE_USER: &str = "maple-refresh-token";
pub const DEFAULT_WEBSITE_URL: &str = "https://mapleclient.net";
pub const DEFAULT_API_BASE: &str = "https://mapleclient.net/api/v1";
const ALLOWED_API_HOSTS: &[&str] = &["mapleclient.net", "api.mapleclient.net"];
const MAX_BODY: u64 = 1024 * 1024;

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
    pub expires_at: Option<String>,
    pub badge: String,
}

impl Default for MapleEntitlement {
    fn default() -> Self {
        Self {
            maple_plus: false,
            tier: "free".to_string(),
            expires_at: None,
            badge: "none".to_string(),
        }
    }
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct MapleCosmeticItem {
    pub id: String,
    pub kind: String,
    pub name: String,
    pub equipped: bool,
    pub texture_url: Option<String>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct MapleShardTransaction {
    pub id: String,
    pub amount: i64,
    pub reason: String,
    pub created_at: String,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Default)]
#[serde(rename_all = "camelCase")]
pub struct MapleSyncedSettings {
    pub reduce_motion: Option<bool>,
    pub performance_pack_choice: Option<String>,
    pub updated_at: Option<String>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct MapleAccountSnapshot {
    pub signed_in: bool,
    pub website_url: String,
    pub account_id: Option<String>,
    pub username: Option<String>,
    pub minecraft_uuid: Option<String>,
    pub minecraft_verified: bool,
    pub verified_badge: bool,
    pub role: Option<String>,
    pub discord: MapleDiscordLink,
    pub entitlement: MapleEntitlement,
    pub shards_balance: i64,
    pub cosmetics: Vec<MapleCosmeticItem>,
    pub synced_settings: Option<MapleSyncedSettings>,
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
            minecraft_verified: false,
            verified_badge: false,
            role: None,
            discord: MapleDiscordLink::default(),
            entitlement: MapleEntitlement::default(),
            shards_balance: 0,
            cosmetics: Vec::new(),
            synced_settings: None,
            synced_at: None,
            message: None,
        }
    }
}

/// Live in-memory Maple session (secrets never cross to the UI or Fabric Mod).
#[derive(Clone)]
pub struct MapleSession {
    pub access_token: String,
    pub refresh_token: Option<String>,
    pub mod_token: Option<String>,
    pub snapshot: MapleAccountSnapshot,
}

impl std::fmt::Debug for MapleSession {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("MapleSession")
            .field("access_token", &"<hidden>")
            .field("refresh_token", &"<hidden>")
            .field("mod_token", &"<hidden>")
            .field("snapshot", &self.snapshot)
            .finish()
    }
}

#[derive(Default)]
pub struct MapleAuthState {
    pub session: Mutex<Option<MapleSession>>,
    pub last_message: Mutex<Option<String>>,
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
    }

    pub fn clear(&self, message: Option<String>) {
        if let Ok(mut guard) = self.session.lock() {
            *guard = None;
        }
        if let Ok(mut msg) = self.last_message.lock() {
            *msg = message;
        }
    }
}

/// Minimal payload handed to the Fabric Mod via the local IPC bridge.
/// Contains zero account secrets, zero Microsoft tokens, zero refresh tokens.
#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct ModIdentityPayload {
    pub signed_in: bool,
    pub account_id: Option<String>,
    pub username: Option<String>,
    pub minecraft_uuid: Option<String>,
    pub verified_player: bool,
    pub maple_plus: bool,
    pub badge: String,
    pub cosmetics: Vec<MapleCosmeticItem>,
    pub verified_uuids: Vec<String>,
}

pub fn build_mod_payload(
    maple: Option<&MapleSession>,
    ms_profile: Option<&Profile>,
) -> ModIdentityPayload {
    if let Some(session) = maple {
        let snap = &session.snapshot;
        let uuid = snap
            .minecraft_uuid
            .clone()
            .or_else(|| ms_profile.map(|p| p.id.clone()));
        let mut verified_uuids = Vec::new();
        if snap.verified_badge || snap.minecraft_verified {
            if let Some(ref u) = uuid {
                if !u.trim().is_empty() {
                    verified_uuids.push(u.trim().to_string());
                }
            }
        }
        return ModIdentityPayload {
            signed_in: snap.signed_in,
            account_id: snap.account_id.clone(),
            username: snap.username.clone().or_else(|| ms_profile.map(|p| p.name.clone())),
            minecraft_uuid: uuid,
            verified_player: snap.verified_badge && snap.minecraft_verified,
            maple_plus: snap.entitlement.maple_plus,
            badge: snap.entitlement.badge.clone(),
            cosmetics: snap.cosmetics.iter().filter(|c| c.equipped).cloned().collect(),
            verified_uuids,
        };
    }

    ModIdentityPayload {
        signed_in: false,
        account_id: None,
        username: ms_profile.map(|p| p.name.clone()),
        minecraft_uuid: ms_profile.map(|p| p.id.clone()),
        verified_player: false,
        maple_plus: false,
        badge: "none".to_string(),
        cosmetics: Vec::new(),
        verified_uuids: Vec::new(),
    }
}

pub fn api_base() -> String {
    option_env!("MAPLE_API_BASE")
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or(DEFAULT_API_BASE)
        .trim_end_matches('/')
        .to_string()
}

pub fn validate_api_url(raw: &str) -> Result<Url, String> {
    let url = Url::parse(raw).map_err(|e| format!("Invalid Maple backend URL: {e}"))?;
    let host = url
        .host_str()
        .map(|h| h.to_ascii_lowercase())
        .unwrap_or_default();
    let is_loopback_test = cfg!(test) && (host == "127.0.0.1" || host == "localhost");
    if url.scheme() != "https" && !is_loopback_test {
        return Err("Maple account communication requires HTTPS.".to_string());
    }
    if !url.username().is_empty() || url.password().is_some() {
        return Err("Maple backend URL must not embed credentials.".to_string());
    }
    if !is_loopback_test && !ALLOWED_API_HOSTS.contains(&host.as_str()) {
        return Err(format!("Refusing untrusted Maple backend host “{host}”."));
    }
    Ok(url)
}

fn http_client() -> Result<Client, String> {
    Client::builder()
        .timeout(Duration::from_secs(15))
        .user_agent("MapleClient")
        .build()
        .map_err(|e| format!("Could not initialize Maple network client: {e}"))
}

fn read_json_response<T: for<'de> Deserialize<'de>>(response: reqwest::blocking::Response) -> Result<T, String> {
    let status = response.status();
    let mut body = String::new();
    response
        .take(MAX_BODY)
        .read_to_string(&mut body)
        .map_err(|e| format!("Could not read Maple backend response: {e}"))?;
    if !status.is_success() {
        let server_msg = serde_json::from_str::<serde_json::Value>(&body)
            .ok()
            .and_then(|v| v.get("message").and_then(|m| m.as_str()).map(str::to_string));
        return Err(server_msg.unwrap_or_else(|| {
            format!("Maple account service answered with HTTP {}.", status.as_u16())
        }));
    }
    serde_json::from_str(&body).map_err(|e| format!("Unexpected answer from Maple account service: {e}"))
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct AuthExchangeResponse {
    access_token: String,
    refresh_token: Option<String>,
    mod_token: Option<String>,
    account: MapleAccountSnapshot,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct TransactionsResponse {
    transactions: Vec<MapleShardTransaction>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct DiscordLinkStartResponse {
    authorize_url: String,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct VerifiedPlayersResponse {
    verified_uuids: Vec<String>,
}

/// Sign in using a launcher link code/token generated on `mapleclient.net/launcher-link`.
pub fn sign_in_with_code(
    base: &str,
    code: &str,
    store: &dyn MapleSecretStore,
) -> Result<MapleSession, String> {
    let trimmed = code.trim();
    if trimmed.is_empty() {
        return Err("Paste the launcher sign-in code from mapleclient.net first.".to_string());
    }
    let url = validate_api_url(&format!("{base}/auth/launcher-exchange"))?;
    let client = http_client()?;
    let res = client
        .post(url)
        .json(&serde_json::json!({ "code": trimmed }))
        .send()
        .map_err(|e| format!("Could not reach mapleclient.net: {e}"))?;
    let parsed: AuthExchangeResponse = read_json_response(res)?;
    if let Some(ref rt) = parsed.refresh_token {
        let _ = store.save(rt);
    }
    let mut snapshot = parsed.account;
    snapshot.signed_in = true;
    Ok(MapleSession {
        access_token: parsed.access_token,
        refresh_token: parsed.refresh_token,
        mod_token: parsed.mod_token,
        snapshot,
    })
}

/// Restore saved Maple account session from Credential Manager if one exists.
pub fn restore_session(base: &str, store: &dyn MapleSecretStore) -> Result<Option<MapleSession>, String> {
    let Some(refresh_token) = store.load()? else {
        return Ok(None);
    };
    let url = validate_api_url(&format!("{base}/auth/refresh"))?;
    let client = http_client()?;
    let res = client
        .post(url)
        .json(&serde_json::json!({ "refreshToken": refresh_token }))
        .send()
        .map_err(|e| format!("Could not refresh Maple session: {e}"))?;
    if res.status().as_u16() == 401 || res.status().as_u16() == 403 {
        let _ = store.clear();
        return Ok(None);
    }
    let parsed: AuthExchangeResponse = read_json_response(res)?;
    if let Some(ref rt) = parsed.refresh_token {
        let _ = store.save(rt);
    }
    let mut snapshot = parsed.account;
    snapshot.signed_in = true;
    Ok(Some(MapleSession {
        access_token: parsed.access_token,
        refresh_token: parsed.refresh_token.or(Some(refresh_token)),
        mod_token: parsed.mod_token,
        snapshot,
    }))
}

pub fn sync_account(base: &str, session: &MapleSession) -> Result<MapleAccountSnapshot, String> {
    let url = validate_api_url(&format!("{base}/account/me"))?;
    let client = http_client()?;
    let res = client
        .get(url)
        .bearer_auth(&session.access_token)
        .send()
        .map_err(|e| format!("Could not sync Maple account: {e}"))?;
    let mut snapshot: MapleAccountSnapshot = read_json_response(res)?;
    snapshot.signed_in = true;
    Ok(snapshot)
}

pub fn verify_minecraft_account(
    base: &str,
    session: &MapleSession,
    mc_uuid: &str,
    mc_username: &str,
) -> Result<MapleAccountSnapshot, String> {
    let url = validate_api_url(&format!("{base}/account/verify-minecraft"))?;
    let client = http_client()?;
    let res = client
        .post(url)
        .bearer_auth(&session.access_token)
        .json(&serde_json::json!({
            "minecraftUuid": mc_uuid,
            "minecraftUsername": mc_username,
        }))
        .send()
        .map_err(|e| format!("Could not verify Minecraft ownership with Maple: {e}"))?;
    let mut snapshot: MapleAccountSnapshot = read_json_response(res)?;
    snapshot.signed_in = true;
    Ok(snapshot)
}

pub fn start_discord_link(base: &str, session: &MapleSession) -> Result<String, String> {
    let url = validate_api_url(&format!("{base}/account/discord/link"))?;
    let client = http_client()?;
    let res = client
        .post(url)
        .bearer_auth(&session.access_token)
        .send()
        .map_err(|e| format!("Could not start Discord linking: {e}"))?;
    let parsed: DiscordLinkStartResponse = read_json_response(res)?;
    let link_url = Url::parse(&parsed.authorize_url)
        .map_err(|_| "Maple returned an invalid Discord authorization link.".to_string())?;
    let host = link_url
        .host_str()
        .map(|h| h.to_ascii_lowercase())
        .unwrap_or_default();
    if link_url.scheme() != "https"
        || (!ALLOWED_API_HOSTS.contains(&host.as_str()) && host != "discord.com")
    {
        return Err("Refusing unexpected Discord link redirect host.".to_string());
    }
    Ok(parsed.authorize_url)
}

pub fn fetch_transactions(base: &str, session: &MapleSession) -> Result<Vec<MapleShardTransaction>, String> {
    let url = validate_api_url(&format!("{base}/account/transactions"))?;
    let client = http_client()?;
    let res = client
        .get(url)
        .bearer_auth(&session.access_token)
        .send()
        .map_err(|e| format!("Could not fetch Maple Shards history: {e}"))?;
    let parsed: TransactionsResponse = read_json_response(res)?;
    Ok(parsed.transactions)
}

pub fn equip_cosmetic(
    base: &str,
    session: &MapleSession,
    cosmetic_id: &str,
    equipped: bool,
) -> Result<MapleAccountSnapshot, String> {
    let url = validate_api_url(&format!("{base}/account/cosmetics/equip"))?;
    let client = http_client()?;
    let res = client
        .post(url)
        .bearer_auth(&session.access_token)
        .json(&serde_json::json!({
            "cosmeticId": cosmetic_id,
            "equipped": equipped,
        }))
        .send()
        .map_err(|e| format!("Could not update equipped cosmetic: {e}"))?;
    let mut snapshot: MapleAccountSnapshot = read_json_response(res)?;
    snapshot.signed_in = true;
    Ok(snapshot)
}

pub fn sync_remote_settings(
    base: &str,
    session: &MapleSession,
    reduce_motion: bool,
    performance_pack_choice: &str,
) -> Result<MapleAccountSnapshot, String> {
    let url = validate_api_url(&format!("{base}/account/settings"))?;
    let client = http_client()?;
    let res = client
        .put(url)
        .bearer_auth(&session.access_token)
        .json(&serde_json::json!({
            "reduceMotion": reduce_motion,
            "performancePackChoice": performance_pack_choice,
        }))
        .send()
        .map_err(|e| format!("Could not sync settings with Maple account: {e}"))?;
    let mut snapshot: MapleAccountSnapshot = read_json_response(res)?;
    snapshot.signed_in = true;
    Ok(snapshot)
}

pub fn query_verified_players(base: &str, access_token: Option<&str>, uuids: &[String]) -> Result<Vec<String>, String> {
    if uuids.is_empty() {
        return Ok(Vec::new());
    }
    let url = validate_api_url(&format!("{base}/mod/verified-players"))?;
    let client = http_client()?;
    let mut req = client.post(url).json(&serde_json::json!({ "uuids": uuids }));
    if let Some(token) = access_token {
        req = req.bearer_auth(token);
    }
    let res = req
        .send()
        .map_err(|e| format!("Could not query verified Maple players: {e}"))?;
    let parsed: VerifiedPlayersResponse = read_json_response(res)?;
    Ok(parsed.verified_uuids)
}

#[cfg(test)]
mod tests {
    use super::*;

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
            access_token: "secret-access".to_string(),
            refresh_token: Some("secret-refresh".to_string()),
            mod_token: Some("secret-mod".to_string()),
            snapshot: MapleAccountSnapshot {
                signed_in: true,
                website_url: DEFAULT_WEBSITE_URL.to_string(),
                account_id: Some("maple-1".to_string()),
                username: Some("Steve".to_string()),
                minecraft_uuid: Some("01234567-89ab-cdef-0123-456789abcdef".to_string()),
                minecraft_verified: true,
                verified_badge: true,
                role: Some("user".to_string()),
                discord: MapleDiscordLink {
                    linked: true,
                    discord_id: Some("12345".to_string()),
                    username: Some("steve#0".to_string()),
                    linked_at: None,
                },
                entitlement: MapleEntitlement {
                    maple_plus: true,
                    tier: "maple_plus".to_string(),
                    expires_at: Some("2027-01-01T00:00:00Z".to_string()),
                    badge: "maple_plus".to_string(),
                },
                shards_balance: 500,
                cosmetics: vec![
                    MapleCosmeticItem {
                        id: "maple-cape-autumn".to_string(),
                        kind: "cape".to_string(),
                        name: "Autumn Cape".to_string(),
                        equipped: true,
                        texture_url: None,
                    },
                    MapleCosmeticItem {
                        id: "maple-wings-frost".to_string(),
                        kind: "wings".to_string(),
                        name: "Frost Wings".to_string(),
                        equipped: false,
                        texture_url: None,
                    },
                ],
                synced_settings: None,
                synced_at: None,
                message: None,
            },
        };

        let payload = build_mod_payload(Some(&session), None);
        let serialized = serde_json::to_string(&payload).unwrap();
        assert!(!serialized.contains("secret-access"));
        assert!(!serialized.contains("secret-refresh"));
        assert!(!serialized.contains("secret-mod"));
        assert!(payload.verified_player);
        assert!(payload.maple_plus);
        assert_eq!(payload.cosmetics.len(), 1);
        assert_eq!(payload.cosmetics[0].id, "maple-cape-autumn");
        assert_eq!(
            payload.verified_uuids,
            vec!["01234567-89ab-cdef-0123-456789abcdef".to_string()]
        );
    }

    #[test]
    fn memory_secret_store_saves_loads_and_clears() {
        let store = MemoryMapleStore::default();
        assert_eq!(store.load().unwrap(), None);
        store.save("tok-1").unwrap();
        assert_eq!(store.load().unwrap().as_deref(), Some("tok-1"));
        store.clear().unwrap();
        assert_eq!(store.load().unwrap(), None);
    }
}
