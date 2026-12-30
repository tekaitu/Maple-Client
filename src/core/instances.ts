import type { InstanceView, VersionEntry } from "../api/types";
import { LEGACY_ART, versionArt } from "./art";
import { formatAgo, type RecentPlay } from "./recent";

/** One group of Minecraft releases on the Versions page. */
export interface VersionFamily {
  key: string;
  title: string;
  blurb: string;
  art: string;
  /** The minor version this family is about (`1.21`, `1.8`, ...), `year` for releases numbered by year, or `other`. */
  minor: number | "year" | "other";
}

/**
 * Version families, newest first. Each has its own picture, so the page never
 * looks like one template repeated: the artwork is chosen by the family, not by
 * a hash of the version.
 */
export const FAMILIES: VersionFamily[] = [
  {
    key: "year",
    title: "Minecraft 26",
    blurb: "The newest releases, numbered by year.",
    art: versionArt("26.1") ?? LEGACY_ART,
    minor: "year",
  },
  {
    key: "1.21",
    title: "Minecraft 1.21",
    blurb: "Bundles, trial chambers and the pale garden.",
    art: versionArt("1.21.0") ?? LEGACY_ART,
    minor: 21,
  },
  {
    key: "1.20",
    title: "Minecraft 1.20",
    blurb: "Trails & Tales: cherry groves, archaeology and camels.",
    art: versionArt("1.20.0") ?? LEGACY_ART,
    minor: 20,
  },
  {
    key: "1.19",
    title: "Minecraft 1.19",
    blurb: "The Wild Update: the deep dark, ancient cities and mangroves.",
    art: versionArt("1.19.0") ?? LEGACY_ART,
    minor: 19,
  },
  {
    key: "1.18",
    title: "Minecraft 1.18",
    blurb: "Caves & Cliffs part two: taller mountains and bigger caves.",
    art: versionArt("1.18.0") ?? LEGACY_ART,
    minor: 18,
  },
  {
    key: "1.17",
    title: "Minecraft 1.17",
    blurb: "Caves & Cliffs part one: copper, axolotls and goats.",
    art: versionArt("1.17.0") ?? LEGACY_ART,
    minor: 17,
  },
  {
    key: "1.16",
    title: "Minecraft 1.16",
    blurb: "The Nether Update: new biomes, bastions and netherite.",
    art: versionArt("1.16.0") ?? LEGACY_ART,
    minor: 16,
  },
  {
    key: "1.12",
    title: "Minecraft 1.12",
    blurb: "The classic modding era, still the home of many packs.",
    art: versionArt("1.12.0") ?? LEGACY_ART,
    minor: 12,
  },
  {
    key: "1.8",
    title: "Minecraft 1.8",
    blurb: "The PvP standard: combat, practice servers and old clients.",
    art: versionArt("1.8.0") ?? LEGACY_ART,
    minor: 8,
  },
  {
    key: "other",
    title: "Other releases",
    blurb: "Everything else from 1.9 to 1.15, for older worlds and servers.",
    art: LEGACY_ART,
    minor: "other",
  },
];

/** Which family a Minecraft version belongs to. */
export function familyOf(version: string): VersionFamily {
  const [first, second] = version.split(".");
  const minor = first === "1" ? Number(second ?? NaN) : "year";
  const family = FAMILIES.find((f) => f.minor === minor);
  if (family) return family;
  // 1.13 - 1.15 have no family card of their own; they live with the older releases.
  return FAMILIES[FAMILIES.length - 1];
}

export interface FamilyGroup {
  family: VersionFamily;
  versions: VersionEntry[];
}

/**
 * Groups Mojang's catalogue into the family cards. Only installable releases
 * are offered; snapshots stay out of the group lists (they cannot be installed
 * by this build) and are counted so the page can say so.
 */
export function groupByFamily(entries: VersionEntry[]): { groups: FamilyGroup[]; snapshots: number } {
  const byFamily = new Map<string, VersionEntry[]>();
  let snapshots = 0;
  for (const entry of entries) {
    if (entry.kind === "snapshot") {
      snapshots += 1;
      continue;
    }
    if (!entry.supported) continue;
    const family = familyOf(entry.id);
    const list = byFamily.get(family.key) ?? [];
    list.push(entry);
    byFamily.set(family.key, list);
  }
  const groups = FAMILIES.map((family) => ({
    family,
    versions: (byFamily.get(family.key) ?? []).slice().sort((a, b) => compareVersions(b.id, a.id)),
  })).filter((g) => g.versions.length > 0);
  return { groups, snapshots };
}

export function compareVersions(a: string, b: string): number {
  const pa = a.split(".").map((p) => Number(p) || 0);
  const pb = b.split(".").map((p) => Number(p) || 0);
  for (let i = 0; i < Math.max(pa.length, pb.length); i++) {
    const x = pa[i] ?? 0;
    const y = pb[i] ?? 0;
    if (x !== y) return x - y;
  }
  return 0;
}

/** The most recently played instances, newest first, without duplicates. */
export function recentlyPlayed(instances: InstanceView[], fallback: RecentPlay | null, limit = 4): InstanceView[] {
  const played = instances.filter((i) => i.lastPlayed > 0).sort((a, b) => b.lastPlayed - a.lastPlayed);
  const out = played.slice(0, limit);
  if (out.length === 0 && fallback) {
    // Before the first launch in this build the instance store has no timestamp yet;
    // the remembered last launch still describes a real session.
    const match = instances.find(
      (i) => i.minecraft === fallback.version && i.loader === fallback.loader,
    );
    if (match) out.push(match);
  }
  return out;
}

/** Everything a search box should match for one instance. */
export function recentSearchText(i: InstanceView): string {
  return [i.name, i.minecraft, i.loader, i.loaderVersion ?? "", i.loader === "fabric" ? "fabric" : "vanilla"]
    .join(" ")
    .toLowerCase();
}

export type LibrarySort = "recent" | "name" | "version";

/** Library order: recently played first, then name or newest Minecraft version. */
export function sortInstances(list: InstanceView[], sort: LibrarySort): InstanceView[] {
  const out = list.slice();
  if (sort === "name") {
    out.sort((a, b) => a.name.localeCompare(b.name, undefined, { sensitivity: "base" }));
  } else if (sort === "version") {
    out.sort((a, b) => compareVersions(b.minecraft, a.minecraft) || a.name.localeCompare(b.name));
  } else {
    out.sort((a, b) => b.lastPlayed - a.lastPlayed || a.name.localeCompare(b.name));
  }
  return out;
}

export function lastPlayedText(at: number): string {
  if (!at) return "Never played";
  return `Played ${formatAgo(at)}`;
}

/** Readable total duration for launcher statistics (e.g. "0m", "24m", "3h 15m"). */
export function formatPlaytime(ms: number): string {
  const safe = Number.isFinite(ms) && ms > 0 ? ms : 0;
  if (safe === 0) return "0m";
  const totalMinutes = Math.floor(safe / 60_000);
  if (totalMinutes < 1) return "< 1m";
  const hours = Math.floor(totalMinutes / 60);
  const minutes = totalMinutes % 60;
  if (hours === 0) return `${minutes}m`;
  if (minutes === 0) return `${hours}h`;
  return `${hours}h ${minutes}m`;
}

/**
 * Aggregates overall playtime across all instances. Prefers the authoritative
 * Rust `PlaytimeStats` summary (which also preserves archived hours from removed
 * instances) and falls back cleanly to summing active `InstanceView` records.
 */
/**
 * The instance a start by version counts for, as `credited_id` in the launcher's Rust code decides it:
 * the one that belongs to the installed version itself, never a copy the player made.
 */
export function instanceOfVersion(instances: InstanceView[], version: string, loader: string): InstanceView | null {
  return (
    instances.find((i) =>
      loader === "fabric" ? i.id.startsWith("fabric-loader-") && i.id.endsWith(`-${version}`) : i.id === version,
    ) ?? null
  );
}

export function summarizePlaytime(
  instances: InstanceView[],
  backendStats?: {
    totalMs: number;
    totalSessions: number;
    activeInstances: number;
    playedInstances: number;
    archivedMs: number;
  } | null,
) {
  let activeMs = 0;
  let activeSessions = 0;
  let playedInstances = 0;
  for (const inst of instances) {
    const ms = inst.playTimeMs ?? 0;
    const sessions = inst.launchCount ?? 0;
    activeMs += ms;
    activeSessions += sessions;
    if (ms > 0 || sessions > 0 || inst.lastPlayed > 0) playedInstances += 1;
  }
  const archivedMs = backendStats?.archivedMs ?? 0;
  const totalMs = Math.max(backendStats?.totalMs ?? 0, activeMs + archivedMs);
  const totalSessions = Math.max(backendStats?.totalSessions ?? 0, activeSessions);
  return {
    totalMs,
    totalSessions,
    activeInstances: Math.max(backendStats?.activeInstances ?? 0, instances.length),
    playedInstances: Math.max(backendStats?.playedInstances ?? 0, playedInstances),
    archivedMs,
  };
}

export const INSTANCE_ICONS = [
  { label: "Grass block", glyph: "⛰", texture: "/assets/minecraft/grass_block.png" },
  { label: "Pickaxe", glyph: "⛏", texture: "/assets/minecraft/diamond_pickaxe.png" },
  { label: "Sword", glyph: "⚔", texture: "/assets/minecraft/diamond_sword.png" },
  { label: "Compass", glyph: "✦", texture: "/assets/minecraft/compass.png" },
  { label: "Apple", glyph: "●", texture: "/assets/minecraft/golden_apple.png" },
  { label: "Ender pearl", glyph: "◈", texture: "/assets/minecraft/ender_pearl.png" },
  { label: "Diamond", glyph: "◆", texture: "/assets/minecraft/diamond.png" },
  { label: "Creeper", glyph: "▚", texture: "/assets/minecraft/creeper_face.png" },
] as const;

export function iconLabel(icon: number): string {
  return INSTANCE_ICONS[Math.abs(icon) % INSTANCE_ICONS.length].label;
}

export function iconGlyph(icon: number): string {
  return INSTANCE_ICONS[Math.abs(icon) % INSTANCE_ICONS.length].glyph;
}

export function iconTexture(icon: number): string {
  return INSTANCE_ICONS[Math.abs(icon) % INSTANCE_ICONS.length].texture;
}

import releases from "../../fabric-mod/versions/releases.json";
import { fitsJavaForVersion } from "./java";

/** The releases that have a Maple build. The launcher's Rust side and the mod's builds read the same list. */
const MAPLE_RELEASES = new Map(releases.releases.map((r) => [r.minecraft, r]));

/** Fabric is there to run Maple, so it is offered for every release that has a Maple build. */
export function supportsFabric(version: string): boolean {
  return MAPLE_RELEASES.has(version);
}

/** Why Fabric can't be chosen for a release. */
export const NO_MAPLE_BUILD = "Maple has no build for this Minecraft version yet";

/**
 * OptiFine starts classic Minecraft through LaunchWrapper 1.12 (1.8 to 1.12).
 */
export function supportsOptifine(version: string): boolean {
  const parts = version.split(".");
  const minor = Number(parts[1] ?? NaN);
  return parts[0] === "1" && Number.isFinite(minor) && minor >= 8 && minor <= 12;
}

/** Which Java a Minecraft version needs, used where no install marker exists yet. Maple's mod can need a newer one than plain Minecraft. */
export function requiredJava(version: string, loader?: string): number {
  const maple = loader === "fabric" ? MAPLE_RELEASES.get(version) : undefined;
  if (maple) return maple.java;
  const [first, minor = 0, patch = 0] = version.split(".").map(Number);
  if (first !== 1) return 25;
  if (minor >= 21 || (minor === 20 && patch >= 5)) return 21;
  if (minor >= 17) return 17;
  return 8;
}

/** Instances whose Java is missing or incompatible with their Minecraft version. */
export function javaProblem(instance: InstanceView, detected: { path: string; major: number | null }[]): string | null {
  const needed = instance.javaMajor ?? requiredJava(instance.minecraft, instance.loader);
  const chosen = instance.javaPath ? detected.find((d) => d.path === instance.javaPath) : null;
  if (instance.javaPath && !chosen) return "The Java saved for this instance is no longer there.";
  if (chosen?.major != null && !fitsJavaForVersion(chosen.major, needed)) {
    return needed <= 8
      ? `Minecraft ${instance.minecraft} needs Java 8 (Java ${chosen.major} cannot run classic LaunchWrapper).`
      : `This instance needs Java ${needed}, but Java ${chosen.major} is selected.`;
  }
  return null;
}
