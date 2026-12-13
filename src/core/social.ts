import type {
  DmConversation,
  DmMessage,
  PresenceStatus,
  SocialErrorEnvelope,
  SocialEvent,
  SocialFriendEntry,
  SocialPlayerCard,
} from "../api/types";
import {
  resolveEquippedBadge,
  resolveMapleRankIdentity,
  type MapleEquippedBadge,
  type MapleRankIdentity,
} from "./maplePlatform";

export const MAX_DM_BODY_LENGTH = 1000;
export const CLIENT_NONCE_PATTERN = /^[A-Za-z0-9._:-]{1,80}$/;
export const SERVER_ADDRESS_PATTERN = /^([a-z0-9-]+(?:\.[a-z0-9-]+)*)(?::(\d{1,5}))?$/;

export interface ParsedSocialError {
  message: string;
  code: string | null;
  status: number | null;
  retryAfterSeconds: number | null;
}

export class SocialApiError extends Error {
  readonly code: string | null;
  readonly status: number | null;
  readonly retryAfterSeconds: number | null;

  constructor(parsed: ParsedSocialError) {
    super(parsed.message);
    this.name = "SocialApiError";
    this.code = parsed.code;
    this.status = parsed.status;
    this.retryAfterSeconds = parsed.retryAfterSeconds;
  }
}

export function parseSocialError(err: unknown): ParsedSocialError {
  if (err instanceof SocialApiError) {
    return {
      message: err.message || "Something went wrong.",
      code: err.code,
      status: err.status,
      retryAfterSeconds: err.retryAfterSeconds,
    };
  }

  if (typeof err === "string") {
    const trimmed = err.trim();
    const prefix = "MAPLE_SOCIAL_ERR:";
    if (trimmed.startsWith(prefix)) {
      try {
        const parsed = JSON.parse(trimmed.slice(prefix.length)) as Partial<SocialErrorEnvelope>;
        return {
          message:
            typeof parsed.error === "string" && parsed.error.trim()
              ? parsed.error.trim()
              : "Social request failed.",
          code: typeof parsed.code === "string" ? parsed.code : null,
          status: typeof parsed.status === "number" ? parsed.status : null,
          retryAfterSeconds:
            typeof parsed.retryAfterSeconds === "number" ? parsed.retryAfterSeconds : null,
        };
      } catch {
        return { message: trimmed, code: null, status: null, retryAfterSeconds: null };
      }
    }
    return {
      message: trimmed || "Something went wrong.",
      code: null,
      status: null,
      retryAfterSeconds: null,
    };
  }

  if (err && typeof err === "object") {
    const rec = err as Record<string, unknown>;
    if (typeof rec.error === "string" && rec.error.trim()) {
      return {
        message: rec.error.trim(),
        code: typeof rec.code === "string" ? rec.code : null,
        status: typeof rec.status === "number" ? rec.status : null,
        retryAfterSeconds:
          typeof rec.retryAfterSeconds === "number" ? rec.retryAfterSeconds : null,
      };
    }
    if (typeof rec.message === "string" && rec.message.trim()) {
      return parseSocialError(rec.message);
    }
  }

  return {
    message: "Something went wrong.",
    code: null,
    status: null,
    retryAfterSeconds: null,
  };
}

export function normalizeUuidHex(raw: string | null | undefined): string {
  if (!raw) return "";
  return raw.replace(/-/g, "").trim().toLowerCase();
}

export function isValidUuidHex(raw: string | null | undefined): boolean {
  return /^[0-9a-f]{32}$/.test(normalizeUuidHex(raw));
}

export function validateServerAddressInput(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const cleaned = raw.trim().toLowerCase().replace(/\.+$/, "");
  if (!cleaned || cleaned.length > 120) return null;
  const match = SERVER_ADDRESS_PATTERN.exec(cleaned);
  if (!match) return null;
  if (match[2] !== undefined) {
    const port = Number(match[2]);
    if (!Number.isInteger(port) || port < 1 || port > 65535) return null;
  }
  return cleaned;
}

export function validateDmBody(
  raw: string,
): { ok: true; body: string } | { ok: false; error: string } {
  if (raw.includes("\0")) {
    return { ok: false, error: "Message contains unsupported characters." };
  }
  const normalized = raw
    .replace(/\r\n?/g, "\n")
    .replace(/\t/g, " ")
    // Strip remaining ASCII control chars other than newline
    .replace(/[\x00-\x09\x0B-\x1F\x7F]/g, "")
    .trim();

  if (normalized.length === 0) {
    return { ok: false, error: "Enter a message before sending." };
  }
  if (normalized.length > MAX_DM_BODY_LENGTH) {
    return {
      ok: false,
      error: `Messages must be ${MAX_DM_BODY_LENGTH} characters or fewer.`,
    };
  }
  return { ok: true, body: normalized };
}

export function validateClientNonce(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const trimmed = raw.trim();
  if (!trimmed || !CLIENT_NONCE_PATTERN.test(trimmed)) return null;
  return trimmed;
}

export function generateClientNonce(prefix = "dm"): string {
  const safePrefix = prefix.replace(/[^A-Za-z0-9._:-]/g, "").slice(0, 16) || "dm";
  const ts = Date.now().toString(36);
  const rand =
    typeof crypto !== "undefined" && typeof crypto.randomUUID === "function"
      ? crypto.randomUUID().replace(/-/g, "").slice(0, 16)
      : `${Math.random().toString(36).slice(2, 10)}${Math.random().toString(36).slice(2, 10)}`;
  return `${safePrefix}-${ts}-${rand}`.slice(0, 80);
}

export function summarizePresence(
  status: PresenceStatus | string | null | undefined,
  serverAddress: string | null | undefined,
  hidden?: boolean,
): string {
  if (hidden || status === "offline" || !status) return "Offline";
  const srv = validateServerAddressInput(serverAddress);
  if (status === "away") {
    return srv ? `Away · ${srv}` : "Away";
  }
  return srv ? `Playing on ${srv}` : "Online";
}

function compareMessagesAsc(a: DmMessage, b: DmMessage): number {
  const ta = Date.parse(a.createdAtIso);
  const tb = Date.parse(b.createdAtIso);
  if (Number.isFinite(ta) && Number.isFinite(tb) && ta !== tb) {
    return ta - tb;
  }
  if (a.createdAtIso !== b.createdAtIso) {
    return a.createdAtIso < b.createdAtIso ? -1 : 1;
  }
  return a.id < b.id ? -1 : a.id > b.id ? 1 : 0;
}

export function mergeDmMessages(
  existing: readonly DmMessage[],
  incoming: readonly DmMessage[],
): DmMessage[] {
  const byId = new Map<string, DmMessage>();
  const byNonce = new Map<string, string>();

  const insert = (msg: DmMessage) => {
    const nonce = validateClientNonce(msg.clientNonce);
    if (nonce) {
      const priorId = byNonce.get(nonce);
      if (priorId && priorId !== msg.id) {
        if (!msg.id.startsWith("optimistic-")) {
          byId.delete(priorId);
          byNonce.set(nonce, msg.id);
        } else {
          // Real server copy already stored for this clientNonce.
          return;
        }
      } else {
        byNonce.set(nonce, msg.id);
      }
    }
    const existingItem = byId.get(msg.id);
    if (!existingItem || !msg.id.startsWith("optimistic-")) {
      byId.set(msg.id, msg);
    }
  };

  for (const m of existing) insert(m);
  for (const m of incoming) insert(m);

  return Array.from(byId.values()).sort(compareMessagesAsc);
}

function conversationActivityKey(conv: DmConversation): string {
  return conv.lastMessageAtIso || conv.updatedAtIso || conv.createdAtIso || "";
}

export function sortConversations(list: readonly DmConversation[]): DmConversation[] {
  return [...list].sort((a, b) => {
    const ka = conversationActivityKey(a);
    const kb = conversationActivityKey(b);
    const ta = Date.parse(ka);
    const tb = Date.parse(kb);
    if (Number.isFinite(ta) && Number.isFinite(tb) && ta !== tb) {
      return tb - ta;
    }
    if (ka !== kb) return ka > kb ? -1 : 1;
    return b.id < a.id ? -1 : b.id > a.id ? 1 : 0;
  });
}

export function countUnreadMessages(conversations: readonly DmConversation[]): number {
  let total = 0;
  for (const conv of conversations) {
    if (Number.isFinite(conv.unreadCount) && conv.unreadCount > 0) {
      total += conv.unreadCount;
    }
  }
  return total;
}

export function countSocialNotifications(
  unreadMessages: number,
  incomingRequests: number,
): { unreadMessages: number; incomingRequests: number; total: number } {
  const unread = Number.isFinite(unreadMessages) && unreadMessages > 0 ? Math.floor(unreadMessages) : 0;
  const requests = Number.isFinite(incomingRequests) && incomingRequests > 0 ? Math.floor(incomingRequests) : 0;
  return {
    unreadMessages: unread,
    incomingRequests: requests,
    total: unread + requests,
  };
}

function safeHttpsAssetUrl(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const trimmed = raw.trim();
  if (!trimmed) return null;
  try {
    const parsed = new URL(trimmed);
    if (parsed.protocol !== "https:" || parsed.username || parsed.password) return null;
    return parsed.toString();
  } catch {
    return null;
  }
}

function validCssHexColor(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const trimmed = raw.trim();
  return /^#[0-9a-fA-F]{6}$/.test(trimmed) ? trimmed : null;
}

export interface SocialPlayerPresentation {
  displayName: string;
  rank: MapleRankIdentity;
  badge: MapleEquippedBadge | null;
  primaryRoleLabel: string | null;
  primaryRoleColor: string | null;
}

export function resolveSocialPlayerPresentation(
  player: SocialPlayerCard | null | undefined,
  fallbackName = "Maple Player",
): SocialPlayerPresentation {
  const displayName = player?.username?.trim() || fallbackName;
  const roleKey = player?.primaryRole?.id?.trim() || player?.rank?.trim() || null;
  const equippedRaw = player?.equippedBadge
    ? { ...player.equippedBadge, equipped: true }
    : null;
  const miniSnap = {
    signedIn: true,
    role: roleKey,
    equippedBadgeId: player?.equippedBadgeId ?? equippedRaw?.id ?? null,
    badges: equippedRaw ? [equippedRaw] : [],
    badgeDetails: equippedRaw ? [equippedRaw] : [],
    entitlement: {
      maplePlus: Boolean(player?.maplePlusActive),
      tier: player?.maplePlusActive ? "maple_plus" : "free",
      expiresAt: null,
      badge: player?.maplePlusActive ? "maple_plus" : "none",
    },
  };

  const baseRank = resolveMapleRankIdentity(miniSnap);
  const customIconUrl =
    safeHttpsAssetUrl(player?.mapleIcon?.iconAssetUrl) ??
    safeHttpsAssetUrl(player?.primaryRole?.iconAssetUrl);
  const customIconColor = validCssHexColor(player?.mapleIcon?.colorHex);
  const roleColor = validCssHexColor(player?.primaryRole?.iconColorHex);
  const roleLabel = player?.primaryRole?.name?.trim() || null;
  const iconLabel = player?.mapleIcon?.roleName?.trim() || null;

  const rank: MapleRankIdentity = {
    ...baseRank,
    iconSrc: customIconUrl ?? baseRank.iconSrc,
    label: iconLabel || roleLabel || baseRank.label,
    leafHex: customIconColor ?? roleColor ?? baseRank.leafHex,
    textColor: roleColor ?? customIconColor ?? baseRank.textColor,
  };

  const badge = resolveEquippedBadge(miniSnap);
  const primaryRoleLabel =
    roleLabel && (!badge || badge.label.toLowerCase() !== roleLabel.toLowerCase())
      ? roleLabel
      : null;

  return {
    displayName,
    rank,
    badge,
    primaryRoleLabel,
    primaryRoleColor: roleColor ?? (rank.key !== "regular" ? rank.textColor : null),
  };
}

export interface SocialSnapshotState {
  friends: SocialFriendEntry[];
  conversations: DmConversation[];
  activeConversationId: string | null;
  messagesByConversation: Record<string, DmMessage[]>;
}

export function applySocialEvents(
  snap: SocialSnapshotState,
  events: readonly SocialEvent[],
  selfUuid: string | null | undefined,
): { next: SocialSnapshotState; needsStructuralRefresh: boolean } {
  const me = normalizeUuidHex(selfUuid);
  let friends = snap.friends;
  let conversations = snap.conversations;
  let messagesByConversation = snap.messagesByConversation;
  let friendsChanged = false;
  let convsChanged = false;
  let msgsChanged = false;
  let needsStructuralRefresh = false;

  for (const ev of events) {
    if (ev.type === "dm_message" && ev.message) {
      const msg = ev.message;
      const cid = ev.conversationId || msg.conversationId;
      if (!cid) continue;

      if (!msgsChanged) {
        messagesByConversation = { ...messagesByConversation };
        msgsChanged = true;
      }
      const prevMsgs = messagesByConversation[cid] ?? [];
      messagesByConversation[cid] = mergeDmMessages(prevMsgs, [msg]);

      const idx = conversations.findIndex((c) => c.id === cid);
      if (idx >= 0) {
        if (!convsChanged) {
          conversations = [...conversations];
          convsChanged = true;
        }
        const cur = conversations[idx]!;
        const fromSelf = me !== "" && normalizeUuidHex(msg.senderUuid) === me;
        const alreadyKnown = prevMsgs.some(
          (m) =>
            m.id === msg.id ||
            (Boolean(msg.clientNonce) && m.clientNonce === msg.clientNonce),
        );
        const shouldIncrementUnread =
          !fromSelf && !alreadyKnown && snap.activeConversationId !== cid;
        const previewText = msg.body.replace(/\s+/g, " ").trim();
        const preview =
          previewText.length > 120 ? `${previewText.slice(0, 117)}...` : previewText;

        conversations[idx] = {
          ...cur,
          lastMessageId: msg.id,
          lastMessagePreview: preview,
          lastMessageAtIso: msg.createdAtIso,
          updatedAtIso: msg.createdAtIso,
          unreadCount: shouldIncrementUnread ? cur.unreadCount + 1 : cur.unreadCount,
        };
      } else {
        needsStructuralRefresh = true;
      }
      continue;
    }

    if (ev.type === "presence_update" && ev.presence) {
      const targetUuid = normalizeUuidHex(ev.presence.minecraftUuid);
      if (!targetUuid) continue;
      const updatedPresence = { ...ev.presence, minecraftUuid: targetUuid };

      for (let i = 0; i < friends.length; i += 1) {
        if (normalizeUuidHex(friends[i]!.player.minecraftUuid) === targetUuid) {
          if (!friendsChanged) {
            friends = [...friends];
            friendsChanged = true;
          }
          friends[i] = { ...friends[i]!, presence: updatedPresence };
        }
      }

      for (let i = 0; i < conversations.length; i += 1) {
        if (normalizeUuidHex(conversations[i]!.peerUuid) === targetUuid) {
          if (!convsChanged) {
            conversations = [...conversations];
            convsChanged = true;
          }
          conversations[i] = { ...conversations[i]!, peerPresence: updatedPresence };
        }
      }
      continue;
    }

    if (ev.type === "friend_request" || ev.type === "friendship_created") {
      needsStructuralRefresh = true;
    }
  }

  return {
    next: {
      friends,
      conversations: convsChanged ? sortConversations(conversations) : conversations,
      activeConversationId: snap.activeConversationId,
      messagesByConversation,
    },
    needsStructuralRefresh,
  };
}
