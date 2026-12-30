// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import App from "../src/App";
import { initTheme } from "../src/core/theme";
import { getNotifications, notify, resetNotifications } from "../src/core/notifications";
import { api } from "../src/api/client";
import { ErrorBoundary } from "../src/components/ErrorBoundary";
import { resetAppearanceCache } from "../src/hooks/useAppearance";
import { resetServerStatusCache } from "../src/hooks/useServerStatus";
import { resetPartnerServers } from "../src/hooks/usePartnerServers";
import type { AuthStatus, DeviceCodeInfo, GameExit, GameProgress, GameStatus, InstanceView, InstallProgress, InstallResult } from "../src/api/types";
import { appInfo, java17Raw, java21Raw, settingsState, systemInfo } from "./helpers/fixtures";

vi.mock("../src/api/client", async () => {
  const { createApiMock, mockErrorMessage } = await import("./helpers/mockApi");
  return { api: createApiMock(), errorMessage: mockErrorMessage };
});

const mocked = vi.mocked(api);

/** Navigation labels as the sidebar shows them. Versions holds the instances too. */
const GO_TO: Record<string, string> = {
  Home: "Play",
  Library: "Versions",
  Browse: "Mods",
  Character: "Skins",
};

function goTo(name: string) {
  fireEvent.click(within(screen.getByRole("navigation", { name: "Main" })).getByRole("button", { name: GO_TO[name] ?? name }));
}

/** The start button inside the play panel (the sidebar also has a section called Play). */
function playButton() {
  const found = screen.getAllByRole("button", { name: "Play" }).find((el) => el.closest(".play-panel"));
  if (!found) throw new Error("The play panel has no Play button");
  return found;
}

/** About is reached from Settings > Info now that the bottom footer bar is removed. */
async function goToAbout() {
  goTo("Settings");
  fireEvent.click(await screen.findByRole("tab", { name: "Info" }));
  fireEvent.click(await screen.findByRole("button", { name: "Open About" }));
}

/** Diagnostics is reached from Settings. */
async function goToDiagnostics() {
  goTo("Settings");
  fireEvent.click(await screen.findByRole("button", { name: "Diagnostics" }));
}

/** Accounts is reached from the account menu. */
async function goToAccounts() {
  fireEvent.click(screen.getByRole("button", { name: "Account" }));
  fireEvent.click(await screen.findByRole("button", { name: "Manage accounts" }));
}

/** Waits until the first Java scan has been asked for, so the screen has stopped changing. */
async function settled() {
  await waitFor(() => expect(mocked.detectJava).toHaveBeenCalled());
}

/** Waits until Java and the game files have both been looked at and the screen has caught up. */
async function loaded() {
  await settled();
  await waitFor(() => expect(mocked.gameStatus).toHaveBeenCalled());
  await act(async () => {});
}

async function goToSettings(tab?: string) {
  goTo("Settings");
  if (tab) fireEvent.click(await screen.findByRole("tab", { name: tab }));
}

function openAccount() {
  fireEvent.click(screen.getByRole("button", { name: "Account" }));
}

let codeHandler: ((c: DeviceCodeInfo) => void) | null = null;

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
const steve = { id: "0123456789abcdef0123456789abcdef", name: "Steve", ownsMinecraft: true };
const alex = { id: "fedcba9876543210fedcba9876543210", name: "Alex" };
const appearance = (extra: Partial<import("../src/api/types").PlayerAppearance> = {}) => ({
  id: steve.id,
  name: steve.name,
  model: "classic" as const,
  skin: "data:image/png;base64,AAAA",
  cape: null,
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
  modCount: 0,
  javaMajor: 21,
  clonedFrom: null,
  optifine: null,
  ...extra,
});

const gameStatus = (extra: Partial<GameStatus> = {}): GameStatus => ({
  installed: false,
  minecraft: "1.21.11",
  loader: null,
  gameDir: "C:\\Users\\player\\AppData\\Roaming\\com.limitedfps.app\\game",
  running: false,
  ...extra,
});
let gameProgressHandler: ((p: GameProgress) => void) | null = null;
let gameExitHandler: ((e: GameExit) => void) | null = null;
let gameServerHandler: ((server: string | null) => void) | null = null;

let progressHandler: ((p: InstallProgress) => void) | null = null;

beforeEach(() => {
  resetAppearanceCache();
  window.localStorage.clear();
  window.localStorage.setItem("unlimited.license", "2");
  // The look is chosen on first launch; the rest of the suite starts past that screen.
  window.localStorage.setItem("unlimited.theme", "classic");
  mocked.listGameVersions.mockResolvedValue(["1.21.11", "1.21.1", "1.20.6"]);
  mocked.listVersionCatalog.mockResolvedValue([
    { id: "1.21.11", kind: "release", released: null, supported: true },
    { id: "1.21.1", kind: "release", released: null, supported: true },
    { id: "1.20.6", kind: "release", released: null, supported: true },
  ]);
  mocked.curseforgeAvailable.mockResolvedValue(false);
  mocked.listMods.mockResolvedValue([]);
  mocked.listInstances.mockResolvedValue([]);
  mocked.listInstanceViews.mockResolvedValue([]);
  mocked.getPlaytimeStats.mockResolvedValue({
    totalMs: 0,
    totalSessions: 0,
    activeInstances: 0,
    playedInstances: 0,
    archivedMs: 0,
  });
  mocked.saveInstance.mockResolvedValue({} as never);
  mocked.listOptifineEditions.mockResolvedValue([]);
  mocked.deleteInstance.mockResolvedValue(undefined);
  mocked.cloneInstance.mockResolvedValue({} as never);
  mocked.repairInstance.mockResolvedValue({ status: "installed", message: null, loader: "0.17.0" });
  mocked.diagnoseCrash.mockResolvedValue({
    cause: "Minecraft ran out of memory. Give it more in the instance's memory setting.",
    confidence: "high",
    evidence: ["java.lang.OutOfMemoryError: Java heap space"],
    fixes: [
      {
        kind: "memory",
        label: "Raise the memory limit",
        detail: "Give this instance 4096 MB instead of the current limit.",
        value: "4096",
        changesSettings: true,
      },
    ],
    excerpt: "java.lang.OutOfMemoryError: Java heap space",
    unknown: false,
  });
  mocked.fabricLoaderVersions.mockResolvedValue([
    { version: "0.17.0", stable: true, minecraft: "1.21.11" },
    { version: "0.16.9", stable: true, minecraft: "1.21.11" },
  ]);
  mocked.openInstanceFolder.mockResolvedValue(undefined);
  mocked.instanceContents.mockResolvedValue({ worlds: 0, screenshots: 0, mods: 0, resourcePacks: 0 });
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
  mocked.listProfiles.mockResolvedValue([]);
  mocked.openCommunity.mockResolvedValue(undefined);
  mocked.openGithub.mockResolvedValue(undefined);
  mocked.listSkins.mockResolvedValue([]);
  resetServerStatusCache();
  resetPartnerServers();
  mocked.maplePartnerServers.mockResolvedValue([]);
  mocked.serverStatus.mockResolvedValue({
    address: "vanguards.ggwp.cc",
    online: false,
    latencyMs: null,
    version: null,
    playersOnline: null,
    playersMax: null,
    motd: null,
    icon: null,
    error: "The server did not answer.",
  });
  mocked.resolveServerIdentity.mockResolvedValue(null);
  mocked.discordSetPresence.mockResolvedValue("ok");
  mocked.readGameLog.mockResolvedValue({ text: "", offset: 0 });
  mocked.openGameFolder.mockResolvedValue(undefined);
  mocked.discordClearPresence.mockResolvedValue(undefined);
  mocked.playerSkin.mockResolvedValue(null);
  mocked.playerAppearance.mockResolvedValue(appearance());
  mocked.searchMods.mockResolvedValue({ hits: [], total: 0 });
  gameProgressHandler = null;
  gameExitHandler = null;
  gameServerHandler = null;
  mocked.gameStatus.mockResolvedValue(gameStatus());
  mocked.onGameProgress.mockImplementation(async (handler) => {
    gameProgressHandler = handler;
    return () => {};
  });
  mocked.onGameExited.mockImplementation(async (handler) => {
    gameExitHandler = handler;
    return () => {};
  });
  mocked.onGameServerChanged.mockImplementation(async (handler) => {
    gameServerHandler = handler;
    return () => {};
  });
  mocked.cancelGameInstall.mockResolvedValue(true);
  mocked.stopGame.mockResolvedValue(true);
  progressHandler = null;
  mocked.onJavaInstallProgress.mockImplementation(async (handler) => {
    progressHandler = handler;
    return () => {};
  });
  mocked.cancelJavaInstall.mockResolvedValue(true);
  codeHandler = null;
  mocked.onAuthDeviceCode.mockImplementation(async (handler) => {
    codeHandler = handler;
    return () => {};
  });
  mocked.authStatus.mockResolvedValue(authStatus());
  mocked.authCancel.mockResolvedValue(true);
  mocked.getAppInfo.mockResolvedValue(appInfo);
  mocked.getSystemInfo.mockResolvedValue(systemInfo);
  mocked.loadSettings.mockResolvedValue(settingsState({ performancePackChoice: "declined" }));
  mocked.updateSettings.mockImplementation((patch) =>
    mocked.saveSettings({ ...settingsState().settings, ...patch }),
  );
  mocked.detectJava.mockResolvedValue({ installs: [java21Raw, java17Raw], candidatesChecked: 5 });
  mocked.discordAvailable.mockResolvedValue(false);
  mocked.accountCapes.mockResolvedValue([]);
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
});

afterEach(() => {
  vi.useRealTimers();
  cleanup();
  resetNotifications();
  vi.restoreAllMocks();
  vi.resetAllMocks();
  delete document.documentElement.dataset.reduceMotion;
});

describe("Home", () => {
  it("shows the branded hero, the Play button and the launcher's own sections", async () => {
    render(<App />);
    expect(screen.getByRole("heading", { level: 1, name: "Maple Client" })).toBeTruthy();
    expect(screen.getByText(/Minecraft 1\.21\.11 · Fabric/)).toBeTruthy();
    expect(await screen.findByRole("button", { name: "Sign in to play" })).toBeTruthy();
    // The version is secondary information now, not the headline.
    expect(screen.queryByRole("heading", { level: 1, name: /1\.21\.11\s+Fabric/ })).toBeNull();
    for (const name of ["Servers", "News", "Your activity"]) {
      expect(screen.getByRole("heading", { level: 2, name })).toBeTruthy();
    }
    expect(screen.getByRole("complementary", { name: "Friends" })).toBeTruthy();
    expect(screen.getByRole("button", { name: "Add server" })).toBeTruthy();
    expect(screen.getByRole("button", { name: /Select instance or version/ })).toBeTruthy();
    const bgImg = document.querySelector(".launch-console .console-bg-img") as HTMLImageElement | null;
    expect(bgImg).toBeNull();
    expect(document.querySelector(".footbar")).toBeNull();
  });

  it("has a vertical sidebar with labelled sections, a bell and the account", async () => {
    render(<App />);
    const main = screen.getByRole("navigation", { name: "Main" });
    for (const name of ["Play", "Versions", "Mods", "Servers", "Chat", "News", "Skins"]) {
      expect(within(main).getByRole("button", { name })).toBeTruthy();
    }
    // Instances and modpacks are sections inside Versions and Mods now, not
    // destinations of their own.
    for (const name of ["Instances", "Modpacks", "Accounts", "About", "Diagnostics", "Re-scan Java", "Discord Presence"]) {
      expect(main.contains(screen.queryByRole("button", { name }))).toBe(false);
    }
    expect(within(main).getByRole("button", { name: "Play" }).getAttribute("aria-current")).toBe("page");
    expect(screen.getByRole("button", { name: "Notifications" })).toBeTruthy();
    expect(screen.getByRole("button", { name: "Settings" })).toBeTruthy();
    expect(screen.getByRole("button", { name: "Account" })).toBeTruthy();
    await settled();
  });

  it("marks a newly published release unread until News is opened", async () => {
    window.localStorage.setItem("maple.news.lastSeenRelease.v1", "0.3.3");
    mocked.checkForUpdates.mockResolvedValue({
      current: "0.3.4",
      latest: "0.3.4",
      available: false,
      notes: "Release notes",
      pageUrl: "https://github.com/tekaitu/Maple-Client/releases/tag/v0.3.4",
      downloadUrl: null,
      publishedAt: null,
      installReady: false,
      installMessage: "Open the official release page.",
    });
    render(<App />);
    const nav = screen.getByRole("navigation", { name: "Main" });
    const news = within(nav).getByRole("button", { name: "News" });
    await waitFor(() => expect(news.querySelector(".nav-item-unread-pip")).toBeTruthy(), { timeout: 8000 });

    fireEvent.click(news);
    expect(await screen.findByRole("heading", { level: 1, name: "News" })).toBeTruthy();
    await waitFor(() => expect(window.localStorage.getItem("maple.news.lastSeenRelease.v1")).toBe("0.3.4"));
    expect(news.querySelector(".nav-item-unread-pip")).toBeNull();
  });

  it("lets the Discord status be switched off in Settings", async () => {
    render(<App />);
    goTo("Settings");
    fireEvent.click(await screen.findByRole("tab", { name: "Discord" }));
    const toggle = (await screen.findByRole("switch", { name: "Discord Presence" })) as HTMLInputElement;
    expect(toggle.checked).toBe(true);
    fireEvent.click(toggle);
    expect(toggle.checked).toBe(false);
    await waitFor(() => expect(mocked.discordClearPresence).toHaveBeenCalled());
    expect(window.localStorage.getItem("cirrus.discordPresence")).toBe("off");
  });

  it("jumps between pages with Alt + a number", async () => {
    render(<App />);
    fireEvent.keyDown(window, { key: "4", altKey: true });
    expect(await screen.findByRole("heading", { level: 1, name: "Mod manager" }, { timeout: 5000 })).toBeTruthy();
    fireEvent.keyDown(window, { key: "6", altKey: true });
    expect(await screen.findByRole("heading", { level: 1, name: "Skins" }, { timeout: 5000 })).toBeTruthy();
    fireEvent.keyDown(window, { key: "7", altKey: true });
    expect(await screen.findByRole("heading", { level: 1, name: "Servers" }, { timeout: 5000 })).toBeTruthy();
    fireEvent.keyDown(window, { key: "3", altKey: true, ctrlKey: true }); // not ours
    expect(screen.getByRole("heading", { level: 1, name: "Servers" })).toBeTruthy();
    await settled();
  });

  it("re-scans Java and opens Discord from Settings without a bottom footer bar", async () => {
    render(<App />);
    await settled();
    expect(document.querySelector(".footbar")).toBeNull();
    goTo("Settings");
    fireEvent.click(await screen.findByRole("button", { name: "Re-scan Java" }));
    await waitFor(() => expect(mocked.detectJava).toHaveBeenCalledTimes(2));
    fireEvent.click(await screen.findByRole("tab", { name: "Discord" }));
    fireEvent.click(await screen.findByRole("button", { name: "Open Discord" }));
    expect(mocked.openCommunity).toHaveBeenCalledTimes(1);
  });

  it("opens About from Settings > Info", async () => {
    render(<App />);
    await goToAbout();
    expect(await screen.findByRole("heading", { level: 1, name: "About" })).toBeTruthy();
    expect(screen.getByText(/NOT AN OFFICIAL MINECRAFT PRODUCT/)).toBeTruthy();
    await settled();
  });

  it("does not render a bottom footer bar regardless of Java status", async () => {
    render(<App />);
    await settled();
    expect(document.querySelector(".footbar")).toBeNull();
    cleanup();
    mocked.detectJava.mockResolvedValue({ installs: [], candidatesChecked: 2 });
    render(<App />);
    await settled();
    expect(document.querySelector(".footbar")).toBeNull();
  });

  it("shows empty, then real notifications, in the bell", async () => {
    render(<App />);
    const bellButton = screen.getByRole("button", { name: "Notifications" });
    fireEvent.click(bellButton);
    const emptyBell = screen.getByRole("dialog", { name: "Notifications" });
    expect(emptyBell).toBeTruthy();
    expect(emptyBell.parentElement).toBe(document.body);
    expect(bellButton.closest(".bell")?.contains(emptyBell)).toBe(false);
    expect(screen.getByText("You're all caught up.")).toBeTruthy();
    fireEvent.keyDown(document, { key: "Escape" });
    expect(screen.queryByRole("dialog", { name: "Notifications" })).toBeNull();

    act(() => notify({ title: "Sodium installed", body: "Minecraft 1.21.11", tone: "good" }));
    expect(await screen.findByRole("button", { name: "Notifications, 1 new" })).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Notifications, 1 new" }));
    const bell = screen.getByRole("dialog", { name: "Notifications" });
    expect(within(bell).getByText("Sodium installed")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Clear all" }));
    expect(screen.getByText("You're all caught up.")).toBeTruthy();
    fireEvent.mouseDown(document.body);
    expect(screen.queryByRole("dialog", { name: "Notifications" })).toBeNull();
    await settled();
  });

  it("says so when the website lists no partnered servers", async () => {
    render(<App />);
    goTo("Servers");
    expect(await screen.findByRole("heading", { level: 1, name: "Servers" })).toBeTruthy();
    expect(await screen.findByText("No partnered servers yet")).toBeTruthy();
    expect(screen.queryByRole("article")).toBeNull();
    await settled();
  });

  it("offers another try when the partnered servers can't be loaded", async () => {
    mocked.maplePartnerServers.mockRejectedValueOnce(new Error("Could not load partner servers: offline"));
    render(<App />);
    goTo("Servers");
    expect(await screen.findByText("Partnered servers could not be loaded")).toBeTruthy();
    expect(screen.queryByText("No partnered servers yet")).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findByText("No partnered servers yet")).toBeTruthy();
    expect(mocked.maplePartnerServers).toHaveBeenCalledTimes(2);
    await settled();
  });

  it("shows the real player count only when the server answered with one", async () => {
    mocked.maplePartnerServers.mockResolvedValue([
      {
        id: "partner-test",
        name: "Maple Arena",
        address: "play.maple-test.example",
        description: "Test partner server",
        banner: null,
        icon: null,
        tags: ["Survival"],
        featured: true,
      },
    ]);
    mocked.serverStatus.mockResolvedValue({
      address: "play.maple-test.example",
      online: true,
      latencyMs: 32,
      version: "Paper 1.21.11",
      playersOnline: 412,
      playersMax: 1000,
      motd: "Maple Arena",
      icon: null,
      error: null,
    });
    render(<App />);
    goTo("Servers");
    const card = await screen.findByRole("article", { name: "Maple Arena" });
    expect(await within(card).findByText(/412 \/ 1,000 players/)).toBeTruthy();
    expect(within(card).getByText("Online")).toBeTruthy();
    await settled();
  });

  it("says the status is unavailable instead of inventing one outside the desktop app", async () => {
    mocked.maplePartnerServers.mockResolvedValue([
      {
        id: "partner-test",
        name: "Maple Arena",
        address: "play.maple-test.example",
        description: "Test partner server",
        banner: null,
        icon: null,
        tags: ["Survival"],
        featured: true,
      },
    ]);
    mocked.serverStatus.mockRejectedValue(new Error("Only in the desktop app."));
    render(<App />);
    goTo("Servers");
    const card = await screen.findByRole("article", { name: "Maple Arena" });
    expect(await within(card).findByText("Status unavailable")).toBeTruthy();
    expect(within(card).queryByText(/\d+ players/)).toBeNull();
    await settled();
  });

  it("shows a loading state while Java is being detected", async () => {
    mocked.detectJava.mockReturnValue(new Promise<never>(() => {}));
    render(<App />);
    await goToDiagnostics();
    expect(await screen.findByRole("status", { name: "Detecting Java" }, { timeout: 5000 })).toBeTruthy();
  });

  it("explains when only an old Java is installed", async () => {
    mocked.detectJava.mockResolvedValue({ installs: [java17Raw], candidatesChecked: 3 });
    render(<App />);
    await goToDiagnostics();
    expect(await screen.findByText(/None is compatible with Minecraft/)).toBeTruthy();
  });

  it("shows an empty state when no Java exists, and can detect again", async () => {
    mocked.detectJava.mockResolvedValue({ installs: [], candidatesChecked: 4 });
    render(<App />);
    await goToDiagnostics();
    expect(await screen.findByText("No Java installations found")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Detect again" }));
    await waitFor(() => expect(mocked.detectJava).toHaveBeenCalledTimes(2));
  });

  it("shows the error and can detect again when detection fails", async () => {
    mocked.detectJava.mockRejectedValueOnce(new Error("could not scan"));
    render(<App />);
    await goToDiagnostics();
    expect(await screen.findByText("Java detection failed")).toBeTruthy();
    expect(screen.getByText("could not scan")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Detect again" }));
    expect((await screen.findAllByText("Java 21")).length).toBeGreaterThan(0);
  });

  it("passes the saved custom Java path to detection", async () => {
    mocked.loadSettings.mockResolvedValue(settingsState({ javaPath: "D:\\jdk\\bin\\java.exe" }));
    render(<App />);
    await waitFor(() => expect(mocked.detectJava).toHaveBeenCalledWith("D:\\jdk\\bin\\java.exe"));
  });
});

const installedResult = (extra: Partial<InstallResult> = {}): InstallResult => ({
  status: "installed",
  message: null,
  javaPath: "C:\\Users\\player\\AppData\\Local\\com.limitedfps.app\\runtime\\temurin-21\\jdk-21.0.5_11-jre\\bin\\java.exe",
  version: "21.0.5",
  source: "Maple Client runtime",
  configured: true,
  settings: settingsState({
    javaPath:
      "C:\\Users\\player\\AppData\\Local\\com.limitedfps.app\\runtime\\temurin-21\\jdk-21.0.5_11-jre\\bin\\java.exe",
  }),
  ...extra,
});

describe("Microsoft account", () => {
  const configured = () => authStatus({ state: "signedOut", configured: true });

  it("offers Microsoft sign-in with its own branding and never exposes an app ID", async () => {
    mocked.authStatus.mockResolvedValue(configured());
    render(<App />);
    openAccount();
    expect((await screen.findAllByText("Not signed in")).length).toBeGreaterThan(0);
    const button = await screen.findByRole("button", { name: "Sign in with Microsoft" });
    expect(button.querySelector("img")).toBeTruthy();
    expect(screen.queryByLabelText("Application (client) ID")).toBeNull();
    expect(screen.queryByLabelText("Azure application (client) ID")).toBeNull();
    expect(screen.queryByRole("button", { name: "Set up sign-in (owner)" })).toBeNull();
    expect(screen.queryByText(/How to get the app ID/)).toBeNull();
  });

  it("switches between saved accounts without signing in again", async () => {
    mocked.authStatus.mockResolvedValue(
      authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve, accounts: [steve, alex], activeId: steve.id }),
    );
    mocked.authSwitch.mockResolvedValue(
      authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: alex, accounts: [alex, steve], activeId: alex.id }),
    );
    render(<App />);
    await settled();
    await goToAccounts();
    fireEvent.click(await screen.findByRole("button", { name: "Switch to Alex" }));
    await waitFor(() => expect(mocked.authSwitch).toHaveBeenCalledWith(alex.id));
    await waitFor(() => expect(mocked.playerAppearance).toHaveBeenCalledWith(alex.id, false));
    expect(await screen.findByRole("button", { name: "Switch to Steve" })).toBeTruthy();
  });

  it("signs in with a device code and shows the real profile", async () => {
    mocked.authStatus.mockResolvedValue(configured());
    let finish: (s: AuthStatus) => void = () => {};
    mocked.authSignIn.mockReturnValue(new Promise<AuthStatus>((resolve) => (finish = resolve)));
    mocked.openMicrosoftLink.mockResolvedValue(undefined);
    render(<App />);
    openAccount();
    fireEvent.click(await screen.findByRole("button", { name: "Sign in with a code instead" }));
    expect(await screen.findByText("Contacting Microsoft…")).toBeTruthy();

    await waitFor(() => expect(codeHandler).not.toBeNull());
    act(() => codeHandler?.({ userCode: "ABCD1234", verificationUri: "https://www.microsoft.com/link", expiresIn: 900 }));
    expect(await screen.findByText("ABCD1234")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Open Microsoft page" }));
    expect(mocked.openMicrosoftLink).toHaveBeenCalledWith("https://www.microsoft.com/link");

    await act(async () => finish(authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve })));
    expect(await screen.findAllByText("Steve")).toBeTruthy();
    expect(document.querySelector(".account-card .skin-head")).toBeTruthy();
    expect(screen.getByRole("heading", { level: 2, name: "Minecraft Account" })).toBeTruthy();
    expect(screen.getByRole("button", { name: "Sign out" })).toBeTruthy();
  });

  it("signs in through the Microsoft window and never asks for an app ID", async () => {
    mocked.authStatus.mockResolvedValue(configured());
    let finish: (s: AuthStatus) => void = () => {};
    mocked.authSignInWindow.mockReturnValue(new Promise<AuthStatus>((resolve) => (finish = resolve)));
    render(<App />);
    openAccount();
    fireEvent.click(await screen.findByRole("button", { name: "Sign in with Microsoft" }));
    expect(await screen.findByText("Finish signing in in the Microsoft window…")).toBeTruthy();
    expect(mocked.authSignIn).not.toHaveBeenCalled();
    await act(async () => finish(authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve })));
    expect(await screen.findAllByText("Steve")).toBeTruthy();
  });

  it("can cancel the sign-in window", async () => {
    mocked.authStatus.mockResolvedValue(configured());
    let finish: (s: AuthStatus) => void = () => {};
    mocked.authSignInWindow.mockReturnValue(new Promise<AuthStatus>((resolve) => (finish = resolve)));
    render(<App />);
    openAccount();
    fireEvent.click(await screen.findByRole("button", { name: "Sign in with Microsoft" }));
    fireEvent.click(await screen.findByRole("button", { name: "Cancel" }));
    expect(mocked.authCancel).toHaveBeenCalledTimes(1);
    await act(async () => finish(authStatus({ state: "cancelled", configured: true })));
    expect(await screen.findByRole("button", { name: "Sign in with Microsoft" })).toBeTruthy();
  });

  it("does not offer to open a code page that is not on microsoft.com", async () => {
    mocked.authStatus.mockResolvedValue(configured());
    mocked.authSignIn.mockReturnValue(new Promise<AuthStatus>(() => {}));
    render(<App />);
    openAccount();
    fireEvent.click(await screen.findByRole("button", { name: "Sign in with a code instead" }));
    await waitFor(() => expect(codeHandler).not.toBeNull());
    act(() => codeHandler?.({ userCode: "ZZZZ", verificationUri: "https://evil.example.com/link", expiresIn: 900 }));
    expect(await screen.findByText(/unexpected address/)).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Open Microsoft page" })).toBeNull();
  });

  it("can be cancelled while waiting", async () => {
    mocked.authStatus.mockResolvedValue(configured());
    let finish: (s: AuthStatus) => void = () => {};
    mocked.authSignIn.mockReturnValue(new Promise<AuthStatus>((resolve) => (finish = resolve)));
    render(<App />);
    openAccount();
    fireEvent.click(await screen.findByRole("button", { name: "Sign in with a code instead" }));
    await waitFor(() => expect(codeHandler).not.toBeNull());
    act(() => codeHandler?.({ userCode: "ABCD1234", verificationUri: "https://www.microsoft.com/link", expiresIn: 900 }));
    fireEvent.click(await screen.findByRole("button", { name: "Cancel" }));
    expect(mocked.authCancel).toHaveBeenCalledTimes(1);
    await act(async () => finish(authStatus({ state: "cancelled", configured: true })));
    expect(await screen.findByRole("button", { name: "Sign in with Microsoft" })).toBeTruthy();
  });

  it("shows the reason when sign-in fails and lets the user retry", async () => {
    mocked.authStatus.mockResolvedValue(configured());
    mocked.authSignInWindow.mockResolvedValueOnce(
      authStatus({
        state: "failed",
        configured: true,
        message: "This Microsoft account does not own Minecraft: Java Edition (no profile was found).",
      }),
    );
    render(<App />);
    openAccount();
    fireEvent.click(await screen.findByRole("button", { name: "Sign in with Microsoft" }));
    expect(await screen.findByText("Sign-in problem")).toBeTruthy();
    expect(screen.getByText(/does not own Minecraft/)).toBeTruthy();
    mocked.authSignInWindow.mockResolvedValueOnce(authStatus({ state: "signedIn", configured: true, profile: steve }));
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findAllByText("Steve")).toBeTruthy();
  });

  it("restores a saved login at startup and can sign out", async () => {
    mocked.authStatus.mockResolvedValue(authStatus({ state: "signedOut", configured: true, savedLogin: true }));
    mocked.authRestore.mockResolvedValue(authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve }));
    mocked.authSignOut.mockResolvedValue(authStatus({ state: "signedOut", configured: true }));
    render(<App />);
    openAccount();
    expect(await screen.findAllByText("Steve")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Sign out" }));
    expect(await screen.findByRole("button", { name: "Sign in with Microsoft" })).toBeTruthy();
    expect(mocked.authSignOut).toHaveBeenCalledTimes(1);
  });

  it("tells the user when a saved login has expired", async () => {
    mocked.authStatus.mockResolvedValue(authStatus({ state: "signedOut", configured: true, savedLogin: true }));
    mocked.authRestore.mockResolvedValue(
      authStatus({ state: "signedOut", configured: true, message: "Your Microsoft sign-in expired or was revoked. Please sign in again." }),
    );
    render(<App />);
    openAccount();
    expect((await screen.findAllByText(/expired or was revoked/)).length).toBeGreaterThan(0);
  });

  it("keeps Microsoft sign-in configuration out of Settings", async () => {
    render(<App />);
    await goToSettings("General");
    expect(screen.queryByLabelText(/Azure application \(client\) ID/)).toBeNull();
    expect(screen.queryByText("Developer options")).toBeNull();
    expect(screen.queryByText("Microsoft sign-in app")).toBeNull();
  });
});

describe("Java installer", () => {
  beforeEach(() => {
    mocked.detectJava.mockResolvedValue({ installs: [java17Raw], candidatesChecked: 3 });
  });

  it("offers the install button only when no compatible Java exists", async () => {
    render(<App />);
    await goToDiagnostics();
    expect(await screen.findByRole("button", { name: "Install Java 21" })).toBeTruthy();
    cleanup();
    mocked.detectJava.mockResolvedValue({ installs: [java21Raw], candidatesChecked: 3 });
    render(<App />);
    await goToDiagnostics();
    expect((await screen.findAllByText("Java 21")).length).toBeGreaterThan(0);
    expect(screen.queryByRole("button", { name: "Install Java 21" })).toBeNull();
  });

  it("shows progress, then re-detects with the new Java path after success", async () => {
    let finish: (r: InstallResult) => void = () => {};
    mocked.installJava.mockReturnValue(new Promise<InstallResult>((resolve) => (finish = resolve)));
    render(<App />);
    await goToDiagnostics();
    fireEvent.click(await screen.findByRole("button", { name: "Install Java 21" }));

    expect(await screen.findByText("Starting…")).toBeTruthy();
    await waitFor(() => expect(progressHandler).not.toBeNull());
    act(() =>
      progressHandler?.({ stage: "downloading", downloaded: 26_214_400, total: 52_428_800, message: "Downloading" }),
    );
    expect(await screen.findByText("25.0 MB of 50.0 MB")).toBeTruthy();
    const bar = screen.getByLabelText("Java download progress") as HTMLProgressElement;
    expect(bar.value).toBe(50);

    mocked.detectJava.mockResolvedValue({ installs: [java21Raw], candidatesChecked: 4 });
    await act(async () => finish(installedResult()));

    expect(await screen.findByText("Java 21 installed")).toBeTruthy();
    await waitFor(() =>
      expect(mocked.detectJava).toHaveBeenLastCalledWith(expect.stringContaining("temurin-21")),
    );
    expect((await screen.findAllByText("Java 21")).length).toBeGreaterThan(0);
  });

  it("can be cancelled while downloading", async () => {
    let finish: (r: InstallResult) => void = () => {};
    mocked.installJava.mockReturnValue(new Promise<InstallResult>((resolve) => (finish = resolve)));
    render(<App />);
    await goToDiagnostics();
    fireEvent.click(await screen.findByRole("button", { name: "Install Java 21" }));
    await waitFor(() => expect(progressHandler).not.toBeNull());
    act(() => progressHandler?.({ stage: "downloading", downloaded: 1000, total: 50_000_000, message: "x" }));

    fireEvent.click(await screen.findByRole("button", { name: "Cancel" }));
    expect(mocked.cancelJavaInstall).toHaveBeenCalledTimes(1);
    expect(await screen.findByText("Cancelling…")).toBeTruthy();

    await act(async () => finish({ ...installedResult(), status: "cancelled", settings: null, configured: false }));
    expect(await screen.findByText("Installation cancelled")).toBeTruthy();
    expect(screen.getByRole("button", { name: "Install again" })).toBeTruthy();
  });

  it("shows the error and lets the user retry", async () => {
    mocked.installJava.mockResolvedValueOnce({
      ...installedResult(),
      status: "failed",
      message: "The downloaded file did not match the vendor's checksum, so it was deleted and NOT used.",
      settings: null,
      configured: false,
      javaPath: null,
    });
    render(<App />);
    await goToDiagnostics();
    fireEvent.click(await screen.findByRole("button", { name: "Install Java 21" }));
    expect(await screen.findByText("Java could not be installed")).toBeTruthy();
    expect(screen.getByText(/did not match the vendor's checksum/)).toBeTruthy();

    mocked.installJava.mockResolvedValueOnce(installedResult());
    fireEvent.click(screen.getByRole("button", { name: "Retry install" }));
    expect(await screen.findByText("Java 21 installed")).toBeTruthy();
    expect(mocked.installJava).toHaveBeenCalledTimes(2);
  });

  it("shows an error when the install command itself fails", async () => {
    mocked.installJava.mockRejectedValue(new Error("A Java installation is already running."));
    render(<App />);
    await goToDiagnostics();
    fireEvent.click(await screen.findByRole("button", { name: "Install Java 21" }));
    expect(await screen.findByText("A Java installation is already running.")).toBeTruthy();
  });

  it("starts only one installation at a time", async () => {
    mocked.installJava.mockReturnValue(new Promise<InstallResult>(() => {}));
    render(<App />);
    await goToDiagnostics();
    const button = await screen.findByRole("button", { name: "Install Java 21" });
    fireEvent.click(button);
    fireEvent.click(button);
    await waitFor(() => expect(mocked.installJava).toHaveBeenCalledTimes(1));
  });

  it("reports an already-installed Java without changing Settings", async () => {
    mocked.installJava.mockResolvedValue({
      status: "alreadyInstalled",
      message: null,
      javaPath: java21Raw.path,
      version: "21.0.4",
      source: "Common install folder",
      configured: false,
      settings: null,
    });
    render(<App />);
    await goToDiagnostics();
    fireEvent.click(await screen.findByRole("button", { name: "Install Java 21" }));
    expect(await screen.findByText("Java 21 is already available")).toBeTruthy();
    expect(screen.getByText(/Nothing in Settings was changed/)).toBeTruthy();
  });
});

describe("Settings layout", () => {
  it("has ten sections and shows one at a time", async () => {
    render(<App />);
    goTo("Settings");
    const nav = await screen.findByRole("tablist", { name: "Settings sections" });
    const names = [
      "General",
      "Appearance",
      "Performance",
      "Minecraft",
      "Memory and RAM",
      "Game directory",
      "Launch settings",
      "Keybinds",
      "Updates",
      "Discord",
      "Info",
    ];
    for (const name of names) expect(within(nav).getByRole("tab", { name })).toBeTruthy();
    expect(within(nav).getByRole("tab", { name: "General" }).getAttribute("aria-selected")).toBe("true");
    expect(screen.queryByLabelText("Memory slider")).toBeNull(); // another section
    fireEvent.click(within(nav).getByRole("tab", { name: "Memory and RAM" }));
    expect(await screen.findByLabelText("Memory slider")).toBeTruthy();
    fireEvent.click(within(nav).getByRole("tab", { name: "Appearance" }));
    expect(screen.getByRole("checkbox", { name: /Reduce motion/ })).toBeTruthy();
  });

  it("persists changes immediately when moving between sections", async () => {
    mocked.saveSettings.mockResolvedValue({
      ok: true,
      errors: [],
      state: settingsState({ memoryMb: 2048 }),
    });
    render(<App />);
    await goToSettings("Memory and RAM");
    fireEvent.click(await screen.findByRole("button", { name: "Use 2 GB" }));
    await waitFor(() =>
      expect(mocked.saveSettings).toHaveBeenCalledWith(expect.objectContaining({ memoryMb: 2048 })),
    );
    fireEvent.click(screen.getByRole("tab", { name: "Game directory" }));
    expect(await screen.findByRole("textbox", { name: "Game directory" })).toBeTruthy();
    fireEvent.click(screen.getByRole("tab", { name: "Memory and RAM" }));
    expect((screen.getByLabelText("Memory in MB") as HTMLInputElement).value).toBe("2048");
  });

  it("lists the fixed keyboard shortcuts and says where the keys of the game are set", async () => {
    render(<App />);
    await goToSettings("Keybinds");
    expect(await screen.findByText("Go to Mods")).toBeTruthy();
    expect(screen.getByText("Go to Skins")).toBeTruthy();
    expect(screen.getByText(/Keys for the game itself are set in Minecraft/)).toBeTruthy();
  });

  it("remembers the default Minecraft version from the Minecraft section", async () => {
    render(<App />);
    await goToSettings("Minecraft");
    fireEvent.click(await screen.findByRole("button", { name: "Default Minecraft version" }));
    fireEvent.click(await screen.findByRole("option", { name: "1.20.6" }));
    expect(window.localStorage.getItem("unlimited.version")).toBe("1.20.6");
    fireEvent.click(screen.getByRole("radio", { name: "Vanilla" }));
    expect(window.localStorage.getItem("unlimited.loader")).toBe("vanilla");
  });

  it("remembers whether Play starts online or offline, and the offline name", async () => {
    render(<App />);
    await goToSettings("Launch settings");
    fireEvent.click(await screen.findByRole("radio", { name: "Offline name" }));
    fireEvent.change(screen.getByLabelText("Offline player name"), { target: { value: "Alex" } });
    expect(window.localStorage.getItem("unlimited.playMode")).toBe("offline");
    expect(window.localStorage.getItem("unlimited.username")).toBe("Alex");
  });

  it("explains in-place updates clearly inside Settings", async () => {
    render(<App />);
    await goToSettings("Updates");
    expect(await screen.findByText(/update your existing Maple Client installation in place/i)).toBeTruthy();
    expect(screen.queryByRole("button", { name: /GitHub/i })).toBeNull();
    expect(mocked.openGithub).not.toHaveBeenCalled();
  });

  it("memory presets fill in the memory and save immediately without a Save bar", async () => {
    mocked.saveSettings.mockResolvedValue({
      ok: true,
      errors: [],
      state: settingsState({ memoryMb: 2048 }),
    });
    render(<App />);
    await goToSettings("Memory and RAM");
    await screen.findByLabelText("Memory slider");
    expect(screen.queryByRole("button", { name: "Save settings" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Discard changes" })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Use 2 GB" }));
    expect((screen.getByLabelText("Memory in MB") as HTMLInputElement).value).toBe("2048");
    expect(screen.getByRole("button", { name: "Use 2 GB" }).getAttribute("aria-pressed")).toBe("true");
    await waitFor(() =>
      expect(mocked.saveSettings).toHaveBeenCalledWith(expect.objectContaining({ memoryMb: 2048 })),
    );
    expect(await screen.findByText("Saved")).toBeTruthy();
  });
});

describe("Diagnostics", () => {
  it("shows the system and Java results returned by the backend", async () => {
    render(<App />);
    await goToDiagnostics();
    expect(await screen.findByText("AMD Ryzen 5 PRO 4650G with Radeon Graphics")).toBeTruthy();
    expect(screen.getByText("Windows 10 Pro 10 (19045)")).toBeTruthy();
    expect((await screen.findAllByText(java21Raw.path)).length).toBeGreaterThan(0);
    expect(screen.getAllByText(java17Raw.path).length).toBeGreaterThan(0);
    expect(screen.getByText("Too old")).toBeTruthy();
  });

  it("shows the version and executable path of the Java in use, and where it looked", async () => {
    mocked.detectJava.mockResolvedValue({
      installs: [java21Raw, java17Raw],
      candidatesChecked: 5,
      notes: ["JAVA_HOME is not set.", "PATH: 2 entries contain Java."],
    });
    render(<App />);
    await goToDiagnostics();
    expect(await screen.findByText("Java in use")).toBeTruthy();
    expect(screen.getByText("Java 21 (21.0.4)")).toBeTruthy();
    expect(screen.getByText("Where Maple Client looked (2)")).toBeTruthy();
    expect(screen.getByText("JAVA_HOME is not set.")).toBeTruthy();
  });

  it("shows an empty state when no Java is installed", async () => {
    mocked.detectJava.mockResolvedValue({ installs: [], candidatesChecked: 4 });
    render(<App />);
    await goToDiagnostics();
    expect(await screen.findByText("No Java installations found")).toBeTruthy();
  });

  it("shows an error when system information fails", async () => {
    mocked.getSystemInfo.mockRejectedValue(new Error("no sysinfo"));
    render(<App />);
    await goToDiagnostics();
    expect(await screen.findByText("System information unavailable")).toBeTruthy();
    expect(screen.getByText("no sysinfo")).toBeTruthy();
  });

  it("copies the report to the clipboard", async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, "clipboard", { value: { writeText }, configurable: true });
    render(<App />);
    await goToDiagnostics();
    await screen.findByText("AMD Ryzen 5 PRO 4650G with Radeon Graphics");
    const copy = screen.getByRole("button", { name: "Copy report" }) as HTMLButtonElement;
    await waitFor(() => expect(copy.disabled).toBe(false));
    fireEvent.click(copy);
    expect(await screen.findByText("Report copied to the clipboard.")).toBeTruthy();
    expect(writeText).toHaveBeenCalledTimes(1);
    expect(String(writeText.mock.calls[0][0])).toContain("Maple Client diagnostics report");
  });

  it("tells the user when the clipboard is unavailable", async () => {
    const writeText = vi.fn().mockRejectedValue(new Error("denied"));
    Object.defineProperty(navigator, "clipboard", { value: { writeText }, configurable: true });
    render(<App />);
    await goToDiagnostics();
    const copy = (await screen.findByRole("button", { name: "Copy report" })) as HTMLButtonElement;
    await waitFor(() => expect(copy.disabled).toBe(false));
    fireEvent.click(copy);
    expect(await screen.findByText(/Could not use the clipboard/)).toBeTruthy();
  });
});

describe("Settings", () => {
  it("saves the launcher language once through the shared app settings path", async () => {
    mocked.saveSettings.mockResolvedValue({
      ok: true,
      errors: [],
      state: settingsState({ language: "es" }),
    });
    render(<App />);
    await goToSettings();
    fireEvent.click(await screen.findByRole("button", { name: "Launcher language" }));
    fireEvent.click(await screen.findByRole("option", { name: /^Español/ }));
    await waitFor(() => expect(mocked.saveSettings).toHaveBeenCalledTimes(1));
    expect(mocked.saveSettings).toHaveBeenCalledWith(expect.objectContaining({ language: "es" }));
  });

  it("shows a notification when saving the launcher language fails", async () => {
    mocked.saveSettings.mockRejectedValue(new Error("disk is read-only"));
    render(<App />);
    await goToSettings();
    fireEvent.click(await screen.findByRole("button", { name: "Launcher language" }));
    fireEvent.click(await screen.findByRole("option", { name: /^Español/ }));
    expect(await screen.findByText("disk is read-only")).toBeTruthy();
  });

  it("shows the saved values from the backend", async () => {
    mocked.loadSettings.mockResolvedValue(settingsState({ memoryMb: 6144 }));
    render(<App />);
    await goToSettings("Memory and RAM");
    const memory = (await screen.findByLabelText("Memory in MB")) as HTMLInputElement;
    expect(memory.value).toBe("6144");
  });

  it("saves changed values immediately and confirms", async () => {
    mocked.saveSettings.mockResolvedValue({
      ok: true,
      errors: [],
      state: settingsState({ memoryMb: 6144 }),
    });
    render(<App />);
    await goToSettings("Memory and RAM");
    const memory = await screen.findByLabelText("Memory in MB");
    expect(screen.queryByRole("button", { name: "Save settings" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Discard changes" })).toBeNull();

    fireEvent.change(memory, { target: { value: "6144" } });

    await waitFor(() =>
      expect(mocked.saveSettings).toHaveBeenCalledWith(expect.objectContaining({ memoryMb: 6144 })),
    );
    expect(await screen.findByText("Saved")).toBeTruthy();
  });

  it("blocks invalid memory before calling the backend", async () => {
    render(<App />);
    await goToSettings("Memory and RAM");
    fireEvent.change(await screen.findByLabelText("Memory in MB"), { target: { value: "512" } });
    expect(await screen.findByText("Memory must be at least 1024 MB.")).toBeTruthy();
    expect(mocked.saveSettings).not.toHaveBeenCalled();
  });

  it("shows errors the backend reports for a field", async () => {
    mocked.saveSettings.mockResolvedValue({
      ok: false,
      errors: [{ field: "javaPath", message: "No file found at Z:\\missing\\java.exe" }],
      state: null,
    });
    render(<App />);
    await goToSettings("Performance");
    fireEvent.change(await screen.findByLabelText("Java executable"), {
      target: { value: "Z:\\missing\\java.exe" },
    });
    expect(await screen.findByText("No file found at Z:\\missing\\java.exe")).toBeTruthy();
  });

  it("does not install the performance pack when its preference save is rejected", async () => {
    mocked.saveSettings.mockResolvedValue({
      ok: false,
      errors: [{ field: "gameDir", message: "Settings file is read-only." }],
      state: null,
    });
    render(<App />);
    await goToSettings("Performance");
    fireEvent.click(await screen.findByRole("button", { name: "Install performance mods" }));

    expect(await screen.findByText("Settings file is read-only.")).toBeTruthy();
    expect(mocked.installPerfPack).not.toHaveBeenCalled();
  });

  it("shows a message when saving itself fails", async () => {
    mocked.saveSettings.mockRejectedValue(new Error("disk is read-only"));
    render(<App />);
    await goToSettings("Memory and RAM");
    fireEvent.change(await screen.findByLabelText("Memory in MB"), { target: { value: "2048" } });
    expect(await screen.findByText(/disk is read-only/)).toBeTruthy();
  });

  it("does not save invalid intermediate edits and saves as soon as fixed", async () => {
    mocked.saveSettings.mockResolvedValue({
      ok: true,
      errors: [],
      state: settingsState({ memoryMb: 2048 }),
    });
    render(<App />);
    await goToSettings("Memory and RAM");
    const memory = (await screen.findByLabelText("Memory in MB")) as HTMLInputElement;
    fireEvent.change(memory, { target: { value: "512" } });
    expect(await screen.findByText("Memory must be at least 1024 MB.")).toBeTruthy();
    expect(mocked.saveSettings).not.toHaveBeenCalled();
    fireEvent.change(memory, { target: { value: "2048" } });
    await waitFor(() =>
      expect(mocked.saveSettings).toHaveBeenCalledWith(expect.objectContaining({ memoryMb: 2048 })),
    );
  });

  it("resets to defaults only after Reset All modal confirmation", async () => {
    mocked.resetSettings.mockResolvedValue(settingsState({ memoryMb: 4096 }));
    render(<App />);
    goTo("Settings");
    fireEvent.click(await screen.findByRole("button", { name: "Reset All" }));
    expect(mocked.resetSettings).not.toHaveBeenCalled();
    const modal = await screen.findByRole("dialog", { name: "Reset all settings?" });
    expect(within(modal).getByText(/will not be deleted/i)).toBeTruthy();
    fireEvent.click(within(modal).getByRole("button", { name: "Reset All" }));
    expect(await screen.findByText("All settings were reset to their defaults.")).toBeTruthy();
    expect(mocked.resetSettings).toHaveBeenCalledTimes(1);
  });

  it("tests a Java path and shows the result", async () => {
    mocked.inspectJava.mockResolvedValue(java17Raw);
    render(<App />);
    await goToSettings("Performance");
    fireEvent.change(await screen.findByLabelText("Java executable"), { target: { value: java17Raw.path } });
    fireEvent.click(screen.getByRole("button", { name: "Test this Java" }));
    expect(await screen.findByText(/needs Java 21/)).toBeTruthy();
    expect(mocked.inspectJava).toHaveBeenCalledWith(java17Raw.path);
  });

  it("explains when settings were recovered from a damaged file", async () => {
    mocked.loadSettings.mockResolvedValue(
      settingsState({}, { status: "recoveredFromCorruption", message: "The settings file was damaged." }),
    );
    render(<App />);
    goTo("Settings");
    expect(await screen.findByText("Settings were restored to defaults")).toBeTruthy();
    expect(screen.getByText("The settings file was damaged.")).toBeTruthy();
  });

  it("shows an error and still detects Java when settings cannot be loaded", async () => {
    mocked.loadSettings.mockRejectedValue(new Error("no access"));
    render(<App />);
    goTo("Settings");
    expect(await screen.findByText("Settings could not be loaded")).toBeTruthy();
    await waitFor(() => expect(mocked.detectJava).toHaveBeenCalledWith(null));
  });

  it("applies the reduce-motion setting to the whole window", async () => {
    mocked.loadSettings.mockResolvedValue(settingsState({ reduceMotion: true }));
    render(<App />);
    await waitFor(() => expect(document.documentElement.dataset.reduceMotion).toBe("true"));
  });
});

describe("ErrorBoundary", () => {
  it("shows a readable message instead of a blank window", () => {
    function Boom(): JSX.Element {
      throw new Error("kaboom");
    }
    const spy = vi.spyOn(console, "error").mockImplementation(() => {});
    render(
      <ErrorBoundary>
        <Boom />
      </ErrorBoundary>,
    );
    expect(screen.getByRole("alert").textContent).toContain("kaboom");
    spy.mockRestore();
  });
});

describe("Play", () => {
  const ready = () => mocked.gameStatus.mockResolvedValue(gameStatus({ installed: true, loader: "0.17.0" }));
  const owned = () => {
    mocked.authStatus.mockResolvedValue(authStatus({ state: "signedOut", configured: true, savedLogin: true }));
    mocked.authRestore.mockResolvedValue(authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve }));
  };
  const waitReady = async () => {
    await loaded();
    await screen.findAllByText("Steve");
  };
  /** Sets offline play and its name where they live now: Settings › Launch settings. */
  const playOfflineAs = async (name: string) => {
    await goToSettings("Launch settings");
    fireEvent.click(await screen.findByRole("radio", { name: "Offline name" }));
    fireEvent.change(screen.getByLabelText("Offline player name"), { target: { value: name } });
    goTo("Home");
  };
  beforeEach(() => owned());

  it("shows the chosen version and loader under the branded headline", async () => {
    render(<App />);
    expect(screen.getByRole("heading", { level: 1, name: "Maple Client" })).toBeTruthy();
    expect(screen.getByText(/Minecraft 1\.21\.11 · Fabric/)).toBeTruthy();
    await settled();
  });

  it("lists recently played instances newest first and selects one", async () => {
    mocked.listInstanceViews.mockResolvedValue([
      instanceView({ id: "a", name: "PvP", lastPlayed: 1_700_000_000_000 }),
      instanceView({
        id: "b",
        name: "Building",
        minecraft: "1.20.6",
        loader: "vanilla",
        loaderVersion: null,
        lastPlayed: 1_600_000_000_000,
      }),
    ]);
    ready();
    render(<App />);
    await loaded();
    const recent = await screen.findByRole("region", { name: "Recently played" });
    const cards = within(recent).getAllByRole("article");
    expect(cards).toHaveLength(2);
    expect(cards[0]!.textContent).toContain("PvP");
    expect(cards[1]!.textContent).toContain("Building");
    const firstSvg = cards[0]!.querySelector("svg.inst-icon-minecraft");
    expect(firstSvg?.classList.contains("inst-icon-0")).toBe(true);
    fireEvent.click(within(cards[0]!).getByRole("button", { name: "Select PvP" }));
    expect(window.localStorage.getItem("unlimited.instance")).toBe("a");
    expect((await screen.findAllByText(/Minecraft 1\.21\.11 · Fabric/)).length).toBeGreaterThan(0);
  });

  it("uses the player's custom instance photo instead of the default Minecraft texture when set", async () => {
    window.localStorage.setItem("maple.instanceIcon.custom-1", "data:image/png;base64,CUSTOMDATA");
    mocked.listInstanceViews.mockResolvedValue([
      instanceView({ id: "custom-1", name: "Custom Pack", icon: 0, lastPlayed: 1_700_000_000_000 }),
      instanceView({ id: "default-2", name: "Default Pack", icon: 1, lastPlayed: 1_600_000_000_000 }),
    ]);
    render(<App />);
    await loaded();
    const recent = await screen.findByRole("region", { name: "Recently played" });
    const cards = within(recent).getAllByRole("article");
    expect(cards[0]!.querySelector("img")?.getAttribute("src")).toBe("data:image/png;base64,CUSTOMDATA");
    expect(cards[1]!.querySelector("img")).toBeNull();
    expect(cards[1]!.querySelector("svg.inst-icon-minecraft")?.classList.contains("inst-icon-1")).toBe(true);
  });

  it("sets everything up in one click: downloads the game, then starts it", async () => {
    mocked.installGame.mockImplementation(async () => {
      mocked.gameStatus.mockResolvedValue(gameStatus({ installed: true, loader: "0.17.0" }));
      return { status: "installed", message: null, loader: "0.17.0" };
    });
    mocked.launchGame.mockResolvedValue({ started: true, message: null, logPath: null });
    render(<App />);
    fireEvent.click(await screen.findByRole("button", { name: "Set up & play" }));
    await waitFor(() => expect(mocked.installGame).toHaveBeenCalledWith("1.21.11", "fabric", null));
    await waitFor(() =>
      expect(mocked.launchGame).toHaveBeenCalledWith(
        expect.stringContaining("java"),
        "microsoft",
        null,
        "1.21.11",
        "fabric",
        undefined,
        undefined,
      ),
    );
  });

  it("shows download progress and can cancel", async () => {
    let finish: (r: { status: "installed" | "cancelled" | "failed"; message: string | null; loader: string | null }) => void = () => {};
    mocked.installGame.mockReturnValue(new Promise((resolve) => (finish = resolve)));
    render(<App />);
    fireEvent.click(await screen.findByRole("button", { name: "Set up & play" }));
    await waitFor(() => expect(gameProgressHandler).not.toBeNull());
    act(() => gameProgressHandler?.({ stage: "downloading", done: 50, total: 200, message: "Downloading game files (50 of 200)" }));
    expect(await screen.findByText("Downloading game files (50 of 200)")).toBeTruthy();
    expect((screen.getByLabelText("Game download progress") as HTMLProgressElement).value).toBe(25);
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    expect(mocked.cancelGameInstall).toHaveBeenCalledTimes(1);
    await act(async () => finish({ status: "cancelled", message: null, loader: null }));
    expect(await screen.findByText(/Download cancelled/)).toBeTruthy();
    expect(mocked.launchGame).not.toHaveBeenCalled();
  });

  it("reports a failed game-download cancellation request and clears the cancelling state", async () => {
    mocked.installGame.mockReturnValue(new Promise(() => {}));
    mocked.cancelGameInstall.mockRejectedValue(new Error("installer unavailable"));
    render(<App />);
    fireEvent.click(await screen.findByRole("button", { name: "Set up & play" }));
    await waitFor(() => expect(gameProgressHandler).not.toBeNull());
    act(() => gameProgressHandler?.({ stage: "downloading", done: 50, total: 200, message: "Downloading game files" }));
    fireEvent.click(await screen.findByRole("button", { name: "Cancel" }));

    await waitFor(() => {
      expect(getNotifications().some((notice) => notice.title === "Could not cancel the Minecraft download")).toBe(true);
    });
    expect(await screen.findByRole("button", { name: "Cancel" })).toBeTruthy();
  });

  it("shows why a download failed and does not start the game", async () => {
    mocked.installGame.mockResolvedValue({ status: "failed", message: "Could not connect.", loader: null });
    render(<App />);
    fireEvent.click(await screen.findByRole("button", { name: "Set up & play" }));
    expect((await screen.findAllByText("Game files could not be downloaded")).length).toBeGreaterThan(0);
    expect(screen.getByText("Could not connect.")).toBeTruthy();
    expect(mocked.launchGame).not.toHaveBeenCalled();
  });

  it("installs Java first when it is missing", async () => {
    mocked.detectJava.mockResolvedValue({ installs: [], candidatesChecked: 2 });
    mocked.installJava.mockReturnValue(new Promise<InstallResult>(() => {}));
    render(<App />);
    fireEvent.click(await screen.findByRole("button", { name: "Set up & play" }));
    await waitFor(() => expect(mocked.installJava).toHaveBeenCalledTimes(1));
  });

  it("opens the side account panel with both ways to play when nobody is signed in", async () => {
    mocked.authStatus.mockResolvedValue(authStatus({ state: "signedOut", configured: true }));
    ready();
    render(<App />);
    fireEvent.click(await screen.findByRole("button", { name: "Sign in to play" }));
    const panel = await screen.findByRole("dialog", { name: "Account" });
    expect(within(panel).getByRole("button", { name: "Sign in with Microsoft" })).toBeTruthy();
    expect(within(panel).getByLabelText("Cracked username")).toBeTruthy();
    expect(within(panel).getByRole("button", { name: "Use this name" })).toBeTruthy();
  });

  it("plays as a cracked username chosen in the account panel, straight from Home", async () => {
    mocked.authStatus.mockResolvedValue(authStatus({ state: "signedOut", configured: true }));
    ready();
    mocked.launchGame.mockResolvedValue({ started: true, message: null, logPath: null });
    render(<App />);
    await loaded();
    openAccount();
    fireEvent.change(await screen.findByLabelText("Cracked username"), { target: { value: "Herobrine" } });
    fireEvent.click(screen.getByRole("button", { name: "Use this name" }));
    expect(window.localStorage.getItem("unlimited.username")).toBe("Herobrine");
    expect(window.localStorage.getItem("unlimited.playMode")).toBe("offline");
    expect((await screen.findAllByText("Herobrine")).length).toBeGreaterThan(0);
    fireEvent.click(screen.getByRole("button", { name: "Close account panel" }));
    fireEvent.click(await playButton());
    await waitFor(() =>
      expect(mocked.launchGame).toHaveBeenCalledWith(
        expect.any(String),
        "offline",
        "Herobrine",
        "1.21.11",
        "fabric",
        undefined,
        undefined,
      ),
    );
  });

  it("refuses a cracked username Minecraft would refuse", async () => {
    mocked.authStatus.mockResolvedValue(authStatus());
    ready();
    render(<App />);
    openAccount();
    const field = await screen.findByLabelText("Cracked username");
    fireEvent.change(field, { target: { value: "a" } });
    expect((screen.getByRole("button", { name: "Use this name" }) as HTMLButtonElement).disabled).toBe(true);
    expect(screen.getByText(/3 to 16 characters/)).toBeTruthy();
  });

  it("plays offline without any Microsoft sign-in", async () => {
    mocked.authStatus.mockResolvedValue(authStatus());
    ready();
    mocked.launchGame.mockResolvedValue({ started: true, message: null, logPath: null });
    render(<App />);
    await loaded();
    await playOfflineAs("Alex");
    fireEvent.click(playButton());
    await waitFor(() =>
      expect(mocked.launchGame).toHaveBeenCalledWith(
        expect.any(String),
        "offline",
        "Alex",
        "1.21.11",
        "fabric",
        undefined,
        undefined,
      ),
    );
  });

  it("validates the offline player name before Play is allowed", async () => {
    ready();
    render(<App />);
    await waitReady();
    await playOfflineAs("bad name");
    const play = playButton() as HTMLButtonElement;
    expect(play.disabled).toBe(true);
    expect(screen.getByText(/Choose a valid player name first/)).toBeTruthy();
    await playOfflineAs("Steve_01");
    expect((playButton() as HTMLButtonElement).disabled).toBe(false);
  });

  it("launches offline with the chosen name, version and loader, then shows the running state", async () => {
    ready();
    mocked.launchGame.mockResolvedValue({ started: true, message: null, logPath: "C:\\log.txt" });
    render(<App />);
    await waitReady();
    await playOfflineAs("Steve_01");
    fireEvent.click(playButton());
    await waitFor(() =>
      expect(mocked.launchGame).toHaveBeenCalledWith(
        expect.stringContaining("java"),
        "offline",
        "Steve_01",
        "1.21.11",
        "fabric",
        undefined,
        undefined,
      ),
    );
    expect(await screen.findByRole("timer", { name: /Minecraft running for \d{2}:\d{2}:\d{2}/ })).toBeTruthy();
    expect(document.querySelector(".mh-hero .lp-live-session")).toBeTruthy();
    fireEvent.click(await screen.findByRole("button", { name: "Stop Minecraft" }));
    expect(mocked.stopGame).toHaveBeenCalledTimes(1);
    await waitFor(() => expect(gameExitHandler).not.toBeNull());
    act(() => gameExitHandler?.({ code: 0, logPath: "C:\\log.txt", stopped: false, crash: null }));
    expect(await screen.findByText(/closed normally/)).toBeTruthy();
  });

  it("launches with the signed-in Microsoft account", async () => {
    ready();
    mocked.launchGame.mockResolvedValue({ started: true, message: null, logPath: null });
    render(<App />);
    await waitReady();
    fireEvent.click(playButton());
    await waitFor(() =>
      expect(mocked.launchGame).toHaveBeenCalledWith(
        expect.any(String),
        "microsoft",
        null,
        "1.21.11",
        "fabric",
        undefined,
        undefined,
      ),
    );
  });

  it("shows the reason when Minecraft cannot start", async () => {
    ready();
    mocked.launchGame.mockResolvedValue({ started: false, message: "A game file is missing.", logPath: null });
    render(<App />);
    await waitReady();
    await playOfflineAs("Steve");
    fireEvent.click(playButton());
    expect((await screen.findAllByText("Minecraft could not be started")).length).toBeGreaterThan(0);
    expect((await screen.findAllByText("A game file is missing.")).length).toBeGreaterThan(0);
  });
});

describe("License", () => {
  it("must be accepted before the launcher is used", async () => {
    window.localStorage.removeItem("unlimited.license");
    render(<App />);
    const dialog = await screen.findByRole("dialog", { name: "Maple Client license" });
    expect(within(dialog).getByText(/You need Minecraft/)).toBeTruthy();
    const accept = within(dialog).getByRole("button", { name: "Accept and continue" }) as HTMLButtonElement;
    expect(accept.disabled).toBe(true);
    fireEvent.click(within(dialog).getByRole("checkbox"));
    fireEvent.click(accept);
    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Maple Client license" })).toBeNull());
    expect(window.localStorage.getItem("unlimited.license")).toBe("2");
  });

  it("quits when declined", async () => {
    window.localStorage.removeItem("unlimited.license");
    mocked.quitApp.mockResolvedValue(undefined);
    render(<App />);
    fireEvent.click(await screen.findByRole("button", { name: "Decline and quit" }));
    expect(mocked.quitApp).toHaveBeenCalledTimes(1);
  });

  it("can be read again from About", async () => {
    render(<App />);
    expect(screen.queryByRole("dialog", { name: "Maple Client license" })).toBeNull();
    await goToAbout();
    fireEvent.click(await screen.findByRole("button", { name: "Read the license" }));
    const dialog = await screen.findByRole("dialog", { name: "Maple Client license" });
    fireEvent.click(within(dialog).getByRole("button", { name: "Close" }));
    expect(screen.queryByRole("dialog", { name: "Maple Client license" })).toBeNull();
  });
});

describe("Modpacks", () => {
  it("lists instances as modpacks and adds mods to the chosen one", async () => {
    mocked.listInstanceViews.mockResolvedValue([
      instanceView({ id: "a", name: "PvP", modCount: 3 }),
      instanceView({ id: "b", name: "Building", minecraft: "1.20.6", loader: "vanilla", loaderVersion: null }),
    ]);
    render(<App />);
    await settled();
    goTo("Mods");
    expect(await screen.findByRole("heading", { level: 1, name: "Mod manager" })).toBeTruthy();
    const list = await screen.findByRole("list", { name: "Modpacks" });
    const pvp = within(list).getByRole("button", { name: /PvP/ });
    expect(pvp.textContent).toContain("1.21.11 · Fabric · 3 mods");
    expect(within(list).getByRole("button", { name: /Building/ })).toBeTruthy();
    fireEvent.click(pvp);
    expect(pvp.getAttribute("aria-pressed")).toBe("true");
    expect(window.localStorage.getItem("unlimited.instance")).toBe("a");
  });

  it("aims the mod manager at the modpack that was picked", async () => {
    mocked.listInstanceViews.mockResolvedValue([
      instanceView({ id: "a", name: "PvP", modCount: 3 }),
      instanceView({ id: "b", name: "Building", minecraft: "1.20.6", loader: "vanilla", loaderVersion: null }),
    ]);
    render(<App />);
    await settled();
    goTo("Mods");
    const list = await screen.findByRole("list", { name: "Modpacks" });
    fireEvent.click(within(list).getByRole("button", { name: /Building/ }));
    // The mods below belong to the pack that was picked.
    expect(await screen.findByText(/Installed in your “Building” instance/)).toBeTruthy();
  });
});

describe("Themes", () => {
  it("offers the Website Light and Dark palettes plus Forest, then remembers a choice", async () => {
    window.localStorage.removeItem("unlimited.theme");
    initTheme();
    render(<App />);
    expect(document.documentElement.dataset.theme).toBe("light");
    await goToSettings("Appearance");
    expect(screen.getAllByRole("radio", { name: /theme$/ })).toHaveLength(3);
    fireEvent.click(await screen.findByRole("radio", { name: "Colorful theme" }));
    expect(document.documentElement.dataset.theme).toBe("colorful");
    expect(window.localStorage.getItem("unlimited.theme")).toBe("colorful");
    expect(screen.getByRole("radio", { name: "Colorful theme" }).getAttribute("aria-checked")).toBe("true");
    fireEvent.click(screen.getByRole("radio", { name: "Dark theme" }));
    expect(document.documentElement.dataset.theme).toBe("classic");
  });

  it("asks first-launch players for a look and remembers the answer", async () => {
    window.localStorage.removeItem("unlimited.theme");
    initTheme();
    render(<App />);
    const dialog = await screen.findByRole("dialog", { name: "Maple Client Setup" });
    expect(dialog).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));
    fireEvent.click(await screen.findByRole("radio", { name: "Colorful theme" }));
    expect(document.documentElement.dataset.theme).toBe("colorful");
    expect(window.localStorage.getItem("unlimited.theme")).toBe("colorful");
    await settled();
  });

  it("does not ask again once a theme is saved", async () => {
    initTheme();
    render(<App />);
    expect(screen.queryByRole("dialog", { name: "Maple Client Setup" })).toBeNull();
    await settled();
  });

  it("falls back to the Website Light default when an unknown old theme name is stored", async () => {
    window.localStorage.setItem("unlimited.theme", "ocean");
    initTheme();
    render(<App />);
    expect(document.documentElement.dataset.theme).toBe("light");
  });

  it("offers the Discord community from Settings", async () => {
    render(<App />);
    goTo("Settings");
    fireEvent.click(await screen.findByRole("button", { name: "Join the Discord community" }));
    expect(mocked.openCommunity).toHaveBeenCalledTimes(1);
  });
});

describe("Library", () => {
  it("says when nothing is installed and points at the version grid", async () => {
    render(<App />);
    goTo("Library");
    expect(await screen.findByRole("heading", { level: 1, name: "Versions" })).toBeTruthy();
    expect(await screen.findByRole("heading", { level: 2, name: "Your instances" })).toBeTruthy();
    expect(await screen.findByText(/Nothing is installed yet/)).toBeTruthy();
  });

  it("lists installed instances, selects one and opens its folder", async () => {
    mocked.listInstanceViews.mockResolvedValue([
      instanceView({ id: "a", name: "PvP", modCount: 3, lastPlayed: 1_700_000_000_000 }),
      instanceView({ id: "b", name: "Building", minecraft: "1.20.6", loader: "vanilla", loaderVersion: null }),
    ]);
    mocked.gameStatus.mockResolvedValue(gameStatus({ installed: true, loader: "0.17.0" }));
    mocked.launchGame.mockResolvedValue({ started: true, message: null, logPath: null });
    render(<App />);
    mocked.launchGame.mockResolvedValue({ started: true, message: null, logPath: null });
    await settled();
    goTo("Library");
    expect(await screen.findByRole("heading", { level: 2, name: "PvP" })).toBeTruthy();
    expect(screen.getAllByText(/3 mods/).length).toBeGreaterThan(0);
    expect(screen.getAllByText("Building").length).toBeGreaterThan(0);
    fireEvent.click(screen.getByRole("button", { name: "Open folder for Building" }));
    await waitFor(() => expect(mocked.openInstanceFolder).toHaveBeenCalledWith("b"));
    const rows = screen.getAllByRole("article");
    const building = rows.find((r) => r.textContent?.includes("Building"))!;
    fireEvent.click(within(building).getByRole("button", { name: "Launch" }));
    await waitFor(() => expect(window.localStorage.getItem("unlimited.instance")).toBe("b"));
  });

  it("keeps deletion behind a confirmation and names what its folder holds", async () => {
    mocked.listInstanceViews.mockResolvedValue([instanceView({ id: "a", name: "PvP" })]);
    mocked.instanceContents.mockResolvedValue({ worlds: 2, screenshots: 1, mods: 1, resourcePacks: 0 });
    render(<App />);
    await settled();
    goTo("Library");
    fireEvent.click(await screen.findByRole("button", { name: "Settings for PvP" }));
    const dialog = await screen.findByRole("dialog", { name: "PvP settings" });
    fireEvent.click(within(dialog).getByRole("button", { name: "Delete" }));
    expect(mocked.deleteInstance).not.toHaveBeenCalled();
    expect(await within(dialog).findByText(/this removes 2 worlds, 1 mod, 1 screenshot/)).toBeTruthy();
    fireEvent.click(within(dialog).getByRole("button", { name: "Delete instance" }));
    await waitFor(() => expect(mocked.deleteInstance).toHaveBeenCalledWith("a", false));
  });

  it("creates an instance through the two-step Create instance dialog", async () => {
    mocked.listInstanceViews.mockResolvedValue([]);
    mocked.saveInstance.mockImplementation(async (config) =>
      instanceView({
        id: config.id,
        name: config.name,
        minecraft: config.minecraft,
        loader: config.loader,
        loaderVersion: config.loaderVersion,
      }),
    );
    render(<App />);
    await settled();
    goTo("Library");
    fireEvent.click(await screen.findByRole("button", { name: "Create instance" }));
    const dialog = await screen.findByRole("dialog", { name: "Create instance" });
    // Step one: only the ways to start that work.
    expect(within(dialog).getByRole("button", { name: /Upload a modpack/ })).toBeTruthy();
    expect(within(dialog).queryByText("Not in this build")).toBeNull();
    fireEvent.click(within(dialog).getByRole("button", { name: /Custom setup/ }));
    // Step two: the real configuration is written through the backend.
    // The suggested name follows the version, so an instance is never named after another one.
    const nameField = within(dialog).getByLabelText("Name") as HTMLInputElement;
    const pick = async (version: string) => {
      fireEvent.click(within(dialog).getByRole("button", { name: "Game version" }));
      fireEvent.click(await screen.findByRole("option", { name: version }));
    };
    await pick("1.20.6");
    expect(nameField.value).toBe("Maple 1.20.6");
    // A name the person wrote stays.
    fireEvent.change(nameField, { target: { value: "Survival" } });
    await pick("1.21.11");
    expect(nameField.value).toBe("Survival");
    await pick("1.20.6");
    // Creating waits until Fabric has named the loader build it will install.
    await within(dialog).findByText(/Fabric Loader 0\.17\.0 \+ Maple Client features will be ready/);
    fireEvent.click(within(dialog).getByRole("button", { name: "Create instance" }));
    await waitFor(() => expect(mocked.saveInstance).toHaveBeenCalledTimes(1));
    expect(mocked.saveInstance.mock.calls[0][0]).toMatchObject({
      name: "Survival",
      minecraft: "1.20.6",
      loader: "fabric",
      loaderVersion: "0.17.0",
    });
    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Create instance" })).toBeNull());
  });

  it("inspects and imports a .mrpack modpack from Create instance", async () => {
    const created = instanceView({ id: "pack-1", name: "Fabulously Optimized", minecraft: "1.21.11" });
    mocked.listInstanceViews.mockResolvedValue([]);
    mocked.inspectMrpack.mockResolvedValue({
      fileName: "fabulously.mrpack",
      size: 1024,
      installable: true,
      name: "Fabulously Optimized",
      versionId: "6.0.0",
      summary: "Performance and graphics pack",
      minecraft: "1.21.11",
      loader: "fabric",
      loaderVersion: "0.17.0",
      modCount: 24,
      fileCount: 24,
      overrideCount: 4,
      downloadBytes: 1_500_000,
      unsupportedLoader: null,
      problems: [],
    });
    mocked.installMrpack.mockResolvedValue({
      instance: created,
      installedFiles: 24,
      overrideFiles: 4,
    });
    render(<App />);
    await settled();
    goTo("Library");
    fireEvent.click(await screen.findByRole("button", { name: "Create instance" }));
    const dialog = await screen.findByRole("dialog", { name: "Create instance" });
    fireEvent.click(within(dialog).getByRole("button", { name: /Upload a modpack/ }));
    const fileInput = within(dialog).getByLabelText("Modpack archive (.mrpack)") as HTMLInputElement;
    const packFile = new File(["PK\x03\x04"], "fabulously.mrpack", { type: "application/x-modrinth-modpack+zip" });
    fireEvent.change(fileInput, { target: { files: [packFile] } });
    await within(dialog).findByText("Fabric 0.17.0");
    fireEvent.click(within(dialog).getByRole("button", { name: "Install modpack" }));
    await waitFor(() => expect(mocked.installMrpack).toHaveBeenCalledTimes(1));
    expect(mocked.installMrpack.mock.calls[0][0]).toBe("fabulously.mrpack");
    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Create instance" })).toBeNull());
  });
});

describe("Launch log and crash details", () => {
  const crash = {
    hint: "Minecraft ran out of memory. Give it more in Settings > Memory and RAM.",
    report: "---- Minecraft Crash Report ----\njava.lang.OutOfMemoryError: Java heap space\n",
    reportPath: "C:\\game\\crash-reports\\crash-1.txt",
    logTail: "[main/INFO]: Loading\n[main/ERROR]: Out of memory\n",
  };
  const start = async () => {
    mocked.gameStatus.mockResolvedValue(gameStatus({ installed: true, loader: "0.17.0" }));
    mocked.authStatus.mockResolvedValue(authStatus({ state: "signedOut", configured: true, savedLogin: true }));
    mocked.authRestore.mockResolvedValue(authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve }));
    mocked.launchGame.mockResolvedValue({ started: true, message: null, logPath: "C:\\game\\logs\\maple-launch.log" });
    render(<App />);
    await loaded();
    await screen.findAllByText("Steve");
    fireEvent.click(await playButton());
    await waitFor(() => expect(mocked.launchGame).toHaveBeenCalled());
    await waitFor(() => expect(gameExitHandler).not.toBeNull());
  };

  it("shows what Minecraft prints while it starts, and can copy it", async () => {
    mocked.readGameLog.mockResolvedValue({ text: "[main/INFO]: Loading Minecraft 1.21.11\n", offset: 40 });
    await start();
    fireEvent.click(await screen.findByRole("button", { name: "View log" }));
    const dialog = await screen.findByRole("dialog", { name: "Launch log" });
    expect(await within(dialog).findByText(/Loading Minecraft 1.21.11/)).toBeTruthy();
    fireEvent.click(within(dialog).getByRole("button", { name: "Copy log" }));
    expect(await within(dialog).findByRole("button", { name: /Copied/ })).toBeTruthy();
    fireEvent.click(within(dialog).getByRole("button", { name: "Open logs folder" }));
    expect(mocked.openGameFolder).toHaveBeenCalledWith("logs");
    fireEvent.click(within(dialog).getByRole("button", { name: "Stop Minecraft" }));
    expect(mocked.stopGame).toHaveBeenCalledTimes(1);
    fireEvent.click(within(dialog).getByRole("button", { name: "Close" }));
    expect(screen.queryByRole("dialog", { name: "Launch log" })).toBeNull();
  });

  it("opens the crash details by itself when the game crashes", async () => {
    await start();
    act(() => gameExitHandler?.({ code: 1, logPath: "x", stopped: false, crash }));
    const dialog = await screen.findByRole("dialog", { name: "Minecraft crashed" });
    expect(within(dialog).getByText("Minecraft closed unexpectedly")).toBeTruthy();
    expect(within(dialog).getByText(/ran out of memory/)).toBeTruthy();
    expect(within(dialog).getByLabelText("Crash report text").textContent).toContain("OutOfMemoryError");
    fireEvent.click(within(dialog).getByRole("radio", { name: "Game log" }));
    expect(within(dialog).getByLabelText("Game log text").textContent).toContain("Out of memory");
    fireEvent.click(within(dialog).getByRole("radio", { name: "Crash report" }));
    fireEvent.click(within(dialog).getByRole("button", { name: "Open crash folder" }));
    expect(mocked.openGameFolder).toHaveBeenCalledWith("crash-reports");
    fireEvent.click(within(dialog).getByRole("button", { name: "Close" }));
    expect(screen.queryByRole("dialog", { name: "Minecraft crashed" })).toBeNull();
    // The page keeps a way back to the details.
    expect(screen.getByRole("button", { name: "Crash details" })).toBeTruthy();
  });

  it("does not call it a crash when the person pressed Stop", async () => {
    await start();
    act(() => gameExitHandler?.({ code: 1, logPath: "x", stopped: true, crash: null }));
    expect(await screen.findByText("You stopped Minecraft.")).toBeTruthy();
    expect(screen.queryByRole("dialog", { name: "Minecraft crashed" })).toBeNull();
    expect(screen.getByRole("button", { name: "View log" })).toBeTruthy();
  });
});

describe("Window frame", () => {
  it("draws no window buttons outside the desktop app", async () => {
    render(<App />);
    await settled();
    expect(screen.queryByRole("button", { name: "Close window" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Minimize window" })).toBeNull();
    await goToSettings("Appearance");
    expect(screen.queryByText(/normal Windows title bar/)).toBeNull();
  });
});

describe("Mods", () => {
  const sodium = {
    provider: "modrinth" as const,
    id: "AANobbMI",
    title: "Sodium",
    description: "Fast rendering",
    author: "jellysquid3",
    downloads: 1_500_000,
    iconUrl: null,
    pageUrl: null,
  };
  const withFabric = () => mocked.gameStatus.mockResolvedValue(gameStatus({ installed: true, loader: "0.17.0" }));
  /** Mods belong to an instance, so a test that installs one starts with it chosen. */
  const withInstance = () => {
    window.localStorage.setItem("unlimited.instance", "a");
    mocked.listInstanceViews.mockResolvedValue([
      instanceView({ id: "a", name: "PvP", minecraft: "1.21.11", loader: "fabric" }),
    ]);
  };
  const browse = async () => fireEvent.click((await screen.findAllByRole("button", { name: "Browse mods" }))[0]);

  it("explains that Vanilla cannot load mods and can switch to Fabric", async () => {
    window.localStorage.setItem("unlimited.loader", "vanilla");
    render(<App />);
    goTo("Mods");
    expect(await screen.findByText("Mods need Fabric")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Switch to Fabric" }));
    await waitFor(() => expect(screen.queryByText("Mods need Fabric")).toBeNull());
  });

  it("asks to install the game with Fabric first", async () => {
    render(<App />);
    goTo("Mods");
    expect(await screen.findByText(/Install Minecraft 1.21.11 with Fabric first/)).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Install performance pack" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Install HUD pack" })).toBeNull();
  });

  it("searches Modrinth for the chosen version and installs a mod", async () => {
    withInstance();
    withFabric();
    mocked.searchMods.mockResolvedValue({ hits: [sodium], total: 1 });
    mocked.installMod.mockResolvedValue({ installed: ["sodium.jar", "fabric-api.jar"], present: [] });
    render(<App />);
    goTo("Mods");
    await browse();
    expect(await screen.findByRole("heading", { name: "Sodium" })).toBeTruthy();
    expect(mocked.searchMods).toHaveBeenCalledWith("modrinth", "", "1.21.11", 0);
    expect(screen.getByText("1.5M")).toBeTruthy();

    fireEvent.change(screen.getByLabelText("Search mods"), { target: { value: "sod" } });
    fireEvent.submit(screen.getByRole("search"));
    await waitFor(() => expect(mocked.searchMods).toHaveBeenLastCalledWith("modrinth", "sod", "1.21.11", 0));

    const install = await screen.findByRole("button", { name: "Install Sodium" });
    await waitFor(() => expect((install as HTMLButtonElement).disabled).toBe(false));
    mocked.listMods.mockResolvedValue([{ fileName: "sodium.jar", size: 2_097_152 }]);
    fireEvent.click(install);
    await waitFor(() => expect(mocked.installMod).toHaveBeenCalledWith("modrinth", "AANobbMI", "1.21.11", "a"));
    // The card itself says so, and the notification names what came with it.
    expect(await screen.findByRole("button", { name: "Sodium is installed" })).toBeTruthy();
    expect(await screen.findByText("Sodium is installed, with 1 other mod it needs.")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Back to my mods" }));
    const shelfRow = (await screen.findByRole("switch", { name: "Disable sodium.jar" })).closest("li") as HTMLElement;
    expect(within(shelfRow).getByText("sodium.jar")).toBeTruthy();
    expect(within(shelfRow).getByText("2.0 MB")).toBeTruthy();
  });

  it("removes an installed mod", async () => {
    withInstance();
    withFabric();
    mocked.listMods.mockResolvedValue([{ fileName: "lithium.jar", size: 1024 }]);
    mocked.removeMod.mockResolvedValue(undefined);
    render(<App />);
    goTo("Mods");

    fireEvent.click(await screen.findByRole("button", { name: "Remove lithium.jar" }));
    await waitFor(() => expect(mocked.removeMod).toHaveBeenCalledWith("1.21.11", "lithium.jar", "a"));
  });

  it("switches an installed mod off and on without deleting it", async () => {
    withFabric();
    mocked.listMods.mockResolvedValue([
      { fileName: "lithium.jar", size: 1024, enabled: true },
      { fileName: "sodium.jar.disabled", size: 2048, enabled: false },
    ]);
    mocked.setModEnabled.mockResolvedValue("lithium.jar.disabled");
    render(<App />);
    goTo("Mods");
    fireEvent.click(await screen.findByRole("switch", { name: "Disable lithium.jar" }));
    await waitFor(() => expect(mocked.setModEnabled).toHaveBeenCalledWith("1.21.11", "lithium.jar", false));
    const off = await screen.findByRole("switch", { name: "Enable sodium.jar" });
    expect(off.getAttribute("aria-checked")).toBe("false");
    fireEvent.click(off);
    await waitFor(() => expect(mocked.setModEnabled).toHaveBeenCalledWith("1.21.11", "sodium.jar.disabled", true));
  });

  it("says what an installed mod is missing and installs it", async () => {
    withFabric();
    mocked.listMods.mockResolvedValue([{ fileName: "iris.jar", name: "Iris", size: 1024, enabled: true }]);
    const iris = { fileName: "iris.jar", projectId: "YL57xq9U", versionId: "v7", versionName: "1.7", update: null, neededBy: [] };
    mocked.modLibraryState.mockResolvedValue({
      online: true,
      message: null,
      checked: true,
      mods: [{ ...iris, problems: ["Needs the mod “sodium”, which is not installed."] }],
    });
    mocked.installModVersion.mockResolvedValue({ installed: ["sodium.jar"], present: ["iris.jar"], removed: [] });
    render(<App />);
    goTo("Mods");
    expect(await screen.findByText(/which is not installed/)).toBeTruthy();
    mocked.modLibraryState.mockResolvedValue({ online: true, message: null, checked: true, mods: [{ ...iris, problems: [] }] });
    fireEvent.click(screen.getByRole("button", { name: "Install what Iris needs" }));
    await waitFor(() => expect(mocked.installModVersion.mock.calls[0]?.slice(0, 3)).toEqual(["YL57xq9U", "v7", "1.21.11"]));
    expect(mocked.installModVersion.mock.calls[0]?.[4]).toEqual(["iris.jar"]);
    await waitFor(() => expect(screen.queryByText(/which is not installed/)).toBeNull());
  });

  it("filters installed mods by name and by whether they are on", async () => {
    withFabric();
    mocked.listMods.mockResolvedValue([
      { fileName: "lithium.jar", size: 1024 },
      { fileName: "sodium.jar.disabled", size: 2048, enabled: false },
    ]);
    render(<App />);
    goTo("Mods");
    await screen.findByRole("switch", { name: "Disable lithium.jar" });
    fireEvent.change(screen.getByLabelText("Filter installed mods"), { target: { value: "sod" } });
    expect(screen.queryByRole("switch", { name: "Disable lithium.jar" })).toBeNull();
    expect(screen.getByRole("switch", { name: "Enable sodium.jar" })).toBeTruthy();
    fireEvent.change(screen.getByLabelText("Filter installed mods"), { target: { value: "" } });
    fireEvent.click(screen.getByRole("radio", { name: "On" }));
    expect(screen.queryByRole("switch", { name: "Enable sodium.jar" })).toBeNull();
    expect(screen.getByRole("switch", { name: "Disable lithium.jar" })).toBeTruthy();
  });

  it("shows why a mod could not be installed", async () => {
    withInstance();
    withFabric();
    mocked.searchMods.mockResolvedValue({ hits: [sodium], total: 1 });
    mocked.installMod.mockRejectedValue(new Error("No version of this mod is available."));
    render(<App />);
    goTo("Mods");
    await browse();
    const install = await screen.findByRole("button", { name: "Install Sodium" });
    await waitFor(() => expect((install as HTMLButtonElement).disabled).toBe(false));
    fireEvent.click(install);
    expect(await screen.findByText(/No version of this mod is available/)).toBeTruthy();
  });

  it("does not show CurseForge and browses Modrinth directly", async () => {
    mocked.searchMods.mockResolvedValue({ hits: [sodium], total: 1 });
    render(<App />);
    goTo("Mods");
    await browse();
    expect(screen.queryByRole("tab", { name: "CurseForge" })).toBeNull();
    expect(screen.queryByText(/needs an API key/)).toBeNull();
    expect(await screen.findByRole("heading", { name: "Sodium" })).toBeTruthy();
  });

  it("narrows the search by category and can clear the filter", async () => {
    withFabric();
    mocked.searchMods.mockResolvedValue({ hits: [sodium], total: 1 });
    render(<App />);
    goTo("Mods");
    await browse();
    await screen.findByRole("heading", { name: "Sodium" });
    fireEvent.click(screen.getByRole("button", { name: "Optimization" }));
    await waitFor(() =>
      expect(mocked.searchMods).toHaveBeenLastCalledWith("modrinth", "", "1.21.11", 0, "optimization"),
    );
    // A second one narrows it further, and "every server" is a filter like the others.
    fireEvent.click(screen.getByRole("button", { name: "Utility" }));
    fireEvent.click(screen.getByRole("button", { name: "Works on every server" }));
    await waitFor(() =>
      expect(mocked.searchMods).toHaveBeenLastCalledWith("modrinth", "", "1.21.11", 0, "optimization,utility,any-server"),
    );
    // The unfiltered page is still known, so going back to it asks nobody.
    const asked = mocked.searchMods.mock.calls.length;
    fireEvent.click(screen.getByRole("button", { name: "Clear filters" }));
    await waitFor(() => expect(screen.getByRole("button", { name: "Optimization" }).getAttribute("aria-pressed")).toBe("false"));
    expect(mocked.searchMods.mock.calls.length).toBe(asked);
  });

  it("starts in the mod manager and lets you go back from browsing", async () => {
    withFabric();
    render(<App />);
    goTo("Mods");
    expect(await screen.findByRole("heading", { level: 1, name: "Mod manager" })).toBeTruthy();
    await browse();
    expect(await screen.findByRole("heading", { level: 1, name: "Browse mods" })).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Back to my mods" }));
    expect(await screen.findByRole("heading", { level: 1, name: "Mod manager" })).toBeTruthy();
  });

  it("shows the name, version and author the mod file itself carries in its shelf row", async () => {
    withFabric();
    mocked.listMods.mockResolvedValue([
      {
        fileName: "sodium-fabric.jar",
        size: 2_097_152,
        enabled: true,
        name: "Sodium",
        version: "0.6.0",
        description: "A modern rendering engine.",
        authors: ["JellySquid"],
        icon: "data:image/png;base64,AAAA",
      },
    ]);
    render(<App />);
    goTo("Mods");
    const toggle = await screen.findByRole("switch", { name: "Disable sodium-fabric.jar" });
    const row = toggle.closest("li") as HTMLElement;
    expect(within(row).getByText("Sodium")).toBeTruthy();
    expect(within(row).getByText("0.6.0")).toBeTruthy();
    expect(within(row).getByText(/JellySquid/)).toBeTruthy();
    expect(within(row).getByText("sodium-fabric.jar")).toBeTruthy();
  });

  it("opens a version popup window showing compatibility with the target instance", async () => {
    withInstance();
    withFabric();
    mocked.searchMods.mockResolvedValue({ hits: [sodium], total: 1 });
    mocked.allModVersions.mockResolvedValue([
      {
        id: "ver-ok",
        name: "mc1.21.11-0.6.5",
        versionType: "release",
        downloads: 9000,
        published: "2026-01-15T00:00:00Z",
        gameVersions: ["1.21.11"],
        loaders: ["fabric"],
      },
      {
        id: "ver-old",
        name: "mc1.20.4-0.5.8",
        versionType: "release",
        downloads: 5000,
        published: "2024-06-01T00:00:00Z",
        gameVersions: ["1.20.4"],
        loaders: ["fabric"],
      },
    ]);
    mocked.installModVersion.mockResolvedValue({ installed: ["sodium-0.6.5.jar"], present: [], removed: [] });

    render(<App />);
    goTo("Mods");
    await browse();
    fireEvent.click(await screen.findByRole("button", { name: "Sodium" }));

    const dialog = await screen.findByRole("dialog", { name: "Sodium" });
    fireEvent.click(within(dialog).getByRole("tab", { name: "Versions" }));
    expect(await within(dialog).findByText("1 of 2 versions fit Minecraft 1.21.11 with Fabric.")).toBeTruthy();
    // Versions that do not fit are out of the way, and never installable.
    expect(within(dialog).queryByText("mc1.20.4-0.5.8")).toBeNull();
    fireEvent.click(within(dialog).getByRole("button", { name: "Show the others too" }));
    expect((within(dialog).getByRole("button", { name: "Install mc1.20.4-0.5.8" }) as HTMLButtonElement).disabled).toBe(true);

    const install = within(dialog).getByRole("button", { name: "Install mc1.21.11-0.6.5" }) as HTMLButtonElement;
    await waitFor(() => expect(install.disabled).toBe(false));
    fireEvent.click(install);
    await waitFor(() =>
      expect(mocked.installModVersion).toHaveBeenCalledWith("AANobbMI", "ver-ok", "1.21.11", "a", []),
    );
  });
});

describe("Accounts page", () => {
  it("shows the Microsoft account, offline play and how credentials are kept", async () => {
    render(<App />);
    await goToAccounts();
    expect(await screen.findByRole("heading", { level: 1, name: "Accounts" })).toBeTruthy();
    expect(screen.getByText("Offline play")).toBeTruthy();
    expect(screen.getByText(/Windows Credential Manager/)).toBeTruthy();
    await waitFor(() => expect(mocked.detectJava).toHaveBeenCalled());
  });

  it("shows the signed-in profile and can sign out", async () => {
    mocked.authStatus.mockResolvedValue(authStatus({ state: "signedOut", configured: true, savedLogin: true }));
    mocked.authRestore.mockResolvedValue(authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve }));
    mocked.authSignOut.mockResolvedValue(authStatus({ state: "signedOut", configured: true }));
    render(<App />);
    await settled();
    await goToAccounts();
    expect((await screen.findAllByText("Steve")).length).toBeGreaterThan(0);
    fireEvent.click(await screen.findByRole("button", { name: /Sign out/ }));
    await waitFor(() => expect(mocked.authSignOut).toHaveBeenCalledTimes(1));
  });

  it("shows a storage failure instead of claiming sign-out succeeded", async () => {
    mocked.authStatus.mockResolvedValue(authStatus({ state: "signedOut", configured: true, savedLogin: true }));
    mocked.authRestore.mockResolvedValue(authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve }));
    mocked.authSignOut.mockRejectedValue(new Error("The saved Microsoft login could not be removed."));

    render(<App />);
    await settled();
    await goToAccounts();
    fireEvent.click(await screen.findByRole("button", { name: /Sign out/ }));

    expect((await screen.findAllByText("The saved Microsoft login could not be removed.")).length).toBeGreaterThan(0);
  });

  it("does not open the account menu on top of the Accounts page", async () => {
    render(<App />);
    await goToAccounts();
    openAccount();
    expect(screen.queryByRole("dialog", { name: "Account" })).toBeNull();
    await waitFor(() => expect(mocked.detectJava).toHaveBeenCalled());
  });

  it("shows the username and skin without technical UUID clutter, and links to the Character page", async () => {
    mocked.authStatus.mockResolvedValue(authStatus({ state: "signedOut", configured: true, savedLogin: true }));
    mocked.authRestore.mockResolvedValue(authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve }));
    render(<App />);
    await settled();
    await goToAccounts();
    expect((await screen.findAllByText("Steve")).length).toBeGreaterThan(0);
    expect(screen.queryByText("01234567-89ab-cdef-0123-456789abcdef")).toBeNull();
    expect(screen.queryByRole("button", { name: /Copy Minecraft UUID/i })).toBeNull();
    expect(screen.queryByText("Ownership")).toBeNull();
    expect(screen.queryByText("Skin model")).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Change skin" }));
    expect(await screen.findByRole("heading", { level: 1, name: "Skins" })).toBeTruthy();
  });
});

describe("Skins page", () => {
  const skin = (extra: Partial<import("../src/api/types").SkinEntry> = {}): import("../src/api/types").SkinEntry => ({
    id: "alex",
    name: "Alex",
    model: "classic",
    source: "file",
    dataUrl: "data:image/png;base64,AAAA",
    ...extra,
  });
  const signedIn = () => {
    mocked.authStatus.mockResolvedValue(authStatus({ state: "signedOut", configured: true, savedLogin: true }));
    mocked.authRestore.mockResolvedValue(authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve }));
  };

  it("shows an empty state when the library has no skins", async () => {
    render(<App />);
    goTo("Character");
    expect(await screen.findByRole("heading", { level: 2, name: "No skins yet" })).toBeTruthy();
    expect(screen.getByRole("button", { name: /Choose a PNG file/ })).toBeTruthy();
    await waitFor(() => expect(mocked.detectJava).toHaveBeenCalled());
  });

  it("adds a skin from a username and a link", async () => {
    mocked.addSkinPlayer.mockResolvedValue(skin({ id: "notch", name: "Notch", source: "player:Notch" }));
    mocked.addSkinUrl.mockResolvedValue(skin({ id: "link", name: "Skin from a link", source: "url" }));
    render(<App />);
    goTo("Character");
    const input = await screen.findByLabelText("Username or skin link");
    fireEvent.change(input, { target: { value: "Notch" } });
    fireEvent.click(screen.getByRole("button", { name: "Add" }));
    await waitFor(() => expect(mocked.addSkinPlayer).toHaveBeenCalledWith("Notch"));
    expect(await screen.findByText(/Added “Notch”/)).toBeTruthy();

    fireEvent.click(screen.getByRole("radio", { name: "Slim for new skins" }));
    fireEvent.change(screen.getByLabelText("Username or skin link"), {
      target: { value: "https://textures.minecraft.net/texture/abc" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Add" }));
    await waitFor(() =>
      expect(mocked.addSkinUrl).toHaveBeenCalledWith("https://textures.minecraft.net/texture/abc", "Skin from a link", "slim"),
    );
  });

  it("asks for something to add when the box is empty", async () => {
    render(<App />);
    goTo("Character");
    await screen.findByLabelText("Username or skin link");
    fireEvent.click(screen.getByRole("button", { name: "Add" }));
    expect(await screen.findByText(/Enter a Minecraft username or a skin link first/)).toBeTruthy();
    expect(mocked.addSkinPlayer).not.toHaveBeenCalled();
  });

  it("lists saved skins, changes the type and removes one after a second click", async () => {
    mocked.listSkins.mockResolvedValue([skin(), skin({ id: "bob", name: "Bob", model: "slim" })]);
    mocked.setSkinModel.mockResolvedValue(skin({ model: "slim" }));
    mocked.removeSkin.mockResolvedValue(undefined);
    render(<App />);
    goTo("Character");
    expect(await screen.findByRole("button", { name: "Select Alex" })).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Select Bob" }));
    expect(screen.getByRole("button", { name: "Select Bob" }).getAttribute("aria-pressed")).toBe("true");

    fireEvent.click(screen.getByRole("button", { name: "Select Alex" }));
    const types = screen.getByRole("radiogroup", { name: "Skin type" });
    fireEvent.click(within(types).getByRole("radio", { name: "Slim" }));
    await waitFor(() => expect(mocked.setSkinModel).toHaveBeenCalledWith("alex", "slim"));

    fireEvent.click(screen.getByRole("button", { name: "Remove Alex" }));
    expect(mocked.removeSkin).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Confirm removing Alex" }));
    await waitFor(() => expect(mocked.removeSkin).toHaveBeenCalledWith("alex"));
  });

  it("will not apply a skin while signed out, and says why", async () => {
    mocked.listSkins.mockResolvedValue([skin()]);
    render(<App />);
    goTo("Character");
    const apply = await screen.findByRole("button", { name: "Apply to my account" });
    expect((apply as HTMLButtonElement).disabled).toBe(true);
    expect(screen.getByText(/Sign in with Microsoft to change your account's skin/)).toBeTruthy();
  });

  it("applies the chosen skin to a signed-in account and marks it in use", async () => {
    signedIn();
    mocked.listSkins.mockResolvedValue([skin()]);
    mocked.applySkin.mockResolvedValue(undefined);
    render(<App />);
    await settled();
    goTo("Character");
    const apply = await screen.findByRole("button", { name: "Apply to my account" });
    await waitFor(() => expect((apply as HTMLButtonElement).disabled).toBe(false));
    fireEvent.click(apply);
    await waitFor(() => expect(mocked.applySkin).toHaveBeenCalledWith("alex"));
    expect(await screen.findByText("In use")).toBeTruthy();
    expect(window.localStorage.getItem("cirrus.appliedSkin")).toBe("alex");
  });

  it("shows an honest empty state when the account has no cape", async () => {
    signedIn();
    mocked.listSkins.mockResolvedValue([]);
    render(<App />);
    await settled();
    goTo("Character");
    expect(await screen.findByText("No cape equipped")).toBeTruthy();
    expect(screen.getByText(/Capes can only be equipped on minecraft.net/)).toBeTruthy();
    expect(screen.queryByText(/Cirrus Cloud/)).toBeNull();
  });

  it("shows the cape the account actually has equipped and adds no cosmetics", async () => {
    signedIn();
    mocked.playerAppearance.mockResolvedValue(appearance({ cape: "data:image/png;base64,CCCC" }));
    mocked.listSkins.mockResolvedValue([]);
    render(<App />);
    await settled();
    goTo("Character");
    expect(await screen.findByText("Equipped and synced")).toBeTruthy();
    expect(screen.getByText("Account cape")).toBeTruthy();
    expect(screen.queryByText(/Cirrus Cloud/)).toBeNull();
    expect(mocked.applySkin).not.toHaveBeenCalled();
  });

  it("uploads a PNG to the library and applies it to the account", async () => {
    signedIn();
    const uploaded = skin({ id: "hero", name: "hero" });
    mocked.listSkins.mockResolvedValueOnce([]).mockResolvedValue([uploaded]);
    mocked.addSkinFile.mockResolvedValue(uploaded);
    mocked.applySkin.mockResolvedValue(undefined);
    render(<App />);
    await settled();
    goTo("Character");
    const file = new File([new Uint8Array([137, 80, 78, 71])], "hero.png", { type: "image/png" });
    fireEvent.change(screen.getByLabelText("Skin file"), { target: { files: [file] } });
    await waitFor(() => expect(mocked.addSkinFile).toHaveBeenCalledTimes(1));
    const [name, model] = mocked.addSkinFile.mock.calls[0]!;
    expect(name).toBe("hero");
    expect(model).toBe("classic");
    fireEvent.click(await screen.findByRole("button", { name: "Apply to my account" }));
    await waitFor(() => expect(mocked.applySkin).toHaveBeenCalledWith("hero"));
  });

  it("zooms the character preview without touching the account", async () => {
    signedIn();
    mocked.listSkins.mockResolvedValue([skin()]);
    render(<App />);
    await settled();
    goTo("Character");
    const zoomIn = await screen.findByRole("button", { name: "Zoom in" });
    const zoomOut = screen.getByRole("button", { name: "Zoom out" });
    expect(screen.getByText("100%")).toBeTruthy();
    fireEvent.click(zoomIn);
    fireEvent.click(zoomIn);
    expect(screen.getByText("118%")).toBeTruthy();
    fireEvent.click(zoomOut);
    expect(screen.getByText("109%")).toBeTruthy();
    expect(mocked.applySkin).not.toHaveBeenCalled();
  });

  it("restores the skin that was in use before the last change", async () => {
    signedIn();
    mocked.listSkins.mockResolvedValue([
      skin({ id: "alex", name: "Alex" }),
      skin({ id: "bob", name: "Bob" }),
    ]);
    mocked.applySkin.mockResolvedValue(undefined);
    window.localStorage.setItem("cirrus.appliedSkin", "bob");
    window.localStorage.setItem("cirrus.previousSkin", "alex");
    render(<App />);
    await settled();
    goTo("Character");
    const restore = await screen.findByRole("button", { name: "Restore previous skin" });
    fireEvent.click(restore);
    await waitFor(() => expect(mocked.applySkin).toHaveBeenCalledWith("alex"));
    expect(await screen.findByText("Restored “Alex”.")).toBeTruthy();
  });

  it("shows why a skin could not be applied", async () => {
    signedIn();
    mocked.listSkins.mockResolvedValue([skin()]);
    mocked.applySkin.mockRejectedValue(new Error("Minecraft rejected the skin."));
    render(<App />);
    await settled();
    goTo("Character");
    const apply = await screen.findByRole("button", { name: "Apply to my account" });
    await waitFor(() => expect((apply as HTMLButtonElement).disabled).toBe(false));
    fireEvent.click(apply);
    expect(await screen.findByText(/Minecraft rejected the skin/)).toBeTruthy();
  });

  it("hides the default skin list and assigns a random default skin automatically in offline mode", async () => {
    window.localStorage.setItem("unlimited.playMode", "offline");
    window.localStorage.setItem("unlimited.username", "OfflineTester");
    render(<App />);
    goTo("Character");
    expect(await screen.findByText("Random offline skin")).toBeTruthy();
    expect(screen.queryByText("Default Minecraft skins")).toBeNull();
    expect(screen.queryByRole("list", { name: "Official Minecraft default skins" })).toBeNull();
    expect(screen.queryByLabelText("Choose player model")).toBeNull();
  });
});

describe("About page", () => {
  it("keeps the client version in Settings Info while showing the tagline and community link on About", async () => {
    render(<App />);
    await goToAbout();
    await screen.findByText("Your world, your way.");
    expect(screen.queryByText(/Version 0\.1\.0/)).toBeNull();
    expect(screen.getByText(/no GitHub page to visit/i)).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Open Discord" }));
    expect(mocked.openCommunity).toHaveBeenCalledTimes(1);
    expect(screen.queryByRole("button", { name: /GitHub/i })).toBeNull();
    await waitFor(() => expect(mocked.detectJava).toHaveBeenCalled());

    await goToSettings("Info");
    expect(await screen.findByText(/v0\.1\.0/, { selector: ".settings-panel *" })).toBeTruthy();
  });

  it("opens the license from About", async () => {
    render(<App />);
    await goToAbout();
    fireEvent.click(await screen.findByRole("button", { name: "Read the license" }));
    expect(await screen.findByRole("dialog", { name: "Maple Client license" })).toBeTruthy();
    await waitFor(() => expect(mocked.detectJava).toHaveBeenCalled());
  });

  it("shows an error when a link cannot be opened", async () => {
    mocked.openCommunity.mockRejectedValue(new Error("no browser"));
    render(<App />);
    await goToAbout();
    fireEvent.click(await screen.findByRole("button", { name: "Open Discord" }));
    expect(await screen.findByText("no browser")).toBeTruthy();
    await waitFor(() => expect(mocked.detectJava).toHaveBeenCalled());
  });
});

describe("Versions Installed filter", () => {
  it("shows only actually installed versions and hides uninstalled chips from the same family", async () => {
    mocked.listVersionCatalog.mockResolvedValue([
      { id: "1.21.11", kind: "release", released: "2025-12-02T10:00:00+00:00", supported: true, javaMajor: 21 },
      { id: "1.21.4", kind: "release", released: "2024-12-03T10:00:00+00:00", supported: true, javaMajor: 21 },
      { id: "1.20.4", kind: "release", released: "2023-12-07T10:00:00+00:00", supported: true, javaMajor: 17 },
    ]);
    mocked.gameStatus.mockResolvedValue({
      installed: false,
      minecraft: "1.21.11",
      loader: "0.17.0",
      gameDir: "C:\\game",
      running: false,
    });
    mocked.listInstanceViews.mockResolvedValue([
      {
        id: "inst-1214",
        name: "Survival 1.21.4",
        minecraft: "1.21.4",
        loader: "fabric",
        loaderVersion: "0.16.9",
        javaPath: null,
        memoryMb: 4096,
        jvmArgs: "",
        width: null,
        height: null,
        fullscreen: false,
        icon: "grass",
        group: null,
        createdAt: 1,
        lastPlayed: 2,
        playtimeMs: 0,
        sessions: 0,
        serverAddress: null,
        gameDir: "C:\\game\\instances\\inst-1214",
        modCount: 0,
        disabledModCount: 0,
        defaultInstance: false,
        optifine: null,
      } as unknown as import("../src/api/types").InstanceView,
    ]);
    render(<App />);
    goTo("Versions");
    fireEvent.click(await screen.findByRole("radio", { name: "Installed" }));
    const grid = document.querySelector(".vx-grid");
    expect(grid).not.toBeNull();
    expect(within(grid as HTMLElement).getByRole("button", { name: "1.21.4" })).toBeTruthy();
    expect(within(grid as HTMLElement).queryByRole("button", { name: "1.21.11" })).toBeNull();
    expect(within(grid as HTMLElement).queryByRole("button", { name: "1.20.4" })).toBeNull();
  });

  it("shows a dedicated empty state when nothing is installed", async () => {
    mocked.listVersionCatalog.mockResolvedValue([
      { id: "1.21.11", kind: "release", released: "2025-12-02T10:00:00+00:00", supported: true, javaMajor: 21 },
    ]);
    mocked.listInstanceViews.mockResolvedValue([]);
    mocked.gameStatus.mockResolvedValue({
      installed: false,
      minecraft: "1.21.11",
      loader: "0.17.0",
      gameDir: "C:\\game",
      running: false,
    });
    render(<App />);
    goTo("Versions");
    fireEvent.click(await screen.findByRole("radio", { name: "Installed" }));
    expect(await screen.findByRole("heading", { name: "No versions installed yet" })).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Browse all versions" }));
    expect(await screen.findByRole("button", { name: "1.21.11" })).toBeTruthy();
  });
});

describe("Versions", () => {
  const catalog = () => {
    mocked.listVersionCatalog.mockResolvedValue([
      { id: "1.21.11", kind: "release", released: "2025-12-02T10:00:00+00:00", supported: true, javaMajor: 21 },
      { id: "1.21.1", kind: "release", released: "2024-08-08T10:00:00+00:00", supported: true, javaMajor: 21 },
      { id: "1.20.6", kind: "release", released: "2024-04-29T10:00:00+00:00", supported: true, javaMajor: 21 },
      { id: "1.12.2", kind: "release", released: "2017-09-18T10:00:00+00:00", supported: true, javaMajor: 8 },
      { id: "1.8.9", kind: "release", released: "2015-12-09T10:00:00+00:00", supported: true, javaMajor: 8 },
      { id: "25w45a", kind: "snapshot", released: "2025-11-05T10:00:00+00:00", supported: false, javaMajor: 21 },
    ]);
  };
  it("groups releases into families with their own artwork instead of one list", async () => {
    catalog();
    render(<App />);
    goTo("Versions");
    expect(await screen.findByRole("heading", { level: 1, name: "Versions" })).toBeTruthy();
    expect(await screen.findByRole("button", { name: "Minecraft 1.21" })).toBeTruthy();
    expect(screen.getByRole("button", { name: "Minecraft 1.12" })).toBeTruthy();
    const art = Array.from(document.querySelectorAll("img.vx-card-art")).map((img) => img.getAttribute("src"));
    expect(art.length).toBeGreaterThan(1);
    expect(new Set(art).size).toBeGreaterThan(1);
    // Snapshots sit behind the toggle and are never offered as an install here.
    expect(screen.queryByText("25w45a")).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Snapshots" }));
    expect(await screen.findByText("25w45a")).toBeTruthy();
    expect(screen.getByText(/none installable here/)).toBeTruthy();
  });

  it("puts a family's releases on its card and fills the panel when one is chosen", async () => {
    catalog();
    render(<App />);
    goTo("Versions");
    expect(await screen.findByRole("button", { name: "1.21.11" })).toBeTruthy();
    expect(screen.getByRole("button", { name: "1.21.1" })).toBeTruthy();
    // Newest release of the family is the one the card itself chooses.
    fireEvent.click(screen.getByRole("button", { name: "Minecraft 1.12" }));
    expect(screen.getByLabelText("Minecraft 1.12.2").textContent).toContain("1.12.2");
    fireEvent.click(screen.getByRole("button", { name: "1.21.1" }));
    const panel = screen.getByLabelText("Minecraft 1.21.1");
    expect(panel.textContent).toContain("1.21.1");
    expect(panel.textContent).toContain("Vanilla");
  });

  it("searches across families and hides what does not match", async () => {
    catalog();
    render(<App />);
    goTo("Versions");
    await screen.findByRole("button", { name: "Minecraft 1.21" });
    fireEvent.change(screen.getByLabelText("Search a version"), { target: { value: "1.12" } });
    expect(await screen.findByRole("button", { name: "Minecraft 1.12" })).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Minecraft 1.21" })).toBeNull();
    expect(screen.getByRole("button", { name: "1.12.2" })).toBeTruthy();
  });

  it("shows an instance beside the release it was built from", async () => {
    catalog();
    mocked.listInstanceViews.mockResolvedValue([instanceView({ id: "a", minecraft: "1.21.11" })]);
    render(<App />);
    await settled();
    goTo("Versions");
    await screen.findByRole("button", { name: "Minecraft 1.21" });
    expect(document.querySelector(".vx-card-installed")?.textContent).toContain("1");
    const panel = screen.getByLabelText("Minecraft 1.21.11");
    expect(within(panel).getByRole("button", { name: /Fabric 1\.21\.11/ })).toBeTruthy();
  });

  it("offers Vanilla and Fabric with their own marks, and installs the chosen one", async () => {
    catalog();
    mocked.installGame.mockResolvedValue({ status: "installed", message: null, loader: "0.17.0" });
    render(<App />);
    goTo("Versions");
    fireEvent.click(await screen.findByRole("button", { name: "Install 1.21.11" }));
    const dialog = await screen.findByRole("dialog", { name: "Install Minecraft 1.21.11" });
    expect(within(dialog).getByRole("radio", { name: /^Fabric/ })).toBeTruthy();
    expect(within(dialog).getByRole("radio", { name: /^Vanilla/ })).toBeTruthy();
    // OptiFine is downloaded on Versions for classic Vanilla builds, and the dialog says so.
    expect(within(dialog).getByText(/supported on classic Vanilla versions/)).toBeTruthy();
    // The recommended Fabric loader is preselected and can be changed before installing.
    expect(await within(dialog).findByRole("button", { name: "Fabric Loader version" })).toBeTruthy();
    fireEvent.click(within(dialog).getByRole("radio", { name: /^Vanilla/ }));
    fireEvent.click(within(dialog).getByRole("button", { name: "Install Vanilla" }));
    await waitFor(() => expect(mocked.installGame).toHaveBeenCalledWith("1.21.11", "vanilla", null));
  });

  it("downloads OptiFine directly or installs a local jar on 1.8.9, where Fabric is offered too", async () => {
    catalog();
    const vanilla189 = instanceView({
      id: "a",
      minecraft: "1.8.9",
      loader: "vanilla",
      loaderVersion: null,
      name: "Minecraft 1.8.9",
    });
    mocked.listInstanceViews.mockResolvedValue([vanilla189]);
    mocked.listOptifineEditions.mockResolvedValue([
      {
        fileName: "OptiFine_1.8.9_HD_U_M5.jar",
        edition: "HD_U_M5",
        minecraft: "1.8.9",
        preview: false,
      },
    ]);
    mocked.downloadOptifine.mockResolvedValue({ ...vanilla189, optifine: "1.8.9_HD_U_M5" });
    mocked.installOptifine.mockResolvedValue({ ...vanilla189, optifine: "1.8.9_HD_U_M5" });
    render(<App />);
    await settled();
    goTo("Versions");
    fireEvent.click(await screen.findByRole("button", { name: "1.8.9" }));
    const fabricRadio = screen.getByRole("radio", { name: "Fabric" }) as HTMLButtonElement;
    expect(fabricRadio.disabled).toBe(false);
    fireEvent.click(screen.getByRole("radio", { name: "Vanilla" }));

    fireEvent.click(await screen.findByRole("button", { name: "Download OptiFine" }));
    await waitFor(() => expect(mocked.downloadOptifine).toHaveBeenCalledWith("a", "OptiFine_1.8.9_HD_U_M5.jar"));
    expect(await screen.findByText(/Play starts.*through OptiFine/)).toBeTruthy();

    const input = screen.getByLabelText("OptiFine jar") as HTMLInputElement;
    fireEvent.change(input, {
      target: { files: [new File(["jar"], "OptiFine_1.8.9_HD_U_M5.jar", { type: "application/java-archive" })] },
    });
    await waitFor(() => expect(mocked.installOptifine).toHaveBeenCalled());
    const [id, fileName, data] = mocked.installOptifine.mock.calls[0]!;
    expect(id).toBe("a");
    expect(fileName).toBe("OptiFine_1.8.9_HD_U_M5.jar");
    expect(data.length).toBeGreaterThan(0);
    expect(await screen.findByText(/Play starts it through OptiFine/)).toBeTruthy();

    // A jar the launcher does not recognise is reported, not installed.
    mocked.installOptifine.mockRejectedValueOnce(
      new Error("That jar has no optifine/OptiFineTweaker.class, so it is not an OptiFine build."),
    );
    fireEvent.change(input, {
      target: { files: [new File(["jar"], "OptiFine_1.8.9_HD_U_M5.jar", { type: "application/java-archive" })] },
    });
    expect(await screen.findByText(/not an OptiFine build/)).toBeTruthy();
  });

  it("installs Fabric with the loader version chosen in the dialog", async () => {
    catalog();
    mocked.installGame.mockResolvedValue({ status: "installed", message: null, loader: "0.16.9" });
    render(<App />);
    goTo("Versions");
    fireEvent.click(await screen.findByRole("button", { name: "Install 1.21.11" }));
    const dialog = await screen.findByRole("dialog", { name: "Install Minecraft 1.21.11" });
    fireEvent.click(await within(dialog).findByRole("button", { name: "Fabric Loader version" }));
    fireEvent.click(await screen.findByRole("option", { name: /^0\.16\.9/ }));
    fireEvent.click(within(dialog).getByRole("button", { name: "Install Fabric" }));
    await waitFor(() => expect(mocked.installGame).toHaveBeenCalledWith("1.21.11", "fabric", "0.16.9"));
  });
});

describe("Account switching and removal", () => {
  const twoAccounts = () => {
    mocked.authStatus.mockResolvedValue(
      authStatus({
        state: "signedIn",
        configured: true,
        savedLogin: true,
        profile: steve,
        accounts: [steve, alex],
        activeId: steve.id,
      }),
    );
  };

  it("marks the active account and removes another only after a confirmation", async () => {
    twoAccounts();
    mocked.authSignOut.mockResolvedValue(
      authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve, accounts: [steve], activeId: steve.id }),
    );
    render(<App />);
    await settled();
    await goToAccounts();
    expect((await screen.findAllByText("Active account")).length).toBeGreaterThan(0);
    fireEvent.click(await screen.findByRole("button", { name: "Remove Alex" }));
    expect(mocked.authSignOut).not.toHaveBeenCalled();
    fireEvent.click(await screen.findByRole("button", { name: "Confirm removing Alex" }));
    await waitFor(() => expect(mocked.authSignOut).toHaveBeenCalledWith(alex.id));
  });

  it("refreshes the skin with a cache-bypassing request", async () => {
    twoAccounts();
    render(<App />);
    await settled();
    await goToAccounts();
    const refresh = await screen.findByRole("button", { name: "Refresh skin" });
    fireEvent.click(refresh);
    await waitFor(() => expect(mocked.playerAppearance).toHaveBeenLastCalledWith(steve.id, true));
  });

  it("refreshes every head when the account skin changes", async () => {
    twoAccounts();
    mocked.playerAppearance
      .mockResolvedValueOnce(appearance({ skin: "data:image/png;base64,OLD" }))
      .mockResolvedValue(appearance({ skin: "data:image/png;base64,NEW" }));
    render(<App />);
    await settled();
    await goToAccounts();
    const headerLayer = () => document.querySelector(".hdr-account .skin-head-layer") as HTMLElement | null;
    await waitFor(() => expect(headerLayer()?.style.backgroundImage).toContain("OLD"));
    fireEvent.click(await screen.findByRole("button", { name: "Refresh skin" }));
    await waitFor(() => expect(headerLayer()?.style.backgroundImage).toContain("NEW"));
  });

  it("draws a clearly labelled default character when the skin cannot be read", async () => {
    twoAccounts();
    mocked.playerAppearance.mockRejectedValue(new Error("The skin service is unavailable."));
    render(<App />);
    await settled();
    await goToAccounts();
    expect(await screen.findByText(/Default look/)).toBeTruthy();
    expect(screen.getByText(/default look is shown instead/)).toBeTruthy();
    expect(screen.getByRole("button", { name: "Refresh skin" })).toBeTruthy();
  });

  it("never starts Minecraft twice when Play is pressed twice", async () => {
    mocked.authStatus.mockResolvedValue(authStatus({ state: "signedOut", configured: true, savedLogin: true }));
    mocked.authRestore.mockResolvedValue(authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve }));
    mocked.gameStatus.mockResolvedValue(gameStatus({ installed: true, loader: "0.17.0" }));
    mocked.launchGame.mockReturnValue(new Promise(() => {}));
    render(<App />);
    await loaded();
    await screen.findAllByText("Steve");
    const play = await playButton();
    fireEvent.click(play);
    fireEvent.click(play);
    await waitFor(() => expect(mocked.launchGame).toHaveBeenCalledTimes(1));
  });
});

describe("Settings sections in 0.3.1", () => {
  it("has an Account section that shows the active account and links to Accounts", async () => {
    mocked.authStatus.mockResolvedValue(
      authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve, accounts: [steve], activeId: steve.id }),
    );
    render(<App />);
    await settled();
    await goToSettings("Account");
    expect(screen.getByRole("heading", { level: 2, name: "Active account" })).toBeTruthy();
    expect(screen.getByText("Microsoft account · connected")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Manage accounts" }));
    expect(await screen.findByRole("heading", { level: 1, name: "Accounts" })).toBeTruthy();
  });

  it("saves the game window size and extra JVM options immediately on change", async () => {
    mocked.updateSettings.mockImplementation(async (patch) => ({
      ok: true,
      errors: [],
      state: settingsState(patch),
    }));
    render(<App />);
    await goToSettings("Launch settings");
    fireEvent.change(await screen.findByLabelText("Window width"), { target: { value: "1920" } });
    fireEvent.change(screen.getByLabelText("Window height"), { target: { value: "1080" } });
    fireEvent.click(screen.getByRole("tab", { name: "Performance" }));
    fireEvent.change(await screen.findByLabelText("Extra JVM options"), { target: { value: "-XX:+UseG1GC" } });
    await waitFor(() =>
      expect(
        mocked.updateSettings.mock.calls.some(([patch]) => patch.windowWidth === 1920) &&
          mocked.updateSettings.mock.calls.some(([patch]) => patch.windowHeight === 1080) &&
          mocked.updateSettings.mock.calls.some(([patch]) => patch.jvmArgs === "-XX:+UseG1GC"),
      ).toBe(true),
    );
  });

  it("blocks an unusable window size before anything is saved", async () => {
    render(<App />);
    await goToSettings("Launch settings");
    fireEvent.change(await screen.findByLabelText("Window width"), { target: { value: "320" } });
    expect(await screen.findByText(/Window width must be between/)).toBeTruthy();
    expect(mocked.saveSettings).not.toHaveBeenCalled();
  });

  it("remembers whether the character preview turns on its own", async () => {
    render(<App />);
    await goToSettings("Appearance");
    const spin = (await screen.findByRole("checkbox", { name: /Turn the character preview automatically/ })) as HTMLInputElement;
    expect(spin.checked).toBe(true);
    fireEvent.click(spin);
    expect(window.localStorage.getItem("cirrus.characterSpin")).toBe("off");
  });
});

describe("Download notifications", () => {
  it("suppresses routine 'Game files are ready' alerts and notifies on critical download errors", async () => {
    mocked.authStatus.mockResolvedValue(authStatus({ state: "signedOut", configured: true, savedLogin: true }));
    mocked.authRestore.mockResolvedValue(authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve }));
    mocked.installGame.mockRejectedValueOnce(new Error("Network error"));
    render(<App />);
    await loaded();
    await screen.findAllByText("Steve");
    fireEvent.click(await screen.findByRole("button", { name: "Set up & play" }));
    expect((await screen.findAllByText("Game files could not be downloaded")).length).toBeGreaterThan(0);
    expect(screen.queryByText("Game files are ready")).toBeNull();
  });
});

describe("First-launch performance modpack prompt", () => {
  it("asks once when performancePackChoice is unset and installs on YES before launching", async () => {
    mocked.authStatus.mockResolvedValue(authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve }));
    mocked.gameStatus.mockResolvedValue(gameStatus({ installed: true, loader: "0.17.0" }));
    mocked.loadSettings.mockResolvedValue(settingsState({ performancePackChoice: "unset" }));
    mocked.saveSettings.mockResolvedValue({
      ok: true,
      errors: [],
      state: settingsState({ performancePackChoice: "accepted" }),
    });
    mocked.installPerfPack.mockResolvedValue({
      ok: true,
      minecraft: "1.21.11",
      loaderVersion: "0.17.0",
      javaMajor: 21,
      installed: ["Sodium", "Lithium", "FerriteCore"],
      updated: [],
      alreadyPresent: [],
      skipped: [],
      removed: [],
      failed: [],
      status: {
        minecraft: "1.21.11",
        fabric: true,
        loaderVersion: "0.17.0",
        javaMajor: 21,
        supported: true,
        managedMods: [
          {
            slug: "sodium",
            projectId: "AANobbMI",
            modId: "sodium",
            name: "Sodium",
            versionId: "ver-1",
            versionNumber: "0.6.0",
            fileName: "sodium-fabric.jar",
            sha512: "aaa",
          },
        ],
        installedCount: 1,
        message: "3 optional performance mods active.",
      },
      message: "Installed Sodium, Lithium, FerriteCore.",
    });
    mocked.launchGame.mockResolvedValue({ started: true, message: null, logPath: null });

    render(<App />);
    await loaded();
    fireEvent.click(playButton());

    expect(
      await screen.findByRole("heading", {
        name: "Would you like us to install performance mods to improve your Minecraft experience?",
      }),
    ).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: "Yes, install performance mods" }));

    await waitFor(() =>
      expect(mocked.saveSettings).toHaveBeenCalledWith(
        expect.objectContaining({ performancePackChoice: "accepted" }),
      ),
    );
    await waitFor(() =>
      expect(mocked.installPerfPack).toHaveBeenCalledWith("1.21.11", "fabric", undefined, 21),
    );
    await waitFor(() => expect(mocked.launchGame).toHaveBeenCalledTimes(1));
  });

  it("saves declined on NO, skips installing performance mods, and continues launching", async () => {
    mocked.authStatus.mockResolvedValue(authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve }));
    mocked.gameStatus.mockResolvedValue(gameStatus({ installed: true, loader: "0.17.0" }));
    mocked.loadSettings.mockResolvedValue(settingsState({ performancePackChoice: "unset" }));
    mocked.saveSettings.mockResolvedValue({
      ok: true,
      errors: [],
      state: settingsState({ performancePackChoice: "declined" }),
    });
    mocked.launchGame.mockResolvedValue({ started: true, message: null, logPath: null });

    render(<App />);
    await loaded();
    fireEvent.click(playButton());

    fireEvent.click(await screen.findByRole("button", { name: "No, continue without them" }));

    await waitFor(() =>
      expect(mocked.saveSettings).toHaveBeenCalledWith(
        expect.objectContaining({ performancePackChoice: "declined" }),
      ),
    );
    expect(mocked.installPerfPack).not.toHaveBeenCalled();
    await waitFor(() => expect(mocked.launchGame).toHaveBeenCalledTimes(1));
  });

  it("does not install or launch when saving the accepted preference is rejected", async () => {
    mocked.authStatus.mockResolvedValue(authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve }));
    mocked.gameStatus.mockResolvedValue(gameStatus({ installed: true, loader: "0.17.0" }));
    mocked.loadSettings.mockResolvedValue(settingsState({ performancePackChoice: "unset" }));
    mocked.saveSettings.mockResolvedValue({
      ok: false,
      errors: [{ field: "gameDir", message: "Settings file is read-only." }],
      state: null,
    });

    render(<App />);
    await loaded();
    fireEvent.click(playButton());
    fireEvent.click(await screen.findByRole("button", { name: "Yes, install performance mods" }));

    expect(await screen.findByText("Settings file is read-only.")).toBeTruthy();
    expect(mocked.installPerfPack).not.toHaveBeenCalled();
    expect(mocked.launchGame).not.toHaveBeenCalled();
  });

  it("does not continue launching when saving the declined preference is rejected", async () => {
    mocked.authStatus.mockResolvedValue(authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve }));
    mocked.gameStatus.mockResolvedValue(gameStatus({ installed: true, loader: "0.17.0" }));
    mocked.loadSettings.mockResolvedValue(settingsState({ performancePackChoice: "unset" }));
    mocked.saveSettings.mockResolvedValue({
      ok: false,
      errors: [{ field: "gameDir", message: "Settings file is read-only." }],
      state: null,
    });

    render(<App />);
    await loaded();
    fireEvent.click(playButton());
    fireEvent.click(await screen.findByRole("button", { name: "No, continue without them" }));

    expect(await screen.findByText("Settings file is read-only.")).toBeTruthy();
    expect(mocked.launchGame).not.toHaveBeenCalled();
  });
});

describe("Maple Core settings and unified Maple account", () => {
  it("shows Maple Core as a built-in component in Minecraft settings and allows verification/repair", async () => {
    mocked.repairMapleCore.mockResolvedValue({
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
      message: "Maple Core verified.",
    });

    render(<App />);
    await goToSettings("Minecraft");
    expect(await screen.findByRole("heading", { name: "In-Game Client Features" })).toBeTruthy();
    expect(screen.queryByText("maple_core")).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Verify Client Files" }));
    await waitFor(() => expect(mocked.repairMapleCore).toHaveBeenCalledWith("1.21.11", undefined));

    fireEvent.click(screen.getByRole("tab", { name: "Performance" }));
    expect(await screen.findByRole("heading", { name: "Performance modpack" })).toBeTruthy();
    expect(screen.getByRole("button", { name: "Install performance mods" })).toBeTruthy();
  });

  it("displays authoritative Maple+, Shards, cosmetics, Discord link, and ignores forged localStorage Maple+", async () => {
    window.localStorage.setItem("unlimited.subscribed", "1");
    mocked.mapleRestoreAccount.mockResolvedValue({
      signedIn: true,
      websiteUrl: "https://mapleclient.net",
      accountId: "maple-42",
      username: "MapleHero",
      minecraftUuid: "00000000000000000000000000000001",
      minecraftVerified: true,
      verifiedBadge: true,
      role: "member",
      discord: { linked: true, discordId: "999", username: "maplehero#0001", linkedAt: "2026-12-01" },
      entitlement: { maplePlus: true, tier: "maple_plus", expiresAt: "2027-01-01", badge: "maple_plus" },
      shardsBalance: 450,
      cosmetics: [{ id: "cape-autumn", name: "Autumn Wing", kind: "cape", equipped: false, textureUrl: null }],
      syncedSettings: null,
      syncedAt: "2026-12-03T00:00:00Z",
      message: null,
    });
    mocked.mapleTransactions.mockResolvedValue([
      { id: "tx-1", amount: 250, reason: "Daily streak", createdAt: "2026-12-02" },
    ]);

    render(<App />);
    await settled();
    await goToAccounts();

    expect(await screen.findByRole("heading", { name: "Maple Account" })).toBeTruthy();
    expect(screen.getByText("MapleHero")).toBeTruthy();
    expect(screen.getByText("Verified player")).toBeTruthy();
    expect(screen.getByText("450 Shards")).toBeTruthy();
    expect(screen.getByText(/Linked \(maplehero#0001\)/)).toBeTruthy();
    expect(screen.getByText(/Active · expires (Jan 1, 2027|Dec 31, 2026)/)).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: "Shards history" }));
    expect(await screen.findByText(/\+250 Shards/)).toBeTruthy();
  });

  it("does not grant Maple+ from localStorage when backend snapshot is free", async () => {
    window.localStorage.setItem("unlimited.subscribed", "1");
    render(<App />);
    await settled();
    // Sidebar Maple+ button stays shown because authoritative entitlement is false.
    expect(screen.getByRole("button", { name: "Maple+" })).toBeTruthy();
  });

  it("updates Discord Rich Presence dynamically across launch, skin update, instance switch, game close, and unmount", async () => {
    const smp = instanceView({ id: "inst-smp", name: "My Custom SMP", minecraft: "1.21.11", loader: "fabric" });
    const pvp = instanceView({ id: "inst-pvp", name: "Arena PvP", minecraft: "1.21.11", loader: "fabric" });
    mocked.authStatus.mockResolvedValue(
      authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve, accounts: [steve], activeId: steve.id }),
    );
    mocked.listInstanceViews.mockResolvedValue([smp, pvp]);
    mocked.gameStatus.mockResolvedValue(gameStatus({ installed: true, loader: "0.17.0" }));
    mocked.loadSettings.mockResolvedValue(settingsState({ performancePackChoice: "accepted" }));
    mocked.playerAppearance
      .mockResolvedValueOnce(appearance({ skinHash: "aaa111bbb222" }))
      .mockResolvedValue(appearance({ skinHash: "ccc333ddd444" }));
    mocked.launchGame.mockResolvedValue({ started: true, message: null, logPath: "latest.log" });

    window.localStorage.setItem("unlimited.instance", smp.id);
    window.localStorage.setItem("unlimited.onboarded", "true");

    const { unmount } = render(<App />);
    await loaded();
    await waitFor(() => expect((playButton() as HTMLButtonElement).disabled).toBe(false));

    fireEvent.click(playButton());
    await waitFor(() =>
      expect(mocked.discordSetPresence).toHaveBeenCalledWith(
        expect.objectContaining({
          details: "Playing as Steve",
          state: "Instance: My Custom SMP",
          largeImage: "https://mapleclient.net/apple-touch-icon.png",
          largeText: "Maple Client",
          smallImage: `https://crafthead.net/helm/${steve.id}/256.png?v=aaa111bbb222`,
          smallText: "Steve",
          inGame: true,
        }),
      ),
    );

    // Refreshing the account skin updates the Discord small skin head URL cleanly.
    await goToAccounts();
    fireEvent.click(await screen.findByRole("button", { name: "Refresh skin" }));
    await waitFor(() =>
      expect(mocked.discordSetPresence).toHaveBeenCalledWith(
        expect.objectContaining({
          details: "Playing as Steve",
          state: "Instance: My Custom SMP",
          largeImage: "https://mapleclient.net/apple-touch-icon.png",
          smallImage: `https://crafthead.net/helm/${steve.id}/256.png?v=ccc333ddd444`,
          smallText: "Steve",
        }),
      ),
    );

    // Closing Minecraft resets presence back to the launcher state.
    await act(async () => {
      gameExitHandler?.({ code: 0, logPath: "latest.log", stopped: false, crash: null });
    });
    await waitFor(() =>
      expect(mocked.discordSetPresence).toHaveBeenLastCalledWith(
        expect.objectContaining({
          state: "Maple Client launcher",
          largeImage: "https://mapleclient.net/apple-touch-icon.png",
          inGame: false,
        }),
      ),
    );

    // Switching to another custom instance and launching updates the Instance line.
    goTo("Versions");
    const railPacks = await waitFor(() => {
      const el = document.querySelector(".vx-packs") as HTMLElement | null;
      if (!el) throw new Error("Missing .vx-packs");
      return el;
    });
    fireEvent.click(within(railPacks).getByRole("button", { name: /Arena PvP/ }));
    const railPlay = within(document.querySelector(".vx-rail-actions") as HTMLElement).getByRole("button", { name: "Play" });
    await waitFor(() => expect((railPlay as HTMLButtonElement).disabled).toBe(false));
    fireEvent.click(railPlay);
    await waitFor(() =>
      expect(mocked.discordSetPresence).toHaveBeenCalledWith(
        expect.objectContaining({
          details: "Playing as Steve",
          state: "Instance: Arena PvP",
          largeImage: "https://mapleclient.net/apple-touch-icon.png",
          smallImage: `https://crafthead.net/helm/${steve.id}/256.png?v=ccc333ddd444`,
          smallText: "Steve",
          inGame: true,
        }),
      ),
    );

    unmount();
    await waitFor(() => expect(mocked.discordClearPresence).toHaveBeenCalled());
  });

  it("falls back to Maple logo cleanly and stays usable when skin lookup or Discord IPC fails", async () => {
    const smp = instanceView({ id: "inst-fallback", name: "Vanilla Chill", minecraft: "1.21.11", loader: "vanilla" });
    mocked.authStatus.mockResolvedValue(
      authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: { ...steve, id: "invalid" }, accounts: [steve], activeId: steve.id }),
    );
    mocked.listInstanceViews.mockResolvedValue([smp]);
    mocked.gameStatus.mockResolvedValue(gameStatus({ installed: true, loader: null }));
    mocked.loadSettings.mockResolvedValue(settingsState({ performancePackChoice: "accepted" }));
    mocked.playerAppearance.mockRejectedValue(new Error("Skin server offline"));
    mocked.discordSetPresence.mockRejectedValue(new Error("Discord IPC not available"));
    mocked.launchGame.mockResolvedValue({ started: true, message: null, logPath: "latest.log" });

    window.localStorage.setItem("unlimited.instance", smp.id);
    window.localStorage.setItem("unlimited.onboarded", "true");

    render(<App />);
    await loaded();
    await waitFor(() => expect((playButton() as HTMLButtonElement).disabled).toBe(false));

    fireEvent.click(playButton());
    await waitFor(() => {
      const inGameCalls = mocked.discordSetPresence.mock.calls
        .map(([arg]) => arg)
        .filter((arg) => arg.inGame);
      expect(inGameCalls.length).toBeGreaterThan(0);
      const lastInGame = inGameCalls[inGameCalls.length - 1];
      expect(lastInGame).toMatchObject({
        details: "Playing as Steve",
        state: "Instance: Vanilla Chill",
        largeImage: "https://mapleclient.net/apple-touch-icon.png",
        largeText: "Maple Client",
        inGame: true,
      });
      expect(lastInGame.smallImage).toBeUndefined();
      expect(lastInGame.smallText).toBeUndefined();
    });
    // Game still reaches running state despite Discord RPC error.
    expect(await screen.findByRole("button", { name: "Stop Minecraft" })).toBeTruthy();
  });

  it("updates Discord Rich Presence dynamically for recognized servers, unknown servers, and disconnecting", async () => {
    const pvp = instanceView({ id: "inst-srv", name: "PvP Pack", minecraft: "1.21.11", loader: "fabric" });
    mocked.authStatus.mockResolvedValue(
      authStatus({ state: "signedIn", configured: true, savedLogin: true, profile: steve, accounts: [steve], activeId: steve.id }),
    );
    mocked.listInstanceViews.mockResolvedValue([pvp]);
    mocked.gameStatus.mockResolvedValue(gameStatus({ installed: true, loader: "0.17.0" }));
    mocked.loadSettings.mockResolvedValue(settingsState({ performancePackChoice: "accepted" }));
    mocked.playerAppearance.mockResolvedValue(appearance({ skinHash: "aaa111bbb222" }));
    mocked.launchGame.mockResolvedValue({ started: true, message: null, logPath: "latest.log" });
    mocked.resolveServerIdentity.mockImplementation(async (address: string) => {
      if (address.includes("hypixel")) {
        return {
          address: "play.hypixel.net",
          host: "play.hypixel.net",
          port: null,
          resolvedAddress: "mc.hypixel.net",
          recognized: true,
          serverName: "Hypixel",
          canonicalHost: "mc.hypixel.net",
          iconUrl: "https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png",
          faviconDataUrl: null,
          hasUsableIcon: true,
          motd: "Hypixel Network",
          version: "1.21",
          playersOnline: 20000,
          playersMax: 200000,
          online: true,
          source: "directory",
          discordLargeImage: "https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png",
        };
      }
      return {
        address,
        host: address,
        port: null,
        resolvedAddress: null,
        recognized: false,
        serverName: null,
        canonicalHost: null,
        iconUrl: null,
        faviconDataUrl: null,
        hasUsableIcon: false,
        motd: "Private Server",
        version: "1.21.11",
        playersOnline: 4,
        playersMax: 20,
        online: true,
        source: "slp",
        discordLargeImage: "https://api.mcstatus.io/v2/icon?format=png",
      };
    });

    window.localStorage.setItem("unlimited.instance", pvp.id);
    window.localStorage.setItem("unlimited.onboarded", "true");

    render(<App />);
    await loaded();
    await waitFor(() => expect((playButton() as HTMLButtonElement).disabled).toBe(false));

    fireEvent.click(playButton());
    await waitFor(() =>
      expect(mocked.discordSetPresence).toHaveBeenCalledWith(
        expect.objectContaining({
          state: "Instance: PvP Pack",
          largeImage: "https://mapleclient.net/apple-touch-icon.png",
          smallImage: `https://crafthead.net/helm/${steve.id}/256.png?v=aaa111bbb222`,
          smallText: "Steve",
        }),
      ),
    );

    // Live multiplayer connect to a dynamically recognized server resolves logo + Playing on <Server Name>.
    await act(async () => {
      gameServerHandler?.("play.hypixel.net");
    });
    await waitFor(() =>
      expect(mocked.discordSetPresence).toHaveBeenLastCalledWith(
        expect.objectContaining({
          details: "Playing on Hypixel",
          state: "Server: play.hypixel.net",
          largeImage: "https://servermappings.lunarclientcdn.com/assets/hypixel/logo.png",
          largeText: "Hypixel",
          smallImage: "https://mapleclient.net/apple-touch-icon.png",
          smallText: "Maple Client",
          inGame: true,
        }),
      ),
    );

    // Switching to an unknown private server shows generic multiplayer icon + Playing Multiplayer.
    await act(async () => {
      gameServerHandler?.("friends.private-mc.org");
    });
    await waitFor(() =>
      expect(mocked.discordSetPresence).toHaveBeenLastCalledWith(
        expect.objectContaining({
          details: "Playing Multiplayer",
          state: "Server: friends.private-mc.org",
          largeImage: "https://api.mcstatus.io/v2/icon?format=png",
          largeText: "Minecraft Multiplayer",
          smallImage: "https://mapleclient.net/apple-touch-icon.png",
          smallText: "Maple Client",
          inGame: true,
        }),
      ),
    );

    // Disconnecting back to menu restores Maple logo + player skin head + instance name.
    await act(async () => {
      gameServerHandler?.(null);
    });
    await waitFor(() =>
      expect(mocked.discordSetPresence).toHaveBeenLastCalledWith(
        expect.objectContaining({
          details: "Playing as Steve",
          state: "Instance: PvP Pack",
          largeImage: "https://mapleclient.net/apple-touch-icon.png",
          smallImage: `https://crafthead.net/helm/${steve.id}/256.png?v=aaa111bbb222`,
          smallText: "Steve",
        }),
      ),
    );
  });
});

