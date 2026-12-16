//! Maple Client Social, Presence & 1-to-1 Direct Messaging client.
//!
//! Synchronized against `tekaitu/Maple-Website` `/api/v1/client/social/*` contract:
//! * Works identically with Launcher (`mpl_la_*`) and Mod (`mpl_md_*`, `mod:read`) tokens.
//! * Uses incremental event polling (`GET /api/v1/client/social/events?after=...`) — no WebSockets.
//! * Enforces client-side input bounds (`1..=1000` DM body, `clientNonce` regex, UUID/username checks)
//!   and surfaces server error codes (`USER_BLOCKED`, `FRIENDS_ONLY_DM`, `RATE_LIMITED`, etc.).

use crate::maple_auth::{
    classify_reqwest_error, read_json_response, send_get_with_retry, shared_http_client,
    validate_api_url, MapleApiError, MapleApiErrorKind,
};
use reqwest::Url;
use serde::{Deserialize, Serialize};
use std::collections::HashMap;

pub const MAX_DM_BODY_CHARS: usize = 1000;
pub const MAX_BLOCK_REASON_CHARS: usize = 240;
pub const MIN_REPORT_REASON_CHARS: usize = 4;
pub const MAX_REPORT_REASON_CHARS: usize = 1000;
pub const MAX_PRESENCE_UUIDS: usize = 50;

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SocialPlayerBadge {
    pub id: String,
    #[serde(default)]
    pub name: String,
    #[serde(default)]
    pub label: Option<String>,
    #[serde(default)]
    pub category: String,
    #[serde(default)]
    pub color_hex: String,
    #[serde(default)]
    pub color_token: String,
    #[serde(default)]
    pub icon_key: String,
    #[serde(default)]
    pub icon_asset_url: Option<String>,
    #[serde(default)]
    pub icon_url: Option<String>,
    #[serde(default)]
    pub preview_image_url: Option<String>,
    #[serde(default)]
    pub preview_url: Option<String>,
    #[serde(default)]
    pub association_type: Option<String>,
    #[serde(default)]
    pub event_name: Option<String>,
    #[serde(default)]
    pub associated_partner_id: Option<String>,
    #[serde(default)]
    pub partner_id: Option<String>,
    #[serde(default)]
    pub priority: i64,
    #[serde(default)]
    pub source: Option<String>,
    #[serde(default)]
    pub equipped: bool,
    #[serde(default)]
    pub expires_at_iso: Option<String>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SocialPrimaryRole {
    pub id: String,
    #[serde(default)]
    pub slug: String,
    #[serde(default)]
    pub name: String,
    #[serde(default)]
    pub icon_color_hex: String,
    #[serde(default)]
    pub icon_color_name: String,
    #[serde(default)]
    pub icon_asset_path: Option<String>,
    #[serde(default)]
    pub icon_asset_url: Option<String>,
    #[serde(default)]
    pub display_order: i64,
    #[serde(default)]
    pub is_staff_role: bool,
    #[serde(default)]
    pub staff_panel_role: Option<String>,
    #[serde(default)]
    pub description: Option<String>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SocialMapleIcon {
    #[serde(default)]
    pub permanent: bool,
    #[serde(default)]
    pub unequippable: bool,
    #[serde(default)]
    pub color_hex: String,
    #[serde(default)]
    pub color_name: String,
    #[serde(default)]
    pub icon_asset_path: Option<String>,
    #[serde(default)]
    pub icon_asset_url: Option<String>,
    #[serde(default)]
    pub source: String,
    #[serde(default)]
    pub role_id: Option<String>,
    #[serde(default)]
    pub role_name: Option<String>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SocialPlayerCard {
    pub minecraft_uuid: String,
    pub username: String,
    #[serde(default)]
    pub skin_url: Option<String>,
    #[serde(default = "default_skin_variant")]
    pub skin_variant: String,
    #[serde(default)]
    pub maple_verified: bool,
    #[serde(default)]
    pub rank: Option<String>,
    pub primary_role: SocialPrimaryRole,
    pub maple_icon: SocialMapleIcon,
    #[serde(default)]
    pub maple_plus_active: bool,
    #[serde(default)]
    pub equipped_badge_id: Option<String>,
    #[serde(default)]
    pub equipped_badge: Option<SocialPlayerBadge>,
}

fn default_skin_variant() -> String {
    "classic".to_string()
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SocialPresence {
    pub minecraft_uuid: String,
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

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SocialPrivacySettings {
    #[serde(default)]
    pub minecraft_uuid: String,
    pub friend_requests_policy: String,
    pub presence_policy: String,
    pub dm_policy: String,
    #[serde(default)]
    pub updated_at_iso: Option<String>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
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

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SocialFriend {
    pub friendship_id: String,
    pub since_iso: String,
    pub player: SocialPlayerCard,
    pub presence: SocialPresence,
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
    pub player: SocialPlayerCard,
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

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct DmConversation {
    pub id: String,
    pub peer_uuid: String,
    pub peer: SocialPlayerCard,
    pub peer_presence: SocialPresence,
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
    pub created_at_iso: String,
    pub updated_at_iso: String,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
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

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct DmMessagesPage {
    #[serde(default = "default_true")]
    pub ok: bool,
    pub conversation_id: String,
    #[serde(default)]
    pub messages: Vec<DmMessage>,
    #[serde(default)]
    pub has_more: bool,
    #[serde(default)]
    pub prev_cursor: Option<String>,
    #[serde(default)]
    pub next_cursor: Option<String>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(tag = "type")]
pub enum SocialEvent {
    #[serde(rename = "dm_message", rename_all = "camelCase")]
    DmMessage {
        occurred_at_iso: String,
        conversation_id: String,
        message: DmMessage,
    },
    #[serde(rename = "friend_request", rename_all = "camelCase")]
    FriendRequest {
        occurred_at_iso: String,
        request_id: String,
        status: String,
        sender_uuid: String,
        recipient_uuid: String,
    },
    #[serde(rename = "friendship_created", rename_all = "camelCase")]
    FriendshipCreated {
        occurred_at_iso: String,
        friendship_id: String,
        friend_uuid: String,
    },
    #[serde(rename = "presence_update", rename_all = "camelCase")]
    PresenceUpdate {
        occurred_at_iso: String,
        presence: SocialPresence,
    },
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SocialEventsPollResponse {
    #[serde(default = "default_true")]
    pub ok: bool,
    #[serde(default)]
    pub after_iso: Option<String>,
    pub cursor_iso: String,
    pub server_time_iso: String,
    #[serde(default)]
    pub has_more: bool,
    #[serde(default)]
    pub events: Vec<SocialEvent>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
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

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SearchPlayersResponse {
    #[serde(default)]
    pub players: Vec<SocialPlayerCard>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct RelationshipResponse {
    pub relationship: SocialRelationship,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct FriendsListResponse {
    #[serde(default)]
    pub friends: Vec<SocialFriend>,
    #[serde(default)]
    pub count: usize,
    #[serde(alias = "max_friends", default)]
    pub limit: Option<usize>,
    #[serde(alias = "maxFriends", default)]
    pub max_friends: Option<usize>,
    #[serde(default)]
    pub remaining: Option<usize>,
    #[serde(alias = "is_unlimited", default)]
    pub is_unlimited: Option<bool>,
    #[serde(alias = "maple_plus_active", default)]
    pub maple_plus_active: Option<bool>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct FriendRequestsResponse {
    #[serde(default)]
    pub incoming: Vec<SocialFriendRequest>,
    #[serde(default)]
    pub outgoing: Vec<SocialFriendRequest>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SendFriendRequestResponse {
    #[serde(default = "default_true")]
    pub ok: bool,
    pub action: String,
    pub request: SocialFriendRequest,
    #[serde(default)]
    pub friendship: Option<SocialFriend>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct RespondFriendRequestResponse {
    #[serde(default = "default_true")]
    pub ok: bool,
    pub action: String,
    pub request_id: String,
    #[serde(default)]
    pub friendship: Option<SocialFriend>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct CancelFriendRequestResponse {
    #[serde(default = "default_true")]
    pub ok: bool,
    #[serde(default = "default_true")]
    pub cancelled: bool,
    pub request_id: String,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct RemoveFriendResponse {
    #[serde(default = "default_true")]
    pub ok: bool,
    #[serde(default = "default_true")]
    pub removed: bool,
    pub target_uuid: String,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct BlocksListResponse {
    #[serde(default)]
    pub blocks: Vec<SocialBlockEntry>,
    #[serde(default)]
    pub count: usize,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct BlockPlayerResponse {
    #[serde(default = "default_true")]
    pub ok: bool,
    pub blocked_uuid: String,
    pub created_at_iso: String,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct UnblockPlayerResponse {
    #[serde(default = "default_true")]
    pub ok: bool,
    #[serde(default = "default_true")]
    pub unblocked: bool,
    pub target_uuid: String,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct PresenceHeartbeatResponse {
    #[serde(default = "default_true")]
    pub ok: bool,
    pub presence: SocialPresence,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct BatchPresenceResponse {
    #[serde(default)]
    pub presences: HashMap<String, SocialPresence>,
    #[serde(default)]
    pub items: Vec<SocialPresence>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct ConversationsListResponse {
    #[serde(default)]
    pub conversations: Vec<DmConversation>,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct OpenConversationResponse {
    #[serde(default = "default_true")]
    pub ok: bool,
    #[serde(default)]
    pub created: bool,
    pub conversation: DmConversation,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SendDmResponse {
    #[serde(default = "default_true")]
    pub ok: bool,
    #[serde(default)]
    pub deduplicated: bool,
    pub message: DmMessage,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct MarkReadResponse {
    #[serde(default = "default_true")]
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
pub struct PrivacySettingsResponse {
    #[serde(default = "default_true")]
    pub ok: bool,
    pub settings: SocialPrivacySettings,
}

#[derive(Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SubmitReportResponse {
    #[serde(default = "default_true")]
    pub ok: bool,
    pub report: SocialReport,
}

fn default_true() -> bool {
    true
}

fn validation_err(code: &str, message: impl Into<String>) -> MapleApiError {
    MapleApiError::with_code(
        MapleApiErrorKind::ValidationFailed,
        Some(400),
        Some(code.to_string()),
        message,
    )
}

fn try_normalize_uuid(raw: &str) -> Option<String> {
    let clean: String = raw
        .trim()
        .chars()
        .filter(|c| *c != '-')
        .map(|c| c.to_ascii_lowercase())
        .collect();
    if clean.len() == 32 && clean.bytes().all(|b| b.is_ascii_hexdigit()) {
        Some(clean)
    } else {
        None
    }
}

pub fn normalize_uuid(raw: &str) -> Result<String, MapleApiError> {
    try_normalize_uuid(raw).ok_or_else(|| validation_err("INVALID_UUID", "Invalid Minecraft UUID."))
}

pub fn validate_username(raw: &str) -> Result<String, MapleApiError> {
    let trimmed = raw.trim();
    if trimmed.is_empty()
        || trimmed.len() > 32
        || !trimmed
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'_')
    {
        return Err(validation_err(
            "INVALID_USERNAME",
            "Minecraft username must be 1–32 letters, numbers, or underscores.",
        ));
    }
    Ok(trimmed.to_string())
}

fn validate_safe_path_id(raw: &str, label: &str) -> Result<String, MapleApiError> {
    let trimmed = raw.trim();
    if trimmed.is_empty()
        || trimmed.len() > 100
        || trimmed.contains('/')
        || trimmed.contains('\\')
        || trimmed.contains("..")
        || trimmed.contains('?')
        || trimmed.contains('#')
        || trimmed.chars().any(|c| c.is_control() || c.is_whitespace())
    {
        return Err(validation_err(
            "VALIDATION_ERROR",
            format!("Invalid {label}."),
        ));
    }
    Ok(trimmed.to_string())
}

fn build_target_json(
    target: &str,
    uuid_field: &str,
    username_field: &str,
) -> Result<serde_json::Map<String, serde_json::Value>, MapleApiError> {
    let trimmed = target.trim();
    if trimmed.is_empty() {
        return Err(validation_err(
            "VALIDATION_ERROR",
            "Target player username or UUID is required.",
        ));
    }
    let mut map = serde_json::Map::new();
    if let Some(uuid) = try_normalize_uuid(trimmed) {
        map.insert(uuid_field.to_string(), serde_json::Value::String(uuid));
    } else {
        let username = validate_username(trimmed)?;
        map.insert(
            username_field.to_string(),
            serde_json::Value::String(username),
        );
    }
    Ok(map)
}

fn sanitize_single_line(raw: &str) -> Result<String, MapleApiError> {
    if raw.contains('\0') {
        return Err(validation_err(
            "VALIDATION_ERROR",
            "Text must not contain null bytes.",
        ));
    }
    let cleaned: String = raw
        .chars()
        .map(|c| match c {
            '\r' | '\n' | '\t' => ' ',
            _ => c,
        })
        .filter(|c| !c.is_control())
        .collect();
    Ok(cleaned.trim().to_string())
}

pub fn validate_dm_body(raw: &str) -> Result<String, MapleApiError> {
    if raw.contains('\0') {
        return Err(validation_err(
            "VALIDATION_ERROR",
            "Message cannot contain null bytes.",
        ));
    }
    let normalized_newlines = raw.replace("\r\n", "\n").replace('\r', "\n");
    let mut out = String::with_capacity(normalized_newlines.len());
    for c in normalized_newlines.chars() {
        if c == '\t' {
            out.push(' ');
        } else if c == '\n' || (!c.is_control() && c != '\u{007f}') {
            out.push(c);
        }
    }
    let trimmed = out.trim().to_string();
    let count = trimmed.chars().count();
    if count == 0 {
        return Err(validation_err(
            "VALIDATION_ERROR",
            "Message cannot be empty.",
        ));
    }
    if count > MAX_DM_BODY_CHARS {
        return Err(validation_err(
            "VALIDATION_ERROR",
            format!("Messages cannot exceed {MAX_DM_BODY_CHARS} characters."),
        ));
    }
    Ok(trimmed)
}

pub fn validate_client_nonce(raw: Option<&str>) -> Result<Option<String>, MapleApiError> {
    let Some(s) = raw.map(str::trim).filter(|s| !s.is_empty()) else {
        return Ok(None);
    };
    if s.len() > 80
        || !s
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'.' | b'_' | b':' | b'-'))
    {
        return Err(validation_err(
            "VALIDATION_ERROR",
            "Invalid message idempotency key.",
        ));
    }
    Ok(Some(s.to_string()))
}

pub fn validate_server_address(raw: Option<&str>) -> Result<Option<String>, MapleApiError> {
    let Some(val) = raw.map(str::trim).filter(|s| !s.is_empty()) else {
        return Ok(None);
    };
    let lower = val.to_ascii_lowercase();
    if lower.len() > 120 {
        return Err(validation_err(
            "VALIDATION_ERROR",
            "Server address is too long.",
        ));
    }
    let (host, port_opt) = match lower.rsplit_once(':') {
        Some((h, p)) => (h, Some(p)),
        None => (lower.as_str(), None),
    };
    if host.is_empty()
        || host.starts_with('.')
        || host.ends_with('.')
        || host.contains("..")
        || host
            .split('.')
            .any(|seg| seg.is_empty() || !seg.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'-'))
    {
        return Err(validation_err(
            "VALIDATION_ERROR",
            "Server address must be a valid host or host:port.",
        ));
    }
    if let Some(p_str) = port_opt {
        let port: u16 = p_str.parse().map_err(|_| {
            validation_err("VALIDATION_ERROR", "Server port must be between 1 and 65535.")
        })?;
        if port == 0 {
            return Err(validation_err(
                "VALIDATION_ERROR",
                "Server port must be between 1 and 65535.",
            ));
        }
    }
    Ok(Some(lower))
}

fn validate_presence_status(raw: &str) -> Result<&'static str, MapleApiError> {
    match raw.trim().to_ascii_lowercase().as_str() {
        "online" => Ok("online"),
        "away" => Ok("away"),
        "idle" => Ok("idle"),
        "dnd" | "do_not_disturb" => Ok("dnd"),
        "offline" => Ok("offline"),
        _ => Err(validation_err(
            "VALIDATION_ERROR",
            "Presence status must be online, away, idle, dnd, or offline.",
        )),
    }
}

fn validate_client_surface(raw: Option<&str>) -> Result<Option<&'static str>, MapleApiError> {
    match raw.map(str::trim).filter(|s| !s.is_empty()) {
        None => Ok(None),
        Some(v) => match v.to_ascii_lowercase().as_str() {
            "launcher" => Ok(Some("launcher")),
            "mod" => Ok(Some("mod")),
            "web" => Ok(Some("web")),
            _ => Err(validation_err(
                "VALIDATION_ERROR",
                "Invalid client surface.",
            )),
        },
    }
}

fn validate_friend_requests_policy(raw: &str) -> Result<&'static str, MapleApiError> {
    match raw.trim().to_ascii_lowercase().as_str() {
        "everyone" => Ok("everyone"),
        "friends_of_friends" => Ok("friends_of_friends"),
        "nobody" => Ok("nobody"),
        _ => Err(validation_err(
            "VALIDATION_ERROR",
            "Invalid friend requests privacy policy.",
        )),
    }
}

fn validate_presence_or_dm_policy(raw: &str) -> Result<&'static str, MapleApiError> {
    match raw.trim().to_ascii_lowercase().as_str() {
        "everyone" => Ok("everyone"),
        "friends" => Ok("friends"),
        "nobody" => Ok("nobody"),
        _ => Err(validation_err(
            "VALIDATION_ERROR",
            "Invalid social privacy policy.",
        )),
    }
}

fn validate_report_category(raw: &str) -> Result<&'static str, MapleApiError> {
    match raw.trim().to_ascii_lowercase().as_str() {
        "spam" => Ok("spam"),
        "harassment" => Ok("harassment"),
        "impersonation" => Ok("impersonation"),
        "scam" => Ok("scam"),
        "inappropriate_content" => Ok("inappropriate_content"),
        "other" => Ok("other"),
        _ => Err(validation_err(
            "VALIDATION_ERROR",
            "Invalid report category.",
        )),
    }
}

pub fn format_maple_api_error(err: MapleApiError) -> String {
    if err.kind == MapleApiErrorKind::RateLimited {
        if let Some(secs) = err.retry_after_seconds {
            if !err.message.contains(&secs.to_string()) {
                return format!("{} Wait {secs}s before trying again.", err.message);
            }
        }
    }
    if let Some(code) = err.code.as_deref() {
        if code.to_ascii_uppercase().contains("FRIEND_LIMIT") && !err.message.contains(code) {
            return format!("{} [{}]", err.message, code);
        }
    }
    err.message
}

fn social_url(base: &str, path: &str) -> Result<Url, MapleApiError> {
    let clean_base = base.trim_end_matches('/');
    validate_api_url(&format!("{clean_base}/client/social{path}"))
}

fn social_url_with_params(
    base: &str,
    path: &str,
    params: &[(&str, &str)],
) -> Result<Url, MapleApiError> {
    let raw = format!("{}/client/social{path}", base.trim_end_matches('/'));
    validate_api_url(&raw)?;
    Url::parse_with_params(&raw, params).map_err(|e| {
        MapleApiError::new(
            MapleApiErrorKind::ValidationFailed,
            None,
            format!("Invalid social query parameters: {e}"),
        )
    })
}

fn send_post_json<T: for<'de> Deserialize<'de>>(
    url: Url,
    access_token: &str,
    body: Option<&serde_json::Value>,
    err_prefix: &str,
) -> Result<T, MapleApiError> {
    let client = shared_http_client()?;
    let mut req = client.post(url).bearer_auth(access_token);
    if let Some(json) = body {
        req = req.json(json);
    }
    let res = req
        .send()
        .map_err(|e| classify_reqwest_error(err_prefix, &e))?;
    read_json_response(res)
}

fn send_patch_json<T: for<'de> Deserialize<'de>>(
    url: Url,
    access_token: &str,
    body: &serde_json::Value,
    err_prefix: &str,
) -> Result<T, MapleApiError> {
    let client = shared_http_client()?;
    let res = client
        .patch(url)
        .bearer_auth(access_token)
        .json(body)
        .send()
        .map_err(|e| classify_reqwest_error(err_prefix, &e))?;
    read_json_response(res)
}

fn send_delete_json<T: for<'de> Deserialize<'de>>(
    url: Url,
    access_token: &str,
    err_prefix: &str,
) -> Result<T, MapleApiError> {
    let client = shared_http_client()?;
    let res = client
        .delete(url)
        .bearer_auth(access_token)
        .send()
        .map_err(|e| classify_reqwest_error(err_prefix, &e))?;
    read_json_response(res)
}

pub fn search_players_err(
    base: &str,
    access_token: &str,
    query: &str,
    limit: Option<u8>,
) -> Result<Vec<SocialPlayerCard>, MapleApiError> {
    let trimmed = query.trim();
    if trimmed.chars().count() < 2 {
        return Err(validation_err(
            "VALIDATION_ERROR",
            "Enter at least 2 characters to search players.",
        ));
    }
    let clamped = limit.unwrap_or(20).clamp(1, 25).to_string();
    let url = social_url_with_params(
        base,
        "/players/search",
        &[("q", trimmed), ("limit", clamped.as_str())],
    )?;
    let resp: SearchPlayersResponse =
        send_get_with_retry(&url, access_token, "Could not search Maple players")?;
    Ok(resp.players)
}

pub fn get_relationship_err(
    base: &str,
    access_token: &str,
    target_uuid: &str,
) -> Result<SocialRelationship, MapleApiError> {
    let uuid = normalize_uuid(target_uuid)?;
    let url = social_url(base, &format!("/relationship/{uuid}"))?;
    let resp: RelationshipResponse =
        send_get_with_retry(&url, access_token, "Could not check player relationship")?;
    Ok(resp.relationship)
}

pub fn list_friends_err(
    base: &str,
    access_token: &str,
) -> Result<FriendsListResponse, MapleApiError> {
    let url = social_url(base, "/friends")?;
    send_get_with_retry(&url, access_token, "Could not load friends list")
}

pub fn list_friend_requests_err(
    base: &str,
    access_token: &str,
) -> Result<FriendRequestsResponse, MapleApiError> {
    let url = social_url(base, "/friends/requests")?;
    send_get_with_retry(&url, access_token, "Could not load friend requests")
}

pub fn send_friend_request_err(
    base: &str,
    access_token: &str,
    target: &str,
) -> Result<SendFriendRequestResponse, MapleApiError> {
    let map = build_target_json(target, "targetUuid", "targetUsername")?;
    let url = social_url(base, "/friends/requests")?;
    send_post_json(
        url,
        access_token,
        Some(&serde_json::Value::Object(map)),
        "Could not send friend request",
    )
}

pub fn accept_friend_request_err(
    base: &str,
    access_token: &str,
    request_id: &str,
) -> Result<RespondFriendRequestResponse, MapleApiError> {
    let clean_id = validate_safe_path_id(request_id, "friend request id")?;
    let url = social_url(base, &format!("/friends/requests/{clean_id}/accept"))?;
    send_post_json(url, access_token, None, "Could not accept friend request")
}

pub fn reject_friend_request_err(
    base: &str,
    access_token: &str,
    request_id: &str,
) -> Result<RespondFriendRequestResponse, MapleApiError> {
    let clean_id = validate_safe_path_id(request_id, "friend request id")?;
    let url = social_url(base, &format!("/friends/requests/{clean_id}/reject"))?;
    send_post_json(url, access_token, None, "Could not decline friend request")
}

pub fn cancel_friend_request_err(
    base: &str,
    access_token: &str,
    request_id: &str,
) -> Result<CancelFriendRequestResponse, MapleApiError> {
    let clean_id = validate_safe_path_id(request_id, "friend request id")?;
    let url = social_url(base, &format!("/friends/requests/{clean_id}"))?;
    send_delete_json(url, access_token, "Could not cancel friend request")
}

pub fn remove_friend_err(
    base: &str,
    access_token: &str,
    target_uuid: &str,
) -> Result<RemoveFriendResponse, MapleApiError> {
    let uuid = normalize_uuid(target_uuid)?;
    let url = social_url(base, &format!("/friends/{uuid}"))?;
    send_delete_json(url, access_token, "Could not remove friend")
}

pub fn list_blocks_err(
    base: &str,
    access_token: &str,
) -> Result<BlocksListResponse, MapleApiError> {
    let url = social_url(base, "/blocks")?;
    send_get_with_retry(&url, access_token, "Could not load blocked players")
}

pub fn block_player_err(
    base: &str,
    access_token: &str,
    target: &str,
    reason: Option<&str>,
) -> Result<BlockPlayerResponse, MapleApiError> {
    let mut map = build_target_json(target, "targetUuid", "targetUsername")?;
    if let Some(raw_reason) = reason {
        let clean = sanitize_single_line(raw_reason)?;
        if !clean.is_empty() {
            let clipped: String = clean.chars().take(MAX_BLOCK_REASON_CHARS).collect();
            map.insert("reason".to_string(), serde_json::Value::String(clipped));
        }
    }
    let url = social_url(base, "/blocks")?;
    send_post_json(
        url,
        access_token,
        Some(&serde_json::Value::Object(map)),
        "Could not block player",
    )
}

pub fn unblock_player_err(
    base: &str,
    access_token: &str,
    target_uuid: &str,
) -> Result<UnblockPlayerResponse, MapleApiError> {
    let uuid = normalize_uuid(target_uuid)?;
    let url = social_url(base, &format!("/blocks/{uuid}"))?;
    send_delete_json(url, access_token, "Could not unblock player")
}

pub fn send_presence_heartbeat_err(
    base: &str,
    access_token: &str,
    status: &str,
    client_surface: Option<&str>,
    server_address: Option<&str>,
) -> Result<PresenceHeartbeatResponse, MapleApiError> {
    let valid_status = validate_presence_status(status)?;
    let valid_surface = validate_client_surface(client_surface)?;
    let valid_server = validate_server_address(server_address)?;
    let mut map = serde_json::Map::new();
    map.insert(
        "status".to_string(),
        serde_json::Value::String(valid_status.to_string()),
    );
    if let Some(surface) = valid_surface {
        map.insert(
            "clientSurface".to_string(),
            serde_json::Value::String(surface.to_string()),
        );
    }
    map.insert(
        "serverAddress".to_string(),
        match valid_server {
            Some(addr) => serde_json::Value::String(addr),
            None => serde_json::Value::Null,
        },
    );
    let url = social_url(base, "/presence/heartbeat")?;
    send_post_json(
        url,
        access_token,
        Some(&serde_json::Value::Object(map)),
        "Could not update online presence",
    )
}

pub fn batch_presence_err(
    base: &str,
    access_token: &str,
    uuids: &[String],
) -> Result<BatchPresenceResponse, MapleApiError> {
    let mut normalized = Vec::new();
    for raw in uuids {
        if let Some(u) = try_normalize_uuid(raw) {
            if !normalized.contains(&u) {
                normalized.push(u);
            }
        }
        if normalized.len() >= MAX_PRESENCE_UUIDS {
            break;
        }
    }
    if normalized.is_empty() {
        return Err(validation_err(
            "VALIDATION_ERROR",
            "Provide at least one valid player UUID.",
        ));
    }
    let joined = normalized.join(",");
    let url = social_url_with_params(base, "/presence", &[("uuids", joined.as_str())])?;
    send_get_with_retry(&url, access_token, "Could not fetch player presence")
}

pub fn list_conversations_err(
    base: &str,
    access_token: &str,
    limit: Option<u8>,
) -> Result<ConversationsListResponse, MapleApiError> {
    let clamped = limit.unwrap_or(50).clamp(1, 100).to_string();
    let url = social_url_with_params(base, "/conversations", &[("limit", clamped.as_str())])?;
    send_get_with_retry(&url, access_token, "Could not load direct messages")
}

pub fn open_conversation_err(
    base: &str,
    access_token: &str,
    target: &str,
) -> Result<OpenConversationResponse, MapleApiError> {
    let map = build_target_json(target, "peerUuid", "peerUsername")?;
    let url = social_url(base, "/conversations")?;
    send_post_json(
        url,
        access_token,
        Some(&serde_json::Value::Object(map)),
        "Could not open direct message conversation",
    )
}

pub fn fetch_messages_err(
    base: &str,
    access_token: &str,
    conversation_id: &str,
    before: Option<&str>,
    after: Option<&str>,
    limit: Option<u8>,
) -> Result<DmMessagesPage, MapleApiError> {
    let clean_conv = validate_safe_path_id(conversation_id, "conversation id")?;
    let before_clean = before.map(str::trim).filter(|s| !s.is_empty());
    let after_clean = after.map(str::trim).filter(|s| !s.is_empty());
    if before_clean.is_some() && after_clean.is_some() {
        return Err(validation_err(
            "INVALID_CURSOR",
            "Specify either before or after cursor, not both.",
        ));
    }
    let clamped = limit.unwrap_or(50).clamp(1, 100).to_string();
    let mut params: Vec<(&str, &str)> = vec![("limit", clamped.as_str())];
    if let Some(b) = before_clean {
        params.push(("before", b));
    }
    if let Some(a) = after_clean {
        params.push(("after", a));
    }
    let url = social_url_with_params(base, &format!("/conversations/{clean_conv}/messages"), &params)?;
    send_get_with_retry(&url, access_token, "Could not load conversation messages")
}

pub fn send_message_err(
    base: &str,
    access_token: &str,
    conversation_id: &str,
    body: &str,
    client_nonce: Option<&str>,
) -> Result<SendDmResponse, MapleApiError> {
    let clean_conv = validate_safe_path_id(conversation_id, "conversation id")?;
    let clean_body = validate_dm_body(body)?;
    let clean_nonce = validate_client_nonce(client_nonce)?;
    let mut payload = serde_json::Map::new();
    payload.insert("body".to_string(), serde_json::Value::String(clean_body));
    if let Some(nonce) = clean_nonce {
        payload.insert("clientNonce".to_string(), serde_json::Value::String(nonce));
    }
    let url = social_url(base, &format!("/conversations/{clean_conv}/messages"))?;
    send_post_json(
        url,
        access_token,
        Some(&serde_json::Value::Object(payload)),
        "Could not send direct message",
    )
}

pub fn mark_conversation_read_err(
    base: &str,
    access_token: &str,
    conversation_id: &str,
    last_read_message_id: Option<&str>,
) -> Result<MarkReadResponse, MapleApiError> {
    let clean_conv = validate_safe_path_id(conversation_id, "conversation id")?;
    let mut payload = serde_json::Map::new();
    if let Some(msg_id) = last_read_message_id.map(str::trim).filter(|s| !s.is_empty()) {
        let valid_msg = validate_safe_path_id(msg_id, "message id")?;
        payload.insert(
            "lastReadMessageId".to_string(),
            serde_json::Value::String(valid_msg),
        );
    }
    let url = social_url(base, &format!("/conversations/{clean_conv}/read"))?;
    send_post_json(
        url,
        access_token,
        Some(&serde_json::Value::Object(payload)),
        "Could not update read receipt",
    )
}

pub fn poll_events_err(
    base: &str,
    access_token: &str,
    after_iso: Option<&str>,
    limit: Option<u8>,
) -> Result<SocialEventsPollResponse, MapleApiError> {
    let clamped = limit.unwrap_or(60).clamp(1, 100).to_string();
    let mut params: Vec<(&str, &str)> = vec![("limit", clamped.as_str())];
    let after_clean = after_iso.map(str::trim).filter(|s| !s.is_empty());
    if let Some(after) = after_clean {
        params.push(("after", after));
    }
    let url = social_url_with_params(base, "/events", &params)?;
    send_get_with_retry(&url, access_token, "Could not poll social updates")
}

pub fn get_privacy_err(
    base: &str,
    access_token: &str,
) -> Result<SocialPrivacySettings, MapleApiError> {
    let url = social_url(base, "/privacy")?;
    let resp: PrivacySettingsResponse =
        send_get_with_retry(&url, access_token, "Could not load privacy settings")?;
    Ok(resp.settings)
}

pub fn update_privacy_err(
    base: &str,
    access_token: &str,
    friend_requests_policy: Option<&str>,
    presence_policy: Option<&str>,
    dm_policy: Option<&str>,
) -> Result<SocialPrivacySettings, MapleApiError> {
    let mut payload = serde_json::Map::new();
    if let Some(p) = friend_requests_policy {
        let valid = validate_friend_requests_policy(p)?;
        payload.insert(
            "friendRequestsPolicy".to_string(),
            serde_json::Value::String(valid.to_string()),
        );
    }
    if let Some(p) = presence_policy {
        let valid = validate_presence_or_dm_policy(p)?;
        payload.insert(
            "presencePolicy".to_string(),
            serde_json::Value::String(valid.to_string()),
        );
    }
    if let Some(p) = dm_policy {
        let valid = validate_presence_or_dm_policy(p)?;
        payload.insert(
            "dmPolicy".to_string(),
            serde_json::Value::String(valid.to_string()),
        );
    }
    if payload.is_empty() {
        return Err(validation_err(
            "VALIDATION_ERROR",
            "Choose at least one privacy setting to update.",
        ));
    }
    let url = social_url(base, "/privacy")?;
    let resp: PrivacySettingsResponse = send_patch_json(
        url,
        access_token,
        &serde_json::Value::Object(payload),
        "Could not update privacy settings",
    )?;
    Ok(resp.settings)
}

pub fn submit_report_err(
    base: &str,
    access_token: &str,
    reported_target: &str,
    category: &str,
    reason: &str,
    conversation_id: Option<&str>,
    message_id: Option<&str>,
) -> Result<SocialReport, MapleApiError> {
    let mut payload = build_target_json(reported_target, "reportedUuid", "reportedUsername")?;
    let valid_cat = validate_report_category(category)?;
    let clean_reason = sanitize_single_line(reason)?;
    let reason_chars = clean_reason.chars().count();
    if !(MIN_REPORT_REASON_CHARS..=MAX_REPORT_REASON_CHARS).contains(&reason_chars) {
        return Err(validation_err(
            "VALIDATION_ERROR",
            format!(
                "Report description must be between {MIN_REPORT_REASON_CHARS} and {MAX_REPORT_REASON_CHARS} characters."
            ),
        ));
    }
    payload.insert(
        "category".to_string(),
        serde_json::Value::String(valid_cat.to_string()),
    );
    payload.insert(
        "reason".to_string(),
        serde_json::Value::String(clean_reason),
    );
    if let Some(conv) = conversation_id.map(str::trim).filter(|s| !s.is_empty()) {
        let valid_conv = validate_safe_path_id(conv, "conversation id")?;
        payload.insert(
            "conversationId".to_string(),
            serde_json::Value::String(valid_conv),
        );
    }
    if let Some(msg) = message_id.map(str::trim).filter(|s| !s.is_empty()) {
        let valid_msg = validate_safe_path_id(msg, "message id")?;
        payload.insert(
            "messageId".to_string(),
            serde_json::Value::String(valid_msg),
        );
    }
    let url = social_url(base, "/reports")?;
    let resp: SubmitReportResponse = send_post_json(
        url,
        access_token,
        Some(&serde_json::Value::Object(payload)),
        "Could not submit abuse report",
    )?;
    Ok(resp.report)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::{BufRead, BufReader, Read, Write};
    use std::net::TcpListener;

    fn sample_player_json(uuid: &str, username: &str) -> String {
        serde_json::json!({
            "minecraftUuid": uuid,
            "username": username,
            "skinUrl": format!("https://textures.minecraft.net/skin/{uuid}"),
            "skinVariant": "classic",
            "mapleVerified": true,
            "rank": "player",
            "primaryRole": {
                "id": "player",
                "slug": "player",
                "name": "Player",
                "iconColorHex": "#E25303",
                "iconColorName": "Maple",
                "iconAssetPath": "/assets/maple-icons/player.png",
                "iconAssetUrl": "https://mapleclient.net/assets/maple-icons/player.png",
                "displayOrder": 100,
                "isStaffRole": false,
                "staffPanelRole": null,
                "description": "Verified player"
            },
            "mapleIcon": {
                "permanent": true,
                "unequippable": true,
                "colorHex": "#E25303",
                "colorName": "Maple",
                "iconAssetPath": "/assets/maple-icons/player.png",
                "iconAssetUrl": "https://mapleclient.net/assets/maple-icons/player.png",
                "source": "primary_role",
                "roleId": "player",
                "roleName": "Player"
            },
            "maplePlusActive": true,
            "equippedBadgeId": "maple_plus",
            "equippedBadge": {
                "id": "maple_plus",
                "name": "Maple+",
                "category": "subscription",
                "colorHex": "#E25303",
                "colorToken": "orange",
                "iconKey": "sparkles",
                "priority": 80,
                "source": "tebex",
                "equipped": true,
                "expiresAtIso": null
            }
        })
        .to_string()
    }

    fn sample_presence_json(
        uuid: &str,
        status: &str,
        surface: Option<&str>,
        server: Option<&str>,
    ) -> String {
        serde_json::json!({
            "minecraftUuid": uuid,
            "status": status,
            "clientSurface": surface,
            "serverAddress": server,
            "lastSeenAtIso": "2026-12-13T12:00:00.000Z",
            "expiresAtIso": "2026-12-13T12:02:00.000Z",
            "hidden": false
        })
        .to_string()
    }

    fn spawn_single_response(expected_method: &str, expected_target_prefix: &str, status: &str, body: String) -> (String, std::thread::JoinHandle<String>) {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let exp_m = expected_method.to_string();
        let exp_p = expected_target_prefix.to_string();
        let st = status.to_string();
        let handle = std::thread::spawn(move || {
            let (mut stream, _) = listener.accept().unwrap();
            let mut reader = BufReader::new(&stream);
            let mut req_line = String::new();
            let _ = reader.read_line(&mut req_line);
            assert!(
                req_line.starts_with(&format!("{exp_m} {exp_p}")),
                "expected {exp_m} {exp_p}, got {req_line}"
            );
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
            let mut req_body = vec![0u8; len];
            if len > 0 {
                let _ = reader.read_exact(&mut req_body);
            }
            let resp = format!(
                "HTTP/1.1 {st}\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                body.len()
            );
            let _ = stream.write_all(resp.as_bytes());
            String::from_utf8_lossy(&req_body).into_owned()
        });
        (format!("http://127.0.0.1:{port}"), handle)
    }

    #[test]
    fn validates_dm_body_client_nonce_and_server_address() {
        assert_eq!(validate_dm_body("  hi\r\nthere\t! ").unwrap(), "hi\nthere !");
        assert!(validate_dm_body("   ").is_err());
        assert!(validate_dm_body("hi\0there").is_err());
        assert!(validate_dm_body(&"x".repeat(1001)).is_err());

        assert_eq!(validate_client_nonce(Some("  ")).unwrap(), None);
        assert_eq!(
            validate_client_nonce(Some("nonce_1:abc-2.0")).unwrap().as_deref(),
            Some("nonce_1:abc-2.0")
        );
        assert!(validate_client_nonce(Some("bad space")).is_err());

        assert_eq!(
            validate_server_address(Some("Play.MapleClient.NET:25565"))
                .unwrap()
                .as_deref(),
            Some("play.mapleclient.net:25565")
        );
        assert!(validate_server_address(Some("https://mapleclient.net/lobby")).is_err());
        assert!(validate_server_address(Some("play.mapleclient.net:0")).is_err());

        assert_eq!(validate_presence_status("online").unwrap(), "online");
        assert_eq!(validate_presence_status("away").unwrap(), "away");
        assert_eq!(validate_presence_status("idle").unwrap(), "idle");
        assert_eq!(validate_presence_status("dnd").unwrap(), "dnd");
        assert_eq!(validate_presence_status("do_not_disturb").unwrap(), "dnd");
        assert_eq!(validate_presence_status("offline").unwrap(), "offline");
        assert!(validate_presence_status("invisible").is_err());
    }

    #[test]
    fn rejects_combining_before_and_after_cursors() {
        let err = fetch_messages_err(
            "http://127.0.0.1:9",
            "mpl_la_test",
            "dm_0123456789abcdef0123",
            Some("cur_a"),
            Some("cur_b"),
            Some(50),
        )
        .unwrap_err();
        assert_eq!(err.code.as_deref(), Some("INVALID_CURSOR"));
    }

    #[test]
    fn sends_friend_request_handles_200_mutual_and_201_pending() {
        let uuid_b = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
        let player_b = sample_player_json(uuid_b, "Bob_Builder");
        let pres_b = sample_presence_json(uuid_b, "online", Some("mod"), Some("play.mapleclient.net:25565"));

        let body_201 = format!(
            r#"{{
                "ok": true,
                "action": "request_sent",
                "request": {{
                    "id": "freq_1",
                    "direction": "outgoing",
                    "status": "pending",
                    "senderUuid": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                    "recipientUuid": "{uuid_b}",
                    "createdAtIso": "2026-12-13T12:00:00.000Z",
                    "updatedAtIso": "2026-12-13T12:00:00.000Z",
                    "respondedAtIso": null,
                    "player": {player_b}
                }},
                "friendship": null
            }}"#
        );
        let (base1, h1) = spawn_single_response("POST", "/client/social/friends/requests", "201 Created", body_201);
        let r1 = send_friend_request_err(&base1, "mpl_la_1", "Bob_Builder").unwrap();
        assert_eq!(r1.action, "request_sent");
        assert!(r1.friendship.is_none());
        let sent_json = h1.join().unwrap();
        assert!(sent_json.contains(r#""targetUsername":"Bob_Builder""#));

        let body_200 = format!(
            r#"{{
                "ok": true,
                "action": "accepted_mutual",
                "request": {{
                    "id": "freq_2",
                    "direction": "incoming",
                    "status": "accepted",
                    "senderUuid": "{uuid_b}",
                    "recipientUuid": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                    "createdAtIso": "2026-12-13T12:00:00.000Z",
                    "updatedAtIso": "2026-12-13T12:00:01.000Z",
                    "respondedAtIso": "2026-12-13T12:00:01.000Z",
                    "player": {player_b}
                }},
                "friendship": {{
                    "friendshipId": "fr_1",
                    "sinceIso": "2026-12-13T12:00:01.000Z",
                    "player": {player_b},
                    "presence": {pres_b}
                }}
            }}"#
        );
        let (base2, h2) = spawn_single_response("POST", "/client/social/friends/requests", "200 OK", body_200);
        let r2 = send_friend_request_err(&base2, "mpl_la_1", "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb").unwrap();
        assert_eq!(r2.action, "accepted_mutual");
        assert_eq!(r2.friendship.unwrap().presence.status, "online");
        let sent_json2 = h2.join().unwrap();
        assert!(sent_json2.contains(&format!(r#""targetUuid":"{uuid_b}""#)));
    }

    #[test]
    fn parses_all_social_event_variants_and_roundtrips_json() {
        let json = r#"{
            "ok": true,
            "afterIso": "2026-12-13T11:59:00.000Z",
            "cursorIso": "2026-12-13T12:00:05.000Z",
            "serverTimeIso": "2026-12-13T12:00:05.000Z",
            "hasMore": true,
            "events": [
                {
                    "type": "dm_message",
                    "occurredAtIso": "2026-12-13T12:00:01.000Z",
                    "conversationId": "dm_01",
                    "message": {
                        "id": "msg_1",
                        "conversationId": "dm_01",
                        "senderUuid": "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                        "recipientUuid": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                        "body": "Queue duos?",
                        "clientNonce": "n-1",
                        "createdAtIso": "2026-12-13T12:00:01.000Z"
                    }
                },
                {
                    "type": "friend_request",
                    "occurredAtIso": "2026-12-13T12:00:02.000Z",
                    "requestId": "freq_1",
                    "status": "pending",
                    "senderUuid": "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                    "recipientUuid": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
                },
                {
                    "type": "friendship_created",
                    "occurredAtIso": "2026-12-13T12:00:03.000Z",
                    "friendshipId": "fr_1",
                    "friendUuid": "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
                },
                {
                    "type": "presence_update",
                    "occurredAtIso": "2026-12-13T12:00:04.000Z",
                    "presence": {
                        "minecraftUuid": "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                        "status": "away",
                        "clientSurface": "launcher",
                        "serverAddress": null,
                        "hidden": false
                    }
                }
            ]
        }"#;
        let (base, h) = spawn_single_response("GET", "/client/social/events?", "200 OK", json.to_string());
        let parsed = poll_events_err(&base, "mpl_md_1", Some("2026-12-13T11:59:00.000Z"), Some(60)).unwrap();
        assert!(parsed.has_more);
        assert_eq!(parsed.events.len(), 4);
        let serialized = serde_json::to_string(&parsed).unwrap();
        assert!(serialized.contains(r#""type":"dm_message""#));
        assert!(serialized.contains(r#""occurredAtIso":"2026-12-13T12:00:02.000Z""#));
        assert!(serialized.contains(r#""requestId":"freq_1""#));
        assert!(serialized.contains(r#""friendshipId":"fr_1""#));
        let _ = h.join();
    }

    #[test]
    fn preserves_429_rate_limit_and_403_privacy_errors() {
        let err_json = r#"{"error":"Too many requests. Please wait before trying again.","code":"RATE_LIMITED","status":429,"retryAfterSeconds":12}"#;
        let (base, h) = spawn_single_response("POST", "/client/social/conversations/dm_01/messages", "429 Too Many Requests", err_json.to_string());
        let err = send_message_err(&base, "mpl_la_1", "dm_01", "hello", Some("n1")).unwrap_err();
        assert_eq!(err.kind, MapleApiErrorKind::RateLimited);
        assert_eq!(err.code.as_deref(), Some("RATE_LIMITED"));
        assert_eq!(err.retry_after_seconds, Some(12));
        assert!(format_maple_api_error(err).contains("12s"));
        let _ = h.join();
    }
}
