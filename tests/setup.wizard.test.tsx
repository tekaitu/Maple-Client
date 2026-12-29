// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { SetupWizard } from "../src/components/SetupWizard";
import { analyzeJava, toJavaView } from "../src/core/java";
import { defaultSetupState, loadSetupState, saveSetupState, shouldAutoOpenSetup } from "../src/core/setup";
import { getTheme, initTheme } from "../src/core/theme";
import { api } from "../src/api/client";
import type { AppData } from "../src/hooks/useAppData";
import { appInfo, java17Raw, java21Raw, settingsState, systemInfo } from "./helpers/fixtures";

vi.mock("../src/api/client", async () => {
  const { createApiMock, mockErrorMessage } = await import("./helpers/mockApi");
  return { api: createApiMock(), errorMessage: mockErrorMessage };
});

const mocked = vi.mocked(api);

const readyJava21 = () => toJavaView([analyzeJava(java21Raw)], 1);
const readyJava17 = () => toJavaView([analyzeJava(java17Raw)], 1);

function makeAppData(overrides: Partial<AppData> = {}): AppData {
  const baseSettings = settingsState();
  return {
    app: { status: "ready", data: appInfo },
    system: { status: "ready", data: systemInfo },
    settings: { status: "ready", data: baseSettings },
    java: { status: "ready", data: readyJava21() },
    versions: { status: "ready", data: ["1.21.11", "1.21.4", "1.8.9"] },
    catalog: { status: "ready", data: { recommended: "1.21.11", latest: "1.21.11", versions: [] } },
    selection: { version: "1.21.11", loader: "fabric", setVersion: vi.fn(), setLoader: vi.fn() },
    game: {
      status: "ready",
      data: {
        installed: false,
        minecraft: "1.21.11",
        loader: "fabric",
        gameDir: baseSettings.settings.gameDir,
        running: false,
      },
      refresh: vi.fn(),
    },
    account: {
      state: { phase: "signedIn", profile: { id: "uuid", name: "MaplePlayer", ownsMinecraft: true } },
      accounts: [],
      signIn: vi.fn(),
      cancel: vi.fn(),
      switchAccount: vi.fn(),
      signOut: vi.fn(),
      openLink: vi.fn(),
    } as unknown as AppData["account"],
    installer: {
      state: { phase: "idle" },
      start: vi.fn(),
      cancel: vi.fn(),
      dismiss: vi.fn(),
    },
    instances: { status: "ready", data: [] },
    applySettings: vi.fn(),
    reloadJava: vi.fn(),
    reloadInstances: vi.fn(),
    ...overrides,
  } as unknown as AppData;
}

describe("SetupWizard and persistent setup state", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    localStorage.clear();
    initTheme();
    mocked.listGameVersions.mockResolvedValue(["1.21.11", "1.21.4", "1.8.9"]);
    mocked.validateDirectory.mockResolvedValue({
      valid: true,
      normalizedPath: "C:\\Users\\player\\AppData\\Roaming\\com.limitedfps.app\\game",
      exists: true,
      writable: true,
      availableBytes: 50 * 1024 * 1024 * 1024,
      message: null,
    });
    mocked.saveSettings.mockImplementation(async (next) => ({
      ok: true,
      errors: [],
      state: { ...settingsState(), settings: { ...settingsState().settings, ...next } },
    }));
    mocked.updateSettings.mockImplementation((patch) =>
      mocked.saveSettings({ ...settingsState().settings, ...patch }),
    );
    mocked.gameStatus.mockResolvedValue({
      installed: false,
      minecraft: "1.21.11",
      loader: "fabric",
      gameDir: "C:\\Users\\player\\AppData\\Roaming\\com.limitedfps.app\\game",
      running: false,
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
      message: "Maple Core ready",
    });
    mocked.onGameProgress.mockResolvedValue(() => {});
  });

  afterEach(() => {
    cleanup();
  });

  it("tracks resumable state via shouldAutoOpenSetup and loadSetupState", () => {
    expect(shouldAutoOpenSetup()).toBe(true);

    saveSetupState({
      ...defaultSetupState(),
      currentStep: 4,
      completedSteps: [1, 2, 3],
      completed: false,
    });
    expect(shouldAutoOpenSetup()).toBe(true);
    expect(loadSetupState().currentStep).toBe(4);

    localStorage.clear();
    localStorage.setItem("unlimited.theme", "classic");
    expect(shouldAutoOpenSetup()).toBe(false);
  });

  it("offers inline Java installation when compatible runtime is missing", async () => {
    const startJava = vi.fn();
    const data = makeAppData({
      java: { status: "ready", data: readyJava17() },
      installer: { state: { phase: "idle" }, start: startJava, cancel: vi.fn(), dismiss: vi.fn() },
    });

    render(<SetupWizard data={data} initialStep={3} onComplete={vi.fn()} />);

    expect(await screen.findByText(/Compatible Java 21 is missing/)).toBeTruthy();
    const installBtn = screen.getByRole("button", { name: "Install Java 21" });
    fireEvent.click(installBtn);
    expect(startJava).toHaveBeenCalledWith(21);
  });

  it("keeps setup blocked when game files cannot be verified", async () => {
    mocked.gameStatus.mockRejectedValue(new Error("the game folder could not be read"));
    render(<SetupWizard data={makeAppData()} initialStep={6} onComplete={vi.fn()} />);

    expect(await screen.findByText(/Could not verify Minecraft files: the game folder could not be read/)).toBeTruthy();
    expect((screen.getByRole("button", { name: "Continue" }) as HTMLButtonElement).disabled).toBe(true);
  });

  it("shows cancellation failures and re-enables the cancellation control", async () => {
    let resolveInstall!: (value: Awaited<ReturnType<typeof api.installGame>>) => void;
    mocked.installGame.mockImplementation(
      () => new Promise((resolve) => {
        resolveInstall = resolve;
      }),
    );
    mocked.cancelGameInstall.mockRejectedValue(new Error("installer unavailable"));
    render(<SetupWizard data={makeAppData()} initialStep={6} onComplete={vi.fn()} />);

    fireEvent.click(await screen.findByRole("button", { name: "Prepare Game Files" }));
    fireEvent.click(await screen.findByRole("button", { name: "Cancel" }));
    expect(await screen.findByText(/Could not cancel the download: installer unavailable/)).toBeTruthy();
    expect((screen.getByRole("button", { name: "Cancel" }) as HTMLButtonElement).disabled).toBe(false);

    await act(async () => {
      resolveInstall({ status: "cancelled", loader: "fabric", message: "Cancelled." });
    });
  });

  it("walks all 7 steps, blocks preparation failure, and completes cleanly on verified success", async () => {
    const onComplete = vi.fn();
    const data = makeAppData();

    render(<SetupWizard data={data} onComplete={onComplete} />);

    // Step 1: Welcome
    expect(screen.getByText("Welcome to Maple Client")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    // Step 2: Theme
    expect(await screen.findByText("Choose Your Theme")).toBeTruthy();
    fireEvent.click(screen.getByRole("radio", { name: "Light theme" }));
    expect(getTheme()).toBe("light");
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    // Step 3: Java Runtime (Java 21 already ready)
    expect(await screen.findByText("Java Runtime Detection")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    // Step 4: Directory (reject invalid, then accept valid)
    expect(await screen.findByText("Minecraft Directory")).toBeTruthy();
    await waitFor(() => expect(screen.getByRole("button", { name: "Validate" })).toBeTruthy());

    mocked.validateDirectory.mockResolvedValueOnce({
      valid: false,
      normalizedPath: "Z:\\Missing\\Game",
      exists: false,
      writable: false,
      availableBytes: null,
      message: "Drive Z is not available.",
    });
    fireEvent.change(screen.getByLabelText("Game Directory Path"), { target: { value: "Z:\\Missing\\Game" } });
    expect(await screen.findByText("Drive Z is not available.")).toBeTruthy();
    expect((screen.getByRole("button", { name: "Save & Continue" }) as HTMLButtonElement).disabled).toBe(true);

    mocked.validateDirectory.mockResolvedValueOnce({
      valid: true,
      normalizedPath: "C:\\MapleGame",
      exists: true,
      writable: true,
      availableBytes: 20 * 1024 * 1024 * 1024,
      message: null,
    });
    fireEvent.change(screen.getByLabelText("Game Directory Path"), { target: { value: "C:\\MapleGame" } });
    await waitFor(() =>
      expect((screen.getByRole("button", { name: "Save & Continue" }) as HTMLButtonElement).disabled).toBe(false),
    );
    fireEvent.click(screen.getByRole("button", { name: "Save & Continue" }));

    // Step 5: Memory
    expect(await screen.findByText("Memory Allocation")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Use Recommended" }));
    fireEvent.click(screen.getByRole("button", { name: "Save & Continue" }));

    // Step 6: Prepare Files -> fail first, verify Continue stays disabled
    expect(await screen.findByRole("heading", { name: "Prepare Game Files" })).toBeTruthy();
    mocked.installGame.mockResolvedValueOnce({
      status: "failed",
      loader: "fabric",
      message: "Network timeout while downloading Fabric libraries.",
    });
    fireEvent.click(screen.getByRole("button", { name: "Prepare Game Files" }));
    expect(await screen.findByText("Network timeout while downloading Fabric libraries.")).toBeTruthy();
    expect((screen.getByRole("button", { name: "Continue" }) as HTMLButtonElement).disabled).toBe(true);

    // Retry succeeds -> gameStatus becomes installed -> Continue unlocks
    mocked.installGame.mockResolvedValueOnce({
      status: "installed",
      loader: "fabric",
      message: null,
    });
    mocked.gameStatus.mockResolvedValue({
      installed: true,
      minecraft: "1.21.11",
      loader: "fabric",
      gameDir: "C:\\MapleGame",
      running: false,
    });
    fireEvent.click(screen.getByRole("button", { name: "Retry Preparation" }));
    await waitFor(() =>
      expect((screen.getByRole("button", { name: "Continue" }) as HTMLButtonElement).disabled).toBe(false),
    );
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    // Step 7: Ready -> Launch Maple Client marks setup complete
    expect(await screen.findByText("You're Ready to Play")).toBeTruthy();
    expect(screen.getByText("MaplePlayer")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Launch Maple Client" }));

    expect(onComplete).toHaveBeenCalledWith("home");
    expect(loadSetupState().completed).toBe(true);
    expect(shouldAutoOpenSetup()).toBe(false);
  });

  it("resumes on the previously saved step after unmounting mid-wizard", async () => {
    const data = makeAppData();
    const { unmount } = render(<SetupWizard data={data} onComplete={vi.fn()} />);
    fireEvent.click(screen.getByRole("button", { name: "Continue" })); // Step 1 -> 2
    fireEvent.click(await screen.findByRole("button", { name: "Continue" })); // Step 2 -> 3
    expect(await screen.findByText("Java Runtime Detection")).toBeTruthy();
    unmount();

    render(<SetupWizard data={data} onComplete={vi.fn()} />);
    expect(screen.getByText("Java Runtime Detection")).toBeTruthy();
  });
});
