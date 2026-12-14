//! Dynamic Minecraft server recognition & metadata resolution.
//!
//! Replaces small static allowlists with:
//! 1. Verified community server directory (`LunarClient/ServerMappings` CDN `servers.json`),
//!    cached in memory and on disk (no API key, no HTML scraping).
//! 2. Standard DNS SRV (`_minecraft._tcp`) resolution and Minecraft Java Server List Ping
//!    (`servers::query`) for live status, MOTD, version, and custom server favicons.
//! 3. Documented public metadata APIs (`api.mcstatus.io/v2` and fallback `api.mcsrvstat.us/3`),
//!    with single-flight deduplication, result + negative caching, and 429 rate-limit backoff.
//!
//! Security & accuracy invariants:
//! * Never identifies a server solely from MOTD text or saved server-list names.
//! * Never scrapes NameMC HTML or uses undocumented endpoints.
//! * Rejects shared hosting wildcard matches so unrelated servers never collide.
//! * Never puts unverified favicons or raw data URIs into official Discord server slots.

use crate::discord::{GENERIC_MULTIPLAYER_IMAGE_KEY, sanitize_server_icon_url};
use crate::servers::{self, ServerStatus};
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::collections::{HashMap, HashSet};
use std::fs;
use std::net::IpAddr;
use std::path::{Path, PathBuf};
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant, SystemTime};

pub const DIRECTORY_URL: &str = "https://servermappings.lunarclientcdn.com/servers.json";
const DIRECTORY_FILE: &str = "server-directory.json";
const DIRECTORY_TTL: Duration = Duration::from_secs(6 * 60 * 60);
const DIRECTORY_ERROR_COOLDOWN: Duration = Duration::from_secs(60);

const POSITIVE_CACHE_TTL: Duration = Duration::from_secs(15 * 60);
const NEGATIVE_CACHE_TTL: Duration = Duration::from_secs(3 * 60);
const HTTP_TIMEOUT: Duration = Duration::from_secs(4);
const SLP_TIMEOUT: Duration = Duration::from_millis(2800);
const MAX_DIRECTORY_BYTES: usize = 8 * 1024 * 1024;
const MAX_JSON_BYTES: usize = 2 * 1024 * 1024;

/// Multi-tenant hosting suffixes where subdomain ownership is shared by unrelated servers.
const SHARED_HOST_SUFFIXES: &[&str] = &[
    "aternos.me",
    "exaroton.me",
    "falixsrv.me",
    "minefort.com",
    "minehut.gg",
    "playit.gg",
    "ngrok.io",
    "ngrok-free.app",
    "duckdns.org",
    "no-ip.com",
    "no-ip.org",
    "ddns.net",
    "mcserv.co",
    "apexmc.co",
    "shockbyte.com",
    "mcpro.co",
    "server.pro",
];

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct NormalizedServerTarget {
    pub host: String,
    pub port: Option<u16>,
    pub display_ip: String,
    pub lookup_key: String,
    pub is_ip: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DirectoryImages {
    #[serde(default)]
    pub logo: Option<String>,
    #[serde(rename = "logo-256", default)]
    pub logo_256: Option<String>,
    #[serde(rename = "logo-128", default)]
    pub logo_128: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DirectoryServerEntry {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub primary_address: Option<String>,
    #[serde(default)]
    pub addresses: Vec<String>,
    #[serde(default)]
    pub inactive: bool,
    #[serde(default)]
    pub images: Option<DirectoryImages>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ServerIdentity {
    pub address: String,
    pub host: String,
    pub port: Option<u16>,
    pub resolved_address: Option<String>,
    pub recognized: bool,
    pub server_name: Option<String>,
    pub canonical_host: Option<String>,
    /// Validated HTTPS icon URL safe for Discord Rich Presence (only when usable & verified).
    pub icon_url: Option<String>,
    /// Live data URI favicon returned by SLP / status API (never sent directly to Discord).
    pub favicon_data_url: Option<String>,
    pub has_usable_icon: bool,
    pub motd: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub motd_formatted: Option<String>,
    pub version: Option<String>,
    pub players_online: Option<u32>,
    pub players_max: Option<u32>,
    pub online: bool,
    pub source: String,
    /// Large image to render on Discord (`icon_url` if recognized + usable, else `GENERIC_MULTIPLAYER_IMAGE_KEY`).
    pub discord_large_image: String,
}

impl ServerIdentity {
    pub fn fallback(target: &NormalizedServerTarget, source: &str) -> Self {
        Self {
            address: target.display_ip.clone(),
            host: target.host.clone(),
            port: target.port,
            resolved_address: None,
            recognized: false,
            server_name: None,
            canonical_host: None,
            icon_url: None,
            favicon_data_url: None,
            has_usable_icon: false,
            motd: None,
            motd_formatted: None,
            version: None,
            players_online: None,
            players_max: None,
            online: false,
            source: source.to_string(),
            discord_large_image: GENERIC_MULTIPLAYER_IMAGE_KEY.to_string(),
        }
    }
}

/// Normalizes hostnames, IPv4, bracketed/raw IPv6, `minecraft://`, trailing DNS dots,
/// Java `host/ip:port` formatting, and custom ports (stripping default `:25565`).
pub fn normalize_server_target(raw: &str) -> Option<NormalizedServerTarget> {
    let mut trimmed = raw.trim();
    if trimmed.is_empty() || trimmed.len() > 255 || trimmed.chars().any(char::is_control) {
        return None;
    }
    if let Some(rest) = trimmed.strip_prefix("minecraft://") {
        trimmed = rest;
    } else if let Some(rest) = trimmed.strip_prefix("MINECRAFT://") {
        trimmed = rest;
    }
    trimmed = trimmed.trim().trim_end_matches('/');
    if trimmed.is_empty() || trimmed.contains("..") || trimmed.chars().any(char::is_whitespace) {
        return None;
    }

    // Handle Java InetSocketAddress strings like `/198.51.100.4:25566` or `play.example.com/198.51.100.4:25566`
    if let Some((left, right)) = trimmed.split_once('/') {
        if right.contains('/') {
            return None;
        }
        if left.is_empty() {
            trimmed = right;
        } else {
            // Preserve domain name from `left` while carrying any port suffix on `right`
            if let Some((_, port_str)) = right.rsplit_once(':') {
                if !left.contains(':') && port_str.parse::<u16>().is_ok() {
                    return normalize_server_target(&format!("{left}:{port_str}"));
                }
            }
            trimmed = left;
        }
    }

    let (raw_host, port, is_ipv6) = if trimmed.starts_with('[') {
        let end_bracket = trimmed.find(']')?;
        let inner = &trimmed[1..end_bracket];
        let rest = &trimmed[end_bracket + 1..];
        let port = if rest.is_empty() {
            None
        } else if let Some(p_str) = rest.strip_prefix(':') {
            let parsed = p_str.parse::<u16>().ok()?;
            if parsed == 0 {
                return None;
            }
            Some(parsed)
        } else {
            return None;
        };
        let ip: std::net::Ipv6Addr = inner.parse().ok()?;
        (format!("[{ip}]"), port, true)
    } else if let Ok(ip) = trimmed.parse::<std::net::Ipv6Addr>() {
        (format!("[{ip}]"), None, true)
    } else {
        let (h, p) = match trimmed.rsplit_once(':') {
            Some((h, p_str)) if !h.is_empty() && !h.contains(':') => {
                let parsed = p_str.parse::<u16>().ok()?;
                if parsed == 0 {
                    return None;
                }
                (h, Some(parsed))
            }
            Some(_) => return None,
            None => (trimmed, None),
        };
        (h.trim_end_matches('.').to_ascii_lowercase(), p, false)
    };

    if raw_host.is_empty() {
        return None;
    }
    if !is_ipv6 {
        if !raw_host
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'.' || b == b'-' || b == b'_')
            || raw_host.starts_with('.')
            || raw_host.starts_with('-')
        {
            return None;
        }
    }

    let is_ip = is_ipv6 || raw_host.parse::<IpAddr>().is_ok();
    let normalized_port = port.filter(|&p| p != 25565);
    let display_ip = match normalized_port {
        Some(p) => format!("{raw_host}:{p}"),
        None => raw_host.clone(),
    };
    Some(NormalizedServerTarget {
        host: raw_host,
        port: normalized_port,
        display_ip: display_ip.clone(),
        lookup_key: display_ip,
        is_ip,
    })
}

fn host_matches_domain(host: &str, domain: &str) -> bool {
    host == domain
        || (host.len() > domain.len()
            && host.ends_with(domain)
            && host.as_bytes()[host.len() - domain.len() - 1] == b'.')
}

fn is_shared_hosting_domain(domain: &str) -> bool {
    SHARED_HOST_SUFFIXES
        .iter()
        .any(|suffix| host_matches_domain(domain, suffix))
}

fn normalize_directory_logo_url(raw: &str) -> Option<String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return None;
    }
    let adjusted = if trimmed.starts_with("https://servermappings.lunarclientcdn.com/")
        && trimmed.contains("format=auto")
    {
        trimmed.replace("format=auto", "format=png")
    } else {
        trimmed.to_string()
    };
    sanitize_server_icon_url(&adjusted)
}

pub fn directory_logo_url(entry: &DirectoryServerEntry) -> Option<String> {
    let imgs = entry.images.as_ref()?;
    for candidate in [imgs.logo_256.as_deref(), imgs.logo.as_deref(), imgs.logo_128.as_deref()]
        .into_iter()
        .flatten()
    {
        if let Some(url) = normalize_directory_logo_url(candidate) {
            return Some(url);
        }
    }
    None
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct DirectoryMatch<'a> {
    pub entry: &'a DirectoryServerEntry,
    pub canonical_host: String,
    pub logo_url: Option<String>,
    pub specificity: u8,
}

fn match_single_target<'a>(
    target: &NormalizedServerTarget,
    directory: &'a [DirectoryServerEntry],
    base_bonus: u8,
) -> Option<DirectoryMatch<'a>> {
    let mut best: Option<DirectoryMatch<'a>> = None;

    for entry in directory {
        if entry.inactive || entry.name.trim().is_empty() {
            continue;
        }
        let candidates = entry
            .primary_address
            .iter()
            .chain(entry.addresses.iter())
            .filter_map(|addr| normalize_server_target(addr));

        let mut entry_best_score = 0u8;
        let mut explicit_ports_for_host = false;
        let mut matched_explicit_port = false;

        let candidate_list: Vec<NormalizedServerTarget> = candidates.collect();
        for cand in &candidate_list {
            if cand.host == target.host && cand.port.is_some() {
                explicit_ports_for_host = true;
                if cand.port == target.port {
                    matched_explicit_port = true;
                }
            }
        }
        if explicit_ports_for_host && !matched_explicit_port {
            // Directory registered this host with explicit custom port(s); don't cross-match a different port.
            continue;
        }

        for cand in &candidate_list {
            if cand.port.is_some() {
                if cand.host == target.host && cand.port == target.port {
                    entry_best_score = entry_best_score.max(4);
                }
                continue;
            }
            if target.port.is_some() {
                continue;
            }
            if cand.host == target.host {
                entry_best_score = entry_best_score.max(3);
            } else if !target.is_ip
                && !cand.is_ip
                && !is_shared_hosting_domain(&cand.host)
                && host_matches_domain(&target.host, &cand.host)
            {
                entry_best_score = entry_best_score.max(2);
            }
        }

        if entry_best_score == 0 {
            continue;
        }

        let total_score = entry_best_score.saturating_mul(10).saturating_add(base_bonus);
        let canonical = entry
            .primary_address
            .as_deref()
            .and_then(normalize_server_target)
            .map(|t| t.display_ip)
            .unwrap_or_else(|| target.display_ip.clone());

        let replace = match &best {
            None => true,
            Some(prev) => total_score > prev.specificity,
        };
        if replace {
            best = Some(DirectoryMatch {
                entry,
                canonical_host: canonical,
                logo_url: directory_logo_url(entry),
                specificity: total_score,
            });
        }
    }

    best
}

/// Matches a connected address (and optional verified SRV target) against directory entries.
/// Priority: exact `host:port` > exact `host` > verified domain suffix > SRV target match.
pub fn match_directory_server<'a>(
    target: &NormalizedServerTarget,
    directory: &'a [DirectoryServerEntry],
    srv_target: Option<&NormalizedServerTarget>,
) -> Option<DirectoryMatch<'a>> {
    if let Some(direct) = match_single_target(target, directory, 5) {
        return Some(direct);
    }
    if let Some(srv) = srv_target {
        if !srv.is_ip && !is_shared_hosting_domain(&srv.host) {
            return match_single_target(srv, directory, 0);
        }
    }
    None
}

#[derive(Debug, Clone, Default)]
pub struct ApiProbeResult {
    pub online: bool,
    pub motd: Option<String>,
    pub motd_formatted: Option<String>,
    pub version: Option<String>,
    pub players_online: Option<u32>,
    pub players_max: Option<u32>,
    pub favicon_data_url: Option<String>,
    pub srv_target: Option<NormalizedServerTarget>,
    pub source: &'static str,
    pub rate_limited_until: Option<Instant>,
}

pub fn parse_mcstatus_json(json: &Value) -> ApiProbeResult {
    let online = json.get("online").and_then(Value::as_bool).unwrap_or(false);
    let srv_target = json.get("srv_record").and_then(|srv| {
        let host = srv.get("host").and_then(Value::as_str)?.trim();
        let port = srv.get("port").and_then(Value::as_u64).and_then(|p| u16::try_from(p).ok());
        if host.is_empty() {
            return None;
        }
        let raw = match port {
            Some(p) if p != 25565 => format!("{host}:{p}"),
            _ => host.to_string(),
        };
        normalize_server_target(&raw)
    });
    let motd = json
        .get("motd")
        .and_then(|m| m.get("clean"))
        .and_then(Value::as_str)
        .map(|s| s.split_whitespace().collect::<Vec<_>>().join(" "))
        .filter(|s| !s.is_empty());
    let motd_formatted = json
        .get("motd")
        .and_then(|m| m.get("raw"))
        .and_then(Value::as_str)
        .map(|s| s.split_whitespace().collect::<Vec<_>>().join(" "))
        .filter(|s| !s.is_empty());
    let version = json
        .get("version")
        .and_then(|v| v.get("name_clean").or_else(|| v.get("name_raw")))
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_string);
    let players_online = json
        .get("players")
        .and_then(|p| p.get("online"))
        .and_then(Value::as_u64)
        .and_then(|n| u32::try_from(n).ok());
    let players_max = json
        .get("players")
        .and_then(|p| p.get("max"))
        .and_then(Value::as_u64)
        .and_then(|n| u32::try_from(n).ok());
    let favicon_data_url = json
        .get("icon")
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|s| s.starts_with("data:image/") && s.len() <= 400_000)
        .map(str::to_string);

    ApiProbeResult {
        online,
        motd,
        motd_formatted,
        version,
        players_online,
        players_max,
        favicon_data_url,
        srv_target,
        source: "mcstatus",
        rate_limited_until: None,
    }
}

pub fn parse_mcsrvstat_json(json: &Value) -> ApiProbeResult {
    let online = json.get("online").and_then(Value::as_bool).unwrap_or(false);
    let srv_target = json
        .get("hostname")
        .and_then(Value::as_str)
        .and_then(|h| {
            let port = json.get("port").and_then(Value::as_u64).and_then(|p| u16::try_from(p).ok());
            let raw = match port {
                Some(p) if p != 25565 => format!("{h}:{p}"),
                _ => h.to_string(),
            };
            normalize_server_target(&raw)
        });
    let motd = json
        .get("motd")
        .and_then(|m| m.get("clean"))
        .and_then(Value::as_array)
        .map(|lines| {
            lines
                .iter()
                .filter_map(Value::as_str)
                .flat_map(|line| line.split_whitespace())
                .collect::<Vec<_>>()
                .join(" ")
        })
        .filter(|s| !s.is_empty());
    let motd_formatted = json
        .get("motd")
        .and_then(|m| m.get("raw"))
        .and_then(Value::as_array)
        .map(|lines| {
            lines
                .iter()
                .filter_map(Value::as_str)
                .flat_map(|line| line.split_whitespace())
                .collect::<Vec<_>>()
                .join(" ")
        })
        .filter(|s| !s.is_empty());
    let version = json
        .get("version")
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_string);
    let players_online = json
        .get("players")
        .and_then(|p| p.get("online"))
        .and_then(Value::as_u64)
        .and_then(|n| u32::try_from(n).ok());
    let players_max = json
        .get("players")
        .and_then(|p| p.get("max"))
        .and_then(Value::as_u64)
        .and_then(|n| u32::try_from(n).ok());
    let favicon_data_url = json
        .get("icon")
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|s| s.starts_with("data:image/") && s.len() <= 400_000)
        .map(str::to_string);

    ApiProbeResult {
        online,
        motd,
        motd_formatted,
        version,
        players_online,
        players_max,
        favicon_data_url,
        srv_target,
        source: "mcsrvstat",
        rate_limited_until: None,
    }
}

fn http_client() -> Result<reqwest::blocking::Client, String> {
    reqwest::blocking::Client::builder()
        .user_agent(concat!("MapleClient-Launcher/", env!("CARGO_PKG_VERSION")))
        .connect_timeout(Duration::from_secs(3))
        .timeout(HTTP_TIMEOUT)
        .build()
        .map_err(|e| format!("Could not start HTTP client: {e}"))
}

fn read_limited_body(resp: reqwest::blocking::Response, max_bytes: usize) -> Result<Vec<u8>, String> {
    use std::io::Read as _;
    let mut out = Vec::new();
    resp.take((max_bytes + 1) as u64)
        .read_to_end(&mut out)
        .map_err(|e| format!("Failed to read HTTP body: {e}"))?;
    if out.len() > max_bytes {
        return Err("Response exceeded size limit.".to_string());
    }
    Ok(out)
}

fn parse_retry_after(resp: &reqwest::blocking::Response) -> Option<Instant> {
    let secs = resp
        .headers()
        .get("retry-after")
        .and_then(|v| v.to_str().ok())
        .and_then(|s| s.trim().parse::<u64>().ok())
        .unwrap_or(60)
        .clamp(5, 600);
    Some(Instant::now() + Duration::from_secs(secs))
}

#[derive(Default)]
struct DirectoryCache {
    entries: Vec<DirectoryServerEntry>,
    loaded_at: Option<Instant>,
    last_error_at: Option<Instant>,
}

struct CachedIdentityEntry {
    identity: ServerIdentity,
    expires_at: Instant,
}

#[derive(Default)]
struct RecognitionStore {
    directory: DirectoryCache,
    identities: HashMap<String, CachedIdentityEntry>,
    in_flight: HashSet<String>,
    provider_backoff: HashMap<&'static str, Instant>,
}

static STORE: OnceLock<Mutex<RecognitionStore>> = OnceLock::new();

fn store() -> &'static Mutex<RecognitionStore> {
    STORE.get_or_init(|| Mutex::new(RecognitionStore::default()))
}

fn load_disk_directory(cache_dir: Option<&Path>) -> Option<(Vec<DirectoryServerEntry>, bool)> {
    let path = cache_dir?.join(DIRECTORY_FILE);
    let meta = fs::metadata(&path).ok()?;
    let modified = meta.modified().ok()?;
    let fresh = SystemTime::now()
        .duration_since(modified)
        .map(|d| d < DIRECTORY_TTL)
        .unwrap_or(false);
    let bytes = fs::read(&path).ok()?;
    let entries: Vec<DirectoryServerEntry> = serde_json::from_slice(&bytes).ok()?;
    if entries.is_empty() {
        return None;
    }
    Some((entries, fresh))
}

fn write_disk_directory(cache_dir: Option<&Path>, bytes: &[u8]) {
    let Some(dir) = cache_dir else { return };
    if fs::create_dir_all(dir).is_ok() {
        let tmp = dir.join(format!("{DIRECTORY_FILE}.tmp"));
        if fs::write(&tmp, bytes).is_ok() {
            let _ = fs::rename(&tmp, dir.join(DIRECTORY_FILE));
        }
    }
}

pub fn loaded_directory_snapshot(cache_dir: Option<&Path>) -> Vec<DirectoryServerEntry> {
    if let Ok(mut guard) = store().lock() {
        if !guard.directory.entries.is_empty() {
            return guard.directory.entries.clone();
        }
        if let Some((entries, fresh)) = load_disk_directory(cache_dir) {
            guard.directory.entries = entries.clone();
            if fresh {
                guard.directory.loaded_at = Some(Instant::now());
            }
            return entries;
        }
    }
    Vec::new()
}

pub fn ensure_directory_loaded(cache_dir: Option<&Path>) -> Vec<DirectoryServerEntry> {
    {
        if let Ok(mut guard) = store().lock() {
            if let Some(at) = guard.directory.loaded_at {
                if at.elapsed() < DIRECTORY_TTL && !guard.directory.entries.is_empty() {
                    return guard.directory.entries.clone();
                }
            }
            if guard.directory.entries.is_empty() {
                if let Some((entries, fresh)) = load_disk_directory(cache_dir) {
                    guard.directory.entries = entries.clone();
                    if fresh {
                        guard.directory.loaded_at = Some(Instant::now());
                        return entries;
                    }
                }
            }
            if let Some(err_at) = guard.directory.last_error_at {
                if err_at.elapsed() < DIRECTORY_ERROR_COOLDOWN {
                    return guard.directory.entries.clone();
                }
            }
        }
    }

    let fetched = http_client().and_then(|c| {
        let resp = c
            .get(DIRECTORY_URL)
            .send()
            .map_err(|e| format!("Directory fetch failed: {e}"))?;
        if !resp.status().is_success() {
            return Err(format!("Directory returned HTTP {}", resp.status()));
        }
        let bytes = read_limited_body(resp, MAX_DIRECTORY_BYTES)?;
        let entries: Vec<DirectoryServerEntry> = serde_json::from_slice(&bytes)
            .map_err(|e| format!("Directory JSON invalid: {e}"))?;
        Ok((bytes, entries))
    });

    if let Ok(mut guard) = store().lock() {
        match fetched {
            Ok((bytes, entries)) if !entries.is_empty() => {
                write_disk_directory(cache_dir, &bytes);
                guard.directory.entries = entries.clone();
                guard.directory.loaded_at = Some(Instant::now());
                guard.directory.last_error_at = None;
                return entries;
            }
            _ => {
                guard.directory.last_error_at = Some(Instant::now());
                return guard.directory.entries.clone();
            }
        }
    }
    Vec::new()
}

fn provider_ready(provider: &'static str) -> bool {
    store()
        .lock()
        .ok()
        .and_then(|g| g.provider_backoff.get(provider).copied())
        .map(|until| Instant::now() >= until)
        .unwrap_or(true)
}

fn record_backoff(provider: &'static str, until: Option<Instant>) {
    if let Some(u) = until {
        if let Ok(mut guard) = store().lock() {
            guard.provider_backoff.insert(provider, u);
        }
    }
}

fn query_mcstatus_api(address: &str) -> Result<ApiProbeResult, String> {
    if !provider_ready("mcstatus") {
        return Err("mcstatus backoff active".to_string());
    }
    let client = http_client()?;
    let mut url = reqwest::Url::parse("https://api.mcstatus.io/v2/status/java/")
        .map_err(|e| e.to_string())?;
    url.path_segments_mut()
        .map_err(|_| "bad url".to_string())?
        .pop_if_empty()
        .push(address);
    let resp = client.get(url).send().map_err(|e| e.to_string())?;
    if resp.status().as_u16() == 429 {
        let until = parse_retry_after(&resp);
        record_backoff("mcstatus", until);
        return Err("mcstatus rate limited".to_string());
    }
    if !resp.status().is_success() {
        return Err(format!("mcstatus HTTP {}", resp.status()));
    }
    let bytes = read_limited_body(resp, MAX_JSON_BYTES)?;
    let json: Value = serde_json::from_slice(&bytes).map_err(|e| e.to_string())?;
    Ok(parse_mcstatus_json(&json))
}

fn query_mcsrvstat_api(address: &str) -> Result<ApiProbeResult, String> {
    if !provider_ready("mcsrvstat") {
        return Err("mcsrvstat backoff active".to_string());
    }
    let client = http_client()?;
    let mut url = reqwest::Url::parse("https://api.mcsrvstat.us/3/")
        .map_err(|e| e.to_string())?;
    url.path_segments_mut()
        .map_err(|_| "bad url".to_string())?
        .pop_if_empty()
        .push(address);
    let resp = client.get(url).send().map_err(|e| e.to_string())?;
    if resp.status().as_u16() == 429 {
        let until = parse_retry_after(&resp);
        record_backoff("mcsrvstat", until);
        return Err("mcsrvstat rate limited".to_string());
    }
    if !resp.status().is_success() {
        return Err(format!("mcsrvstat HTTP {}", resp.status()));
    }
    let bytes = read_limited_body(resp, MAX_JSON_BYTES)?;
    let json: Value = serde_json::from_slice(&bytes).map_err(|e| e.to_string())?;
    Ok(parse_mcsrvstat_json(&json))
}

pub trait MetadataProviders {
    fn directory(&self) -> Vec<DirectoryServerEntry>;
    fn srv(&self, host: &str) -> Option<NormalizedServerTarget>;
    fn ping(&self, address: &str) -> ServerStatus;
    fn api_primary(&self, address: &str) -> Option<ApiProbeResult>;
    fn api_fallback(&self, address: &str) -> Option<ApiProbeResult>;
}

pub struct LiveMetadataProviders {
    pub cache_dir: Option<PathBuf>,
}

impl MetadataProviders for LiveMetadataProviders {
    fn directory(&self) -> Vec<DirectoryServerEntry> {
        ensure_directory_loaded(self.cache_dir.as_deref())
    }

    fn srv(&self, host: &str) -> Option<NormalizedServerTarget> {
        servers::srv_target(host).and_then(|(h, p)| {
            let raw = if p != 25565 { format!("{h}:{p}") } else { h };
            normalize_server_target(&raw)
        })
    }

    fn ping(&self, address: &str) -> ServerStatus {
        servers::query(address, SLP_TIMEOUT)
    }

    fn api_primary(&self, address: &str) -> Option<ApiProbeResult> {
        query_mcstatus_api(address).ok()
    }

    fn api_fallback(&self, address: &str) -> Option<ApiProbeResult> {
        query_mcsrvstat_api(address).ok()
    }
}

/// Pure resolver combining directory mappings, SRV target resolution, direct SLP, and public APIs.
/// Strictly adheres to:
/// - No MOTD-based recognition
/// - No unverified server logo on Discord for unknown servers
/// - Safe generic multiplayer fallback when icon is missing or lookup fails/times out
pub fn resolve_with_providers(raw: &str, providers: &dyn MetadataProviders) -> Option<ServerIdentity> {
    let target = normalize_server_target(raw)?;
    let directory = providers.directory();

    let srv_target = if target.port.is_none() && !target.is_ip {
        providers.srv(&target.host)
    } else {
        None
    };

    // Fast match check from verified directory (direct + SRV)
    let mut matched = match_directory_server(&target, &directory, srv_target.as_ref());

    // Live Java Server List Ping (direct TCP to host/port, works for private IPs & custom ports)
    let slp = providers.ping(&target.display_ip);

    // Query documented public metadata APIs when useful for additional SRV / icon / live info
    // Skip public APIs for loopback/private/raw non-routable local addresses.
    let skip_public_api = is_private_or_local(&target.host);
    let need_api = !skip_public_api
        && (matched.as_ref().and_then(|m| m.logo_url.as_ref()).is_none()
            || !slp.online
            || (srv_target.is_none() && !target.is_ip));

    let api_res = if need_api {
        providers
            .api_primary(&target.display_ip)
            .or_else(|| providers.api_fallback(&target.display_ip))
    } else {
        None
    };

    let resolved_srv = srv_target.or_else(|| api_res.as_ref().and_then(|a| a.srv_target.clone()));
    if matched.is_none() && resolved_srv.is_some() {
        matched = match_directory_server(&target, &directory, resolved_srv.as_ref());
    }

    let online = slp.online || api_res.as_ref().map(|a| a.online).unwrap_or(false);
    let motd = slp.motd.or_else(|| api_res.as_ref().and_then(|a| a.motd.clone()));
    let motd_formatted = slp
        .motd_formatted
        .or_else(|| api_res.as_ref().and_then(|a| a.motd_formatted.clone()));
    let version = slp.version.or_else(|| api_res.as_ref().and_then(|a| a.version.clone()));
    let players_online = slp
        .players_online
        .or_else(|| api_res.as_ref().and_then(|a| a.players_online));
    let players_max = slp
        .players_max
        .or_else(|| api_res.as_ref().and_then(|a| a.players_max));
    let favicon_data_url = slp
        .icon
        .or_else(|| api_res.as_ref().and_then(|a| a.favicon_data_url.clone()));

    let resolved_address = resolved_srv.map(|s| s.display_ip);

    if let Some(m) = matched {
        // Recognized server: use verified directory logo if available; else verified HTTPS icon ONLY if live custom icon confirmed.
        let verified_icon = m.logo_url.or_else(|| {
            if online && favicon_data_url.is_some() && !target.is_ip {
                sanitize_server_icon_url(&format!(
                    "https://api.mcstatus.io/v2/icon/{}?format=png",
                    m.canonical_host
                ))
            } else {
                None
            }
        });
        let has_usable_icon = verified_icon.is_some();
        let discord_large_image = verified_icon
            .clone()
            .unwrap_or_else(|| GENERIC_MULTIPLAYER_IMAGE_KEY.to_string());

        return Some(ServerIdentity {
            address: target.display_ip,
            host: target.host,
            port: target.port,
            resolved_address,
            recognized: true,
            server_name: Some(m.entry.name.clone()),
            canonical_host: Some(m.canonical_host),
            icon_url: verified_icon,
            favicon_data_url,
            has_usable_icon,
            motd,
            motd_formatted,
            version,
            players_online,
            players_max,
            online,
            source: "directory".to_string(),
            discord_large_image,
        });
    }

    // Unknown server: NEVER display an unverified server logo or guess server identity from MOTD.
    Some(ServerIdentity {
        address: target.display_ip,
        host: target.host,
        port: target.port,
        resolved_address,
        recognized: false,
        server_name: None,
        canonical_host: None,
        icon_url: None,
        favicon_data_url,
        has_usable_icon: false,
        motd,
        motd_formatted,
        version,
        players_online,
        players_max,
        online,
        source: if slp.online {
            "slp".to_string()
        } else if let Some(a) = api_res.as_ref().filter(|x| x.online) {
            a.source.to_string()
        } else {
            "fallback".to_string()
        },
        discord_large_image: GENERIC_MULTIPLAYER_IMAGE_KEY.to_string(),
    })
}

fn is_private_or_local(host: &str) -> bool {
    let bare = host.trim_start_matches('[').trim_end_matches(']');
    if bare.eq_ignore_ascii_case("localhost") || bare.ends_with(".local") {
        return true;
    }
    if let Ok(ip) = bare.parse::<IpAddr>() {
        return match ip {
            IpAddr::V4(v4) => {
                v4.is_loopback() || v4.is_private() || v4.is_link_local() || v4.is_unspecified()
            }
            IpAddr::V6(v6) => v6.is_loopback() || v6.is_unspecified(),
        };
    }
    false
}

/// Returns any non-expired cached resolution, or a quick synchronous directory match if loaded.
pub fn cached_or_quick_directory(raw: &str, cache_dir: Option<&Path>) -> Option<ServerIdentity> {
    let target = normalize_server_target(raw)?;
    let now = Instant::now();
    if let Ok(guard) = store().lock() {
        if let Some(entry) = guard.identities.get(&target.lookup_key) {
            if now < entry.expires_at {
                return Some(entry.identity.clone());
            }
        }
    }
    let directory = loaded_directory_snapshot(cache_dir);
    if !directory.is_empty() {
        if let Some(m) = match_directory_server(&target, &directory, None) {
            let discord_large_image = m
                .logo_url
                .clone()
                .unwrap_or_else(|| GENERIC_MULTIPLAYER_IMAGE_KEY.to_string());
            return Some(ServerIdentity {
                address: target.display_ip,
                host: target.host,
                port: target.port,
                resolved_address: None,
                recognized: true,
                server_name: Some(m.entry.name.clone()),
                canonical_host: Some(m.canonical_host),
                icon_url: m.logo_url.clone(),
                favicon_data_url: None,
                has_usable_icon: m.logo_url.is_some(),
                motd: None,
                motd_formatted: None,
                version: None,
                players_online: None,
                players_max: None,
                online: false,
                source: "directory-cache".to_string(),
                discord_large_image,
            });
        }
    }
    None
}

fn is_proxy_subnode(target: &NormalizedServerTarget, prev_canonical: &str) -> bool {
    if target.is_ip || is_private_or_local(&target.host) {
        return true;
    }
    if target.host.ends_with(".internal") || target.host.ends_with(".lan") || target.host.ends_with(".home") {
        return true;
    }
    let clean_prev = prev_canonical
        .split(':')
        .next()
        .unwrap_or(prev_canonical)
        .to_ascii_lowercase();
    let parts: Vec<&str> = clean_prev.split('.').collect();
    let apex = if parts.len() >= 2 {
        format!("{}.{}", parts[parts.len() - 2], parts[parts.len() - 1])
    } else {
        clean_prev
    };
    host_matches_domain(&target.host, &apex)
}

/// Resolves a server transition while keeping a previously recognized canonical network host
/// intact across internal proxy/backend node transfers until disconnect/menu or a switch to
/// another standalone server.
pub fn resolve_canonical_transition(
    prev_canonical: Option<&str>,
    prev_recognized: bool,
    next_raw: Option<&str>,
    cache_dir: Option<&Path>,
) -> (Option<String>, bool) {
    let Some(raw) = next_raw.map(str::trim).filter(|s| !s.is_empty()) else {
        return (None, false);
    };
    let Some(target) = normalize_server_target(raw) else {
        return (prev_canonical.map(str::to_string), prev_recognized);
    };
    if let Some(identity) = cached_or_quick_directory(&target.display_ip, cache_dir) {
        if identity.recognized {
            if prev_recognized {
                if let Some(prev) = prev_canonical.map(str::trim).filter(|s| !s.is_empty()) {
                    let prev_apex_match = is_proxy_subnode(&target, prev);
                    if prev_apex_match {
                        return (Some(prev.to_string()), true);
                    }
                }
            }
            return (Some(target.display_ip), true);
        }
    }
    if prev_recognized {
        if let Some(prev) = prev_canonical.map(str::trim).filter(|s| !s.is_empty()) {
            if is_proxy_subnode(&target, prev) {
                return (Some(prev.to_string()), true);
            }
        }
    }
    (Some(target.display_ip), false)
}

/// Resolves full server metadata asynchronously if not cached; calls `on_resolved` on completion.
pub fn resolve_cached_or_spawn<F>(
    raw: &str,
    cache_dir: Option<PathBuf>,
    on_resolved: F,
) -> Option<ServerIdentity>
where
    F: FnOnce(ServerIdentity) + Send + 'static,
{
    let target = normalize_server_target(raw)?;
    let now = Instant::now();
    let quick_cache_dir = cache_dir.clone();

    if let Ok(mut guard) = store().lock() {
        if let Some(entry) = guard.identities.get(&target.lookup_key) {
            if now < entry.expires_at {
                return Some(entry.identity.clone());
            }
        }
        if guard.in_flight.insert(target.lookup_key.clone()) {
            let key = target.lookup_key.clone();
            let raw_owned = target.display_ip.clone();
            let target_owned = target.clone();
            std::thread::spawn(move || {
                let providers = LiveMetadataProviders { cache_dir };
                let resolved = resolve_with_providers(&raw_owned, &providers)
                    .unwrap_or_else(|| ServerIdentity::fallback(&target_owned, "fallback"));
                if let Ok(mut guard) = store().lock() {
                    let ttl = if resolved.recognized || resolved.online {
                        POSITIVE_CACHE_TTL
                    } else {
                        NEGATIVE_CACHE_TTL
                    };
                    guard.identities.insert(
                        key.clone(),
                        CachedIdentityEntry {
                            identity: resolved.clone(),
                            expires_at: Instant::now() + ttl,
                        },
                    );
                    guard.in_flight.remove(&key);
                }
                on_resolved(resolved);
            });
        }
    }

    cached_or_quick_directory(raw, quick_cache_dir.as_deref())
        .or_else(|| Some(ServerIdentity::fallback(&target, "pending")))
}

/// Blocking lookup for explicit Tauri IPC commands (`resolve_server_identity`), using cache first.
pub fn resolve_blocking(raw: &str, cache_dir: Option<&Path>) -> Option<ServerIdentity> {
    let target = normalize_server_target(raw)?;
    let now = Instant::now();
    if let Ok(guard) = store().lock() {
        if let Some(entry) = guard.identities.get(&target.lookup_key) {
            if now < entry.expires_at {
                return Some(entry.identity.clone());
            }
        }
    }

    let providers = LiveMetadataProviders {
        cache_dir: cache_dir.map(Path::to_path_buf),
    };
    let resolved = resolve_with_providers(&target.display_ip, &providers)
        .unwrap_or_else(|| ServerIdentity::fallback(&target, "fallback"));

    if let Ok(mut guard) = store().lock() {
        let ttl = if resolved.recognized || resolved.online {
            POSITIVE_CACHE_TTL
        } else {
            NEGATIVE_CACHE_TTL
        };
        guard.identities.insert(
            target.lookup_key,
            CachedIdentityEntry {
                identity: resolved.clone(),
                expires_at: Instant::now() + ttl,
            },
        );
    }
    Some(resolved)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::cell::Cell;

    struct FakeProviders {
        directory: Vec<DirectoryServerEntry>,
        srv_map: HashMap<String, NormalizedServerTarget>,
        slp_map: HashMap<String, ServerStatus>,
        api_primary_map: HashMap<String, ApiProbeResult>,
        api_fallback_map: HashMap<String, ApiProbeResult>,
        ping_calls: Cell<u32>,
    }

    impl FakeProviders {
        fn new(directory: Vec<DirectoryServerEntry>) -> Self {
            Self {
                directory,
                srv_map: HashMap::new(),
                slp_map: HashMap::new(),
                api_primary_map: HashMap::new(),
                api_fallback_map: HashMap::new(),
                ping_calls: Cell::new(0),
            }
        }
    }

    impl MetadataProviders for FakeProviders {
        fn directory(&self) -> Vec<DirectoryServerEntry> {
            self.directory.clone()
        }

        fn srv(&self, host: &str) -> Option<NormalizedServerTarget> {
            self.srv_map.get(host).cloned()
        }

        fn ping(&self, address: &str) -> ServerStatus {
            self.ping_calls.set(self.ping_calls.get() + 1);
            self.slp_map.get(address).cloned().unwrap_or(ServerStatus {
                address: address.to_string(),
                online: false,
                latency_ms: None,
                version: None,
                players_online: None,
                players_max: None,
                motd: None,
                motd_formatted: None,
                icon: None,
                error: Some("offline".to_string()),
            })
        }

        fn api_primary(&self, address: &str) -> Option<ApiProbeResult> {
            self.api_primary_map.get(address).cloned()
        }

        fn api_fallback(&self, address: &str) -> Option<ApiProbeResult> {
            self.api_fallback_map.get(address).cloned()
        }
    }

    fn sample_dir_entry(id: &str, name: &str, primary: &str, aliases: &[&str], logo: Option<&str>) -> DirectoryServerEntry {
        DirectoryServerEntry {
            id: id.to_string(),
            name: name.to_string(),
            primary_address: Some(primary.to_string()),
            addresses: aliases.iter().map(|s| s.to_string()).collect(),
            inactive: false,
            images: logo.map(|u| DirectoryImages {
                logo: Some(u.to_string()),
                logo_256: Some(u.to_string()),
                logo_128: None,
            }),
        }
    }

    #[test]
    fn normalizes_hosts_ips_ipv6_java_formats_and_custom_ports() {
        let host = normalize_server_target("  MC.HYPIXEL.NET.:25565 ").unwrap();
        assert_eq!(host.host, "mc.hypixel.net");
        assert_eq!(host.port, None);
        assert_eq!(host.display_ip, "mc.hypixel.net");
        assert!(!host.is_ip);

        let custom = normalize_server_target("minecraft://play.example.org:25566/").unwrap();
        assert_eq!(custom.host, "play.example.org");
        assert_eq!(custom.port, Some(25566));
        assert_eq!(custom.display_ip, "play.example.org:25566");

        let ip = normalize_server_target("/198.51.100.42:25567").unwrap();
        assert_eq!(ip.host, "198.51.100.42");
        assert_eq!(ip.port, Some(25567));
        assert_eq!(ip.display_ip, "198.51.100.42:25567");
        assert!(ip.is_ip);

        let host_slash_ip = normalize_server_target("play.wynncraft.com/104.18.10.2:25565").unwrap();
        assert_eq!(host_slash_ip.display_ip, "play.wynncraft.com");

        let ipv6 = normalize_server_target("[2001:db8::1]:25566").unwrap();
        assert_eq!(ipv6.display_ip, "[2001:db8::1]:25566");
        assert!(ipv6.is_ip);

        assert!(normalize_server_target("bad/../path").is_none());
        assert!(normalize_server_target("example.org:0").is_none());
    }

    #[test]
    fn recognized_server_with_icon_and_without_icon_behave_accurately() {
        let hypixel = sample_dir_entry(
            "hypixel",
            "Hypixel",
            "mc.hypixel.net",
            &["hypixel.net", "hypixel.io"],
            Some("https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png"),
        );
        let no_icon_net = sample_dir_entry("plainnet", "PlainNet", "play.plainnet.org", &["plainnet.org"], None);
        let providers = FakeProviders::new(vec![hypixel, no_icon_net]);

        let res_icon = resolve_with_providers("play.hypixel.net:25565", &providers).unwrap();
        assert!(res_icon.recognized);
        assert_eq!(res_icon.server_name.as_deref(), Some("Hypixel"));
        assert_eq!(
            res_icon.icon_url.as_deref(),
            Some("https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png")
        );
        assert_eq!(
            res_icon.discord_large_image,
            "https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png"
        );

        // Recognized server without an icon falls back cleanly to generic multiplayer image.
        let res_no_icon = resolve_with_providers("plainnet.org", &providers).unwrap();
        assert!(res_no_icon.recognized);
        assert_eq!(res_no_icon.server_name.as_deref(), Some("PlainNet"));
        assert_eq!(res_no_icon.icon_url, None);
        assert!(!res_no_icon.has_usable_icon);
        assert_eq!(res_no_icon.discord_large_image, GENERIC_MULTIPLAYER_IMAGE_KEY);
    }

    #[test]
    fn unknown_server_with_and_without_favicon_never_claims_official_logo_or_motd_identity() {
        let hypixel = sample_dir_entry(
            "hypixel",
            "Hypixel",
            "mc.hypixel.net",
            &["hypixel.net"],
            Some("https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png"),
        );
        let mut providers = FakeProviders::new(vec![hypixel]);
        providers.slp_map.insert(
            "198.51.100.77:25566".to_string(),
            ServerStatus {
                address: "198.51.100.77:25566".to_string(),
                online: true,
                latency_ms: Some(25),
                version: Some("Paper 1.21.11".to_string()),
                players_online: Some(12),
                players_max: Some(100),
                // Spoofed MOTD claiming to be Hypixel must NOT trigger recognition!
                motd: Some("Hypixel Network Official Clone".to_string()),
                motd_formatted: None,
                icon: Some("data:image/png;base64,AAAA".to_string()),
                error: None,
            },
        );

        let with_favicon = resolve_with_providers("198.51.100.77:25566", &providers).unwrap();
        assert!(!with_favicon.recognized);
        assert_eq!(with_favicon.server_name, None);
        assert_eq!(with_favicon.icon_url, None);
        assert_eq!(with_favicon.favicon_data_url.as_deref(), Some("data:image/png;base64,AAAA"));
        assert_eq!(with_favicon.discord_large_image, GENERIC_MULTIPLAYER_IMAGE_KEY);

        let without_favicon = resolve_with_providers("friends.private-mc.org", &providers).unwrap();
        assert!(!without_favicon.recognized);
        assert_eq!(without_favicon.server_name, None);
        assert_eq!(without_favicon.favicon_data_url, None);
        assert_eq!(without_favicon.discord_large_image, GENERIC_MULTIPLAYER_IMAGE_KEY);
    }

    #[test]
    fn srv_aliases_custom_ports_and_shared_host_isolation_prevent_false_matches() {
        let wynn = sample_dir_entry(
            "wynncraft",
            "Wynncraft",
            "play.wynncraft.com",
            &["wynncraft.net"],
            Some("https://servermappings.lunarclientcdn.com/assets/wynncraft/logo.png"),
        );
        let port_a = sample_dir_entry(
            "porta",
            "Realm Alpha",
            "shared.host.example:25571",
            &[],
            Some("https://servermappings.lunarclientcdn.com/assets/alpha/logo.png"),
        );
        let aternos = sample_dir_entry(
            "aternos",
            "Aternos Hub",
            "aternos.me",
            &[],
            Some("https://servermappings.lunarclientcdn.com/assets/aternos/logo.png"),
        );
        let mut providers = FakeProviders::new(vec![wynn, port_a, aternos]);
        providers.srv_map.insert(
            "join.customalias.gg".to_string(),
            normalize_server_target("play.wynncraft.com").unwrap(),
        );

        let via_srv = resolve_with_providers("join.customalias.gg", &providers).unwrap();
        assert!(via_srv.recognized);
        assert_eq!(via_srv.server_name.as_deref(), Some("Wynncraft"));
        assert_eq!(via_srv.address, "join.customalias.gg");
        assert_eq!(via_srv.resolved_address.as_deref(), Some("play.wynncraft.com"));

        // Different port on shared host must NOT falsely match Realm Alpha!
        let wrong_port = resolve_with_providers("shared.host.example:25572", &providers).unwrap();
        assert!(!wrong_port.recognized);
        let right_port = resolve_with_providers("shared.host.example:25571", &providers).unwrap();
        assert!(right_port.recognized);
        assert_eq!(right_port.server_name.as_deref(), Some("Realm Alpha"));

        // Player-owned shared subdomain must NOT inherit Aternos Hub!
        let player_aternos = resolve_with_providers("bob123.aternos.me", &providers).unwrap();
        assert!(!player_aternos.recognized);
    }

    #[test]
    fn provider_failure_and_timeout_degrade_safely() {
        let providers = FakeProviders::new(vec![]);
        let res = resolve_with_providers("unreachable.example.net", &providers).unwrap();
        assert!(!res.recognized);
        assert!(!res.online);
        assert_eq!(res.discord_large_image, GENERIC_MULTIPLAYER_IMAGE_KEY);
    }
}
