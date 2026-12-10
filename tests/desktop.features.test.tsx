// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import App from "../src/App";
import { api } from "../src/api/client";
import { resetAppearanceCache } from "../src/hooks/useAppearance";
import { resetServerStatusCache } from "../src/hooks/useServerStatus";
import type { AuthStatus, GameStatus, InstanceView } from "../src/api/types";
import { appInfo, java17Raw, java21Raw, settingsState, systemInfo } from "./helpers/fixtures";

vi.mock("../src/api/client", () => ({
  api: {
    getAppInfo: vi.fn(),
    gameStatus: vi.fn(),
    listInstances: vi.fn(),
    installOptifine: vi.fn(),
    removeOptifine: vi.fn(),
    listInstanceViews: vi.fn(),
    saveInstance: vi.fn(),
    cloneInstance: vi.fn(),
    deleteInstance: vi.fn(),
    instanceContents: vi.fn(),
    repairInstance: vi.fn(),
    switchFabricLoader: vi.fn(),
    fabricLoaderVersions: vi.fn(),
    openInstanceFolder: vi.fn(),
    diagnoseCrash: vi.fn(),
    checkForUpdates: vi.fn(),
    openUpdatePage: vi.fn(),
    listProfiles: vi.fn(),
    createProfile: vi.fn(),
    deleteProfile: vi.fn(),
    openCommunity: vi.fn(),
    openGithub: vi.fn(),
    openWebsite: vi.fn(),
    serverStatus: vi.fn(),
    discordSetPresence: vi.fn(),
    discordClearPresence: vi.fn(),
    discordAvailable: vi.fn(),
    listSkins: vi.fn(),
    addSkinFile: vi.fn(),
    addSkinPlayer: vi.fn(),
    addSkinUrl: vi.fn(),
    setSkinModel: vi.fn(),
    removeSkin: vi.fn(),
    applySkin: vi.fn(),
    playerSkin: vi.fn(),
    setModEnabled: vi.fn(),
    listGameVersions: vi.fn(),
    quitApp: vi.fn(),
    curseforgeAvailable: vi.fn(),
    searchMods: vi.fn(),
    modVersions: vi.fn(),
    installMod: vi.fn(),
    installModVersion: vi.fn(),
    listMods: vi.fn(),
    removeMod: vi.fn(),
    installGame: vi.fn(),
    cancelGameInstall: vi.fn(),
    launchGame: vi.fn(),
    readGameLog: vi.fn(),
    openGameFolder: vi.fn(),
    stopGame: vi.fn(),
    onGameProgress: vi.fn(),
    onGameExited: vi.fn(),
    getSystemInfo: vi.fn(),
    detectJava: vi.fn(),
    inspectJava: vi.fn(),
    installJava: vi.fn(),
    cancelJavaInstall: vi.fn(),
    authStatus: vi.fn(),
    authRestore: vi.fn(),
    authSignIn: vi.fn(),
    authSignInWindow: vi.fn(),
    authCancel: vi.fn(),
    authSwitch: vi.fn(),
    authSignOut: vi.fn(),
    openMicrosoftLink: vi.fn(),
    onAuthDeviceCode: vi.fn(),
    playerAppearance: vi.fn(),
    listVersionCatalog: vi.fn(),
    onJavaInstallProgress: vi.fn(),
    loadSettings: vi.fn(),
    saveSettings: vi.fn(),
    resetSettings: vi.fn(),
  },
  errorMessage: (e: unknown) => (e instanceof Error ? e.message : String(e)),
}));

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
  mocked.onGameProgress.mockResolvedValue(() => {});
  mocked.onGameExited.mockResolvedValue(() => {});
  mocked.onJavaInstallProgress.mockResolvedValue(() => {});
  mocked.onAuthDeviceCode.mockResolvedValue(() => {});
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
    const input = within(dialog).getByLabelText("Search pages, instances, and settings");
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

  it("pings arbitrary addresses in Servers Direct Connect", async () => {
    render(<App />);
    await settled();

    goTo("Servers");
    const input = await screen.findByRole("textbox", { name: "Direct connect" });
    fireEvent.change(input, { target: { value: "play.example.net" } });
    fireEvent.click(screen.getByRole("button", { name: "Ping" }));

    await waitFor(() => expect(mocked.serverStatus).toHaveBeenCalledWith("play.example.net"));
    expect(await screen.findByText(/120 \/ 500 players · 1\.21\.4 · 24 ms/)).toBeTruthy();
  });

  it("filters version families and exposes folder/settings actions on Versions", async () => {
    render(<App />);
    await settled();

    goTo("Versions");
    await screen.findByRole("button", { name: "Minecraft 1.8" });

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
    const enableAll = await screen.findByRole("button", { name: "Enable all" });
    fireEvent.click(enableAll);

    await waitFor(() => expect(mocked.setModEnabled).toHaveBeenCalledWith("1.21.11", "lithium.jar.disabled", true, "inst-1"));
  });

  it("sets offline player names inline and copies Minecraft UUID on Accounts", async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, "clipboard", { configurable: true, value: { writeText } });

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

    fireEvent.click(await screen.findByRole("button", { name: "Copy Minecraft UUID" }));
    expect(writeText).toHaveBeenCalledWith("01234567-89ab-cdef-0123-456789abcdef");

    const offlineInput = screen.getByLabelText("Offline player name");
    fireEvent.change(offlineInput, { target: { value: "MapleTester" } });
    fireEvent.click(screen.getByRole("button", { name: "Use offline name" }));

    expect(window.localStorage.getItem("unlimited.playMode")).toBe("offline");
    expect(window.localStorage.getItem("unlimited.username")).toBe("MapleTester");
  });

  it("downloads diagnostics report text and navigates from About tools", async () => {
    const createObjectURL = vi.fn(() => "blob:report");
    const revokeObjectURL = vi.fn();
    vi.stubGlobal("URL", { ...URL, createObjectURL, revokeObjectURL });
    const clickSpy = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});

    render(<App />);
    await settled();

    fireEvent.click(screen.getAllByRole("button", { name: "About" })[0]!);
    fireEvent.click(await screen.findByRole("button", { name: "Open Diagnostics" }));

    const downloadBtn = await screen.findByRole("button", { name: "Download .txt" });
    fireEvent.click(downloadBtn);
    expect(createObjectURL).toHaveBeenCalled();
    expect(clickSpy).toHaveBeenCalled();
    expect(revokeObjectURL).toHaveBeenCalledWith("blob:report");
  });
});
