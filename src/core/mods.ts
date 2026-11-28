import type { InstalledMod, ModHit } from "../api/types";

export interface PackMod {
  slug: string;
  name: string;
  why: string;
}

export interface ModPack {
  id: "performance" | "hud";
  title: string;
  description: string;
  mods: PackMod[];
}

/**
 * Ready-made sets of Fabric mods, like the built-in modules of a PvP client.
 * Modrinth project slugs; required mods (Fabric API and so on) come along automatically.
 * A mod that has no build for the chosen Minecraft version is skipped and reported.
 */
export const MOD_PACKS: ModPack[] = [
  {
    id: "performance",
    title: "Performance pack",
    description: "More FPS and smoother play on low-end PCs.",
    mods: [
      { slug: "sodium", name: "Sodium", why: "Much faster rendering" },
      { slug: "lithium", name: "Lithium", why: "Smoother game logic" },
      { slug: "ferrite-core", name: "FerriteCore", why: "Uses less memory" },
      { slug: "entityculling", name: "Entity Culling", why: "Skips drawing what you can't see" },
      { slug: "immediatelyfast", name: "ImmediatelyFast", why: "Faster menus and text" },
      { slug: "modernfix", name: "ModernFix", why: "Faster start-up and less lag" },
      { slug: "dynamic-fps", name: "Dynamic FPS", why: "Saves power when the window is idle" },
    ],
  },
  {
    id: "hud",
    title: "HUD & PvP pack",
    description: "On-screen info and tools: FPS, keystrokes, clicks per second, zoom.",
    mods: [
      { slug: "sodium-extra", name: "Sodium Extra", why: "FPS and coordinates overlay" },
      { slug: "modern-keystrokes", name: "Modern Keystrokes", why: "Shows the keys you press" },
      { slug: "cps-plus", name: "CPS+", why: "Clicks per second counter" },
      { slug: "zoomify", name: "Zoomify", why: "Zoom key with smooth zoom" },
      { slug: "modmenu", name: "Mod Menu", why: "In-game menu to change mod settings" },
    ],
  },
];

/** Kept for the performance set on its own. */
export const FPS_PACK: PackMod[] = MOD_PACKS[0].mods;

/** The slug of a Modrinth project page: `https://modrinth.com/mod/sodium` -> `sodium`. */
export function projectSlug(pageUrl: string | null | undefined): string | null {
  const match = /modrinth\.com\/(?:mod|shader|resourcepack)\/([^/?#]+)/i.exec(pageUrl ?? "");
  return match ? match[1].toLowerCase() : null;
}

/** Letters and digits only, so "Fabric API" and `fabric-api-0.92.jar` can be compared. */
export function modKey(text: string): string {
  return text.toLowerCase().replace(/[^a-z0-9]/g, "");
}

/** The names a search result can be known by: its title, its slug and its project id. */
export function hitKeys(hit: Pick<ModHit, "title" | "pageUrl" | "id">): string[] {
  const slug = projectSlug(hit.pageUrl);
  return [modKey(hit.title), slug ? modKey(slug) : "", modKey(hit.id)].filter((key) => key.length >= 3);
}

/**
 * The installed jar that is this search result, if any. A jar is recognised by
 * what it says about itself and by its file name, because the launcher does not
 * keep a list of which project each file came from.
 */
export function installedFor(hit: Pick<ModHit, "title" | "pageUrl" | "id">, installed: InstalledMod[]): InstalledMod | null {
  const keys = hitKeys(hit);
  for (const mod of installed) {
    const own = [mod.name, mod.id, mod.fileName.replace(/\.jar(\.disabled)?$/i, "")]
      .filter((value): value is string => Boolean(value))
      .map((value) => modKey(value));
    if (keys.some((key) => own.some((name) => name === key || name.startsWith(key)))) return mod;
  }
  return null;
}

/** "1.2.3" and "v1.2.3" are the same version; anything else is a different build. */
export function sameVersion(a: string | null | undefined, b: string | null | undefined): boolean {
  if (!a || !b) return false;
  return a.trim().replace(/^v/i, "").toLowerCase() === b.trim().replace(/^v/i, "").toLowerCase();
}

export function formatDownloads(n: number): string {
  if (n >= 1_000_000) return `${(n / 1_000_000).toFixed(1).replace(/\.0$/, "")}M`;
  if (n >= 1_000) return `${(n / 1_000).toFixed(1).replace(/\.0$/, "")}k`;
  return String(n);
}

export function formatFileSize(bytes: number): string {
  if (bytes >= 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  return `${Math.max(1, Math.round(bytes / 1024))} KB`;
}

/** Modrinth's categories for mods, in the order they are listed in the filter. */
export const MOD_CATEGORIES: ReadonlyArray<{ id: string; label: string }> = [
  { id: "optimization", label: "Optimization" },
  { id: "utility", label: "Utility" },
  { id: "game-mechanics", label: "Game mechanics" },
  { id: "decoration", label: "Decoration" },
  { id: "equipment", label: "Equipment" },
  { id: "library", label: "Library" },
  { id: "adventure", label: "Adventure" },
  { id: "mobs", label: "Mobs" },
  { id: "worldgen", label: "World generation" },
  { id: "magic", label: "Magic" },
  { id: "technology", label: "Technology" },
  { id: "storage", label: "Storage" },
  { id: "transportation", label: "Transportation" },
  { id: "food", label: "Food" },
  { id: "management", label: "Management" },
  { id: "social", label: "Social" },
  { id: "economy", label: "Economy" },
  { id: "minigame", label: "Minigame" },
  { id: "cursed", label: "Cursed" },
];

/** How many results one page of the browser shows (the same number the search asks for). */
export const PAGE_SIZE = 20;

export const MOD_SORTS: ReadonlyArray<{ id: string; label: string }> = [
  { id: "", label: "Best match" },
  { id: "downloads", label: "Most downloaded" },
  { id: "newest", label: "Newest" },
  { id: "updated", label: "Recently updated" },
];

/** The page numbers to show: always the first and last, and a few around the current one. `null` is a gap ("…"). */
export function pageWindow(page: number, pages: number): Array<number | null> {
  if (pages <= 7) return Array.from({ length: pages }, (_, i) => i + 1);
  const keep = new Set([1, pages, page - 1, page, page + 1]);
  if (page <= 3) [2, 3, 4].forEach((n) => keep.add(n));
  if (page >= pages - 2) [pages - 3, pages - 2, pages - 1].forEach((n) => keep.add(n));
  const list = [...keep].filter((n) => n >= 1 && n <= pages).sort((a, b) => a - b);
  const out: Array<number | null> = [];
  list.forEach((n, i) => {
    if (i > 0 && n - list[i - 1] > 1) out.push(null);
    out.push(n);
  });
  return out;
}
