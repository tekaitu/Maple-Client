// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { InstallerApp } from "../src/installer/InstallerApp";
import { api } from "../src/api/client";
import type { InstallerInspection, InstallerProgress } from "../src/api/types";

vi.mock("../src/api/client", async () => {
  const { createApiMock, mockErrorMessage } = await import("./helpers/mockApi");
  return { api: createApiMock(), errorMessage: mockErrorMessage };
});

const mocked = vi.mocked(api);

const baseInspection = (extra: Partial<InstallerInspection> = {}): InstallerInspection => ({
  version: "0.4.0",
  executableName: "Maple Client.exe",
  defaultDir: "C:\\Users\\Player\\AppData\\Local\\Maple Client",
  targetDir: "C:\\Users\\Player\\AppData\\Local\\Maple Client",
  existingInstall: false,
  existingVersion: null,
  requiredBytes: 64 * 1024 * 1024,
  availableBytes: 8 * 1024 * 1024 * 1024,
  validation: {
    valid: true,
    normalizedPath: "C:\\Users\\Player\\AppData\\Local\\Maple Client",
    exists: false,
    writable: true,
    availableBytes: 8 * 1024 * 1024 * 1024,
    message: null,
  },
  ...extra,
});

describe("Standalone InstallerApp", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocked.installerInspect.mockResolvedValue(baseInspection());
    mocked.onInstallerProgress.mockResolvedValue(() => {});
    mocked.installerCancel.mockResolvedValue(undefined);
    mocked.installerLaunch.mockResolvedValue(undefined);
    mocked.quitApp.mockResolvedValue(undefined);
  });

  afterEach(() => {
    cleanup();
  });

  it("walks Welcome -> Configure -> Verified Complete and launches installed binary", async () => {
    let emitProgress: ((ev: InstallerProgress) => void) | null = null;
    mocked.onInstallerProgress.mockImplementation(async (cb) => {
      emitProgress = cb;
      return () => {
        emitProgress = null;
      };
    });

    mocked.installerRun.mockImplementation(async (opts) => {
      emitProgress?.({
        stage: "writing",
        message: "Copying Maple Client executable...",
        bytesWritten: 32 * 1024 * 1024,
        totalBytes: 64 * 1024 * 1024,
        percent: 50,
      });
      return {
        status: "installed",
        installDir: opts.installDir,
        executablePath: `${opts.installDir}\\Maple Client.exe`,
        upgraded: false,
        desktopShortcut: opts.createDesktopShortcut,
        startMenuShortcut: opts.createStartMenuShortcut,
        sha256: "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
        message: null,
      };
    });

    render(<InstallerApp />);

    expect(await screen.findByText("Install Maple Client on this PC")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    expect(await screen.findByText("Choose Folder & Install")).toBeTruthy();
    const installBtn = screen.getByRole("button", { name: "Install Maple Client" });
    expect((installBtn as HTMLButtonElement).disabled).toBe(false);

    fireEvent.click(installBtn);

    expect(await screen.findByText("Maple Client is Ready")).toBeTruthy();
    expect(screen.getByText(/abcdef0123456789/)).toBeTruthy();
    expect(mocked.installerRun).toHaveBeenCalledWith({
      installDir: "C:\\Users\\Player\\AppData\\Local\\Maple Client",
      createDesktopShortcut: true,
      createStartMenuShortcut: true,
    });

    fireEvent.click(screen.getByRole("button", { name: "Launch Maple Client" }));
    await waitFor(() => {
      expect(mocked.installerLaunch).toHaveBeenCalledWith(
        "C:\\Users\\Player\\AppData\\Local\\Maple Client\\Maple Client.exe",
      );
      expect(mocked.quitApp).toHaveBeenCalled();
    });
  });

  it("detects an existing installation and prevents install when path invalid or disk space insufficient", async () => {
    mocked.installerInspect.mockResolvedValueOnce(
      baseInspection({ existingInstall: true, existingVersion: "0.3.9" }),
    );
    render(<InstallerApp />);
    fireEvent.click(await screen.findByRole("button", { name: "Continue" }));

    expect(await screen.findByText(/Existing Maple Client installation detected/)).toBeTruthy();
    expect(screen.getByRole("button", { name: "Upgrade Maple Client" })).toBeTruthy();

    // Insufficient disk space
    mocked.installerInspect.mockResolvedValueOnce(
      baseInspection({
        validation: {
          valid: true,
          normalizedPath: "D:\\FullDrive\\Maple",
          exists: true,
          writable: true,
          availableBytes: 8 * 1024 * 1024, // 8 MB < 64 MB
          message: null,
        },
      }),
    );
    const input = screen.getByLabelText("Install Folder") as HTMLInputElement;
    fireEvent.change(input, { target: { value: "D:\\FullDrive\\Maple" } });
    fireEvent.click(screen.getByRole("button", { name: "Check" }));

    expect(await screen.findByText(/Not enough disk space available/)).toBeTruthy();
    expect((screen.getByRole("button", { name: "Install Maple Client" }) as HTMLButtonElement).disabled).toBe(true);

    // Non-writable path
    mocked.installerInspect.mockResolvedValueOnce(
      baseInspection({
        validation: {
          valid: false,
          normalizedPath: "C:\\Windows\\System32\\Maple",
          exists: false,
          writable: false,
          availableBytes: 1024 * 1024 * 1024,
          message: "Cannot write to protected folder.",
        },
      }),
    );
    fireEvent.change(input, { target: { value: "C:\\Windows\\System32\\Maple" } });
    fireEvent.click(screen.getByRole("button", { name: "Check" }));

    expect(await screen.findByText("Cannot write to protected folder.")).toBeTruthy();
    expect((screen.getByRole("button", { name: "Install Maple Client" }) as HTMLButtonElement).disabled).toBe(true);
  });

  it("never shows completion screen on failure or cancellation and supports cancel + retry", async () => {
    let resolveRun!: (value: Awaited<ReturnType<typeof api.installerRun>>) => void;
    mocked.installerRun.mockImplementationOnce(
      () =>
        new Promise((res) => {
          resolveRun = res;
        }),
    );

    render(<InstallerApp />);
    fireEvent.click(await screen.findByRole("button", { name: "Continue" }));
    fireEvent.click(await screen.findByRole("button", { name: "Install Maple Client" }));

    const cancelBtn = await screen.findByRole("button", { name: "Cancel Installation" });
    fireEvent.click(cancelBtn);
    await waitFor(() => expect(mocked.installerCancel).toHaveBeenCalled());

    await act(async () => {
      resolveRun({
        status: "cancelled",
        installDir: "C:\\Users\\Player\\AppData\\Local\\Maple Client",
        executablePath: null,
        upgraded: false,
        desktopShortcut: false,
        startMenuShortcut: false,
        sha256: null,
        message: "Installation was cancelled. No partial files remain.",
      });
    });

    expect(await screen.findByText("Installation was cancelled. No partial files remain.")).toBeTruthy();
    expect(screen.queryByText("Maple Client is Ready")).toBeNull();
    expect(screen.getByRole("button", { name: "Retry Installation" })).toBeTruthy();
  });
});
