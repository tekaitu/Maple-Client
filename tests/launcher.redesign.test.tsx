// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import App from "../src/App";
import { api } from "../src/api/client";
import { playStreak } from "../src/core/insights";
import { addSavedServer, readRecentServers } from "../src/core/servers";
import { resetMapleDashboard } from "../src/hooks/useMapleDashboard";
import { resetPartnerServers } from "../src/hooks/usePartnerServers";
import { resetServerStatusCache } from "../src/hooks/useServerStatus";
import { appInfo, java21Raw, settingsState, systemInfo } from "./helpers/fixtures";

vi.mock("../src/api/client", async () => {
  const { createApiMock, mockErrorMessage } = await import("./helpers/mockApi");
  return { api: createApiMock(), errorMessage: mockErrorMessage };
});

const mocked = vi.mocked(api);
const main = () => screen.getByRole("navigation", { name: "Main" });

beforeEach(() => {
  cleanup();
  vi.clearAllMocks();
  window.localStorage.clear();
  window.localStorage.setItem("unlimited.license", "2");
  window.localStorage.setItem("unlimited.onboarded", "true");
  resetMapleDashboard();
  resetPartnerServers();
  resetServerStatusCache();
  mocked.getAppInfo.mockResolvedValue(appInfo);
  mocked.getSystemInfo.mockResolvedValue(systemInfo);
  mocked.loadSettings.mockResolvedValue(settingsState({ performancePackChoice: "declined" }));
  mocked.detectJava.mockResolvedValue({ installs: [java21Raw], candidatesChecked: 1 });
  mocked.authStatus.mockResolvedValue({ state: "signedOut", configured: true, savedLogin: false, profile: null, message: null, accounts: [], activeId: null });
  mocked.gameStatus.mockResolvedValue({ installed: true, minecraft: "1.21.11", loader: "0.17.0", gameDir: "C:\\game", running: false });
  mocked.listInstanceViews.mockResolvedValue([]);
  mocked.listGameVersions.mockResolvedValue(["1.21.11", "1.21.1"]);
  mocked.listVersionCatalog.mockResolvedValue([]);
  mocked.maplePartnerServers.mockResolvedValue([]);
  mocked.readGameLog.mockResolvedValue({ text: "", offset: 0 });
  mocked.launchGame.mockResolvedValue({ started: true, message: null, logPath: null });
  mocked.onGameExited.mockResolvedValue(() => {});
  mocked.onGameProgress.mockResolvedValue(() => {});
  mocked.onGameServerChanged.mockResolvedValue(() => {});
  mocked.onJavaInstallProgress.mockResolvedValue(() => {});
  mocked.onAuthDeviceCode.mockResolvedValue(() => {});
  mocked.getPlaytimeStats.mockResolvedValue({ totalMs: 0, totalSessions: 0, activeInstances: 0, playedInstances: 0, archivedMs: 0 });
  mocked.listInstances.mockResolvedValue([]);
  mocked.listMods.mockResolvedValue([]);
  mocked.listSkins.mockResolvedValue([]);
  mocked.accountCapes.mockResolvedValue([]);
  mocked.playerSkin.mockResolvedValue(null);
  mocked.discordAvailable.mockResolvedValue(false);
  mocked.discordSetPresence.mockResolvedValue("ok");
  mocked.discordClearPresence.mockResolvedValue(undefined);
  mocked.resolveServerIdentity.mockResolvedValue(null);
  mocked.serverStatus.mockResolvedValue({ address: "play.example.net", online: false } as never);
  mocked.listOptifineEditions.mockResolvedValue([]);
  mocked.instanceContents.mockResolvedValue({ worlds: 0, screenshots: 0, mods: 0, resourcePacks: 0 });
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
  mocked.checkForUpdates.mockResolvedValue({
    current: "0.3.4", latest: "0.3.4", available: false, notes: "", pageUrl: "", downloadUrl: null, publishedAt: null,
    installReady: false, installMessage: "",
  });
  mocked.mapleDashboard.mockResolvedValue({
    storeUrl: "https://store.mapleclient.net/",
    news: [
      {
        id: "a1",
        title: "Beta applications are open",
        body: "Apply on the website.",
        url: "https://mapleclient.net/beta",
        date: "2026-12-26T00:00:00Z",
      },
    ],
  });
});

describe("Play screen", () => {
  it("shows Maple's announcements and opens one on the website", async () => {
    render(<App />);
    const news = screen.getByRole("region", { name: "News" });
    fireEvent.click(await within(news).findByRole("button", { name: /Beta applications are open/ }));
    await waitFor(() => expect(mocked.openMaplePage).toHaveBeenCalledWith("https://mapleclient.net/beta"));
  });

  it("offers the shop only while the website names one", async () => {
    render(<App />);
    fireEvent.click(await within(main()).findByRole("button", { name: /Shop/ }));
    await waitFor(() => expect(mocked.openMaplePage).toHaveBeenCalledWith("https://store.mapleclient.net/"));
    cleanup();
    resetMapleDashboard();
    mocked.mapleDashboard.mockResolvedValue({ storeUrl: null, news: [] });
    render(<App />);
    await waitFor(() => expect(mocked.mapleDashboard).toHaveBeenCalledTimes(2));
    expect(within(main()).queryByRole("button", { name: /Shop/ })).toBeNull();
  });

  it("adds a server, and says why when the address is not one", async () => {
    render(<App />);
    const servers = screen.getByRole("region", { name: "Servers" });
    fireEvent.click(within(servers).getByRole("button", { name: "Add server" }));
    const input = within(servers).getByRole("textbox");
    fireEvent.change(input, { target: { value: "not a server" } });
    fireEvent.submit(input);
    expect(within(servers).getByRole("alert")).toBeTruthy();
    expect(readRecentServers()).toHaveLength(0);
    fireEvent.change(input, { target: { value: "play.example.net" } });
    fireEvent.submit(input);
    expect(await within(servers).findByRole("button", { name: "Join recent server play.example.net" })).toBeTruthy();
  });

  it("shows the address when two servers have the same name", async () => {
    addSavedServer("play.example.net");
    addSavedServer("eu.example.net");
    addSavedServer("other.example.org");
    mocked.resolveServerIdentity.mockImplementation(
      async (address: string) => ({ serverName: address.endsWith("example.net") ? "Example" : "Other" }) as never,
    );
    render(<App />);
    const servers = screen.getByRole("region", { name: "Servers" });
    expect(await within(servers).findByText("Other")).toBeTruthy();
    expect(await within(servers).findByText("play.example.net")).toBeTruthy();
    expect(within(servers).getByText("eu.example.net")).toBeTruthy();
    expect(within(servers).queryByText("Example")).toBeNull();
  });

  it("asks about performance mods in front of the page, and Escape only closes the question", async () => {
    mocked.loadSettings.mockResolvedValue(settingsState({ performancePackChoice: "unset" }));
    window.localStorage.setItem("unlimited.playMode", "offline");
    window.localStorage.setItem("unlimited.username", "Builder");
    render(<App />);
    await waitFor(() => expect(document.querySelector<HTMLButtonElement>(".play-panel .play-button, .play-panel button[aria-label='Play']")?.disabled).toBe(false));
    fireEvent.click(document.querySelector<HTMLButtonElement>(".play-panel .play-button, .play-panel button[aria-label='Play']")!);
    const dialog = await screen.findByRole("dialog", { name: /performance mods/i });
    expect(dialog.closest(".page, .page-enter")).toBeNull();
    fireEvent.keyDown(window, { key: "Escape" });
    await waitFor(() => expect(screen.queryByRole("dialog", { name: /performance mods/i })).toBeNull());
    expect(mocked.launchGame).not.toHaveBeenCalled();
  });

  it("opens the search from the top bar", async () => {
    render(<App />);
    fireEvent.click(document.querySelector<HTMLButtonElement>(".topbar .ms-search")!);
    await waitFor(() => expect(document.querySelector('[role="dialog"].cmdk')).toBeTruthy());
  });

  it("changes the background and remembers it", async () => {
    render(<App />);
    fireEvent.click(screen.getByRole("button", { name: "Background" }));
    fireEvent.click(await screen.findByRole("radio", { name: "Minecraft 1.19" }));
    await waitFor(() => expect(document.querySelector(".play-backdrop img")?.getAttribute("src")).toContain("1-19"));
    cleanup();
    render(<App />);
    expect(document.querySelector(".play-backdrop img")?.getAttribute("src")).toContain("1-19");
  });
});

describe("Saved servers and streaks", () => {
  it("keeps one entry per server and refuses text that is no address", () => {
    expect(addSavedServer("play.example.net")).toBe(true);
    expect(addSavedServer("PLAY.example.net")).toBe(true);
    expect(readRecentServers()).toHaveLength(1);
    expect(addSavedServer("http://example.net/x")).toBe(false);
    expect(addSavedServer("")).toBe(false);
  });

  it("counts days in a row and keeps the streak until the next day is over", () => {
    const now = new Date(2026, 11, 29, 12).getTime();
    const at = (daysAgo: number) => {
      const start = new Date(2026, 11, 29 - daysAgo, 10).getTime();
      return { id: `s${daysAgo}`, startedAt: start, endedAt: start + 60_000, durationMs: 60_000 } as never;
    };
    expect(playStreak([at(1), at(2)], now).days).toBe(2);
    expect(playStreak([at(0), at(1), at(3)], now)).toEqual({
      days: 2,
      week: [false, false, false, true, false, true, true],
    });
    expect(playStreak([at(2)], now).days).toBe(0);
    expect(playStreak([], now).days).toBe(0);
  });
});
