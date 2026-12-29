//! Play sessions on this PC, and sending them to the player's Maple account.
//!
//! One file, `play-sessions.json` in the game folder, holds the last sessions and what the website already has. The game never
//! waits for any of this: the thread that watches the game only writes the file, and one other thread does the sending. When the
//! website can't be reached the sessions stay here and go out later.
//!
//! Every report is the whole state of a session (`docs/API_CONTRACT.md` of the website), so an answer that got lost, a report
//! that is sent twice or a crash in between can't count anything twice.

use crate::maple_auth::{self, MapleApiError, MapleApiErrorKind, MapleAuthState, MapleSecretStore};
use serde::{Deserialize, Serialize};
use std::fs;
use std::path::Path;
use std::sync::{Condvar, Mutex, MutexGuard};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

const FILE: &str = "play-sessions.json";
/// Sessions that ended sooner are neither shown nor sent.
const SHORTEST_MS: u64 = 60_000;
/// While the game runs, the website hears about it this often.
const REPORT_EVERY_MS: u64 = 5 * 60_000;
/// How often the running session is written to disk, and so the most a power cut can lose.
const SAVE_EVERY: Duration = Duration::from_secs(20);
/// A longer pause between two looks at the game means that the PC slept. That time was not played.
const LONGEST_STEP: Duration = Duration::from_secs(30);
const MAX_KEPT: usize = 200;
/// The website refuses older ones.
const MAX_AGE_MS: u64 = 59 * 24 * 60 * 60_000;
const MAX_BATCH: usize = 25;

static FILE_LOCK: Mutex<()> = Mutex::new(());

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct PlaySession {
    pub session_id: String,
    /// The verified Microsoft account that played. `None` in offline mode, which stays on this PC.
    pub minecraft_uuid: Option<String>,
    pub minecraft_version: String,
    pub loader: String,
    pub started_at_ms: u64,
    pub played_ms: u64,
    pub ended: bool,
    #[serde(default)]
    pub server_address: Option<String>,
    /// What the website has confirmed.
    #[serde(default)]
    sent_ms: Option<u64>,
    /// Nothing is left to send: the website has the end, refused it, or sharing was off.
    #[serde(default)]
    settled: bool,
}

#[derive(Serialize, Deserialize, Debug, Clone)]
#[serde(rename_all = "camelCase")]
struct AccountCopy {
    minecraft_uuid: String,
    fetched_at_ms: u64,
    playtime: serde_json::Value,
}

#[derive(Serialize, Deserialize, Debug, Clone)]
#[serde(rename_all = "camelCase", default)]
struct Store {
    share: bool,
    /// Newest last.
    sessions: Vec<PlaySession>,
    /// The website's last answer, for when it can't be reached.
    account: Option<AccountCopy>,
}

impl Default for Store {
    fn default() -> Self {
        Store { share: true, sessions: Vec::new(), account: None }
    }
}

pub fn now_ms() -> u64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map_or(0, |d| d.as_millis() as u64)
}

fn load(root: &Path) -> Store {
    fs::read_to_string(root.join(FILE)).ok().and_then(|text| serde_json::from_str(&text).ok()).unwrap_or_default()
}

fn lock_file() -> MutexGuard<'static, ()> {
    FILE_LOCK.lock().unwrap_or_else(|broken| broken.into_inner())
}

fn change<T>(root: &Path, edit: impl FnOnce(&mut Store) -> T) -> T {
    let _guard = lock_file();
    let mut store = load(root);
    let result = edit(&mut store);
    if let Ok(text) = serde_json::to_string(&store) {
        let path = root.join(FILE);
        let part = path.with_extension("part");
        if fs::create_dir_all(root).is_ok() && fs::write(&part, text).is_ok() {
            let _ = fs::rename(&part, &path);
        }
    }
    result
}

/// Addresses inside someone's home say nothing useful and are nobody's business.
fn public_server(address: &str) -> Option<String> {
    let clean = address.trim().to_ascii_lowercase();
    let host = if clean.starts_with('[') || clean.matches(':').count() > 1 {
        return None;
    } else {
        clean.split(':').next().unwrap_or_default()
    };
    let local = host.is_empty()
        || !host.contains('.')
        || host.ends_with(".local")
        || host.ends_with(".lan")
        || host.parse::<std::net::Ipv4Addr>().is_ok_and(|ip| {
            ip.is_private() || ip.is_loopback() || ip.is_link_local() || ip.is_unspecified()
        });
    (!local && clean.len() <= 255).then_some(clean)
}

/// The session of the game that is running. Owned by the thread that watches the game.
pub struct RunningSession {
    session: PlaySession,
    last_step: Instant,
    last_save: Instant,
    reported_ms: Option<u64>,
}

impl RunningSession {
    pub fn start(root: &Path, session_id: String, minecraft_uuid: Option<String>, version: &str, loader: &str) -> Self {
        let minecraft_uuid = minecraft_uuid.as_deref().and_then(maple_auth::normalize_minecraft_uuid_key);
        let session = change(root, |store| {
            let session = PlaySession {
                session_id,
                settled: !store.share || minecraft_uuid.is_none(),
                minecraft_uuid,
                minecraft_version: version.to_string(),
                loader: loader.to_string(),
                started_at_ms: now_ms(),
                played_ms: 0,
                ended: false,
                server_address: None,
                sent_ms: None,
            };
            store.sessions.push(session.clone());
            let extra = store.sessions.len().saturating_sub(MAX_KEPT);
            store.sessions.drain(..extra);
            session
        });
        let now = Instant::now();
        RunningSession { session, last_step: now, last_save: now, reported_ms: None }
    }

    pub fn played_ms(&self) -> u64 {
        self.session.played_ms
    }

    pub fn joined(&mut self, server: &str) {
        if let Some(address) = public_server(server) {
            self.session.server_address = Some(address);
        }
    }

    /// Called every moment while the game runs.
    pub fn step(&mut self, root: &Path) {
        self.step_at(root, Instant::now());
    }

    fn step_at(&mut self, root: &Path, now: Instant) {
        let step = now.saturating_duration_since(self.last_step);
        self.last_step = now;
        if step <= LONGEST_STEP {
            self.session.played_ms += step.as_millis() as u64;
        }
        let played = self.session.played_ms;
        let report = played >= SHORTEST_MS && self.reported_ms.map_or(true, |at| played - at >= REPORT_EVERY_MS);
        if report || now.saturating_duration_since(self.last_save) >= SAVE_EVERY {
            self.save(root, now);
        }
        if report {
            self.reported_ms = Some(played);
            wake();
        }
    }

    pub fn end(mut self, root: &Path) -> u64 {
        self.step(root);
        self.session.ended = true;
        self.save(root, Instant::now());
        wake();
        self.session.played_ms
    }

    fn save(&mut self, root: &Path, now: Instant) {
        self.last_save = now;
        change(root, |store| {
            if self.session.ended && self.session.played_ms < SHORTEST_MS {
                store.sessions.retain(|s| s.session_id != self.session.session_id);
            } else if let Some(saved) = store.sessions.iter_mut().find(|s| s.session_id == self.session.session_id) {
                saved.played_ms = self.session.played_ms;
                saved.ended = self.session.ended;
                saved.server_address = self.session.server_address.clone();
            }
        });
    }
}

/// At the start of the launcher no game of ours is running, so whatever is still open was cut off.
pub fn close_cut_off_sessions(root: &Path) {
    if !root.join(FILE).is_file() {
        return;
    }
    change(root, |store| {
        store.sessions.retain(|s| s.ended || s.played_ms >= SHORTEST_MS);
        store.sessions.iter_mut().for_each(|s| s.ended = true);
    });
}

#[derive(Serialize, Debug)]
#[serde(rename_all = "camelCase")]
pub struct LocalActivity {
    pub share: bool,
    /// Sessions of a signed-in player that the website doesn't have yet.
    pub waiting: usize,
    /// Newest first.
    pub sessions: Vec<PlaySession>,
}

pub fn local_activity(root: &Path) -> LocalActivity {
    let store = {
        let _guard = lock_file();
        load(root)
    };
    LocalActivity {
        share: store.share,
        waiting: store.sessions.iter().filter(|s| s.ended && !s.settled).count(),
        sessions: store.sessions.into_iter().rev().filter(|s| s.played_ms >= SHORTEST_MS).take(10).collect(),
    }
}

/// Switching it off also keeps back what was not sent yet, and switching it on again doesn't send that later.
pub fn set_share(root: &Path, share: bool) {
    change(root, |store| {
        store.share = share;
        if !share {
            store.sessions.iter_mut().for_each(|s| s.settled = true);
        }
    });
}

fn due(store: &Store, uuid: &str, now: u64) -> Vec<PlaySession> {
    if !store.share {
        return Vec::new();
    }
    store
        .sessions
        .iter()
        .filter(|s| {
            !s.settled
                && s.minecraft_uuid.as_deref() == Some(uuid)
                && s.played_ms >= SHORTEST_MS
                && now.saturating_sub(s.started_at_ms) < MAX_AGE_MS
                && (s.ended || s.sent_ms.map_or(true, |sent| s.played_ms.saturating_sub(sent) >= REPORT_EVERY_MS / 2))
        })
        .take(MAX_BATCH)
        .cloned()
        .collect()
}

#[derive(Deserialize)]
struct ReportAnswer {
    accepted: Vec<String>,
    rejected: Vec<String>,
}

fn session_uuid(auth: &MapleAuthState) -> Option<String> {
    let guard = auth.session.lock().ok()?;
    maple_auth::normalize_minecraft_uuid_key(guard.as_ref()?.snapshot.minecraft_uuid.as_deref()?)
}

fn request<T: for<'de> Deserialize<'de>>(
    auth: &MapleAuthState,
    base: &str,
    store: &dyn MapleSecretStore,
    method: reqwest::Method,
    path: &str,
    body: Option<&serde_json::Value>,
) -> Result<T, MapleApiError> {
    let url = maple_auth::validate_api_url(&format!("{base}/client/{path}"))?;
    maple_auth::execute_with_refresh(auth, base, store, |session| {
        let mut request = maple_auth::shared_http_client()?
            .request(method.clone(), url.clone())
            .bearer_auth(&session.access_token)
            .timeout(Duration::from_secs(10));
        if let Some(body) = body {
            request = request.json(body);
        }
        let answer = request.send().map_err(|e| maple_auth::classify_reqwest_error("Could not reach Maple", &e))?;
        maple_auth::read_json_response(answer)
    })
}

/// Sends what is due for the signed-in player. `Ok(true)` when something was sent.
pub fn send_due(root: &Path, auth: &MapleAuthState, base: &str, secrets: &dyn MapleSecretStore) -> Result<bool, MapleApiError> {
    let Some(uuid) = session_uuid(auth) else { return Ok(false) };
    let sessions = {
        let _guard = lock_file();
        due(&load(root), &uuid, now_ms())
    };
    if sessions.is_empty() {
        return Ok(false);
    }
    let wire: Vec<_> = sessions
        .iter()
        .map(|s| {
            serde_json::json!({
                "sessionId": s.session_id,
                "minecraftVersion": s.minecraft_version,
                "loader": s.loader,
                "startedAtMs": s.started_at_ms,
                "playedSeconds": s.played_ms / 1000,
                "ended": s.ended,
                "serverAddress": s.server_address,
            })
        })
        .collect();
    let body = serde_json::json!({ "sentAtMs": now_ms(), "sessions": wire });
    let answer: ReportAnswer = request(auth, base, secrets, reqwest::Method::POST, "playtime/sessions", Some(&body))?;
    let settled_any = change(root, |store| {
        let mut any = false;
        for sent in &sessions {
            let accepted = answer.accepted.contains(&sent.session_id);
            let rejected = answer.rejected.contains(&sent.session_id);
            // The game may have run on, so only what was sent counts as confirmed.
            if let Some(saved) = store.sessions.iter_mut().find(|s| s.session_id == sent.session_id) {
                if accepted {
                    saved.sent_ms = Some(sent.played_ms);
                }
                saved.settled |= rejected || (accepted && sent.ended);
                any |= accepted || rejected;
            }
        }
        any
    });
    if settled_any {
        Ok(true)
    } else {
        // Over the website's daily limit. Asking again at once would not help.
        Err(MapleApiError::new(MapleApiErrorKind::RateLimited, None, "Maple took none of the sessions."))
    }
}

#[derive(Serialize, Debug, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct AccountPlaytime {
    /// As the website sent it (`PlaytimeSummaryDto`).
    pub playtime: serde_json::Value,
    pub fetched_at_ms: u64,
    /// The website could not be reached, and this is its last answer.
    pub offline: bool,
}

/// `Ok(None)` when nobody is signed in.
pub fn account_playtime(
    root: &Path,
    auth: &MapleAuthState,
    base: &str,
    secrets: &dyn MapleSecretStore,
) -> Result<Option<AccountPlaytime>, MapleApiError> {
    #[derive(Deserialize)]
    struct Answer {
        playtime: serde_json::Value,
    }
    let Some(uuid) = session_uuid(auth) else { return Ok(None) };
    match request::<Answer>(auth, base, secrets, reqwest::Method::GET, "playtime", None) {
        Ok(Answer { playtime }) => {
            let fetched_at_ms = now_ms();
            change(root, |store| {
                store.account = Some(AccountCopy { minecraft_uuid: uuid, fetched_at_ms, playtime: playtime.clone() });
            });
            Ok(Some(AccountPlaytime { playtime, fetched_at_ms, offline: false }))
        }
        Err(error) => {
            let _guard = lock_file();
            match load(root).account.filter(|copy| copy.minecraft_uuid == uuid) {
                Some(copy) => Ok(Some(AccountPlaytime {
                    playtime: copy.playtime,
                    fetched_at_ms: copy.fetched_at_ms,
                    offline: true,
                })),
                None => Err(error),
            }
        }
    }
}

/// Deletes the player's playtime on the website. The sessions on this PC stay, but are not sent again.
pub fn delete_account_playtime(
    root: &Path,
    auth: &MapleAuthState,
    base: &str,
    secrets: &dyn MapleSecretStore,
) -> Result<(), MapleApiError> {
    let uuid = session_uuid(auth);
    let _: serde_json::Value = request(auth, base, secrets, reqwest::Method::DELETE, "playtime", None)?;
    change(root, |store| {
        store.account = None;
        store.sessions.iter_mut().filter(|s| s.minecraft_uuid == uuid).for_each(|s| s.settled = true);
    });
    Ok(())
}

static WAKE: (Mutex<bool>, Condvar) = (Mutex::new(false), Condvar::new());

/// There may be something to send: a session went on or ended, or someone signed in.
pub fn wake() {
    if let Ok(mut woken) = WAKE.0.lock() {
        *woken = true;
        WAKE.1.notify_one();
    }
}

fn wait(at_most: Option<Duration>) {
    let Ok(guard) = WAKE.0.lock() else { return };
    let mut guard = match at_most {
        Some(limit) => match WAKE.1.wait_timeout_while(guard, limit, |woken| !*woken) {
            Ok((guard, _)) => guard,
            Err(_) => return,
        },
        None => match WAKE.1.wait_while(guard, |woken| !*woken) {
            Ok(guard) => guard,
            Err(_) => return,
        },
    };
    *guard = false;
}

fn retry_after(failures: u32) -> Duration {
    Duration::from_secs(60 * (1u64 << failures.min(6)).min(60))
}

/// The one thread that sends. It sleeps until `wake`, or after a failure until the next try: 2, 4, 8 ... up to 60 minutes.
pub fn run(send: impl Fn() -> Result<bool, MapleApiError>) -> ! {
    let mut failures = 0;
    loop {
        match send() {
            Ok(true) => failures = 0,
            Ok(false) => {
                failures = 0;
                wait(None);
            }
            Err(_) => {
                failures += 1;
                // Renewing the sign-in wakes this thread too. A website that then refuses again must not be asked in a circle.
                if let Ok(mut woken) = WAKE.0.lock() {
                    *woken = false;
                }
                wait(Some(retry_after(failures)));
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::maple_auth::{MapleAccountSnapshot, MapleSession, MemoryMapleStore};
    use std::io::{Read, Write};
    use std::net::TcpListener;

    const ALICE: &str = "0123456789abcdef0123456789abcdef";

    fn sign_in(uuid: &str) -> MapleAuthState {
        let state = MapleAuthState::default();
        state.set_session(MapleSession {
            access_token: "mpl_la_test".into(),
            refresh_token: None,
            mod_token: None,
            mod_token_expires_at_epoch: None,
            expires_at_epoch: None,
            refresh_expires_at_epoch: None,
            snapshot: MapleAccountSnapshot { minecraft_uuid: Some(uuid.into()), ..Default::default() },
        });
        state
    }

    /// A website that gives these answers, one for each request, and hands back what it was asked.
    fn website(answers: Vec<(u16, String)>) -> (String, std::thread::JoinHandle<Vec<String>>) {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let base = format!("http://{}/api/v1", listener.local_addr().unwrap());
        let thread = std::thread::spawn(move || {
            answers
                .into_iter()
                .map(|(status, body)| {
                    let (mut stream, _) = listener.accept().unwrap();
                    let mut asked = Vec::new();
                    let mut buffer = [0u8; 4096];
                    loop {
                        let n = stream.read(&mut buffer).unwrap();
                        asked.extend_from_slice(&buffer[..n]);
                        let text = String::from_utf8_lossy(&asked).to_string();
                        let Some((head, rest)) = text.split_once("\r\n\r\n") else { continue };
                        let length = head
                            .lines()
                            .find_map(|l| l.to_ascii_lowercase().strip_prefix("content-length: ").and_then(|v| v.parse().ok()))
                            .unwrap_or(0usize);
                        if rest.len() >= length {
                            break;
                        }
                    }
                    write!(stream, "HTTP/1.1 {status} X\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}", body.len()).unwrap();
                    String::from_utf8(asked).unwrap()
                })
                .collect()
        });
        (base, thread)
    }

    fn played(root: &Path, id: &str, uuid: Option<&str>, minutes: u64) -> RunningSession {
        let mut running = RunningSession::start(root, id.repeat(32), uuid.map(str::to_string), "1.8.9", "vanilla");
        let begin = running.last_step;
        for step in 1..=minutes * 6 {
            running.step_at(root, begin + Duration::from_secs(step * 10));
        }
        running
    }

    fn end(mut running: RunningSession, root: &Path) {
        running.last_step = Instant::now();
        running.end(root);
    }

    #[test]
    fn time_asleep_is_not_played_and_a_power_cut_loses_seconds_only() {
        let dir = tempfile::tempdir().unwrap();
        let root = dir.path();
        let mut running = played(root, "a", Some(ALICE), 10);
        let last = running.last_step;
        running.step_at(root, last + Duration::from_secs(8 * 3600));
        assert_eq!(running.played_ms(), 10 * 60_000);
        drop(running); // The launcher is gone without a word.
        close_cut_off_sessions(root);
        let found = local_activity(root);
        assert_eq!(found.sessions.len(), 1);
        assert!(found.sessions[0].ended);
        assert!(found.sessions[0].played_ms >= 10 * 60_000 - 20_000);
    }

    #[test]
    fn an_outage_keeps_the_session_and_it_goes_out_once_later() {
        let dir = tempfile::tempdir().unwrap();
        let root = dir.path();
        let auth = sign_in("01234567-89ab-cdef-0123-456789abcdef");
        let secrets = MemoryMapleStore::default();
        end(played(root, "a", Some(ALICE), 3), root);

        assert!(send_due(root, &auth, "http://127.0.0.1:9/api/v1", &secrets).is_err(), "nothing listens there");
        assert_eq!(local_activity(root).waiting, 1);
        let (base, thread) = website(vec![
            (503, "{}".into()),
            (200, format!(r#"{{"ok":true,"accepted":["{}"],"rejected":[]}}"#, "a".repeat(32))),
        ]);
        assert!(send_due(root, &auth, &base, &secrets).is_err());
        assert_eq!(send_due(root, &auth, &base, &secrets).unwrap(), true);
        assert_eq!(local_activity(root).waiting, 0);
        assert_eq!(send_due(root, &auth, &base, &secrets).unwrap(), false, "nothing left, so no request");
        let asked = thread.join().unwrap();
        assert!(asked[1].starts_with("POST /api/v1/client/playtime/sessions"));
        assert!(asked[1].contains(r#""playedSeconds":180"#), "{}", asked[1]);
        assert!(asked[1].contains(r#""ended":true"#));
    }

    #[test]
    fn a_running_game_is_reported_again_at_its_end() {
        let dir = tempfile::tempdir().unwrap();
        let root = dir.path();
        let auth = sign_in(ALICE);
        let secrets = MemoryMapleStore::default();
        let ok = || (200, format!(r#"{{"accepted":["{}"],"rejected":[]}}"#, "a".repeat(32)));
        let (base, thread) = website(vec![ok(), ok()]);
        let mut running = played(root, "a", Some(ALICE), 2);
        running.joined("192.168.1.20");
        running.joined("Play.Example.net:25566");
        assert!(send_due(root, &auth, &base, &secrets).unwrap());
        assert!(!send_due(root, &auth, &base, &secrets).unwrap(), "not due again yet");
        end(running, root);
        assert!(send_due(root, &auth, &base, &secrets).unwrap());
        let asked = thread.join().unwrap();
        assert!(asked[0].contains(r#""ended":false"#));
        assert!(asked[1].contains(r#""serverAddress":"play.example.net:25566""#));
    }

    #[test]
    fn only_the_signed_in_players_shared_sessions_are_sent() {
        let dir = tempfile::tempdir().unwrap();
        let root = dir.path();
        let secrets = MemoryMapleStore::default();
        // No request may be made here, so there is no website.
        let nowhere = "http://127.0.0.1:9/api/v1";
        end(played(root, "a", None, 3), root);
        end(played(root, "b", Some(&"b".repeat(32)), 3), root);
        assert!(!send_due(root, &sign_in(ALICE), nowhere, &secrets).unwrap(), "offline mode and another account");
        assert!(!send_due(root, &MapleAuthState::default(), nowhere, &secrets).unwrap(), "signed out");
        end(played(root, "c", Some(ALICE), 3), root);
        set_share(root, false);
        end(played(root, "d", Some(ALICE), 3), root);
        set_share(root, true);
        assert!(!send_due(root, &sign_in(ALICE), nowhere, &secrets).unwrap(), "played or held back while sharing was off");
        assert_eq!(local_activity(root).sessions.len(), 4, "all of them stay visible on this PC");
    }

    #[test]
    fn very_short_sessions_and_home_servers_are_left_out() {
        let dir = tempfile::tempdir().unwrap();
        let root = dir.path();
        end(played(root, "a", Some(ALICE), 0), root);
        assert!(load(root).sessions.is_empty());
        for private in ["localhost", "127.0.0.1:25565", "192.168.0.4", "10.0.0.2", "nas.local", "[::1]:25565", "myserver"] {
            assert_eq!(public_server(private), None, "{private}");
        }
        assert_eq!(public_server("mc.example.net").as_deref(), Some("mc.example.net"));
    }

    #[test]
    fn the_last_answer_is_shown_while_the_website_is_away_and_only_to_its_player() {
        let dir = tempfile::tempdir().unwrap();
        let root = dir.path();
        let secrets = MemoryMapleStore::default();
        let auth = sign_in(ALICE);
        let nowhere = "http://127.0.0.1:9/api/v1";
        assert!(account_playtime(root, &auth, nowhere, &secrets).is_err());
        let (base, thread) = website(vec![(200, r#"{"playtime":{"totalSeconds":60}}"#.into())]);
        assert!(!account_playtime(root, &auth, &base, &secrets).unwrap().unwrap().offline);
        thread.join().unwrap();
        let copy = account_playtime(root, &auth, nowhere, &secrets).unwrap().unwrap();
        assert!(copy.offline);
        assert_eq!(copy.playtime["totalSeconds"], 60);
        assert!(account_playtime(root, &sign_in(&"b".repeat(32)), nowhere, &secrets).is_err());
    }

    #[test]
    fn failures_wait_longer_each_time_up_to_an_hour() {
        assert_eq!(retry_after(1), Duration::from_secs(120));
        assert_eq!(retry_after(3), Duration::from_secs(480));
        assert_eq!(retry_after(50), Duration::from_secs(3600));
    }
}
