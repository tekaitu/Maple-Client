import test from "node:test";
import assert from "node:assert/strict";
import { filterAndRankInstalledMods, rankModHitsByQuery } from "./mods";
import type { InstalledMod, ModHit } from "../api/types";

function hit(id: string, title: string, downloads: number, slug = title.toLowerCase().replace(/\s+/g, "-")): ModHit {
  return {
    provider: "modrinth",
    id,
    title,
    description: "",
    author: "tester",
    downloads,
    iconUrl: null,
    pageUrl: `https://modrinth.com/mod/${slug}`,
  };
}

function installed(fileName: string, name?: string, enabled = true): InstalledMod {
  return {
    fileName,
    size: 1024,
    enabled,
    name: name ?? null,
    version: "1.0.0",
    id: name ? name.toLowerCase() : null,
  };
}

test("rankModHitsByQuery places exact prefix and word-prefix hits ahead of high-download substring hits", () => {
  const hits = [
    hit("1", "Not Enough Crashes (Fabric)", 9_000_000, "not-enough-crashes"),
    hit("2", "Sodium Extra", 4_000_000, "sodium-extra"),
    hit("3", "Sodium", 15_000_000, "sodium"),
    hit("4", "Better Sodium Options", 5_000_000, "better-sodium-options"),
  ];

  const ranked = rankModHitsByQuery(hits, "sod");
  assert.deepEqual(
    ranked.map((m) => m.title),
    ["Sodium", "Sodium Extra", "Better Sodium Options", "Not Enough Crashes (Fabric)"],
  );
});

test("rankModHitsByQuery honors exact match first regardless of downloads", () => {
  const hits = [
    hit("1", "Iris Shaders", 18_000_000, "iris"),
    hit("2", "Iris Shader Packs Helper", 25_000_000, "iris-helper"),
    hit("3", "Iris", 300_000, "iris-exact"),
  ];

  const ranked = rankModHitsByQuery(hits, "iris");
  assert.equal(ranked[0]?.title, "Iris");
});

test("filterAndRankInstalledMods surfaces prefix matches before substring matches", () => {
  const list = [
    installed("indium-1.0.jar", "Indium"),
    installed("better-sodium.jar", "Better Sodium"),
    installed("sodium-0.6.jar", "Sodium"),
  ];

  const filtered = filterAndRankInstalledMods(list, "sod", "all", "name");
  assert.deepEqual(
    filtered.map((m) => m.name),
    ["Sodium", "Better Sodium"],
  );
});
