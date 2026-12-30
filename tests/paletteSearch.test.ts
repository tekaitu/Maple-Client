import { describe, expect, it } from "vitest";
import { searchItems, type PaletteItem } from "../src/components/CommandPalette";

const item = (title: string, keywords = "", subtitle = "", group = "Pages"): PaletteItem => ({
  id: title,
  title,
  keywords,
  subtitle,
  group,
  icon: null as unknown as JSX.Element,
  run: () => {},
});
const items = [
  item("Check a crash report", "analyzer", "Paste or inspect logs"),
  item("Memory", "settings ram gb", "", "Settings"),
  item("Survival with friends", "instance 1.21.11 fabric"),
  item("Servers", "multiplayer ip join"),
  item("Discord", "settings presence", "", "Settings"),
];
const names = (query: string) => searchItems(items, query).map((found) => found.title);

describe("search in the launcher", () => {
  it("puts a name that starts with the word above everything that only mentions it", () => {
    expect(names("se")[0]).toBe("Servers");
    expect(names("rep")).toEqual(["Check a crash report"]);
  });
  it("needs every word, wherever each one stands", () => {
    expect(names("fabric survival")).toEqual(["Survival with friends"]);
    expect(names("settings ram")).toEqual(["Memory"]);
    expect(names("servers ram")).toEqual([]);
  });
});
