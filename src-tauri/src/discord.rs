//! Discord Rich Presence ("Discord Status").
//!
//! Talks to the Discord desktop app over its local IPC pipe, so it needs no
//! login, no token and no internet access of its own. If Discord is not
//! running, every call quietly does nothing and the launcher works as usual.
//!
//! Discord's RPC `SET_ACTIVITY` `assets` object supports only two image slots:
//! - Default / singleplayer / launcher: `large_image` = Maple Client logo,
//!   `small_image` = player's Minecraft skin head (`small_text` = IGN), `state` = `Instance: <name>`.
//! - Well-known multiplayer server: `large_image` = server's logo (`large_text` = server name),
//!   `small_image` = Maple Client logo (`small_text` = "Maple Client"), `state` = `Server: <ip>`.

use discord_rich_presence::{activity, DiscordIpc, DiscordIpcClient};
use serde::{Deserialize, Serialize};
use std::sync::Mutex;
use std::time::{Duration, Instant};

/// Primary Maple Client branding image for Discord Rich Presence.
pub const LARGE_IMAGE_KEY: &str = "https://mapleclient.net/apple-touch-icon.png";
pub const MAPLE_APP_TITLE: &str = "Maple Client";
pub const COMMUNITY_URL: &str = "https://discord.gg/tWmvXNP7Af";

/// Legacy asset key that must no longer appear in Rich Presence payloads.
const LEGACY_CIRRUS_LOGO_KEY: &str = "cirrus_logo";

/// Minimum spacing between redundant/non-critical IPC updates (Discord allows ~5 / 20s).
const MIN_UPDATE_INTERVAL: Duration = Duration::from_secs(4);
const MAX_TEXT_CHARS: usize = 120;
const MAX_URL_CHARS: usize = 256;

const ALLOWED_AVATAR_HOSTS: &[&str] = &[
    "crafthead.net",
    "mc-heads.net",
    "minotar.net",
    "crafatar.com",
];

const ALLOWED_LOGO_HOSTS: &[&str] = &[
    "mapleclient.net",
    "cdn.mapleclient.net",
];

const ALLOWED_SERVER_ICON_HOSTS: &[&str] = &[
    "api.mcstatus.io",
];

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct WellKnownServer {
    pub name: &'static str,
    pub canonical_host: &'static str,
    pub display_ip: String,
    pub icon_url: String,
}

struct KnownServerEntry {
    name: &'static str,
    canonical_host: &'static str,
    domains: &'static [&'static str],
}

const KNOWN_SERVERS: &[KnownServerEntry] = &[
    KnownServerEntry { name: "Hypixel", canonical_host: "mc.hypixel.net", domains: &["hypixel.net"] },
    KnownServerEntry { name: "2b2t", canonical_host: "2b2t.org", domains: &["2b2t.org"] },
    KnownServerEntry { name: "Minemen Club", canonical_host: "minemen.club", domains: &["minemen.club"] },
    KnownServerEntry { name: "PvP Legacy", canonical_host: "pvplegacy.net", domains: &["pvplegacy.net"] },
    KnownServerEntry { name: "Hoplite", canonical_host: "hoplite.gg", domains: &["hoplite.gg"] },
    KnownServerEntry { name: "DonutSMP", canonical_host: "donutsmp.net", domains: &["donutsmp.net"] },
    KnownServerEntry { name: "Wynncraft", canonical_host: "play.wynncraft.com", domains: &["wynncraft.com", "wynncraft.net"] },
    KnownServerEntry { name: "CubeCraft", canonical_host: "play.cubecraft.net", domains: &["cubecraft.net", "cubecraftgames.net"] },
    KnownServerEntry { name: "MCC Island", canonical_host: "play.mccisland.net", domains: &["mccisland.net"] },
    KnownServerEntry { name: "MCPvP Club", canonical_host: "mcpvp.club", domains: &["mcpvp.club"] },
    KnownServerEntry { name: "PikaNetwork", canonical_host: "pika.host", domains: &["pika.host", "pikanetwork.net", "pika-network.net"] },
    KnownServerEntry { name: "JartexNetwork", canonical_host: "jartexnetwork.com", domains: &["jartexnetwork.com", "jartex.fun"] },
    KnownServerEntry { name: "GommeHD", canonical_host: "gommehd.net", domains: &["gommehd.net"] },
    KnownServerEntry { name: "ManaCube", canonical_host: "manacube.com", domains: &["manacube.com"] },
    KnownServerEntry { name: "Complex Gaming", canonical_host: "hub.mc-complex.com", domains: &["mc-complex.com"] },
    KnownServerEntry { name: "BedwarsPractice", canonical_host: "bedwarspractice.club", domains: &["bedwarspractice.club"] },
    KnownServerEntry { name: "Origin Realms", canonical_host: "originrealms.com", domains: &["originrealms.com"] },
    KnownServerEntry { name: "Mineberry", canonical_host: "mc.mineberry.org", domains: &["mineberry.org"] },
    KnownServerEntry { name: "Purple Prison", canonical_host: "purpleprison.org", domains: &["purpleprison.org", "purpleprison.net"] },
    KnownServerEntry { name: "Universocraft", canonical_host: "play.universocraft.com", domains: &["universocraft.com"] },
    KnownServerEntry { name: "Lunar Network", canonical_host: "lunar.gg", domains: &["lunar.gg"] },
    KnownServerEntry { name: "TubNet", canonical_host: "tubnet.gg", domains: &["tubnet.gg"] },
    KnownServerEntry { name: "Stray", canonical_host: "stray.gg", domains: &["stray.gg"] },
    KnownServerEntry { name: "The Hive", canonical_host: "play.hivemc.com", domains: &["hivemc.com", "hivebedrock.network"] },
    KnownServerEntry { name: "BlocksMC", canonical_host: "blocksmc.com", domains: &["blocksmc.com", "blockmc.com"] },
    KnownServerEntry { name: "Minehut", canonical_host: "mc.minehut.com", domains: &["minehut.com", "minehut.gg"] },
];

/// Normalizes a server address (strips whitespace, trailing DNS dot, and default `:25565` port).
pub fn normalize_server_address(raw: &str) -> Option<(String, String)> {
    let trimmed = raw.trim();
    if trimmed.is_empty() || trimmed.len() > 255 || trimmed.chars().any(char::is_control) {
        return None;
    }
    let (raw_host, port) = match trimmed.rsplit_once(':') {
        Some((h, p)) if !h.is_empty() && !h.contains(':') => {
            let parsed = p.parse::<u16>().ok()?;
            if parsed == 0 {
                return None;
            }
            (h, Some(parsed))
        }
        Some(_) => return None,
        None => (trimmed, None),
    };
    let host = raw_host.trim_end_matches('.').to_ascii_lowercase();
    if host.is_empty()
        || !host
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'.' || b == b'-' || b == b'_')
    {
        return None;
    }
    let display_ip = match port {
        Some(p) if p != 25565 => format!("{host}:{p}"),
        _ => host.clone(),
    };
    Some((host, display_ip))
}

fn host_matches_domain(host: &str, domain: &str) -> bool {
    host == domain
        || (host.len() > domain.len()
            && host.ends_with(domain)
            && host.as_bytes()[host.len() - domain.len() - 1] == b'.')
}

/// Resolves a Minecraft server address against the curated well-known server list.
pub fn lookup_well_known_server(raw: &str) -> Option<WellKnownServer> {
    let (host, display_ip) = normalize_server_address(raw)?;
    for entry in KNOWN_SERVERS {
        if entry.domains.iter().any(|d| host_matches_domain(&host, d)) {
            return Some(WellKnownServer {
                name: entry.name,
                canonical_host: entry.canonical_host,
                display_ip,
                icon_url: format!("https://api.mcstatus.io/v2/icon/{}", entry.canonical_host),
            });
        }
    }
    None
}

/// Parses a single Minecraft client log line to detect server connection / disconnection transitions.
/// Returns `Some(Some(ip))` when connecting to a multiplayer server, `Some(None)` when returning
/// to the menu/closing, or `None` when the line does not change server state.
pub fn parse_log_server_transition(line: &str) -> Option<Option<String>> {
    if let Some(idx) = line.find("Connecting to ") {
        let rest = &line[idx + "Connecting to ".len()..];
        let mut parts = rest.splitn(2, ',');
        let raw_host = parts.next().map(str::trim).unwrap_or("");
        let raw_port = parts.next().map(str::trim).and_then(|p| {
            let digits: String = p.chars().take_while(|c| c.is_ascii_digit()).collect();
            digits.parse::<u16>().ok()
        });
        let candidate = match raw_port {
            Some(port) if port != 25565 => format!("{raw_host}:{port}"),
            _ => raw_host.to_string(),
        };
        if let Some((_, display_ip)) = normalize_server_address(&candidate) {
            return Some(Some(display_ip));
        }
    }
    if line.contains("Saving chunks for level")
        || line.contains("Stopping!")
        || line.contains("Stopping worker threads")
        || line.contains("Disconnected from server")
    {
        return Some(None);
    }
    None
}

/// Discord application IDs are numeric "snowflakes" of 17 to 20 digits.
pub fn is_valid_app_id(id: &str) -> bool {
    (17..=20).contains(&id.len()) && id.bytes().all(|b| b.is_ascii_digit())
}

/// Maple Client's own Discord application. The ID is public (it is not a secret).
pub const DEFAULT_APP_ID: &str = "1571269169968840854";

/// The application ID to use: `CIRRUS_DISCORD_APP_ID` from the build when it is set and valid, else Maple Client's own.
pub fn builtin_app_id() -> Option<&'static str> {
    option_env!("CIRRUS_DISCORD_APP_ID")
        .map(str::trim)
        .filter(|id| is_valid_app_id(id))
        .or(Some(DEFAULT_APP_ID))
}

/// Normalizes a Minecraft UUID to 32 lowercase hex digits. Returns `None` for invalid values.
pub fn clean_uuid(uuid: &str) -> Option<String> {
    let hex: String = uuid.trim().chars().filter(|c| *c != '-').collect();
    if hex.len() == 32 && hex.bytes().all(|b| b.is_ascii_hexdigit()) {
        Some(hex.to_ascii_lowercase())
    } else {
        None
    }
}

/// Builds a public rendered-head avatar URL for a Minecraft account UUID.
/// Contains only public player identifiers (UUID + optional short Mojang texture hash),
/// never Microsoft tokens, refresh tokens, or session credentials.
pub fn skin_head_url(uuid: &str, skin_hash: Option<&str>) -> Option<String> {
    let id = clean_uuid(uuid)?;
    let short_hash = skin_hash
        .map(str::trim)
        .filter(|h| !h.is_empty() && h.bytes().all(|b| b.is_ascii_alphanumeric()))
        .map(|h| h.chars().take(12).collect::<String>());
    Some(match short_hash {
        Some(hash) => format!("https://crafthead.net/helm/{id}/256.png?v={hash}"),
        None => format!("https://crafthead.net/helm/{id}/256.png"),
    })
}

fn is_sensitive_query_key(key: &str) -> bool {
    matches!(
        key.to_ascii_lowercase().as_str(),
        "token" | "access_token" | "refresh_token" | "mc_token" | "secret" | "auth" | "code" | "key" | "password"
    )
}

fn validate_https_url(trimmed: &str, allowed_hosts: &[&str]) -> Option<String> {
    let url = reqwest::Url::parse(trimmed).ok()?;
    if url.scheme() != "https" || !url.username().is_empty() || url.password().is_some() || url.port().is_some() {
        return None;
    }
    let host = url.host_str().map(|h| h.to_ascii_lowercase())?;
    if !allowed_hosts.contains(&host.as_str()) {
        return None;
    }
    if url.query_pairs().any(|(k, _)| is_sensitive_query_key(&k)) {
        return None;
    }
    Some(trimmed.to_string())
}

fn validate_server_icon_url(trimmed: &str) -> Option<String> {
    let valid = validate_https_url(trimmed, ALLOWED_SERVER_ICON_HOSTS)?;
    let url = reqwest::Url::parse(&valid).ok()?;
    let target = url.path().strip_prefix("/v2/icon/")?;
    if target.is_empty()
        || !target
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'.' || b == b'-' || b == b'_')
    {
        return None;
    }
    Some(valid)
}

fn is_safe_asset_key(trimmed: &str) -> bool {
    trimmed.len() <= 64
        && !trimmed.eq_ignore_ascii_case(LEGACY_CIRRUS_LOGO_KEY)
        && trimmed
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'_' || b == b'-')
}

/// Ensures primary (`large_image`) assets are safe Maple Discord Art Asset keys,
/// validated HTTPS URLs on Maple Client's own hosts, or trusted server icon URLs.
/// Rejects `cirrus_logo` and unsafe URLs, falling back to `LARGE_IMAGE_KEY`.
pub fn sanitize_image_asset(raw: &str) -> String {
    let trimmed = raw.trim();
    if trimmed.is_empty() || trimmed.len() > MAX_URL_CHARS || trimmed.chars().any(char::is_control) {
        return LARGE_IMAGE_KEY.to_string();
    }
    if !trimmed.contains("://") {
        return if is_safe_asset_key(trimmed) {
            trimmed.to_string()
        } else {
            LARGE_IMAGE_KEY.to_string()
        };
    }
    validate_https_url(trimmed, ALLOWED_LOGO_HOSTS)
        .or_else(|| validate_server_icon_url(trimmed))
        .unwrap_or_else(|| LARGE_IMAGE_KEY.to_string())
}

/// Ensures secondary (`small_image`) player skin assets are validated HTTPS URLs on trusted
/// skin-rendering hosts with zero credentials. Rejects `cirrus_logo`, duplicate Maple logo URLs,
/// and unsafe/untrusted URLs by returning `None`.
pub fn sanitize_small_image_asset(raw: &str) -> Option<String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() || trimmed.len() > MAX_URL_CHARS || trimmed.chars().any(char::is_control) {
        return None;
    }
    if trimmed.eq_ignore_ascii_case(LEGACY_CIRRUS_LOGO_KEY) || trimmed == LARGE_IMAGE_KEY {
        return None;
    }
    if !trimmed.contains("://") {
        return None;
    }
    validate_https_url(trimmed, ALLOWED_AVATAR_HOSTS)
}

/// Ensures secondary (`small_image`) assets allow either a player skin head OR, when `large_image`
/// is displaying a server logo rather than Maple's logo, Maple's own brand logo on the side.
pub fn sanitize_small_image_for_large(raw: &str, large_image: &str) -> Option<String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() || trimmed.len() > MAX_URL_CHARS || trimmed.chars().any(char::is_control) {
        return None;
    }
    if trimmed.eq_ignore_ascii_case(LEGACY_CIRRUS_LOGO_KEY) {
        return None;
    }
    if large_image != LARGE_IMAGE_KEY {
        if let Some(logo) = validate_https_url(trimmed, ALLOWED_LOGO_HOSTS) {
            return Some(logo);
        }
    }
    sanitize_small_image_asset(trimmed)
}

/// What the interface wants shown on the person's Discord profile.
#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct Presence {
    /// First line, e.g. "Playing as Steve".
    pub details: String,
    /// Second line, e.g. "Instance: Survival SMP" or "Server: mc.hypixel.net" (optional).
    #[serde(default)]
    pub state: Option<String>,
    /// Unix time in seconds; Discord shows "elapsed" from it (optional).
    #[serde(default)]
    pub started_at: Option<i64>,
    /// Discord Art Asset key or safe HTTPS URL for the large image.
    #[serde(default)]
    pub large_image: Option<String>,
    /// Tooltip text shown when hovering over the large image.
    #[serde(default)]
    pub large_text: Option<String>,
    /// Safe HTTPS URL for the overlapping small image (player skin head, or Maple logo when on a known server).
    #[serde(default)]
    pub small_image: Option<String>,
    /// Tooltip text shown when hovering over the small image (player IGN or "Maple Client", optional).
    #[serde(default)]
    pub small_text: Option<String>,
    /// Active multiplayer server IP/host when connected (optional).
    #[serde(default)]
    pub server_address: Option<String>,
    /// True when Minecraft is actively running.
    #[serde(default)]
    pub in_game: bool,
}

/// Resolves player-specific metadata, well-known server artwork, and safe asset fallbacks.
pub fn normalize_presence(
    raw: &Presence,
    account_uuid: Option<&str>,
    account_name: Option<&str>,
    cached_skin_hash: Option<&str>,
) -> Presence {
    let clean_ign = account_name.map(str::trim).filter(|s| !s.is_empty());
    let details = if raw.in_game && raw.details.trim().is_empty() {
        match clean_ign {
            Some(ign) => format!("Playing as {ign}"),
            None => "Playing Minecraft".to_string(),
        }
    } else {
        raw.details.trim().to_string()
    };

    let known_server = if raw.in_game {
        raw.server_address
            .as_deref()
            .and_then(lookup_well_known_server)
    } else {
        None
    };

    if let Some(server) = known_server {
        return Presence {
            details: clip(&details),
            state: Some(clip(&format!("Server: {}", server.display_ip))),
            started_at: raw.started_at,
            large_image: Some(server.icon_url),
            large_text: Some(clip(server.name)),
            small_image: Some(LARGE_IMAGE_KEY.to_string()),
            small_text: Some(MAPLE_APP_TITLE.to_string()),
            server_address: Some(server.display_ip),
            in_game: true,
        };
    }

    let state = raw
        .state
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(clip);

    let large_image = raw
        .large_image
        .as_deref()
        .map(sanitize_image_asset)
        .unwrap_or_else(|| LARGE_IMAGE_KEY.to_string());

    let large_text = raw
        .large_text
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(clip)
        .unwrap_or_else(|| MAPLE_APP_TITLE.to_string());

    let small_image = if raw.in_game {
        if large_image != LARGE_IMAGE_KEY {
            // Non-Maple large_image (such as a server logo passed directly) uses small Maple branding instead of player head.
            raw.small_image
                .as_deref()
                .and_then(|s| sanitize_small_image_for_large(s, &large_image))
                .or_else(|| Some(LARGE_IMAGE_KEY.to_string()))
        } else {
            let account_head = account_uuid.and_then(|u| skin_head_url(u, cached_skin_hash));
            match raw
                .small_image
                .as_deref()
                .and_then(|s| sanitize_small_image_for_large(s, &large_image))
            {
                Some(img) => Some(if !img.contains("?v=") {
                    account_head.unwrap_or(img)
                } else {
                    img
                }),
                None => account_head,
            }
        }
    } else {
        None
    };

    let small_text = if small_image.is_some() {
        Some(if large_image != LARGE_IMAGE_KEY {
            MAPLE_APP_TITLE.to_string()
        } else {
            raw.small_text
                .as_deref()
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(clip)
                .or_else(|| clean_ign.map(clip))
                .unwrap_or_else(|| MAPLE_APP_TITLE.to_string())
        })
    } else {
        None
    };

    Presence {
        details: clip(&details),
        state,
        started_at: raw.started_at,
        large_image: Some(large_image),
        large_text: Some(large_text),
        small_image,
        small_text,
        server_address: raw
            .server_address
            .as_deref()
            .and_then(normalize_server_address)
            .map(|(_, ip)| ip),
        in_game: raw.in_game,
    }
}

#[derive(Default)]
struct DiscordConnection {
    client: Option<DiscordIpcClient>,
    last_sent: Option<(Presence, Instant)>,
    desired: Option<(String, Presence)>,
}

/// Keeps the pipe to Discord open between updates and prevents redundant/rate-limited writes.
#[derive(Default)]
pub struct DiscordState {
    conn: Mutex<DiscordConnection>,
}

/// Discord limits text fields to 128 characters.
fn clip(s: &str) -> String {
    s.chars().take(MAX_TEXT_CHARS).collect()
}

struct BuiltFields {
    details: String,
    state: Option<String>,
    started_at: Option<i64>,
    large_image: String,
    large_text: String,
    small_image: Option<String>,
    small_text: Option<String>,
}

impl BuiltFields {
    fn from_presence(p: &Presence) -> Self {
        let large_image = p
            .large_image
            .as_deref()
            .map(sanitize_image_asset)
            .unwrap_or_else(|| LARGE_IMAGE_KEY.to_string());
        let large_text = p
            .large_text
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(clip)
            .unwrap_or_else(|| MAPLE_APP_TITLE.to_string());
        let small_image = p
            .small_image
            .as_deref()
            .and_then(|s| sanitize_small_image_for_large(s, &large_image));
        let small_text = small_image.as_ref().map(|_| {
            p.small_text
                .as_deref()
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(clip)
                .unwrap_or_else(|| MAPLE_APP_TITLE.to_string())
        });
        Self {
            details: clip(&p.details),
            state: p.state.as_deref().map(str::trim).filter(|s| !s.is_empty()).map(clip),
            started_at: p.started_at,
            large_image,
            large_text,
            small_image,
            small_text,
        }
    }
}

fn build<'a>(f: &'a BuiltFields) -> activity::Activity<'a> {
    let mut assets = activity::Assets::new()
        .large_image(&f.large_image)
        .large_text(&f.large_text);
    if let Some(si) = f.small_image.as_deref() {
        assets = assets.small_image(si);
        if let Some(st) = f.small_text.as_deref() {
            assets = assets.small_text(st);
        }
    }
    let mut a = activity::Activity::new()
        .details(&f.details)
        .assets(assets)
        .buttons(vec![activity::Button::new("Join the community", COMMUNITY_URL)]);
    if let Some(s) = f.state.as_deref() {
        a = a.state(s);
    }
    if let Some(t) = f.started_at {
        a = a.timestamps(activity::Timestamps::new().start(t));
    }
    a
}

fn should_skip_ipc(
    last_sent: Option<&(Presence, Instant)>,
    next: &Presence,
    now: Instant,
    connected: bool,
) -> bool {
    let Some((prev, at)) = last_sent else {
        return false;
    };
    if !connected {
        return false;
    }
    if prev == next {
        return true;
    }
    // Meaningful transitions (entering/leaving game, joining/switching server, changing player or skin asset)
    // bypass the throttle so Discord updates immediately. Rapid launcher page flips are throttled.
    let same_context = prev.in_game == next.in_game
        && prev.state == next.state
        && prev.details == next.details
        && prev.large_image == next.large_image
        && prev.small_image == next.small_image
        && prev.small_text == next.small_text
        && prev.server_address == next.server_address;
    same_context && now.duration_since(*at) < MIN_UPDATE_INTERVAL
}

impl DiscordState {
    /// Shows `p` on Discord. `Ok(true)` = shown, `Ok(false)` = Discord is not running.
    pub fn set(&self, app_id: &str, p: &Presence) -> Result<bool, String> {
        let mut conn = self
            .conn
            .lock()
            .map_err(|_| "Discord state is unavailable.".to_string())?;
        let canonical = normalize_presence(p, None, None, None);
        conn.desired = Some((app_id.to_string(), canonical.clone()));
        Self::send_locked(&mut conn, app_id, &canonical)
    }

    /// Returns the most recently requested presence payload (if active and not cleared).
    pub fn current_desired(&self) -> Option<(String, Presence)> {
        self.conn
            .lock()
            .ok()
            .and_then(|conn| conn.desired.clone())
    }

    /// Re-sends the active presence if Discord wasn't connected yet (e.g. while running in background tray).
    pub fn ensure_connected(&self) -> Result<bool, String> {
        let mut conn = self
            .conn
            .lock()
            .map_err(|_| "Discord state is unavailable.".to_string())?;
        let Some((app_id, canonical)) = conn.desired.clone() else {
            return Ok(false);
        };
        if conn.client.is_some() {
            return Ok(true);
        }
        Self::send_locked(&mut conn, &app_id, &canonical)
    }

    fn send_locked(conn: &mut DiscordConnection, app_id: &str, canonical: &Presence) -> Result<bool, String> {
        let now = Instant::now();
        if should_skip_ipc(conn.last_sent.as_ref(), canonical, now, conn.client.is_some()) {
            return Ok(true);
        }

        let fields = BuiltFields::from_presence(canonical);
        // Two tries: the second one reconnects if Discord was restarted since the last update.
        for _ in 0..2 {
            if conn.client.is_none() {
                let mut client = DiscordIpcClient::new(app_id).map_err(|e| e.to_string())?;
                if client.connect().is_err() {
                    conn.last_sent = None;
                    return Ok(false); // Discord is not running
                }
                conn.client = Some(client);
            }
            if let Some(client) = conn.client.as_mut() {
                if client.set_activity(build(&fields)).is_ok() {
                    conn.last_sent = Some((canonical.clone(), Instant::now()));
                    return Ok(true);
                }
            }
            if let Some(mut dead) = conn.client.take() {
                let _ = dead.close();
            }
        }
        conn.last_sent = None;
        Ok(false)
    }

    /// Removes the status by closing the pipe (Discord clears a status when its app disconnects).
    pub fn clear(&self) {
        if let Ok(mut conn) = self.conn.lock() {
            conn.desired = None;
            conn.last_sent = None;
            if let Some(mut client) = conn.client.take() {
                let _ = client.close();
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample_base() -> Presence {
        Presence {
            details: "Playing as Notch".into(),
            state: Some("Instance: Custom Survival".into()),
            started_at: Some(1234),
            large_image: None,
            large_text: None,
            small_image: None,
            small_text: None,
            server_address: None,
            in_game: true,
        }
    }

    #[test]
    fn app_ids_are_17_to_20_digits() {
        assert!(is_valid_app_id("123456789012345678"));
        assert!(!is_valid_app_id("12345"));
        assert!(!is_valid_app_id("12345678901234567x"));
        assert!(!is_valid_app_id(""));
        assert!(!is_valid_app_id("123456789012345678901"));
    }

    #[test]
    fn maple_has_its_own_application_id_built_in() {
        assert!(is_valid_app_id(DEFAULT_APP_ID));
        assert!(builtin_app_id().is_some());
    }

    #[test]
    fn presence_comes_from_camel_case_json() {
        let p: Presence = serde_json::from_str(
            r#"{"details":"Playing as Steve","state":"Instance: Survival","startedAt":1700000000,"largeImage":"https://mapleclient.net/apple-touch-icon.png","largeText":"Maple Client","smallImage":"https://crafthead.net/helm/069a79f444e94726a5befca90e38aaf5/256.png","smallText":"Steve","inGame":true}"#,
        )
        .unwrap();
        assert_eq!(p.details, "Playing as Steve");
        assert_eq!(p.state.as_deref(), Some("Instance: Survival"));
        assert_eq!(p.started_at, Some(1_700_000_000));
        assert!(p.in_game);
        assert_eq!(p.large_image.as_deref(), Some(LARGE_IMAGE_KEY));
        assert_eq!(p.large_text.as_deref(), Some("Maple Client"));
        assert_eq!(
            p.small_image.as_deref(),
            Some("https://crafthead.net/helm/069a79f444e94726a5befca90e38aaf5/256.png")
        );
        assert_eq!(p.small_text.as_deref(), Some("Steve"));

        let q: Presence = serde_json::from_str(r#"{"details":"In the launcher"}"#).unwrap();
        assert_eq!(q.state, None);
        assert_eq!(q.started_at, None);
        assert!(!q.in_game);
    }

    #[test]
    fn clean_uuid_validates_and_normalizes_hex_ids() {
        assert_eq!(
            clean_uuid("069A79F4-44E9-4726-A5BE-FCA90E38AAF5").as_deref(),
            Some("069a79f444e94726a5befca90e38aaf5")
        );
        assert_eq!(clean_uuid("not-a-uuid"), None);
        assert_eq!(clean_uuid(""), None);
    }

    #[test]
    fn skin_head_url_builds_public_helm_url_with_optional_skin_hash_and_no_tokens() {
        let url = skin_head_url("069a79f4-44e9-4726-a5be-fca90e38aaf5", Some("abcdef1234567890")).unwrap();
        assert_eq!(
            url,
            "https://crafthead.net/helm/069a79f444e94726a5befca90e38aaf5/256.png?v=abcdef123456"
        );
        // Invalid skin hash characters are ignored instead of poisoning the URL.
        let plain = skin_head_url("069a79f4-44e9-4726-a5be-fca90e38aaf5", Some("bad&token=secret")).unwrap();
        assert_eq!(
            plain,
            "https://crafthead.net/helm/069a79f444e94726a5befca90e38aaf5/256.png"
        );
        assert_eq!(skin_head_url("invalid", None), None);
    }

    #[test]
    fn image_sanitization_enforces_maple_branding_and_blocks_unsafe_urls() {
        assert_eq!(sanitize_image_asset(LARGE_IMAGE_KEY), LARGE_IMAGE_KEY);
        assert_eq!(sanitize_image_asset("cirrus_logo"), LARGE_IMAGE_KEY);
        assert_eq!(
            sanitize_image_asset("https://crafthead.net/helm/069a79f444e94726a5befca90e38aaf5/256.png"),
            LARGE_IMAGE_KEY
        );
        assert_eq!(
            sanitize_image_asset("https://api.mcstatus.io/v2/icon/mc.hypixel.net"),
            "https://api.mcstatus.io/v2/icon/mc.hypixel.net"
        );

        assert_eq!(
            sanitize_small_image_asset("https://crafthead.net/helm/069a79f444e94726a5befca90e38aaf5/256.png?v=1234").as_deref(),
            Some("https://crafthead.net/helm/069a79f444e94726a5befca90e38aaf5/256.png?v=1234")
        );
        assert_eq!(sanitize_small_image_asset("cirrus_logo"), None);
        assert_eq!(sanitize_small_image_asset(LARGE_IMAGE_KEY), None);
        // Maple logo is allowed as small_image specifically when large_image is a server logo.
        assert_eq!(
            sanitize_small_image_for_large(
                LARGE_IMAGE_KEY,
                "https://api.mcstatus.io/v2/icon/mc.hypixel.net"
            )
            .as_deref(),
            Some(LARGE_IMAGE_KEY)
        );
        // But not duplicated when large_image is already Maple logo.
        assert_eq!(sanitize_small_image_for_large(LARGE_IMAGE_KEY, LARGE_IMAGE_KEY), None);

        // Reject HTTP, embedded credentials, sensitive query keys, and untrusted hosts.
        for unsafe_url in [
            "http://crafthead.net/helm/069a79f444e94726a5befca90e38aaf5/256.png",
            "https://user:pass@crafthead.net/helm/069a79f444e94726a5befca90e38aaf5/256.png",
            "https://crafthead.net/helm/069a79f444e94726a5befca90e38aaf5/256.png?token=ms-secret",
            "https://crafthead.net/helm/069a79f444e94726a5befca90e38aaf5/256.png?access_token=abc",
            "https://evil.example/avatar.png",
            "https://crafthead.net:8443/helm/abc",
            "https://api.mcstatus.io/v2/icon/bad/path",
        ] {
            assert_eq!(sanitize_image_asset(unsafe_url), LARGE_IMAGE_KEY, "{unsafe_url}");
            assert_eq!(sanitize_small_image_asset(unsafe_url), None, "{unsafe_url}");
        }
    }

    #[test]
    fn normalize_presence_assigns_maple_logo_large_and_skin_head_small_with_clean_fallback() {
        let base = sample_base();
        let with_account = normalize_presence(
            &base,
            Some("069a79f444e94726a5befca90e38aaf5"),
            Some("Notch"),
            Some("abc123def456"),
        );
        assert_eq!(with_account.large_image.as_deref(), Some(LARGE_IMAGE_KEY));
        assert_eq!(with_account.large_text.as_deref(), Some("Maple Client"));
        assert_eq!(
            with_account.small_image.as_deref(),
            Some("https://crafthead.net/helm/069a79f444e94726a5befca90e38aaf5/256.png?v=abc123def456")
        );
        assert_eq!(with_account.small_text.as_deref(), Some("Notch"));

        // Legacy cirrus_logo input is replaced with actual Maple logo, and missing/invalid skin omits small_image cleanly.
        let legacy_or_offline = normalize_presence(
            &Presence {
                large_image: Some("cirrus_logo".into()),
                small_image: Some("cirrus_logo".into()),
                ..base.clone()
            },
            None,
            Some("OfflineBuilder"),
            None,
        );
        assert_eq!(legacy_or_offline.large_image.as_deref(), Some(LARGE_IMAGE_KEY));
        assert_eq!(legacy_or_offline.large_text.as_deref(), Some("Maple Client"));
        assert_eq!(legacy_or_offline.small_image, None);
        assert_eq!(legacy_or_offline.small_text, None);

        // Launcher idle never attaches small_image.
        let launcher_idle = normalize_presence(
            &Presence {
                in_game: false,
                small_image: Some("https://crafthead.net/helm/069a79f444e94726a5befca90e38aaf5/256.png".into()),
                ..base
            },
            Some("069a79f444e94726a5befca90e38aaf5"),
            Some("Notch"),
            Some("abc123def456"),
        );
        assert_eq!(launcher_idle.large_image.as_deref(), Some(LARGE_IMAGE_KEY));
        assert_eq!(launcher_idle.small_image, None);
        assert_eq!(launcher_idle.small_text, None);
    }

    #[test]
    fn well_known_server_swaps_large_to_server_logo_and_small_to_maple_logo_with_ip() {
        let base = Presence {
            server_address: Some("play.hypixel.net:25565".into()),
            ..sample_base()
        };
        let on_hypixel = normalize_presence(
            &base,
            Some("069a79f444e94726a5befca90e38aaf5"),
            Some("Notch"),
            Some("abc123def456"),
        );
        assert_eq!(
            on_hypixel.large_image.as_deref(),
            Some("https://api.mcstatus.io/v2/icon/mc.hypixel.net")
        );
        assert_eq!(on_hypixel.large_text.as_deref(), Some("Hypixel"));
        assert_eq!(on_hypixel.small_image.as_deref(), Some(LARGE_IMAGE_KEY));
        assert_eq!(on_hypixel.small_text.as_deref(), Some("Maple Client"));
        assert_eq!(on_hypixel.state.as_deref(), Some("Server: play.hypixel.net"));
        assert_eq!(on_hypixel.details, "Playing as Notch");
        assert_eq!(on_hypixel.server_address.as_deref(), Some("play.hypixel.net"));
    }

    #[test]
    fn log_line_parser_detects_server_connect_and_disconnect() {
        assert_eq!(
            parse_log_server_transition("[12:00:01] [Render thread/INFO]: Connecting to mc.hypixel.net., 25565"),
            Some(Some("mc.hypixel.net".to_string()))
        );
        assert_eq!(
            parse_log_server_transition("[12:00:01] [Render thread/INFO]: Connecting to 2b2t.org, 25566"),
            Some(Some("2b2t.org:25566".to_string()))
        );
        assert_eq!(
            parse_log_server_transition("[12:10:00] [Render thread/INFO]: Stopping!"),
            Some(None)
        );
        assert_eq!(
            parse_log_server_transition("[12:10:00] [Render thread/INFO]: Chat message hello"),
            None
        );
    }

    #[test]
    fn rate_limit_dedups_identical_payloads_and_allows_instance_or_skin_switches() {
        let now = Instant::now();
        let a = normalize_presence(
            &Presence {
                details: "Playing as Notch".into(),
                state: Some("Instance: Alpha".into()),
                started_at: Some(100),
                large_image: Some(LARGE_IMAGE_KEY.into()),
                large_text: Some("Maple Client".into()),
                small_image: Some("https://crafthead.net/helm/069a79f444e94726a5befca90e38aaf5/256.png?v=111".into()),
                small_text: Some("Notch".into()),
                server_address: None,
                in_game: true,
            },
            None,
            None,
            None,
        );
        assert!(should_skip_ipc(Some(&(a.clone(), now)), &a, now + Duration::from_secs(1), true));
        // Not connected yet -> do not skip.
        assert!(!should_skip_ipc(Some(&(a.clone(), now)), &a, now + Duration::from_secs(1), false));
        // Switching instance must go through immediately even within 1 second.
        let mut switched_instance = a.clone();
        switched_instance.state = Some("Instance: Beta".into());
        assert!(!should_skip_ipc(Some(&(a.clone(), now)), &switched_instance, now + Duration::from_millis(200), true));
        // Updating the player's skin head (small_image) must also go through immediately.
        let mut updated_skin = a.clone();
        updated_skin.small_image = Some("https://crafthead.net/helm/069a79f444e94726a5befca90e38aaf5/256.png?v=222".into());
        assert!(!should_skip_ipc(Some(&(a, now)), &updated_skin, now + Duration::from_millis(200), true));
    }

    #[test]
    fn long_text_is_clipped() {
        assert_eq!(clip(&"a".repeat(300)).chars().count(), 120);
        assert_eq!(clip("short"), "short");
    }

    #[test]
    fn without_discord_running_nothing_breaks() {
        // Clearing with no connection is a no-op.
        DiscordState::default().clear();
    }
}
