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
use crate::maple_social;
use serde::Deserialize;
use std::collections::{HashMap, HashSet};
use std::io::{BufRead, BufReader, Read, Write};
use std::net::{TcpListener, TcpStream};
use std::path::PathBuf;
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

pub type ModBootstrapUpdateCallback =
    Arc<dyn Fn(&maple_auth::ModBootstrapPayload, Option<&str>) + Send + Sync>;

pub struct BridgeHandle {
    pub url: String,
    pub port: u16,
    pub token: String,
    payload: Arc<RwLock<ModIdentityPayload>>,
    /// Least-privilege read-only mod token (`mpl_md_*`). Never `mpl_la_*` or `mpl_lr_*`.
    mod_token: Arc<RwLock<Option<String>>>,
    mod_token_expires_at: Arc<RwLock<Option<u64>>>,
    bootstrap_etag: Arc<RwLock<Option<String>>>,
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

    /// Clears the cached bootstrap ETag so the next `/v1/session` poll performs an unconditional
    /// check against the backend after live cosmetic/account changes in the Launcher.
    pub fn clear_bootstrap_etag(&self) {
        if let Ok(mut guard) = self.bootstrap_etag.write() {
            *guard = None;
        }
    }

    /// Updates the scoped read-only `mpl_md_*` token used by `/v1/verified-players`.
    /// Passing `None` clears the token immediately (e.g. on sign-out).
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
            if let Ok(mut etag_guard) = self.bootstrap_etag.write() {
                *etag_guard = None;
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

fn write_binary_response(
    stream: &mut TcpStream,
    status: &str,
    content_type: &str,
    sha256: Option<&str>,
    bytes: &[u8],
) {
    let mut head = format!(
        "HTTP/1.1 {status}\r\nContent-Type: {content_type}\r\nContent-Length: {}\r\nConnection: close\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\n",
        bytes.len()
    );
    if let Some(hash) = sha256.filter(|s| !s.is_empty()) {
        head.push_str(&format!("X-Maple-Asset-Sha256: {hash}\r\n"));
    }
    head.push_str("\r\n");
    let _ = stream.write_all(head.as_bytes());
    let _ = stream.write_all(bytes);
    let _ = stream.flush();
}

fn http_status_phrase(code: u16) -> &'static str {
    match code {
        200 => "200 OK",
        201 => "201 Created",
        204 => "204 No Content",
        400 => "400 Bad Request",
        401 => "401 Unauthorized",
        403 => "403 Forbidden",
        404 => "404 Not Found",
        405 => "405 Method Not Allowed",
        409 => "409 Conflict",
        429 => "429 Too Many Requests",
        500 => "500 Internal Server Error",
        502 => "502 Bad Gateway",
        503 => "503 Service Unavailable",
        _ => "200 OK",
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct VerifiedLookupBody {
    uuids: Vec<String>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct ServerUpdateBody {
    server_address: Option<String>,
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

fn clear_mod_token_and_fail_closed(
    payload: &Arc<RwLock<ModIdentityPayload>>,
    mod_token: &Arc<RwLock<Option<String>>>,
    mod_token_expires_at: &Arc<RwLock<Option<u64>>>,
    clear_session_payload: bool,
) {
    if let Ok(mut guard) = mod_token.write() {
        *guard = None;
    }
    if let Ok(mut exp_guard) = mod_token_expires_at.write() {
        *exp_guard = None;
    }
    if clear_session_payload {
        if let Ok(mut p_guard) = payload.write() {
            let prev = p_guard.clone();
            *p_guard = fail_closed_payload(Some(&prev));
        }
    }
}

#[allow(clippy::too_many_arguments)]
fn sync_mod_bootstrap_in_bridge(
    backend_base: &str,
    payload: &Arc<RwLock<ModIdentityPayload>>,
    mod_token: &Arc<RwLock<Option<String>>>,
    mod_token_expires_at: &Arc<RwLock<Option<u64>>>,
    bootstrap_etag: &Arc<RwLock<Option<String>>>,
    on_mod_token_refresh: Option<&ModTokenRefreshCallback>,
    on_bootstrap_update: Option<&ModBootstrapUpdateCallback>,
    active_token: Option<&str>,
) {
    let Some(tok) = active_token.map(str::trim).filter(|s| !s.is_empty()) else {
        return;
    };
    let cur_etag = bootstrap_etag.read().ok().and_then(|g| g.clone());
    match maple_auth::fetch_mod_bootstrap_with_etag_err(backend_base, Some(tok), cur_etag.as_deref()) {
        Ok(maple_auth::ModBootstrapFetchResult::Updated { payload: boot, etag }) => {
            if let Some(ref next_etag) = etag {
                if let Ok(mut guard) = bootstrap_etag.write() {
                    *guard = Some(next_etag.clone());
                }
            }
            if let Ok(mut p_guard) = payload.write() {
                maple_auth::apply_bootstrap_to_mod_payload(&mut p_guard, &boot);
            }
            if let Some(cb) = on_bootstrap_update {
                cb(&boot, etag.as_deref());
            }
        }
        Ok(maple_auth::ModBootstrapFetchResult::NotModified) => {}
        Err(err) if err.is_auth_failure() => {
            let renewed = resolve_mod_token(
                payload,
                mod_token,
                mod_token_expires_at,
                on_mod_token_refresh,
                Some(tok),
            );
            if let Some(ref fresh_tok) = renewed {
                if fresh_tok != tok {
                    if let Ok(maple_auth::ModBootstrapFetchResult::Updated { payload: boot, etag }) =
                        maple_auth::fetch_mod_bootstrap_with_etag_err(
                            backend_base,
                            Some(fresh_tok.as_str()),
                            cur_etag.as_deref(),
                        )
                    {
                        if let Some(ref next_etag) = etag {
                            if let Ok(mut guard) = bootstrap_etag.write() {
                                *guard = Some(next_etag.clone());
                            }
                        }
                        if let Ok(mut p_guard) = payload.write() {
                            maple_auth::apply_bootstrap_to_mod_payload(&mut p_guard, &boot);
                        }
                        if let Some(cb) = on_bootstrap_update {
                            cb(&boot, etag.as_deref());
                        }
                    }
                }
            } else {
                if let Ok(mut guard) = bootstrap_etag.write() {
                    *guard = None;
                }
            }
        }
        Err(_) => {}
    }
}

fn resolve_mod_token(
    payload: &Arc<RwLock<ModIdentityPayload>>,
    mod_token: &Arc<RwLock<Option<String>>>,
    mod_token_expires_at: &Arc<RwLock<Option<u64>>>,
    on_mod_token_refresh: Option<&ModTokenRefreshCallback>,
    rejected_token: Option<&str>,
) -> Option<String> {
    let signed_in = payload.read().map(|p| p.signed_in).unwrap_or(false);
    if !signed_in {
        clear_mod_token_and_fail_closed(payload, mod_token, mod_token_expires_at, false);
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
            clear_mod_token_and_fail_closed(payload, mod_token, mod_token_expires_at, false);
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
            clear_mod_token_and_fail_closed(payload, mod_token, mod_token_expires_at, true);
            None
        }
        ModTokenRefreshDecision::Unavailable => {
            if rejected_token.is_some() {
                clear_mod_token_and_fail_closed(payload, mod_token, mod_token_expires_at, false);
                return None;
            }
            match (&cur_tok, cur_exp) {
                (Some(tok), Some(exp)) if !tok.is_empty() && now < exp => Some(tok.clone()),
                _ => None,
            }
        }
    }
}

#[allow(clippy::too_many_arguments)]
fn handle_client(
    mut stream: TcpStream,
    bound_port: u16,
    expected_token: &str,
    payload: &Arc<RwLock<ModIdentityPayload>>,
    backend_base: &str,
    mod_token: &Arc<RwLock<Option<String>>>,
    mod_token_expires_at: &Arc<RwLock<Option<u64>>>,
    bootstrap_etag: &Arc<RwLock<Option<String>>>,
    sync_bootstrap: bool,
    asset_cache_dir: Option<&PathBuf>,
    on_server_update: Option<&ServerUpdateCallback>,
    on_mod_token_refresh: Option<&ModTokenRefreshCallback>,
    on_bootstrap_update: Option<&ModBootstrapUpdateCallback>,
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
            write_response(&mut stream, "413 Payload Too Large", r#"{"error":"payload_too_large"}"#);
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
                "content-length" => {
                    content_length = val.trim().parse::<usize>().unwrap_or(0).min(MAX_REQUEST_BYTES);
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
        write_response(&mut stream, "405 Method Not Allowed", r#"{"error":"method_not_allowed"}"#);
        return;
    }
    if forbidden_browser_header {
        write_response(&mut stream, "403 Forbidden", r#"{"error":"cross_origin_forbidden"}"#);
        return;
    }
    if duplicate_host || !is_allowed_loopback_host(host_header.as_deref(), bound_port) {
        write_response(&mut stream, "403 Forbidden", r#"{"error":"invalid_host"}"#);
        return;
    }

    let presented = auth_header
        .as_deref()
        .and_then(|v| v.strip_prefix("Bearer ").or_else(|| v.strip_prefix("bearer ")))
        .map(str::trim)
        .unwrap_or("");
    if !constant_time_eq(presented.as_bytes(), expected_token.as_bytes()) {
        write_response(&mut stream, "401 Unauthorized", r#"{"error":"unauthorized"}"#);
        return;
    }

    let mut body = vec![0u8; content_length];
    if content_length > 0 && reader.read_exact(&mut body).is_err() {
        write_response(&mut stream, "400 Bad Request", r#"{"error":"bad_body"}"#);
        return;
    }

    match (method, path) {
        ("GET", "/v1/session") => {
            let resolved_tok = resolve_mod_token(
                payload,
                mod_token,
                mod_token_expires_at,
                on_mod_token_refresh,
                None,
            );
            if sync_bootstrap {
                sync_mod_bootstrap_in_bridge(
                    backend_base,
                    payload,
                    mod_token,
                    mod_token_expires_at,
                    bootstrap_etag,
                    on_mod_token_refresh,
                    on_bootstrap_update,
                    resolved_tok.as_deref(),
                );
            }
            let json = payload
                .read()
                .ok()
                .and_then(|p| serde_json::to_string(&*p).ok())
                .unwrap_or_else(|| "{}".to_string());
            write_response(&mut stream, "200 OK", &json);
        }
        ("POST", "/v1/verified-players") => {
            let req: VerifiedLookupBody = match serde_json::from_slice(&body) {
                Ok(v) => v,
                Err(_) => {
                    write_response(&mut stream, "400 Bad Request", r#"{"error":"invalid_json"}"#);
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
            if !normalized_uuids.is_empty() {
                let live_mod_token = resolve_mod_token(
                    payload,
                    mod_token,
                    mod_token_expires_at,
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
                                on_mod_token_refresh,
                                Some(tok.as_str()),
                            );
                            if let Some(ref fresh_tok) = renewed {
                                if fresh_tok != tok {
                                    if let Ok(res) = maple_auth::lookup_verified_players_err(
                                        backend_base,
                                        Some(fresh_tok.as_str()),
                                        &normalized_uuids,
                                    ) {
                                        remote_result = Some(res);
                                    }
                                }
                            }
                        }
                        Err(_) => {}
                    }
                }
            }

            let snap_payload = payload.read().ok().map(|p| p.clone());
            let still_signed_in = snap_payload.as_ref().map(|p| p.signed_in).unwrap_or(false);
            let mut verified: Vec<String> = Vec::new();
            let mut players: HashMap<String, ModVerifiedPlayerInfo> = HashMap::new();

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
                                        rank: local.rank.clone(),
                                        primary_role: local.primary_role.clone(),
                                        maple_icon: local.maple_icon.clone(),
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
                            existing.replace('-', "").eq_ignore_ascii_case(&u.replace('-', ""))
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
                "players": players,
            })
            .to_string();
            write_response(&mut stream, "200 OK", &out);
        }
        ("POST", "/v1/server") => {
            let req: ServerUpdateBody = match serde_json::from_slice(&body) {
                Ok(v) => v,
                Err(_) => {
                    write_response(&mut stream, "400 Bad Request", r#"{"error":"invalid_json"}"#);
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
        ("GET", "/v1/cosmetic-asset") => {
            let Ok(parsed_target) = reqwest::Url::parse(&format!("http://127.0.0.1{raw_target}")) else {
                write_response(&mut stream, "400 Bad Request", r#"{"error":"invalid_query","code":"VALIDATION_ERROR","status":400}"#);
                return;
            };
            let mut asset_url: Option<String> = None;
            let mut sha256: Option<String> = None;
            let mut kind: Option<String> = None;
            for (k, v) in parsed_target.query_pairs() {
                match k.as_ref() {
                    "url" => asset_url = Some(v.into_owned()),
                    "sha256" => sha256 = Some(v.into_owned()),
                    "kind" => kind = Some(v.into_owned()),
                    _ => {}
                }
            }
            let Some(clean_url) = asset_url.map(|s| s.trim().to_string()).filter(|s| !s.is_empty()) else {
                write_response(&mut stream, "400 Bad Request", r#"{"error":"Missing cosmetic asset URL.","code":"VALIDATION_ERROR","status":400}"#);
                return;
            };
            let require_bbmodel = kind
                .as_deref()
                .map(|k| k.trim().eq_ignore_ascii_case("bbmodel") || k.trim().eq_ignore_ascii_case("model"))
                .unwrap_or_else(|| {
                    clean_url.to_ascii_lowercase().contains(".bbmodel")
                        || clean_url.to_ascii_lowercase().contains("/model")
                });
            let approved_hosts = payload
                .read()
                .ok()
                .map(|p| p.approved_cdn_hosts.clone())
                .unwrap_or_default();
            let cache_ref = asset_cache_dir.map(PathBuf::as_path);
            let live_mod_token = resolve_mod_token(
                payload,
                mod_token,
                mod_token_expires_at,
                on_mod_token_refresh,
                None,
            );
            let mut result = maple_auth::fetch_verified_cosmetic_asset_cached(
                cache_ref,
                &clean_url,
                &approved_hosts,
                sha256.as_deref(),
                live_mod_token.as_deref(),
                require_bbmodel,
            );
            if let Err(ref err) = result {
                if err.status == Some(401) {
                    if let Some(ref old_tok) = live_mod_token {
                        let renewed = resolve_mod_token(
                            payload,
                            mod_token,
                            mod_token_expires_at,
                            on_mod_token_refresh,
                            Some(old_tok.as_str()),
                        );
                        if let Some(ref fresh_tok) = renewed {
                            if fresh_tok != old_tok {
                                result = maple_auth::fetch_verified_cosmetic_asset_cached(
                                    cache_ref,
                                    &clean_url,
                                    &approved_hosts,
                                    sha256.as_deref(),
                                    Some(fresh_tok.as_str()),
                                    require_bbmodel,
                                );
                            }
                        }
                    }
                }
            }
            match result {
                Ok((bytes, actual_sha, content_type)) => {
                    let ct = if require_bbmodel {
                        "application/json"
                    } else {
                        content_type.as_deref().unwrap_or("image/png")
                    };
                    write_binary_response(&mut stream, "200 OK", ct, Some(&actual_sha), &bytes);
                }
                Err(err) => {
                    let (status_line, err_json) = maple_social::maple_api_error_to_http_response(&err);
                    write_response(&mut stream, status_line, &err_json);
                }
            }
        }
        _ if path.starts_with("/v1/social/") => {
            let req_method = match method {
                "GET" => reqwest::Method::GET,
                "POST" => reqwest::Method::POST,
                "PATCH" => reqwest::Method::PATCH,
                "DELETE" => reqwest::Method::DELETE,
                _ => {
                    write_response(&mut stream, "405 Method Not Allowed", r#"{"error":"Method not allowed.","code":"METHOD_NOT_ALLOWED","status":405}"#);
                    return;
                }
            };
            let rel = raw_target.strip_prefix("/v1/social").unwrap_or("");
            let Some(live_tok) = resolve_mod_token(
                payload,
                mod_token,
                mod_token_expires_at,
                on_mod_token_refresh,
                None,
            ) else {
                write_response(
                    &mut stream,
                    "401 Unauthorized",
                    r#"{"error":"Sign in with Maple to use Friends & Chat.","code":"UNAUTHORIZED","status":401}"#,
                );
                return;
            };
            let mut result = maple_social::proxy_social_raw(
                backend_base,
                Some(live_tok.as_str()),
                req_method.clone(),
                rel,
                Some(&body),
            );
            if let Err(ref err) = result {
                if err.status == Some(401) {
                    let renewed = resolve_mod_token(
                        payload,
                        mod_token,
                        mod_token_expires_at,
                        on_mod_token_refresh,
                        Some(live_tok.as_str()),
                    );
                    if let Some(ref fresh_tok) = renewed {
                        if fresh_tok != &live_tok {
                            result = maple_social::proxy_social_raw(
                                backend_base,
                                Some(fresh_tok.as_str()),
                                req_method,
                                rel,
                                Some(&body),
                            );
                        }
                    }
                }
            }
            match result {
                Ok((status_code, json_body)) => {
                    write_response(&mut stream, http_status_phrase(status_code), &json_body);
                }
                Err(err) => {
                    let (status_line, err_json) = maple_social::maple_api_error_to_http_response(&err);
                    write_response(&mut stream, status_line, &err_json);
                }
            }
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
    start_with_bootstrap_callbacks(
        initial_payload,
        backend_base,
        mod_token,
        mod_token_expires_at,
        false,
        None,
        on_server_update,
        on_mod_token_refresh,
        None,
    )
}

#[allow(clippy::too_many_arguments)]
pub fn start_with_bootstrap_callbacks(
    initial_payload: ModIdentityPayload,
    backend_base: String,
    mod_token: Option<String>,
    mod_token_expires_at: Option<u64>,
    sync_bootstrap: bool,
    initial_bootstrap_etag: Option<String>,
    on_server_update: Option<ServerUpdateCallback>,
    on_mod_token_refresh: Option<ModTokenRefreshCallback>,
    on_bootstrap_update: Option<ModBootstrapUpdateCallback>,
) -> Result<BridgeHandle, String> {
    start_with_bootstrap_and_cache(
        initial_payload,
        backend_base,
        mod_token,
        mod_token_expires_at,
        sync_bootstrap,
        initial_bootstrap_etag,
        None,
        on_server_update,
        on_mod_token_refresh,
        on_bootstrap_update,
    )
}

#[allow(clippy::too_many_arguments)]
pub fn start_with_bootstrap_and_cache(
    initial_payload: ModIdentityPayload,
    backend_base: String,
    mod_token: Option<String>,
    mod_token_expires_at: Option<u64>,
    sync_bootstrap: bool,
    initial_bootstrap_etag: Option<String>,
    asset_cache_dir: Option<PathBuf>,
    on_server_update: Option<ServerUpdateCallback>,
    on_mod_token_refresh: Option<ModTokenRefreshCallback>,
    on_bootstrap_update: Option<ModBootstrapUpdateCallback>,
) -> Result<BridgeHandle, String> {
    let token = generate_bearer_token()?;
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
    let etag_slot = Arc::new(RwLock::new(initial_bootstrap_etag));
    let etag_slot_ref = etag_slot.clone();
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
                    let etag_c = etag_slot_ref.clone();
                    let cache_c = asset_cache_dir.clone();
                    let server_cb_c = on_server_update.clone();
                    let refresh_cb_c = on_mod_token_refresh.clone();
                    let boot_cb_c = on_bootstrap_update.clone();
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
                            &etag_c,
                            sync_bootstrap,
                            cache_c.as_ref(),
                            server_cb_c.as_ref(),
                            refresh_cb_c.as_ref(),
                            boot_cb_c.as_ref(),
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
    });

    Ok(BridgeHandle {
        url: format!("http://127.0.0.1:{port}"),
        port,
        token,
        payload,
        mod_token: token_slot,
        mod_token_expires_at: exp_slot,
        bootstrap_etag: etag_slot,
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
            rank: Some("development".to_string()),
            primary_role: None,
            maple_icon: None,
            equipped_badge: None,
            badges: vec![MapleBadgeInfo {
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
            }],
            cosmetics: vec![MapleCosmeticItem {
                id: "cape-1".to_string(),
                cosmetic_id: Some("cape-1".to_string()),
                kind: "cloaks".to_string(),
                name: "Maple Cape".to_string(),
                cosmetic_name: Some("Maple Cape".to_string()),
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
            }],
            verified_uuids: vec!["01234567-89ab-cdef-0123-456789abcdef".to_string()],
            token_scope: Some("mod".to_string()),
            scopes: vec!["mod:read".to_string()],
            features: HashMap::new(),
            approved_cdn_hosts: vec!["cdn.mapleclient.net".to_string()],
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
        let handle = start(sample_payload(), "https://mapleclient.net/api/v1".into(), None).unwrap();
        let client = reqwest::blocking::Client::new();

        let unauth = client.get(format!("{}/v1/session", handle.url)).send().unwrap();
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
        let handle = start(sample_payload(), "https://mapleclient.net/api/v1".into(), None).unwrap();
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
        assert!(!r1.to_ascii_lowercase().contains("access-control-allow-origin"));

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
            let body = r##"{"verifiedUuids":["aaaaaaaa000011112222333344445555"],"players":{"aaaaaaaa000011112222333344445555":{"minecraftUuid":"aaaaaaaa000011112222333344445555","username":"PartnerUser","mapleVerified":true,"maplePlusActive":false,"badges":[{"id":"creator_partner","name":"Creator Partner","category":"partner","colorHex":"#A855F7","colorToken":"purple","iconKey":"video","priority":60,"source":"admin_grant","equipped":true}],"equippedCosmetics":[]}}}"##;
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
        let buddy = parsed.players.get("aaaaaaaa000011112222333344445555").unwrap();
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
                    let body = r##"{"verifiedUuids":["bbbbbbbb000011112222333344445555"],"players":{"bbbbbbbb000011112222333344445555":{"minecraftUuid":"bbbbbbbb000011112222333344445555","username":"RenewedBuddy","mapleVerified":true,"maplePlusActive":true,"badges":[{"id":"maple_team","name":"Maple Team","category":"staff","colorHex":"#22C55E","colorToken":"green","iconKey":"leaf","priority":50,"source":"system_role","equipped":true}],"equippedCosmetics":[]}}}"##;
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
        let buddy = parsed.players.get("bbbbbbbb000011112222333344445555").unwrap();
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
    fn bridge_syncs_mod_bootstrap_with_etag_304_and_renews_on_401() {
        let mock_backend = TcpListener::bind("127.0.0.1:0").unwrap();
        let mock_port = mock_backend.local_addr().unwrap().port();
        let srv = std::thread::spawn(move || {
            for i in 0..4 {
                let (mut stream, _) = mock_backend.accept().unwrap();
                let mut reader = BufReader::new(&stream);
                let mut req_line = String::new();
                let _ = reader.read_line(&mut req_line);
                assert!(req_line.starts_with("GET /client/mod/bootstrap"));
                let mut auth = String::new();
                let mut if_none_match = String::new();
                loop {
                    let mut h = String::new();
                    if reader.read_line(&mut h).is_err() || h.trim().is_empty() {
                        break;
                    }
                    if let Some((k, v)) = h.split_once(':') {
                        let key = k.trim();
                        if key.eq_ignore_ascii_case("authorization") {
                            auth = v.trim().to_string();
                        } else if key.eq_ignore_ascii_case("if-none-match") {
                            if_none_match = v.trim().to_string();
                        }
                    }
                }
                match i {
                    0 => {
                        assert_eq!(auth, "Bearer mpl_md_boot_1");
                        let body = r#"{"minecraftUuid":"01234567-89ab-cdef-0123-456789abcdef","username":"BootSynced","mapleVerified":true,"tokenScope":"mod","scopes":["mod:read"],"maplePlus":{"active":true,"expiresAtIso":"2099-01-01T00:00:00Z"},"badges":[],"equippedCosmetics":[{"id":"cloak-3d","kind":"cloaks","name":"3D Autumn Cloak","modelFormat":"bbmodel","assetVersion":"v4","modelUrl":"https://cdn.mapleclient.net/cloak-3d.bbmodel","modelSha256":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"}],"features":{"cosmetics3d":true},"approvedCdnHosts":["cdn.mapleclient.net"],"syncedAtIso":"2026-12-11T15:00:00Z"}"#;
                        let resp = format!(
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nETag: \"boot-e1\"\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                            body.len()
                        );
                        let _ = stream.write_all(resp.as_bytes());
                    }
                    1 => {
                        assert_eq!(auth, "Bearer mpl_md_boot_1");
                        assert_eq!(if_none_match, "\"boot-e1\"");
                        let _ = stream.write_all(
                            b"HTTP/1.1 304 Not Modified\r\nETag: \"boot-e1\"\r\nConnection: close\r\n\r\n",
                        );
                    }
                    2 => {
                        assert_eq!(auth, "Bearer mpl_md_boot_1");
                        let body = r#"{"error":"expired mod token","code":"UNAUTHORIZED","status":401}"#;
                        let resp = format!(
                            "HTTP/1.1 401 Unauthorized\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                            body.len()
                        );
                        let _ = stream.write_all(resp.as_bytes());
                    }
                    _ => {
                        assert_eq!(auth, "Bearer mpl_md_boot_2");
                        let body = r#"{"minecraftUuid":"01234567-89ab-cdef-0123-456789abcdef","username":"BootRotated","mapleVerified":true,"tokenScope":"mod","scopes":["mod:read"],"maplePlus":{"active":true},"badges":[],"equippedCosmetics":[],"features":{"cosmetics3d":true},"approvedCdnHosts":["cdn.mapleclient.net"],"syncedAtIso":"2026-12-11T15:05:00Z"}"#;
                        let resp = format!(
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nETag: \"boot-e2\"\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                            body.len()
                        );
                        let _ = stream.write_all(resp.as_bytes());
                    }
                }
            }
        });

        let now = maple_auth::now_unix_secs();
        let rotated = Arc::new(AtomicUsize::new(0));
        let rotated_cb = rotated.clone();
        let cb: ModTokenRefreshCallback = Arc::new(move |rejected| {
            assert_eq!(rejected, Some("mpl_md_boot_1"));
            rotated_cb.fetch_add(1, Ordering::SeqCst);
            ModTokenRefreshDecision::Ready {
                token: "mpl_md_boot_2".to_string(),
                expires_at_epoch: maple_auth::now_unix_secs() + 900,
                payload: None,
            }
        });

        let handle = start_with_bootstrap_callbacks(
            sample_payload(),
            format!("http://127.0.0.1:{mock_port}"),
            Some("mpl_md_boot_1".into()),
            Some(now + 600),
            true,
            None,
            None,
            Some(cb),
            None,
        )
        .unwrap();

        let client = reqwest::blocking::Client::new();
        // 1st poll: 200 OK updates cosmetics/features/username
        let r1 = client
            .get(format!("{}/v1/session", handle.url))
            .bearer_auth(&handle.token)
            .send()
            .unwrap();
        let text1 = r1.text().unwrap();
        assert!(!text1.contains("mpl_md_"));
        assert!(!text1.contains("mpl_la_"));
        let p1: ModIdentityPayload = serde_json::from_str(&text1).unwrap();
        assert_eq!(p1.username.as_deref(), Some("BootSynced"));
        assert_eq!(p1.features.get("cosmetics3d"), Some(&true));
        assert_eq!(p1.cosmetics[0].id, "cloak-3d");

        // 2nd poll: 304 Not Modified preserves previous payload
        let p2: ModIdentityPayload = client
            .get(format!("{}/v1/session", handle.url))
            .bearer_auth(&handle.token)
            .send()
            .unwrap()
            .json()
            .unwrap();
        assert_eq!(p2.username.as_deref(), Some("BootSynced"));
        assert_eq!(p2.cosmetics[0].id, "cloak-3d");

        // 3rd poll: server returns 401 -> reactive mod-token renewal -> single retry returns 200 OK
        let p3: ModIdentityPayload = client
            .get(format!("{}/v1/session", handle.url))
            .bearer_auth(&handle.token)
            .send()
            .unwrap()
            .json()
            .unwrap();
        assert_eq!(p3.username.as_deref(), Some("BootRotated"));
        assert!(p3.cosmetics.is_empty());
        assert_eq!(rotated.load(Ordering::SeqCst), 1);

        handle.stop();
        srv.join().unwrap();
    }

    #[test]
    fn clear_bootstrap_etag_resets_cached_etag() {
        let handle = start_with_bootstrap_callbacks(
            sample_payload(),
            "https://mapleclient.net/api/v1".into(),
            Some("mpl_md_1".into()),
            Some(maple_auth::now_unix_secs() + 600),
            false,
            Some("\"boot-old\"".into()),
            None,
            None,
            None,
        )
        .unwrap();
        assert_eq!(handle.bootstrap_etag.read().unwrap().as_deref(), Some("\"boot-old\""));
        handle.clear_bootstrap_etag();
        assert!(handle.bootstrap_etag.read().unwrap().is_none());
        handle.stop();
    }

    #[test]
    fn bridge_proxies_social_with_401_renewal_and_preserves_429_rate_limit() {
        let mock_backend = TcpListener::bind("127.0.0.1:0").unwrap();
        let mock_port = mock_backend.local_addr().unwrap().port();
        let srv = std::thread::spawn(move || {
            for i in 0..3 {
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
                match i {
                    0 => {
                        assert!(req_line.starts_with("GET /client/social/friends "));
                        assert_eq!(auth, "Bearer mpl_md_old");
                        let body = r#"{"error":"expired","code":"UNAUTHORIZED","status":401}"#;
                        let resp = format!(
                            "HTTP/1.1 401 Unauthorized\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                            body.len()
                        );
                        let _ = stream.write_all(resp.as_bytes());
                    }
                    1 => {
                        assert!(req_line.starts_with("GET /client/social/friends "));
                        assert_eq!(auth, "Bearer mpl_md_fresh");
                        let body = r#"{"friends":[],"count":0}"#;
                        let resp = format!(
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                            body.len()
                        );
                        let _ = stream.write_all(resp.as_bytes());
                    }
                    _ => {
                        assert!(req_line.starts_with("POST /client/social/conversations/dm_1/messages"));
                        assert_eq!(auth, "Bearer mpl_md_fresh");
                        let body = r#"{"error":"Too many requests","code":"RATE_LIMITED","status":429,"retryAfterSeconds":15}"#;
                        let resp = format!(
                            "HTTP/1.1 429 Too Many Requests\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                            body.len()
                        );
                        let _ = stream.write_all(resp.as_bytes());
                    }
                }
            }
        });

        let now = maple_auth::now_unix_secs();
        let cb: ModTokenRefreshCallback = Arc::new(|rejected| {
            assert_eq!(rejected, Some("mpl_md_old"));
            ModTokenRefreshDecision::Ready {
                token: "mpl_md_fresh".to_string(),
                expires_at_epoch: maple_auth::now_unix_secs() + 900,
                payload: None,
            }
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
        let r1 = client
            .get(format!("{}/v1/social/friends", handle.url))
            .bearer_auth(&handle.token)
            .send()
            .unwrap();
        assert_eq!(r1.status().as_u16(), 200);
        assert_eq!(r1.text().unwrap(), r#"{"friends":[],"count":0}"#);

        let r2 = client
            .post(format!("{}/v1/social/conversations/dm_1/messages", handle.url))
            .bearer_auth(&handle.token)
            .json(&serde_json::json!({ "body": "hello" }))
            .send()
            .unwrap();
        assert_eq!(r2.status().as_u16(), 429);
        let text2 = r2.text().unwrap();
        assert!(text2.contains("RATE_LIMITED"));
        assert!(text2.contains("\"retryAfterSeconds\":15"));

        handle.stop();
        srv.join().unwrap();
    }

    #[test]
    fn bridge_serves_verified_png_asset_and_rejects_gif() {
        let png_bytes: Vec<u8> = vec![
            0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, b'I', b'H', b'D', b'R',
            0x00, 0x00, 0x00, 0x40, 0x00, 0x00, 0x00, 0x20,
            8, 6, 0, 0, 0, 0, 0, 0, 0,
        ];
        let expected_sha = maple_auth::sha256_hex_lowercase(&png_bytes);
        let mock_backend = TcpListener::bind("127.0.0.1:0").unwrap();
        let mock_port = mock_backend.local_addr().unwrap().port();
        let png_clone = png_bytes.clone();
        let srv = std::thread::spawn(move || {
            for i in 0..2 {
                let (mut stream, _) = mock_backend.accept().unwrap();
                let mut reader = BufReader::new(&stream);
                let mut req_line = String::new();
                let _ = reader.read_line(&mut req_line);
                loop {
                    let mut h = String::new();
                    if reader.read_line(&mut h).is_err() || h.trim().is_empty() {
                        break;
                    }
                }
                if i == 0 {
                    let head = format!(
                        "HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                        png_clone.len()
                    );
                    let _ = stream.write_all(head.as_bytes());
                    let _ = stream.write_all(&png_clone);
                } else {
                    let gif = b"GIF89a\x01\x00\x01\x00\x80\x00\x00";
                    let head = format!(
                        "HTTP/1.1 200 OK\r\nContent-Type: image/gif\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                        gif.len()
                    );
                    let _ = stream.write_all(head.as_bytes());
                    let _ = stream.write_all(gif);
                }
            }
        });

        let handle = start(sample_payload(), format!("http://127.0.0.1:{mock_port}"), None).unwrap();
        let client = reqwest::blocking::Client::new();

        let ok_url = format!("http://127.0.0.1:{mock_port}/cape.png");
        let r1 = client
            .get(format!("{}/v1/cosmetic-asset", handle.url))
            .bearer_auth(&handle.token)
            .query(&[("url", ok_url.as_str()), ("sha256", expected_sha.as_str()), ("kind", "png")])
            .send()
            .unwrap();
        assert_eq!(r1.status().as_u16(), 200);
        assert_eq!(
            r1.headers()
                .get("X-Maple-Asset-Sha256")
                .and_then(|v| v.to_str().ok()),
            Some(expected_sha.as_str())
        );
        assert_eq!(r1.bytes().unwrap().as_ref(), png_bytes.as_slice());

        let gif_url = format!("http://127.0.0.1:{mock_port}/bad.gif");
        let r2 = client
            .get(format!("{}/v1/cosmetic-asset", handle.url))
            .bearer_auth(&handle.token)
            .query(&[("url", gif_url.as_str()), ("kind", "png")])
            .send()
            .unwrap();
        assert_eq!(r2.status().as_u16(), 502);

        handle.stop();
        srv.join().unwrap();
    }
}
