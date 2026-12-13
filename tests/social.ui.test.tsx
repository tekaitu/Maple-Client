// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import App from "../src/App";
import { api } from "../src/api/client";
import type {
  AuthStatus,
  DmConversation,
  DmMessage,
  GameStatus,
  InstanceView,
  MapleAccountSnapshot,
  SocialFriendEntry,
  SocialFriendRequest,
  SocialPlayerCard,
  SocialPrivacySettings,
} from "../src/api/types";
import { resetAppearanceCache } from "../src/hooks/useAppearance";
import { resetServerStatusCache } from "../src/hooks/useServerStatus";
import { appInfo, java21Raw, settingsState, systemInfo } from "./helpers/fixtures";

vi.mock("../src/api/client", async () => {
  const { createApiMock, mockErrorMessage } = await import("./helpers/mockApi");
  return { api: createApiMock(), errorMessage: mockErrorMessage };
});

const mocked = vi.mocked(api);

const SELF_UUID = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
const BOB_UUID = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
const LUNA_UUID = "cccccccccccccccccccccccccccccccc";
const SAM_UUID = "dddddddddddddddddddddddddddddddd";

const selfCard: SocialPlayerCard = {
  minecraftUuid: SELF_UUID,
  username: "MapleOwner",
  skinUrl: null,
  skinVariant: "classic",
  mapleVerified: true,
  rank: "maple_plus",
  primaryRole: null,
  mapleIcon: null,
  maplePlusActive: true,
  equippedBadgeId: null,
  equippedBadge: null,
};

const bobCard: SocialPlayerCard = {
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
};

const lunaCard: SocialPlayerCard = {
  minecraftUuid: LUNA_UUID,
  username: "MapleLuna",
  skinUrl: null,
  skinVariant: "slim",
  mapleVerified: true,
  rank: "creator",
  primaryRole: null,
  mapleIcon: null,
  maplePlusActive: false,
  equippedBadgeId: null,
  equippedBadge: null,
};

const samCard: SocialPlayerCard = {
  minecraftUuid: SAM_UUID,
  username: "CreeperSam",
  skinUrl: null,
  skinVariant: "classic",
  mapleVerified: true,
  rank: "player",
  primaryRole: null,
  mapleIcon: null,
  maplePlusActive: false,
  equippedBadgeId: null,
  equippedBadge: null,
};

const defaultMapleSnapshot = (extra: Partial<MapleAccountSnapshot> = {}): MapleAccountSnapshot => ({
  signedIn: false,
  websiteUrl: "https://mapleclient.net",
  accountId: null,
  username: null,
  minecraftUuid: null,
  minecraftVerified: false,
  verifiedBadge: false,
  role: null,
  badges: [],
  badgeDetails: [],
  discord: { linked: false, discordId: null, username: null, linkedAt: null },
  entitlement: { maplePlus: false, tier: "free", expiresAt: null, badge: "none" },
  shardsBalance: 0,
  pendingShardsBalance: 0,
  cosmetics: [],
  syncedSettings: null,
  syncedAt: null,
  message: null,
  ...extra,
});

const authStatus = (extra: Partial<AuthStatus> = {}): AuthStatus => ({
  state: "signedIn",
  configured: true,
  savedLogin: true,
  profile: { uuid: SELF_UUID, name: "MapleOwner", accountId: "mc-1" },
  message: null,
  accounts: [{ id: "mc-1", name: "MapleOwner", uuid: SELF_UUID, skinUrl: null }],
  activeId: "mc-1",
  ...extra,
});

const instanceView: InstanceView = {
  id: "inst-1",
  minecraft: "1.21.11",
  loader: "fabric",
  loaderVersion: "0.17.0",
  name: "Fabric 1.21.11",
  icon: 0,
  javaPath: null,
  memoryMb: null,
  gameDir: "C:\\Users\\player\\AppData\\Roaming\\com.limitedfps.app\\game",
  customGameDir: false,
  jvmArgs: "",
  lastPlayed: 0,
  modCount: 1,
  javaMajor: 21,
  clonedFrom: null,
  optifine: null,
};

const gameStatus: GameStatus = {
  installed: true,
  minecraft: "1.21.11",
  loader: "fabric",
  gameDir: "C:\\Users\\player\\AppData\\Roaming\\com.limitedfps.app\\game",
  running: false,
};

function seedCommonMocks(mapleSnap: MapleAccountSnapshot) {
  window.localStorage.setItem("unlimited.license", "2");
  window.localStorage.setItem("unlimited.theme", "classic");
  window.localStorage.setItem("unlimited.instance", "inst-1");
  window.localStorage.setItem("unlimited.onboarded", "true");

  mocked.getAppInfo.mockResolvedValue(appInfo);
  mocked.detectJava.mockResolvedValue({ installs: [java21Raw], candidatesChecked: 4 });
  mocked.getSystemInfo.mockResolvedValue(systemInfo);
  mocked.loadSettings.mockResolvedValue(settingsState());
  mocked.saveSettings.mockResolvedValue(settingsState());
  mocked.authStatus.mockResolvedValue(authStatus());
  mocked.listGameVersions.mockResolvedValue(["1.21.11"]);
  mocked.listVersionCatalog.mockResolvedValue([{ id: "1.21.11", kind: "release", released: null, supported: true }]);
  mocked.listInstances.mockResolvedValue([instanceView]);
  mocked.listInstanceViews.mockResolvedValue([instanceView]);
  mocked.gameStatus.mockResolvedValue(gameStatus);
  mocked.listMods.mockResolvedValue([]);
  mocked.listProfiles.mockResolvedValue([]);
  mocked.listSkins.mockResolvedValue([]);
  mocked.fetchPartnerServers.mockResolvedValue({ servers: [] });
  mocked.listResourcePacks.mockResolvedValue([]);
  mocked.accountCapes.mockResolvedValue([]);
  mocked.playerAppearance.mockResolvedValue({
    id: SELF_UUID,
    name: "MapleOwner",
    model: "classic",
    skin: "data:image/png;base64,AAAA",
    cape: null,
  });
  mocked.discordAvailable.mockResolvedValue(false);
  mocked.mapleCoreStatus.mockResolvedValue({
    installed: true,
    version: "1.0.0",
    latest: "1.0.0",
    path: "/mods/maple.jar",
    outdated: false,
  });
  mocked.perfPackStatus.mockResolvedValue({ installed: [], available: [] });
  mocked.onGameProgress.mockResolvedValue(() => {});
  mocked.onGameExited.mockResolvedValue(() => {});
  mocked.onGameServerChanged.mockResolvedValue(() => {});
  mocked.onJavaInstallProgress.mockResolvedValue(() => {});
  mocked.onAuthDeviceCode.mockResolvedValue(() => {});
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
  mocked.getPlaytimeStats.mockResolvedValue({
    totalMs: 0,
    totalSessions: 0,
    activeInstances: 1,
    playedInstances: 0,
    archivedMs: 0,
  });
  mocked.mapleAccountStatus.mockResolvedValue(mapleSnap);
  mocked.mapleRestoreAccount.mockResolvedValue(mapleSnap);
  mocked.mapleSyncAccount.mockResolvedValue(mapleSnap);
}

function seedSocialMocks() {
  const friend: SocialFriendEntry = {
    friendshipId: "fr_1",
    sinceIso: "2026-12-10T00:00:00.000Z",
    player: bobCard,
    presence: {
      minecraftUuid: BOB_UUID,
      status: "online",
      clientSurface: "mod",
      serverAddress: "play.mapleclient.net",
      lastSeenAtIso: "2026-12-13T12:00:00.000Z",
      expiresAtIso: "2026-12-13T12:02:00.000Z",
    },
  };
  const incomingReq: SocialFriendRequest = {
    id: "req_1",
    senderUuid: LUNA_UUID,
    recipientUuid: SELF_UUID,
    status: "pending",
    direction: "incoming",
    player: lunaCard,
    createdAtIso: "2026-12-13T11:30:00.000Z",
    respondedAtIso: null,
  };
  const initialMsg: DmMessage = {
    id: "msg_1",
    conversationId: "dm_1",
    senderUuid: BOB_UUID,
    recipientUuid: SELF_UUID,
    body: "Want to play BedWars?",
    clientNonce: null,
    createdAtIso: "2026-12-13T11:55:00.000Z",
    editedAtIso: null,
    deletedAtIso: null,
  };
  const conversation: DmConversation = {
    id: "dm_1",
    peerUuid: BOB_UUID,
    peer: bobCard,
    peerPresence: friend.presence,
    lastMessageId: "msg_1",
    lastMessagePreview: "Want to play BedWars?",
    lastMessageAtIso: "2026-12-13T11:55:00.000Z",
    unreadCount: 2,
    lastReadMessageId: null,
    lastReadAtIso: null,
    canSendDirectMessage: true,
    dmDisabledReason: null,
    createdAtIso: "2026-12-10T00:00:00.000Z",
    updatedAtIso: "2026-12-13T11:55:00.000Z",
  };
  const privacy: SocialPrivacySettings = {
    friendRequestsPolicy: "everyone",
    presencePolicy: "friends",
    dmPolicy: "friends",
  };

  mocked.mapleSocialFriends.mockResolvedValue([friend]);
  mocked.mapleSocialFriendRequests.mockResolvedValue({ incoming: [incomingReq], outgoing: [] });
  mocked.mapleSocialConversations.mockResolvedValue([conversation]);
  mocked.mapleSocialBlocks.mockResolvedValue([]);
  mocked.mapleSocialGetPrivacy.mockResolvedValue(privacy);
  mocked.mapleSocialUpdatePrivacy.mockImplementation(async (patch) => ({ ...privacy, ...patch }));
  mocked.mapleSocialHeartbeat.mockResolvedValue({
    minecraftUuid: SELF_UUID,
    status: "online",
    clientSurface: "launcher",
    serverAddress: null,
    lastSeenAtIso: "2026-12-13T12:00:00.000Z",
    expiresAtIso: "2026-12-13T12:02:00.000Z",
  });
  mocked.mapleSocialOpenConversation.mockResolvedValue({
    conversation: { ...conversation, unreadCount: 0 },
    created: false,
  });
  mocked.mapleSocialMessages.mockResolvedValue({
    conversationId: "dm_1",
    messages: [initialMsg],
    hasMore: false,
    nextBefore: null,
  });
  mocked.mapleSocialMarkRead.mockResolvedValue({
    conversationId: "dm_1",
    lastReadMessageId: "msg_1",
    unreadCount: 0,
  });
  mocked.mapleSocialSendMessage.mockImplementation(async (_cid, body, clientNonce) => ({
    id: "msg_sent_1",
    conversationId: "dm_1",
    senderUuid: SELF_UUID,
    recipientUuid: BOB_UUID,
    body,
    clientNonce: clientNonce ?? null,
    createdAtIso: "2026-12-13T12:01:00.000Z",
    editedAtIso: null,
    deletedAtIso: null,
  }));
  mocked.mapleSocialSearchPlayers.mockResolvedValue([samCard]);
  mocked.mapleSocialAcceptFriendRequest.mockResolvedValue({
    request: { ...incomingReq, status: "accepted", respondedAtIso: "2026-12-13T12:02:00.000Z" },
    friendship: {
      friendshipId: "fr_2",
      sinceIso: "2026-12-13T12:02:00.000Z",
      player: lunaCard,
      presence: {
        minecraftUuid: LUNA_UUID,
        status: "offline",
        clientSurface: null,
        serverAddress: null,
        lastSeenAtIso: null,
        expiresAtIso: null,
      },
    },
  });
  mocked.mapleSocialSubmitReport.mockResolvedValue({
    reportId: "rep_1",
    status: "submitted",
  });
  mocked.mapleSocialEvents.mockResolvedValue({
    cursor: "cur-1",
    hasMore: false,
    events: [],
    serverTimeIso: "2026-12-13T12:00:00.000Z",
  });
  void selfCard;
}

describe("Maple Social UI & Header Integration", () => {
  beforeEach(() => {
    window.localStorage.clear();
    resetAppearanceCache();
    resetServerStatusCache();
    vi.clearAllMocks();
  });

  afterEach(() => {
    cleanup();
  });

  it("places Friends button outside Main nav with unread badge and renders signed-out CTA cleanly", async () => {
    seedCommonMocks(defaultMapleSnapshot({ signedIn: false }));
    render(<App />);

    const mainNav = await screen.findByRole("navigation", { name: "Main" });
    const friendsBtn = screen.getByRole("button", { name: /Friends/ });
    expect(mainNav.contains(friendsBtn)).toBe(false);

    fireEvent.click(friendsBtn);
    expect(await screen.findByRole("heading", { name: "Sign in to Maple Social" })).toBeTruthy();
    expect(screen.getByRole("button", { name: "Go to Accounts" })).toBeTruthy();
  });

  it("loads friends, shows unread badge in header, sends DM, searches players, changes privacy, and submits abuse report", async () => {
    seedCommonMocks(
      defaultMapleSnapshot({
        signedIn: true,
        accountId: "acc-1",
        username: "MapleOwner",
        minecraftUuid: SELF_UUID,
        minecraftVerified: true,
        verifiedBadge: true,
        entitlement: { maplePlus: true, tier: "maple_plus", expiresAt: "2099-01-01T00:00:00Z", badge: "maple_plus" },
      }),
    );
    seedSocialMocks();

    render(<App />);

    await waitFor(() => expect(mocked.mapleSocialConversations).toHaveBeenCalled());
    const headerFriends = await screen.findByRole("button", { name: "Friends (2 unread)" });
    expect(headerFriends).toBeTruthy();

    fireEvent.click(headerFriends);
    expect(await screen.findByRole("heading", { name: "Friends & Chat" })).toBeTruthy();
    expect(await screen.findByText("Want to play BedWars?")).toBeTruthy();

    // Send a direct message in active conversation
    const composer = await screen.findByRole("textbox", { name: "Message MapleBob" });
    fireEvent.change(composer, { target: { value: "Joining now!" } });
    fireEvent.click(screen.getByRole("button", { name: "Send" }));

    await waitFor(() =>
      expect(mocked.mapleSocialSendMessage).toHaveBeenCalledWith(
        "dm_1",
        "Joining now!",
        expect.any(String),
      ),
    );
    expect(await screen.findByText("Joining now!")).toBeTruthy();

    // Accept an incoming friend request
    fireEvent.click(screen.getByRole("tab", { name: /Requests/ }));
    expect(await screen.findByText("MapleLuna")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Accept" }));
    await waitFor(() => expect(mocked.mapleSocialAcceptFriendRequest).toHaveBeenCalledWith("req_1"));

    // Search for a Maple player
    fireEvent.click(screen.getByRole("tab", { name: "Find" }));
    const searchInput = screen.getByRole("searchbox", { name: "Search Maple players" });
    fireEvent.change(searchInput, { target: { value: "Creeper" } });
    fireEvent.click(screen.getByRole("button", { name: "Search" }));
    await waitFor(() => expect(mocked.mapleSocialSearchPlayers).toHaveBeenCalledWith("Creeper"));
    expect(await screen.findByText("CreeperSam")).toBeTruthy();

    // Update privacy policy
    fireEvent.click(screen.getByRole("tab", { name: "Privacy" }));
    const dmSelect = screen.getByRole("combobox", { name: "Direct message privacy" });
    fireEvent.change(dmSelect, { target: { value: "nobody" } });
    await waitFor(() =>
      expect(mocked.mapleSocialUpdatePrivacy).toHaveBeenCalledWith({ dmPolicy: "nobody" }),
    );

    // Report player via accessible dialog
    fireEvent.click(screen.getByRole("button", { name: "Report" }));
    const dialog = await screen.findByRole("dialog", { name: "Report player" });
    expect(dialog).toBeTruthy();
    const reasonBox = dialog.querySelector("textarea") as HTMLTextAreaElement;
    fireEvent.change(reasonBox, { target: { value: "Repeated spam invites." } });
    fireEvent.click(screen.getByRole("button", { name: "Submit report" }));

    await waitFor(() =>
      expect(mocked.mapleSocialSubmitReport).toHaveBeenCalledWith(
        expect.objectContaining({
          reportedUuid: BOB_UUID,
          category: "harassment",
          reason: "Repeated spam invites.",
        }),
      ),
    );
    await act(async () => {});
  });
});
