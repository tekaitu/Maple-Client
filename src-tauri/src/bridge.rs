//! Ephemeral loopback (`127.0.0.1`) HTTP IPC bridge between Maple Launcher and Maple Core.
//!
//! Security rules:
//! * Listens strictly on loopback `127.0.0.1:0` (OS-assigned ephemeral port).
//! * Requires a freshly generated 256-bit random Bearer token on every request.
//! * Passed to Minecraft solely via child-process environment variables (`MAPLE_BRIDGE_URL`,
//!   `MAPLE_BRIDGE_TOKEN`), never command-line arguments and never written to launch logs.
//! * Automatically stops when the game session ends or the user clicks Stop.

use crate::discord;
use crate::maple_auth::{self, ModIdentityPayload};
use serde::Deserialize;
use std::collections::HashSet;
use std::io::{BufRead, BufReader, Read, Write};
use std::net::{TcpListener, TcpStream};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex, RwLock};
use std::thread::JoinHandle;
use std::time::Duration;

const MAX_REQUEST_BYTES: usize = 32 * 1024;
pub type ServerUpdateCallback = Arc<dyn Fn(Option<String>) + Send + Sync>;

pub struct BridgeHandle {
    pub url: String,
    pub token: String,
    payload: Arc<RwLock<ModIdentityPayload>>,
    stop: Arc<AtomicBool>,
    worker: Option<JoinHandle<()>>,
}

impl std::fmt::Debug for BridgeHandle {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("BridgeHandle")
            .field("url", &self.url)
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

fn write_response(stream: &mut TcpStream, status: &str, body: &str) {
    let resp = format!(
        "HTTP/1.1 {status}\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n{body}",
        body.len()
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
#[serde(rename_all = "camelCase")]
struct ServerUpdateBody {
    server_address: Option<String>,
}

fn handle_client(
    mut stream: TcpStream,
    expected_token: &str,
    payload: &Arc<RwLock<ModIdentityPayload>>,
    backend_base: &str,
    backend_access_token: Option<&str>,
    on_server_update: Option<&ServerUpdateCallback>,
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
    let path = parts.next().unwrap_or("");

    let mut auth_header: Option<String> = None;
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
            if lower == "authorization" {
                auth_header = Some(val.trim().to_string());
            } else if lower == "content-length" {
                content_length = val.trim().parse::<usize>().unwrap_or(0).min(MAX_REQUEST_BYTES);
            }
        }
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
            let local_known: HashSet<String> = payload
                .read()
                .map(|p| p.verified_uuids.iter().map(|s| s.to_ascii_lowercase()).collect())
                .unwrap_or_default();

            let mut verified: Vec<String> = req
                .uuids
                .iter()
                .filter(|u| local_known.contains(&u.trim().to_ascii_lowercase()))
                .cloned()
                .collect();

            if let Ok(remote) = maple_auth::query_verified_players(backend_base, backend_access_token, &req.uuids) {
                for u in remote {
                    if !verified.iter().any(|existing| existing.eq_ignore_ascii_case(&u)) {
                        verified.push(u);
                    }
                }
            }
            let out = serde_json::json!({ "verifiedUuids": verified }).to_string();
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
        _ => write_response(&mut stream, "404 Not Found", r#"{"error":"not_found"}"#),
    }
}

pub fn start(
    initial_payload: ModIdentityPayload,
    backend_base: String,
    backend_access_token: Option<String>,
) -> Result<BridgeHandle, String> {
    start_with_server_callback(initial_payload, backend_base, backend_access_token, None)
}

pub fn start_with_server_callback(
    initial_payload: ModIdentityPayload,
    backend_base: String,
    backend_access_token: Option<String>,
    on_server_update: Option<ServerUpdateCallback>,
) -> Result<BridgeHandle, String> {
    let token = generate_bearer_token()?;
    let listener = TcpListener::bind("127.0.0.1:0")
        .map_err(|e| format!("Could not start local Maple IPC bridge: {e}"))?;
    let addr = listener
        .local_addr()
        .map_err(|e| format!("Could not read bridge socket address: {e}"))?;
    listener
        .set_nonblocking(true)
        .map_err(|e| format!("Could not configure local Maple IPC bridge: {e}"))?;

    let payload = Arc::new(RwLock::new(initial_payload));
    let payload_ref = payload.clone();
    let stop = Arc::new(AtomicBool::new(false));
    let stop_ref = stop.clone();
    let expected = token.clone();

    let worker = std::thread::spawn(move || {
        while !stop_ref.load(Ordering::SeqCst) {
            match listener.accept() {
                Ok((stream, _)) => {
                    let _ = stream.set_nonblocking(false);
                    handle_client(
                        stream,
                        &expected,
                        &payload_ref,
                        &backend_base,
                        backend_access_token.as_deref(),
                        on_server_update.as_ref(),
                    );
                }
                Err(ref e) if e.kind() == std::io::ErrorKind::WouldBlock => {
                    std::thread::sleep(Duration::from_millis(80));
                }
                Err(_) => break,
            }
        }
    });

    Ok(BridgeHandle {
        url: format!("http://127.0.0.1:{}", addr.port()),
        token,
        payload,
        stop,
        worker: Some(worker),
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::maple_auth::MapleCosmeticItem;

    fn sample_payload() -> ModIdentityPayload {
        ModIdentityPayload {
            signed_in: true,
            account_id: Some("acct-1".to_string()),
            username: Some("MaplePlayer".to_string()),
            minecraft_uuid: Some("01234567-89ab-cdef-0123-456789abcdef".to_string()),
            verified_player: true,
            maple_plus: true,
            badge: "maple_plus".to_string(),
            cosmetics: vec![MapleCosmeticItem {
                id: "cape-1".to_string(),
                kind: "cape".to_string(),
                name: "Maple Cape".to_string(),
                equipped: true,
                texture_url: None,
            }],
            verified_uuids: vec!["01234567-89ab-cdef-0123-456789abcdef".to_string()],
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

        handle.stop();
    }
}
