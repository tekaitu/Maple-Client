// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import App from "../src/App";
import { api } from "../src/api/client";
import type { AuthStatus, GameStatus, InstanceView, MapleAccountSnapshot } from "../src/api/types";
import {
  formatCosmeticKind,
  groupCosmeticsByKind,
  hasVerified3dModelAsset,
  isApprovedCosmeticAssetUrl,
  isEntitlementActive,
  isEntitlementExpired,
  isMaplePlusActive,
  isValidSha256Hex,
  normalizeMapleBadge,
  normalizeMapleBadges,
  resolveEquippedBadge,
  resolveMapleRankIdentity,
} from "../src/core/maplePlatform";
import { parseBbModel } from "../src/core/bbmodel";
import { normalizePartnerServer } from "../src/core/servers";
import { resetAppearanceCache } from "../src/hooks/useAppearance";
import { resetServerStatusCache } from "../src/hooks/useServerStatus";
import { appInfo, java17Raw, java21Raw, settingsState, systemInfo } from "./helpers/fixtures";

vi.mock("../src/api/client", async () => {
  const { createApiMock, mockErrorMessage } = await import("./helpers/mockApi");
  return { api: createApiMock(), errorMessage: mockErrorMessage };
});

const mocked = vi.mocked(api);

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
  state: "notConfigured",
  configured: false,
  savedLogin: false,
  profile: null,
  message: null,
  accounts: [],
  activeId: null,
  ...extra,
});

const instanceView = (extra: Partial<InstanceView> = {}): InstanceView => ({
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
  ...extra,
});

const gameStatus = (extra: Partial<GameStatus> = {}): GameStatus => ({
  installed: true,
  minecraft: "1.21.11",
  loader: "fabric",
  gameDir: "C:\\Users\\player\\AppData\\Roaming\\com.limitedfps.app\\game",
  running: false,
  ...extra,
});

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

describe("maplePlatform domain logic", () => {
  it("normalizes role, partner, and subscription badges with authoritative colors and fail-closed allowlist", () => {
    expect(normalizeMapleBadge("Owner")).toMatchObject({ id: "owner", label: "Owner", color: "red", colorHex: "#EF4444", tone: "role-red" });
    expect(normalizeMapleBadge("Manager")).toMatchObject({ id: "manager", label: "Manager", color: "red", colorHex: "#EF4444", tone: "role-red" });
    expect(normalizeMapleBadge("Admin")).toMatchObject({ id: "admin", label: "Admin", color: "red", colorHex: "#EF4444", tone: "role-red" });
    expect(normalizeMapleBadge("Developer")).toMatchObject({ id: "developer", label: "Developer", color: "blue", colorHex: "#3B82F6", tone: "role-blue" });
    expect(normalizeMapleBadge("Maple Team")).toMatchObject({ id: "maple_team", label: "Maple Team", color: "green", colorHex: "#22C55E", tone: "role-green" });
    expect(normalizeMapleBadge("Creator Partner")).toMatchObject({
      id: "creator_partner",
      label: "Creator Partner",
      colorHex: "#A855F7",
      variantClass: "badge-color-purple",
      tone: "partner",
    });
    expect(normalizeMapleBadge("Server Partner")).toMatchObject({
      id: "server_partner",
      label: "Server Partner",
      colorHex: "#F59E0B",
      variantClass: "badge-color-amber",
      tone: "partner",
    });
    expect(normalizeMapleBadge("maple_plus")).toMatchObject({
      id: "maple_plus",
      label: "Maple+",
      colorHex: "#E25303",
      variantClass: "badge-color-orange",
      tone: "info",
    });
    expect(normalizeMapleBadge("Maple+")).toMatchObject({
      id: "maple_plus",
      label: "Maple+",
      colorHex: "#E25303",
      variantClass: "badge-color-orange",
      tone: "info",
    });
    expect(normalizeMapleBadge("dev")).toMatchObject({ id: "developer", label: "Developer", color: "blue", colorHex: "#3B82F6", tone: "role-blue" });
    expect(normalizeMapleBadge("staff")).toMatchObject({ id: "maple_team", label: "Maple Team", color: "green", colorHex: "#22C55E", tone: "role-green" });
    expect(normalizeMapleBadge("fake_admin")).toBeNull();
    expect(normalizeMapleBadge("shards_vip")).toBeNull();

    const list = normalizeMapleBadges("admin", ["developer", "maple_team", "creator_partner", "unknown_flag"], true);
    expect(list.map((b) => b.id)).toEqual(["admin", "developer", "maple_team", "creator_partner"]);
    expect(normalizeMapleBadges("owner", ["server_partner"], false)).toEqual([]);
  });

  it("normalizes rich backend badgeDetails with priority sorting, equipped check, expiry, and spoof rejection", () => {
    const now = Date.parse("2026-12-01T00:00:00Z");
    const badges = normalizeMapleBadges(
      null,
      [],
      true,
      [
        { id: "creator_partner", name: "Creator Partner", category: "partner", colorHex: "#A855F7", colorToken: "purple", priority: 60, equipped: true },
        { id: "founder", label: "Founder", category: "earned", colorHex: "#F59E0B", colorToken: "amber", priority: 5, equipped: true, expiresAtIso: "2099-01-01T00:00:00Z" },
        { id: "hidden_badge", label: "Hidden", category: "earned", colorHex: "#22C55E", colorToken: "green", priority: 1, equipped: false },
        { id: "expired_badge", label: "Expired", category: "purchasable", colorHex: "#3B82F6", colorToken: "blue", priority: 2, equipped: true, expiresAtIso: "2020-01-01T00:00:00Z" },
        { id: "spoofed_role", label: "Fake Staff", category: "role", colorHex: "#EF4444", colorToken: "red", priority: 1, equipped: true },
      ],
      now,
    );

    expect(badges.map((b) => b.id)).toEqual(["founder", "creator_partner"]);
    expect(badges[0]).toMatchObject({ id: "founder", variantClass: "badge-color-amber" });
    expect(badges[1]).toMatchObject({ id: "creator_partner", variantClass: "badge-color-purple" });
  });

  it("enforces Maple+ expiration fail-closed", () => {
    const now = Date.parse("2026-12-01T00:00:00Z");
    expect(isEntitlementActive({ maplePlus: true, tier: "maple_plus", expiresAt: "2027-01-01T00:00:00Z", badge: "maple_plus" }, now)).toBe(true);
    expect(isEntitlementActive({ maplePlus: true, tier: "maple_plus", expiresAt: "2026-11-30T23:59:59Z", badge: "maple_plus" }, now)).toBe(false);
    expect(isEntitlementActive({ maplePlus: true, tier: "maple_plus", expiresAt: "corrupt-date", badge: "maple_plus" }, now)).toBe(false);
    expect(isMaplePlusActive(defaultMapleSnapshot({ signedIn: false, entitlement: { maplePlus: true, tier: "maple_plus", expiresAt: null, badge: "maple_plus" } }), now)).toBe(false);
    expect(isEntitlementExpired(defaultMapleSnapshot({ signedIn: true, entitlement: { maplePlus: true, tier: "maple_plus", expiresAt: "2020-01-01T00:00:00Z", badge: "maple_plus" } }), now)).toBe(true);
  });

  it("formats and groups cosmetics cleanly by kind including cloaks alias", () => {
    expect(formatCosmeticKind("cape")).toBe("Cape");
    expect(formatCosmeticKind("cloaks")).toBe("Cape");
    expect(formatCosmeticKind("wings")).toBe("Wings");
    const grouped = groupCosmeticsByKind([
      { id: "c1", kind: "cape", name: "Autumn Cape", equipped: true, textureUrl: null },
      { id: "c2", kind: "wings", name: "Frost Wings", equipped: false, textureUrl: null },
      { id: "c3", kind: "cape", name: "Maple Leaf Cape", equipped: false, textureUrl: null },
    ]);
    expect(grouped).toHaveLength(2);
    expect(grouped[0]!.items).toHaveLength(2);
    expect(grouped[1]!.label).toBe("Wings");
  });

  it("validates 3D .bbmodel cosmetic descriptors, approved CDN hosts, and SHA-256 digests", () => {
    const validSha = "a".repeat(64);
    expect(isValidSha256Hex(validSha)).toBe(true);
    expect(isValidSha256Hex("short")).toBe(false);
    expect(isValidSha256Hex("g".repeat(64))).toBe(false);

    expect(isApprovedCosmeticAssetUrl("https://cdn.mapleclient.net/models/cape.bbmodel")).toBe(true);
    expect(isApprovedCosmeticAssetUrl("https://assets.examplecdn.com/cape.bbmodel", ["assets.examplecdn.com"])).toBe(true);
    expect(isApprovedCosmeticAssetUrl("http://cdn.mapleclient.net/models/cape.bbmodel")).toBe(false);
    expect(isApprovedCosmeticAssetUrl("https://evil.example.net/cape.bbmodel", ["assets.examplecdn.com"])).toBe(false);
    expect(isApprovedCosmeticAssetUrl("https://user:pass@cdn.mapleclient.net/cape.bbmodel")).toBe(false);

    expect(
      hasVerified3dModelAsset({
        id: "cape-3d",
        kind: "cloaks",
        name: "3D Cape",
        equipped: true,
        textureUrl: null,
        modelFormat: "bbmodel",
        assetVersion: "v1",
        modelUrl: "https://cdn.mapleclient.net/models/cape-3d.bbmodel",
        modelSha256: validSha,
        textureSha256: validSha,
      }),
    ).toBe(true);
    expect(
      hasVerified3dModelAsset({
        id: "cape-bad-hash",
        kind: "cloaks",
        name: "Bad Hash Cape",
        equipped: true,
        textureUrl: null,
        modelFormat: "bbmodel",
        modelUrl: "https://cdn.mapleclient.net/models/cape.bbmodel",
        modelSha256: "not-a-sha256",
      }),
    ).toBe(false);
  });
});

describe("Maple website platform launcher integration", () => {
  beforeEach(() => {
    resetAppearanceCache();
    resetServerStatusCache();
    window.localStorage.clear();
    window.localStorage.setItem("unlimited.license", "2");
    window.localStorage.setItem("unlimited.theme", "classic");
    window.localStorage.setItem("unlimited.instance", "inst-1");
    window.localStorage.setItem("unlimited.onboarded", "true");

    mocked.getAppInfo.mockResolvedValue(appInfo);
    mocked.getSystemInfo.mockResolvedValue(systemInfo);
    mocked.loadSettings.mockResolvedValue(settingsState());
    mocked.detectJava.mockResolvedValue({ installs: [java21Raw, java17Raw], candidatesChecked: 4 });
    mocked.listGameVersions.mockResolvedValue(["1.21.11"]);
    mocked.listVersionCatalog.mockResolvedValue([{ id: "1.21.11", kind: "release", released: null, supported: true }]);
    mocked.listInstances.mockResolvedValue([instanceView()]);
    mocked.listInstanceViews.mockResolvedValue([instanceView()]);
    mocked.gameStatus.mockResolvedValue(gameStatus());
    mocked.authStatus.mockResolvedValue(authStatus());
    mocked.listMods.mockResolvedValue([]);
    mocked.playerAppearance.mockResolvedValue({
      id: "0123456789abcdef0123456789abcdef",
      name: "MaplePlayer",
      model: "classic",
      skin: "data:image/png;base64,AAAA",
      cape: null,
    });
    mocked.listProfiles.mockResolvedValue([]);
    mocked.listSkins.mockResolvedValue([]);
    mocked.curseforgeAvailable.mockResolvedValue(false);
    mocked.searchMods.mockResolvedValue({ hits: [], total: 0 });
    mocked.modVersions.mockResolvedValue([]);
    mocked.discordAvailable.mockResolvedValue(false);
    mocked.discordSetPresence.mockResolvedValue("ok");
    mocked.discordClearPresence.mockResolvedValue(undefined);
    mocked.openInstanceFolder.mockResolvedValue(undefined);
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
    mocked.serverStatus.mockResolvedValue({
      address: "play.example.net",
      online: true,
      latencyMs: 24,
      version: "1.21.11",
      playersOnline: 10,
      playersMax: 100,
      motd: null,
      icon: null,
      error: null,
    });
    mocked.resolveServerIdentity.mockResolvedValue(null);
    mocked.onGameProgress.mockResolvedValue(() => {});
    mocked.onGameExited.mockResolvedValue(() => {});
    mocked.onGameServerChanged.mockResolvedValue(() => {});
    mocked.onJavaInstallProgress.mockResolvedValue(() => {});
    mocked.onAuthDeviceCode.mockResolvedValue(() => {});
    mocked.getPlaytimeStats.mockResolvedValue({
      totalMs: 0,
      totalSessions: 0,
      activeInstances: 1,
      playedInstances: 0,
      archivedMs: 0,
    });
    mocked.accountCapes.mockResolvedValue([]);
    mocked.listResourcePacks.mockResolvedValue([]);
    mocked.mapleCoreStatus.mockResolvedValue({
      bundled: true,
      installed: true,
      verified: true,
      compatible: true,
      fabricApiPresent: true,
      modId: "maple_core",
      version: "0.4.0",
      minecraftRange: ">=1.21.11",
      sha256: "abc",
      status: "ready",
      message: "Ready",
    });
    mocked.perfPackStatus.mockResolvedValue({
      minecraft: "1.21.11",
      fabric: true,
      loaderVersion: "0.17.0",
      javaMajor: 21,
      supported: true,
      managedMods: [],
      installedCount: 0,
      message: "Empty",
    });

    const snap = defaultMapleSnapshot();
    mocked.mapleAccountStatus.mockResolvedValue(snap);
    mocked.mapleRestoreAccount.mockResolvedValue(snap);
    mocked.mapleSignInWithMinecraft.mockResolvedValue(snap);
    mocked.maplePkceSignIn.mockResolvedValue(snap);
    mocked.maplePkceCancel.mockResolvedValue(true);
    mocked.mapleSignIn.mockResolvedValue(snap);
    mocked.mapleSignOut.mockResolvedValue(snap);
    mocked.mapleSyncAccount.mockResolvedValue(snap);
    mocked.mapleVerifyMinecraft.mockResolvedValue(snap);
    mocked.mapleStartDiscordLink.mockResolvedValue("https://mapleclient.net/discord");
    mocked.mapleTransactions.mockResolvedValue([]);
    mocked.mapleSessions.mockResolvedValue([]);
    mocked.mapleRevokeSession.mockResolvedValue(1);
    mocked.mapleRefreshCosmetics.mockResolvedValue(snap);
    mocked.mapleEquipCosmetic.mockResolvedValue(snap);
    mocked.mapleSyncSettings.mockResolvedValue(snap);
  });

  afterEach(() => {
    cleanup();
    vi.clearAllMocks();
  });

  it("Scenario A & C: displays separated identity, permanent rank leaf, single equipped badge, and toggles/refreshes cosmetics", async () => {
    const initialSnap = defaultMapleSnapshot({
      signedIn: true,
      accountId: "maple-acct-99",
      username: "MapleDev",
      minecraftUuid: "0123456789abcdef0123456789abcdef",
      minecraftVerified: true,
      verifiedBadge: true,
      role: "developer",
      badges: ["owner", "maple_team", "spoofed_godmode"],
      badgeDetails: [
        {
          id: "creator_partner",
          label: "Creator Partner",
          category: "partner",
          colorHex: "#A855F7",
          equipped: true,
        },
      ],
      entitlement: { maplePlus: true, tier: "maple_plus", expiresAt: "2099-01-01T00:00:00Z", badge: "maple_plus" },
      shardsBalance: 420,
      pendingShardsBalance: 35,
      cosmetics: [
        { id: "cape-autumn", kind: "cape", name: "Autumn Cape", equipped: false, textureUrl: null },
        { id: "wings-frost", kind: "wings", name: "Frost Wings", equipped: true, textureUrl: null },
      ],
    });
    const equippedSnap = defaultMapleSnapshot({
      ...initialSnap,
      cosmetics: [
        { id: "cape-autumn", kind: "cape", name: "Autumn Cape", equipped: true, textureUrl: null },
        { id: "wings-frost", kind: "wings", name: "Frost Wings", equipped: true, textureUrl: null },
      ],
    });
    const refreshedSnap = defaultMapleSnapshot({
      ...equippedSnap,
      cosmetics: [
        ...equippedSnap.cosmetics,
        { id: "cloak-ember", kind: "cloaks", name: "Ember Cloak", equipped: false, textureUrl: null },
      ],
    });
    mocked.mapleRestoreAccount.mockResolvedValue(initialSnap);
    mocked.mapleEquipCosmetic.mockResolvedValue(equippedSnap);
    mocked.mapleRefreshCosmetics.mockResolvedValue(refreshedSnap);

    render(<App />);
    await settled();
    await goToAccounts();

    expect(await screen.findByText("MapleDev")).toBeTruthy();
    expect(screen.getByText("maple-acct-99")).toBeTruthy();
    expect(screen.getByText(/01234567-89ab-cdef-0123-456789abcdef/)).toBeTruthy();
    // Visible Shards UI must be completely hidden.
    expect(screen.queryByText(/pending/i)).toBeNull();
    expect(screen.queryByText(/Shards/i)).toBeNull();

    // Permanent pre-name Development rank leaf + separated equipped post-name Badge; spoofed/rank strings excluded.
    const leafImg = screen.getByRole("img", { name: "Development" }) as HTMLImageElement;
    expect(leafImg.getAttribute("src")).toContain("/assets/ranks/development.png");
    expect(screen.getByText("Development")).toBeTruthy();
    expect(screen.getAllByText("Creator Partner").length).toBeGreaterThan(0);
    expect(screen.queryByText(/spoofed_godmode/i)).toBeNull();

    // Equip cosmetic on Accounts page and confirm state updates.
    const cosmeticEquipButtons = screen
      .getAllByRole("button", { name: "Equip" })
      .filter((btn) => btn.closest(".maple-cosmetics"));
    expect(cosmeticEquipButtons).toHaveLength(1);
    fireEvent.click(cosmeticEquipButtons[0]!);
    await waitFor(() => expect(mocked.mapleEquipCosmetic).toHaveBeenCalledWith("cape-autumn", true));
    await waitFor(() =>
      expect(
        screen.getAllByRole("button", { name: "Unequip" }).filter((btn) => btn.closest(".maple-cosmetics")),
      ).toHaveLength(2),
    );

    // Refresh cosmetics from server and verify new cloak appears on Skins page.
    fireEvent.click(screen.getByRole("button", { name: "Refresh cosmetics" }));
    await waitFor(() => expect(mocked.mapleRefreshCosmetics).toHaveBeenCalledTimes(1));

    goTo("Skins");
    expect((await screen.findAllByText("Autumn Cape")).length).toBeGreaterThan(0);
    expect(screen.getAllByText("Frost Wings").length).toBeGreaterThan(0);
    expect(screen.getAllByText("Ember Cloak").length).toBeGreaterThan(0);
  });

  it("Scenario A2: supports 1-click Microsoft account token exchange when Microsoft session is signed in", async () => {
    const msProfile = { id: "0123456789abcdef0123456789abcdef", name: "MaplePlayer", ownsMinecraft: true };
    mocked.authStatus.mockResolvedValue(
      authStatus({
        state: "signedIn",
        configured: true,
        savedLogin: true,
        profile: msProfile,
        accounts: [msProfile],
        activeId: msProfile.id,
      }),
    );
    mocked.mapleSignInWithMinecraft.mockResolvedValueOnce(
      defaultMapleSnapshot({
        signedIn: true,
        accountId: "maple-acct-mc",
        username: "MaplePlayer",
        minecraftUuid: msProfile.id,
        minecraftVerified: true,
        verifiedBadge: true,
      }),
    );

    render(<App />);
    await settled();
    await goToAccounts();

    const connectMcBtn = await screen.findByRole("button", { name: "Connect with Microsoft account" });
    expect((connectMcBtn as HTMLButtonElement).disabled).toBe(false);
    fireEvent.click(connectMcBtn);
    await waitFor(() => expect(mocked.mapleSignInWithMinecraft).toHaveBeenCalledTimes(1));
    expect(await screen.findByText("maple-acct-mc")).toBeTruthy();
  });

  it("Scenario B: treats expired Maple+ timestamps fail-closed across UI", async () => {
    const expiredSnap = defaultMapleSnapshot({
      signedIn: true,
      accountId: "maple-exp-1",
      username: "ExpiredUser",
      entitlement: {
        maplePlus: true,
        tier: "maple_plus",
        expiresAt: "2020-01-01T00:00:00Z",
        badge: "maple_plus",
      },
    });
    mocked.mapleRestoreAccount.mockResolvedValue(expiredSnap);

    render(<App />);
    await settled();
    await goToAccounts();

    expect(await screen.findByText("Expired (2020-01-01T00:00:00Z)")).toBeTruthy();
    const sidebarBtn = screen.getByRole("button", { name: "Maple+" });
    expect(sidebarBtn.className).not.toContain("is-plus");
  });

  it("Scenario D & E: manages active sessions, Discord 409 link-required notices, deduplicates syncs, and clears state on sign-out", async () => {
    const activeSnap = defaultMapleSnapshot({
      signedIn: true,
      accountId: "maple-acct-5",
      username: "SyncTester",
      shardsBalance: 150,
    });
    mocked.mapleRestoreAccount.mockResolvedValue(activeSnap);
    mocked.mapleSessions
      .mockResolvedValueOnce([
        {
          id: "sess-1",
          familyId: "fam-1",
          deviceLabel: "Maple Launcher",
          tokenScope: "launcher:full",
          createdAtIso: "2026-12-01T00:00:00Z",
          lastSeenAtIso: "2026-12-11T09:00:00Z",
          accessExpiresAtIso: "2026-12-11T10:00:00Z",
          refreshExpiresAtIso: "2027-01-11T00:00:00Z",
          current: true,
        },
        {
          id: "sess-2",
          familyId: "fam-2",
          deviceLabel: "Old Laptop",
          tokenScope: "launcher:full",
          createdAtIso: "2026-11-01T00:00:00Z",
          lastSeenAtIso: "2026-11-15T09:00:00Z",
          accessExpiresAtIso: "2026-11-15T10:00:00Z",
          refreshExpiresAtIso: "2026-12-15T00:00:00Z",
          current: false,
        },
      ])
      .mockResolvedValueOnce([
        {
          id: "sess-1",
          familyId: "fam-1",
          deviceLabel: "Maple Launcher",
          tokenScope: "launcher:full",
          createdAtIso: "2026-12-01T00:00:00Z",
          lastSeenAtIso: "2026-12-11T09:00:00Z",
          accessExpiresAtIso: "2026-12-11T10:00:00Z",
          refreshExpiresAtIso: "2027-01-11T00:00:00Z",
          current: true,
        },
      ]);

    let resolveSync!: (v: MapleAccountSnapshot) => void;
    mocked.mapleSyncAccount.mockImplementation(
      () =>
        new Promise((resolve) => {
          resolveSync = resolve;
        }),
    );

    render(<App />);
    await settled();
    await goToAccounts();

    const syncBtn = await screen.findByRole("button", { name: "Sync account" });
    fireEvent.click(syncBtn);
    fireEvent.click(syncBtn);
    expect(mocked.mapleSyncAccount).toHaveBeenCalledTimes(1);

    await act(async () => {
      resolveSync(activeSnap);
    });

    // Active sessions view + individual remote session revoke.
    fireEvent.click(screen.getByRole("button", { name: "Active sessions" }));
    expect(await screen.findByText("Old Laptop")).toBeTruthy();
    fireEvent.click(screen.getAllByRole("button", { name: "Revoke" })[1]!);
    await waitFor(() => expect(mocked.mapleRevokeSession).toHaveBeenCalledWith("sess-2"));
    await waitFor(() => expect(screen.queryByText("Old Laptop")).toBeNull());

    // Discord 409 link-required error surfaced clearly without crashing.
    mocked.mapleStartDiscordLink.mockRejectedValueOnce(
      new Error("Link a Maple website account first before connecting Discord."),
    );
    fireEvent.click(screen.getByRole("button", { name: "Link Discord" }));
    expect(await screen.findByText(/Link a Maple website account first/i)).toBeTruthy();

    // Visible Shards UI must remain completely absent.
    expect(screen.queryByRole("button", { name: "Shards history" })).toBeNull();

    // Sign out clears session cleanly back to sign-in prompt.
    mocked.mapleSignOut.mockResolvedValueOnce(defaultMapleSnapshot());
    fireEvent.click(screen.getByRole("button", { name: "Disconnect" }));
    expect(await screen.findByRole("button", { name: "Connect Maple account" })).toBeTruthy();
  });

  it("Scenario F: renders Mod read-only sessions cleanly and resets UI when revoking the current launcher session", async () => {
    const activeSnap = defaultMapleSnapshot({
      signedIn: true,
      accountId: "maple-acct-6",
      username: "SessionTester",
    });
    mocked.mapleRestoreAccount.mockResolvedValue(activeSnap);
    mocked.mapleSessions.mockResolvedValueOnce([
      {
        id: "sess-current",
        familyId: "fam-cur",
        deviceLabel: "Maple Launcher",
        tokenScope: "launcher:full",
        createdAtIso: "2026-12-01T00:00:00Z",
        lastSeenAtIso: "2026-12-11T09:00:00Z",
        accessExpiresAtIso: "2026-12-11T10:00:00Z",
        refreshExpiresAtIso: "2027-01-11T00:00:00Z",
        current: true,
      },
      {
        id: "sess-mod",
        familyId: "fam-mod",
        deviceLabel: "Maple Fabric Mod",
        tokenScope: "mod:read",
        createdAtIso: "2026-12-11T09:00:00Z",
        lastSeenAtIso: "2026-12-11T09:05:00Z",
        accessExpiresAtIso: "2026-12-11T09:20:00Z",
        refreshExpiresAtIso: "2026-12-11T09:20:00Z",
        current: false,
      },
    ]);
    mocked.mapleAccountStatus.mockResolvedValueOnce(
      defaultMapleSnapshot({ signedIn: false, message: "This device session was revoked." }),
    );

    render(<App />);
    await settled();
    await goToAccounts();

    fireEvent.click(await screen.findByRole("button", { name: "Active sessions" }));
    expect(await screen.findByText("Maple Fabric Mod")).toBeTruthy();
    expect(screen.getByText("Mod session")).toBeTruthy();
    expect(screen.getByText("This device")).toBeTruthy();

    fireEvent.click(screen.getAllByRole("button", { name: "Revoke" })[0]!);
    await waitFor(() => expect(mocked.mapleRevokeSession).toHaveBeenCalledWith("sess-current"));
    expect(await screen.findByRole("button", { name: "Connect Maple account" })).toBeTruthy();
  });

  it("enforces permanent pre-name rank identity, +Maple non-staff boundary, and max 1 equipped post-name badge", async () => {
    const plusRank = resolveMapleRankIdentity({
      signedIn: true,
      role: "member",
      entitlement: { maplePlus: true, tier: "maple_plus", expiresAt: "2099-01-01T00:00:00Z", badge: "maple_plus" },
    });
    expect(plusRank.key).toBe("maple_plus");
    expect(plusRank.leafHex).toBe("#956D00");
    expect(plusRank.isStaff).toBe(false);

    const adminRank = resolveMapleRankIdentity({
      signedIn: true,
      role: "admin",
      entitlement: { maplePlus: true, tier: "maple_plus", expiresAt: "2099-01-01T00:00:00Z", badge: "maple_plus" },
    });
    expect(adminRank.key).toBe("admin");
    expect(adminRank.isStaff).toBe(true);

    const signedOutRank = resolveMapleRankIdentity({
      signedIn: false,
      role: "admin",
      entitlement: { maplePlus: true, tier: "maple_plus", expiresAt: "2099-01-01T00:00:00Z", badge: "maple_plus" },
    });
    expect(signedOutRank.key).toBe("regular");
    expect(signedOutRank.isStaff).toBe(false);

    // Only 1 equipped non-rank badge may resolve; insecure HTTP iconUrl is stripped.
    const eq = resolveEquippedBadge(
      defaultMapleSnapshot({
        signedIn: true,
        role: "admin",
        badgeDetails: [
          {
            id: "admin",
            label: "Admin",
            category: "role",
            equipped: true,
            iconUrl: "https://mapleclient.net/admin.png",
          },
          {
            id: "partner_hypixel",
            label: "Partner Crown",
            category: "partner",
            equipped: true,
            iconUrl: "http://insecure.example/icon.png",
            partnerId: "partner-1",
          },
          {
            id: "event_two",
            label: "Second Badge",
            category: "event",
            equipped: true,
            iconUrl: "https://mapleclient.net/ev.png",
          },
        ],
      }),
    );
    expect(eq?.id).toBe("partner_hypixel");
    expect(eq?.iconUrl).toBeNull();

    // Test equipBadge wiring in Accounts UI.
    const snap = defaultMapleSnapshot({
      signedIn: true,
      accountId: "maple-acct-eq",
      username: "BadgeUser",
      badgeDetails: [
        { id: "event_cup", label: "Event Cup", category: "event", equipped: false },
      ],
    });
    mocked.mapleRestoreAccount.mockResolvedValue(snap);
    mocked.mapleEquipBadge.mockResolvedValue(
      defaultMapleSnapshot({
        ...snap,
        badgeDetails: [{ id: "event_cup", label: "Event Cup", category: "event", equipped: true }],
      }),
    );

    render(<App />);
    await settled();
    await goToAccounts();
    fireEvent.click(await screen.findByRole("button", { name: "Equip" }));
    await waitFor(() => expect(mocked.mapleEquipBadge).toHaveBeenCalledWith("event_cup"));
    expect(await screen.findByRole("button", { name: "Unequip" })).toBeTruthy();
  });

  it("renders backend-driven partner servers cleanly, sanitizes non-HTTPS URLs, and reports participation on join", async () => {
    const normalized = normalizePartnerServer({
      id: "srv-alpha",
      name: "Alpha Realm",
      address: "play.alpharealm.net",
      description: "Official Maple Partner Arena",
      bannerUrl: "http://insecure.example/banner.png",
      logoUrl: "https://cdn.mapleclient.net/alpha.png",
      websiteUrl: "javascript:alert(1)",
      discordUrl: "https://discord.gg/alpha",
      partnerTag: "Official Partner",
      featured: true,
      tags: ["PvP", "Minigames"],
    });
    expect(normalized).not.toBeNull();
    expect(normalized?.bannerUrl).toBeNull();
    expect(normalized?.websiteUrl).toBeNull();
    expect(normalized?.logoUrl).toBe("https://cdn.mapleclient.net/alpha.png");
    expect(normalized?.discordUrl).toBe("https://discord.gg/alpha");

    mocked.fetchPartnerServers.mockResolvedValueOnce([
      {
        id: "srv-alpha",
        name: "Alpha Realm",
        address: "play.alpharealm.net",
        description: "Official Maple Partner Arena",
        logoUrl: null,
        bannerUrl: null,
        websiteUrl: null,
        discordUrl: null,
        partnerTag: "Official Partner",
        featured: true,
        tags: ["PvP"],
      },
    ]);
    mocked.mapleRestoreAccount.mockResolvedValue(
      defaultMapleSnapshot({ signedIn: true, accountId: "acct-p", username: "PartnerJoiner" }),
    );
    mocked.mapleReportPartnerParticipation.mockResolvedValue(
      defaultMapleSnapshot({ signedIn: true, accountId: "acct-p", username: "PartnerJoiner" }),
    );
    mocked.listInstanceViews.mockResolvedValue([
      instanceView({ id: "inst-1", name: "Maple 1.21.11", minecraft: "1.21.11", loader: "fabric" }),
    ]);
    mocked.gameStatus.mockResolvedValue(gameStatus({ installed: true, loader: "0.17.0" }));
    mocked.authStatus.mockResolvedValue(
      authStatus({
        state: "signedIn",
        configured: true,
        savedLogin: true,
        profile: { id: "0123456789abcdef0123456789abcdef", name: "Steve", ownsMinecraft: true },
        accounts: [{ id: "0123456789abcdef0123456789abcdef", name: "Steve" }],
        activeId: "0123456789abcdef0123456789abcdef",
      }),
    );

    window.localStorage.setItem("unlimited.onboarded", "true");
    window.localStorage.setItem("unlimited.theme", "classic");
    render(<App />);
    await settled();
    goTo("Servers");
    expect(await screen.findByRole("heading", { name: "Alpha Realm" })).toBeTruthy();
    expect(screen.getByText("Official Partner")).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: "Join server" }));
    await waitFor(() =>
      expect(mocked.mapleReportPartnerParticipation).toHaveBeenCalledWith("srv-alpha"),
    );
  });

  it("parses .bbmodel geometry and renders Owned/Catalog cosmetic tabs with category filters and details", async () => {
    const parsed = parseBbModel(
      JSON.stringify({
        name: "Autumn Wings",
        resolution: { width: 64, height: 64 },
        elements: [
          {
            uuid: "el-1",
            name: "wing_left",
            from: [0, 8, 2],
            to: [8, 20, 3],
            origin: [0, 14, 2],
            rotation: [0, 15, 0],
            faces: {
              north: { uv: [0, 0, 8, 12] },
              south: { uv: [8, 0, 16, 12] },
            },
          },
        ],
        outliner: [{ uuid: "grp-1", name: "wings", origin: [0, 16, 0], children: ["el-1"] }],
      }),
      "wings",
    );
    expect(parsed).not.toBeNull();
    expect(parsed?.cubeCount).toBe(1);
    expect(parsed?.groups[0]?.limb).toBe("body");

    mocked.mapleRestoreAccount.mockResolvedValue(
      defaultMapleSnapshot({
        signedIn: true,
        accountId: "acct-cos",
        username: "CosTester",
        cosmetics: [
          {
            id: "wing-1",
            name: "Maple Ember Wings",
            kind: "wings",
            owned: true,
            equipped: false,
            textureUrl: null,
            modelFormat: "bbmodel",
            modelUrl: "https://cdn.mapleclient.net/wings.bbmodel",
            modelSha256: "a".repeat(64),
          },
          {
            id: "hat-catalog",
            name: "Crown of Leaves",
            kind: "hat",
            owned: false,
            equipped: false,
            textureUrl: null,
            modelFormat: "bbmodel",
          },
        ],
      }),
    );

    window.localStorage.setItem("unlimited.onboarded", "true");
    window.localStorage.setItem("unlimited.theme", "classic");
    render(<App />);
    await settled();
    goTo("Skins");
    expect((await screen.findAllByText("Maple Ember Wings")).length).toBeGreaterThan(0);

    fireEvent.click(screen.getByRole("tab", { name: /Catalog/i }));
    expect((await screen.findAllByText("Crown of Leaves")).length).toBeGreaterThan(0);

    // Filter to Hats & inspect details
    fireEvent.click(screen.getByRole("button", { name: "Hats" }));
    expect(screen.getAllByText("Crown of Leaves").length).toBeGreaterThan(0);
    expect(screen.queryByText("Maple Ember Wings")).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Inspect Crown of Leaves" }));
    expect(await screen.findByText("Catalog preview")).toBeTruthy();
    expect(screen.getByRole("button", { name: /Previewing|Preview on character/i })).toBeTruthy();
  });
});
