// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from "vitest";

const STORAGE_KEY = "maple.homeLayout.v1";
const previousDefault = [
  "recentInstances",
  "playPresets",
  "quickJoin",
  "recentServer",
  "downloads",
  "insights",
].map((id) => ({ id, visible: true, size: "normal" }));

describe("Home dashboard layout migration", () => {
  beforeEach(() => {
    window.localStorage.clear();
    vi.resetModules();
  });

  it("moves only the untouched default layout into balanced dashboard columns", async () => {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify({ widgets: previousDefault, savedLayouts: [] }));
    const { getHomeLayout } = await import("../src/core/homeLayout");

    expect(getHomeLayout().widgets.map((widget) => widget.id)).toEqual([
      "recentInstances",
      "playPresets",
      "recentServer",
      "quickJoin",
      "downloads",
      "insights",
    ]);
  });

  it("preserves a customized widget order during the default-layout migration", async () => {
    const customized = [previousDefault[0], previousDefault[2], previousDefault[1], ...previousDefault.slice(3)];
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify({ widgets: customized, savedLayouts: [] }));
    const { getHomeLayout } = await import("../src/core/homeLayout");

    expect(getHomeLayout().widgets.map((widget) => widget.id)).toEqual([
      "recentInstances",
      "quickJoin",
      "playPresets",
      "recentServer",
      "downloads",
      "insights",
    ]);
  });
});
