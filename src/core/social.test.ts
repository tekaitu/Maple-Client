import test from "node:test";
import assert from "node:assert/strict";
import {
  applySocialEvents,
  countSocialNotifications,
  countUnreadMessages,
  generateClientNonce,
  isValidUuidHex,
  mergeDmMessages,
  normalizeUuidHex,
  parseSocialError,
  resolveSocialPlayerPresentation,
  SocialApiError,
  sortConversations,
  summarizePresence,
  validateClientNonce,
  validateDmBody,
  validateServerAddressInput,
} from "./social";
import type { DmConversation, DmMessage, SocialFriendEntry } from "../api/types";

const SELF_UUID = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
const BOB_UUID = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";

test("UUID normalization and validation", () => {
  assert.equal(normalizeUuidHex("  AAAAAAAA-AAAA-aaaa-aaaa-aaaaaaaaaaaa  "), SELF_UUID);
  assert.equal(isValidUuidHex("11111111-1111-1111-1111-111111111111"), true);
  assert.equal(isValidUuidHex("not-a-uuid"), false);
});

test("serverAddress validation accepts host[:port] and rejects URLs/bad ports", () => {
  assert.equal(validateServerAddressInput("  Play.MapleClient.net. "), "play.mapleclient.net");
  assert.equal(validateServerAddressInput("mc.example.org:25565"), "mc.example.org:25565");
  assert.equal(validateServerAddressInput("https://play.mapleclient.net"), null);
  assert.equal(validateServerAddressInput("play.mapleclient.net/join"), null);
  assert.equal(validateServerAddressInput("play.mapleclient.net:0"), null);
  assert.equal(validateServerAddressInput("play.mapleclient.net:70000"), null);
  assert.equal(validateServerAddressInput("a".repeat(121)), null);
});

test("DM body and clientNonce validation match API contract", () => {
  assert.deepEqual(validateDmBody("  Hello\tMaple\r\nFriend!  "), {
    ok: true,
    body: "Hello Maple\nFriend!",
  });
  assert.equal(validateDmBody("bad\0msg").ok, false);
  assert.equal(validateDmBody("   \n\t  ").ok, false);
  assert.equal(validateDmBody("x".repeat(1001)).ok, false);

  const nonce = generateClientNonce("dm");
  assert.ok(validateClientNonce(nonce));
  assert.equal(validateClientNonce("bad nonce!"), null);
  assert.equal(validateClientNonce("a".repeat(81)), null);
});

test("parseSocialError extracts MAPLE_SOCIAL_ERR metadata including retryAfterSeconds", () => {
  const err = parseSocialError(
    'MAPLE_SOCIAL_ERR:{"error":"Slow down","code":"RATE_LIMITED","status":429,"retryAfterSeconds":12}',
  );
  assert.equal(err.message, "Slow down");
  assert.equal(err.code, "RATE_LIMITED");
  assert.equal(err.status, 429);
  assert.equal(err.retryAfterSeconds, 12);

  const wrapped = new SocialApiError(err);
  assert.equal(parseSocialError(wrapped).retryAfterSeconds, 12);
});

test("summarizePresence formats hidden, offline, away, and in-game server states", () => {
  assert.equal(summarizePresence("online", "play.mapleclient.net", true), "Offline");
  assert.equal(summarizePresence("offline", "play.mapleclient.net", false), "Offline");
  assert.equal(summarizePresence("away", null, false), "Away");
  assert.equal(summarizePresence("away", "hub.mapleclient.net:25566", false), "Away · hub.mapleclient.net:25566");
  assert.equal(summarizePresence("online", "play.mapleclient.net", false), "Playing on play.mapleclient.net");
});

test("mergeDmMessages deduplicates optimistic messages by clientNonce and sorts chronologically", () => {
  const optimistic: DmMessage = {
    id: "optimistic-dm-1",
    conversationId: "dm_1",
    senderUuid: SELF_UUID,
    recipientUuid: BOB_UUID,
    body: "Hello",
    clientNonce: "nonce-1",
    createdAtIso: "2026-12-13T12:00:02.000Z",
    editedAtIso: null,
    deletedAtIso: null,
  };
  const confirmed: DmMessage = {
    id: "msg_002",
    conversationId: "dm_1",
    senderUuid: SELF_UUID,
    recipientUuid: BOB_UUID,
    body: "Hello",
    clientNonce: "nonce-1",
    createdAtIso: "2026-12-13T12:00:01.500Z",
    editedAtIso: null,
    deletedAtIso: null,
  };
  const older: DmMessage = {
    id: "msg_001",
    conversationId: "dm_1",
    senderUuid: BOB_UUID,
    recipientUuid: SELF_UUID,
    body: "First",
    clientNonce: null,
    createdAtIso: "2026-12-13T11:59:00.000Z",
    editedAtIso: null,
    deletedAtIso: null,
  };

  const merged = mergeDmMessages([optimistic], [confirmed, older]);
  assert.deepEqual(
    merged.map((m) => m.id),
    ["msg_001", "msg_002"],
  );
});

test("applySocialEvents applies DM messages, updates presence, sorts conversations, and flags structural refresh", () => {
  const friend: SocialFriendEntry = {
    friendshipId: "fr_1",
    sinceIso: "2026-12-10T00:00:00.000Z",
    player: {
      minecraftUuid: BOB_UUID,
      username: "MapleBob",
      skinUrl: null,
      skinVariant: "classic",
      mapleVerified: true,
      rank: "player",
      primaryRole: null,
      mapleIcon: null,
      maplePlusActive: false,
      equippedBadgeId: null,
      equippedBadge: null,
    },
    presence: {
      minecraftUuid: BOB_UUID,
      status: "offline",
      clientSurface: null,
      serverAddress: null,
      lastSeenAtIso: null,
      expiresAtIso: null,
      hidden: false,
    },
  };
  const conv: DmConversation = {
    id: "dm_1",
    peerUuid: BOB_UUID,
    peer: friend.player,
    peerPresence: friend.presence,
    lastMessageId: null,
    lastMessagePreview: null,
    lastMessageAtIso: null,
    unreadCount: 0,
    lastReadMessageId: null,
    lastReadAtIso: null,
    canSendDirectMessage: true,
    dmDisabledReason: null,
    createdAtIso: "2026-12-10T00:00:00.000Z",
    updatedAtIso: "2026-12-10T00:00:00.000Z",
  };

  const { next, needsStructuralRefresh } = applySocialEvents(
    {
      friends: [friend],
      conversations: [conv],
      activeConversationId: null,
      messagesByConversation: {},
    },
    [
      {
        type: "presence_update",
        occurredAtIso: "2026-12-13T12:00:01.000Z",
        presence: {
          minecraftUuid: BOB_UUID,
          status: "online",
          clientSurface: "mod",
          serverAddress: "play.mapleclient.net",
          lastSeenAtIso: "2026-12-13T12:00:01.000Z",
          expiresAtIso: "2026-12-13T12:02:01.000Z",
          hidden: false,
        },
      },
      {
        type: "dm_message",
        occurredAtIso: "2026-12-13T12:00:02.000Z",
        conversationId: "dm_1",
        message: {
          id: "msg_1",
          conversationId: "dm_1",
          senderUuid: BOB_UUID,
          recipientUuid: SELF_UUID,
          body: "Queue duos?",
          clientNonce: null,
          createdAtIso: "2026-12-13T12:00:02.000Z",
          editedAtIso: null,
          deletedAtIso: null,
        },
      },
      {
        type: "friendship_created",
        occurredAtIso: "2026-12-13T12:00:03.000Z",
        friendshipId: "fr_2",
        friendUuid: "cccccccccccccccccccccccccccccccc",
      },
    ],
    SELF_UUID,
  );

  assert.equal(needsStructuralRefresh, true);
  assert.equal(next.friends[0]?.presence.serverAddress, "play.mapleclient.net");
  assert.equal(next.conversations[0]?.peerPresence?.status, "online");
  assert.equal(countUnreadMessages(next.conversations), 1);
  assert.equal(next.messagesByConversation["dm_1"]?.length, 1);

  const olderConv: DmConversation = { ...conv, id: "dm_older", lastMessageAtIso: "2026-12-13T10:00:00.000Z" };
  const sorted = sortConversations([olderConv, next.conversations[0]!]);
  assert.equal(sorted[0]?.id, "dm_1");
});

test("resolveSocialPlayerPresentation honors backend mapleIcon, primaryRole, and equippedBadge safely", () => {
  const pres = resolveSocialPlayerPresentation({
    minecraftUuid: BOB_UUID,
    username: "MapleBob",
    skinUrl: null,
    skinVariant: "classic",
    mapleVerified: true,
    rank: "developer",
    primaryRole: { id: "developer", name: "Core Engineer", iconColorHex: "#3B82F6" },
    mapleIcon: {
      permanent: true,
      roleName: "Developer Leaf",
      colorHex: "#2563EB",
      iconAssetUrl: "https://mapleclient.net/icons/dev.png",
    },
    maplePlusActive: true,
    equippedBadgeId: "founder",
    equippedBadge: {
      id: "founder",
      name: "Founder",
      label: "Founder",
      category: "earned",
      colorHex: "#F59E0B",
      colorToken: "amber",
      equipped: false,
    },
  });

  assert.equal(pres.displayName, "MapleBob");
  assert.equal(pres.rank.iconSrc, "https://mapleclient.net/icons/dev.png");
  assert.equal(pres.rank.label, "Developer Leaf");
  assert.equal(pres.rank.textColor, "#3B82F6");
  assert.equal(pres.primaryRoleLabel, "Core Engineer");
  assert.equal(pres.badge?.label, "Founder");

  // Reject unsafe non-https mapleIcon URLs
  const unsafe = resolveSocialPlayerPresentation({
    minecraftUuid: BOB_UUID,
    username: "SafeUser",
    skinUrl: null,
    skinVariant: "classic",
    mapleVerified: false,
    rank: "regular",
    primaryRole: null,
    mapleIcon: { permanent: true, iconAssetUrl: "javascript:alert(1)" },
    maplePlusActive: false,
    equippedBadgeId: null,
    equippedBadge: null,
  });
  assert.equal(unsafe.rank.iconSrc, "/assets/ranks/regular.png");
});

test("countSocialNotifications sums unread messages and incoming friend requests", () => {
  assert.deepEqual(countSocialNotifications(2, 1), {
    unreadMessages: 2,
    incomingRequests: 1,
    total: 3,
  });
  assert.deepEqual(countSocialNotifications(-1, NaN), {
    unreadMessages: 0,
    incomingRequests: 0,
    total: 0,
  });
});
