// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { invoke } from "@tauri-apps/api/core";
import { api } from "../src/api/client";
import { DEFAULT_THEME, THEMES, WELCOME_THEMES, getLauncherThemeAccent, getTheme, hasThemeChoice, initTheme, setTheme } from "../src/core/theme";
import { getNativeFrame, insideTauri, setNativeFrame } from "../src/core/windowFrame";

vi.mock("@tauri-apps/api/core", () => ({
  invoke: vi.fn(),
}));

beforeEach(() => {
  window.localStorage.clear();
  delete document.documentElement.dataset.theme;
  vi.mocked(invoke).mockReset();
});

afterEach(() => {
  delete (window as { __TAURI_INTERNALS__?: unknown }).__TAURI_INTERNALS__;
});

describe("appearance", () => {
  it("offers Classic first, then Colorful, and keeps Light for existing users", () => {
    expect(WELCOME_THEMES.map((t) => t.id)).toEqual(["classic", "colorful"]);
    expect(THEMES.map((t) => t.id)).toEqual(["classic", "colorful", "light"]);
    expect(DEFAULT_THEME).toBe("classic");
  });

  it("starts classic, applies a choice and remembers it", () => {
    expect(hasThemeChoice()).toBe(false);
    expect(getTheme()).toBe("classic");
    setTheme("colorful");
    expect(document.documentElement.dataset.theme).toBe("colorful");
    expect(window.localStorage.getItem("unlimited.theme")).toBe("colorful");
    expect(hasThemeChoice()).toBe(true);
    document.documentElement.dataset.theme = "classic";
    initTheme();
    expect(document.documentElement.dataset.theme).toBe("colorful");
  });

  it("keeps Light selectable and treats it as a light colour scheme", () => {
    setTheme("light");
    expect(document.documentElement.dataset.theme).toBe("light");
    expect(document.documentElement.style.colorScheme).toBe("light");
    setTheme("classic");
    expect(document.documentElement.style.colorScheme).toBe("dark");
  });

  it("ignores names of the looks that were removed", () => {
    for (const old of ["ocean", "sunset", "forest", "midnight", ""]) {
      window.localStorage.setItem("unlimited.theme", old);
      expect(getTheme()).toBe("classic");
    }
    window.localStorage.setItem("unlimited.theme", "dark");
    expect(getTheme()).toBe("classic");
  });

  it("resolves theme accent hex for classic, colorful, and light", () => {
    expect(getLauncherThemeAccent("classic")).toBe("#E25303");
    expect(getLauncherThemeAccent("colorful")).toBe("#E25303");
    expect(getLauncherThemeAccent("light")).toBe("#E25303");
    setTheme("light");
    expect(getLauncherThemeAccent()).toBe("#E25303");
  });

  it("forwards active launcher theme and accent in launch_game IPC args", async () => {
    (window as { __TAURI_INTERNALS__?: unknown }).__TAURI_INTERNALS__ = {};
    vi.mocked(invoke).mockResolvedValue({ pid: 4242, logFile: "/tmp/game.log" });
    setTheme("colorful");

    await api.launchGame("/usr/bin/java", "offline", "MapleTester", "1.21.11", "fabric", "main", "inst-1");

    expect(invoke).toHaveBeenCalledWith("launch_game", {
      javaPath: "/usr/bin/java",
      mode: "offline",
      username: "MapleTester",
      version: "1.21.11",
      loader: "fabric",
      profile: "main",
      instanceId: "inst-1",
      server: null,
      theme: "colorful",
      accent: "#E25303",
    });
  });
});

describe("window frame choice", () => {
  it("is off by default and remembered", () => {
    expect(getNativeFrame()).toBe(false);
    setNativeFrame(true);
    expect(getNativeFrame()).toBe(true);
    setNativeFrame(false);
    expect(getNativeFrame()).toBe(false);
  });

  it("only reports a custom frame inside the desktop app", () => {
    expect(insideTauri()).toBe(false);
  });
});
