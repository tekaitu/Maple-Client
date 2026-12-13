// @vitest-environment jsdom
import { beforeEach, describe, expect, it } from "vitest";
import {
  DEFAULT_ACCENT,
  DEFAULT_THEME,
  THEMES,
  WELCOME_THEMES,
  getAccentColor,
  getTheme,
  hasThemeChoice,
  initTheme,
  normalizeHexColor,
  resetAccentColor,
  setAccentColor,
  setTheme,
} from "../src/core/theme";
import { getNativeFrame, insideTauri, setNativeFrame } from "../src/core/windowFrame";

beforeEach(() => {
  window.localStorage.clear();
  delete document.documentElement.dataset.theme;
  delete document.documentElement.dataset.accent;
});

describe("appearance", () => {
  it("offers Classic, Dark, Colorful, and keeps Light selectable", () => {
    expect(WELCOME_THEMES.map((t) => t.id)).toEqual(["classic", "dark", "colorful"]);
    expect(THEMES.map((t) => t.id)).toEqual(["classic", "dark", "colorful", "light"]);
    expect(DEFAULT_THEME).toBe("classic");
  });

  it("starts classic, applies a choice including dark/colorful, and remembers it", () => {
    expect(hasThemeChoice()).toBe(false);
    expect(getTheme()).toBe("classic");
    setTheme("dark");
    expect(document.documentElement.dataset.theme).toBe("dark");
    expect(window.localStorage.getItem("unlimited.theme")).toBe("dark");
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
  });

  it("persists and normalizes customizable accent colors with Maple orange default", () => {
    expect(getAccentColor()).toBe(DEFAULT_ACCENT);
    expect(normalizeHexColor("abc")).toBe("#aabbcc");
    expect(normalizeHexColor("not-a-hex")).toBeNull();

    expect(setAccentColor("#3b82f6")).toBe(true);
    expect(getAccentColor()).toBe("#3b82f6");
    expect(document.documentElement.dataset.accent).toBe("#3b82f6");
    expect(document.documentElement.style.getPropertyValue("--accent")).toBe("#3b82f6");

    expect(setAccentColor("invalid")).toBe(false);
    expect(getAccentColor()).toBe("#3b82f6");

    resetAccentColor();
    expect(getAccentColor()).toBe(DEFAULT_ACCENT);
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
