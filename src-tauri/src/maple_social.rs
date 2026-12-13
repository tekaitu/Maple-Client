//! Maple Client Social API (`/api/v1/client/social/*`): Friends, Presence, 1-to-1 DMs, Privacy & Reporting.
//!
//! Both scoped Launcher tokens (`mpl_la_*`) and Mod tokens (`mpl_md_*`) are accepted by the
//! Maple Website social endpoints. This module enforces strict HTTPS + allowlisted host checks,
//! validates path/query/body inputs locally, converts typed `MapleApiError` envelopes cleanly for
//! both Tauri IPC (`MAPLE_SOCIAL_ERR:{...}`) and the local loopback bridge, and reuses the shared
//! blocking HTTP client & retry helpers from `maple_auth`.

use crate::maple_auth::{
    self, classify_reqwest_error, normalize_wire_badge, now_unix_secs, parse_error_envelope,
    read_json_response, shared_http_client, validate_api_url, MapleApiError, MapleApiErrorKind,
    MapleBadgeInfo, MapleIconInfo, MaplePrimaryRole, WireBadge,
};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::io::Read;

const MAX_SOCIAL_BODY_BYTES: u64 = 2 * 1024 * 1024;
const DEFAULT_DEVICE_RETRY_ERR_PREFIX: &str = "Maple social request failed";

fn clean_id_segment(raw: &str, field_name: &str) -> Result<String, MapleApiError> {
    let trimmed = raw.trim();
    if trimmed.is_empty()
        || trimmed.len() > 128
        || !trimmed
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || matches!(c, '_' | '-' | '.'))
    {
        return Err(MapleApiError::with_code(
            MapleApiErrorKind::ValidationFailed,
            Some(400),
            Some("VALIDATION_ERROR".to_string()),
            format!("Invalid {field_name}."),
        ));
    }
    Ok(trimmed.to_string())
}

pub fn normalize_social_uuid(raw: &str) -> Result<String, MapleApiError> {
    let compact: String = raw
        .trim()
        .chars()
        .filter(|c| *c != '-')
        .collect::<String>()
        .to_ascii_lowercase();
    if compact.len() != 32 || !compact.bytes().all(|b| b.is_ascii_hexdigit()) {
        return Err(MapleApiError::with_code(
            MapleApiErrorKind::ValidationFailed,
            Some(400),
            Some("INVALID_UUID".to_string()),
            "Expected a valid 32-character Minecraft UUID.",
        ));
    }
    Ok(compact)
}

pub fn normalize_social_server_address(raw: &str) -> Option<String> {
    let clean = raw.trim().to_ascii_lowercase();
    if clean.is_empty() || clean.len() > 120 {
        return None;
    }
    let (host, port_opt) = match clean.split_once(':') {
        Some((h, p)) => (h, Some(p)),
        None => (clean.as_str(), None),
    };
    if host.is_empty()
        || !host
            .split('.')
            .all(|seg| !seg.is_empty() && seg.bytes().all(|b| b.is_ascii_lowercase() || b.is_ascii_digit() || b == b'-'))
    {
        return None;
    }
    if let Some(port_raw) = port_opt {
        if port_raw.is_empty() || port_raw.len() > 5 || !port_raw.bytes().all(|b| b.is_ascii_digit()) {
            return None;
        }
        let port: u16 = port_raw.parse().ok()?;
        if port == 0 {
            return None;
        }
        let formatted = format!("{host}:{port}");
        if formatted.len() > 120 {
            return None;
        }
        return Some(formatted);
    }
    Some(host.to_string())
}

fn clean_opt_string(raw: Option<String>) -> Option<String> {
    raw.map(|s| s.trim().to_string()).filter(|s| !s.is_empty())
}

fn require_token(token: Option<&str>) -> Result<&str, MapleApiError> {
    token
        .map(str::trim)
        .filter(|t| !t.is_empty())
        .ok_or_else(|| {
            MapleApiError::with_code(
                MapleApiErrorKind::Unauthorized,
                Some(401),
                Some("UNAUTHORIZED".to_string()),
                "Sign in to use Maple Friends & Chat.",
            )
        })
}

/// Formats `MapleApiError` as a structured IPC error payload understood by the Launcher frontend
/// (`MAPLE_SOCIAL_ERR:{"error":...,"code":...,"status":...,"retryAfterSeconds":...}`) so rate
/// limit backoff and specific domain errors (blocked, DM disabled, mutual accept) work cleanly.
pub fn maple_api_error_to_ipc_string(err: MapleApiError) -> String {
    let payload = serde_json::json!({
        "error": err.message,
        "code": err.code,
        "status": err.status,
        "retryAfterSeconds": err.retry_after_seconds,
    });
    format!("MAPLE_SOCIAL_ERR:{payload}")
}

/// Formats `MapleApiError` into an HTTP status line + JSON envelope matching the Website backend
/// for pass-through across the local `/v1/social/*` bridge.
pub fn maple_api_error_to_http_response(err: &MapleApiError) -> (&'static str, String) {
    let status_line = match err.status {
        Some(400) => "400 Bad Request",
        Some(401) => "401 Unauthorized",
        Some(403) => "403 Forbidden",
        Some(404) => "404 Not Found",
        Some(409) => "409 Conflict",
        Some(429) => "429 Too Many Requests",
        Some(502) => "502 Bad Gateway",
        Some(503) => "503 Service Unavailable",
        _ => match err.kind {
            MapleApiErrorKind::Unauthorized => "401 Unauthorized",
            MapleApiErrorKind::Forbidden => "403 Forbidden",
            MapleApiErrorKind::Conflict => "409 Conflict",
            MapleApiErrorKind::RateLimited => "429 Too Many Requests",
            MapleApiErrorKind::ValidationFailed => "400 Bad Request",
            MapleApiErrorKind::Timeout | MapleApiErrorKind::NetworkUnavailable => {
                "503 Service Unavailable"
            }
            _ => "502 Bad Gateway",
        },
    };
    let status_num = err.status.unwrap_or_else(|| match err.kind {
        MapleApiErrorKind::Unauthorized => 401,
        MapleApiErrorKind::Forbidden => 403,
        MapleApiErrorKind::Conflict => 409,
        MapleApiErrorKind::RateLimited => 429,
        MapleApiErrorKind::ValidationFailed => 400,
        MapleApiErrorKind::Timeout | MapleApiErrorKind::NetworkUnavailable => 503,
        _ => 502,
    });
    let mut obj = serde_json::Map::new();
    obj.insert("error".to_string(), serde_json::Value::String(err.message.clone()));
    if let Some(ref c) = err.code {
        obj.insert("code".to_string(), serde_json::Value::String(c.clone()));
    }
    obj.insert(
        "status".to_string(),
        serde_json::Value::Number(serde_json::Number::from(status_num)),
    );
    if let Some(retry) = err.retry_after_seconds {
        obj.insert(
            "retryAfterSeconds".to_string(),
            serde_json::Value::Number(serde_json::Number::from(retry)),
        );
    }
    (status_line, serde_json::Value::Object(obj).to_string())
}

// ============================================================================
// Wire + Normalized Social DTOs
// ============================================================================

#[derive(Deserialize, Debug, Clone)]
#[serde(rename_all = "camelCase")]
struct WireSocialPlayerCard {
    #[serde(default)]
    minecraft_uuid: String,
    #[serde(default)]
    username: Option<String>,
    #[serde(default)]
    skin_url: Option<String>,
    #[serde(default)]
    skin_variant: Option<String>,
    #[serde(default)]
    maple_verified: bool,
    #[serde(default)]
    rank: Option<String>,
    #[serde(default)]
    primary_role: Option<MaplePrimaryRole>,
    #[serde(default)]
    maple_icon: Option<MapleIconInfo>,
    #[serde(default)]
    maple_plus_active: bool,
    #[serde(default)]
    equipped_badge_id: Option<String>,
    #[serde(default)]
    equipped_badge: Option<WireBadge>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SocialPlayerCard {
    pub minecraft_uuid: String,
    #[serde(default)]
    pub username: Option<String>,
    #[serde(default)]
    pub skin_url: Option<String>,
    #[serde(default)]
    pub skin_variant: Option<String>,
    #[serde(default)]
    pub maple_verified: bool,
    #[serde(default)]
    pub rank: Option<String>,
    #[serde(default)]
    pub primary_role: Option<MaplePrimaryRole>,
    #[serde(default)]
    pub maple_icon: Option<MapleIconInfo>,
    #[serde(default)]
    pub maple_plus_active: bool,
    #[serde(default)]
    pub equipped_badge_id: Option<String>,
    #[serde(default)]
    pub equipped_badge: Option<MapleBadgeInfo>,
}

impl WireSocialPlayerCard {
    fn into_card(self, now_secs: u64) -> SocialPlayerCard {
        let eq_badge = self
            .equipped_badge
            .and_then(|b| normalize_wire_badge(b, now_secs));
        let rank = maple_auth::resolve_authoritative_rank(
            self.primary_role
                .as_ref()
                .map(|r| r.id.as_str())
                .filter(|s| !s.trim().is_empty())
                .or(self.rank.as_deref()),
            self.maple_plus_active,
            true,
        );
        SocialPlayerCard {
            minecraft_uuid: self.minecraft_uuid.replace('-', "").trim().to_ascii_lowercase(),
            username: clean_opt_string(self.username),
            skin_url: clean_opt_string(self.skin_url),
            skin_variant: clean_opt_string(self.skin_variant),
            maple_verified: self.maple_verified,
            rank,
            primary_role: self.primary_role,
            maple_icon: self.maple_icon,
            maple_plus_active: self.maple_plus_active,
            equipped_badge_id: clean_opt_string(self.equipped_badge_id)
                .or_else(|| eq_badge.as_ref().map(|b| b.id.clone())),
            equipped_badge: eq_badge,
        }
    }
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Eq, Default)]
#[serde(rename_all = "camelCase")]
pub struct SocialPresence {
    #[serde(default)]
    pub minecraft_uuid: String,
    #[serde(default = "default_offline_status")]
    pub status: String,
    #[serde(default)]
    pub client_surface: Option<String>,
    #[serde(default)]
    pub server_address: Option<String>,
    #[serde(default)]
    pub last_seen_at_iso: Option<String>,
    #[serde(default)]
    pub expires_at_iso: Option<String>,
    #[serde(default)]
    pub hidden: bool,
}

fn default_offline_status() -> String {
    "offline".to_string()
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct SocialPrivacySettings {
    #[serde(default)]
    pub minecraft_uuid: String,
    #[serde(default = "default_everyone")]
    pub friend_requests_policy: String,
    #[serde(default = "default_friends")]
    pub presence_policy: String,
    #[serde(default = "default_friends")]
    pub dm_policy: String,
    #[serde(default)]
    pub updated_at_iso: Option<String>,
}

fn default_everyone() -> String {
    "everyone".to_string()
}

fn default_friends() -> String {
    "friends".to_string()
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct SocialRelationship {
    pub target_uuid: String,
    pub status: String,
    #[serde(default)]
    pub request_id: Option<String>,
    #[serde(default)]
    pub can_send_friend_request: bool,
    #[serde(default)]
    pub can_send_direct_message: bool,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WireSocialFriendEntry {
    friendship_id: String,
    since_iso: String,
    player: WireSocialPlayerCard,
    presence: SocialPresence,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SocialFriendEntry {
    pub friendship_id: String,
    pub since_iso: String,
    pub player: SocialPlayerCard,
    pub presence: SocialPresence,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WireSocialFriendRequest {
    id: String,
    #[serde(default)]
    direction: String,
    status: String,
    sender_uuid: String,
    recipient_uuid: String,
    created_at_iso: String,
    updated_at_iso: String,
    #[serde(default)]
    responded_at_iso: Option<String>,
    #[serde(default)]
    player: Option<WireSocialPlayerCard>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SocialFriendRequest {
    pub id: String,
    pub direction: String,
    pub status: String,
    pub sender_uuid: String,
    pub recipient_uuid: String,
    pub created_at_iso: String,
    pub updated_at_iso: String,
    #[serde(default)]
    pub responded_at_iso: Option<String>,
    #[serde(default)]
    pub player: Option<SocialPlayerCard>,
}

impl WireSocialFriendRequest {
    fn into_dto(self, now_secs: u64) -> SocialFriendRequest {
        SocialFriendRequest {
            id: self.id,
            direction: self.direction,
            status: self.status,
            sender_uuid: self.sender_uuid.replace('-', "").trim().to_ascii_lowercase(),
            recipient_uuid: self.recipient_uuid.replace('-', "").trim().to_ascii_lowercase(),
            created_at_iso: self.created_at_iso,
            updated_at_iso: self.updated_at_iso,
            responded_at_iso: self.responded_at_iso,
            player: self.player.map(|p| p.into_card(now_secs)),
        }
    }
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SocialFriendRequestsList {
    pub incoming: Vec<SocialFriendRequest>,
    pub outgoing: Vec<SocialFriendRequest>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SocialFriendRequestMutationResult {
    pub ok: bool,
    pub action: String,
    #[serde(default)]
    pub request_id: Option<String>,
    #[serde(default)]
    pub request: Option<SocialFriendRequest>,
    #[serde(default)]
    pub friendship: Option<SocialFriendEntry>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct SocialCancelledRequestResult {
    pub ok: bool,
    pub cancelled: bool,
    pub request_id: String,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct SocialRemovedFriendResult {
    pub ok: bool,
    pub removed: bool,
    pub target_uuid: String,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WireSocialBlockEntry {
    blocked_uuid: String,
    #[serde(default)]
    reason: Option<String>,
    created_at_iso: String,
    #[serde(default)]
    player: Option<WireSocialPlayerCard>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SocialBlockEntry {
    pub blocked_uuid: String,
    #[serde(default)]
    pub reason: Option<String>,
    pub created_at_iso: String,
    #[serde(default)]
    pub player: Option<SocialPlayerCard>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct SocialBlockedPlayerResult {
    pub ok: bool,
    pub blocked_uuid: String,
    pub created_at_iso: String,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct SocialUnblockedPlayerResult {
    pub ok: bool,
    pub unblocked: bool,
    pub target_uuid: String,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WireDmConversation {
    id: String,
    peer_uuid: String,
    #[serde(default)]
    peer: Option<WireSocialPlayerCard>,
    #[serde(default)]
    peer_presence: Option<SocialPresence>,
    #[serde(default)]
    last_message_id: Option<String>,
    #[serde(default)]
    last_message_preview: Option<String>,
    #[serde(default)]
    last_message_at_iso: Option<String>,
    #[serde(default)]
    unread_count: u64,
    #[serde(default)]
    last_read_message_id: Option<String>,
    #[serde(default)]
    last_read_at_iso: Option<String>,
    #[serde(default)]
    can_send_direct_message: bool,
    #[serde(default)]
    dm_disabled_reason: Option<String>,
    #[serde(default)]
    created_at_iso: String,
    #[serde(default)]
    updated_at_iso: String,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct DmConversation {
    pub id: String,
    pub peer_uuid: String,
    #[serde(default)]
    pub peer: Option<SocialPlayerCard>,
    #[serde(default)]
    pub peer_presence: Option<SocialPresence>,
    #[serde(default)]
    pub last_message_id: Option<String>,
    #[serde(default)]
    pub last_message_preview: Option<String>,
    #[serde(default)]
    pub last_message_at_iso: Option<String>,
    #[serde(default)]
    pub unread_count: u64,
    #[serde(default)]
    pub last_read_message_id: Option<String>,
    #[serde(default)]
    pub last_read_at_iso: Option<String>,
    #[serde(default)]
    pub can_send_direct_message: bool,
    #[serde(default)]
    pub dm_disabled_reason: Option<String>,
    #[serde(default)]
    pub created_at_iso: String,
    #[serde(default)]
    pub updated_at_iso: String,
}

impl WireDmConversation {
    fn into_dto(self, now_secs: u64) -> DmConversation {
        DmConversation {
            id: self.id,
            peer_uuid: self.peer_uuid.replace('-', "").trim().to_ascii_lowercase(),
            peer: self.peer.map(|p| p.into_card(now_secs)),
            peer_presence: self.peer_presence,
            last_message_id: self.last_message_id,
            last_message_preview: self.last_message_preview,
            last_message_at_iso: self.last_message_at_iso,
            unread_count: self.unread_count,
            last_read_message_id: self.last_read_message_id,
            last_read_at_iso: self.last_read_at_iso,
            can_send_direct_message: self.can_send_direct_message,
            dm_disabled_reason: self.dm_disabled_reason,
            created_at_iso: self.created_at_iso,
            updated_at_iso: self.updated_at_iso,
        }
    }
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SocialOpenConversationResult {
    pub ok: bool,
    pub created: bool,
    pub conversation: DmConversation,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct DmMessage {
    pub id: String,
    pub conversation_id: String,
    pub sender_uuid: String,
    pub recipient_uuid: String,
    pub body: String,
    #[serde(default)]
    pub client_nonce: Option<String>,
    pub created_at_iso: String,
    #[serde(default)]
    pub edited_at_iso: Option<String>,
    #[serde(default)]
    pub deleted_at_iso: Option<String>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct SocialMessagesPage {
    #[serde(default = "default_true_val")]
    pub ok: bool,
    pub conversation_id: String,
    pub messages: Vec<DmMessage>,
    #[serde(default)]
    pub has_more: bool,
    #[serde(default)]
    pub prev_cursor: Option<String>,
    #[serde(default)]
    pub next_cursor: Option<String>,
}

fn default_true_val() -> bool {
    true
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct SocialSendMessageResult {
    pub ok: bool,
    #[serde(default)]
    pub deduplicated: bool,
    pub message: DmMessage,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct SocialReadResult {
    pub ok: bool,
    pub conversation_id: String,
    #[serde(default)]
    pub last_read_message_id: Option<String>,
    #[serde(default)]
    pub last_read_at_iso: Option<String>,
    #[serde(default)]
    pub unread_count: u64,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SocialEvent {
    #[serde(rename = "type")]
    pub event_type: String,
    pub occurred_at_iso: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub conversation_id: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub message: Option<DmMessage>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub request_id: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub status: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub sender_uuid: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub recipient_uuid: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub friendship_id: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub friend_uuid: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub presence: Option<SocialPresence>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SocialEventsPage {
    #[serde(default = "default_true_val")]
    pub ok: bool,
    pub after_iso: String,
    pub cursor_iso: String,
    pub server_time_iso: String,
    #[serde(default)]
    pub has_more: bool,
    #[serde(default)]
    pub events: Vec<SocialEvent>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct SocialReport {
    pub id: String,
    pub reporter_uuid: String,
    #[serde(default)]
    pub reporter_username: Option<String>,
    pub reported_uuid: String,
    #[serde(default)]
    pub reported_username: Option<String>,
    pub category: String,
    pub reason: String,
    #[serde(default)]
    pub conversation_id: Option<String>,
    #[serde(default)]
    pub message_id: Option<String>,
    #[serde(default)]
    pub message_excerpt: Option<String>,
    pub status: String,
    #[serde(default)]
    pub reviewed_by_user_id: Option<String>,
    #[serde(default)]
    pub review_note: Option<String>,
    pub created_at_iso: String,
    pub updated_at_iso: String,
    #[serde(default)]
    pub resolved_at_iso: Option<String>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct SocialReportSubmitResult {
    pub ok: bool,
    pub report: SocialReport,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SocialPresenceBatch {
    #[serde(default)]
    pub presences: HashMap<String, SocialPresence>,
    #[serde(default)]
    pub items: Vec<SocialPresence>,
}

// ============================================================================
// Wire Envelopes (private)
// ============================================================================

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WireSearchResponse {
    #[serde(default)]
    players: Vec<WireSocialPlayerCard>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WireRelationshipResponse {
    relationship: SocialRelationship,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WireFriendsResponse {
    #[serde(default)]
    friends: Vec<WireSocialFriendEntry>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WireFriendRequestsResponse {
    #[serde(default)]
    incoming: Vec<WireSocialFriendRequest>,
    #[serde(default)]
    outgoing: Vec<WireSocialFriendRequest>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WireFriendRequestMutationResponse {
    #[serde(default = "default_true_val")]
    ok: bool,
    #[serde(default)]
    action: String,
    #[serde(default)]
    request_id: Option<String>,
    #[serde(default)]
    request: Option<WireSocialFriendRequest>,
    #[serde(default)]
    friendship: Option<WireSocialFriendEntry>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WireBlocksResponse {
    #[serde(default)]
    blocks: Vec<WireSocialBlockEntry>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WirePresenceEnvelope {
    #[serde(default = "default_true_val")]
    ok: bool,
    presence: SocialPresence,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WireConversationsResponse {
    #[serde(default)]
    conversations: Vec<WireDmConversation>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WireOpenConversationResponse {
    #[serde(default = "default_true_val")]
    ok: bool,
    #[serde(default)]
    created: bool,
    conversation: WireDmConversation,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WirePrivacyResponse {
    settings: SocialPrivacySettings,
}

// ============================================================================
// HTTP Client Methods (`/api/v1/client/social/*`)
// ============================================================================

fn send_social_mutation<B: Serialize, T: for<'de> Deserialize<'de>>(
    method: reqwest::Method,
    url: reqwest::Url,
    token: &str,
    body: Option<&B>,
    error_prefix: &str,
) -> Result<T, MapleApiError> {
    let client = shared_http_client()?;
    let mut req = client.request(method, url).bearer_auth(token);
    if let Some(payload) = body {
        req = req.json(payload);
    }
    let res = req
        .send()
        .map_err(|e| classify_reqwest_error(error_prefix, &e))?;
    read_json_response(res)
}

fn send_social_delete<T: for<'de> Deserialize<'de>>(
    url: reqwest::Url,
    token: &str,
    error_prefix: &str,
) -> Result<T, MapleApiError> {
    let client = shared_http_client()?;
    let res = client
        .delete(url)
        .bearer_auth(token)
        .send()
        .map_err(|e| classify_reqwest_error(error_prefix, &e))?;
    read_json_response(res)
}

pub fn social_search_players_err(
    base: &str,
    token: Option<&str>,
    query: &str,
    limit: Option<u32>,
) -> Result<Vec<SocialPlayerCard>, MapleApiError> {
    let tok = require_token(token)?;
    let q = query.trim();
    if q.chars().count() < 2 {
        return Err(MapleApiError::with_code(
            MapleApiErrorKind::ValidationFailed,
            Some(400),
            Some("VALIDATION_ERROR".to_string()),
            "Search query must be at least 2 characters.",
        ));
    }
    let mut url = validate_api_url(&format!("{base}/client/social/players/search"))?;
    {
        let mut pairs = url.query_pairs_mut();
        pairs.append_pair("q", q);
        if let Some(lim) = limit {
            let clamped = lim.clamp(1, 25);
            pairs.append_pair("limit", &clamped.to_string());
        }
    }
    let parsed: WireSearchResponse =
        maple_auth::send_get_with_retry(&url, tok, "Could not search Maple players")?;
    let now_secs = now_unix_secs();
    Ok(parsed
        .players
        .into_iter()
        .map(|p| p.into_card(now_secs))
        .collect())
}

pub fn social_get_relationship_err(
    base: &str,
    token: Option<&str>,
    target_uuid: &str,
) -> Result<SocialRelationship, MapleApiError> {
    let tok = require_token(token)?;
    let uuid = normalize_social_uuid(target_uuid)?;
    let url = validate_api_url(&format!("{base}/client/social/relationship/{uuid}"))?;
    let parsed: WireRelationshipResponse =
        maple_auth::send_get_with_retry(&url, tok, "Could not check player relationship")?;
    Ok(parsed.relationship)
}

pub fn social_list_friends_err(
    base: &str,
    token: Option<&str>,
) -> Result<Vec<SocialFriendEntry>, MapleApiError> {
    let tok = require_token(token)?;
    let url = validate_api_url(&format!("{base}/client/social/friends"))?;
    let parsed: WireFriendsResponse =
        maple_auth::send_get_with_retry(&url, tok, "Could not load Maple friends")?;
    let now_secs = now_unix_secs();
    Ok(parsed
        .friends
        .into_iter()
        .map(|f| SocialFriendEntry {
            friendship_id: f.friendship_id,
            since_iso: f.since_iso,
            player: f.player.into_card(now_secs),
            presence: f.presence,
        })
        .collect())
}

pub fn social_list_friend_requests_err(
    base: &str,
    token: Option<&str>,
) -> Result<SocialFriendRequestsList, MapleApiError> {
    let tok = require_token(token)?;
    let url = validate_api_url(&format!("{base}/client/social/friends/requests"))?;
    let parsed: WireFriendRequestsResponse =
        maple_auth::send_get_with_retry(&url, tok, "Could not load friend requests")?;
    let now_secs = now_unix_secs();
    Ok(SocialFriendRequestsList {
        incoming: parsed
            .incoming
            .into_iter()
            .map(|r| r.into_dto(now_secs))
            .collect(),
        outgoing: parsed
            .outgoing
            .into_iter()
            .map(|r| r.into_dto(now_secs))
            .collect(),
    })
}

pub fn social_send_friend_request_err(
    base: &str,
    token: Option<&str>,
    target_uuid: Option<&str>,
    target_username: Option<&str>,
) -> Result<SocialFriendRequestMutationResult, MapleApiError> {
    let tok = require_token(token)?;
    let mut body = serde_json::Map::new();
    if let Some(u) = target_uuid.map(str::trim).filter(|s| !s.is_empty()) {
        body.insert(
            "targetUuid".to_string(),
            serde_json::Value::String(normalize_social_uuid(u)?),
        );
    } else if let Some(name) = target_username.map(str::trim).filter(|s| !s.is_empty()) {
        body.insert(
            "targetUsername".to_string(),
            serde_json::Value::String(name.to_string()),
        );
    } else {
        return Err(MapleApiError::with_code(
            MapleApiErrorKind::ValidationFailed,
            Some(400),
            Some("VALIDATION_ERROR".to_string()),
            "Specify a player UUID or username.",
        ));
    }
    let url = validate_api_url(&format!("{base}/client/social/friends/requests"))?;
    let parsed: WireFriendRequestMutationResponse = send_social_mutation(
        reqwest::Method::POST,
        url,
        tok,
        Some(&serde_json::Value::Object(body)),
        "Could not send friend request",
    )?;
    let now_secs = now_unix_secs();
    Ok(SocialFriendRequestMutationResult {
        ok: parsed.ok,
        action: parsed.action,
        request_id: parsed.request_id,
        request: parsed.request.map(|r| r.into_dto(now_secs)),
        friendship: parsed.friendship.map(|f| SocialFriendEntry {
            friendship_id: f.friendship_id,
            since_iso: f.since_iso,
            player: f.player.into_card(now_secs),
            presence: f.presence,
        }),
    })
}

pub fn social_accept_friend_request_err(
    base: &str,
    token: Option<&str>,
    request_id: &str,
) -> Result<SocialFriendRequestMutationResult, MapleApiError> {
    let tok = require_token(token)?;
    let id = clean_id_segment(request_id, "friend request id")?;
    let url = validate_api_url(&format!("{base}/client/social/friends/requests/{id}/accept"))?;
    let parsed: WireFriendRequestMutationResponse = send_social_mutation(
        reqwest::Method::POST,
        url,
        tok,
        None::<&serde_json::Value>,
        "Could not accept friend request",
    )?;
    let now_secs = now_unix_secs();
    Ok(SocialFriendRequestMutationResult {
        ok: parsed.ok,
        action: parsed.action,
        request_id: parsed.request_id,
        request: parsed.request.map(|r| r.into_dto(now_secs)),
        friendship: parsed.friendship.map(|f| SocialFriendEntry {
            friendship_id: f.friendship_id,
            since_iso: f.since_iso,
            player: f.player.into_card(now_secs),
            presence: f.presence,
        }),
    })
}

pub fn social_reject_friend_request_err(
    base: &str,
    token: Option<&str>,
    request_id: &str,
) -> Result<SocialFriendRequestMutationResult, MapleApiError> {
    let tok = require_token(token)?;
    let id = clean_id_segment(request_id, "friend request id")?;
    let url = validate_api_url(&format!("{base}/client/social/friends/requests/{id}/reject"))?;
    let parsed: WireFriendRequestMutationResponse = send_social_mutation(
        reqwest::Method::POST,
        url,
        tok,
        None::<&serde_json::Value>,
        "Could not decline friend request",
    )?;
    let now_secs = now_unix_secs();
    Ok(SocialFriendRequestMutationResult {
        ok: parsed.ok,
        action: parsed.action,
        request_id: parsed.request_id,
        request: parsed.request.map(|r| r.into_dto(now_secs)),
        friendship: parsed.friendship.map(|f| SocialFriendEntry {
            friendship_id: f.friendship_id,
            since_iso: f.since_iso,
            player: f.player.into_card(now_secs),
            presence: f.presence,
        }),
    })
}

pub fn social_cancel_friend_request_err(
    base: &str,
    token: Option<&str>,
    request_id: &str,
) -> Result<SocialCancelledRequestResult, MapleApiError> {
    let tok = require_token(token)?;
    let id = clean_id_segment(request_id, "friend request id")?;
    let url = validate_api_url(&format!("{base}/client/social/friends/requests/{id}"))?;
    send_social_delete(url, tok, "Could not cancel friend request")
}

pub fn social_remove_friend_err(
    base: &str,
    token: Option<&str>,
    target_uuid: &str,
) -> Result<SocialRemovedFriendResult, MapleApiError> {
    let tok = require_token(token)?;
    let uuid = normalize_social_uuid(target_uuid)?;
    let url = validate_api_url(&format!("{base}/client/social/friends/{uuid}"))?;
    send_social_delete(url, tok, "Could not remove friend")
}

pub fn social_list_blocks_err(
    base: &str,
    token: Option<&str>,
) -> Result<Vec<SocialBlockEntry>, MapleApiError> {
    let tok = require_token(token)?;
    let url = validate_api_url(&format!("{base}/client/social/blocks"))?;
    let parsed: WireBlocksResponse =
        maple_auth::send_get_with_retry(&url, tok, "Could not load blocked players")?;
    let now_secs = now_unix_secs();
    Ok(parsed
        .blocks
        .into_iter()
        .map(|b| SocialBlockEntry {
            blocked_uuid: b.blocked_uuid.replace('-', "").trim().to_ascii_lowercase(),
            reason: b.reason,
            created_at_iso: b.created_at_iso,
            player: b.player.map(|p| p.into_card(now_secs)),
        })
        .collect())
}

pub fn social_block_player_err(
    base: &str,
    token: Option<&str>,
    target_uuid: Option<&str>,
    target_username: Option<&str>,
    reason: Option<&str>,
) -> Result<SocialBlockedPlayerResult, MapleApiError> {
    let tok = require_token(token)?;
    let mut body = serde_json::Map::new();
    if let Some(u) = target_uuid.map(str::trim).filter(|s| !s.is_empty()) {
        body.insert(
            "targetUuid".to_string(),
            serde_json::Value::String(normalize_social_uuid(u)?),
        );
    } else if let Some(name) = target_username.map(str::trim).filter(|s| !s.is_empty()) {
        body.insert(
            "targetUsername".to_string(),
            serde_json::Value::String(name.to_string()),
        );
    } else {
        return Err(MapleApiError::with_code(
            MapleApiErrorKind::ValidationFailed,
            Some(400),
            Some("VALIDATION_ERROR".to_string()),
            "Specify a player UUID or username to block.",
        ));
    }
    if let Some(r) = reason.map(str::trim).filter(|s| !s.is_empty()) {
        body.insert(
            "reason".to_string(),
            serde_json::Value::String(r.chars().take(240).collect()),
        );
    }
    let url = validate_api_url(&format!("{base}/client/social/blocks"))?;
    send_social_mutation(
        reqwest::Method::POST,
        url,
        tok,
        Some(&serde_json::Value::Object(body)),
        "Could not block player",
    )
}

pub fn social_unblock_player_err(
    base: &str,
    token: Option<&str>,
    target_uuid: &str,
) -> Result<SocialUnblockedPlayerResult, MapleApiError> {
    let tok = require_token(token)?;
    let uuid = normalize_social_uuid(target_uuid)?;
    let url = validate_api_url(&format!("{base}/client/social/blocks/{uuid}"))?;
    send_social_delete(url, tok, "Could not unblock player")
}

pub fn social_heartbeat_err(
    base: &str,
    token: Option<&str>,
    status: Option<&str>,
    client_surface: Option<&str>,
    server_address: Option<&str>,
) -> Result<SocialPresence, MapleApiError> {
    let tok = require_token(token)?;
    let clean_status = status
        .map(|s| s.trim().to_ascii_lowercase())
        .filter(|s| matches!(s.as_str(), "online" | "away" | "offline"))
        .unwrap_or_else(|| "online".to_string());
    let clean_surface = client_surface
        .map(|s| s.trim().to_ascii_lowercase())
        .filter(|s| matches!(s.as_str(), "launcher" | "mod" | "web"));
    let clean_server = if clean_status == "offline" {
        None
    } else {
        server_address.and_then(normalize_social_server_address)
    };
    let mut body = serde_json::Map::new();
    body.insert("status".to_string(), serde_json::Value::String(clean_status));
    if let Some(surface) = clean_surface {
        body.insert("clientSurface".to_string(), serde_json::Value::String(surface));
    }
    body.insert(
        "serverAddress".to_string(),
        match clean_server {
            Some(addr) => serde_json::Value::String(addr),
            None => serde_json::Value::Null,
        },
    );
    let url = validate_api_url(&format!("{base}/client/social/presence/heartbeat"))?;
    let parsed: WirePresenceEnvelope = send_social_mutation(
        reqwest::Method::POST,
        url,
        tok,
        Some(&serde_json::Value::Object(body)),
        "Could not update online presence",
    )?;
    let _ = parsed.ok;
    Ok(parsed.presence)
}

pub fn social_get_presence_err(
    base: &str,
    token: Option<&str>,
    uuids: &[String],
) -> Result<SocialPresenceBatch, MapleApiError> {
    let tok = require_token(token)?;
    let mut clean: Vec<String> = Vec::new();
    for raw in uuids {
        let u = raw.replace('-', "").trim().to_ascii_lowercase();
        if u.len() == 32 && u.bytes().all(|b| b.is_ascii_hexdigit()) && !clean.contains(&u) {
            clean.push(u);
            if clean.len() >= 50 {
                break;
            }
        }
    }
    if clean.is_empty() {
        return Err(MapleApiError::with_code(
            MapleApiErrorKind::ValidationFailed,
            Some(400),
            Some("VALIDATION_ERROR".to_string()),
            "Provide at least one valid UUID for presence lookup.",
        ));
    }
    let mut url = validate_api_url(&format!("{base}/client/social/presence"))?;
    url.query_pairs_mut().append_pair("uuids", &clean.join(","));
    maple_auth::send_get_with_retry(&url, tok, "Could not check player presence")
}

pub fn social_list_conversations_err(
    base: &str,
    token: Option<&str>,
    limit: Option<u32>,
) -> Result<Vec<DmConversation>, MapleApiError> {
    let tok = require_token(token)?;
    let mut url = validate_api_url(&format!("{base}/client/social/conversations"))?;
    if let Some(lim) = limit {
        url.query_pairs_mut()
            .append_pair("limit", &lim.clamp(1, 100).to_string());
    }
    let parsed: WireConversationsResponse =
        maple_auth::send_get_with_retry(&url, tok, "Could not load direct message conversations")?;
    let now_secs = now_unix_secs();
    Ok(parsed
        .conversations
        .into_iter()
        .map(|c| c.into_dto(now_secs))
        .collect())
}

pub fn social_open_conversation_err(
    base: &str,
    token: Option<&str>,
    peer_uuid: Option<&str>,
    peer_username: Option<&str>,
) -> Result<SocialOpenConversationResult, MapleApiError> {
    let tok = require_token(token)?;
    let mut body = serde_json::Map::new();
    if let Some(u) = peer_uuid.map(str::trim).filter(|s| !s.is_empty()) {
        body.insert(
            "peerUuid".to_string(),
            serde_json::Value::String(normalize_social_uuid(u)?),
        );
    } else if let Some(name) = peer_username.map(str::trim).filter(|s| !s.is_empty()) {
        body.insert(
            "peerUsername".to_string(),
            serde_json::Value::String(name.to_string()),
        );
    } else {
        return Err(MapleApiError::with_code(
            MapleApiErrorKind::ValidationFailed,
            Some(400),
            Some("VALIDATION_ERROR".to_string()),
            "Specify a player UUID or username to start a conversation.",
        ));
    }
    let url = validate_api_url(&format!("{base}/client/social/conversations"))?;
    let parsed: WireOpenConversationResponse = send_social_mutation(
        reqwest::Method::POST,
        url,
        tok,
        Some(&serde_json::Value::Object(body)),
        "Could not open direct message conversation",
    )?;
    Ok(SocialOpenConversationResult {
        ok: parsed.ok,
        created: parsed.created,
        conversation: parsed.conversation.into_dto(now_unix_secs()),
    })
}

pub fn social_list_messages_err(
    base: &str,
    token: Option<&str>,
    conversation_id: &str,
    before: Option<&str>,
    after: Option<&str>,
    limit: Option<u32>,
) -> Result<SocialMessagesPage, MapleApiError> {
    let tok = require_token(token)?;
    let conv_id = clean_id_segment(conversation_id, "conversation id")?;
    let clean_before = before.map(str::trim).filter(|s| !s.is_empty());
    let clean_after = after.map(str::trim).filter(|s| !s.is_empty());
    if clean_before.is_some() && clean_after.is_some() {
        return Err(MapleApiError::with_code(
            MapleApiErrorKind::ValidationFailed,
            Some(400),
            Some("INVALID_CURSOR".to_string()),
            "Cannot specify both before and after message cursors.",
        ));
    }
    let mut url = validate_api_url(&format!("{base}/client/social/conversations/{conv_id}/messages"))?;
    {
        let mut pairs = url.query_pairs_mut();
        if let Some(b) = clean_before {
            pairs.append_pair("before", b);
        }
        if let Some(a) = clean_after {
            pairs.append_pair("after", a);
        }
        if let Some(lim) = limit {
            pairs.append_pair("limit", &lim.clamp(1, 100).to_string());
        }
    }
    maple_auth::send_get_with_retry(&url, tok, "Could not load direct messages")
}

pub fn social_send_message_err(
    base: &str,
    token: Option<&str>,
    conversation_id: &str,
    body_text: &str,
    client_nonce: Option<&str>,
) -> Result<SocialSendMessageResult, MapleApiError> {
    let tok = require_token(token)?;
    let conv_id = clean_id_segment(conversation_id, "conversation id")?;
    if body_text.contains('\0') {
        return Err(MapleApiError::with_code(
            MapleApiErrorKind::ValidationFailed,
            Some(400),
            Some("VALIDATION_ERROR".to_string()),
            "Message contains invalid characters.",
        ));
    }
    let trimmed = body_text.trim();
    if trimmed.is_empty() || trimmed.chars().count() > 1000 {
        return Err(MapleApiError::with_code(
            MapleApiErrorKind::ValidationFailed,
            Some(400),
            Some("VALIDATION_ERROR".to_string()),
            "Message must be between 1 and 1000 characters.",
        ));
    }
    let mut payload = serde_json::Map::new();
    payload.insert(
        "body".to_string(),
        serde_json::Value::String(trimmed.to_string()),
    );
    if let Some(nonce) = client_nonce.map(str::trim).filter(|s| !s.is_empty()) {
        if nonce.len() > 80
            || !nonce
                .chars()
                .all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '_' | ':' | '-'))
        {
            return Err(MapleApiError::with_code(
                MapleApiErrorKind::ValidationFailed,
                Some(400),
                Some("VALIDATION_ERROR".to_string()),
                "Invalid clientNonce format.",
            ));
        }
        payload.insert(
            "clientNonce".to_string(),
            serde_json::Value::String(nonce.to_string()),
        );
    }
    let url = validate_api_url(&format!("{base}/client/social/conversations/{conv_id}/messages"))?;
    send_social_mutation(
        reqwest::Method::POST,
        url,
        tok,
        Some(&serde_json::Value::Object(payload)),
        "Could not send direct message",
    )
}

pub fn social_mark_read_err(
    base: &str,
    token: Option<&str>,
    conversation_id: &str,
    last_read_message_id: Option<&str>,
) -> Result<SocialReadResult, MapleApiError> {
    let tok = require_token(token)?;
    let conv_id = clean_id_segment(conversation_id, "conversation id")?;
    let mut payload = serde_json::Map::new();
    if let Some(msg_id) = last_read_message_id.map(str::trim).filter(|s| !s.is_empty()) {
        payload.insert(
            "lastReadMessageId".to_string(),
            serde_json::Value::String(msg_id.to_string()),
        );
    }
    let url = validate_api_url(&format!("{base}/client/social/conversations/{conv_id}/read"))?;
    send_social_mutation(
        reqwest::Method::POST,
        url,
        tok,
        Some(&serde_json::Value::Object(payload)),
        "Could not mark conversation as read",
    )
}

pub fn social_poll_events_err(
    base: &str,
    token: Option<&str>,
    after_iso: Option<&str>,
    limit: Option<u32>,
) -> Result<SocialEventsPage, MapleApiError> {
    let tok = require_token(token)?;
    let mut url = validate_api_url(&format!("{base}/client/social/events"))?;
    {
        let mut pairs = url.query_pairs_mut();
        if let Some(after) = after_iso.map(str::trim).filter(|s| !s.is_empty()) {
            pairs.append_pair("after", after);
        }
        if let Some(lim) = limit {
            pairs.append_pair("limit", &lim.clamp(1, 100).to_string());
        }
    }
    maple_auth::send_get_with_retry(&url, tok, "Could not poll social updates")
}

pub fn social_get_privacy_err(
    base: &str,
    token: Option<&str>,
) -> Result<SocialPrivacySettings, MapleApiError> {
    let tok = require_token(token)?;
    let url = validate_api_url(&format!("{base}/client/social/privacy"))?;
    let parsed: WirePrivacyResponse =
        maple_auth::send_get_with_retry(&url, tok, "Could not load privacy settings")?;
    Ok(parsed.settings)
}

pub fn social_update_privacy_err(
    base: &str,
    token: Option<&str>,
    friend_requests_policy: Option<&str>,
    presence_policy: Option<&str>,
    dm_policy: Option<&str>,
) -> Result<SocialPrivacySettings, MapleApiError> {
    let tok = require_token(token)?;
    let mut payload = serde_json::Map::new();
    if let Some(v) = friend_requests_policy.map(str::trim).filter(|s| !s.is_empty()) {
        if !matches!(v, "everyone" | "friends_of_friends" | "nobody") {
            return Err(MapleApiError::with_code(
                MapleApiErrorKind::ValidationFailed,
                Some(400),
                Some("VALIDATION_ERROR".to_string()),
                "Invalid friendRequestsPolicy value.",
            ));
        }
        payload.insert(
            "friendRequestsPolicy".to_string(),
            serde_json::Value::String(v.to_string()),
        );
    }
    if let Some(v) = presence_policy.map(str::trim).filter(|s| !s.is_empty()) {
        if !matches!(v, "everyone" | "friends" | "nobody") {
            return Err(MapleApiError::with_code(
                MapleApiErrorKind::ValidationFailed,
                Some(400),
                Some("VALIDATION_ERROR".to_string()),
                "Invalid presencePolicy value.",
            ));
        }
        payload.insert(
            "presencePolicy".to_string(),
            serde_json::Value::String(v.to_string()),
        );
    }
    if let Some(v) = dm_policy.map(str::trim).filter(|s| !s.is_empty()) {
        if !matches!(v, "everyone" | "friends" | "nobody") {
            return Err(MapleApiError::with_code(
                MapleApiErrorKind::ValidationFailed,
                Some(400),
                Some("VALIDATION_ERROR".to_string()),
                "Invalid dmPolicy value.",
            ));
        }
        payload.insert("dmPolicy".to_string(), serde_json::Value::String(v.to_string()));
    }
    if payload.is_empty() {
        return Err(MapleApiError::with_code(
            MapleApiErrorKind::ValidationFailed,
            Some(400),
            Some("VALIDATION_ERROR".to_string()),
            "Provide at least one privacy policy setting to update.",
        ));
    }
    let url = validate_api_url(&format!("{base}/client/social/privacy"))?;
    let parsed: WirePrivacyResponse = send_social_mutation(
        reqwest::Method::PATCH,
        url,
        tok,
        Some(&serde_json::Value::Object(payload)),
        "Could not update privacy settings",
    )?;
    Ok(parsed.settings)
}

pub fn social_submit_report_err(
    base: &str,
    token: Option<&str>,
    reported_uuid: Option<&str>,
    reported_username: Option<&str>,
    category: &str,
    reason: &str,
    conversation_id: Option<&str>,
    message_id: Option<&str>,
) -> Result<SocialReportSubmitResult, MapleApiError> {
    let tok = require_token(token)?;
    let clean_cat = category.trim().to_ascii_lowercase();
    if !matches!(
        clean_cat.as_str(),
        "spam" | "harassment" | "impersonation" | "scam" | "inappropriate_content" | "other"
    ) {
        return Err(MapleApiError::with_code(
            MapleApiErrorKind::ValidationFailed,
            Some(400),
            Some("VALIDATION_ERROR".to_string()),
            "Invalid abuse report category.",
        ));
    }
    let clean_reason = reason.trim();
    let reason_len = clean_reason.chars().count();
    if !(4..=1000).contains(&reason_len) {
        return Err(MapleApiError::with_code(
            MapleApiErrorKind::ValidationFailed,
            Some(400),
            Some("VALIDATION_ERROR".to_string()),
            "Report reason must be between 4 and 1000 characters.",
        ));
    }
    let mut payload = serde_json::Map::new();
    if let Some(u) = reported_uuid.map(str::trim).filter(|s| !s.is_empty()) {
        payload.insert(
            "reportedUuid".to_string(),
            serde_json::Value::String(normalize_social_uuid(u)?),
        );
    } else if let Some(name) = reported_username.map(str::trim).filter(|s| !s.is_empty()) {
        payload.insert(
            "reportedUsername".to_string(),
            serde_json::Value::String(name.to_string()),
        );
    } else {
        return Err(MapleApiError::with_code(
            MapleApiErrorKind::ValidationFailed,
            Some(400),
            Some("VALIDATION_ERROR".to_string()),
            "Specify the player UUID or username being reported.",
        ));
    }
    payload.insert("category".to_string(), serde_json::Value::String(clean_cat));
    payload.insert(
        "reason".to_string(),
        serde_json::Value::String(clean_reason.to_string()),
    );
    if let Some(cid) = conversation_id.map(str::trim).filter(|s| !s.is_empty()) {
        payload.insert(
            "conversationId".to_string(),
            serde_json::Value::String(cid.to_string()),
        );
    }
    if let Some(mid) = message_id.map(str::trim).filter(|s| !s.is_empty()) {
        payload.insert(
            "messageId".to_string(),
            serde_json::Value::String(mid.to_string()),
        );
    }
    let url = validate_api_url(&format!("{base}/client/social/reports"))?;
    send_social_mutation(
        reqwest::Method::POST,
        url,
        tok,
        Some(&serde_json::Value::Object(payload)),
        "Could not submit player report",
    )
}

/// Raw JSON pass-through proxy used by the local Fabric Mod HTTP bridge (`/v1/social/*`).
/// Preserves exact backend HTTP status, `code`, `retryAfterSeconds`, and JSON response shape
/// while never accepting caller tokens or non-social URLs.
pub fn proxy_social_raw(
    base: &str,
    token: Option<&str>,
    method: reqwest::Method,
    relative_path_and_query: &str,
    body_bytes: Option<&[u8]>,
) -> Result<(u16, String), MapleApiError> {
    let tok = require_token(token)?;
    let rel = relative_path_and_query.trim();
    if !rel.starts_with('/') || rel.contains("..") || rel.starts_with("//") {
        return Err(MapleApiError::with_code(
            MapleApiErrorKind::ValidationFailed,
            Some(400),
            Some("VALIDATION_ERROR".to_string()),
            "Invalid social bridge path.",
        ));
    }
    let url = validate_api_url(&format!("{base}/client/social{rel}"))?;
    let client = shared_http_client()?;
    let mut req = client.request(method, url).bearer_auth(tok);
    if let Some(bytes) = body_bytes {
        if !bytes.is_empty() {
            req = req
                .header(reqwest::header::CONTENT_TYPE, "application/json")
                .body(bytes.to_vec());
        }
    }
    let res = req
        .send()
        .map_err(|e| classify_reqwest_error(DEFAULT_DEVICE_RETRY_ERR_PREFIX, &e))?;
    let status = res.status().as_u16();
    let mut text = String::new();
    res.take(MAX_SOCIAL_BODY_BYTES)
        .read_to_string(&mut text)
        .map_err(|e| {
            MapleApiError::new(
                MapleApiErrorKind::InvalidResponse,
                Some(status),
                format!("Could not read Maple social response: {e}"),
            )
        })?;
    if status == 401 {
        return Err(parse_error_envelope(status, &text));
    }
    if text.trim().is_empty() {
        return Ok((status, "{}".to_string()));
    }
    Ok((status, text))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::{BufRead, BufReader, Read, Write};
    use std::net::TcpListener;

    fn read_http_req(stream: &mut std::net::TcpStream) -> (String, String, String) {
        let mut reader = BufReader::new(stream);
        let mut line = String::new();
        let _ = reader.read_line(&mut line);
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
        let mut body = String::new();
        if len > 0 {
            let mut buf = vec![0u8; len];
            let _ = reader.read_exact(&mut buf);
            body = String::from_utf8_lossy(&buf).to_string();
        }
        (line.trim().to_string(), auth, body)
    }

    fn write_json(stream: &mut std::net::TcpStream, status: &str, body: &str) {
        let resp = format!(
            "HTTP/1.1 {status}\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
            body.len()
        );
        let _ = stream.write_all(resp.as_bytes());
        let _ = stream.flush();
    }

    #[test]
    fn validates_uuids_and_formats_rate_limit_ipc_error() {
        let norm = normalize_social_uuid("AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE").unwrap();
        assert_eq!(norm, "aaaaaaaabbbbccccddddeeeeeeeeeeee");
        assert!(normalize_social_uuid("not-a-uuid").is_err());

        let err = MapleApiError::with_code(
            MapleApiErrorKind::RateLimited,
            Some(429),
            Some("RATE_LIMITED".to_string()),
            "Too many requests.",
        )
        .with_retry_after(Some(12));
        let ipc = maple_api_error_to_ipc_string(err.clone());
        assert!(ipc.starts_with("MAPLE_SOCIAL_ERR:"));
        assert!(ipc.contains("\"retryAfterSeconds\":12"));
        let (line, body) = maple_api_error_to_http_response(&err);
        assert_eq!(line, "429 Too Many Requests");
        assert!(body.contains("\"RATE_LIMITED\""));
    }

    #[test]
    fn social_friends_dm_send_and_events_follow_contract() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");
        let srv = std::thread::spawn(move || {
            for i in 0..3 {
                let (mut stream, _) = listener.accept().unwrap();
                let (req_line, auth, body) = read_http_req(&mut stream);
                assert_eq!(auth, "Bearer mpl_la_social");
                match i {
                    0 => {
                        assert!(req_line.starts_with("GET /client/social/friends "));
                        let payload = r##"{"friends":[{"friendshipId":"fr_1","sinceIso":"2026-12-13T12:00:00.000Z","player":{"minecraftUuid":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","username":"MapleBob","mapleVerified":true,"rank":"partner","primaryRole":{"id":"partner","name":"Partner","iconColorHex":"#D946EF"},"maplePlusActive":false},"presence":{"minecraftUuid":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","status":"online","clientSurface":"mod","serverAddress":"play.mapleclient.net","hidden":false}}],"count":1}"##;
                        write_json(&mut stream, "200 OK", payload);
                    }
                    1 => {
                        assert!(req_line.starts_with("POST /client/social/conversations/dm_1/messages"));
                        assert!(body.contains("clientNonce"));
                        let payload = r#"{"ok":true,"deduplicated":false,"message":{"id":"msg_1","conversationId":"dm_1","senderUuid":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","recipientUuid":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","body":"hi there","clientNonce":"nonce-1","createdAtIso":"2026-12-13T12:01:00.000Z"}}"#;
                        write_json(&mut stream, "201 Created", payload);
                    }
                    _ => {
                        assert!(req_line.starts_with("GET /client/social/events?after=2026-12-13T12%3A00%3A00Z"));
                        let payload = r#"{"ok":true,"afterIso":"2026-12-13T12:00:00Z","cursorIso":"2026-12-13T12:01:05Z","serverTimeIso":"2026-12-13T12:01:05Z","hasMore":false,"events":[{"type":"presence_update","occurredAtIso":"2026-12-13T12:01:02Z","presence":{"minecraftUuid":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","status":"away","clientSurface":"launcher","serverAddress":null,"hidden":false}}]}"#;
                        write_json(&mut stream, "200 OK", payload);
                    }
                }
            }
        });

        let friends = social_list_friends_err(&base, Some("mpl_la_social")).unwrap();
        assert_eq!(friends.len(), 1);
        assert_eq!(friends[0].player.rank.as_deref(), Some("partner"));
        assert_eq!(
            friends[0].player.primary_role.as_ref().and_then(|r| r.icon_color_hex.as_deref()),
            Some("#D946EF")
        );

        let sent = social_send_message_err(
            &base,
            Some("mpl_la_social"),
            "dm_1",
            "hi there",
            Some("nonce-1"),
        )
        .unwrap();
        assert!(!sent.deduplicated);
        assert_eq!(sent.message.id, "msg_1");

        let events = social_poll_events_err(
            &base,
            Some("mpl_la_social"),
            Some("2026-12-13T12:00:00Z"),
            Some(50),
        )
        .unwrap();
        assert_eq!(events.cursor_iso, "2026-12-13T12:01:05Z");
        assert_eq!(events.events.len(), 1);
        assert_eq!(events.events[0].event_type, "presence_update");

        srv.join().unwrap();
    }

    #[test]
    fn validates_and_normalizes_server_addresses() {
        assert_eq!(
            normalize_social_server_address("  Play.MapleClient.NET:25565 "),
            Some("play.mapleclient.net:25565".to_string())
        );
        assert_eq!(
            normalize_social_server_address("mc.hypixel.net"),
            Some("mc.hypixel.net".to_string())
        );
        assert_eq!(normalize_social_server_address(""), None);
        assert_eq!(normalize_social_server_address("bad host!"), None);
        assert_eq!(normalize_social_server_address("play.net:0"), None);
        assert_eq!(normalize_social_server_address("play.net:65536"), None);
        assert_eq!(normalize_social_server_address("[::1]:25565"), None);
        assert_eq!(normalize_social_server_address("https://play.mapleclient.net"), None);
        assert_eq!(normalize_social_server_address(".leadingdot.net"), None);
        assert_eq!(normalize_social_server_address("trailingdot.net."), None);
        assert_eq!(normalize_social_server_address(&"a".repeat(121)), None);
    }

    #[test]
    fn heartbeat_normalizes_online_server_and_clears_server_when_offline() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let base = format!("http://127.0.0.1:{port}");
        let srv = std::thread::spawn(move || {
            for i in 0..2 {
                let (mut stream, _) = listener.accept().unwrap();
                let (req_line, auth, body) = read_http_req(&mut stream);
                assert!(req_line.starts_with("POST /client/social/presence/heartbeat "));
                assert_eq!(auth, "Bearer mpl_la_social");
                let parsed: serde_json::Value = serde_json::from_str(&body).unwrap();
                if i == 0 {
                    assert_eq!(parsed["status"], "online");
                    assert_eq!(parsed["clientSurface"], "mod");
                    assert_eq!(parsed["serverAddress"], "play.mapleclient.net:25565");
                    write_json(
                        &mut stream,
                        "200 OK",
                        r#"{"ok":true,"presence":{"minecraftUuid":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","status":"online","clientSurface":"mod","serverAddress":"play.mapleclient.net:25565","hidden":false}}"#,
                    );
                } else {
                    assert_eq!(parsed["status"], "offline");
                    assert_eq!(parsed["clientSurface"], "launcher");
                    assert!(parsed["serverAddress"].is_null());
                    write_json(
                        &mut stream,
                        "200 OK",
                        r#"{"ok":true,"presence":{"minecraftUuid":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","status":"offline","clientSurface":"launcher","serverAddress":null,"hidden":false}}"#,
                    );
                }
            }
        });

        let online = social_heartbeat_err(
            &base,
            Some("mpl_la_social"),
            Some("online"),
            Some("mod"),
            Some("Play.MapleClient.NET:25565"),
        )
        .unwrap();
        assert_eq!(online.server_address.as_deref(), Some("play.mapleclient.net:25565"));

        let offline = social_heartbeat_err(
            &base,
            Some("mpl_la_social"),
            Some("offline"),
            Some("launcher"),
            Some("play.mapleclient.net:25565"),
        )
        .unwrap();
        assert_eq!(offline.status, "offline");
        assert!(offline.server_address.is_none());

        srv.join().unwrap();
    }
}
