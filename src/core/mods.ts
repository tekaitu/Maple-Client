import type { InstalledMod, ModHit, ModVersion } from "../api/types";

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
 * The installed jar that is this search result, judged by names alone. Only used for files the
 * mod site does not know (see `core/library.ts`). A jar that names itself has to have exactly
 * that name, so "Sodium Extra" is never taken for "Sodium".
 */
export function installedFor(hit: Pick<ModHit, "title" | "pageUrl" | "id">, installed: InstalledMod[]): InstalledMod | null {
  const keys = hitKeys(hit);
  for (const mod of installed) {
    const own = [mod.name, mod.id].filter((value): value is string => Boolean(value)).map(modKey);
    if (own.length > 0) {
      if (keys.some((key) => own.includes(key))) return mod;
      continue;
    }
    const file = modKey(mod.fileName.replace(/\.jar(\.disabled)?$/i, "").replace(/[-_+ ]v?\d.*$/, ""));
    if (keys.includes(file)) return mod;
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
export const PAGE_SIZE = 24;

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

export interface ModCompatibilityTarget {
  instanceName?: string | null;
  minecraft: string;
  loader: "vanilla" | "fabric";
}

export interface ModVersionCompatibility {
  compatible: boolean;
  status: "compatible" | "wrong-loader" | "wrong-version" | "vanilla-instance";
  reason: string;
  loadersLabel: string;
  versionsLabel: string;
}

function formatLoaderName(id: string): string {
  const lower = id.toLowerCase();
  if (lower === "neoforge") return "NeoForge";
  if (lower === "fabric") return "Fabric";
  if (lower === "forge") return "Forge";
  if (lower === "quilt") return "Quilt";
  return id;
}

/**
 * Evaluates whether a published mod version can actually run on the target instance
 * (matching both Fabric loader support and exact Minecraft version).
 */
export function evaluateModVersionCompatibility(
  modVersion: ModVersion,
  target: ModCompatibilityTarget,
): ModVersionCompatibility {
  const loaders = modVersion.loaders ?? [];
  const gameVersions = modVersion.gameVersions ?? [];
  const loadersLabel = loaders.length > 0 ? loaders.map(formatLoaderName).join(", ") : "Fabric";
  const versionsLabel =
    gameVersions.length > 0
      ? gameVersions.length > 4
        ? `${gameVersions.slice(0, 4).join(", ")} +${gameVersions.length - 4}`
        : gameVersions.join(", ")
      : target.minecraft;
  const targetLabel = target.instanceName
    ? `${target.instanceName} (${target.minecraft} ${target.loader === "fabric" ? "Fabric" : "Vanilla"})`
    : `Minecraft ${target.minecraft} (${target.loader === "fabric" ? "Fabric" : "Vanilla"})`;

  if (target.loader !== "fabric") {
    return {
      compatible: false,
      status: "vanilla-instance",
      reason: `${targetLabel} uses Vanilla — Fabric is required to load mods.`,
      loadersLabel,
      versionsLabel,
    };
  }

  const supportsFabric = loaders.length === 0 || loaders.some((l) => l.toLowerCase() === "fabric");
  const supportsMinecraft = gameVersions.length === 0 || gameVersions.includes(target.minecraft);

  if (!supportsFabric) {
    return {
      compatible: false,
      status: "wrong-loader",
      reason: `Built for ${loadersLabel}, not Fabric.`,
      loadersLabel,
      versionsLabel,
    };
  }

  if (!supportsMinecraft) {
    return {
      compatible: false,
      status: "wrong-version",
      reason: `For Minecraft ${versionsLabel} — incompatible with ${target.minecraft}.`,
      loadersLabel,
      versionsLabel,
    };
  }

  return {
    compatible: true,
    status: "compatible",
    reason: `Compatible with ${targetLabel}`,
    loadersLabel,
    versionsLabel,
  };
}

/** Places compatible versions first while preserving provider order within each group. */
export function sortModVersionsForTarget(
  versions: ModVersion[],
  target: ModCompatibilityTarget,
): ModVersion[] {
  const compatible: ModVersion[] = [];
  const incompatible: ModVersion[] = [];
  for (const v of versions) {
    if (evaluateModVersionCompatibility(v, target).compatible) compatible.push(v);
    else incompatible.push(v);
  }
  return [...compatible, ...incompatible];
}

function modPrefixScore(text: string | null | undefined, slugText: string | null | undefined, rawQuery: string): number {
  const q = rawQuery.trim().toLowerCase();
  if (!q) return 0;
  const qKey = modKey(q);
  const title = (text ?? "").trim().toLowerCase();
  const slug = (slugText ?? "").trim().toLowerCase();
  const titleKey = modKey(title);
  const slugKey = modKey(slug);

  if (title === q || (qKey.length > 0 && titleKey === qKey)) return 7;
  if (slug === q || (qKey.length > 0 && slugKey === qKey)) return 6;
  if (title.startsWith(q)) return 5;
  if (slug.startsWith(q) || (qKey.length > 0 && (titleKey.startsWith(qKey) || slugKey.startsWith(qKey)))) return 4;

  const words = title.split(/[\s._:/-]+/).filter(Boolean);
  if (words.some((w) => w.startsWith(q))) return 3;

  const qWords = q.split(/\s+/).filter(Boolean);
  if (qWords.length > 1 && qWords.every((qw) => words.some((w) => w.startsWith(qw)))) return 2;

  if (title.includes(q) || slug.includes(q) || (qKey.length > 0 && (titleKey.includes(qKey) || slugKey.includes(qKey)))) {
    return 1;
  }
  return 0;
}

/**
 * Ranks mod search hits so mods whose title or slug starts with the typed query
 * always surface first, followed by word-prefix matches and then substring matches.
 * Ties preserve the provider's original order (or download count when close).
 */
export function rankModHitsByQuery<T extends Pick<ModHit, "title" | "pageUrl" | "downloads">>(
  hits: T[],
  query: string,
): T[] {
  const q = query.trim();
  if (!q || hits.length <= 1) return hits;
  return hits
    .map((hit, index) => ({
      hit,
      index,
      score: modPrefixScore(hit.title, projectSlug(hit.pageUrl), q),
    }))
    .sort((a, b) => {
      if (b.score !== a.score) return b.score - a.score;
      if (b.score > 0 && a.score > 0 && b.hit.downloads !== a.hit.downloads) {
        return b.hit.downloads - a.hit.downloads;
      }
      return a.index - b.index;
    })
    .map((item) => item.hit);
}

/**
 * Filters and ranks installed mods by prefix priority when a filter query is typed,
 * while preserving the requested base sort order on ties.
 */
export function filterAndRankInstalledMods(
  mods: InstalledMod[],
  query: string,
  filter: "all" | "on" | "off",
  sortInstalled: string,
): InstalledMod[] {
  const q = query.trim().toLowerCase();
  const qKey = modKey(q);
  const matching = mods.filter((m) => {
    if (filter !== "all" && (m.enabled === false) !== (filter === "off")) return false;
    if (!q) return true;
    const label = m.fileName.replace(/\.disabled$/i, "");
    const title = (m.name ?? "").toLowerCase();
    const id = (m.id ?? "").toLowerCase();
    return (
      label.toLowerCase().includes(q) ||
      title.includes(q) ||
      id.includes(q) ||
      (qKey.length > 0 && (modKey(title).includes(qKey) || modKey(label).includes(qKey)))
    );
  });

  return matching.sort((a, b) => {
    if (q) {
      const aLabel = a.fileName.replace(/\.jar(\.disabled)?$/i, "");
      const bLabel = b.fileName.replace(/\.jar(\.disabled)?$/i, "");
      const aScore = Math.max(
        modPrefixScore(a.name ?? aLabel, a.id ?? aLabel, q),
        modPrefixScore(aLabel, a.id, q),
      );
      const bScore = Math.max(
        modPrefixScore(b.name ?? bLabel, b.id ?? bLabel, q),
        modPrefixScore(bLabel, b.id, q),
      );
      if (bScore !== aScore) return bScore - aScore;
    }
    if (sortInstalled === "version") {
      return (b.version ?? "").localeCompare(a.version ?? "", undefined, { numeric: true });
    }
    const left = (a.name ?? a.fileName).toLowerCase();
    const right = (b.name ?? b.fileName).toLowerCase();
    return sortInstalled === "name-desc" ? right.localeCompare(left) : left.localeCompare(right);
  });
}
