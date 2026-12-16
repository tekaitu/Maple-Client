import { describe, expect, it } from "vitest";
import type {
  DmConversation,
  DmMessage,
  SocialFriend,
  SocialFriendRequest,
  SocialPlayerCard,
  SocialPresence,
} from "../src/api/types";
import {
  applySocialEvents,
  createClientNonce,
  formatPresenceDisplay,
  groupFriends,
  isValidClientNonce,
  mergeDmMessages,
  normalizePresenceBucket,
  totalSocialAttentionCount,
  validateDmBody,
  validateReportReason,
} from "../src/core/social";

function player(uuid: string, username: string, overrides: Partial<SocialPlayerCard> = {}): SocialPlayerCard {
  return {
    minecraftUuid: uuid,
    username,
    skinUrl: null,
    skinVariant: "classic",
    mapleVerified: true,
    rank: null,
    primaryRole: {
      id: "member",
      slug: "member",
      name: "Member",
      iconColorHex: "#71927c",
      iconColorName: "green",
      displayOrder: 100,
      isStaffRole: false,
    },
    mapleIcon: {
      permanent: true,
      unequippable: false,
      colorHex: "#ff641f",
      colorName: "orange",
      source: "role",
    },
    maplePlusActive: false,
    equippedBadgeId: null,
    equippedBadge: null,
    ...overrides,
  };
}

function presence(uuid: string, overrides: Partial<SocialPresence> = {}): SocialPresence {
  return {
    minecraftUuid: uuid,
    status: "online",
    clientSurface: "launcher",
    serverAddress: null,
    lastSeenAtIso: "2026-12-13T10:00:00.000Z",
    expiresAtIso: "2026-12-13T10:02:00.000Z",
    hidden: false,
    ...overrides,
  };
}

describe("social domain logic", () => {
  it("presence formatting distinguishes mod server, mod, launcher, away, offline, and hidden", () => {
    expect(
      formatPresenceDisplay(presence("u1", { status: "online", clientSurface: "mod", serverAddress: "play.hypixel.net" })),
    ).toEqual({ bucket: "online", label: "Online", detail: "Playing on play.hypixel.net" });

    expect(
      formatPresenceDisplay(presence("u1", { status: "online", clientSurface: "mod", serverAddress: null })),
    ).toEqual({ bucket: "online", label: "Online", detail: "In Menu" });

    expect(
      formatPresenceDisplay(presence("u1", { status: "online", clientSurface: "launcher" })),
    ).toEqual({ bucket: "online", label: "Online", detail: "In Launcher" });

    expect(
      formatPresenceDisplay(presence("u1", { status: "away", clientSurface: "mod", serverAddress: "eu.minemen.club" })),
    ).toEqual({ bucket: "away", label: "Away", detail: "Away · eu.minemen.club" });

    expect(
      formatPresenceDisplay(presence("u1", { status: "idle", clientSurface: "mod", serverAddress: null })),
    ).toEqual({ bucket: "idle", label: "Idle", detail: "Idle in Menu" });

    expect(
      formatPresenceDisplay(presence("u1", { status: "dnd", clientSurface: "launcher", serverAddress: null })),
    ).toEqual({ bucket: "dnd", label: "Do Not Disturb", detail: "Do Not Disturb" });

    expect(normalizePresenceBucket(presence("u1", { status: "online", hidden: true }))).toBe("offline");
    expect(formatPresenceDisplay(presence("u1", { status: "online", hidden: true })).label).toBe("Offline");
  });

  it("groupFriends orders Online -> Away -> Offline alphabetically and filters across fields", () => {
    const friends: SocialFriend[] = [
      {
        friendshipId: "f1",
        sinceIso: "2026-01-01T00:00:00Z",
        player: player("uuid-z", "Zed"),
        presence: presence("uuid-z", { status: "offline" }),
      },
      {
        friendshipId: "f2",
        sinceIso: "2026-01-01T00:00:00Z",
        player: player("uuid-b", "Bella", {
          primaryRole: {
            id: "dev",
            slug: "developer",
            name: "Developer",
            iconColorHex: "#3b82f6",
            iconColorName: "blue",
            displayOrder: 20,
            isStaffRole: true,
          },
        }),
        presence: presence("uuid-b", { status: "online", clientSurface: "mod", serverAddress: "mc.example.net" }),
      },
      {
        friendshipId: "f3",
        sinceIso: "2026-01-01T00:00:00Z",
        player: player("uuid-a", "Aaron"),
        presence: presence("uuid-a", { status: "online" }),
      },
      {
        friendshipId: "f4",
        sinceIso: "2026-01-01T00:00:00Z",
        player: player("uuid-m", "Milo"),
        presence: presence("uuid-m", { status: "away" }),
      },
    ];

    const grouped = groupFriends(friends);
    expect(grouped.online.map((f) => f.player.username)).toEqual(["Aaron", "Bella"]);
    expect(grouped.away.map((f) => f.player.username)).toEqual(["Milo"]);
    expect(grouped.offline.map((f) => f.player.username)).toEqual(["Zed"]);

    const byServer = groupFriends(friends, "mc.example.net");
    expect(byServer.online.map((f) => f.player.username)).toEqual(["Bella"]);
    expect(byServer.away.length).toBe(0);
    expect(byServer.offline.length).toBe(0);
  });

  it("DM body, report reason, and clientNonce validation enforce backend contract bounds", () => {
    expect(validateDmBody("   ").ok).toBe(false);
    expect(validateDmBody("x".repeat(1000)).ok).toBe(true);
    expect(validateDmBody("x".repeat(1001)).ok).toBe(false);

    expect(validateReportReason("bad").ok).toBe(false);
    expect(validateReportReason("spamming").ok).toBe(true);
    expect(validateReportReason("x".repeat(1001)).ok).toBe(false);

    const nonce = createClientNonce();
    expect(isValidClientNonce(nonce)).toBe(true);
    expect(isValidClientNonce("bad nonce with spaces")).toBe(false);
  });

  it("applySocialEvents updates presence, increments unread only for unfocused DMs, and deduplicates", () => {
    const selfUuid = "00000000000000000000000000000001";
    const peerUuid = "00000000000000000000000000000002";
    const conv: DmConversation = {
      id: "conv-1",
      peerUuid,
      peer: player(peerUuid, "Aurora"),
      peerPresence: presence(peerUuid, { status: "online" }),
      unreadCount: 0,
      canSendDirectMessage: true,
      createdAtIso: "2026-12-13T09:00:00.000Z",
      updatedAtIso: "2026-12-13T09:00:00.000Z",
    };
    const friend: SocialFriend = {
      friendshipId: "fr-1",
      sinceIso: "2026-12-10T00:00:00.000Z",
      player: conv.peer,
      presence: conv.peerPresence,
    };
    const msg: DmMessage = {
      id: "msg-1",
      conversationId: "conv-1",
      senderUuid: peerUuid,
      recipientUuid: selfUuid,
      body: "Want to queue Duels?",
      createdAtIso: "2026-12-13T10:05:00.000Z",
    };

    const result = applySocialEvents(
      {
        friends: [friend],
        incomingRequests: [],
        outgoingRequests: [],
        blocks: [],
        conversations: [conv],
        messagesByConversation: {},
      },
      [
        {
          type: "presence_update",
          occurredAtIso: "2026-12-13T10:04:00.000Z",
          presence: presence(peerUuid, { status: "online", clientSurface: "mod", serverAddress: "play.example.net" }),
        },
        {
          type: "dm_message",
          occurredAtIso: "2026-12-13T10:05:00.000Z",
          conversationId: "conv-1",
          message: msg,
        },
        {
          type: "friend_request",
          occurredAtIso: "2026-12-13T10:06:00.000Z",
          requestId: "req-9",
          status: "pending",
          senderUuid: "00000000000000000000000000000003",
          recipientUuid: selfUuid,
        },
      ],
      { selfUuid, activeConversationId: null },
    );

    expect(result.next.friends[0]?.presence.serverAddress).toBe("play.example.net");
    expect(result.next.conversations[0]?.unreadCount).toBe(1);
    expect(result.next.messagesByConversation["conv-1"]?.length).toBe(1);
    expect(result.newIncomingMessages.length).toBe(1);
    expect(result.newIncomingRequests.length).toBe(1);
    expect(result.needsRequestsReload).toBe(true);

    const deduped = mergeDmMessages(result.next.messagesByConversation["conv-1"] ?? [], [msg]);
    expect(deduped.length).toBe(1);

    const req: SocialFriendRequest = {
      id: "req-9",
      direction: "incoming",
      status: "pending",
      senderUuid: "00000000000000000000000000000003",
      recipientUuid: selfUuid,
      createdAtIso: "2026-12-13T10:06:00.000Z",
      updatedAtIso: "2026-12-13T10:06:00.000Z",
      player: player("00000000000000000000000000000003", "Sky"),
    };
    expect(totalSocialAttentionCount(result.next.conversations, [req])).toBe(2);
  });
});
