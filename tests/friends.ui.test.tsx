// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import App from "../src/App";
import { api } from "../src/api/client";
import type {
  AuthStatus,
  DmConversation,
  DmMessage,
  GameStatus,
  MapleAccountSnapshot,
  SocialFriend,
  SocialFriendRequest,
  SocialPlayerCard,
} from "../src/api/types";
import { resetNotifications } from "../src/core/notifications";
import { resetAppearanceCache } from "../src/hooks/useAppearance";
import { resetServerStatusCache } from "../src/hooks/useServerStatus";
import { appInfo, java21Raw, settingsState, systemInfo } from "./helpers/fixtures";

vi.mock("../src/api/client", async () => {
  const { createApiMock, mockErrorMessage } = await import("./helpers/mockApi");
  return { api: createApiMock(), errorMessage: mockErrorMessage };
});

const mocked = vi.mocked(api);

const SELF_UUID = "0123456789abcdef0123456789abcdef";
const FRIEND_A_UUID = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
const FRIEND_B_UUID = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
const FRIEND_C_UUID = "cccccccccccccccccccccccccccccccc";
const SEARCH_UUID = "dddddddddddddddddddddddddddddddd";

function makePlayer(uuid: string, username: string, overrides: Partial<SocialPlayerCard> = {}): SocialPlayerCard {
  return {
    minecraftUuid: uuid,
    username,
    skinUrl: null,
    skinVariant: "classic",
    mapleVerified: true,
    rank: null,
    primaryRole: {
      id: "creator",
      slug: "creator_partner",
      name: "Creator Partner",
      iconColorHex: "#a855f7",
      iconColorName: "purple",
      displayOrder: 60,
      isStaffRole: false,
    },
    mapleIcon: {
      permanent: true,
      unequippable: false,
      colorHex: "#ff641f",
      colorName: "orange",
      source: "role",
    },
    maplePlusActive: true,
    equippedBadgeId: "maple_plus",
    equippedBadge: {
      id: "maple_plus",
      name: "Maple+",
      label: "Maple+",
      category: "subscription",
      colorHex: "#e25303",
      colorToken: "orange",
      iconKey: "leaf",
      priority: 80,
      equipped: true,
    },
    ...overrides,
  };
}

const SIGNED_IN_MAPLE: MapleAccountSnapshot = {
  signedIn: true,
  websiteUrl: "https://mapleclient.net",
  accountId: "acc-1",
  username: "Steve",
  minecraftUuid: SELF_UUID,
  minecraftVerified: true,
  verifiedBadge: true,
  role: "member",
  badges: [],
  discord: { linked: false, discordId: null, username: null, linkedAt: null },
  entitlement: { maplePlus: true, tier: "plus", expiresAt: null, badge: "maple_plus" },
  shardsBalance: 120,
  cosmetics: [],
  syncedSettings: null,
  syncedAt: "2026-12-13T10:00:00Z",
  message: null,
};

const FRIEND_A: SocialFriend = {
  friendshipId: "f-a",
  sinceIso: "2026-12-01T00:00:00Z",
  player: makePlayer(FRIEND_A_UUID, "Aurora"),
  presence: {
    minecraftUuid: FRIEND_A_UUID,
    status: "online",
    clientSurface: "mod",
    serverAddress: "play.hypixel.net",
    lastSeenAtIso: "2026-12-13T10:00:00Z",
    hidden: false,
  },
};

const FRIEND_B: SocialFriend = {
  friendshipId: "f-b",
  sinceIso: "2026-12-02T00:00:00Z",
  player: makePlayer(FRIEND_B_UUID, "Bramble", {
    primaryRole: {
      id: "member",
      slug: "member",
      name: "Member",
      iconColorHex: "#71927c",
      iconColorName: "green",
      displayOrder: 100,
      isStaffRole: false,
    },
    equippedBadge: null,
  }),
  presence: {
    minecraftUuid: FRIEND_B_UUID,
    status: "away",
    clientSurface: "launcher",
    serverAddress: null,
    lastSeenAtIso: "2026-12-13T09:50:00Z",
    hidden: false,
  },
};

const FRIEND_C: SocialFriend = {
  friendshipId: "f-c",
  sinceIso: "2026-12-03T00:00:00Z",
  player: makePlayer(FRIEND_C_UUID, "Cedar"),
  presence: {
    minecraftUuid: FRIEND_C_UUID,
    status: "offline",
    clientSurface: null,
    serverAddress: null,
    lastSeenAtIso: "2026-12-12T18:00:00Z",
    hidden: false,
  },
};

const INCOMING_REQ: SocialFriendRequest = {
  id: "req-in-1",
  direction: "incoming",
  status: "pending",
  senderUuid: SEARCH_UUID,
  recipientUuid: SELF_UUID,
  createdAtIso: "2026-12-13T09:55:00Z",
  updatedAtIso: "2026-12-13T09:55:00Z",
  player: makePlayer(SEARCH_UUID, "MapleFox"),
};

const CONV_A: DmConversation = {
  id: "conv-a",
  peerUuid: FRIEND_A_UUID,
  peer: FRIEND_A.player,
  peerPresence: FRIEND_A.presence,
  lastMessageId: "msg-2",
  lastMessagePreview: "Ready for bedwars?",
  lastMessageAtIso: "2026-12-13T10:01:00Z",
  unreadCount: 1,
  lastReadMessageId: "msg-1",
  canSendDirectMessage: true,
  dmDisabledReason: null,
  createdAtIso: "2026-12-13T09:00:00Z",
  updatedAtIso: "2026-12-13T10:01:00Z",
};

const INITIAL_MESSAGES: DmMessage[] = [
  {
    id: "msg-2",
    conversationId: "conv-a",
    senderUuid: FRIEND_A_UUID,
    recipientUuid: SELF_UUID,
    body: "Ready for bedwars?",
    createdAtIso: "2026-12-13T10:01:00Z",
  },
];

function goToFriends() {
  const nav = screen.getByRole("navigation", { name: "Main" });
  fireEvent.click(within(nav).getByRole("button", { name: "Friends" }));
}

beforeEach(() => {
  resetAppearanceCache();
  resetServerStatusCache();
  window.localStorage.clear();
  window.localStorage.setItem("unlimited.license", "2");
  window.localStorage.setItem("unlimited.theme", "classic");
  window.localStorage.setItem("unlimited.onboarded", "true");

  mocked.getAppInfo.mockResolvedValue(appInfo);
  mocked.getSystemInfo.mockResolvedValue(systemInfo);
  mocked.loadSettings.mockResolvedValue(settingsState({ performancePackChoice: "declined" }));
  mocked.detectJava.mockResolvedValue({ installs: [java21Raw], candidatesChecked: 2 });
  mocked.listGameVersions.mockResolvedValue(["1.21.11"]);
  mocked.listVersionCatalog.mockResolvedValue([{ id: "1.21.11", kind: "release", released: null, supported: true }]);
  mocked.listInstances.mockResolvedValue([]);
  mocked.listInstanceViews.mockResolvedValue([]);
  mocked.getPlaytimeStats.mockResolvedValue({
    totalMs: 0,
    totalSessions: 0,
    activeInstances: 0,
    playedInstances: 0,
    archivedMs: 0,
  });
  mocked.gameStatus.mockResolvedValue({
    installed: true,
    minecraft: "1.21.11",
    loader: "0.17.0",
    gameDir: "C:\\game",
    running: false,
  } as GameStatus);
  mocked.authStatus.mockResolvedValue({
    state: "signedOut",
    configured: true,
    savedLogin: false,
    profile: null,
    message: null,
    accounts: [],
    activeId: null,
  } as AuthStatus);
  mocked.onAuthDeviceCode.mockResolvedValue(() => {});
  mocked.onJavaInstallProgress.mockResolvedValue(() => {});
  mocked.onGameProgress.mockResolvedValue(() => {});
  mocked.onGameExited.mockResolvedValue(() => {});
  mocked.onGameServerChanged.mockResolvedValue(() => {});
  mocked.discordAvailable.mockResolvedValue(false);
  mocked.playerAppearance.mockImplementation(async (player: string) => ({
    id: player,
    name: player,
    model: "classic",
    skin: "data:image/png;base64,AAAA",
    cape: null,
  }));
  mocked.checkForUpdates.mockResolvedValue({
    current: "0.4.0",
    latest: "0.4.0",
    available: false,
    notes: "",
    pageUrl: null,
    downloadUrl: null,
    publishedAt: null,
    installReady: false,
    installMessage: "",
  });

  mocked.mapleRestoreAccount.mockResolvedValue(SIGNED_IN_MAPLE);
  mocked.mapleAccountStatus.mockResolvedValue(SIGNED_IN_MAPLE);
  mocked.mapleSocialListFriends.mockResolvedValue({ friends: [FRIEND_A, FRIEND_B, FRIEND_C], count: 3 });
  mocked.mapleSocialListRequests.mockResolvedValue({ incoming: [INCOMING_REQ], outgoing: [] });
  mocked.mapleSocialListBlocks.mockResolvedValue({ blocks: [], count: 0 });
  mocked.mapleSocialListConversations.mockResolvedValue({ conversations: [CONV_A] });
  mocked.mapleSocialGetPrivacy.mockResolvedValue({
    minecraftUuid: SELF_UUID,
    friendRequestsPolicy: "everyone",
    presencePolicy: "friends",
    dmPolicy: "friends",
  });
  mocked.mapleSocialPresenceHeartbeat.mockResolvedValue({
    ok: true,
    presence: {
      minecraftUuid: SELF_UUID,
      status: "online",
      clientSurface: "launcher",
      hidden: false,
    },
  });
  mocked.mapleSocialBatchPresence.mockResolvedValue({ presences: {}, items: [] });
  mocked.mapleSocialPollEvents.mockResolvedValue({
    ok: true,
    cursorIso: "2026-12-13T10:02:00Z",
    serverTimeIso: "2026-12-13T10:02:00Z",
    hasMore: false,
    events: [],
  });
  mocked.mapleSocialOpenConversation.mockResolvedValue({
    ok: true,
    created: false,
    conversation: CONV_A,
  });
  mocked.mapleSocialFetchMessages.mockResolvedValue({
    ok: true,
    conversationId: "conv-a",
    messages: INITIAL_MESSAGES,
    hasMore: true,
    prevCursor: "msg-2",
  });
  mocked.mapleSocialMarkRead.mockResolvedValue({
    ok: true,
    conversationId: "conv-a",
    lastReadMessageId: "msg-2",
    unreadCount: 0,
  });
  mocked.mapleSocialSendMessage.mockResolvedValue({
    ok: true,
    deduplicated: false,
    message: {
      id: "msg-3",
      conversationId: "conv-a",
      senderUuid: SELF_UUID,
      recipientUuid: FRIEND_A_UUID,
      body: "On my way!",
      createdAtIso: "2026-12-13T10:02:30Z",
    },
  });
});

afterEach(() => {
  cleanup();
  resetNotifications();
  vi.restoreAllMocks();
  vi.resetAllMocks();
});

describe("Friends & Chat page", () => {
  it("shows a Microsoft-first sign-in gate when signed out", async () => {
    mocked.mapleRestoreAccount.mockResolvedValue({
      ...SIGNED_IN_MAPLE,
      signedIn: false,
      minecraftVerified: false,
      minecraftUuid: null,
    });
    render(<App />);
    goToFriends();
    expect(await screen.findByRole("heading", { name: "Sign in with Microsoft" })).toBeTruthy();
    expect(mocked.mapleSocialListFriends).not.toHaveBeenCalled();
  });

  it("renders Online, Away, and Offline friends with role leaf, equipped badge, server status, no role text, and sidebar badge", async () => {
    render(<App />);
    const nav = screen.getByRole("navigation", { name: "Main" });
    const friendsNavBtn = within(nav).getByRole("button", { name: "Friends" });
    await waitFor(() => expect(within(friendsNavBtn).getByText("1")).toBeTruthy());
    expect(within(friendsNavBtn).getByLabelText("1 pending friend requests")).toBeTruthy();

    goToFriends();
    expect(await screen.findByRole("heading", { level: 1, name: "Friends" })).toBeTruthy();
    expect(await screen.findByText("Playing on play.hypixel.net")).toBeTruthy();
    // Redundant status-only text labels are replaced by accessible colored status dots.
    expect(screen.queryByText("Away in Launcher")).toBeNull();
    expect(screen.getByRole("img", { name: "Away in Launcher" })).toBeTruthy();
    expect(screen.queryByText("Creator Partner")).toBeNull();
    expect(screen.queryByText("Member")).toBeNull();
    expect(document.querySelectorAll(".fr-maple-icon").length).toBeGreaterThan(0);
    // Capacity meter / Maple+ upgrade clutter is removed from the Friends screen.
    expect(document.querySelector(".fr-limit-card")).toBeNull();
    expect(screen.queryByText(/\/ 100/)).toBeNull();
  });

  it("opens chat, loads older messages, sends a DM with clientNonce, and marks read", async () => {
    render(<App />);
    goToFriends();

    const openBtn = await screen.findByRole("button", { name: "Open chat with Aurora" });
    fireEvent.click(openBtn);

    expect(await screen.findByText("Ready for bedwars?")).toBeTruthy();
    await waitFor(() => expect(mocked.mapleSocialMarkRead).toHaveBeenCalledWith("conv-a", "msg-2"));

    mocked.mapleSocialFetchMessages.mockResolvedValueOnce({
      ok: true,
      conversationId: "conv-a",
      messages: [
        {
          id: "msg-1",
          conversationId: "conv-a",
          senderUuid: SELF_UUID,
          recipientUuid: FRIEND_A_UUID,
          body: "Earlier message",
          createdAtIso: "2026-12-13T09:50:00Z",
        },
      ],
      hasMore: false,
      prevCursor: null,
    });
    fireEvent.click(screen.getByRole("button", { name: "Load older messages" }));
    expect(await screen.findByText("Earlier message")).toBeTruthy();

    const input = screen.getByLabelText("Message Aurora");
    fireEvent.change(input, { target: { value: "On my way!" } });
    fireEvent.click(screen.getByRole("button", { name: "Send" }));

    await waitFor(() =>
      expect(mocked.mapleSocialSendMessage).toHaveBeenCalledWith(
        "conv-a",
        "On my way!",
        expect.stringMatching(/^[A-Za-z0-9._:-]{1,80}$/),
      ),
    );
    const thread = screen.getByLabelText("Direct messages");
    expect(await within(thread).findByText("On my way!")).toBeTruthy();
  });

  it("searches players, sends a friend request, accepts incoming requests, and updates privacy", async () => {
    const searchTarget = makePlayer(SEARCH_UUID, "SkyWalker");
    mocked.mapleSocialSearchPlayers.mockResolvedValue([searchTarget]);
    mocked.mapleSocialBatchPresence.mockResolvedValueOnce({
      presences: {
        [SEARCH_UUID]: {
          minecraftUuid: SEARCH_UUID,
          status: "online",
          clientSurface: "mod",
          serverAddress: "play.mapleclient.net",
          lastSeenAtIso: "2026-12-13T10:00:00Z",
          hidden: false,
        },
      },
      items: [],
    });
    mocked.mapleSocialRelationship.mockResolvedValue({
      targetUuid: SEARCH_UUID,
      status: "none",
      requestId: null,
      canSendFriendRequest: true,
      canSendDirectMessage: false,
    });
    mocked.mapleSocialSendRequest.mockResolvedValue({
      ok: true,
      action: "created",
      request: {
        ...INCOMING_REQ,
        id: "req-out-1",
        direction: "outgoing",
        senderUuid: SELF_UUID,
        recipientUuid: SEARCH_UUID,
        player: searchTarget,
      },
      friendship: null,
    });
    mocked.mapleSocialAcceptRequest.mockResolvedValue({
      ok: true,
      action: "accepted",
      requestId: "req-in-1",
      friendship: {
        friendshipId: "f-new",
        sinceIso: "2026-12-13T10:05:00Z",
        player: INCOMING_REQ.player,
        presence: {
          minecraftUuid: SEARCH_UUID,
          status: "online",
          clientSurface: "launcher",
          hidden: false,
        },
      },
    });
    mocked.mapleSocialUpdatePrivacy.mockResolvedValue({
      minecraftUuid: SELF_UUID,
      friendRequestsPolicy: "nobody",
      presencePolicy: "friends",
      dmPolicy: "friends",
    });

    render(<App />);
    goToFriends();

    fireEvent.click(await screen.findByRole("tab", { name: "Find players" }));
    fireEvent.change(screen.getByLabelText("Search Maple players by username"), {
      target: { value: "Sky" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Search" }));

    expect(await screen.findByText("SkyWalker")).toBeTruthy();
    expect(await screen.findByText("Playing on play.mapleclient.net")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Inspect SkyWalker" }));
    const inspected = await screen.findByRole("dialog", { name: "Profile: SkyWalker" });
    expect(within(inspected).queryByRole("button", { name: "Remove friend" })).toBeNull();
    fireEvent.click(within(inspected).getByRole("button", { name: "Close profile dialog" }));

    fireEvent.click(await screen.findByRole("button", { name: "Add friend" }));
    await waitFor(() => expect(mocked.mapleSocialSendRequest).toHaveBeenCalledWith(SEARCH_UUID));

    fireEvent.click(screen.getByRole("tab", { name: /Requests/ }));
    expect(await screen.findByText("MapleFox")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Accept" }));
    await waitFor(() => expect(mocked.mapleSocialAcceptRequest).toHaveBeenCalledWith("req-in-1"));

    fireEvent.click(screen.getByRole("tab", { name: "Privacy" }));
    expect(document.querySelectorAll("select").length).toBe(0);
    const friendReqTrigger = screen.getByRole("button", { name: /Friend requests/i });
    fireEvent.click(friendReqTrigger);
    const listbox = await screen.findByRole("listbox");
    fireEvent.click(within(listbox).getByRole("option", { name: "Nobody" }));
    await waitFor(() =>
      expect(mocked.mapleSocialUpdatePrivacy).toHaveBeenCalledWith({ friendRequestsPolicy: "nobody" }),
    );
  });

  it("shows disabled DM composer when blocked or privacy-restricted and submits moderation reports", async () => {
    mocked.mapleSocialOpenConversation.mockResolvedValueOnce({
      ok: true,
      created: false,
      conversation: {
        ...CONV_A,
        canSendDirectMessage: false,
        dmDisabledReason: "Aurora only accepts direct messages from friends.",
      },
    });
    mocked.mapleSocialSubmitReport.mockResolvedValue({
      id: "rep-1",
      reporterUuid: SELF_UUID,
      reportedUuid: FRIEND_A_UUID,
      category: "harassment",
      reason: "Abusive chat behavior",
      status: "open",
      createdAtIso: "2026-12-13T10:10:00Z",
      updatedAtIso: "2026-12-13T10:10:00Z",
    });

    render(<App />);
    goToFriends();

    fireEvent.click(await screen.findByRole("button", { name: "Open chat with Aurora" }));
    expect(await screen.findByText("Aurora only accepts direct messages from friends.")).toBeTruthy();
    expect(screen.queryByLabelText("Message Aurora")).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Report" }));
    const dialog = await screen.findByRole("dialog", { name: "Report Aurora" });
    fireEvent.change(within(dialog).getByPlaceholderText(/Describe what happened/), {
      target: { value: "Abusive chat behavior" },
    });
    fireEvent.click(within(dialog).getByRole("button", { name: "Submit report" }));
    await waitFor(() =>
      expect(mocked.mapleSocialSubmitReport).toHaveBeenCalledWith({
        reportedTarget: FRIEND_A_UUID,
        category: "harassment",
        reason: "Abusive chat behavior",
        conversationId: "conv-a",
        messageId: null,
      }),
    );
    await act(async () => {});
  });

  it("separates Online Players, Offline Friends, and Recent chats, and opens targets from NotificationBell", async () => {
    render(<App />);
    goToFriends();

    expect(await screen.findByRole("region", { name: "Online Players" })).toBeTruthy();
    expect(screen.getByRole("region", { name: "Offline Friends" })).toBeTruthy();
    // Recent chats are in their own tab rather than mixed into the Friends roster.
    expect(screen.queryByRole("region", { name: "Recent conversations" })).toBeNull();

    // Inspecting a profile omits raw UUID clutter.
    fireEvent.click(screen.getByRole("button", { name: "Inspect Aurora" }));
    const profileDialog = await screen.findByRole("dialog", { name: "Profile: Aurora" });
    expect(within(profileDialog).queryByText(FRIEND_A_UUID)).toBeNull();
    expect(within(profileDialog).queryByRole("button", { name: /Copy UUID/i })).toBeNull();
    fireEvent.click(within(profileDialog).getByRole("button", { name: "Close profile dialog" }));

    // Recent chats tab hosts conversation history separately.
    fireEvent.click(screen.getByRole("tab", { name: /Recent chats/ }));
    expect(await screen.findByLabelText("Recent conversations")).toBeTruthy();

    // Triggering a social notification from NotificationBell navigates directly to the target tab.
    await act(async () => {
      const { notify } = await import("../src/core/notifications");
      notify({
        title: "New friend request",
        body: "MapleFox sent you a friend request.",
        tone: "info",
        dedupeKey: "friend-req:req-in-1",
        target: { page: "friends", tab: "requests" },
      });
    });

    fireEvent.click(screen.getByRole("button", { name: /Notifications/ }));
    const bellDialog = await screen.findByRole("dialog", { name: "Notifications" });
    fireEvent.click(within(bellDialog).getByRole("button", { name: /New friend request/ }));

    expect(await screen.findByLabelText("Incoming friend requests")).toBeTruthy();
  });
});
