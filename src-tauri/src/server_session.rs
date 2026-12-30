//! Which multiplayer server the running game is on, as the player chose it.
//!
//! Large networks hand a player over to one of their proxies with Minecraft's transfer packet (1.20.5 and newer): `pvphq.com`
//! answers, and one second later the game connects to `play.md-es.pvphq.com`. The game writes the same "Connecting to" line for
//! that as for a server the player picked, so a proxy used to look like a server of its own: it was saved in the player's
//! recent servers and shown on Discord.
//!
//! What tells the two apart is the line before it. A transfer drops the old connection ("Client disconnected with reason")
//! and connects again in the same tick. This module keeps the address the player chose through any number of transfers.

use crate::server_recognition::normalize_server_target;
use serde::Serialize;
use std::collections::BTreeSet;
use std::path::Path;
use std::time::{Duration, Instant};

/// The game drops a connection and opens the next one in one tick when it is transferred. A player needs longer.
const SAME_TICK_SECS: u32 = 1;
/// How long a dropped connection may wait for its next line before the player counts as gone.
const DROP_WAIT: Duration = Duration::from_millis(1500);
/// The mod says "no server" while the game changes proxies. That is believed only once this has passed.
const HANDOVER: Duration = Duration::from_secs(30);

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum LogEvent {
    Connecting(String),
    /// The connection was dropped. `transfer`: the game itself says that it is being handed over (English only).
    Dropped { transfer: bool },
    Left,
}

/// Reads one line of Minecraft's log. Chat is written to the same log, so only what follows the header counts.
pub fn parse_log_line(line: &str) -> Option<LogEvent> {
    let text = message(line);
    if let Some(rest) = text.strip_prefix("Connecting to ") {
        return connecting_address(rest).map(LogEvent::Connecting);
    }
    if let Some(reason) = text.strip_prefix("Client disconnected with reason: ") {
        return Some(LogEvent::Dropped { transfer: reason.trim() == "Transferred to another server" });
    }
    const LEFT: [&str; 7] = [
        "Saving chunks for level",
        "Stopping!",
        "Stopping worker threads",
        "Disconnected from server",
        "Starting integrated minecraft server",
        "Stopping singleplayer server",
        "Couldn't connect to server",
    ];
    LEFT.iter().any(|start| text.starts_with(start)).then_some(LogEvent::Left)
}

/// "[14:02:58] [Render thread/INFO]: text" without its header. Forge writes one more bracket.
fn message(line: &str) -> &str {
    if line.starts_with('[') {
        if let Some(at) = line.find("]: ") {
            return &line[at + 3..];
        }
    }
    line
}

/// Seconds since midnight from "[14:02:58] ..." or "[30Dec2026 14:02:58.123] ...".
fn clock(line: &str) -> Option<u32> {
    let stamp = line.strip_prefix('[')?.split(']').next()?;
    let time = stamp.rsplit(' ').next()?.split('.').next()?;
    let mut parts = time.split(':').map(|p| p.parse::<u32>().ok());
    let (h, m, s) = (parts.next()??, parts.next()??, parts.next()??);
    (h < 24 && m < 60 && s < 61).then_some(h * 3600 + m * 60 + s)
}

fn connecting_address(rest: &str) -> Option<String> {
    let mut parts = rest.splitn(2, ',');
    let host = parts.next()?.trim();
    let port = parts.next().and_then(|p| {
        let digits: String = p.trim().chars().take_while(char::is_ascii_digit).collect();
        digits.parse::<u16>().ok()
    });
    let known = normalize_server_target(host);
    let address = match port {
        Some(port) if port != 25565 && !known.as_ref().is_some_and(|t| t.port.is_some()) => format!("{host}:{port}"),
        _ => host.to_string(),
    };
    normalize_server_target(&address).map(|t| t.display_ip)
}

fn same_tick(dropped: Option<u32>, now: Option<u32>) -> bool {
    match (dropped, now) {
        (Some(a), Some(b)) => (b + 86_400 - a) % 86_400 <= SAME_TICK_SECS,
        // Without clocks the lines were still next to each other.
        _ => true,
    }
}

struct Drop {
    clock: Option<u32>,
    transfer: bool,
    seen: Instant,
}

/// The server of the running game. Owned by the launcher, fed by the game's log and by the Maple mod.
#[derive(Default)]
pub struct ServerSession {
    chosen: Option<String>,
    /// The server that was left last, in case the leaving turns out to be the first half of a transfer.
    left: Option<(String, Instant)>,
    dropped: Option<Drop>,
    handover_until: Option<Instant>,
}

impl ServerSession {
    pub fn current(&self) -> Option<&str> {
        self.chosen.as_deref()
    }

    /// A new game, with the server it was started for, if any.
    pub fn start(&mut self, server: Option<String>) {
        *self = Self { chosen: server, ..Self::default() };
    }

    pub fn log_line(&mut self, line: &str, now: Instant) {
        let at = clock(line);
        let event = parse_log_line(line);
        let dropped = self.dropped.take();
        match event {
            Some(LogEvent::Connecting(address)) => {
                if let Some(drop) = dropped {
                    if drop.transfer || same_tick(drop.clock, at) {
                        self.transferred(address, now);
                        return;
                    }
                }
                self.handover_until = None;
                self.chosen = Some(address);
            }
            Some(LogEvent::Dropped { transfer }) => {
                self.dropped = Some(Drop { clock: at, transfer, seen: now });
            }
            Some(LogEvent::Left) => self.leave(now),
            None => {
                // Another line in the same second can come between the two halves of a transfer.
                if let Some(drop) = dropped {
                    if at.is_none() || same_tick(drop.clock, at) {
                        self.dropped = Some(drop);
                    } else {
                        self.leave(now);
                    }
                }
            }
        }
    }

    /// Call this after each read of the log: a dropped connection that nothing followed was the end of the visit.
    pub fn settle(&mut self, now: Instant) {
        if self.dropped.as_ref().is_some_and(|d| now.duration_since(d.seen) >= DROP_WAIT) {
            self.dropped = None;
            self.leave(now);
        }
    }

    /// What the mod reads from the game: the entry the player picked, which the game keeps through transfers.
    pub fn mod_report(&mut self, server: Option<String>, now: Instant) {
        match server {
            Some(address) => {
                self.handover_until = None;
                self.dropped = None;
                self.chosen = Some(address);
            }
            None => {
                let handing_over = self.dropped.is_some() || self.handover_until.is_some_and(|until| now < until);
                if !handing_over {
                    self.leave(now);
                }
            }
        }
    }

    fn transferred(&mut self, address: String, now: Instant) {
        self.handover_until = Some(now + HANDOVER);
        if self.chosen.is_none() {
            // The mod can report the gap before the log is read.
            let recent = self.left.take().filter(|(_, at)| now.duration_since(*at) < Duration::from_secs(10));
            self.chosen = Some(recent.map_or(address, |(server, _)| server));
        }
    }

    fn leave(&mut self, now: Instant) {
        self.handover_until = None;
        if let Some(server) = self.chosen.take() {
            self.left = Some((server, now));
        }
    }
}

/// True for an address that others may see: a public name. Bare IP addresses can be somebody's home or an internal proxy.
pub fn is_shareable(address: &str) -> bool {
    let Some(target) = normalize_server_target(address) else { return false };
    let host = target.host.to_ascii_lowercase();
    const PRIVATE_ENDINGS: [&str; 7] = [".local", ".localhost", ".lan", ".home", ".internal", ".intranet", ".home.arpa"];
    !target.is_ip && host.contains('.') && !PRIVATE_ENDINGS.iter().any(|end| host.ends_with(end))
}

/// What is known about the addresses that older versions of the launcher saved.
#[derive(Debug, Default, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ServerEvidence {
    /// Proxies that a server handed the player to, with the address the player had picked.
    pub transfers: Vec<(String, String)>,
    /// Addresses in the player's own Minecraft server lists.
    pub listed: Vec<String>,
}

const MAX_EVIDENCE_BYTES: u64 = 8 * 1024 * 1024;

fn read_small(path: &Path) -> Option<Vec<u8>> {
    let size = std::fs::metadata(path).ok()?.len();
    (size <= MAX_EVIDENCE_BYTES).then(|| std::fs::read(path).ok()).flatten()
}

/// Looks through the last log and the server list of every game folder.
pub fn evidence(game_dirs: &[std::path::PathBuf]) -> ServerEvidence {
    let mut transfers = BTreeSet::new();
    let mut listed = BTreeSet::new();
    let now = Instant::now();
    for dir in game_dirs {
        if let Some(log) = read_small(&dir.join("logs").join("latest.log")) {
            let mut session = ServerSession::default();
            for line in String::from_utf8_lossy(&log).lines() {
                session.log_line(line, now);
                if let (Some(LogEvent::Connecting(to)), Some(from)) = (parse_log_line(line), session.current()) {
                    if to != from {
                        transfers.insert((to, from.to_string()));
                    }
                }
            }
        }
        if let Some(list) = read_small(&dir.join("servers.dat")) {
            listed.extend(listed_addresses(&list));
        }
    }
    ServerEvidence { transfers: transfers.into_iter().collect(), listed: listed.into_iter().collect() }
}

/// The `ip` texts in Minecraft's `servers.dat` (uncompressed NBT: type 8, name length 2, "ip", length, text).
fn listed_addresses(data: &[u8]) -> Vec<String> {
    const TAG: [u8; 5] = [8, 0, 2, b'i', b'p'];
    let mut found = Vec::new();
    for (at, part) in data.windows(TAG.len()).enumerate() {
        if part != TAG {
            continue;
        }
        let start = at + TAG.len() + 2;
        let Some(length) = data.get(start - 2..start).map(|l| usize::from(u16::from_be_bytes([l[0], l[1]]))) else { continue };
        let text = data.get(start..start + length).and_then(|t| std::str::from_utf8(t).ok());
        found.extend(text.and_then(normalize_server_target).map(|t| t.display_ip));
    }
    found
}

#[cfg(test)]
mod tests {
    use super::*;

    fn play(lines: &[&str]) -> ServerSession {
        let mut session = ServerSession::default();
        for line in lines {
            session.log_line(line, Instant::now());
        }
        session
    }

    #[test]
    fn a_transfer_keeps_the_server_the_player_picked() {
        // The lines a real 1.21.11 wrote on a network with regional proxies, with other names.
        let mut session = play(&[
            "[14:02:55] [Render thread/INFO]: Connecting to network.example, 25565",
            "[14:02:57] [Render thread/INFO]: Loaded 22 advancements",
            "[14:02:58] [Render thread/WARN]: Client disconnected with reason: Transferred to another server",
            "[14:02:58] [Render thread/INFO]: Connecting to play.md-es.network.example, 25565",
            "[14:08:34] [Render thread/WARN]: Client disconnected with reason: Transferred to another server",
            "[14:08:34] [Render thread/INFO]: Connecting to play.lon-uk.network.example, 25565",
        ]);
        assert_eq!(session.current(), Some("network.example"));
        session.log_line("[14:12:15] [Render thread/INFO]: Connecting to other.example, 25565", Instant::now());
        assert_eq!(session.current(), Some("other.example"));
    }

    #[test]
    fn a_transfer_is_known_in_every_language_and_across_midnight() {
        let session = play(&[
            "[23:59:50] [Render thread/INFO]: Connecting to network.example, 25565",
            "[23:59:59] [Render thread/WARN]: Client disconnected with reason: Auf einen anderen Server übertragen",
            "[00:00:00] [Render thread/INFO]: Connecting to 10.0.3.7, 25571",
        ]);
        assert_eq!(session.current(), Some("network.example"));
    }

    #[test]
    fn regional_addresses_the_player_picked_stay_separate_servers() {
        let session = play(&[
            "[10:00:00] [Render thread/INFO]: Connecting to eu.network.example, 25565",
            "[10:05:00] [Render thread/INFO]: Connecting to na.network.example, 25565",
        ]);
        assert_eq!(session.current(), Some("na.network.example"));
        let kicked = play(&[
            "[10:00:00] [Render thread/INFO]: Connecting to eu.network.example, 25565",
            "[10:01:00] [Render thread/WARN]: Client disconnected with reason: Kicked",
            "[10:01:04] [Render thread/INFO]: Connecting to na.network.example, 25565",
        ]);
        assert_eq!(kicked.current(), Some("na.network.example"));
    }

    #[test]
    fn a_dropped_connection_ends_the_visit_after_a_moment() {
        let start = Instant::now();
        let mut session = ServerSession::default();
        session.log_line("[10:00:00] [Render thread/INFO]: Connecting to a.example, 25565", start);
        session.log_line("[10:01:00] [Render thread/WARN]: Client disconnected with reason: Timed out", start);
        session.settle(start + Duration::from_millis(700));
        assert_eq!(session.current(), Some("a.example"));
        session.settle(start + Duration::from_millis(1600));
        assert_eq!(session.current(), None);
    }

    #[test]
    fn the_mods_gap_during_a_transfer_is_not_a_departure() {
        let start = Instant::now();
        let mut session = ServerSession::default();
        session.mod_report(Some("network.example".into()), start);
        // The mod is faster than the log.
        session.mod_report(None, start);
        assert_eq!(session.current(), None);
        session.log_line("[10:01:00] [Render thread/WARN]: Client disconnected with reason: Transferred to another server", start);
        session.log_line("[10:01:00] [Render thread/INFO]: Connecting to play.lon-uk.network.example, 25565", start);
        assert_eq!(session.current(), Some("network.example"));
        session.mod_report(None, start + Duration::from_secs(1));
        assert_eq!(session.current(), Some("network.example"));
        session.mod_report(Some("network.example".into()), start + Duration::from_secs(2));
        session.mod_report(None, start + Duration::from_secs(9));
        assert_eq!(session.current(), None);
    }

    #[test]
    fn the_mod_corrects_a_quick_change_of_server() {
        // Maple's own "change server" leaves and joins in one tick, like a transfer.
        let now = Instant::now();
        let mut session = play(&[
            "[10:00:00] [Render thread/INFO]: Connecting to a.example, 25565",
            "[10:01:00] [Render thread/WARN]: Client disconnected with reason: Quitting",
            "[10:01:00] [Render thread/INFO]: Connecting to b.example, 25565",
        ]);
        session.mod_report(Some("b.example".into()), now);
        assert_eq!(session.current(), Some("b.example"));
    }

    #[test]
    fn chat_cannot_pretend_to_be_a_connection() {
        let session = play(&[
            "[10:00:00] [Render thread/INFO]: Connecting to a.example, 25565",
            "[10:00:09] [Render thread/INFO]: [CHAT] Connecting to evil.example, 25565",
            "[10:00:10] [Render thread/INFO]: [CHAT] <x> Stopping! Lost connection: haha",
        ]);
        assert_eq!(session.current(), Some("a.example"));
    }

    #[test]
    fn log_lines_of_every_format_are_read() {
        let connecting = |line: &str| match parse_log_line(line) {
            Some(LogEvent::Connecting(address)) => address,
            other => panic!("{line}: {other:?}"),
        };
        for (line, address) in [
            ("[12:00:01] [Render thread/INFO]: Connecting to mc.hypixel.net., 25565", "mc.hypixel.net"),
            ("[12:00:01] [Render thread/INFO]: Connecting to 2b2t.org, 25566", "2b2t.org:25566"),
            ("[12:00:01] [Render thread/INFO]: Connecting to play.wynncraft.com/104.18.10.2, 25565", "play.wynncraft.com"),
            ("[12:00:01] [Render thread/INFO]: Connecting to /198.51.100.4:25566", "198.51.100.4:25566"),
            ("[12:00:01] [Client thread/INFO]: Connecting to [2001:db8::1]:25566", "[2001:db8::1]:25566"),
            ("[30Dec2026 14:02:58.123] [Render thread/INFO] [net.minecraft.X/]: Connecting to a.example, 25565", "a.example"),
        ] {
            assert_eq!(connecting(line), address);
        }
        assert_eq!(parse_log_line("[12:10:00] [Render thread/INFO]: Stopping!"), Some(LogEvent::Left));
        assert_eq!(parse_log_line("[12:10:00] [Server thread/INFO]: Starting integrated minecraft server version 1.8.9"), Some(LogEvent::Left));
        assert_eq!(parse_log_line("[12:10:00] [Render thread/INFO]: Loaded 7 recipes"), None);
    }

    #[test]
    fn only_public_names_are_shared() {
        for hidden in ["10.0.3.7:25571", "192.168.0.4", "localhost", "203.0.113.9", "[2001:db8::1]:25566", "proxy-7.internal", "nas.local", "lobby"] {
            assert!(!is_shareable(hidden), "{hidden}");
        }
        assert!(is_shareable("play.example.net:25566"));
    }

    #[test]
    fn older_logs_and_server_lists_tell_proxies_from_servers() {
        let dir = std::env::temp_dir().join(format!("maple-evidence-{}", std::process::id()));
        std::fs::create_dir_all(dir.join("logs")).unwrap();
        std::fs::write(
            dir.join("logs/latest.log"),
            "[14:02:55] [Render thread/INFO]: Connecting to network.example, 25565\n\
             [14:02:58] [Render thread/WARN]: Client disconnected with reason: Transferred to another server\n\
             [14:02:58] [Render thread/INFO]: Connecting to play.md-es.network.example, 25565\n",
        )
        .unwrap();
        let mut list = vec![10, 0, 0, 8, 0, 2, b'i', b'p', 0, 12];
        list.extend(b"eu.example:25");
        std::fs::write(dir.join("servers.dat"), &list).unwrap();
        let found = evidence(&[dir.clone(), dir.join("missing")]);
        let _ = std::fs::remove_dir_all(&dir);
        assert_eq!(found.transfers, vec![("play.md-es.network.example".to_string(), "network.example".to_string())]);
        assert_eq!(found.listed, vec!["eu.example:2".to_string()]);
    }
}
