// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import App from "../src/App";
import { api } from "../src/api/client";
import { resetAppearanceCache } from "../src/hooks/useAppearance";
import { resetServerStatusCache } from "../src/hooks/useServerStatus";
import type { AuthStatus, GameStatus, InstanceView } from "../src/api/types";
import { appInfo, java17Raw, java21Raw, settingsState, systemInfo } from "./helpers/fixtures";

vi.mock("../src/api/client", async () => {
  const { createApiMock, mockErrorMessage } = await import("./helpers/mockApi");
  return { api: createApiMock(), errorMessage: mockErrorMessage };
});

const mocked = vi.mocked(api);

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
  modCount: 2,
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

async function settled() {
  await waitFor(() => expect(mocked.detectJava).toHaveBeenCalled());
  await waitFor(() => expect(mocked.gameStatus).toHaveBeenCalled());
  await act(async () => {});
}

beforeEach(() => {
  resetAppearanceCache();
  resetServerStatusCache();
  window.localStorage.clear();
  window.localStorage.setItem("unlimited.license", "2");
  window.localStorage.setItem("unlimited.theme", "classic");
  window.localStorage.setItem("unlimited.instance", "inst-1");

  mocked.getAppInfo.mockResolvedValue(appInfo);
  mocked.getSystemInfo.mockResolvedValue(systemInfo);
  mocked.loadSettings.mockResolvedValue(settingsState());
  mocked.detectJava.mockResolvedValue({ installs: [java21Raw, java17Raw], candidatesChecked: 5 });
  mocked.listGameVersions.mockResolvedValue(["1.21.11", "1.20.6", "1.8.9"]);
  mocked.listVersionCatalog.mockResolvedValue([
    { id: "1.21.11", kind: "release", released: null, supported: true },
    { id: "1.20.6", kind: "release", released: null, supported: true },
    { id: "1.8.9", kind: "release", released: null, supported: true },
  ]);
  mocked.listInstances.mockResolvedValue([instanceView()]);
  mocked.listInstanceViews.mockResolvedValue([instanceView()]);
  mocked.gameStatus.mockResolvedValue(gameStatus());
  mocked.authStatus.mockResolvedValue(authStatus());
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
  mocked.checkForUpdates.mockResolvedValue({
    current: "0.3.3",
    latest: "0.3.3",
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
    version: "1.21.4",
    playersOnline: 120,
    playersMax: 500,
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
    version: "0.3.3",
    minecraftRange: ">=1.21.11",
    sha256: "deadbeef1234567890abcdef",
    status: "ready",
    message: "Maple Core is verified and protected.",
  });
  mocked.perfPackStatus.mockResolvedValue({
    minecraft: "1.21.11",
    fabric: true,
    loaderVersion: "0.17.0",
    javaMajor: 21,
    supported: true,
    managedMods: [],
    installedCount: 0,
    message: "No optional performance mods are installed.",
  });
  const defaultMapleSnapshot = {
    signedIn: false,
    websiteUrl: "https://mapleclient.net",
    accountId: null,
    username: null,
    minecraftUuid: null,
    minecraftVerified: false,
    verifiedBadge: false,
    role: null,
    discord: { linked: false, discordId: null, username: null, linkedAt: null },
    entitlement: { maplePlus: false, tier: "free" as const, expiresAt: null, badge: "none" },
    shardsBalance: 0,
    cosmetics: [],
    syncedSettings: null,
    syncedAt: null,
    message: null,
  };
  mocked.mapleRestoreAccount.mockResolvedValue(defaultMapleSnapshot);
  mocked.mapleAccountStatus.mockResolvedValue(defaultMapleSnapshot);
  mocked.playerAppearance.mockResolvedValue({
    id: "0123456789abcdef0123456789abcdef",
    name: "Steve",
    model: "classic",
    skin: "data:image/png;base64,AAAA",
    cape: null,
  });
});

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("Desktop app functionality", () => {
  it("opens the Command Palette with Ctrl+K, searches pages/settings, and navigates on Enter", async () => {
    render(<App />);
    await settled();

    expect(screen.queryByRole("dialog", { name: "Quick jump" })).toBeNull();
    fireEvent.keyDown(window, { key: "k", ctrlKey: true });

    const dialog = await screen.findByRole("dialog", { name: "Quick jump" });
    const input = within(dialog).getByLabelText("Search instances, presets, servers, snapshots, settings, actions…");
    fireEvent.change(input, { target: { value: "Diagnostics" } });

    expect(within(dialog).getByRole("option", { name: /Diagnostics/ })).toBeTruthy();
    fireEvent.keyDown(window, { key: "Enter" });

    expect(screen.queryByRole("dialog", { name: "Quick jump" })).toBeNull();
    expect(await screen.findByRole("heading", { name: "Diagnostics" })).toBeTruthy();
  });

  it("filters Settings sections from the sidebar search box and copies the settings path", async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, "clipboard", { configurable: true, value: { writeText } });

    render(<App />);
    await settled();

    goTo("Settings");
    const filter = await screen.findByLabelText("Filter settings sections");
    fireEvent.change(filter, { target: { value: "memory" } });

    const nav = screen.getByRole("tablist", { name: "Settings sections" });
    expect(within(nav).getByRole("tab", { name: "Memory and RAM" })).toBeTruthy();
    expect(within(nav).queryByRole("tab", { name: "Appearance" })).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Clear settings filter" }));
    expect(within(nav).getByRole("tab", { name: "Appearance" })).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: "Copy path" }));
    expect(writeText).toHaveBeenCalledWith(settingsState().filePath);

    fireEvent.click(within(nav).getByRole("tab", { name: "Keybinds" }));
    expect(screen.getByText("Quick jump (Command Palette)")).toBeTruthy();
  });

  it("shows partnered servers only on Servers even when recent servers exist", async () => {
    window.localStorage.setItem(
      "maple.recentServers.v1",
      JSON.stringify([
        {
          address: "play.hypixel.net",
          lastJoinedAt: Date.now() - 120_000,
          lastLeftAt: Date.now() - 60_000,
          instanceId: "inst-1",
          instanceName: "Main Fabric",
          minecraft: "1.21.11",
        },
      ]),
    );

    render(<App />);
    await settled();

    goTo("Servers");
    expect(screen.queryByRole("textbox", { name: "Direct connect" })).toBeNull();
    expect(screen.queryByRole("heading", { name: "Latest servers" })).toBeNull();
    expect(screen.queryByText("play.hypixel.net")).toBeNull();
    expect(await screen.findByText("No partnered servers yet")).toBeTruthy();
  });

  it("filters version families and exposes folder/settings actions on Versions", async () => {
    render(<App />);
    await settled();

    goTo("Versions");
    await screen.findByRole("button", { name: "Minecraft 1.8" }, { timeout: 5000 });

    fireEvent.click(screen.getByRole("radio", { name: "Classic" }));
    expect(screen.getByRole("button", { name: "Minecraft 1.8" })).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Minecraft 1.21" })).toBeNull();

    fireEvent.click(screen.getByRole("radio", { name: "Installed" }));
    expect(screen.getByRole("button", { name: "Minecraft 1.21" })).toBeTruthy();

    const openFolderBtn = screen.getAllByRole("button", { name: "Open folder" }).find((el) => el.closest(".vx-rail"));
    expect(openFolderBtn).toBeTruthy();
    fireEvent.click(openFolderBtn!);
    await waitFor(() => expect(mocked.openInstanceFolder).toHaveBeenCalledWith("inst-1"));
  });

  it("supports Enable all and Disable all batch actions in Mods", async () => {
    mocked.listMods.mockResolvedValue([
      { fileName: "sodium.jar", size: 1024, enabled: true, name: "Sodium", version: "0.6.0", id: "sodium" },
      { fileName: "lithium.jar.disabled", size: 1024, enabled: false, name: "Lithium", version: "0.14.0", id: "lithium" },
    ]);
    mocked.setModEnabled.mockResolvedValue("ok");

    render(<App />);
    await settled();

    goTo("Mods");
    expect(screen.queryByLabelText("Built-in Maple Core module")).toBeNull();
    expect(screen.queryByText("Always active")).toBeNull();
    expect(screen.queryByText("Protected")).toBeNull();

    const enableAll = await screen.findByRole("button", { name: "Enable all" });
    fireEvent.click(enableAll);

    await waitFor(() => expect(mocked.setModEnabled).toHaveBeenCalledWith("1.21.11", "lithium.jar.disabled", true, "inst-1"));
  });

  it("ranks mods starting with the typed prefix ahead of higher-download substring hits", async () => {
    mocked.searchMods.mockResolvedValue({
      hits: [
        {
          provider: "modrinth",
          id: "rso",
          title: "Reese's Sodium Options",
          description: "Options menu",
          author: "FlashyReese",
          downloads: 9_000_000,
          iconUrl: null,
          pageUrl: "https://modrinth.com/mod/reeses-sodium-options",
        },
        {
          provider: "modrinth",
          id: "sodium-extra",
          title: "Sodium Extra",
          description: "Extra features",
          author: "FlashyReese",
          downloads: 4_000_000,
          iconUrl: null,
          pageUrl: "https://modrinth.com/mod/sodium-extra",
        },
        {
          provider: "modrinth",
          id: "sodium",
          title: "Sodium",
          description: "Fast renderer",
          author: "jellysquid3",
          downloads: 2_000_000,
          iconUrl: null,
          pageUrl: "https://modrinth.com/mod/sodium",
        },
      ],
      total: 3,
    });

    render(<App />);
    await settled();
    goTo("Mods");
    fireEvent.click((await screen.findAllByRole("button", { name: "Browse mods" }))[0]);

    const searchInput = await screen.findByLabelText("Search mods");
    fireEvent.change(searchInput, { target: { value: "sod" } });
    fireEvent.submit(screen.getByRole("search"));

    await waitFor(() => expect(mocked.searchMods).toHaveBeenLastCalledWith("modrinth", "sod", "1.21.11", 0));
    const headings = Array.from(document.querySelectorAll(".ml-grid .ml-card h3")).map((h) => h.textContent);
    expect(headings).toEqual(["Sodium Extra", "Sodium", "Reese's Sodium Options"]);
  });

  it("sets offline player names inline and omits UUID clutter on Accounts", async () => {
    mocked.authStatus.mockResolvedValue(
      authStatus({
        state: "signedIn",
        configured: true,
        profile: { id: "0123456789abcdef0123456789abcdef", name: "Steve", ownsMinecraft: true },
        accounts: [{ id: "0123456789abcdef0123456789abcdef", name: "Steve" }],
        activeId: "0123456789abcdef0123456789abcdef",
      }),
    );

    render(<App />);
    await settled();

    fireEvent.click(screen.getByRole("button", { name: "Account" }));
    fireEvent.click(await screen.findByRole("button", { name: "Manage accounts" }));

    expect(await screen.findByLabelText("Offline player name")).toBeTruthy();
    expect(screen.queryByRole("button", { name: /Copy Minecraft UUID/i })).toBeNull();
    expect(screen.queryByText("Minecraft UUID")).toBeNull();

    const offlineInput = screen.getByLabelText("Offline player name");
    fireEvent.change(offlineInput, { target: { value: "MapleTester" } });
    fireEvent.click(screen.getByRole("button", { name: "Use offline name" }));

    expect(window.localStorage.getItem("unlimited.playMode")).toBe("offline");
    expect(window.localStorage.getItem("unlimited.username")).toBe("MapleTester");
  });

  it("downloads diagnostics report text and navigates from About tools", async () => {
    const createObjectURL = vi.fn(() => "blob:report");
    const revokeObjectURL = vi.fn();
    const URLConstructor = globalThis.URL;
    vi.stubGlobal("URL", Object.assign(class extends URLConstructor {}, { createObjectURL, revokeObjectURL }));
    const clickSpy = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});

    render(<App />);
    await settled();

    fireEvent.keyDown(window, { key: "k", ctrlKey: true });
    const dialog = await screen.findByRole("dialog", { name: "Quick jump" });
    const paletteInput = within(dialog).getByLabelText("Search instances, presets, servers, snapshots, settings, actions…");
    fireEvent.change(paletteInput, { target: { value: "About" } });
    fireEvent.keyDown(window, { key: "Enter" });
    fireEvent.click(await screen.findByRole("button", { name: "Open diagnostics" }));

    const downloadBtn = await screen.findByRole("button", { name: "Download .txt" });
    fireEvent.click(downloadBtn);
    expect(createObjectURL).toHaveBeenCalled();
    expect(clickSpy).toHaveBeenCalled();
    expect(revokeObjectURL).toHaveBeenCalledWith("blob:report");
  });

  it("hides the recent server widget on Home when no recent server exists", async () => {
    window.localStorage.removeItem("maple.recentServers.v1");

    render(<App />);
    await settled();

    expect(screen.queryByRole("region", { name: "Recent server" })).toBeNull();
  });

  it("shows recent servers on Home, pins two ahead of newer visits, joins, and removes entries", async () => {
    const now = Date.now();
    window.localStorage.setItem(
      "maple.recentServers.v1",
      JSON.stringify([
        {
          address: "play.maple-smp.net",
          lastJoinedAt: now - 120_000,
          lastLeftAt: now - 45_000,
          instanceId: "inst-1",
          instanceName: "Main Fabric",
          minecraft: "1.21.11",
        },
        {
          address: "play.second-server.net",
          lastJoinedAt: now - 240_000,
          lastLeftAt: now - 180_000,
          instanceId: "inst-1",
          instanceName: "Main Fabric",
          minecraft: "1.21.11",
        },
        {
          address: "play.third-oldest.net",
          lastJoinedAt: now - 360_000,
          lastLeftAt: now - 300_000,
          instanceId: "inst-1",
          instanceName: "Main Fabric",
          minecraft: "1.21.11",
        },
      ]),
    );

    mocked.serverStatus.mockImplementation(async (address: string) => {
      if (address === "play.maple-smp.net") {
        return {
          address: "play.maple-smp.net",
          online: true,
          latencyMs: 19,
          version: "Paper 1.21.11",
          playersOnline: 84,
          playersMax: 250,
          motd: "§6Maple SMP §7— Autumn Season §8| §9Join our Discord: discord.gg/maple",
          icon: "data:image/png;base64,iVBORw0KGgo=",
          error: null,
        };
      }
      return {
        address,
        online: true,
        latencyMs: 25,
        version: "Paper 1.21.11",
        playersOnline: 12,
        playersMax: 100,
        motd: "§aSecond Server",
        icon: null,
        error: null,
      };
    });
    mocked.resolveServerIdentity.mockImplementation(async (address: string) => {
      if (address === "play.maple-smp.net") {
        return {
          address: "play.maple-smp.net",
          host: "play.maple-smp.net",
          port: null,
          resolvedAddress: null,
          recognized: true,
          serverName: "Maple SMP",
          canonicalHost: "play.maple-smp.net",
          iconUrl: "https://servermappings.lunarclientcdn.com/assets/maple/logo.png",
          faviconDataUrl: "data:image/png;base64,iVBORw0KGgo=",
          hasUsableIcon: true,
          motd: "Maple SMP — Autumn Season | discord.gg/maple",
          version: "Paper 1.21.11",
          playersOnline: 84,
          playersMax: 250,
          online: true,
          source: "directory",
          discordLargeImage: "https://servermappings.lunarclientcdn.com/assets/maple/logo.png",
        };
      }
      return {
        address,
        host: address,
        port: null,
        resolvedAddress: null,
        recognized: false,
        serverName: address === "play.third-oldest.net" ? "Third Server" : "Second Server",
        canonicalHost: address,
        iconUrl: null,
        faviconDataUrl: null,
        hasUsableIcon: false,
        motd: "Second Server",
        version: "Paper 1.21.11",
        playersOnline: 12,
        playersMax: 100,
        online: true,
        source: "live",
        discordLargeImage: "maple_logo",
      };
    });

    render(<App />);
    await settled();

    const region = screen.getByRole("region", { name: "Servers" });
    for (const name of ["Maple SMP", "Second Server", "Third Server"]) {
      expect(await within(region).findByText(name, { selector: "strong" })).toBeTruthy();
    }
    expect(
      await within(region).findByText((_, el) => el?.className === "mh-server__motd" && el.textContent === "Maple SMP — Autumn Season"),
    ).toBeTruthy();
    expect(region.textContent).not.toContain("discord.gg");
    expect(region.textContent).not.toContain("Join our Discord");
    const coloredSegs = region.querySelectorAll('.recent-server-motd-seg[data-colored="true"]');
    expect(coloredSegs.length).toBeGreaterThanOrEqual(2);
    expect(within(region).getByText("84 online")).toBeTruthy();

    const serverOrder = () =>
      Array.from(region.querySelectorAll(".mh-server__copy strong")).map((heading) => heading.textContent);
    fireEvent.click(within(region).getByRole("button", { name: "Pin Second Server" }));
    expect(serverOrder()).toEqual(["Second Server", "Maple SMP", "Third Server"]);
    fireEvent.click(within(region).getByRole("button", { name: "Pin Third Server" }));
    expect(serverOrder()).toEqual(["Second Server", "Third Server", "Maple SMP"]);
    fireEvent.click(within(region).getByRole("button", { name: "Pin Maple SMP" }));
    expect(within(region).getByText("You can pin up to two servers. Unpin one first.")).toBeTruthy();
    expect(within(region).getByRole("button", { name: "Pin Maple SMP" }).getAttribute("aria-pressed")).toBe("false");

    const img = within(region).getByRole("img", { name: "Maple SMP server icon" }) as HTMLImageElement;
    expect(img.getAttribute("src")).toBe("https://servermappings.lunarclientcdn.com/assets/maple/logo.png");

    fireEvent.click(within(region).getByRole("button", { name: "Join recent server play.maple-smp.net" }));
    await waitFor(() =>
      expect(mocked.launchGame).toHaveBeenCalledWith(
        expect.any(String),
        "microsoft",
        null,
        "1.21.11",
        "fabric",
        undefined,
        "inst-1",
        "play.maple-smp.net",
      ),
    );

    fireEvent.click(within(region).getByRole("button", { name: "More actions for Second Server" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Remove from recent servers" }));
    expect(within(region).queryByRole("button", { name: "Join recent server play.second-server.net" })).toBeNull();
    expect(within(region).getByRole("button", { name: "Join recent server play.third-oldest.net" })).toBeTruthy();

    fireEvent.click(within(region).getByRole("button", { name: "More actions for Maple SMP" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Remove from recent servers" }));
    expect(within(region).getByRole("button", { name: "Join recent server play.third-oldest.net" })).toBeTruthy();
    fireEvent.click(within(region).getByRole("button", { name: "More actions for Third Server" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Remove from recent servers" }));
    expect(within(region).queryByRole("button", { name: /Join recent server/ })).toBeNull();
    expect(within(region).getByRole("button", { name: "Add server" })).toBeTruthy();
  });
});
