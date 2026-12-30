// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, render, renderHook, screen, waitFor, within } from "@testing-library/react";
import App from "../src/App";
import { api } from "../src/api/client";
import { getNotifications, resetNotifications } from "../src/core/notifications";
import { useAppData } from "../src/hooks/useAppData";
import { resetPartnerServers } from "../src/hooks/usePartnerServers";
import { resetServerStatusCache } from "../src/hooks/useServerStatus";
import type { AuthStatus, GameExit, GameStatus, InstanceView } from "../src/api/types";
import { appInfo, java21Raw, settingsState, systemInfo } from "./helpers/fixtures";

vi.mock("../src/api/client", async () => {
  const { createApiMock, mockErrorMessage } = await import("./helpers/mockApi");
  return { api: createApiMock(), errorMessage: mockErrorMessage };
});

const mocked = vi.mocked(api);
const steve = { id: "0123456789abcdef0123456789abcdef", name: "Steve", ownsMinecraft: true };
const alex = { id: "fedcba9876543210fedcba9876543210", name: "Alex" };

const auth = (extra: Partial<AuthStatus> = {}): AuthStatus => ({
  state: "signedIn",
  configured: true,
  savedLogin: true,
  profile: steve,
  message: null,
  accounts: [{ id: steve.id, name: steve.name }, alex],
  activeId: steve.id,
  ...extra,
});
const status = (extra: Partial<GameStatus> = {}): GameStatus => ({
  installed: true,
  minecraft: "1.21.11",
  loader: "0.17.0",
  gameDir: "C:\\game",
  running: false,
  ...extra,
});
const instance = (extra: Partial<InstanceView> = {}): InstanceView => ({
  id: "inst-1",
  minecraft: "1.21.11",
  loader: "fabric",
  loaderVersion: "0.17.0",
  name: "PvP",
  icon: 0,
  javaPath: null,
  memoryMb: null,
  gameDir: "C:\\game",
  customGameDir: false,
  jvmArgs: "",
  lastPlayed: 0,
  modCount: 0,
  javaMajor: 21,
  clonedFrom: null,
  optifine: null,
  ...extra,
});

let exited: ((e: GameExit) => void) | null = null;

const nav = (name: string) =>
  fireEvent.click(within(screen.getByRole("navigation", { name: "Main" })).getByRole("button", { name }));
const play = async () =>
  waitFor(() => {
    const found = screen
      .getAllByRole("button", { name: /^(Play|Set up & play)$/ })
      .find((el) => el.closest(".play-panel") && !(el as HTMLButtonElement).disabled);
    if (!found) throw new Error("Play is not ready");
    return found;
  });

beforeEach(() => {
  window.localStorage.clear();
  window.localStorage.setItem("unlimited.license", "2");
  window.localStorage.setItem("unlimited.theme", "classic");
  resetNotifications();
  resetPartnerServers();
  resetServerStatusCache();
  exited = null;
  mocked.getAppInfo.mockResolvedValue(appInfo);
  mocked.getSystemInfo.mockResolvedValue(systemInfo);
  mocked.loadSettings.mockResolvedValue(settingsState({ performancePackChoice: "declined" }));
  mocked.detectJava.mockResolvedValue({ installs: [java21Raw], candidatesChecked: 1 });
  mocked.authStatus.mockResolvedValue(auth());
  mocked.gameStatus.mockResolvedValue(status());
  mocked.listInstanceViews.mockResolvedValue([]);
  mocked.listGameVersions.mockResolvedValue(["1.21.11", "1.21.1"]);
  mocked.listVersionCatalog.mockResolvedValue([]);
  mocked.maplePartnerServers.mockResolvedValue([]);
  mocked.readGameLog.mockResolvedValue({ text: "", offset: 0 });
  mocked.launchGame.mockResolvedValue({ started: true, message: null, logPath: null });
  mocked.onGameExited.mockImplementation(async (handler) => {
    exited = handler;
    return () => {};
  });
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
  mocked.playerAppearance.mockResolvedValue({ ...steve, model: "classic", skin: "data:image/png;base64,AAAA", cape: null } as never);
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
});

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

describe("who Minecraft starts as", () => {
  it("keeps a saved offline choice when the Microsoft login is restored at startup", async () => {
    window.localStorage.setItem("unlimited.playMode", "offline");
    window.localStorage.setItem("unlimited.username", "Builder");
    render(<App />);
    await waitFor(() => expect(mocked.authStatus).toHaveBeenCalled());
    await act(async () => {});
    expect(window.localStorage.getItem("unlimited.playMode")).toBe("offline");
    fireEvent.click(await play());
    await waitFor(() => expect(mocked.launchGame).toHaveBeenCalled());
    expect(mocked.launchGame.mock.calls[0].slice(1, 3)).toEqual(["offline", "Builder"]);
  });

  it("uses the Microsoft account right after signing in", async () => {
    window.localStorage.setItem("unlimited.playMode", "offline");
    window.localStorage.setItem("unlimited.username", "Builder");
    mocked.authStatus.mockResolvedValue(auth({ state: "signedOut", savedLogin: false, profile: null, accounts: [], activeId: null }));
    mocked.authSignInWindow.mockResolvedValue(auth());
    render(<App />);
    fireEvent.click(await screen.findByRole("button", { name: "Account" }));
    fireEvent.click((await screen.findAllByRole("button", { name: /Microsoft/ }))[0]);
    await waitFor(() => expect(mocked.authSignInWindow).toHaveBeenCalled());
    await waitFor(() => expect(window.localStorage.getItem("unlimited.playMode")).toBe("microsoft"));
  });

  it("says why an account switch failed while the previous account stays in use", async () => {
    mocked.authSwitch.mockResolvedValue(auth({ message: "Could not reach Microsoft." }));
    render(<App />);
    fireEvent.click(await screen.findByRole("button", { name: "Account" }));
    fireEvent.click(await screen.findByRole("button", { name: "Manage accounts" }));
    fireEvent.click(await screen.findByRole("button", { name: "Switch to Alex" }));
    await waitFor(() => expect(getNotifications().some((n) => n.body === "Could not reach Microsoft.")).toBe(true));
  });
});

describe("Set up & play", () => {
  it.each(["failed", "cancelled"] as const)("works again after a %s download", async (result) => {
    mocked.gameStatus.mockResolvedValue(status({ installed: false, loader: null }));
    mocked.installGame.mockResolvedValueOnce({ status: result, message: "No connection.", loader: null });
    render(<App />);
    fireEvent.click(await play());
    await waitFor(() => expect(mocked.installGame).toHaveBeenCalledTimes(1));
    await act(async () => {});
    mocked.installGame.mockImplementation(async () => {
      mocked.gameStatus.mockResolvedValue(status());
      return { status: "installed", message: null, loader: "0.17.0" };
    });
    fireEvent.click(await play());
    await waitFor(() => expect(mocked.installGame).toHaveBeenCalledTimes(2));
    await waitFor(() => expect(mocked.launchGame).toHaveBeenCalledTimes(1));
  });

  it("does not put performance mods in a folder before the game exists", async () => {
    mocked.loadSettings.mockResolvedValue(settingsState({ performancePackChoice: "unset" }));
    const accepted = { ok: true, errors: [], state: settingsState({ performancePackChoice: "accepted" }) };
    mocked.updateSettings.mockResolvedValue(accepted);
    mocked.saveSettings.mockResolvedValue(accepted);
    mocked.gameStatus.mockResolvedValue(status({ installed: false, loader: null }));
    mocked.installGame.mockReturnValue(new Promise(() => {}));
    render(<App />);
    fireEvent.click(await play());
    fireEvent.click(await screen.findByRole("button", { name: "Yes, install performance mods" }));
    await waitFor(() => expect(mocked.installGame).toHaveBeenCalledTimes(1));
    expect(mocked.installPerfPack).not.toHaveBeenCalled();
  });
});

describe("Servers page", () => {
  it("joins with the Java chosen for the instance", async () => {
    window.localStorage.setItem("unlimited.instance", "inst-1");
    mocked.listInstanceViews.mockResolvedValue([instance({ javaPath: "C:\\own\\javaw.exe" })]);
    mocked.maplePartnerServers.mockResolvedValue([
      { id: "p1", name: "Partner", address: "play.example.net", description: "", logoUrl: null } as never,
    ]);
    render(<App />);
    await play();
    nav("Servers");
    fireEvent.click(await screen.findByRole("button", { name: /Join/ }));
    await waitFor(() => expect(mocked.launchGame).toHaveBeenCalled());
    expect(mocked.launchGame.mock.calls[0][0]).toBe("C:\\own\\javaw.exe");
  });
});

describe("crash window", () => {
  it("diagnoses the instance that crashed, not the one selected meanwhile", async () => {
    window.localStorage.setItem("unlimited.instance", "inst-1");
    mocked.listInstanceViews.mockResolvedValue([
      instance(),
      instance({ id: "inst-2", name: "Vanilla", minecraft: "1.21.1", loader: "vanilla", loaderVersion: null }),
    ]);
    mocked.listVersionCatalog.mockResolvedValue(
      ["1.21.11", "1.21.1"].map((id) => ({ id, kind: "release", released: null, supported: true })) as never,
    );
    mocked.diagnoseCrash.mockResolvedValue({ cause: "x", confidence: "low", evidence: [], fixes: [], excerpt: "", unknown: true });
    render(<App />);
    fireEvent.click(await play());
    await waitFor(() => expect(mocked.launchGame).toHaveBeenCalled());
    await act(async () => {});
    nav("Versions");
    fireEvent.click((await screen.findAllByRole("button", { name: /1\.21\.1$/ }))[0]);
    await waitFor(() => expect(window.localStorage.getItem("unlimited.version")).toBe("1.21.1"));
    await act(async () => {
      exited?.({ code: 1, logPath: "", stopped: false, crash: { report: "r", reportPath: null, logTail: "t", hint: null } as never });
    });
    await waitFor(() => expect(mocked.diagnoseCrash).toHaveBeenCalled());
    expect(mocked.diagnoseCrash.mock.lastCall?.[0]).toMatchObject({ version: "1.21.11", loader: "fabric", instanceId: "inst-1" });
  });
});

describe("the selected instance while the list is read again", () => {
  const pvp = instance();
  const other = instance({ id: "inst-2", name: "Test" });
  const later = () => {
    let give: (list: InstanceView[]) => void = () => {};
    mocked.listInstanceViews.mockImplementationOnce(() => new Promise((resolve) => (give = resolve)));
    return (list: InstanceView[]) => give(list);
  };
  const start = async () => {
    window.localStorage.setItem("unlimited.instance", other.id);
    mocked.listInstanceViews.mockResolvedValue([pvp, other]);
    const hook = renderHook(() => useAppData());
    await waitFor(() => expect(hook.result.current.instances.status).toBe("ready"));
    act(() => hook.result.current.selection.selectInstance(other));
    expect(hook.result.current.selection.instance?.id).toBe(other.id);
    return hook;
  };

  it("stays selected", async () => {
    const { result } = await start();
    const give = later();
    act(() => result.current.reloadInstances());
    expect(result.current.selection.instance?.id).toBe(other.id);
    expect(result.current.instances.status).toBe("ready");
    await act(async () => give([pvp, { ...other, name: "Renamed" }]));
    expect(result.current.selection.instance?.name).toBe("Renamed");
  });

  it("selects an instance that was just created, not another one of the same version", async () => {
    const { result } = await start();
    const created = instance({ id: "inst-3", name: "New" });
    const give = later();
    act(() => {
      result.current.reloadInstances();
      result.current.selection.selectInstance(created);
    });
    await act(async () => give([pvp, other, created]));
    expect(result.current.selection.instance?.id).toBe(created.id);
  });

  it("falls back to another one when it was deleted", async () => {
    const { result } = await start();
    const give = later();
    act(() => result.current.reloadInstances());
    await act(async () => give([pvp]));
    await waitFor(() => expect(result.current.selection.instance?.id).toBe(pvp.id));
  });
});

describe("changing pages", () => {
  it("starts every page at its top", async () => {
    render(<App />);
    nav("Versions");
    const area = document.querySelector<HTMLElement>(".content")!;
    area.scrollTop = 400;
    nav("Mods");
    await waitFor(() => expect(area.scrollTop).toBe(0));
  });
});
