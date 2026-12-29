// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import App from "../src/App";
import { api } from "../src/api/client";
import type {
  AuthStatus,
  GameStatus,
  InstanceView,
  MapleAccountSnapshot,
  SocialFriend,
  SocialPlayerCard,
} from "../src/api/types";
import { NotificationBell } from "../src/components/NotificationBell";
import { notify, resetNotifications } from "../src/core/notifications";
import { resetAppearanceCache } from "../src/hooks/useAppearance";
import { resetServerStatusCache } from "../src/hooks/useServerStatus";
import { I18nProvider, LANGUAGE_STORAGE_KEY } from "../src/i18n";
import { appInfo, java21Raw, settingsState, systemInfo } from "./helpers/fixtures";

vi.mock("../src/api/client", async () => {
  const { createApiMock, mockErrorMessage } = await import("./helpers/mockApi");
  return { api: createApiMock(), errorMessage: mockErrorMessage };
});

const mocked = vi.mocked(api);

const SELF_UUID = "0123456789abcdef0123456789abcdef";

function makePlayer(uuid: string, username: string): SocialPlayerCard {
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
      iconColorHex: "#e25303",
      iconColorName: "orange",
      displayOrder: 100,
      isStaffRole: false,
    },
    mapleIcon: {
      permanent: false,
      unequippable: false,
      colorHex: "#e25303",
      colorName: "orange",
      source: "default",
    },
    maplePlusActive: false,
    equippedBadgeId: null,
    equippedBadge: null,
  };
}

function makeFriends(count: number): SocialFriend[] {
  return Array.from({ length: count }, (_, idx) => {
    const uuid = idx.toString(16).padStart(32, "a");
    return {
      friendshipId: `fr-${idx}`,
      sinceIso: "2026-12-01T00:00:00Z",
      player: makePlayer(uuid, `Player${idx}`),
      presence: {
        minecraftUuid: uuid,
        status: idx % 2 === 0 ? "online" : "offline",
        clientSurface: "launcher",
        serverAddress: null,
        lastSeenAtIso: "2026-12-13T10:00:00Z",
        expiresAtIso: "2099-01-01T00:00:00Z",
        hidden: false,
      },
    };
  });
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
  entitlement: { maplePlus: false, tier: "free", expiresAt: null, badge: "none" },
  shardsBalance: 0,
  cosmetics: [],
  syncedSettings: null,
  syncedAt: "2026-12-13T10:00:00Z",
  message: null,
};

const INSTANCE_MAIN: InstanceView = {
  id: "inst-1",
  minecraft: "1.21.11",
  loader: "fabric",
  loaderVersion: "0.17.0",
  name: "Fabric 1.21.11",
  icon: 0,
  javaPath: null,
  memoryMb: null,
  gameDir: "C:\\Users\\player\\AppData\\Roaming\\.maple\\game",
  customGameDir: false,
  jvmArgs: "",
  lastPlayed: 1_700_000_000_000,
  playTimeMs: 45 * 60_000,
  launchCount: 2,
  modCount: 3,
  javaMajor: 21,
  clonedFrom: null,
  optifine: null,
};

const INSTANCE_CLASSIC: InstanceView = {
  ...INSTANCE_MAIN,
  id: "inst-2",
  minecraft: "1.8.9",
  loader: "vanilla",
  loaderVersion: null,
  name: "PvP 1.8.9",
  playTimeMs: 90 * 60_000,
  launchCount: 4,
};

const GAME_STATUS: GameStatus = {
  installed: true,
  minecraft: "1.21.11",
  loader: "fabric",
  gameDir: INSTANCE_MAIN.gameDir,
  running: false,
};

const AUTH_STATUS: AuthStatus = {
  state: "signedIn",
  configured: true,
  savedLogin: true,
  profile: { id: SELF_UUID, name: "Steve", ownsMinecraft: true },
  message: null,
  accounts: [{ id: SELF_UUID, name: "Steve" }],
  activeId: SELF_UUID,
};

function goTo(label: string) {
  fireEvent.click(within(screen.getByRole("navigation", { name: "Main" })).getByRole("button", { name: label }));
}

async function goToAccounts() {
  fireEvent.click(screen.getByRole("button", { name: "Account" }));
  fireEvent.click(await screen.findByRole("button", { name: "Manage accounts" }));
}

async function settled() {
  await waitFor(() => expect(mocked.detectJava).toHaveBeenCalled());
  await waitFor(() => expect(mocked.gameStatus).toHaveBeenCalled());
  await act(async () => {});
}

beforeEach(() => {
  resetAppearanceCache();
  resetServerStatusCache();
  resetNotifications();
  window.localStorage.clear();
  document.documentElement.dir = "ltr";
  document.documentElement.lang = "en";
  window.localStorage.setItem("unlimited.license", "2");
  window.localStorage.setItem("unlimited.theme", "classic");
  window.localStorage.setItem("unlimited.instance", "inst-1");

  mocked.getAppInfo.mockResolvedValue(appInfo);
  mocked.getSystemInfo.mockResolvedValue(systemInfo);
  mocked.loadSettings.mockResolvedValue(settingsState({ language: "en" }));
  mocked.saveSettings.mockImplementation(async (s) => ({
    ok: true,
    errors: [],
    state: settingsState(s),
  }));
  mocked.detectJava.mockResolvedValue({ installs: [java21Raw], candidatesChecked: 1 });
  mocked.listGameVersions.mockResolvedValue(["1.21.11", "1.8.9"]);
  mocked.listVersionCatalog.mockResolvedValue([
    { id: "1.21.11", kind: "release", released: null, supported: true },
    { id: "1.8.9", kind: "release", released: null, supported: true },
  ]);
  mocked.listInstances.mockResolvedValue([INSTANCE_MAIN, INSTANCE_CLASSIC]);
  mocked.listInstanceViews.mockResolvedValue([INSTANCE_MAIN, INSTANCE_CLASSIC]);
  mocked.getPlaytimeStats.mockResolvedValue({
    totalMs: 180 * 60_000,
    totalSessions: 8,
    activeInstances: 2,
    playedInstances: 2,
    archivedMs: 45 * 60_000,
    recoveredCrashMs: 15 * 60_000,
    trackedSessions: 8,
    scopedMinecraftUuid: SELF_UUID,
  });
  mocked.gameStatus.mockResolvedValue(GAME_STATUS);
  mocked.authStatus.mockResolvedValue(AUTH_STATUS);
  mocked.onAuthDeviceCode.mockResolvedValue(() => {});
  mocked.onJavaInstallProgress.mockResolvedValue(() => {});
  mocked.onGameProgress.mockResolvedValue(() => {});
  mocked.onGameExited.mockResolvedValue(() => {});
  mocked.onGameServerChanged.mockResolvedValue(() => {});
  mocked.playerAppearance.mockImplementation(async (player: string) => ({
    id: player,
    name: player,
    model: "classic",
    skin: "data:image/png;base64,AAAA",
    cape: null,
  }));
  const signedOutMaple = { ...SIGNED_IN_MAPLE, signedIn: false, minecraftVerified: false };
  mocked.mapleRestoreAccount.mockResolvedValue(signedOutMaple);
  mocked.mapleAccountStatus.mockResolvedValue(signedOutMaple);
  mocked.listMods.mockResolvedValue([]);
  mocked.listProfiles.mockResolvedValue([]);
  mocked.listSkins.mockResolvedValue([]);
  mocked.curseforgeAvailable.mockResolvedValue(false);
  mocked.searchMods.mockResolvedValue({ hits: [], total: 0 });
  mocked.modVersions.mockResolvedValue([]);
  mocked.discordAvailable.mockResolvedValue(false);
  mocked.discordSetPresence.mockResolvedValue("ok");
  mocked.discordClearPresence.mockResolvedValue(undefined);
  mocked.openInstanceFolder.mockResolvedValue(undefined);
  mocked.openWebsite.mockResolvedValue(undefined);
  mocked.checkForUpdates.mockResolvedValue({
    current: "0.1.0",
    latest: "0.1.0",
    available: false,
    notes: "",
    pageUrl: null,
    downloadUrl: null,
    publishedAt: null,
    installReady: false,
    installMessage: "",
  });
  mocked.mapleCoreStatus.mockResolvedValue({
    bundled: true,
    installed: true,
    verified: true,
    compatible: true,
    fabricApiPresent: true,
    modId: "maple_core",
    version: "0.1.0",
    minecraftRange: "1.21.11",
    sha256: "abc",
    status: "ready",
    message: "ok",
  });
  mocked.perfPackStatus.mockResolvedValue({
    minecraft: "1.21.11",
    fabric: true,
    loaderVersion: "0.17.0",
    javaMajor: 21,
    supported: true,
    installedCount: 0,
    managedMods: [],
    message: "ok",
  });
  mocked.serverStatus.mockResolvedValue({
    address: "play.mapleclient.net",
    online: false,
    latencyMs: null,
    version: null,
    playersOnline: null,
    playersMax: null,
    motd: null,
    icon: null,
    error: null,
  });

  mocked.mapleSocialListFriends.mockResolvedValue({
    friends: [],
    count: 0,
    limit: 100,
    remaining: 100,
    isUnlimited: false,
    maplePlusActive: false,
  });
  mocked.mapleSocialListRequests.mockResolvedValue({ incoming: [], outgoing: [] });
  mocked.mapleSocialListBlocks.mockResolvedValue({ blocks: [], count: 0 });
  mocked.mapleSocialListConversations.mockResolvedValue({ conversations: [] });
  mocked.mapleSocialGetPrivacy.mockResolvedValue({
    minecraftUuid: SELF_UUID,
    friendRequestsPolicy: "everyone",
    presencePolicy: "friends",
    dmPolicy: "friends",
  });
  mocked.mapleSocialPollEvents.mockResolvedValue({
    ok: true,
    events: [],
    cursorIso: "2026-12-13T10:00:00Z",
    serverTimeIso: "2026-12-13T10:00:00Z",
    hasMore: false,
  });
  mocked.mapleSocialPresenceHeartbeat.mockResolvedValue({
    ok: true,
    presence: {
      minecraftUuid: SELF_UUID,
      status: "online",
      clientSurface: "launcher",
      serverAddress: null,
      lastSeenAtIso: "2026-12-13T10:00:00Z",
      expiresAtIso: "2099-01-01T00:00:00Z",
      hidden: false,
    },
  });
  mocked.mapleSocialBatchPresence.mockResolvedValue({ presences: {}, items: [] });
});

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

describe("Complete To-Do UI integrations", () => {
  it("switches launcher language immediately, sets RTL for Arabic, and persists choice", async () => {
    render(<App />);
    await settled();

    goTo("Settings");
    const langTrigger = await screen.findByRole("button", { name: "Launcher language" });
    fireEvent.click(langTrigger);
    fireEvent.click(await screen.findByRole("option", { name: /العربية/ }));

    await waitFor(() => {
      expect(document.documentElement.dir).toBe("rtl");
      expect(document.documentElement.lang).toBe("ar");
      expect(window.localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBe("ar");
    });
    expect(screen.getByText("لغة المشغّل")).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: "لغة المشغّل" }));
    fireEvent.click(await screen.findByRole("option", { name: /Español/ }));

    await waitFor(() => {
      expect(document.documentElement.dir).toBe("ltr");
      expect(document.documentElement.lang).toBe("es");
      expect(screen.getByText("Idioma del iniciador")).toBeTruthy();
    });
    expect(mocked.saveSettings).toHaveBeenCalled();
  });

  it("displays overall cross-instance playtime separately from current instance playtime", async () => {
    render(<App />);
    await settled();

    expect(screen.getByText(/Total playtime/)).toBeTruthy();
    expect(screen.getAllByText(/3h/).length).toBeGreaterThan(0);
    expect(screen.getByText((_, el) => el?.className === "mh-pill" && /Instance playtime: 45m/.test(el.textContent ?? ""))).toBeTruthy();

    await goToAccounts();
    await waitFor(() => expect(screen.getByText("Across all games and instances")).toBeTruthy());
    expect(screen.getByText("Recovered unrecorded playtime from an interrupted session.")).toBeTruthy();
  });

  it("shows friend limits, Maple+ upgrade prompts, and never blocks friend requests locally", async () => {
    mocked.mapleRestoreAccount.mockResolvedValue(SIGNED_IN_MAPLE);
    mocked.mapleAccountStatus.mockResolvedValue(SIGNED_IN_MAPLE);
    mocked.mapleSocialListFriends.mockResolvedValue({
      friends: makeFriends(95),
      count: 95,
      limit: 100,
      remaining: 5,
      isUnlimited: false,
      maplePlusActive: false,
    });
    mocked.mapleSocialSendRequest.mockRejectedValue(
      new Error("Free accounts can have up to 100 friends [FRIEND_LIMIT_REACHED]"),
    );

    render(<App />);
    await settled();

    goTo("Chat");
    await waitFor(() => expect(screen.getAllByText(/95 \/ 100 friends/).length).toBeGreaterThan(0));
    expect(screen.getByText("Approaching free friend limit (95 / 100)")).toBeTruthy();

    // Verify Find -> Send request stays enabled and delegates enforcement to backend
    fireEvent.click(screen.getByRole("tab", { name: "Find players" }));
    const addInput = screen.getByLabelText("Send friend request by Minecraft username");
    fireEvent.change(addInput, { target: { value: "Notch" } });
    const addBtn = screen.getByRole("button", { name: "Send request" });
    expect((addBtn as HTMLButtonElement).disabled).toBe(false);
    fireEvent.click(addBtn);

    await waitFor(() => {
      expect(mocked.mapleSocialSendRequest).toHaveBeenCalledWith("Notch");
      expect(
        screen.getByText(/The server rejected this friend request because your account reached the free friend limit/),
      ).toBeTruthy();
    });

    const upgradeBtns = screen.getAllByRole("button", { name: "Upgrade to Maple+" });
    fireEvent.click(upgradeBtns[0]!);
    expect(mocked.openWebsite).toHaveBeenCalled();

    cleanup();
    const maplePlusAccount = {
      ...SIGNED_IN_MAPLE,
      entitlement: { maplePlus: true, tier: "plus", expiresAt: "2099-01-01T00:00:00Z", badge: "maple_plus" },
    };
    mocked.mapleRestoreAccount.mockResolvedValue(maplePlusAccount);
    mocked.mapleAccountStatus.mockResolvedValue(maplePlusAccount);
    mocked.mapleSocialListFriends.mockResolvedValue({
      friends: makeFriends(105),
      count: 105,
      limit: null,
      remaining: null,
      isUnlimited: true,
      maplePlusActive: true,
    });

    render(<App />);
    await settled();
    goTo("Chat");
    await waitFor(() => expect(screen.getAllByText(/105 friends · Unlimited with Maple\+/).length).toBeGreaterThan(0));
    expect(screen.queryByRole("button", { name: "Upgrade to Maple+" })).toBeNull();
  });

  it("filters notifications by Important vs Routine and navigates on click", () => {
    notify({
      title: "Sign-in expired",
      body: "Refresh your Microsoft session.",
      tone: "warn",
      importance: "important",
      target: { page: "accounts" },
    });
    notify({
      title: "Theme applied",
      body: "Midnight theme ready.",
      tone: "info",
      importance: "routine",
      target: { page: "settings", section: "appearance" },
    });

    const onSelectTarget = vi.fn();
    render(
      <I18nProvider initialLanguage="en">
        <NotificationBell onSelectTarget={onSelectTarget} />
      </I18nProvider>,
    );

    fireEvent.click(screen.getByRole("button", { name: /Notifications/ }));
    expect(screen.getByText("Sign-in expired")).toBeTruthy();
    expect(screen.getByText("Theme applied")).toBeTruthy();

    fireEvent.click(screen.getByRole("tab", { name: /Important/ }));
    expect(screen.getByText("Sign-in expired")).toBeTruthy();
    expect(screen.queryByText("Theme applied")).toBeNull();

    fireEvent.click(screen.getByRole("tab", { name: /Routine/ }));
    expect(screen.getByText("Theme applied")).toBeTruthy();
    expect(screen.queryByText("Sign-in expired")).toBeNull();

    fireEvent.click(screen.getByText("Theme applied"));
    expect(onSelectTarget).toHaveBeenCalledWith({ page: "settings", section: "appearance" });
  });

  it("enforces anonymous vs signed-in support rules and submits anonymous contact cleanly", async () => {
    const errSpy = vi.spyOn(console, "error").mockImplementation(() => {});
    try {
      render(<App />);
      await settled();

      goTo("Settings");
      fireEvent.click(await screen.findByRole("tab", { name: /Support/ }));

      expect(screen.getAllByText("Anonymous requests allowed").length).toBeGreaterThan(0);

      // Selecting an account-scoped category blocks submission and directs user to Accounts
      fireEvent.click(screen.getByRole("radio", { name: /Maple\+ & Shards billing/ }));
      expect(screen.getByText("Maple sign-in required for this category")).toBeTruthy();
      expect(screen.queryByRole("button", { name: "Send support request" })).toBeNull();

      // Selecting Crash help re-enables anonymous form with contact fields
      fireEvent.click(screen.getByRole("radio", { name: /Game crash & launch help/ }));
      fireEvent.change(screen.getByLabelText("Your name"), { target: { value: "Alex" } });
      fireEvent.change(screen.getByLabelText("Contact email or Discord"), { target: { value: "alex@example.com" } });
      fireEvent.change(screen.getByLabelText("Subject"), { target: { value: "Fabric launch crash" } });
      fireEvent.change(screen.getByLabelText("Details"), {
        target: { value: "Minecraft 1.21.11 exits with status 1 when opening Worlds." },
      });
      fireEvent.click(screen.getByRole("button", { name: "Send support request" }));

      expect(await screen.findByText("Website Support API awaiting publication")).toBeTruthy();
      expect(screen.getAllByText(/Reference MC-/).length).toBeGreaterThan(0);

      fireEvent.click(screen.getAllByRole("button", { name: "Open Maple Support Portal" })[0]!);
      expect(mocked.openWebsite).toHaveBeenCalled();

      const nestingWarnings = errSpy.mock.calls.filter((args) =>
        args.some((arg) => typeof arg === "string" && arg.includes("validateDOMNesting")),
      );
      expect(nestingWarnings).toEqual([]);
    } finally {
      errSpy.mockRestore();
    }
  });
});
