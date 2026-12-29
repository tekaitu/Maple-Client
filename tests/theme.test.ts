// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { invoke } from "@tauri-apps/api/core";
import { api } from "../src/api/client";
import { DEFAULT_THEME, THEMES, WELCOME_THEMES, getLauncherThemeAccent, getLauncherWindowBackground, getTheme, hasThemeChoice, initTheme, setTheme } from "../src/core/theme";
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
  it("offers the Website's light and dark themes first and keeps Forest optional", () => {
    expect(WELCOME_THEMES.map((t) => t.id)).toEqual(["light", "classic"]);
    expect(THEMES.map((t) => t.id)).toEqual(["light", "classic", "colorful"]);
    expect(DEFAULT_THEME).toBe("light");
  });

  it("starts with Website light, applies a choice and remembers it", () => {
    expect(hasThemeChoice()).toBe(false);
    expect(getTheme()).toBe("light");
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
      expect(getTheme()).toBe("light");
    }
    window.localStorage.setItem("unlimited.theme", "dark");
    expect(getTheme()).toBe("light");
  });

  it("resolves Website light and dark accents, with Maple orange in Forest", () => {
    expect(getLauncherThemeAccent("classic")).toBe("#C65A24");
    expect(getLauncherThemeAccent("colorful")).toBe("#E25303");
    expect(getLauncherThemeAccent("light")).toBe("#E25303");
    setTheme("light");
    expect(getLauncherThemeAccent()).toBe("#E25303");
  });

  it("uses the active theme's semantic background for the native window", () => {
    expect(getLauncherWindowBackground("light")).toBe("#FFF3EC");
    expect(getLauncherWindowBackground("classic")).toBe("#0D0D0F");
    expect(getLauncherWindowBackground("colorful")).toBe("#0F1613");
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
