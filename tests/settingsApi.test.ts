// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { invoke } from "@tauri-apps/api/core";
import { api } from "../src/api/client";
import type { Settings, SettingsState } from "../src/api/types";

vi.mock("@tauri-apps/api/core", () => ({ invoke: vi.fn() }));
vi.mock("@tauri-apps/api/event", () => ({ listen: vi.fn() }));

const invokeMock = vi.mocked(invoke);

function state(settings: Settings): SettingsState {
  return {
    settings,
    status: "loaded",
    message: null,
    filePath: "settings.json",
    totalRamMb: 16384,
    minMemoryMb: 1024,
    maxMemoryMb: 14000,
  };
}

const initial: Settings = {
  version: 2,
  javaPath: null,
  memoryMb: 4096,
  gameDir: "C:\\Maple",
  windowWidth: 1280,
  windowHeight: 720,
  jvmArgs: "",
  reduceMotion: false,
  msClientId: null,
  performancePackChoice: "unset",
  language: "en",
};

describe("settings IPC write ordering", () => {
  beforeEach(() => {
    vi.resetAllMocks();
    Object.defineProperty(window, "__TAURI_INTERNALS__", { value: {}, configurable: true });
  });

  afterEach(() => {
    delete (window as Window & { __TAURI_INTERNALS__?: unknown }).__TAURI_INTERNALS__;
  });

  it("merges independent concurrent updates against the latest saved document", async () => {
    let releaseFirst!: () => void;
    let markFirstEntered!: () => void;
    const firstEntered = new Promise<void>((resolve) => {
      markFirstEntered = resolve;
    });
    const firstGate = new Promise<void>((resolve) => {
      releaseFirst = resolve;
    });
    const writes: Settings[] = [];

    invokeMock.mockImplementation(async (command, args) => {
      if (command === "load_settings") return state(initial) as never;
      if (command === "save_settings") {
        const requested = (args as { settings: Settings }).settings;
        writes.push(requested);
        if (writes.length === 1) {
          markFirstEntered();
          await firstGate;
        }
        return { ok: true, errors: [], state: state(requested) } as never;
      }
      throw new Error(`Unexpected command ${command}`);
    });

    await api.loadSettings();
    const memoryUpdate = api.updateSettings({ memoryMb: 6144 });
    await firstEntered;
    const languageUpdate = api.updateSettings({ language: "es" });
    releaseFirst();

    await Promise.all([memoryUpdate, languageUpdate]);
    expect(writes).toHaveLength(2);
    expect(writes[0].memoryMb).toBe(6144);
    expect(writes[1]).toMatchObject({ memoryMb: 6144, language: "es" });
    expect(writes[1].gameDir).toBe(initial.gameDir);
  });

  it("keeps the Java that an install just configured when another setting is saved", async () => {
    const java = "C:\\Maple\\runtime\\bin\\javaw.exe";
    const writes: Settings[] = [];
    invokeMock.mockImplementation(async (command, args) => {
      if (command === "load_settings") return state(initial) as never;
      if (command === "install_java") {
        return { status: "installed", message: null, javaPath: java, configured: true, settings: state({ ...initial, javaPath: java }) } as never;
      }
      if (command === "save_settings") {
        const requested = (args as { settings: Settings }).settings;
        writes.push(requested);
        return { ok: true, errors: [], state: state(requested) } as never;
      }
      throw new Error(`Unexpected command ${command}`);
    });

    await api.loadSettings();
    await api.installJava(21);
    await api.updateSettings({ memoryMb: 6144 });
    expect(writes[0]).toMatchObject({ memoryMb: 6144, javaPath: java });
  });
});
