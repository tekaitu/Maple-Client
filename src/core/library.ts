import { cachedPicture } from "./pictures";
import type { InstalledMod, LibraryEntry, ModHit, ModInstallReport, ModSide } from "../api/types";
import { MOD_CATEGORIES, installedFor } from "./mods";
import { BrowsingCache } from "./packs";

/** Search pages and project details, kept for five minutes so going back costs no request. */
export const libraryCache = new BrowsingCache<unknown>(5 * 60 * 1000, 60);

/** Stands beside the categories in a search: only mods that also work when the server lacks them. */
export const ANY_SERVER = "any-server";

/** The categories most people look for first; the rest open with "More". */
export const FIRST_CATEGORIES = 6;

export function categoryLabel(id: string): string {
  return MOD_CATEGORIES.find((c) => c.id === id)?.label ?? id;
}

/** What the search command takes: the chosen filters in one stable order, or nothing. */
export function filterArgument(categories: readonly string[], anyServer: boolean): string | undefined {
  const list = [...categories].sort();
  if (anyServer) list.push(ANY_SERVER);
  return list.length > 0 ? list.join(",") : undefined;
}

export function librarySearchKey(kind: string, version: string, filter: string | undefined, sort: string, page: number, query: string): string {
  return ["search", kind, version, filter ?? "", sort, page, query.trim().toLowerCase()].join("|");
}

/**
 * Picture addresses go through here, so that the launcher's picture cache keeps them.
 * `size` is the width in pixels a small copy would need on a sharp screen.
 */
export function libraryPicture(url: string, size?: number): string {
  return cachedPicture(url, size);
}

export interface InstalledMatch {
  mod: InstalledMod;
  entry: LibraryEntry | null;
}

/**
 * The installed file that belongs to a project. The mod site recognises files by their checksum;
 * names only decide about files it does not know.
 */
export function matchInstalled(
  hit: Pick<ModHit, "id" | "title" | "pageUrl">,
  installed: InstalledMod[],
  entries: ReadonlyMap<string, LibraryEntry>,
): InstalledMatch | null {
  const same = installed.filter((mod) => entries.get(mod.fileName)?.projectId === hit.id);
  const known = same.find((mod) => mod.enabled !== false) ?? same[0];
  if (known) return { mod: known, entry: entries.get(known.fileName) ?? null };
  const guess = installedFor(hit, installed.filter((mod) => !entries.get(mod.fileName)?.projectId));
  return guess ? { mod: guess, entry: entries.get(guess.fileName) ?? null } : null;
}

const STEPS: ReadonlyArray<[number, string]> = [
  [60, "minute"],
  [60 * 24, "hour"],
  [60 * 24 * 30, "day"],
  [60 * 24 * 365, "month"],
];

/** "3 days ago". Empty when the date is missing or unreadable. */
export function timeAgo(iso: string | null | undefined, now = Date.now()): string {
  const at = iso ? Date.parse(iso) : NaN;
  if (Number.isNaN(at)) return "";
  const minutes = Math.max(0, Math.round((now - at) / 60_000));
  if (minutes < 1) return "just now";
  let size = 1;
  for (const [until, word] of STEPS) {
    if (minutes < until) return plural(Math.max(1, Math.floor(minutes / size)), word);
    size = word === "minute" ? 60 : word === "hour" ? 60 * 24 : word === "day" ? 60 * 24 * 30 : size;
  }
  return plural(Math.max(1, Math.floor(minutes / (60 * 24 * 365))), "year");
}

/** "Iris", "Iris and Lithium", "Iris, Lithium and Zoomify". */
export function nameList(names: readonly string[]): string {
  return names.length < 2 ? (names[0] ?? "") : `${names.slice(0, -1).join(", ")} and ${names[names.length - 1]}`;
}

function plural(n: number, word: string): string {
  return `${n} ${word}${n === 1 ? "" : "s"} ago`;
}

/** Where a mod has to be installed, in words a player understands. Null when the site does not say. */
export function sideText(client: ModSide | null | undefined, server: ModSide | null | undefined): string | null {
  if (!client || !server) return null;
  if (client === "unsupported") return "Only does something on a server";
  if (server === "required") return client === "required" ? "The server needs it too" : "Works on servers, optional for you";
  if (server === "optional") return "Works on every server, does more when the server has it";
  return "Works on every server";
}

/** One sentence about what an install did beyond the mod itself. */
export function installSummary(title: string, report: ModInstallReport): string {
  const more = report.installed.length - 1;
  const parts: string[] = [];
  if (report.installed.length === 0) parts.push(report.enabled?.length ? `${title} is switched on again.` : `${title} was already installed.`);
  else if (more > 0) parts.push(`${title} is installed, with ${more} other ${more === 1 ? "mod" : "mods"} it needs.`);
  else parts.push(`${title} is installed.`);
  const on = report.enabled?.length ?? 0;
  if (on > 0 && report.installed.length > 0) parts.push(`${on === 1 ? "One mod it needs was" : `${on} mods it needs were`} switched on.`);
  return [...parts, ...(report.warnings ?? [])].join(" ");
}

/* ------------------------------------------------------- project pages */

export type MarkdownBlock =
  | { kind: "heading"; level: number; text: string }
  | { kind: "text"; text: string }
  | { kind: "quote"; text: string }
  | { kind: "list"; ordered: boolean; items: string[] }
  | { kind: "code"; text: string };

const ENTITIES: Record<string, string> = { amp: "&", lt: "<", gt: ">", quot: '"', "#39": "'", nbsp: " " };
const MAX_BLOCKS = 160;

/**
 * The readable part of a project page. Pictures, badges, tables and HTML are left out on purpose:
 * the text comes from strangers, so nothing of it ever reaches the page as markup.
 */
export function parseMarkdown(source: string): MarkdownBlock[] {
  const text = source
    .replace(/\r\n?/g, "\n")
    .replace(/<!--[\s\S]*?-->/g, "")
    .replace(/<(script|style)\b[\s\S]*?<\/\1>/gi, "")
    .replace(/<h([1-6])\b[^>]*>([\s\S]*?)<\/h\1>/gi, (_m, n: string, inner: string) => `\n${"#".repeat(Number(n))} ${inner.replace(/\s+/g, " ")}\n`)
    .replace(/<li\b[^>]*>/gi, "\n- ")
    .replace(/<(br|p|div|tr|ul|ol|center|details|summary)\b[^>]*>|<\/(p|div|tr|ul|ol|center|details|summary)>/gi, "\n");
  const blocks: MarkdownBlock[] = [];
  let paragraph: string[] = [];
  let code: string[] | null = null;
  const flush = () => {
    const joined = clean(paragraph.join(" "));
    paragraph = [];
    if (joined) blocks.push({ kind: "text", text: joined });
  };
  for (const raw of text.split("\n")) {
    if (blocks.length >= MAX_BLOCKS) break;
    if (/^\s*(```|~~~)/.test(raw)) {
      if (code) {
        if (code.length > 0) blocks.push({ kind: "code", text: code.join("\n") });
        code = null;
      } else {
        flush();
        code = [];
      }
      continue;
    }
    if (code) {
      code.push(raw);
      continue;
    }
    const line = raw.trim();
    const heading = /^(#{1,6})\s+(.+?)\s*#*$/.exec(line);
    const item = /^(?:[-*+]|(\d+)[.)])\s+(.*)$/.exec(line);
    const quote = /^>\s?(.*)$/.exec(line);
    if (!line || /^([-*_=]\s*){3,}$/.test(line) || line.startsWith("|") || /^\[[^\]]+\]:\s/.test(line)) {
      flush();
    } else if (heading) {
      flush();
      const words = clean(heading[2]);
      if (words) blocks.push({ kind: "heading", level: heading[1].length, text: words });
    } else if (item) {
      flush();
      const words = clean(item[2]);
      const last = blocks[blocks.length - 1];
      const ordered = item[1] !== undefined;
      if (!words) continue;
      if (last?.kind === "list" && last.ordered === ordered) last.items.push(words);
      else blocks.push({ kind: "list", ordered, items: [words] });
    } else if (quote) {
      flush();
      const words = clean(quote[1]);
      if (words) blocks.push({ kind: "quote", text: words });
    } else {
      paragraph.push(line);
    }
  }
  if (code && code.length > 0) blocks.push({ kind: "code", text: code.join("\n") });
  flush();
  return blocks;
}

/** Leaves out pictures and tags, and keeps only the words of a link. */
function clean(text: string): string {
  return text
    .replace(/\[!\[[^\]]*\]\([^)]*\)\]\([^)]*\)/g, "")
    .replace(/!\[[^\]]*\](\([^)]*\)|\[[^\]]*\])/g, "")
    .replace(/\[([^\]]+)\](\([^)]*\)|\[[^\]]*\])/g, "$1")
    .replace(/<[^>]*>/g, "")
    .replace(/&(#39|[a-z]+);/gi, (all, name: string) => ENTITIES[name.toLowerCase()] ?? all)
    .replace(/\\([\\`*_{}[\]()#+.!-])/g, "$1")
    .replace(/\s+/g, " ")
    .trim();
}
