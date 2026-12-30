import type {
  DmConversation,
  DmMessage,
  SocialBlockEntry,
  SocialEvent,
  SocialFriend,
  SocialFriendRequest,
  SocialPresence,
  SocialPresenceStatus,
} from "../api/types";

export const MAX_DM_BODY_CHARS = 1000;
export const MIN_REPORT_REASON_CHARS = 4;
export const MAX_REPORT_REASON_CHARS = 1000;
export const MAX_BLOCK_REASON_CHARS = 240;
export const FREE_FRIENDS_LIMIT = 100;
export const NEAR_FRIEND_LIMIT_THRESHOLD = 90;
const CLIENT_NONCE_RE = /^[A-Za-z0-9._:-]{1,80}$/;

export interface FriendsLimitMeta {
  count?: number | null;
  limit?: number | null;
  maxFriends?: number | null;
  remaining?: number | null;
  isUnlimited?: boolean | null;
  maplePlusActive?: boolean | null;
}

export interface FriendsLimitState {
  count: number;
  limit: number | null;
  remaining: number | null;
  isUnlimited: boolean;
  nearLimit: boolean;
  atLimit: boolean;
  fromBackend: boolean;
}

/**
 * Computes display metadata for the friends limit meter.
 * Important: UI uses this strictly for presentation/upgrade messaging;
 * backend remains authoritative and friend requests/accepts are never blocked locally.
 */
export function resolveFriendsLimitState(
  meta: FriendsLimitMeta | null | undefined,
  friendCount: number,
  entitlementMaplePlusHint = false,
): FriendsLimitState {
  const safeCount = Math.max(0, typeof meta?.count === "number" ? meta.count : friendCount);
  const backendLimit =
    typeof meta?.limit === "number" && meta.limit > 0
      ? meta.limit
      : typeof meta?.maxFriends === "number" && meta.maxFriends > 0
        ? meta.maxFriends
        : null;
  const fromBackend = Boolean(
    meta &&
      (meta.isUnlimited !== undefined && meta.isUnlimited !== null ||
        meta.maplePlusActive !== undefined && meta.maplePlusActive !== null ||
        backendLimit !== null ||
        typeof meta.remaining === "number"),
  );

  const isUnlimited =
    meta?.isUnlimited === true ||
    meta?.maplePlusActive === true ||
    (meta?.isUnlimited !== false && meta?.maplePlusActive !== false && backendLimit === null && entitlementMaplePlusHint);

  if (isUnlimited) {
    return {
      count: safeCount,
      limit: null,
      remaining: null,
      isUnlimited: true,
      nearLimit: false,
      atLimit: false,
      fromBackend,
    };
  }

  const resolvedLimit = backendLimit ?? FREE_FRIENDS_LIMIT;
  const remaining =
    typeof meta?.remaining === "number" && Number.isFinite(meta.remaining)
      ? Math.max(0, meta.remaining)
      : Math.max(0, resolvedLimit - safeCount);

  return {
    count: safeCount,
    limit: resolvedLimit,
    remaining,
    isUnlimited: false,
    nearLimit: safeCount >= Math.max(1, resolvedLimit - 10) && safeCount < resolvedLimit,
    atLimit: safeCount >= resolvedLimit,
    fromBackend,
  };
}

export function isFriendLimitError(messageOrCode: string | null | undefined): boolean {
  if (!messageOrCode) return false;
  const lower = messageOrCode.toLowerCase();
  return (
    lower.includes("friend_limit") ||
    lower.includes("friends_limit") ||
    lower.includes("friend limit") ||
    lower.includes("maximum number of friends") ||
    lower.includes("max friends")
  );
}

export type PresenceBucket = SocialPresenceStatus;

export interface PresenceDisplay {
  bucket: PresenceBucket;
  label: string;
  detail: string;
}

export function normalizePresenceBucket(presence: Pick<SocialPresence, "status" | "hidden"> | null | undefined): PresenceBucket {
  if (!presence || presence.hidden) return "offline";
  const status = presence.status.trim().toLowerCase();
  if (status === "online") return "online";
  if (status === "away") return "away";
  if (status === "idle") return "idle";
  if (status === "dnd" || status === "do_not_disturb") return "dnd";
  return "offline";
}

export function formatPresenceDisplay(presence: SocialPresence | null | undefined): PresenceDisplay {
  const bucket = normalizePresenceBucket(presence);
  if (!presence || presence.hidden || bucket === "offline") {
    return {
      bucket: "offline",
      label: "Offline",
      detail: presence?.lastSeenAtIso ? `Last seen ${formatRelativeTime(presence.lastSeenAtIso)}` : "Offline",
    };
  }

  const surface = presence.clientSurface?.trim().toLowerCase() ?? null;
  const server = presence.serverAddress?.trim() || null;

  if (bucket === "away") {
    const surfaceDetail =
      surface === "mod"
        ? server
          ? `Away, ${server}`
          : "Away in Menu"
        : surface === "web"
          ? "Away on Web"
          : "Away in Launcher";
    return {
      bucket: "away",
      label: "Away",
      detail: surfaceDetail,
    };
  }

  if (bucket === "idle") {
    const surfaceDetail =
      surface === "mod"
        ? server
          ? `Idle, ${server}`
          : "Idle in Menu"
        : surface === "web"
          ? "Idle on Web"
          : "Idle in Launcher";
    return {
      bucket: "idle",
      label: "Idle",
      detail: surfaceDetail,
    };
  }

  if (bucket === "dnd") {
    const surfaceDetail =
      surface === "mod"
        ? server
          ? `DND, ${server}`
          : "Do Not Disturb"
        : "Do Not Disturb";
    return {
      bucket: "dnd",
      label: "Do Not Disturb",
      detail: surfaceDetail,
    };
  }

  if (surface === "mod") {
    return {
      bucket: "online",
      label: "Online",
      detail: server ? `Playing on ${server}` : "In Menu",
    };
  }
  if (surface === "web") {
    return {
      bucket: "online",
      label: "Online",
      detail: "On Web",
    };
  }
  return {
    bucket: "online",
    label: "Online",
    detail: "In Launcher",
  };
}

/** What a friend is doing, for the line under the name. The words for it are in `friends.where`. */
export type Whereabouts =
  | { kind: "server"; server: string }
  | { kind: "minecraft" | "launcher" | "website" | "offline" }
  | { kind: "away" | "idle" | "dnd" }
  | { kind: "seen"; ago: string };

export function whereabouts(presence: SocialPresence | null | undefined): Whereabouts {
  const bucket = normalizePresenceBucket(presence);
  if (!presence || bucket === "offline") {
    return presence?.lastSeenAtIso && !presence.hidden ? { kind: "seen", ago: formatRelativeTime(presence.lastSeenAtIso) } : { kind: "offline" };
  }
  const surface = presence.clientSurface?.trim().toLowerCase();
  const server = presence.serverAddress?.trim();
  if (surface === "mod" && server) return { kind: "server", server };
  if (bucket !== "online") return { kind: bucket };
  return { kind: surface === "mod" ? "minecraft" : surface === "web" ? "website" : "launcher" };
}

const BUCKET_ORDER: Record<PresenceBucket, number> = {
  online: 0,
  away: 1,
  idle: 2,
  dnd: 3,
  offline: 4,
};

export function sortFriends(friends: readonly SocialFriend[]): SocialFriend[] {
  return [...friends].sort((a, b) => {
    const bucketDiff =
      BUCKET_ORDER[normalizePresenceBucket(a.presence)] -
      BUCKET_ORDER[normalizePresenceBucket(b.presence)];
    if (bucketDiff !== 0) return bucketDiff;
    return a.player.username.localeCompare(b.player.username, undefined, { sensitivity: "base" });
  });
}

export interface GroupedFriends {
  online: SocialFriend[];
  away: SocialFriend[];
  idle: SocialFriend[];
  dnd: SocialFriend[];
  offline: SocialFriend[];
}

export function groupFriends(friends: readonly SocialFriend[], filterQuery = ""): GroupedFriends {
  const q = filterQuery.trim().toLowerCase();
  const sorted = sortFriends(friends).filter((friend) => {
    if (!q) return true;
    const badge = friend.player.equippedBadge?.label ?? friend.player.equippedBadge?.name ?? "";
    return (
      friend.player.username.toLowerCase().includes(q) ||
      friend.player.primaryRole.name.toLowerCase().includes(q) ||
      badge.toLowerCase().includes(q) ||
      (friend.presence.serverAddress ?? "").toLowerCase().includes(q)
    );
  });

  const grouped: GroupedFriends = { online: [], away: [], idle: [], dnd: [], offline: [] };
  for (const friend of sorted) {
    grouped[normalizePresenceBucket(friend.presence)].push(friend);
  }
  return grouped;
}

export function sortConversations(conversations: readonly DmConversation[]): DmConversation[] {
  return [...conversations].sort((a, b) => {
    const aTime = Date.parse(a.lastMessageAtIso || a.updatedAtIso || a.createdAtIso) || 0;
    const bTime = Date.parse(b.lastMessageAtIso || b.updatedAtIso || b.createdAtIso) || 0;
    if (aTime !== bTime) return bTime - aTime;
    return a.peer.username.localeCompare(b.peer.username, undefined, { sensitivity: "base" });
  });
}

export function mergeDmMessages(existing: readonly DmMessage[], incoming: readonly DmMessage[]): DmMessage[] {
  const byId = new Map<string, DmMessage>();
  for (const msg of existing) {
    byId.set(msg.id, msg);
  }
  for (const msg of incoming) {
    byId.set(msg.id, msg);
  }
  return Array.from(byId.values()).sort((a, b) => {
    const timeDiff = Date.parse(a.createdAtIso) - Date.parse(b.createdAtIso);
    if (Number.isFinite(timeDiff) && timeDiff !== 0) return timeDiff;
    return a.id.localeCompare(b.id);
  });
}

export function validateDmBody(raw: string): { ok: true; body: string } | { ok: false; error: string } {
  const trimmed = raw.trim();
  if (!trimmed) {
    return { ok: false, error: "Enter a message before sending." };
  }
  const len = Array.from(trimmed).length;
  if (len > MAX_DM_BODY_CHARS) {
    return { ok: false, error: `Message cannot exceed ${MAX_DM_BODY_CHARS} characters.` };
  }
  return { ok: true, body: trimmed };
}

export function validateReportReason(raw: string): { ok: true; reason: string } | { ok: false; error: string } {
  const trimmed = raw.trim();
  const len = Array.from(trimmed).length;
  if (len < MIN_REPORT_REASON_CHARS) {
    return { ok: false, error: `Please include at least ${MIN_REPORT_REASON_CHARS} characters explaining the issue.` };
  }
  if (len > MAX_REPORT_REASON_CHARS) {
    return { ok: false, error: `Report reason cannot exceed ${MAX_REPORT_REASON_CHARS} characters.` };
  }
  return { ok: true, reason: trimmed };
}

export function isValidClientNonce(nonce: string): boolean {
  return CLIENT_NONCE_RE.test(nonce);
}

export function createClientNonce(): string {
  const rand =
    typeof crypto !== "undefined" && typeof crypto.randomUUID === "function"
      ? crypto.randomUUID()
      : `${Math.random().toString(36).slice(2, 10)}-${Math.random().toString(36).slice(2, 10)}`;
  const candidate = `ln-${Date.now().toString(36)}-${rand}`.slice(0, 64);
  return CLIENT_NONCE_RE.test(candidate) ? candidate : `ln-${Date.now()}`;
}

export function totalUnreadMessages(conversations: readonly DmConversation[]): number {
  return conversations.reduce((sum, conv) => sum + Math.max(0, conv.unreadCount || 0), 0);
}

export function totalSocialAttentionCount(
  conversations: readonly DmConversation[],
  incomingRequests: readonly SocialFriendRequest[],
): number {
  return totalUnreadMessages(conversations) + incomingRequests.filter((req) => req.status === "pending").length;
}

export interface SocialStateSnapshot {
  friends: SocialFriend[];
  incomingRequests: SocialFriendRequest[];
  outgoingRequests: SocialFriendRequest[];
  blocks: SocialBlockEntry[];
  conversations: DmConversation[];
  messagesByConversation: Record<string, DmMessage[]>;
}

export interface ApplySocialEventsResult {
  next: SocialStateSnapshot;
  needsFriendsReload: boolean;
  needsRequestsReload: boolean;
  missingConversationIds: string[];
  newIncomingMessages: DmMessage[];
  newIncomingRequests: Array<{ requestId: string; senderUuid: string }>;
}

export function applySocialEvents(
  current: SocialStateSnapshot,
  events: readonly SocialEvent[],
  options: {
    selfUuid: string | null;
    activeConversationId: string | null;
  },
): ApplySocialEventsResult {
  let friends = current.friends;
  let conversations = current.conversations;
  const messagesByConversation = { ...current.messagesByConversation };
  let needsFriendsReload = false;
  let needsRequestsReload = false;
  const missingConversationSet = new Set<string>();
  const newIncomingMessages: DmMessage[] = [];
  const newIncomingRequests: Array<{ requestId: string; senderUuid: string }> = [];

  for (const event of events) {
    if (event.type === "presence_update") {
      const nextPresence = event.presence;
      friends = friends.map((friend) =>
        friend.player.minecraftUuid === nextPresence.minecraftUuid
          ? { ...friend, presence: nextPresence }
          : friend,
      );
      conversations = conversations.map((conv) =>
        conv.peerUuid === nextPresence.minecraftUuid
          ? { ...conv, peerPresence: nextPresence }
          : conv,
      );
      continue;
    }

    if (event.type === "friend_request") {
      needsRequestsReload = true;
      if (event.status === "accepted") {
        needsFriendsReload = true;
      }
      if (
        event.status === "pending" &&
        options.selfUuid &&
        event.recipientUuid === options.selfUuid &&
        !current.incomingRequests.some((r) => r.id === event.requestId)
      ) {
        newIncomingRequests.push({ requestId: event.requestId, senderUuid: event.senderUuid });
      }
      continue;
    }

    if (event.type === "friendship_created") {
      needsFriendsReload = true;
      needsRequestsReload = true;
      continue;
    }

    if (event.type === "dm_message") {
      const { conversationId, message } = event;
      const existingMsgs = messagesByConversation[conversationId] ?? [];
      const alreadyPresent = existingMsgs.some((m) => m.id === message.id);
      if (!alreadyPresent) {
        messagesByConversation[conversationId] = mergeDmMessages(existingMsgs, [message]);
      }

      const isSelfSender = Boolean(options.selfUuid && message.senderUuid === options.selfUuid);
      const isFocusedConversation = options.activeConversationId === conversationId;
      const convIndex = conversations.findIndex((c) => c.id === conversationId);
      if (convIndex >= 0) {
        const prev = conversations[convIndex]!;
        const incrementUnread = !alreadyPresent && !isSelfSender && !isFocusedConversation;
        const updated: DmConversation = {
          ...prev,
          lastMessageId: message.id,
          lastMessagePreview: message.body.slice(0, 140),
          lastMessageAtIso: message.createdAtIso,
          updatedAtIso: message.createdAtIso,
          unreadCount: isFocusedConversation ? 0 : prev.unreadCount + (incrementUnread ? 1 : 0),
        };
        conversations = sortConversations([
          ...conversations.slice(0, convIndex),
          updated,
          ...conversations.slice(convIndex + 1),
        ]);
      } else {
        missingConversationSet.add(conversationId);
      }

      if (!alreadyPresent && !isSelfSender && !isFocusedConversation) {
        newIncomingMessages.push(message);
      }
    }
  }

  return {
    next: {
      ...current,
      friends,
      conversations,
      messagesByConversation,
    },
    needsFriendsReload,
    needsRequestsReload,
    missingConversationIds: Array.from(missingConversationSet),
    newIncomingMessages,
    newIncomingRequests,
  };
}

export function formatRelativeTime(iso: string | null | undefined, nowMs = Date.now()): string {
  if (!iso) return "";
  const parsed = Date.parse(iso);
  if (!Number.isFinite(parsed)) return "";
  const diffSec = Math.max(0, Math.floor((nowMs - parsed) / 1000));
  if (diffSec < 45) return "just now";
  const diffMin = Math.floor(diffSec / 60);
  if (diffMin < 60) return `${diffMin}m ago`;
  const diffHours = Math.floor(diffMin / 60);
  if (diffHours < 24) return `${diffHours}h ago`;
  const diffDays = Math.floor(diffHours / 24);
  if (diffDays < 7) return `${diffDays}d ago`;
  return new Date(parsed).toLocaleDateString(undefined, { month: "short", day: "numeric" });
}

export function formatMessageTimestamp(iso: string): string {
  const parsed = Date.parse(iso);
  if (!Number.isFinite(parsed)) return "";
  return new Date(parsed).toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit" });
}
