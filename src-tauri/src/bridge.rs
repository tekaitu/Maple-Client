//! Ephemeral loopback (`127.0.0.1`) HTTP IPC bridge between Maple Launcher and Maple Core.
//!
//! Security rules:
//! * Listens strictly on loopback `127.0.0.1:0` (OS-assigned ephemeral port).
//! * Requires a freshly generated 256-bit random Bearer token on every request.
//! * Passed to Minecraft solely via child-process environment variables (`MAPLE_BRIDGE_URL`,
//!   `MAPLE_BRIDGE_TOKEN`), never command-line arguments and never written to launch logs.
//! * Stores ONLY a least-privilege read-only `mpl_md_` mod token (`mod:read` scope);
//!   full launcher access (`mpl_la_`) and refresh (`mpl_lr_`) tokens NEVER enter the bridge.
//! * Rejects cross-origin browser requests (`Origin` / `Referer` / `OPTIONS` / non-loopback `Host`)
//!   to defend against localhost CSRF and DNS rebinding attacks.
//! * Automatically stops when the game session ends, on sign-out, or when the user clicks Stop.

use crate::discord;
use crate::maple_auth::{self, ModIdentityPayload, ModVerifiedPlayerInfo};
use crate::maple_presence::{GamePresence, PresenceUpdate};
use crate::maple_social;
use serde::{Deserialize, Serialize};
use std::collections::{HashMap, HashSet};
use std::io::{BufRead, BufReader, Read, Write};
use std::net::{TcpListener, TcpStream};
use std::sync::atomic::{AtomicBool, AtomicUsize, Ordering};
use std::sync::{Arc, Mutex, RwLock};
use std::thread::JoinHandle;
use std::time::Duration;

const MAX_REQUEST_BYTES: usize = 32 * 1024;
const MAX_VERIFIED_LOOKUP_UUIDS: usize = 50;
const MOD_TOKEN_PROACTIVE_LEEWAY_SECS: u64 = 60;
const MAX_ACTIVE_BRIDGE_HANDLERS: usize = 8;

pub type ServerUpdateCallback = Arc<dyn Fn(Option<String>) + Send + Sync>;

#[derive(Debug, Clone)]
pub enum ModTokenRefreshDecision {
    Ready {
        token: String,
        expires_at_epoch: u64,
        payload: Option<ModIdentityPayload>,
    },
    /// Refresh or mint could not be authorized (signed out, revoked, reuse detected).
    Unauthorized,
    /// Transient network/server/cooldown failure.
    Unavailable,
}

pub type ModTokenRefreshCallback =
    Arc<dyn Fn(Option<&str>) -> ModTokenRefreshDecision + Send + Sync>;

#[derive(Debug, Clone)]
pub enum CosmeticsBridgeAction {
    List,
    Equip { cosmetic_id: String, equipped: bool },
}

pub type CosmeticsBridgeResult =
    Result<Vec<maple_auth::MapleCosmeticItem>, maple_auth::MapleApiError>;

pub type CosmeticsBridgeCallback =
    Arc<dyn Fn(CosmeticsBridgeAction) -> CosmeticsBridgeResult + Send + Sync>;

pub type RuntimePackageBridgeCallback = Arc<
    dyn Fn(
            String,
        )
            -> Result<maple_auth::MapleCosmeticRuntimePackageResponse, maple_auth::MapleApiError>
        + Send
        + Sync,
>;
pub type RuntimeAssetBridgeCallback = Arc<
    dyn Fn(
            String,
            String,
            String,
        ) -> Result<maple_auth::MapleCosmeticRuntimeAsset, maple_auth::MapleApiError>
        + Send
        + Sync,
>;

pub struct BridgeHandle {
    pub url: String,
    pub port: u16,
    pub token: String,
    payload: Arc<RwLock<ModIdentityPayload>>,
    /// Least-privilege read-only mod token (`mpl_md_*`). Never `mpl_la_*` or `mpl_lr_*`.
    mod_token: Arc<RwLock<Option<String>>>,
    mod_token_expires_at: Arc<RwLock<Option<u64>>>,
    mod_bootstrap_cache: Arc<RwLock<Option<maple_auth::CachedModBootstrap>>>,
    stop: Arc<AtomicBool>,
    worker: Option<JoinHandle<()>>,
}

impl std::fmt::Debug for BridgeHandle {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("BridgeHandle")
            .field("url", &self.url)
            .field("port", &self.port)
            .field("token", &"<hidden>")
            .finish()
    }
}

impl BridgeHandle {
    pub fn update_payload(&self, next: ModIdentityPayload) {
        if let Ok(mut guard) = self.payload.write() {
            *guard = next;
        }
    }

    /// Updates the scoped read-only `mpl_md_*` token used by `/v1/verified-players` and `/v1/bootstrap`.
    /// Passing `None` clears the token and cached mod bootstrap immediately (e.g. on sign-out).
    pub fn update_mod_token(&self, next: Option<String>) {
        self.update_mod_token_with_expiry(next, None);
    }

    /// Updates the scoped read-only `mpl_md_*` token and its known Unix expiry epoch.
    pub fn update_mod_token_with_expiry(
        &self,
        next: Option<String>,
        expires_at_epoch: Option<u64>,
    ) {
        let cleared = next.is_none();
        if let Ok(mut guard) = self.mod_token.write() {
            *guard = next;
        }
        if let Ok(mut exp_guard) = self.mod_token_expires_at.write() {
            *exp_guard = if cleared { None } else { expires_at_epoch };
        }
        if cleared {
            if let Ok(mut boot_guard) = self.mod_bootstrap_cache.write() {
                *boot_guard = None;
            }
        }
    }

    /// Backwards-compatible alias for `update_mod_token`.
    pub fn update_access_token(&self, next: Option<String>) {
        self.update_mod_token(next);
    }

    pub fn stop(mut self) {
        self.stop.store(true, Ordering::SeqCst);
        if let Some(worker) = self.worker.take() {
            let _ = worker.join();
        }
    }
}

impl Drop for BridgeHandle {
    fn drop(&mut self) {
        self.stop.store(true, Ordering::SeqCst);
        if let Some(worker) = self.worker.take() {
            let _ = worker.join();
        }
    }
}

#[derive(Default)]
pub struct BridgeState(pub Mutex<Option<BridgeHandle>>);

impl BridgeState {
    pub fn stop_active(&self) {
        if let Ok(mut slot) = self.0.lock() {
            if let Some(handle) = slot.take() {
                handle.stop();
            }
        }
    }
}

/// 32 random hexadecimal characters, such as the id of one running game.
pub fn random_id() -> Result<String, String> {
    Ok(generate_bearer_token()?[..32].to_string())
}

fn generate_bearer_token() -> Result<String, String> {
    let mut bytes = [0u8; 32];
    getrandom::getrandom(&mut bytes)
        .map_err(|e| format!("Could not generate bridge security token: {e}"))?;
    let mut out = String::with_capacity(64);
    for b in bytes {
        use std::fmt::Write;
        let _ = write!(&mut out, "{b:02x}");
    }
    Ok(out)
}

fn constant_time_eq(a: &[u8], b: &[u8]) -> bool {
    if a.len() != b.len() {
        return false;
    }
    let mut diff = 0u8;
    for (&x, &y) in a.iter().zip(b.iter()) {
        diff |= x ^ y;
    }
    diff == 0
}

fn is_allowed_loopback_host(host_header: Option<&str>, port: u16) -> bool {
    let Some(raw) = host_header.map(str::trim).filter(|s| !s.is_empty()) else {
        return false;
    };
    let lower = raw.to_ascii_lowercase();
    lower == format!("127.0.0.1:{port}")
        || lower == format!("localhost:{port}")
        || lower == format!("[::1]:{port}")
}

fn write_response(stream: &mut TcpStream, status: &str, body: &str) {
    let resp = format!(
        "HTTP/1.1 {status}\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\n\r\n{body}",
        body.len()
    );
    let _ = stream.write_all(resp.as_bytes());
    let _ = stream.flush();
}

fn write_response_with_etag(stream: &mut TcpStream, status: &str, etag: Option<&str>, body: &str) {
    let clean_etag = etag
        .map(str::trim)
        .filter(|e| !e.is_empty() && !e.contains('\r') && !e.contains('\n'));
    let etag_hdr = match clean_etag {
        Some(tag) => format!("ETag: {tag}\r\n"),
        None => String::new(),
    };
    let resp = format!(
        "HTTP/1.1 {status}\r\nContent-Type: application/json\r\nContent-Length: {}\r\n{etag_hdr}Connection: close\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\n\r\n{body}",
        body.len()
    );
    let _ = stream.write_all(resp.as_bytes());
    let _ = stream.flush();
}

fn write_binary_response(stream: &mut TcpStream, asset: &maple_auth::MapleCosmeticRuntimeAsset) {
    if asset.bytes.is_empty()
        || asset.bytes.len() > 8 * 1024 * 1024
        || asset.content_type.len() > 128
        || asset.content_type.chars().any(char::is_control)
        || maple_auth::normalize_sha256_hex(&asset.sha256).is_none()
    {
        write_response(
            stream,
            "502 Bad Gateway",
            r#"{"error":"invalid_runtime_asset"}"#,
        );
        return;
    }
    let header = format!(
        "HTTP/1.1 200 OK\r\nContent-Type: {}\r\nContent-Length: {}\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nX-Maple-Asset-Sha256: {}\r\nConnection: close\r\n\r\n",
        asset.content_type,
        asset.bytes.len(),
        asset.sha256,
    );
    let _ = stream.write_all(header.as_bytes());
    let _ = stream.write_all(&asset.bytes);
    let _ = stream.flush();
}

fn write_not_modified(stream: &mut TcpStream, etag: Option<&str>) {
    let clean_etag = etag
        .map(str::trim)
        .filter(|e| !e.is_empty() && !e.contains('\r') && !e.contains('\n'));
    let etag_hdr = match clean_etag {
        Some(tag) => format!("ETag: {tag}\r\n"),
        None => String::new(),
    };
    let resp = format!(
        "HTTP/1.1 304 Not Modified\r\n{etag_hdr}Connection: close\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\n\r\n"
    );
    let _ = stream.write_all(resp.as_bytes());
    let _ = stream.flush();
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct VerifiedLookupBody {
    uuids: Vec<String>,
}

#[derive(Deserialize)]
struct PresenceBody {
    visible: bool,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct ServerUpdateBody {
    server_address: Option<String>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct CosmeticEquipBody {
    cosmetic_id: String,
    equipped: bool,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct SocialTargetBody {
    target: Option<String>,
    target_uuid: Option<String>,
    minecraft_uuid: Option<String>,
    target_username: Option<String>,
    username: Option<String>,
    peer_uuid: Option<String>,
    peer_username: Option<String>,
    reason: Option<String>,
}

impl SocialTargetBody {
    fn resolve_target(&self) -> Option<&str> {
        self.target
            .as_deref()
            .or(self.target_uuid.as_deref())
            .or(self.minecraft_uuid.as_deref())
            .or(self.peer_uuid.as_deref())
            .or(self.target_username.as_deref())
            .or(self.username.as_deref())
            .or(self.peer_username.as_deref())
            .map(str::trim)
            .filter(|s| !s.is_empty())
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct SocialRequestIdBody {
    request_id: String,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct SocialSendDmBody {
    conversation_id: Option<String>,
    body: String,
    client_nonce: Option<String>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct SocialMarkReadBody {
    conversation_id: Option<String>,
    last_read_message_id: Option<String>,
}

fn single_path_segment<'a>(path: &'a str, prefix: &str, suffix: &str) -> Option<&'a str> {
    let mid = path.strip_prefix(prefix)?.strip_suffix(suffix)?;
    if mid.is_empty() || mid.contains('/') {
        None
    } else {
        Some(mid)
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct SocialHeartbeatBody {
    status: Option<String>,
    server_address: Option<String>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct SocialPrivacyPatchBody {
    friend_requests_policy: Option<String>,
    presence_policy: Option<String>,
    dm_policy: Option<String>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct SocialReportBody {
    reported_target: Option<String>,
    reported_uuid: Option<String>,
    reported_username: Option<String>,
    category: String,
    reason: String,
    conversation_id: Option<String>,
    message_id: Option<String>,
}

fn parse_query_params(raw_target: &str) -> HashMap<String, String> {
    reqwest::Url::parse(&format!("http://127.0.0.1{raw_target}"))
        .map(|u| {
            u.query_pairs()
                .map(|(k, v)| (k.into_owned(), v.into_owned()))
                .collect()
        })
        .unwrap_or_default()
}

fn http_status_phrase(status: u16) -> String {
    match status {
        400 => "400 Bad Request".to_string(),
        401 => "401 Unauthorized".to_string(),
        403 => "403 Forbidden".to_string(),
        404 => "404 Not Found".to_string(),
        409 => "409 Conflict".to_string(),
        429 => "429 Too Many Requests".to_string(),
        503 => "503 Service Unavailable".to_string(),
        504 => "504 Gateway Timeout".to_string(),
        500 => "500 Internal Server Error".to_string(),
        other => format!("{other} Error"),
    }
}

fn write_maple_api_error(stream: &mut TcpStream, err: &maple_auth::MapleApiError) {
    let status = err.status.unwrap_or(match err.kind {
        maple_auth::MapleApiErrorKind::Unauthorized => 401,
        maple_auth::MapleApiErrorKind::Forbidden => 403,
        maple_auth::MapleApiErrorKind::Conflict => 409,
        maple_auth::MapleApiErrorKind::RateLimited => 429,
        maple_auth::MapleApiErrorKind::Timeout => 504,
        maple_auth::MapleApiErrorKind::NetworkUnavailable => 503,
        maple_auth::MapleApiErrorKind::ValidationFailed => 400,
        _ => 502,
    });
    let body = serde_json::json!({
        "error": err.message,
        "code": err.code,
        "status": status,
        "retryAfterSeconds": err.retry_after_seconds,
    })
    .to_string();
    write_response(stream, &http_status_phrase(status), &body);
}

#[allow(clippy::too_many_arguments)]
fn relay_social_json<T: Serialize, F>(
    stream: &mut TcpStream,
    payload: &Arc<RwLock<ModIdentityPayload>>,
    mod_token: &Arc<RwLock<Option<String>>>,
    mod_token_expires_at: &Arc<RwLock<Option<u64>>>,
    mod_bootstrap_cache: &Arc<RwLock<Option<maple_auth::CachedModBootstrap>>>,
    on_mod_token_refresh: Option<&ModTokenRefreshCallback>,
    op: F,
) where
    F: Fn(&str) -> Result<T, maple_auth::MapleApiError>,
{
    let Some(live_tok) = resolve_mod_token(
        payload,
        mod_token,
        mod_token_expires_at,
        mod_bootstrap_cache,
        on_mod_token_refresh,
        None,
    ) else {
        write_response(
            stream,
            "401 Unauthorized",
            r#"{"error":"Sign in with Microsoft in Maple Launcher first.","code":"UNAUTHORIZED","status":401}"#,
        );
        return;
    };

    let mut outcome = op(&live_tok);
    if let Err(ref err) = outcome {
        if err.kind == maple_auth::MapleApiErrorKind::Unauthorized {
            let renewed = resolve_mod_token(
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                Some(&live_tok),
            );
            if let Some(ref fresh_tok) = renewed {
                if fresh_tok != &live_tok {
                    outcome = op(fresh_tok);
                }
            }
        }
    }

    match outcome {
        Ok(value) => {
            let json = serde_json::to_string(&value).unwrap_or_else(|_| "{}".to_string());
            write_response(stream, "200 OK", &json);
        }
        Err(ref err) if err.kind == maple_auth::MapleApiErrorKind::Unauthorized => {
            clear_mod_token_and_fail_closed(
                payload,
                mod_token,
                mod_token_expires_at,
                Some(mod_bootstrap_cache),
                true,
            );
            write_maple_api_error(stream, err);
        }
        Err(ref err) => {
            write_maple_api_error(stream, err);
        }
    }
}

fn fail_closed_payload(prev: Option<&ModIdentityPayload>) -> ModIdentityPayload {
    ModIdentityPayload {
        signed_in: false,
        account_id: None,
        username: prev.and_then(|p| p.username.clone()),
        minecraft_uuid: prev.and_then(|p| p.minecraft_uuid.clone()),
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
        language: prev.and_then(|p| p.language.clone()),
        synced_at_iso: None,
    }
}

fn clear_mod_token_and_fail_closed(
    payload: &Arc<RwLock<ModIdentityPayload>>,
    mod_token: &Arc<RwLock<Option<String>>>,
    mod_token_expires_at: &Arc<RwLock<Option<u64>>>,
    mod_bootstrap_cache: Option<&Arc<RwLock<Option<maple_auth::CachedModBootstrap>>>>,
    clear_session_payload: bool,
) {
    if let Ok(mut guard) = mod_token.write() {
        *guard = None;
    }
    if let Ok(mut exp_guard) = mod_token_expires_at.write() {
        *exp_guard = None;
    }
    if let Some(cache_lock) = mod_bootstrap_cache {
        if let Ok(mut cache_guard) = cache_lock.write() {
            *cache_guard = None;
        }
    }
    if clear_session_payload {
        if let Ok(mut p_guard) = payload.write() {
            let prev = p_guard.clone();
            *p_guard = fail_closed_payload(Some(&prev));
        }
    }
}

fn apply_bootstrap_to_identity_payload(
    payload: &Arc<RwLock<ModIdentityPayload>>,
    boot: &maple_auth::ModBootstrapPayload,
) {
    if let Ok(mut guard) = payload.write() {
        if !guard.signed_in {
            return;
        }
        guard.verified_player = boot.maple_verified;
        guard.maple_plus = boot.maple_plus;
        guard.maple_plus_expires_at = boot.maple_plus_expires_at.clone();
        if let Some(ref b) = boot.badge {
            guard.badge = b.clone();
        }
        if boot.role.is_some() {
            guard.role = boot.role.clone();
        }
        guard.badges = boot.badges.clone();
        let derived_equipped = boot
            .badges
            .iter()
            .find(|b| {
                b.equipped && !matches!(b.category.as_str(), "role" | "staff" | "subscription")
            })
            .cloned();
        guard.equipped_badge_id = derived_equipped.as_ref().map(|b| b.id.clone());
        guard.equipped_badge = derived_equipped;
        guard.cosmetics = boot.equipped_cosmetics.clone();
        guard.token_scope = boot.token_scope.clone();
        if !boot.scopes.is_empty() {
            guard.scopes = boot.scopes.clone();
        }
        guard.features = boot.features.clone();
        if let Some(ref lang) = boot.language {
            guard.language = Some(lang.clone());
        }
        guard.synced_at_iso = boot.synced_at_iso.clone();
        if let Some(ref u) = boot.username {
            if !u.trim().is_empty() {
                guard.username = Some(u.clone());
            }
        }
        if !boot.minecraft_uuid.trim().is_empty() {
            guard.minecraft_uuid = Some(boot.minecraft_uuid.clone());
        }
    }
}

fn resolve_mod_token(
    payload: &Arc<RwLock<ModIdentityPayload>>,
    mod_token: &Arc<RwLock<Option<String>>>,
    mod_token_expires_at: &Arc<RwLock<Option<u64>>>,
    mod_bootstrap_cache: &Arc<RwLock<Option<maple_auth::CachedModBootstrap>>>,
    on_mod_token_refresh: Option<&ModTokenRefreshCallback>,
    rejected_token: Option<&str>,
) -> Option<String> {
    let signed_in = payload.read().map(|p| p.signed_in).unwrap_or(false);
    if !signed_in {
        clear_mod_token_and_fail_closed(
            payload,
            mod_token,
            mod_token_expires_at,
            Some(mod_bootstrap_cache),
            false,
        );
        return None;
    }

    let cur_tok = mod_token.read().ok().and_then(|g| g.clone());
    let cur_exp = mod_token_expires_at.read().ok().and_then(|g| *g);
    let now = maple_auth::now_unix_secs();

    if rejected_token.is_none() {
        if on_mod_token_refresh.is_none() {
            return cur_tok;
        }
        if let (Some(tok), Some(exp)) = (&cur_tok, cur_exp) {
            if !tok.is_empty() && now.saturating_add(MOD_TOKEN_PROACTIVE_LEEWAY_SECS) < exp {
                return Some(tok.clone());
            }
        }
    }

    let Some(cb) = on_mod_token_refresh else {
        if rejected_token.is_some() {
            clear_mod_token_and_fail_closed(
                payload,
                mod_token,
                mod_token_expires_at,
                Some(mod_bootstrap_cache),
                false,
            );
            return None;
        }
        return cur_tok;
    };

    match cb(rejected_token) {
        ModTokenRefreshDecision::Ready {
            token,
            expires_at_epoch,
            payload: next_payload,
        } => {
            if let Ok(mut guard) = mod_token.write() {
                *guard = Some(token.clone());
            }
            if let Ok(mut exp_guard) = mod_token_expires_at.write() {
                *exp_guard = Some(expires_at_epoch);
            }
            if let Some(p) = next_payload {
                if let Ok(mut p_guard) = payload.write() {
                    *p_guard = p;
                }
            }
            Some(token)
        }
        ModTokenRefreshDecision::Unauthorized => {
            clear_mod_token_and_fail_closed(
                payload,
                mod_token,
                mod_token_expires_at,
                Some(mod_bootstrap_cache),
                true,
            );
            None
        }
        ModTokenRefreshDecision::Unavailable => {
            if rejected_token.is_some() {
                clear_mod_token_and_fail_closed(
                    payload,
                    mod_token,
                    mod_token_expires_at,
                    Some(mod_bootstrap_cache),
                    false,
                );
                return None;
            }
            match (&cur_tok, cur_exp) {
                (Some(tok), Some(exp)) if !tok.is_empty() && now < exp => Some(tok.clone()),
                _ => None,
            }
        }
    }
}

fn handle_client(
    mut stream: TcpStream,
    bound_port: u16,
    expected_token: &str,
    payload: &Arc<RwLock<ModIdentityPayload>>,
    backend_base: &str,
    mod_token: &Arc<RwLock<Option<String>>>,
    mod_token_expires_at: &Arc<RwLock<Option<u64>>>,
    mod_bootstrap_cache: &Arc<RwLock<Option<maple_auth::CachedModBootstrap>>>,
    on_server_update: Option<&ServerUpdateCallback>,
    on_mod_token_refresh: Option<&ModTokenRefreshCallback>,
    on_cosmetics: Option<&CosmeticsBridgeCallback>,
    on_runtime_package: Option<&RuntimePackageBridgeCallback>,
    on_runtime_asset: Option<&RuntimeAssetBridgeCallback>,
    presence: &GamePresence,
) {
    let _ = stream.set_read_timeout(Some(Duration::from_secs(3)));
    let _ = stream.set_write_timeout(Some(Duration::from_secs(3)));

    let mut reader = BufReader::new(&stream);
    let mut request_line = String::new();
    if reader.read_line(&mut request_line).is_err() || request_line.is_empty() {
        return;
    }
    let mut parts = request_line.split_whitespace();
    let method = parts.next().unwrap_or("");
    let raw_target = parts.next().unwrap_or("");
    let path = raw_target.split('?').next().unwrap_or("");

    let mut auth_header: Option<String> = None;
    let mut host_header: Option<String> = None;
    let mut if_none_match_header: Option<String> = None;
    let mut duplicate_host = false;
    let mut forbidden_browser_header = false;
    let mut content_length: usize = 0;
    let mut bytes_read = request_line.len();
    loop {
        let mut line = String::new();
        if reader.read_line(&mut line).is_err() {
            return;
        }
        bytes_read += line.len();
        if bytes_read > MAX_REQUEST_BYTES {
            write_response(
                &mut stream,
                "413 Payload Too Large",
                r#"{"error":"payload_too_large"}"#,
            );
            return;
        }
        let trimmed = line.trim();
        if trimmed.is_empty() {
            break;
        }
        if let Some((name, val)) = trimmed.split_once(':') {
            let lower = name.trim().to_ascii_lowercase();
            match lower.as_str() {
                "authorization" => auth_header = Some(val.trim().to_string()),
                "if-none-match" => if_none_match_header = Some(val.trim().to_string()),
                "content-length" => {
                    content_length = val
                        .trim()
                        .parse::<usize>()
                        .unwrap_or(0)
                        .min(MAX_REQUEST_BYTES);
                }
                "host" => {
                    if host_header.is_some() {
                        duplicate_host = true;
                    }
                    host_header = Some(val.trim().to_string());
                }
                "origin"
                | "referer"
                | "access-control-request-method"
                | "access-control-request-headers" => {
                    forbidden_browser_header = true;
                }
                _ => {}
            }
        }
    }

    if method.eq_ignore_ascii_case("OPTIONS") {
        write_response(
            &mut stream,
            "405 Method Not Allowed",
            r#"{"error":"method_not_allowed"}"#,
        );
        return;
    }
    if forbidden_browser_header {
        write_response(
            &mut stream,
            "403 Forbidden",
            r#"{"error":"cross_origin_forbidden"}"#,
        );
        return;
    }
    if duplicate_host || !is_allowed_loopback_host(host_header.as_deref(), bound_port) {
        write_response(&mut stream, "403 Forbidden", r#"{"error":"invalid_host"}"#);
        return;
    }

    let presented = auth_header
        .as_deref()
        .and_then(|v| {
            v.strip_prefix("Bearer ")
                .or_else(|| v.strip_prefix("bearer "))
        })
        .map(str::trim)
        .unwrap_or("");
    if !constant_time_eq(presented.as_bytes(), expected_token.as_bytes()) {
        write_response(
            &mut stream,
            "401 Unauthorized",
            r#"{"error":"unauthorized"}"#,
        );
        return;
    }

    let mut body = vec![0u8; content_length];
    if content_length > 0 && reader.read_exact(&mut body).is_err() {
        write_response(&mut stream, "400 Bad Request", r#"{"error":"bad_body"}"#);
        return;
    }

    if method == "GET" {
        let pieces: Vec<&str> = path.trim_start_matches('/').split('/').collect();
        let signed_in = payload.read().map(|p| p.signed_in).unwrap_or(false);
        if pieces.len() == 4 && pieces[0..2] == ["v1", "cosmetics"] && pieces[3] == "package" {
            if !signed_in {
                write_response(
                    &mut stream,
                    "401 Unauthorized",
                    r#"{"error":"unauthorized"}"#,
                );
                return;
            }
            let Some(callback) = on_runtime_package else {
                write_response(
                    &mut stream,
                    "503 Service Unavailable",
                    r#"{"error":"runtime_packages_unavailable"}"#,
                );
                return;
            };
            match callback(pieces[2].to_string()) {
                Ok(package) => {
                    let json = serde_json::to_string(&package).unwrap_or_else(|_| "{}".to_string());
                    write_response(&mut stream, "200 OK", &json);
                }
                Err(error) => {
                    if error.is_auth_failure() {
                        clear_mod_token_and_fail_closed(
                            payload,
                            mod_token,
                            mod_token_expires_at,
                            Some(mod_bootstrap_cache),
                            true,
                        );
                    }
                    write_maple_api_error(&mut stream, &error);
                }
            }
            return;
        }
        if pieces.len() == 7
            && pieces[0..2] == ["v1", "cosmetics"]
            && pieces[3] == "package"
            && pieces[5] == "assets"
        {
            if !signed_in {
                write_response(
                    &mut stream,
                    "401 Unauthorized",
                    r#"{"error":"unauthorized"}"#,
                );
                return;
            }
            let Some(callback) = on_runtime_asset else {
                write_response(
                    &mut stream,
                    "503 Service Unavailable",
                    r#"{"error":"runtime_assets_unavailable"}"#,
                );
                return;
            };
            match callback(
                pieces[2].to_string(),
                pieces[4].to_string(),
                pieces[6].to_string(),
            ) {
                Ok(asset)
                    if asset.cosmetic_id == pieces[2]
                        && asset.package_version == pieces[4]
                        && asset.asset_id == pieces[6] =>
                {
                    write_binary_response(&mut stream, &asset);
                }
                Ok(_) => write_response(
                    &mut stream,
                    "502 Bad Gateway",
                    r#"{"error":"runtime_asset_identity_mismatch"}"#,
                ),
                Err(error) => {
                    if error.is_auth_failure() {
                        clear_mod_token_and_fail_closed(
                            payload,
                            mod_token,
                            mod_token_expires_at,
                            Some(mod_bootstrap_cache),
                            true,
                        );
                    }
                    write_maple_api_error(&mut stream, &error);
                }
            }
            return;
        }
    }

    match (method, path) {
        ("GET", "/v1/session") => {
            if on_mod_token_refresh.is_some() {
                let _ = resolve_mod_token(
                    payload,
                    mod_token,
                    mod_token_expires_at,
                    mod_bootstrap_cache,
                    on_mod_token_refresh,
                    None,
                );
            }
            let json = payload
                .read()
                .ok()
                .and_then(|p| serde_json::to_string(&*p).ok())
                .unwrap_or_else(|| "{}".to_string());
            write_response(&mut stream, "200 OK", &json);
        }
        ("GET", "/v1/bootstrap") => {
            let live_mod_token = resolve_mod_token(
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                None,
            );
            let still_signed_in = payload.read().map(|p| p.signed_in).unwrap_or(false);
            if !still_signed_in {
                write_response(
                    &mut stream,
                    "401 Unauthorized",
                    r#"{"error":"unauthorized"}"#,
                );
                return;
            }
            let cached = mod_bootstrap_cache.read().ok().and_then(|g| g.clone());
            if let Some(ref tok) = live_mod_token {
                let mut outcome = maple_auth::fetch_mod_bootstrap_err(
                    backend_base,
                    tok.as_str(),
                    cached.as_ref(),
                );
                if let Err(ref err) = outcome {
                    if err.is_auth_failure() {
                        let renewed = resolve_mod_token(
                            payload,
                            mod_token,
                            mod_token_expires_at,
                            mod_bootstrap_cache,
                            on_mod_token_refresh,
                            Some(tok.as_str()),
                        );
                        if let Some(ref fresh_tok) = renewed {
                            if fresh_tok != tok {
                                outcome = maple_auth::fetch_mod_bootstrap_err(
                                    backend_base,
                                    fresh_tok.as_str(),
                                    cached.as_ref(),
                                );
                            }
                        } else if !payload.read().map(|p| p.signed_in).unwrap_or(false) {
                            write_response(
                                &mut stream,
                                "401 Unauthorized",
                                r#"{"error":"unauthorized"}"#,
                            );
                            return;
                        }
                    }
                }
                match outcome {
                    Ok(maple_auth::ModBootstrapFetchOutcome::Updated {
                        payload: boot,
                        etag,
                    }) => {
                        apply_bootstrap_to_identity_payload(payload, &boot);
                        if let Ok(mut cache_guard) = mod_bootstrap_cache.write() {
                            *cache_guard = Some(maple_auth::CachedModBootstrap {
                                payload: boot.clone(),
                                etag: etag.clone(),
                            });
                        }
                        if if_none_match_header.is_some()
                            && if_none_match_header.as_deref() == etag.as_deref()
                        {
                            write_not_modified(&mut stream, etag.as_deref());
                            return;
                        }
                        let json =
                            serde_json::to_string(&boot).unwrap_or_else(|_| "{}".to_string());
                        write_response_with_etag(&mut stream, "200 OK", etag.as_deref(), &json);
                        return;
                    }
                    Ok(maple_auth::ModBootstrapFetchOutcome::NotModified(preserved)) => {
                        apply_bootstrap_to_identity_payload(payload, &preserved.payload);
                        if if_none_match_header.is_some()
                            && if_none_match_header.as_deref() == preserved.etag.as_deref()
                        {
                            write_not_modified(&mut stream, preserved.etag.as_deref());
                            return;
                        }
                        let json = serde_json::to_string(&preserved.payload)
                            .unwrap_or_else(|_| "{}".to_string());
                        write_response_with_etag(
                            &mut stream,
                            "200 OK",
                            preserved.etag.as_deref(),
                            &json,
                        );
                        return;
                    }
                    Err(ref err) if err.is_auth_failure() => {
                        clear_mod_token_and_fail_closed(
                            payload,
                            mod_token,
                            mod_token_expires_at,
                            Some(mod_bootstrap_cache),
                            true,
                        );
                        write_response(
                            &mut stream,
                            "401 Unauthorized",
                            r#"{"error":"unauthorized"}"#,
                        );
                        return;
                    }
                    Err(_) => {}
                }
            }
            // Fallback only if signed in and cached bootstrap exists (preserve ETag/cached data on transient errors).
            if let Some(preserved) = mod_bootstrap_cache.read().ok().and_then(|g| g.clone()) {
                if if_none_match_header.is_some()
                    && if_none_match_header.as_deref() == preserved.etag.as_deref()
                {
                    write_not_modified(&mut stream, preserved.etag.as_deref());
                    return;
                }
                let json =
                    serde_json::to_string(&preserved.payload).unwrap_or_else(|_| "{}".to_string());
                write_response_with_etag(&mut stream, "200 OK", preserved.etag.as_deref(), &json);
                return;
            }
            if live_mod_token.is_none() {
                write_response(
                    &mut stream,
                    "401 Unauthorized",
                    r#"{"error":"unauthorized"}"#,
                );
                return;
            }
            write_response(
                &mut stream,
                "503 Service Unavailable",
                r#"{"error":"bootstrap_unavailable"}"#,
            );
        }
        ("POST", "/v1/verified-players") => {
            let req: VerifiedLookupBody = match serde_json::from_slice(&body) {
                Ok(v) => v,
                Err(_) => {
                    write_response(
                        &mut stream,
                        "400 Bad Request",
                        r#"{"error":"invalid_json"}"#,
                    );
                    return;
                }
            };
            let normalized_uuids: Vec<String> = req
                .uuids
                .into_iter()
                .map(|u| u.trim().to_string())
                .filter(|u| !u.is_empty())
                .take(MAX_VERIFIED_LOOKUP_UUIDS)
                .collect();

            let mut remote_result: Option<maple_auth::VerifiedPlayersLookupResult> = None;
            let mut auth_failed_after_retry = false;
            if !normalized_uuids.is_empty() {
                let live_mod_token = resolve_mod_token(
                    payload,
                    mod_token,
                    mod_token_expires_at,
                    mod_bootstrap_cache,
                    on_mod_token_refresh,
                    None,
                );
                if let Some(ref tok) = live_mod_token {
                    match maple_auth::lookup_verified_players_err(
                        backend_base,
                        Some(tok.as_str()),
                        &normalized_uuids,
                    ) {
                        Ok(res) => remote_result = Some(res),
                        Err(err) if err.is_auth_failure() => {
                            let renewed = resolve_mod_token(
                                payload,
                                mod_token,
                                mod_token_expires_at,
                                mod_bootstrap_cache,
                                on_mod_token_refresh,
                                Some(tok.as_str()),
                            );
                            match renewed {
                                Some(ref fresh_tok) if fresh_tok != tok => {
                                    match maple_auth::lookup_verified_players_err(
                                        backend_base,
                                        Some(fresh_tok.as_str()),
                                        &normalized_uuids,
                                    ) {
                                        Ok(res) => remote_result = Some(res),
                                        Err(retry_err) if retry_err.is_auth_failure() => {
                                            auth_failed_after_retry = true;
                                        }
                                        Err(_) => {}
                                    }
                                }
                                Some(_) => {
                                    auth_failed_after_retry = true;
                                }
                                None => {}
                            }
                        }
                        Err(_) => {}
                    }
                }
            }
            if auth_failed_after_retry {
                clear_mod_token_and_fail_closed(
                    payload,
                    mod_token,
                    mod_token_expires_at,
                    Some(mod_bootstrap_cache),
                    true,
                );
                write_response(
                    &mut stream,
                    "401 Unauthorized",
                    r#"{"error":"unauthorized"}"#,
                );
                return;
            }

            let snap_payload = payload.read().ok().map(|p| p.clone());
            let still_signed_in = snap_payload.as_ref().map(|p| p.signed_in).unwrap_or(false);
            let mut verified: Vec<String> = Vec::new();
            let mut players: HashMap<String, ModVerifiedPlayerInfo> = HashMap::new();
            // Null when the website could not be asked, so that the mod doesn't take an outage for an answer.
            let active = remote_result
                .as_mut()
                .filter(|_| still_signed_in)
                .and_then(|remote| remote.active_uuids.take());

            if still_signed_in {
                let local_known: HashSet<String> = snap_payload
                    .as_ref()
                    .map(|p| {
                        p.verified_uuids
                            .iter()
                            .map(|s| s.replace('-', "").to_ascii_lowercase())
                            .collect()
                    })
                    .unwrap_or_default();

                verified = normalized_uuids
                    .iter()
                    .filter(|u| local_known.contains(&u.replace('-', "").to_ascii_lowercase()))
                    .cloned()
                    .collect();

                if let Some(ref local) = snap_payload {
                    if local.signed_in && local.verified_player {
                        if let Some(ref own_uuid) = local.minecraft_uuid {
                            let own_norm = own_uuid.replace('-', "").to_ascii_lowercase();
                            if normalized_uuids
                                .iter()
                                .any(|u| u.replace('-', "").eq_ignore_ascii_case(&own_norm))
                            {
                                players.insert(
                                    own_norm,
                                    ModVerifiedPlayerInfo {
                                        minecraft_uuid: own_uuid.clone(),
                                        username: local.username.clone(),
                                        maple_verified: local.verified_player,
                                        maple_plus_active: local.maple_plus,
                                        maple_plus_plan_id: None,
                                        role: local.role.clone(),
                                        equipped_badge_id: local.equipped_badge_id.clone(),
                                        equipped_badge: local.equipped_badge.clone(),
                                        badges: local.badges.clone(),
                                        equipped_cosmetics: local.cosmetics.clone(),
                                    },
                                );
                            }
                        }
                    }
                }

                if let Some(remote) = remote_result {
                    for u in remote.verified_uuids {
                        if !verified.iter().any(|existing| {
                            existing
                                .replace('-', "")
                                .eq_ignore_ascii_case(&u.replace('-', ""))
                        }) {
                            verified.push(u);
                        }
                    }
                    for (k, info) in remote.players {
                        players.insert(k, info);
                    }
                }
            }

            let out = serde_json::json!({
                "verifiedUuids": verified,
                "activeUuids": active,
                "players": players,
            })
            .to_string();
            write_response(&mut stream, "200 OK", &out);
        }
        ("POST", "/v1/presence") => {
            let visible = match serde_json::from_slice::<PresenceBody>(&body) {
                Ok(req) => req.visible,
                Err(_) => {
                    write_response(
                        &mut stream,
                        "400 Bad Request",
                        r#"{"error":"invalid_json"}"#,
                    );
                    return;
                }
            };
            let update = presence.update(visible, |call| {
                let worked = std::cell::Cell::new(false);
                relay_social_json(
                    &mut stream,
                    payload,
                    mod_token,
                    mod_token_expires_at,
                    mod_bootstrap_cache,
                    on_mod_token_refresh,
                    |tok| {
                        let answer = presence.call(call, backend_base, tok);
                        worked.set(answer.is_ok());
                        answer
                    },
                );
                worked.get()
            });
            match update {
                PresenceUpdate::Called => {} // answered above
                PresenceUpdate::NothingDue => {
                    write_response(&mut stream, "200 OK", r#"{"ok":true}"#)
                }
                PresenceUpdate::Busy => write_response(
                    &mut stream,
                    "503 Service Unavailable",
                    r#"{"error":"busy"}"#,
                ),
            }
        }
        ("POST", "/v1/server") => {
            let req: ServerUpdateBody = match serde_json::from_slice(&body) {
                Ok(v) => v,
                Err(_) => {
                    write_response(
                        &mut stream,
                        "400 Bad Request",
                        r#"{"error":"invalid_json"}"#,
                    );
                    return;
                }
            };
            let normalized = req
                .server_address
                .as_deref()
                .and_then(discord::normalize_server_address)
                .map(|(_, display_ip)| display_ip);
            if let Some(cb) = on_server_update {
                cb(normalized);
            }
            write_response(&mut stream, "200 OK", r#"{"ok":true}"#);
        }
        ("GET", "/v1/cosmetics") => {
            let signed_in = payload.read().map(|p| p.signed_in).unwrap_or(false);
            if !signed_in {
                write_response(
                    &mut stream,
                    "401 Unauthorized",
                    r#"{"error":"unauthorized"}"#,
                );
                return;
            }
            let Some(cb) = on_cosmetics else {
                let fallback = payload
                    .read()
                    .map(|p| p.cosmetics.clone())
                    .unwrap_or_default();
                let json = serde_json::json!({ "cosmetics": fallback }).to_string();
                write_response(&mut stream, "200 OK", &json);
                return;
            };
            match cb(CosmeticsBridgeAction::List) {
                Ok(items) => {
                    let equipped_only: Vec<maple_auth::MapleCosmeticItem> =
                        items.iter().filter(|c| c.equipped).cloned().collect();
                    if let Ok(mut guard) = payload.write() {
                        guard.cosmetics = equipped_only;
                    }
                    let json = serde_json::json!({ "cosmetics": items }).to_string();
                    write_response(&mut stream, "200 OK", &json);
                }
                Err(err) => {
                    if err.is_auth_failure() {
                        clear_mod_token_and_fail_closed(
                            payload,
                            mod_token,
                            mod_token_expires_at,
                            Some(mod_bootstrap_cache),
                            true,
                        );
                    }
                    write_maple_api_error(&mut stream, &err);
                }
            }
        }
        ("PATCH", "/v1/cosmetics/equipped") => {
            let signed_in = payload.read().map(|p| p.signed_in).unwrap_or(false);
            if !signed_in {
                write_response(
                    &mut stream,
                    "401 Unauthorized",
                    r#"{"error":"unauthorized"}"#,
                );
                return;
            }
            let req: CosmeticEquipBody = match serde_json::from_slice(&body) {
                Ok(v) => v,
                Err(_) => {
                    write_response(
                        &mut stream,
                        "400 Bad Request",
                        r#"{"error":"invalid_json"}"#,
                    );
                    return;
                }
            };
            let clean_id = req.cosmetic_id.trim().to_string();
            if clean_id.is_empty() || clean_id.len() > 128 {
                write_response(
                    &mut stream,
                    "400 Bad Request",
                    r#"{"error":"invalid_cosmetic_id"}"#,
                );
                return;
            }
            let Some(cb) = on_cosmetics else {
                write_response(
                    &mut stream,
                    "503 Service Unavailable",
                    r#"{"error":"cosmetics_unavailable"}"#,
                );
                return;
            };
            match cb(CosmeticsBridgeAction::Equip {
                cosmetic_id: clean_id,
                equipped: req.equipped,
            }) {
                Ok(items) => {
                    let equipped_only: Vec<maple_auth::MapleCosmeticItem> =
                        items.iter().filter(|c| c.equipped).cloned().collect();
                    if let Ok(mut guard) = payload.write() {
                        guard.cosmetics = equipped_only;
                    }
                    let json = serde_json::json!({ "ok": true, "cosmetics": items }).to_string();
                    write_response(&mut stream, "200 OK", &json);
                }
                Err(err) => {
                    if err.is_auth_failure() {
                        clear_mod_token_and_fail_closed(
                            payload,
                            mod_token,
                            mod_token_expires_at,
                            Some(mod_bootstrap_cache),
                            true,
                        );
                    }
                    write_maple_api_error(&mut stream, &err);
                }
            }
        }
        ("GET", "/v1/social/players/search") => {
            let params = parse_query_params(raw_target);
            let q = params.get("q").cloned().unwrap_or_default();
            let limit = params.get("limit").and_then(|s| s.parse::<u8>().ok());
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| {
                    maple_social::search_players_err(backend_base, tok, &q, limit)
                        .map(|players| maple_social::SearchPlayersResponse { players })
                },
            );
        }
        ("GET", "/v1/social/relationship") => {
            let params = parse_query_params(raw_target);
            let target_uuid = params.get("targetUuid").cloned().unwrap_or_default();
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| {
                    maple_social::get_relationship_err(backend_base, tok, &target_uuid)
                        .map(|relationship| maple_social::RelationshipResponse { relationship })
                },
            );
        }
        ("GET", p) if single_path_segment(p, "/v1/social/relationship/", "").is_some() => {
            let target_uuid = single_path_segment(p, "/v1/social/relationship/", "")
                .unwrap_or("")
                .to_string();
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| {
                    maple_social::get_relationship_err(backend_base, tok, &target_uuid)
                        .map(|relationship| maple_social::RelationshipResponse { relationship })
                },
            );
        }
        ("GET", "/v1/social/friends") => {
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::list_friends_err(backend_base, tok),
            );
        }
        ("GET", "/v1/social/friends/requests") => {
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::list_friend_requests_err(backend_base, tok),
            );
        }
        ("POST", "/v1/social/friends/requests") => {
            let req: SocialTargetBody = match serde_json::from_slice(&body) {
                Ok(v) => v,
                Err(_) => {
                    write_response(
                        &mut stream,
                        "400 Bad Request",
                        r#"{"error":"invalid_json"}"#,
                    );
                    return;
                }
            };
            let target = req.resolve_target().unwrap_or("").to_string();
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::send_friend_request_err(backend_base, tok, &target),
            );
        }
        ("POST", "/v1/social/friends/requests/accept") => {
            let req: SocialRequestIdBody = match serde_json::from_slice(&body) {
                Ok(v) => v,
                Err(_) => {
                    write_response(
                        &mut stream,
                        "400 Bad Request",
                        r#"{"error":"invalid_json"}"#,
                    );
                    return;
                }
            };
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::accept_friend_request_err(backend_base, tok, &req.request_id),
            );
        }
        ("POST", p)
            if single_path_segment(p, "/v1/social/friends/requests/", "/accept").is_some() =>
        {
            let req_id = single_path_segment(p, "/v1/social/friends/requests/", "/accept")
                .unwrap_or("")
                .to_string();
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::accept_friend_request_err(backend_base, tok, &req_id),
            );
        }
        ("POST", "/v1/social/friends/requests/reject") => {
            let req: SocialRequestIdBody = match serde_json::from_slice(&body) {
                Ok(v) => v,
                Err(_) => {
                    write_response(
                        &mut stream,
                        "400 Bad Request",
                        r#"{"error":"invalid_json"}"#,
                    );
                    return;
                }
            };
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::reject_friend_request_err(backend_base, tok, &req.request_id),
            );
        }
        ("POST", p)
            if single_path_segment(p, "/v1/social/friends/requests/", "/reject").is_some() =>
        {
            let req_id = single_path_segment(p, "/v1/social/friends/requests/", "/reject")
                .unwrap_or("")
                .to_string();
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::reject_friend_request_err(backend_base, tok, &req_id),
            );
        }
        ("DELETE", "/v1/social/friends/requests") => {
            let params = parse_query_params(raw_target);
            let req_id = params.get("requestId").cloned().unwrap_or_default();
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::cancel_friend_request_err(backend_base, tok, &req_id),
            );
        }
        ("DELETE", p) if single_path_segment(p, "/v1/social/friends/requests/", "").is_some() => {
            let req_id = single_path_segment(p, "/v1/social/friends/requests/", "")
                .unwrap_or("")
                .to_string();
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::cancel_friend_request_err(backend_base, tok, &req_id),
            );
        }
        ("DELETE", "/v1/social/friends") => {
            let params = parse_query_params(raw_target);
            let target_uuid = params.get("targetUuid").cloned().unwrap_or_default();
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::remove_friend_err(backend_base, tok, &target_uuid),
            );
        }
        ("DELETE", p)
            if single_path_segment(p, "/v1/social/friends/", "")
                .is_some_and(|seg| seg != "requests") =>
        {
            let target_uuid = single_path_segment(p, "/v1/social/friends/", "")
                .unwrap_or("")
                .to_string();
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::remove_friend_err(backend_base, tok, &target_uuid),
            );
        }
        ("GET", "/v1/social/blocks") => {
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::list_blocks_err(backend_base, tok),
            );
        }
        ("POST", "/v1/social/blocks") => {
            let req: SocialTargetBody = match serde_json::from_slice(&body) {
                Ok(v) => v,
                Err(_) => {
                    write_response(
                        &mut stream,
                        "400 Bad Request",
                        r#"{"error":"invalid_json"}"#,
                    );
                    return;
                }
            };
            let target = req.resolve_target().unwrap_or("").to_string();
            let reason = req.reason.clone();
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::block_player_err(backend_base, tok, &target, reason.as_deref()),
            );
        }
        ("DELETE", "/v1/social/blocks") => {
            let params = parse_query_params(raw_target);
            let target_uuid = params.get("targetUuid").cloned().unwrap_or_default();
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::unblock_player_err(backend_base, tok, &target_uuid),
            );
        }
        ("DELETE", p) if single_path_segment(p, "/v1/social/blocks/", "").is_some() => {
            let target_uuid = single_path_segment(p, "/v1/social/blocks/", "")
                .unwrap_or("")
                .to_string();
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::unblock_player_err(backend_base, tok, &target_uuid),
            );
        }
        ("GET", "/v1/social/conversations") => {
            let params = parse_query_params(raw_target);
            let limit = params.get("limit").and_then(|s| s.parse::<u8>().ok());
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::list_conversations_err(backend_base, tok, limit),
            );
        }
        ("POST", "/v1/social/conversations") => {
            let req: SocialTargetBody = match serde_json::from_slice(&body) {
                Ok(v) => v,
                Err(_) => {
                    write_response(
                        &mut stream,
                        "400 Bad Request",
                        r#"{"error":"invalid_json"}"#,
                    );
                    return;
                }
            };
            let target = req.resolve_target().unwrap_or("").to_string();
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::open_conversation_err(backend_base, tok, &target),
            );
        }
        ("GET", "/v1/social/conversations/messages") => {
            let params = parse_query_params(raw_target);
            let conversation_id = params.get("conversationId").cloned().unwrap_or_default();
            let before = params.get("before").cloned();
            let after = params.get("after").cloned();
            let limit = params.get("limit").and_then(|s| s.parse::<u8>().ok());
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| {
                    maple_social::fetch_messages_err(
                        backend_base,
                        tok,
                        &conversation_id,
                        before.as_deref(),
                        after.as_deref(),
                        limit,
                    )
                },
            );
        }
        ("GET", p)
            if single_path_segment(p, "/v1/social/conversations/", "/messages").is_some() =>
        {
            let conversation_id = single_path_segment(p, "/v1/social/conversations/", "/messages")
                .unwrap_or("")
                .to_string();
            let params = parse_query_params(raw_target);
            let before = params.get("before").cloned();
            let after = params.get("after").cloned();
            let limit = params.get("limit").and_then(|s| s.parse::<u8>().ok());
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| {
                    maple_social::fetch_messages_err(
                        backend_base,
                        tok,
                        &conversation_id,
                        before.as_deref(),
                        after.as_deref(),
                        limit,
                    )
                },
            );
        }
        ("POST", "/v1/social/conversations/messages") => {
            let req: SocialSendDmBody = match serde_json::from_slice(&body) {
                Ok(v) => v,
                Err(_) => {
                    write_response(
                        &mut stream,
                        "400 Bad Request",
                        r#"{"error":"invalid_json"}"#,
                    );
                    return;
                }
            };
            let conversation_id = req.conversation_id.unwrap_or_default();
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| {
                    maple_social::send_message_err(
                        backend_base,
                        tok,
                        &conversation_id,
                        &req.body,
                        req.client_nonce.as_deref(),
                    )
                },
            );
        }
        ("POST", p)
            if single_path_segment(p, "/v1/social/conversations/", "/messages").is_some() =>
        {
            let path_conv_id = single_path_segment(p, "/v1/social/conversations/", "/messages")
                .unwrap_or("")
                .to_string();
            let req: SocialSendDmBody = match serde_json::from_slice(&body) {
                Ok(v) => v,
                Err(_) => {
                    write_response(
                        &mut stream,
                        "400 Bad Request",
                        r#"{"error":"invalid_json"}"#,
                    );
                    return;
                }
            };
            let conversation_id = if path_conv_id.is_empty() {
                req.conversation_id.unwrap_or_default()
            } else {
                path_conv_id
            };
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| {
                    maple_social::send_message_err(
                        backend_base,
                        tok,
                        &conversation_id,
                        &req.body,
                        req.client_nonce.as_deref(),
                    )
                },
            );
        }
        ("POST", "/v1/social/conversations/read") => {
            let req: SocialMarkReadBody = match serde_json::from_slice(&body) {
                Ok(v) => v,
                Err(_) => {
                    write_response(
                        &mut stream,
                        "400 Bad Request",
                        r#"{"error":"invalid_json"}"#,
                    );
                    return;
                }
            };
            let conversation_id = req.conversation_id.unwrap_or_default();
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| {
                    maple_social::mark_conversation_read_err(
                        backend_base,
                        tok,
                        &conversation_id,
                        req.last_read_message_id.as_deref(),
                    )
                },
            );
        }
        ("POST", p) if single_path_segment(p, "/v1/social/conversations/", "/read").is_some() => {
            let path_conv_id = single_path_segment(p, "/v1/social/conversations/", "/read")
                .unwrap_or("")
                .to_string();
            let req: SocialMarkReadBody = if body.is_empty() {
                SocialMarkReadBody {
                    conversation_id: None,
                    last_read_message_id: None,
                }
            } else {
                match serde_json::from_slice(&body) {
                    Ok(v) => v,
                    Err(_) => {
                        write_response(
                            &mut stream,
                            "400 Bad Request",
                            r#"{"error":"invalid_json"}"#,
                        );
                        return;
                    }
                }
            };
            let conversation_id = if path_conv_id.is_empty() {
                req.conversation_id.unwrap_or_default()
            } else {
                path_conv_id
            };
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| {
                    maple_social::mark_conversation_read_err(
                        backend_base,
                        tok,
                        &conversation_id,
                        req.last_read_message_id.as_deref(),
                    )
                },
            );
        }
        ("GET", "/v1/social/events") => {
            let params = parse_query_params(raw_target);
            let after = params.get("after").cloned();
            let limit = params.get("limit").and_then(|s| s.parse::<u8>().ok());
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::poll_events_err(backend_base, tok, after.as_deref(), limit),
            );
        }
        ("POST", "/v1/social/presence/heartbeat") => {
            let req: SocialHeartbeatBody = if body.is_empty() {
                SocialHeartbeatBody {
                    status: None,
                    server_address: None,
                }
            } else {
                match serde_json::from_slice(&body) {
                    Ok(v) => v,
                    Err(_) => {
                        write_response(
                            &mut stream,
                            "400 Bad Request",
                            r#"{"error":"invalid_json"}"#,
                        );
                        return;
                    }
                }
            };
            let status = req.status.as_deref().unwrap_or("online");
            let server = req.server_address.as_deref();
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| {
                    maple_social::send_presence_heartbeat_err(
                        backend_base,
                        tok,
                        status,
                        Some("mod"),
                        server,
                    )
                },
            );
        }
        ("GET", "/v1/social/presence") => {
            let params = parse_query_params(raw_target);
            let uuids: Vec<String> = params
                .get("uuids")
                .map(|raw| raw.split(',').map(|s| s.trim().to_string()).collect())
                .unwrap_or_default();
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| maple_social::batch_presence_err(backend_base, tok, &uuids),
            );
        }
        ("GET", "/v1/social/privacy") => {
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| {
                    maple_social::get_privacy_err(backend_base, tok).map(|settings| {
                        maple_social::PrivacySettingsResponse { ok: true, settings }
                    })
                },
            );
        }
        ("PATCH", "/v1/social/privacy") => {
            let req: SocialPrivacyPatchBody = match serde_json::from_slice(&body) {
                Ok(v) => v,
                Err(_) => {
                    write_response(
                        &mut stream,
                        "400 Bad Request",
                        r#"{"error":"invalid_json"}"#,
                    );
                    return;
                }
            };
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| {
                    maple_social::update_privacy_err(
                        backend_base,
                        tok,
                        req.friend_requests_policy.as_deref(),
                        req.presence_policy.as_deref(),
                        req.dm_policy.as_deref(),
                    )
                    .map(|settings| maple_social::PrivacySettingsResponse { ok: true, settings })
                },
            );
        }
        ("POST", "/v1/social/reports") => {
            let req: SocialReportBody = match serde_json::from_slice(&body) {
                Ok(v) => v,
                Err(_) => {
                    write_response(
                        &mut stream,
                        "400 Bad Request",
                        r#"{"error":"invalid_json"}"#,
                    );
                    return;
                }
            };
            let target = req
                .reported_target
                .as_deref()
                .or(req.reported_uuid.as_deref())
                .or(req.reported_username.as_deref())
                .unwrap_or("")
                .trim()
                .to_string();
            relay_social_json(
                &mut stream,
                payload,
                mod_token,
                mod_token_expires_at,
                mod_bootstrap_cache,
                on_mod_token_refresh,
                |tok| {
                    maple_social::submit_report_err(
                        backend_base,
                        tok,
                        &target,
                        &req.category,
                        &req.reason,
                        req.conversation_id.as_deref(),
                        req.message_id.as_deref(),
                    )
                    .map(|report| maple_social::SubmitReportResponse { ok: true, report })
                },
            );
        }
        _ => write_response(&mut stream, "404 Not Found", r#"{"error":"not_found"}"#),
    }
}

struct ActiveWorkerGuard(Arc<AtomicUsize>);

impl Drop for ActiveWorkerGuard {
    fn drop(&mut self) {
        self.0.fetch_sub(1, Ordering::SeqCst);
    }
}

pub fn start(
    initial_payload: ModIdentityPayload,
    backend_base: String,
    mod_token: Option<String>,
) -> Result<BridgeHandle, String> {
    start_with_callbacks(initial_payload, backend_base, mod_token, None, None, None)
}

pub fn start_with_server_callback(
    initial_payload: ModIdentityPayload,
    backend_base: String,
    mod_token: Option<String>,
    on_server_update: Option<ServerUpdateCallback>,
) -> Result<BridgeHandle, String> {
    start_with_callbacks(
        initial_payload,
        backend_base,
        mod_token,
        None,
        on_server_update,
        None,
    )
}

pub fn start_with_callbacks(
    initial_payload: ModIdentityPayload,
    backend_base: String,
    mod_token: Option<String>,
    mod_token_expires_at: Option<u64>,
    on_server_update: Option<ServerUpdateCallback>,
    on_mod_token_refresh: Option<ModTokenRefreshCallback>,
) -> Result<BridgeHandle, String> {
    start_with_all_callbacks(
        initial_payload,
        backend_base,
        mod_token,
        mod_token_expires_at,
        on_server_update,
        on_mod_token_refresh,
        None,
    )
}

pub fn start_with_all_callbacks(
    initial_payload: ModIdentityPayload,
    backend_base: String,
    mod_token: Option<String>,
    mod_token_expires_at: Option<u64>,
    on_server_update: Option<ServerUpdateCallback>,
    on_mod_token_refresh: Option<ModTokenRefreshCallback>,
    on_cosmetics: Option<CosmeticsBridgeCallback>,
) -> Result<BridgeHandle, String> {
    start_with_runtime_callbacks(
        initial_payload,
        backend_base,
        mod_token,
        mod_token_expires_at,
        on_server_update,
        on_mod_token_refresh,
        on_cosmetics,
        None,
        None,
    )
}

pub fn start_with_runtime_callbacks(
    initial_payload: ModIdentityPayload,
    backend_base: String,
    mod_token: Option<String>,
    mod_token_expires_at: Option<u64>,
    on_server_update: Option<ServerUpdateCallback>,
    on_mod_token_refresh: Option<ModTokenRefreshCallback>,
    on_cosmetics: Option<CosmeticsBridgeCallback>,
    on_runtime_package: Option<RuntimePackageBridgeCallback>,
    on_runtime_asset: Option<RuntimeAssetBridgeCallback>,
) -> Result<BridgeHandle, String> {
    let token = generate_bearer_token()?;
    let presence = Arc::new(GamePresence::new(random_id()?));
    let listener = TcpListener::bind("127.0.0.1:0")
        .map_err(|e| format!("Could not start local Maple IPC bridge: {e}"))?;
    let addr = listener
        .local_addr()
        .map_err(|e| format!("Could not read bridge socket address: {e}"))?;
    let port = addr.port();
    listener
        .set_nonblocking(true)
        .map_err(|e| format!("Could not configure local Maple IPC bridge: {e}"))?;

    let payload = Arc::new(RwLock::new(initial_payload));
    let payload_ref = payload.clone();
    let token_slot = Arc::new(RwLock::new(mod_token));
    let token_slot_ref = token_slot.clone();
    let exp_slot = Arc::new(RwLock::new(mod_token_expires_at));
    let exp_slot_ref = exp_slot.clone();
    let boot_cache = Arc::new(RwLock::new(None));
    let boot_cache_ref = boot_cache.clone();
    let stop = Arc::new(AtomicBool::new(false));
    let stop_ref = stop.clone();
    let expected = token.clone();
    let active_workers = Arc::new(AtomicUsize::new(0));

    let worker = std::thread::spawn(move || {
        while !stop_ref.load(Ordering::SeqCst) {
            match listener.accept() {
                Ok((mut stream, _)) => {
                    let _ = stream.set_nonblocking(false);
                    let prev = active_workers.fetch_add(1, Ordering::SeqCst);
                    if prev >= MAX_ACTIVE_BRIDGE_HANDLERS {
                        active_workers.fetch_sub(1, Ordering::SeqCst);
                        write_response(
                            &mut stream,
                            "503 Service Unavailable",
                            r#"{"error":"bridge_busy"}"#,
                        );
                        continue;
                    }
                    let guard_counter = active_workers.clone();
                    let expected_c = expected.clone();
                    let payload_c = payload_ref.clone();
                    let backend_c = backend_base.clone();
                    let token_c = token_slot_ref.clone();
                    let exp_c = exp_slot_ref.clone();
                    let boot_c = boot_cache_ref.clone();
                    let server_cb_c = on_server_update.clone();
                    let refresh_cb_c = on_mod_token_refresh.clone();
                    let cosmetics_cb_c = on_cosmetics.clone();
                    let runtime_package_cb_c = on_runtime_package.clone();
                    let runtime_asset_cb_c = on_runtime_asset.clone();
                    let presence_c = presence.clone();
                    std::thread::spawn(move || {
                        let _guard = ActiveWorkerGuard(guard_counter);
                        handle_client(
                            stream,
                            port,
                            &expected_c,
                            &payload_c,
                            &backend_c,
                            &token_c,
                            &exp_c,
                            &boot_c,
                            server_cb_c.as_ref(),
                            refresh_cb_c.as_ref(),
                            cosmetics_cb_c.as_ref(),
                            runtime_package_cb_c.as_ref(),
                            runtime_asset_cb_c.as_ref(),
                            &presence_c,
                        );
                    });
                }
                Err(ref e) if e.kind() == std::io::ErrorKind::WouldBlock => {
                    std::thread::sleep(Duration::from_millis(40));
                }
                Err(_) => break,
            }
        }
        let deadline = std::time::Instant::now() + Duration::from_secs(2);
        while active_workers.load(Ordering::SeqCst) > 0 && std::time::Instant::now() < deadline {
            std::thread::sleep(Duration::from_millis(20));
        }
        // On its own thread: whoever stops the bridge waits for this one, but not for the website.
        let last_token = token_slot_ref.read().ok().and_then(|slot| slot.clone());
        std::thread::spawn(move || presence.close(&backend_base, last_token.as_deref()));
    });

    Ok(BridgeHandle {
        url: format!("http://127.0.0.1:{port}"),
        port,
        token,
        payload,
        mod_token: token_slot,
        mod_token_expires_at: exp_slot,
        mod_bootstrap_cache: boot_cache,
        stop,
        worker: Some(worker),
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::maple_auth::{MapleBadgeInfo, MapleCosmeticItem};

    fn sample_payload() -> ModIdentityPayload {
        ModIdentityPayload {
            signed_in: true,
            account_id: Some("acct-1".to_string()),
            username: Some("MaplePlayer".to_string()),
            minecraft_uuid: Some("01234567-89ab-cdef-0123-456789abcdef".to_string()),
            verified_player: true,
            maple_plus: true,
            maple_plus_expires_at: Some("2099-01-01T00:00:00Z".to_string()),
            badge: "maple_plus".to_string(),
            role: Some("developer".to_string()),
            equipped_badge_id: None,
            equipped_badge: None,
            badges: vec![MapleBadgeInfo {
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
            }],
            cosmetics: vec![MapleCosmeticItem {
                id: "cape-1".to_string(),
                cosmetic_id: Some("cape-1".to_string()),
                kind: "cloaks".to_string(),
                name: "Maple Cape".to_string(),
                cosmetic_name: Some("Maple Cape".to_string()),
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
            }],
            verified_uuids: vec!["01234567-89ab-cdef-0123-456789abcdef".to_string()],
            token_scope: Some("mod:read".to_string()),
            scopes: vec!["mod:read".to_string()],
            features: HashMap::new(),
            language: Some("en".to_string()),
            synced_at_iso: Some("2026-12-11T00:00:00Z".to_string()),
        }
    }

    #[test]
    fn generates_unique_64_hex_tokens() {
        let a = generate_bearer_token().unwrap();
        let b = generate_bearer_token().unwrap();
        assert_eq!(a.len(), 64);
        assert_eq!(b.len(), 64);
        assert_ne!(a, b);
    }

    #[test]
    fn bridge_requires_bearer_token_and_serves_session_on_loopback() {
        let handle = start(
            sample_payload(),
            "https://mapleclient.net/api/v1".into(),
            None,
        )
        .unwrap();
        let client = reqwest::blocking::Client::new();

        let unauth = client
            .get(format!("{}/v1/session", handle.url))
            .send()
            .unwrap();
        assert_eq!(unauth.status().as_u16(), 401);

        let wrong = client
            .get(format!("{}/v1/session", handle.url))
            .bearer_auth("wrong-token")
            .send()
            .unwrap();
        assert_eq!(wrong.status().as_u16(), 401);

        let ok = client
            .get(format!("{}/v1/session", handle.url))
            .bearer_auth(&handle.token)
            .send()
            .unwrap();
        assert_eq!(ok.status().as_u16(), 200);
        let parsed: ModIdentityPayload = ok.json().unwrap();
        assert!(parsed.verified_player);
        assert!(parsed.maple_plus);
        assert_eq!(parsed.username.as_deref(), Some("MaplePlayer"));
        assert_eq!(parsed.role.as_deref(), Some("developer"));

        handle.stop();
    }

    #[test]
    fn bridge_rejects_cross_origin_host_spoof_and_options_requests() {
        let handle = start(
            sample_payload(),
            "https://mapleclient.net/api/v1".into(),
            None,
        )
        .unwrap();
        let addr = format!("127.0.0.1:{}", handle.port);

        // 1. Origin header must be rejected with 403 even with a valid Bearer token.
        let mut s1 = TcpStream::connect(&addr).unwrap();
        write!(
            s1,
            "GET /v1/session HTTP/1.1\r\nHost: {addr}\r\nAuthorization: Bearer {}\r\nOrigin: https://evil.example\r\n\r\n",
            handle.token
        )
        .unwrap();
        let mut r1 = String::new();
        let _ = s1.read_to_string(&mut r1);
        assert!(r1.starts_with("HTTP/1.1 403"));
        assert!(!r1
            .to_ascii_lowercase()
            .contains("access-control-allow-origin"));

        // 2. Host header DNS rebinding attempt must be rejected with 403.
        let mut s2 = TcpStream::connect(&addr).unwrap();
        write!(
            s2,
            "GET /v1/session HTTP/1.1\r\nHost: rebind.attacker.example:{}\r\nAuthorization: Bearer {}\r\n\r\n",
            handle.port, handle.token
        )
        .unwrap();
        let mut r2 = String::new();
        let _ = s2.read_to_string(&mut r2);
        assert!(r2.starts_with("HTTP/1.1 403"));

        // 3. Preflight OPTIONS must be rejected with 405.
        let mut s3 = TcpStream::connect(&addr).unwrap();
        write!(
            s3,
            "OPTIONS /v1/session HTTP/1.1\r\nHost: {addr}\r\nOrigin: http://localhost:3000\r\n\r\n"
        )
        .unwrap();
        let mut r3 = String::new();
        let _ = s3.read_to_string(&mut r3);
        assert!(r3.starts_with("HTTP/1.1 405"));

        handle.stop();
    }

    #[test]
    fn bridge_updates_payload_and_mod_token_and_returns_multiplayer_profiles() {
        let mock_backend = TcpListener::bind("127.0.0.1:0").unwrap();
        let mock_port = mock_backend.local_addr().unwrap().port();
        let srv = std::thread::spawn(move || {
            let (mut stream, _) = mock_backend.accept().unwrap();
            let mut reader = BufReader::new(&stream);
            let mut req_line = String::new();
            let _ = reader.read_line(&mut req_line);
            assert!(req_line.starts_with("POST /client/mod/players/lookup"));
            let mut auth = String::new();
            let mut len = 0usize;
            loop {
                let mut h = String::new();
                if reader.read_line(&mut h).is_err() || h.trim().is_empty() {
                    break;
                }
                if let Some((k, v)) = h.split_once(':') {
                    if k.trim().eq_ignore_ascii_case("authorization") {
                        auth = v.trim().to_string();
                    } else if k.trim().eq_ignore_ascii_case("content-length") {
                        len = v.trim().parse().unwrap_or(0);
                    }
                }
            }
            if len > 0 {
                let mut buf = vec![0u8; len];
                let _ = reader.read_exact(&mut buf);
            }
            assert_eq!(auth, "Bearer mpl_md_scoped_2");
            let body = serde_json::json!({
                "verifiedUuids": ["aaaaaaaa000011112222333344445555"],
                "players": {
                    "aaaaaaaa000011112222333344445555": {
                        "minecraftUuid": "aaaaaaaa000011112222333344445555",
                        "username": "PartnerUser",
                        "mapleVerified": true,
                        "maplePlusActive": false,
                        "badges": [{
                            "id": "creator_partner",
                            "name": "Creator Partner",
                            "category": "partner",
                            "colorHex": "#A855F7",
                            "colorToken": "purple",
                            "iconKey": "video",
                            "priority": 60,
                            "source": "admin_grant",
                            "equipped": true
                        }],
                        "equippedCosmetics": []
                    }
                }
            })
            .to_string();
            let resp = format!(
                "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                body.len()
            );
            let _ = stream.write_all(resp.as_bytes());
        });

        let handle = start(
            sample_payload(),
            format!("http://127.0.0.1:{mock_port}"),
            Some("mpl_md_scoped_1".into()),
        )
        .unwrap();
        handle.update_mod_token(Some("mpl_md_scoped_2".into()));
        assert_eq!(
            handle.mod_token.read().unwrap().as_deref(),
            Some("mpl_md_scoped_2")
        );

        let client = reqwest::blocking::Client::new();
        let res = client
            .post(format!("{}/v1/verified-players", handle.url))
            .bearer_auth(&handle.token)
            .json(&serde_json::json!({
                "uuids": [
                    "01234567-89ab-cdef-0123-456789abcdef",
                    "aaaaaaaa-0000-1111-2222-333344445555"
                ]
            }))
            .send()
            .unwrap();
        assert_eq!(res.status().as_u16(), 200);
        let parsed: maple_auth::VerifiedPlayersLookupResult = res.json().unwrap();
        assert_eq!(parsed.verified_uuids.len(), 2);
        let buddy = parsed
            .players
            .get("aaaaaaaa000011112222333344445555")
            .unwrap();
        assert_eq!(buddy.badges[0].id, "creator_partner");
        assert_eq!(buddy.badges[0].color_hex, "#A855F7");

        handle.stop();
        srv.join().unwrap();
    }

    #[test]
    fn bridge_renews_near_expiry_mod_token_on_session_poll_and_never_leaks_tokens() {
        let now = maple_auth::now_unix_secs();
        let calls = Arc::new(AtomicUsize::new(0));
        let calls_cb = calls.clone();
        let cb: ModTokenRefreshCallback = Arc::new(move |rejected| {
            assert!(rejected.is_none());
            calls_cb.fetch_add(1, Ordering::SeqCst);
            ModTokenRefreshDecision::Ready {
                token: "mpl_md_rotated_2".to_string(),
                expires_at_epoch: maple_auth::now_unix_secs() + 900,
                payload: None,
            }
        });

        let handle = start_with_callbacks(
            sample_payload(),
            "https://mapleclient.net/api/v1".into(),
            Some("mpl_md_expiring_1".into()),
            Some(now + 10), // inside 60s proactive renewal leeway
            None,
            Some(cb),
        )
        .unwrap();

        let client = reqwest::blocking::Client::new();
        let r1 = client
            .get(format!("{}/v1/session", handle.url))
            .bearer_auth(&handle.token)
            .send()
            .unwrap();
        assert_eq!(r1.status().as_u16(), 200);
        let text1 = r1.text().unwrap();
        assert!(!text1.contains("mpl_md_"));
        assert!(!text1.contains("mpl_la_"));
        assert!(!text1.contains("mpl_lr_"));
        assert_eq!(
            handle.mod_token.read().unwrap().as_deref(),
            Some("mpl_md_rotated_2")
        );
        assert_eq!(calls.load(Ordering::SeqCst), 1);

        // Second poll while token is valid must NOT invoke renewal callback again.
        let r2 = client
            .get(format!("{}/v1/session", handle.url))
            .bearer_auth(&handle.token)
            .send()
            .unwrap();
        assert_eq!(r2.status().as_u16(), 200);
        assert_eq!(calls.load(Ordering::SeqCst), 1);

        handle.stop();
    }

    /// Answers `answers.len()` requests in order and passes on "path token body" of each.
    fn presence_website(
        answers: Vec<(&'static str, &'static str)>,
    ) -> (String, std::sync::mpsc::Receiver<String>) {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let base = format!("http://127.0.0.1:{}", listener.local_addr().unwrap().port());
        let (tell, told) = std::sync::mpsc::channel();
        std::thread::spawn(move || {
            for (status, answer) in answers {
                let (mut stream, _) = listener.accept().unwrap();
                let mut reader = BufReader::new(&stream);
                let (mut request, mut auth, mut len) = (String::new(), String::new(), 0usize);
                reader.read_line(&mut request).unwrap();
                loop {
                    let mut line = String::new();
                    if reader.read_line(&mut line).is_err() || line.trim().is_empty() {
                        break;
                    }
                    let (name, value) = line.split_once(':').unwrap_or(("", ""));
                    match name.to_ascii_lowercase().as_str() {
                        "authorization" => auth = value.trim().replace("Bearer ", ""),
                        "content-length" => len = value.trim().parse().unwrap(),
                        _ => {}
                    }
                }
                let mut body = vec![0u8; len];
                reader.read_exact(&mut body).unwrap();
                let path = request.split(' ').nth(1).unwrap();
                tell.send(format!(
                    "{path} {auth} {}",
                    String::from_utf8(body).unwrap()
                ))
                .unwrap();
                write_response(&mut stream, status, answer);
            }
        });
        (base, told)
    }

    #[test]
    fn bridge_reports_presence_until_the_player_hides_it_or_the_game_closes() {
        let ok = ("200 OK", r#"{"ok":true}"#);
        let (base, told) = presence_website(vec![ok, ok, ok, ok]);
        let handle = start(sample_payload(), base, Some("mpl_md_presence".into())).unwrap();
        let client = reqwest::blocking::Client::new();
        let say = |body: &'static str| {
            client
                .post(format!("{}/v1/presence", handle.url))
                .bearer_auth(&handle.token)
                .body(body)
                .send()
                .unwrap()
                .status()
                .as_u16()
        };
        let next = || told.recv_timeout(Duration::from_secs(5)).unwrap();

        assert_eq!(say("{}"), 400);
        assert_eq!(say(r#"{"visible":false}"#), 200);
        assert!(
            told.try_recv().is_err(),
            "a hidden player is never reported"
        );

        assert_eq!(say(r#"{"visible":true}"#), 200);
        let report = next();
        let session = report
            .strip_prefix(r#"/client/mod/presence mpl_md_presence {"sessionId":""#)
            .unwrap()
            .strip_suffix(r#""}"#)
            .unwrap()
            .to_string();
        assert!(
            session.len() == 32
                && session
                    .bytes()
                    .all(|b| b.is_ascii_digit() || (b'a'..=b'f').contains(&b))
        );
        assert_ne!(
            session,
            handle.token[..32],
            "the bridge's secret stays here"
        );
        assert_eq!(say(r#"{"visible":true}"#), 200);
        assert!(
            told.try_recv().is_err(),
            "one report is enough for 40 seconds"
        );

        let end =
            format!(r#"/client/mod/presence/end mpl_md_presence {{"sessionId":"{session}"}}"#);
        assert_eq!(say(r#"{"visible":false}"#), 200);
        assert_eq!(next(), end);
        assert_eq!(say(r#"{"visible":true}"#), 200);
        assert_eq!(next(), report);
        handle.stop();
        assert_eq!(next(), end, "closing the game ends it at once");
    }

    #[test]
    fn bridge_tells_an_outage_from_nobody_in_game() {
        let (base, _told) = presence_website(vec![
            (
                "200 OK",
                r#"{"verifiedUuids":["aaaaaaaa000011112222333344445555","bbbbbbbb000011112222333344445555"],"activeUuids":["bbbbbbbb000011112222333344445555"],"players":{}}"#,
            ),
            ("200 OK", r#"{"verifiedUuids":[],"players":{}}"#),
            ("503 Service Unavailable", "{}"),
        ]);
        let handle = start(sample_payload(), base, Some("mpl_md_lookup".into())).unwrap();
        let client = reqwest::blocking::Client::new();
        let look = || -> serde_json::Value {
            client
                .post(format!("{}/v1/verified-players", handle.url))
                .bearer_auth(&handle.token)
                .body(r#"{"uuids":["aaaaaaaa000011112222333344445555","bbbbbbbb000011112222333344445555"]}"#)
                .send()
                .unwrap()
                .json()
                .unwrap()
        };
        assert_eq!(
            look()["activeUuids"],
            serde_json::json!(["bbbbbbbb000011112222333344445555"])
        );
        assert!(
            look()["activeUuids"].is_null(),
            "a website that does not know about presence yet"
        );
        assert!(look()["activeUuids"].is_null(), "an outage");
        handle.stop();
    }

    #[test]
    fn bridge_reactively_renews_mod_token_on_401_lookup_and_retries_once() {
        let mock_backend = TcpListener::bind("127.0.0.1:0").unwrap();
        let mock_port = mock_backend.local_addr().unwrap().port();
        let srv = std::thread::spawn(move || {
            for i in 0..2 {
                let (mut stream, _) = mock_backend.accept().unwrap();
                let mut reader = BufReader::new(&stream);
                let mut req_line = String::new();
                let _ = reader.read_line(&mut req_line);
                assert!(req_line.starts_with("POST /client/mod/players/lookup"));
                let mut auth = String::new();
                let mut len = 0usize;
                loop {
                    let mut h = String::new();
                    if reader.read_line(&mut h).is_err() || h.trim().is_empty() {
                        break;
                    }
                    if let Some((k, v)) = h.split_once(':') {
                        if k.trim().eq_ignore_ascii_case("authorization") {
                            auth = v.trim().to_string();
                        } else if k.trim().eq_ignore_ascii_case("content-length") {
                            len = v.trim().parse().unwrap_or(0);
                        }
                    }
                }
                if len > 0 {
                    let mut buf = vec![0u8; len];
                    let _ = reader.read_exact(&mut buf);
                }
                if i == 0 {
                    assert_eq!(auth, "Bearer mpl_md_rejected");
                    let body = r#"{"error":"expired mod token"}"#;
                    let resp = format!(
                        "HTTP/1.1 401 Unauthorized\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                        body.len()
                    );
                    let _ = stream.write_all(resp.as_bytes());
                } else {
                    assert_eq!(auth, "Bearer mpl_md_renewed");
                    let body = serde_json::json!({
                        "verifiedUuids": ["bbbbbbbb000011112222333344445555"],
                        "players": {
                            "bbbbbbbb000011112222333344445555": {
                                "minecraftUuid": "bbbbbbbb000011112222333344445555",
                                "username": "RenewedBuddy",
                                "mapleVerified": true,
                                "maplePlusActive": true,
                                "badges": [{
                                    "id": "maple_team",
                                    "name": "Maple Team",
                                    "category": "staff",
                                    "colorHex": "#22C55E",
                                    "colorToken": "green",
                                    "iconKey": "leaf",
                                    "priority": 50,
                                    "source": "system_role",
                                    "equipped": true
                                }],
                                "equippedCosmetics": []
                            }
                        }
                    })
                    .to_string();
                    let resp = format!(
                        "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                        body.len()
                    );
                    let _ = stream.write_all(resp.as_bytes());
                }
            }
        });

        let now = maple_auth::now_unix_secs();
        let refresh_calls = Arc::new(AtomicUsize::new(0));
        let refresh_calls_cb = refresh_calls.clone();
        let cb: ModTokenRefreshCallback = Arc::new(move |rejected| {
            assert_eq!(rejected, Some("mpl_md_rejected"));
            refresh_calls_cb.fetch_add(1, Ordering::SeqCst);
            ModTokenRefreshDecision::Ready {
                token: "mpl_md_renewed".to_string(),
                expires_at_epoch: maple_auth::now_unix_secs() + 900,
                payload: None,
            }
        });

        let handle = start_with_callbacks(
            sample_payload(),
            format!("http://127.0.0.1:{mock_port}"),
            Some("mpl_md_rejected".into()),
            Some(now + 600),
            None,
            Some(cb),
        )
        .unwrap();

        let client = reqwest::blocking::Client::new();
        let res = client
            .post(format!("{}/v1/verified-players", handle.url))
            .bearer_auth(&handle.token)
            .json(&serde_json::json!({
                "uuids": ["bbbbbbbb-0000-1111-2222-333344445555"]
            }))
            .send()
            .unwrap();
        assert_eq!(res.status().as_u16(), 200);
        let text = res.text().unwrap();
        assert!(!text.contains("mpl_md_"));
        let parsed: maple_auth::VerifiedPlayersLookupResult = serde_json::from_str(&text).unwrap();
        let buddy = parsed
            .players
            .get("bbbbbbbb000011112222333344445555")
            .unwrap();
        assert_eq!(buddy.username.as_deref(), Some("RenewedBuddy"));
        assert_eq!(buddy.badges[0].id, "maple_team");
        assert_eq!(refresh_calls.load(Ordering::SeqCst), 1);

        handle.stop();
        srv.join().unwrap();
    }

    #[test]
    fn bridge_fails_closed_when_mod_token_renewal_is_unauthorized() {
        let mock_backend = TcpListener::bind("127.0.0.1:0").unwrap();
        let mock_port = mock_backend.local_addr().unwrap().port();
        let srv = std::thread::spawn(move || {
            let (mut stream, _) = mock_backend.accept().unwrap();
            let mut reader = BufReader::new(&stream);
            let mut req_line = String::new();
            let _ = reader.read_line(&mut req_line);
            let mut len = 0usize;
            loop {
                let mut h = String::new();
                if reader.read_line(&mut h).is_err() || h.trim().is_empty() {
                    break;
                }
                if let Some((k, v)) = h.split_once(':') {
                    if k.trim().eq_ignore_ascii_case("content-length") {
                        len = v.trim().parse().unwrap_or(0);
                    }
                }
            }
            if len > 0 {
                let mut buf = vec![0u8; len];
                let _ = reader.read_exact(&mut buf);
            }
            let body = r#"{"error":"session revoked"}"#;
            let resp = format!(
                "HTTP/1.1 401 Unauthorized\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                body.len()
            );
            let _ = stream.write_all(resp.as_bytes());
        });

        let now = maple_auth::now_unix_secs();
        let cb: ModTokenRefreshCallback = Arc::new(|_| ModTokenRefreshDecision::Unauthorized);
        let handle = start_with_callbacks(
            sample_payload(),
            format!("http://127.0.0.1:{mock_port}"),
            Some("mpl_md_revoked".into()),
            Some(now + 600),
            None,
            Some(cb),
        )
        .unwrap();

        let client = reqwest::blocking::Client::new();
        let lookup = client
            .post(format!("{}/v1/verified-players", handle.url))
            .bearer_auth(&handle.token)
            .json(&serde_json::json!({
                "uuids": [
                    "01234567-89ab-cdef-0123-456789abcdef",
                    "cccccccc-0000-1111-2222-333344445555"
                ]
            }))
            .send()
            .unwrap();
        assert_eq!(lookup.status().as_u16(), 200);
        let parsed: maple_auth::VerifiedPlayersLookupResult = lookup.json().unwrap();
        assert!(parsed.verified_uuids.is_empty());
        assert!(parsed.players.is_empty());
        assert!(handle.mod_token.read().unwrap().is_none());

        let sess_res = client
            .get(format!("{}/v1/session", handle.url))
            .bearer_auth(&handle.token)
            .send()
            .unwrap();
        let sess: ModIdentityPayload = sess_res.json().unwrap();
        assert!(!sess.signed_in);
        assert!(!sess.verified_player);
        assert!(!sess.maple_plus);
        assert!(sess.badges.is_empty());
        assert!(sess.cosmetics.is_empty());
        assert!(sess.verified_uuids.is_empty());

        handle.stop();
        srv.join().unwrap();
    }

    #[test]
    fn bridge_serves_mod_bootstrap_with_etag_304_cache_preservation() {
        let mock_backend = TcpListener::bind("127.0.0.1:0").unwrap();
        let mock_port = mock_backend.local_addr().unwrap().port();
        let srv = std::thread::spawn(move || {
            for i in 0..2 {
                let (mut stream, _) = mock_backend.accept().unwrap();
                let mut reader = BufReader::new(&stream);
                let mut req_line = String::new();
                let _ = reader.read_line(&mut req_line);
                assert!(req_line.starts_with("GET /client/mod/bootstrap"));
                let mut auth = String::new();
                let mut inm = String::new();
                loop {
                    let mut h = String::new();
                    if reader.read_line(&mut h).is_err() || h.trim().is_empty() {
                        break;
                    }
                    if let Some((k, v)) = h.split_once(':') {
                        if k.trim().eq_ignore_ascii_case("authorization") {
                            auth = v.trim().to_string();
                        } else if k.trim().eq_ignore_ascii_case("if-none-match") {
                            inm = v.trim().to_string();
                        }
                    }
                }
                assert_eq!(auth, "Bearer mpl_md_boot");
                if i == 0 {
                    let body = serde_json::json!({
                        "minecraftUuid": "0123456789abcdef0123456789abcdef",
                        "username": "MaplePlayer",
                        "mapleVerified": true,
                        "tokenScope": "mod:read",
                        "scopes": ["mod:read"],
                        "maplePlus": true,
                        "badges": [
                            { "id": "developer", "name": "Developer", "category": "staff", "colorHex": "#3B82F6", "colorToken": "blue", "iconKey": "code", "priority": 40, "source": "system_role", "equipped": true }
                        ],
                        "equippedCosmetics": [
                            { "id": "cape-2", "kind": "cloaks", "name": "Sky Cloak", "modelFormat": "bbmodel", "assetVersion": "v3", "modelUrl": "https://cdn.mapleclient.net/cape-2.bbmodel", "modelSha256": "cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc", "equipped": true }
                        ],
                        "features": { "wardrobe": true },
                        "syncedAtIso": "2026-12-11T05:00:00Z"
                    }).to_string();
                    let resp = format!(
                        "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nETag: \"mod-etag-1\"\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                        body.len()
                    );
                    let _ = stream.write_all(resp.as_bytes());
                } else {
                    assert_eq!(inm, "\"mod-etag-1\"");
                    let _ = stream.write_all(b"HTTP/1.1 304 Not Modified\r\nETag: \"mod-etag-1\"\r\nConnection: close\r\n\r\n");
                }
            }
        });

        let now = maple_auth::now_unix_secs();
        let handle = start_with_callbacks(
            sample_payload(),
            format!("http://127.0.0.1:{mock_port}"),
            Some("mpl_md_boot".into()),
            Some(now + 600),
            None,
            None,
        )
        .unwrap();

        let client = reqwest::blocking::Client::new();
        let r1 = client
            .get(format!("{}/v1/bootstrap", handle.url))
            .bearer_auth(&handle.token)
            .send()
            .unwrap();
        assert_eq!(r1.status().as_u16(), 200);
        assert_eq!(
            r1.headers().get("etag").and_then(|v| v.to_str().ok()),
            Some("\"mod-etag-1\"")
        );
        let boot1: maple_auth::ModBootstrapPayload = r1.json().unwrap();
        assert_eq!(boot1.equipped_cosmetics[0].id, "cape-2");
        assert_eq!(boot1.features.get("wardrobe"), Some(&true));

        // Second request with matching ETag returns 304 without discarding cached bootstrap.
        let r2 = client
            .get(format!("{}/v1/bootstrap", handle.url))
            .bearer_auth(&handle.token)
            .header("If-None-Match", "\"mod-etag-1\"")
            .send()
            .unwrap();
        assert_eq!(r2.status().as_u16(), 304);
        assert!(handle.mod_bootstrap_cache.read().unwrap().is_some());

        // Clearing mod token must immediately clear cached bootstrap too.
        handle.update_mod_token(None);
        assert!(handle.mod_bootstrap_cache.read().unwrap().is_none());

        handle.stop();
        srv.join().unwrap();
    }

    #[test]
    fn bridge_relays_social_routes_with_mod_token_and_preserves_403_privacy_errors() {
        let mock_backend = TcpListener::bind("127.0.0.1:0").unwrap();
        let mock_port = mock_backend.local_addr().unwrap().port();
        let srv = std::thread::spawn(move || {
            for i in 0..2 {
                let (mut stream, _) = mock_backend.accept().unwrap();
                let mut reader = BufReader::new(&stream);
                let mut req_line = String::new();
                let _ = reader.read_line(&mut req_line);
                let mut auth = String::new();
                let mut len = 0usize;
                loop {
                    let mut h = String::new();
                    if reader.read_line(&mut h).is_err() || h.trim().is_empty() {
                        break;
                    }
                    if let Some((k, v)) = h.split_once(':') {
                        if k.trim().eq_ignore_ascii_case("authorization") {
                            auth = v.trim().to_string();
                        } else if k.trim().eq_ignore_ascii_case("content-length") {
                            len = v.trim().parse().unwrap_or(0);
                        }
                    }
                }
                if len > 0 {
                    let mut buf = vec![0u8; len];
                    let _ = reader.read_exact(&mut buf);
                }
                assert_eq!(auth, "Bearer mpl_md_social");
                if i == 0 {
                    assert!(req_line.starts_with("GET /client/social/friends"));
                    let body = serde_json::json!({
                        "friends": [{
                            "friendshipId": "fr_1",
                            "sinceIso": "2026-12-13T12:00:00.000Z",
                            "player": {
                                "minecraftUuid": "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                                "username": "ModBuddy",
                                "skinVariant": "classic",
                                "mapleVerified": true,
                                "primaryRole": { "id": "player", "slug": "player", "name": "Player", "iconColorHex": "#E25303", "iconColorName": "Maple", "displayOrder": 100, "isStaffRole": false },
                                "mapleIcon": { "permanent": true, "unequippable": true, "colorHex": "#E25303", "colorName": "Maple", "source": "primary_role" },
                                "maplePlusActive": false
                            },
                            "presence": {
                                "minecraftUuid": "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                                "status": "online",
                                "clientSurface": "mod",
                                "serverAddress": "play.mapleclient.net:25565",
                                "hidden": false
                            }
                        }],
                        "count": 1
                    })
                    .to_string();
                    let resp = format!(
                        "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                        body.len()
                    );
                    let _ = stream.write_all(resp.as_bytes());
                } else {
                    assert!(req_line.starts_with("POST /client/social/conversations/dm_1/messages"));
                    let body = r#"{"error":"Direct messages are friends-only.","code":"FRIENDS_ONLY_DM","status":403}"#;
                    let resp = format!(
                        "HTTP/1.1 403 Forbidden\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                        body.len()
                    );
                    let _ = stream.write_all(resp.as_bytes());
                }
            }
        });

        let now = maple_auth::now_unix_secs();
        let handle = start_with_callbacks(
            sample_payload(),
            format!("http://127.0.0.1:{mock_port}"),
            Some("mpl_md_social".into()),
            Some(now + 600),
            None,
            None,
        )
        .unwrap();

        let client = reqwest::blocking::Client::new();
        let friends_res = client
            .get(format!("{}/v1/social/friends", handle.url))
            .bearer_auth(&handle.token)
            .send()
            .unwrap();
        assert_eq!(friends_res.status().as_u16(), 200);
        let parsed: maple_social::FriendsListResponse = friends_res.json().unwrap();
        assert_eq!(parsed.friends.len(), 1);
        assert_eq!(parsed.friends[0].player.username, "ModBuddy");

        // 403 FRIENDS_ONLY_DM must pass through cleanly without clearing the active mod session.
        let dm_res = client
            .post(format!("{}/v1/social/conversations/messages", handle.url))
            .bearer_auth(&handle.token)
            .json(&serde_json::json!({
                "conversationId": "dm_1",
                "body": "Hello!",
                "clientNonce": "n-1"
            }))
            .send()
            .unwrap();
        assert_eq!(dm_res.status().as_u16(), 403);
        let err_val: serde_json::Value = dm_res.json().unwrap();
        assert_eq!(err_val["code"], "FRIENDS_ONLY_DM");
        assert!(handle.mod_token.read().unwrap().is_some());

        handle.stop();
        srv.join().unwrap();
    }

    #[test]
    fn bridge_verified_players_fails_closed_when_retry_still_unauthorized() {
        let mock_backend = TcpListener::bind("127.0.0.1:0").unwrap();
        let mock_port = mock_backend.local_addr().unwrap().port();
        let srv = std::thread::spawn(move || {
            for i in 0..2 {
                let (mut stream, _) = mock_backend.accept().unwrap();
                let mut reader = BufReader::new(&stream);
                let mut req_line = String::new();
                let _ = reader.read_line(&mut req_line);
                let mut auth = String::new();
                let mut len = 0usize;
                loop {
                    let mut h = String::new();
                    if reader.read_line(&mut h).is_err() || h.trim().is_empty() {
                        break;
                    }
                    if let Some((k, v)) = h.split_once(':') {
                        if k.trim().eq_ignore_ascii_case("authorization") {
                            auth = v.trim().to_string();
                        } else if k.trim().eq_ignore_ascii_case("content-length") {
                            len = v.trim().parse().unwrap_or(0);
                        }
                    }
                }
                if len > 0 {
                    let mut buf = vec![0u8; len];
                    let _ = reader.read_exact(&mut buf);
                }
                if i == 0 {
                    assert_eq!(auth, "Bearer mpl_md_old");
                } else {
                    assert_eq!(auth, "Bearer mpl_md_still_bad");
                }
                let body = r#"{"error":"unauthorized"}"#;
                let resp = format!(
                    "HTTP/1.1 401 Unauthorized\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                    body.len()
                );
                let _ = stream.write_all(resp.as_bytes());
            }
        });

        let now = maple_auth::now_unix_secs();
        let cb: ModTokenRefreshCallback = Arc::new(|_| ModTokenRefreshDecision::Ready {
            token: "mpl_md_still_bad".to_string(),
            expires_at_epoch: maple_auth::now_unix_secs() + 900,
            payload: None,
        });
        let handle = start_with_callbacks(
            sample_payload(),
            format!("http://127.0.0.1:{mock_port}"),
            Some("mpl_md_old".into()),
            Some(now + 600),
            None,
            Some(cb),
        )
        .unwrap();

        let client = reqwest::blocking::Client::new();
        let res = client
            .post(format!("{}/v1/verified-players", handle.url))
            .bearer_auth(&handle.token)
            .json(&serde_json::json!({
                "uuids": ["01234567-89ab-cdef-0123-456789abcdef"]
            }))
            .send()
            .unwrap();
        assert_eq!(res.status().as_u16(), 401);
        assert!(handle.mod_token.read().unwrap().is_none());

        let sess_res = client
            .get(format!("{}/v1/session", handle.url))
            .bearer_auth(&handle.token)
            .send()
            .unwrap();
        let sess: ModIdentityPayload = sess_res.json().unwrap();
        assert!(!sess.signed_in);
        assert!(sess.verified_uuids.is_empty());

        handle.stop();
        srv.join().unwrap();
    }

    #[test]
    fn bridge_supports_restful_path_parameter_social_routes_from_mod() {
        let mock_backend = TcpListener::bind("127.0.0.1:0").unwrap();
        let mock_port = mock_backend.local_addr().unwrap().port();
        let srv = std::thread::spawn(move || {
            for i in 0..5 {
                let (mut stream, _) = mock_backend.accept().unwrap();
                let mut reader = BufReader::new(&stream);
                let mut req_line = String::new();
                let _ = reader.read_line(&mut req_line);
                let mut len = 0usize;
                loop {
                    let mut h = String::new();
                    if reader.read_line(&mut h).is_err() || h.trim().is_empty() {
                        break;
                    }
                    if let Some((k, v)) = h.split_once(':') {
                        if k.trim().eq_ignore_ascii_case("content-length") {
                            len = v.trim().parse().unwrap_or(0);
                        }
                    }
                }
                if len > 0 {
                    let mut buf = vec![0u8; len];
                    let _ = reader.read_exact(&mut buf);
                }
                let (status_line, body) = match i {
                    0 => {
                        let prefix =
                            "GET /client/social/relationship/bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
                        assert!(req_line.starts_with(prefix));
                        (
                            "200 OK",
                            serde_json::json!({
                                "ok": true,
                                "relationship": {
                                    "targetUuid": "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                                    "status": "none",
                                    "requestId": null,
                                    "canSendFriendRequest": true,
                                    "canSendDirectMessage": false
                                }
                            })
                            .to_string(),
                        )
                    }
                    1 => {
                        let prefix = "POST /client/social/friends/requests/req_42/accept";
                        assert!(req_line.starts_with(prefix));
                        (
                            "200 OK",
                            serde_json::json!({
                                "ok": true,
                                "action": "accepted",
                                "friendship": null
                            })
                            .to_string(),
                        )
                    }
                    2 => {
                        let prefix = "GET /client/social/conversations/dm_9/messages";
                        assert!(req_line.starts_with(prefix));
                        (
                            "200 OK",
                            serde_json::json!({
                                "ok": true,
                                "conversationId": "dm_9",
                                "messages": [],
                                "hasMore": false,
                                "prevCursor": null,
                                "nextCursor": null
                            })
                            .to_string(),
                        )
                    }
                    3 => {
                        let prefix = "POST /client/social/conversations/dm_9/messages";
                        assert!(req_line.starts_with(prefix));
                        (
                            "201 Created",
                            serde_json::json!({
                                "ok": true,
                                "deduplicated": false,
                                "message": {
                                    "id": "msg_9",
                                    "conversationId": "dm_9",
                                    "senderUuid": "0123456789abcdef0123456789abcdef",
                                    "recipientUuid": "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                                    "body": "hi via path",
                                    "clientNonce": "n-path-1",
                                    "createdAtIso": "2026-12-13T12:00:00Z"
                                }
                            })
                            .to_string(),
                        )
                    }
                    _ => {
                        let prefix = "POST /client/social/conversations/dm_9/read";
                        assert!(req_line.starts_with(prefix));
                        (
                            "200 OK",
                            serde_json::json!({
                                "ok": true,
                                "conversationId": "dm_9",
                                "unreadCount": 0,
                                "lastReadMessageId": "msg_9"
                            })
                            .to_string(),
                        )
                    }
                };
                let resp = format!(
                    concat!(
                        "HTTP/1.1 {}\r\n",
                        "Content-Type: application/json\r\n",
                        "Content-Length: {}\r\n",
                        "Connection: close\r\n\r\n{}"
                    ),
                    status_line,
                    body.len(),
                    body
                );
                let _ = stream.write_all(resp.as_bytes());
            }
        });

        let now = maple_auth::now_unix_secs();
        let handle = start_with_callbacks(
            sample_payload(),
            format!("http://127.0.0.1:{mock_port}"),
            Some("mpl_md_social".into()),
            Some(now + 600),
            None,
            None,
        )
        .unwrap();

        let client = reqwest::blocking::Client::new();
        let rel = client
            .get(format!(
                "{}/v1/social/relationship/bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                handle.url
            ))
            .bearer_auth(&handle.token)
            .send()
            .unwrap();
        assert_eq!(rel.status().as_u16(), 200);

        let acc = client
            .post(format!(
                "{}/v1/social/friends/requests/req_42/accept",
                handle.url
            ))
            .bearer_auth(&handle.token)
            .json(&serde_json::json!({}))
            .send()
            .unwrap();
        assert_eq!(acc.status().as_u16(), 200);

        let msgs = client
            .get(format!(
                "{}/v1/social/conversations/dm_9/messages?limit=20",
                handle.url
            ))
            .bearer_auth(&handle.token)
            .send()
            .unwrap();
        assert_eq!(msgs.status().as_u16(), 200);

        let dm = client
            .post(format!(
                "{}/v1/social/conversations/dm_9/messages",
                handle.url
            ))
            .bearer_auth(&handle.token)
            .json(&serde_json::json!({ "body": "hi via path", "clientNonce": "n-path-1" }))
            .send()
            .unwrap();
        assert_eq!(dm.status().as_u16(), 200);

        let rd = client
            .post(format!("{}/v1/social/conversations/dm_9/read", handle.url))
            .bearer_auth(&handle.token)
            .json(&serde_json::json!({ "lastReadMessageId": "msg_9" }))
            .send()
            .unwrap();
        assert_eq!(rd.status().as_u16(), 200);

        handle.stop();
        srv.join().unwrap();
    }

    #[test]
    fn bridge_cosmetics_routes_fail_closed_and_update_equipped_items() {
        let mut signed_out = sample_payload();
        signed_out.signed_in = false;
        let out_handle = start(signed_out, "https://mapleclient.net/api/v1".into(), None).unwrap();
        let client = reqwest::blocking::Client::new();
        let unauth = client
            .get(format!("{}/v1/cosmetics", out_handle.url))
            .bearer_auth(&out_handle.token)
            .send()
            .unwrap();
        assert_eq!(unauth.status().as_u16(), 401);
        out_handle.stop();

        let state = Arc::new(Mutex::new(sample_payload().cosmetics));
        let state_cb = state.clone();
        let cb: CosmeticsBridgeCallback = Arc::new(move |action| {
            let mut items = state_cb.lock().unwrap();
            match action {
                CosmeticsBridgeAction::List => Ok(items.clone()),
                CosmeticsBridgeAction::Equip {
                    cosmetic_id,
                    equipped,
                } => {
                    for item in items.iter_mut() {
                        if item.id == cosmetic_id {
                            item.equipped = equipped;
                        }
                    }
                    Ok(items.clone())
                }
            }
        });
        let handle = start_with_all_callbacks(
            sample_payload(),
            "https://mapleclient.net/api/v1".into(),
            None,
            None,
            None,
            None,
            Some(cb),
        )
        .unwrap();

        let list = client
            .get(format!("{}/v1/cosmetics", handle.url))
            .bearer_auth(&handle.token)
            .send()
            .unwrap();
        assert_eq!(list.status().as_u16(), 200);
        let list_json: serde_json::Value = list.json().unwrap();
        assert_eq!(list_json["cosmetics"][0]["equipped"], true);

        let unequip = client
            .patch(format!("{}/v1/cosmetics/equipped", handle.url))
            .bearer_auth(&handle.token)
            .json(&serde_json::json!({ "cosmeticId": "cape-1", "equipped": false }))
            .send()
            .unwrap();
        assert_eq!(unequip.status().as_u16(), 200);
        let sess = client
            .get(format!("{}/v1/session", handle.url))
            .bearer_auth(&handle.token)
            .send()
            .unwrap()
            .json::<ModIdentityPayload>()
            .unwrap();
        assert!(sess.cosmetics.is_empty());

        handle.stop();
    }

    #[test]
    fn runtime_package_routes_require_local_auth_and_preserve_verified_asset_bytes() {
        let version = format!("sha256:{}", "a".repeat(64));
        let package_cb: RuntimePackageBridgeCallback = Arc::new({
            let version = version.clone();
            move |cosmetic_id| {
                Ok(maple_auth::MapleCosmeticRuntimePackageResponse {
                    cosmetic_id,
                    package_version: version.clone(),
                    package_sha256: "b".repeat(64),
                    package: serde_json::json!({"schema":"maple.cosmetic-package","schemaVersion":1}),
                    asset_urls: HashMap::new(),
                })
            }
        });
        let asset_cb: RuntimeAssetBridgeCallback =
            Arc::new(move |cosmetic_id, requested_version, asset_id| {
                Ok(maple_auth::MapleCosmeticRuntimeAsset {
                    cosmetic_id,
                    package_version: requested_version,
                    asset_id,
                    sha256: "c".repeat(64),
                    content_type: "image/png".into(),
                    bytes: b"runtime-png-fixture".to_vec(),
                })
            });
        let handle = start_with_runtime_callbacks(
            sample_payload(),
            "https://mapleclient.net/api/v1".into(),
            None,
            None,
            None,
            None,
            None,
            Some(package_cb),
            Some(asset_cb),
        )
        .unwrap();
        let client = reqwest::blocking::Client::new();
        let package_url = format!("{}/v1/cosmetics/hat-1/package", handle.url);
        assert_eq!(
            client.get(&package_url).send().unwrap().status().as_u16(),
            401
        );

        let package = client
            .get(&package_url)
            .bearer_auth(&handle.token)
            .send()
            .unwrap();
        assert_eq!(package.status().as_u16(), 200);
        let value: serde_json::Value = package.json().unwrap();
        assert_eq!(value["cosmeticId"], "hat-1");
        assert_eq!(value["packageVersion"], version);
        assert_eq!(value["package"]["schema"], "maple.cosmetic-package");

        let asset_url = format!(
            "{}/v1/cosmetics/hat-1/package/{version}/assets/r2obj_0123456789abcdef0123",
            handle.url
        );
        let asset = client
            .get(&asset_url)
            .bearer_auth(&handle.token)
            .send()
            .unwrap();
        assert_eq!(asset.status().as_u16(), 200);
        assert_eq!(asset.headers().get("content-type").unwrap(), "image/png");
        assert_eq!(
            asset.headers().get("x-maple-asset-sha256").unwrap(),
            "c".repeat(64).as_str()
        );
        assert_eq!(asset.bytes().unwrap().as_ref(), b"runtime-png-fixture");
        handle.stop();
    }
}
