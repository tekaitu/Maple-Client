//! The global presence of the running game: "this Minecraft account is in game with Maple Client now".
//!
//! The mod says every few seconds whether the player wants to be recognized (`POST /v1/presence` on the bridge). This module turns
//! that into one report to the website every 40 seconds, and ends the presence as soon as the player hides it or the game closes.
//! If the mod goes silent, so does this, and the website forgets the player after 100 seconds. The website takes the player from
//! the mod token, which it only gives out after Mojang confirmed the Minecraft account. Nothing about the server is ever sent.

use crate::maple_auth::{self, MapleApiError};
use std::sync::Mutex;
use std::time::{Duration, Instant};

const HEARTBEAT: Duration = Duration::from_secs(40);
const RETRY: Duration = Duration::from_secs(15);

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum PresenceCall {
    Report,
    End,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum PresenceUpdate {
    Called,
    NothingDue,
    /// Another call is running. Ask again, so that a player who hides at that moment is not missed.
    Busy,
}

/// One running game. The id is random, so that two games of the same player don't end each other's presence.
pub struct GamePresence {
    session_id: String,
    state: Mutex<State>,
}

#[derive(Default)]
struct State {
    /// The website may know about this game. Also set when an answer got lost.
    announced: bool,
    next_report: Option<Instant>,
    closed: bool,
}

impl State {
    fn due(&self, visible: bool, now: Instant) -> Option<PresenceCall> {
        if self.closed {
            None
        } else if !visible {
            self.announced.then_some(PresenceCall::End)
        } else if self.next_report.map_or(true, |at| now >= at) {
            Some(PresenceCall::Report)
        } else {
            None
        }
    }

    fn done(&mut self, call: PresenceCall, ok: bool, now: Instant) {
        match call {
            PresenceCall::Report => {
                self.announced = true;
                self.next_report = Some(now + if ok { HEARTBEAT } else { RETRY });
            }
            PresenceCall::End => {
                self.announced = !ok;
                self.next_report = None;
            }
        }
    }
}

impl GamePresence {
    /// `session_id`: 32 lowercase hexadecimal characters.
    pub fn new(session_id: String) -> Self {
        Self { session_id, state: Mutex::new(State::default()) }
    }

    /// Makes the call that is due, if any, with `send`, which says whether it worked. Never waits for a call that is still running.
    pub fn update(&self, visible: bool, send: impl FnOnce(PresenceCall) -> bool) -> PresenceUpdate {
        let Ok(mut state) = self.state.try_lock() else { return PresenceUpdate::Busy };
        let Some(call) = state.due(visible, Instant::now()) else { return PresenceUpdate::NothingDue };
        let ok = send(call);
        state.done(call, ok, Instant::now());
        PresenceUpdate::Called
    }

    /// The game has closed. Waits for a report that is still running, so that it can't arrive after this.
    pub fn close(&self, base: &str, mod_token: Option<&str>) {
        let Ok(mut state) = self.state.lock() else { return };
        state.closed = true;
        if let (true, Some(token)) = (state.announced, mod_token) {
            let _ = self.call(PresenceCall::End, base, token);
        }
    }

    pub fn call(&self, call: PresenceCall, base: &str, mod_token: &str) -> Result<serde_json::Value, MapleApiError> {
        let path = match call {
            PresenceCall::Report => "presence",
            PresenceCall::End => "presence/end",
        };
        let url = maple_auth::validate_api_url(&format!("{base}/client/mod/{path}"))?;
        let res = maple_auth::shared_http_client()?
            .post(url)
            .bearer_auth(mod_token)
            .timeout(Duration::from_secs(8))
            .json(&serde_json::json!({ "sessionId": self.session_id }))
            .send()
            .map_err(|e| maple_auth::classify_reqwest_error("Could not update Maple presence", &e))?;
        maple_auth::read_json_response(res)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reports_every_40_seconds_and_sooner_after_a_failure() {
        let start = Instant::now();
        let mut state = State::default();
        assert_eq!(state.due(true, start), Some(PresenceCall::Report));
        state.done(PresenceCall::Report, true, start);
        assert_eq!(state.due(true, start + Duration::from_secs(39)), None);
        assert_eq!(state.due(true, start + Duration::from_secs(40)), Some(PresenceCall::Report));
        state.done(PresenceCall::Report, false, start);
        assert_eq!(state.due(true, start + Duration::from_secs(14)), None);
        assert_eq!(state.due(true, start + Duration::from_secs(15)), Some(PresenceCall::Report));
    }

    #[test]
    fn hiding_ends_the_presence_once_and_retries_if_that_failed() {
        let now = Instant::now();
        let mut state = State::default();
        assert_eq!(state.due(false, now), None, "a hidden player never contacts the website");
        // The answer to the report got lost, so the website may have it.
        state.done(PresenceCall::Report, false, now);
        assert_eq!(state.due(false, now), Some(PresenceCall::End));
        state.done(PresenceCall::End, false, now);
        assert_eq!(state.due(false, now), Some(PresenceCall::End));
        state.done(PresenceCall::End, true, now);
        assert_eq!(state.due(false, now), None);
        assert_eq!(state.due(true, now), Some(PresenceCall::Report), "shown again at once");
    }

    #[test]
    fn a_closed_game_reports_nothing() {
        let presence = GamePresence::new("0".repeat(32));
        presence.close("https://mapleclient.net/api/v1", None);
        assert_eq!(presence.update(true, |_| panic!("no call after the end")), PresenceUpdate::NothingDue);
    }
}
