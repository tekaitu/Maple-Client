// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const V1 = "maple.homeLayout.v1";
const V2 = "maple.homeLayout.v2";
const start = async () => {
  vi.resetModules();
  return import("../src/core/homeLayout");
};
const old = (ids: string[], hidden: string[] = [], wide: string[] = []) =>
  JSON.stringify({
    widgets: ids.map((id) => ({ id, visible: !hidden.includes(id), size: wide.includes(id) ? "wide" : "normal" })),
    savedLayouts: [],
  });
const OLD_DEFAULT = ["recentInstances", "playPresets", "recentServer", "quickJoin", "downloads", "insights"];

beforeEach(() => window.localStorage.clear());
afterEach(cleanup);

describe("Home layout across updates", () => {
  it("gives untouched old layouts the new default", async () => {
    for (const saved of [
      old(OLD_DEFAULT, ["quickJoin", "downloads"]),
      old(["recentInstances", "playPresets", "quickJoin", "recentServer", "downloads", "insights"]),
    ]) {
      window.localStorage.setItem(V1, saved);
      const home = await start();
      expect(home.getHomeLayout().items).toEqual(home.DEFAULT_HOME_ITEMS);
    }
  });

  it("keeps what a player had hidden, shown and widened", async () => {
    window.localStorage.setItem(V1, old(["playPresets", "downloads", "recentInstances", "recentServer", "quickJoin", "insights"], ["quickJoin", "insights"], ["downloads"]));
    const home = await start();
    const { items } = home.getHomeLayout();
    const y = (id: string) => items.find((item) => item.id === id)!.y;
    expect(items.map((item) => item.id).sort()).toEqual(["downloads", "friends", "instances", "news", "presets", "servers"]);
    expect(items.find((item) => item.id === "downloads")?.w).toBe(12);
    expect(y("presets")).toBeLessThan(y("downloads"));
    expect(y("downloads")).toBeLessThan(y("instances"));
    expect(window.localStorage.getItem(V1)).not.toBeNull();
  });

  it("adds widgets that are new in an update and leaves hidden ones hidden", async () => {
    window.localStorage.setItem(V2, JSON.stringify({
      items: [{ id: "servers", x: 0, y: 0, w: 6, h: 6 }, { id: "gone", x: 6, y: 0, w: 6, h: 6 }],
      known: ["servers", "friends", "news", "instances", "presets", "gone"],
    }));
    const home = await start();
    expect(home.getHomeLayout().items.map((item) => item.id).sort()).toEqual(["activity", "servers"]);
    expect(home.getHomeLayout().items.find((item) => item.id === "servers")).toMatchObject({ x: 0, y: 0, w: 6, h: 6 });
  });

  it("starts with the default when what was saved is damaged", async () => {
    window.localStorage.setItem(V2, "{oops");
    const home = await start();
    expect(home.getHomeLayout().items).toEqual(home.DEFAULT_HOME_ITEMS);
  });

  it("saves every change, undoes it, and keeps named layouts", async () => {
    let home = await start();
    home.hideHomeWidget("news");
    const mine = home.saveNamedHomeLayout("Mine")!;
    home.resetHomeLayout();
    expect(home.getHomeLayout().items).toHaveLength(home.DEFAULT_HOME_ITEMS.length);
    home.undoHomeLayout();
    expect(home.getHomeLayout().items.some((item) => item.id === "news")).toBe(false);
    home.resetHomeLayout();
    home = await start();
    home.applyNamedHomeLayout(mine.id);
    expect(home.getHomeLayout().items.some((item) => item.id === "news")).toBe(false);
    home.deleteNamedHomeLayout(mine.id);
    expect((await start()).getHomeLayout().savedLayouts).toEqual([]);
  });

  it("remembers the size of a hidden widget", async () => {
    const home = await start();
    home.setHomeItems(home.homeGrid.resize(home.getHomeLayout().items, "activity", 3, 9));
    home.hideHomeWidget("activity");
    home.showHomeWidget("activity");
    expect(home.getHomeLayout().items.find((item) => item.id === "activity")).toMatchObject({ w: 3, h: 9 });
  });
});

describe("Editing Home", () => {
  async function board() {
    const home = await start();
    const { GridBoard } = await import("../src/components/GridBoard");
    const { HomeEditBar } = await import("../src/components/home/HomeEditBar");
    const { I18nProvider } = await import("../src/i18n");
    const onDone = vi.fn();
    function Home() {
      const { items } = home.useHomeLayout();
      return (
        <I18nProvider initialLanguage="en">
          <GridBoard engine={home.homeGrid} items={items} editing label={(id) => id} render={(id) => <button type="button">inside {id}</button>} onChange={home.setHomeItems} onHide={home.hideHomeWidget} />
          <HomeEditBar label={(id) => id} onDone={onDone} />
        </I18nProvider>
      );
    }
    const { container } = render(<Home />);
    return { home, onDone, grip: (id: string) => container.querySelector<HTMLElement>(`[data-widget="${id}"] .grid-item__grip`)! };
  }

  it("works with the keyboard alone", async () => {
    const { home, onDone, grip } = await board();
    const place = (id: string) => home.getHomeLayout().items.find((item) => item.id === id);
    fireEvent.keyDown(grip("news"), { key: "ArrowUp" });
    expect(place("news")?.y).toBe(0);
    fireEvent.keyDown(grip("friends"), { key: "ArrowRight", shiftKey: true });
    expect(place("friends")?.w).toBe(4);
    fireEvent.keyDown(grip("friends"), { key: "ArrowUp", shiftKey: true });
    expect(place("friends")?.h).toBe(13);
    fireEvent.keyDown(grip("friends"), { key: "Delete" });
    expect(place("friends")).toBeUndefined();
    fireEvent.click(screen.getByRole("button", { name: /friends/i }));
    expect(place("friends")).toMatchObject({ h: 13 });
    fireEvent.keyDown(window, { key: "z", ctrlKey: true });
    expect(place("friends")).toBeUndefined();
    fireEvent.click(screen.getByRole("button", { name: "Restore default" }));
    expect(home.getHomeLayout().items).toEqual(home.DEFAULT_HOME_ITEMS);
    fireEvent.keyDown(window, { key: "Escape" });
    expect(onDone).toHaveBeenCalledOnce();
  });

  it("keeps what is inside a widget out of reach while it is arranged", async () => {
    await board();
    expect(screen.getByText("inside news").closest("[inert]")).not.toBeNull();
  });

  it("saves, applies and deletes named layouts in the bar", async () => {
    const { home } = await board();
    act(() => home.hideHomeWidget("news"));
    fireEvent.click(screen.getByRole("button", { name: "Layouts" }));
    fireEvent.change(screen.getByRole("textbox"), { target: { value: "PvP" } });
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    fireEvent.click(screen.getByRole("button", { name: "Maple default" }));
    expect(home.getHomeLayout().items).toEqual(home.DEFAULT_HOME_ITEMS);
    fireEvent.click(screen.getByRole("button", { name: "PvP" }));
    expect(home.getHomeLayout().items.some((item) => item.id === "news")).toBe(false);
    fireEvent.click(screen.getByRole("button", { name: /Delete.*PvP/ }));
    expect(home.getHomeLayout().savedLayouts).toEqual([]);
  });
});
