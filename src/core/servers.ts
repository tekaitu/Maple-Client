import type { PartnerServer as ApiPartnerServer } from "../api/types";

/**
 * The partnered servers the launcher lists.
 *
 * Cleared intentionally until Maple's backend/dashboard partner listing feed
 * (`GET /api/v1/client/servers/partners`) returns entries. Every entry comes from
 * that backend feed rather than hardcoded servers.
 *
 * Live numbers — online state, player counts, version, MOTD, icon — are never
 * stored here. They come from `server_status`, the game's own ping, at runtime.
 */
export interface PartnerServer {
  id: string;
  name: string;
  /** The published Minecraft hostname, never a resolved numeric address. */
  address: string;
  description: string | null;
  /** Official artwork for the wide card; null when the listing has none. */
  banner?: string | null;
  bannerUrl?: string | null;
  /** Official server icon, used beside the name. */
  icon?: string | null;
  logoUrl?: string | null;
  /** The Minecraft version the server recommends, as published. */
  version?: string | null;
  software?: string | null;
  region?: string | null;
  language?: string | null;
  tags: string[];
  websiteUrl?: string | null;
  discordUrl?: string | null;
  featured: boolean;
  partnerTag?: string | null;
  visible?: boolean;
  displayOrder?: number;
  /** Where the details above were published, so they can be checked. */
  source?: string;
}

export interface NormalizedPartnerServer {
  id: string;
  name: string;
  address: string;
  description: string | null;
  bannerUrl: string | null;
  logoUrl: string | null;
  tags: string[];
  websiteUrl: string | null;
  discordUrl: string | null;
  featured: boolean;
  partnerTag: string | null;
}

export const PARTNER_SERVERS: PartnerServer[] = [];

export function sanitizeHttpsUrl(raw: string | null | undefined): string | null {
  if (typeof raw !== "string") return null;
  const trimmed = raw.trim();
  if (!trimmed) return null;
  try {
    const parsed = new URL(trimmed);
    if (parsed.protocol !== "https:") return null;
    if (parsed.username || parsed.password) return null;
    return parsed.toString();
  } catch {
    return null;
  }
}

export function normalizePartnerServer(raw: PartnerServer | ApiPartnerServer): NormalizedPartnerServer {
  const rec = raw as PartnerServer;
  return {
    id: (raw.id ?? "").trim() || raw.address.trim().toLowerCase(),
    name: (raw.name ?? "").trim() || raw.address.trim(),
    address: (raw.address ?? "").trim(),
    description: typeof raw.description === "string" && raw.description.trim() ? raw.description.trim() : null,
    bannerUrl: sanitizeHttpsUrl(raw.bannerUrl ?? rec.banner ?? null),
    logoUrl: sanitizeHttpsUrl(raw.logoUrl ?? rec.icon ?? null),
    tags: Array.isArray(raw.tags)
      ? raw.tags.map((t) => (typeof t === "string" ? t.trim() : "")).filter(Boolean)
      : [],
    websiteUrl: sanitizeHttpsUrl(raw.websiteUrl ?? null),
    discordUrl: sanitizeHttpsUrl(raw.discordUrl ?? null),
    featured: Boolean(raw.featured),
    partnerTag: typeof raw.partnerTag === "string" && raw.partnerTag.trim() ? raw.partnerTag.trim() : null,
  };
}

/** The servers the launcher may show, in the order the configuration asks for. */
export function visibleServers(list: PartnerServer[] = PARTNER_SERVERS): PartnerServer[] {
  return list
    .filter((server) => server.visible !== false)
    .slice()
    .sort((a, b) => (a.displayOrder ?? 0) - (b.displayOrder ?? 0));
}

/** Every tag that at least one shown server actually carries; nothing is invented. */
export function serverTags(list: Array<PartnerServer | NormalizedPartnerServer>): string[] {
  const seen: string[] = [];
  for (const server of list) {
    for (const tag of server.tags) {
      if (!seen.some((t) => t.toLowerCase() === tag.toLowerCase())) seen.push(tag);
    }
  }
  return seen;
}

/** Search matches the name, the address and the server's own tags. */
export function matchesServer(
  server: PartnerServer | NormalizedPartnerServer,
  query: string,
  tag: string | null,
): boolean {
  if (tag && !server.tags.some((t) => t.toLowerCase() === tag.toLowerCase())) return false;
  const q = query.trim().toLowerCase();
  if (!q) return true;
  return [server.name, server.address, server.description ?? "", ...server.tags]
    .join(" ")
    .toLowerCase()
    .includes(q);
}

/** `1.20` and newer can open a server from the launcher (`--quickPlayMultiplayer`). */
export function canJoinDirectly(version: string): boolean {
  const [, minor] = version.split(".");
  const value = Number.parseInt(minor ?? "", 10);
  return version.startsWith("1.") && Number.isFinite(value) && value >= 20;
}

/** "1,234" — grouped the same way everywhere the launcher shows a count. */
export function formatCount(value: number): string {
  return value.toLocaleString("en-US");
}

export interface RecentServerEntry {
  address: string;
  lastJoinedAt: number;
  lastLeftAt: number | null;
  instanceId: string | null;
  instanceName: string | null;
  minecraft: string | null;
  serverName?: string | null;
  motd?: string | null;
  motdFormatted?: string | null;
  icon?: string | null;
}

export interface MotdSegment {
  text: string;
  color: string | null;
  bold: boolean;
  italic: boolean;
  underline: boolean;
  strikethrough: boolean;
}

export const RECENT_SERVERS_STORAGE_KEY = "maple.recentServers.v1";
const RECENT_SERVERS_EVENT = "maple:recent-servers";
export const MAX_RECENT_SERVERS = 2;
const MAX_CACHED_ICON_CHARS = 180_000;

const MC_COLORS: Record<string, string> = {
  "0": "#000000",
  "1": "#0000AA",
  "2": "#00AA00",
  "3": "#00AAAA",
  "4": "#AA0000",
  "5": "#AA00AA",
  "6": "#FFAA00",
  "7": "#AAAAAA",
  "8": "#555555",
  "9": "#5555FF",
  a: "#55FF55",
  b: "#55FFFF",
  c: "#FF5555",
  d: "#FF55FF",
  e: "#FFFF55",
  f: "#FFFFFF",
};

const FORMAT_CODE_RE = /(?:\u00a7[0-9a-fk-orx]|&#[0-9a-f]{6})/gi;

function buildPlainMap(raw: string): { plain: string; toOrig: number[] } {
  let plain = "";
  const toOrig: number[] = [];
  let i = 0;
  while (i < raw.length) {
    const ch = raw[i];
    if (ch === "\u00a7" && i + 1 < raw.length) {
      const code = raw[i + 1].toLowerCase();
      if (code === "x" && i + 13 < raw.length && /^(\u00a7[0-9a-f]){6}$/i.test(raw.slice(i + 2, i + 14))) {
        i += 14;
        continue;
      }
      if (/^[0-9a-fk-or]$/i.test(code)) {
        i += 2;
        continue;
      }
    }
    if (ch === "&" && raw[i + 1] === "#" && i + 7 < raw.length && /^[0-9a-f]{6}$/i.test(raw.slice(i + 2, i + 8))) {
      i += 8;
      continue;
    }
    plain += ch;
    toOrig.push(i);
    i += 1;
  }
  toOrig.push(raw.length);
  return { plain, toOrig };
}

/**
 * Strips Discord invite links, shorthand `.gg/...` codes, and Discord promo phrases
 * while preserving surrounding Minecraft `§` / `&#rrggbb` formatting codes.
 */
export function stripDiscordPromos(raw: string): string {
  const { plain, toOrig } = buildPlainMap(raw);
  const removeRanges: Array<[number, number]> = [];
  const patterns: RegExp[] = [
    /(?:https?:\/\/)?(?:www\.)?(?:discord(?:app)?\.com\/invite|discord\.gg|dsc\.gg|discord\.me|discord\.io|invite\.gg)\/[a-z0-9_-]+(?:\?[^\s|•\r\n]*)?/gi,
    /(?:^|(?<=[\s|•\-–—·\/(\[]))\.gg\/[a-z0-9_-]+/gi,
    /(?:join|visit|check\s+out|hop\s+in(?:to)?|find\s+us\s+on)\s+(?:our|the|us\s+(?:in|on))?\s*discord(?:\s+(?:server|community|invite))?(?:\s*[:\-–—!.]\s*(?:\S+)?)?/gi,
    /(?:our\s+)?discord(?:\s+(?:server|link|invite))?\s*[:\-–—]\s*\S*/gi,
    /(?:^|\s*[|•·—–]\s*)\bdiscord\b(?:\s+server)?(?=\s*(?:[|•·—–]|$|\r|\n))/gi,
  ];

  for (const re of patterns) {
    re.lastIndex = 0;
    let m: RegExpExecArray | null;
    while ((m = re.exec(plain)) !== null) {
      if (m[0].length === 0) break;
      const startOrig = toOrig[m.index] ?? raw.length;
      const endOrig = toOrig[m.index + m[0].length] ?? raw.length;
      removeRanges.push([startOrig, endOrig]);
    }
  }

  let result = raw;
  if (removeRanges.length > 0) {
    removeRanges.sort((a, b) => a[0] - b[0]);
    const merged: Array<[number, number]> = [];
    for (const r of removeRanges) {
      const prev = merged[merged.length - 1];
      if (!prev || r[0] > prev[1]) merged.push([...r]);
      else prev[1] = Math.max(prev[1], r[1]);
    }
    let out = "";
    let cursor = 0;
    for (const [s, e] of merged) {
      if (s > cursor) out += raw.slice(cursor, s);
      cursor = Math.max(cursor, e);
    }
    out += raw.slice(cursor);
    result = out;
  }

  // Clean up orphaned separators left behind when a promo segment was removed.
  return result
    .replace(/[\r\n]+/g, " ")
    .replace(/(?:\s*(?:\u00a7[0-9a-fk-or])*)*[|•·]+(?:\s*(?:\u00a7[0-9a-fk-or])*)*[|•·]+/gi, " | ")
    .replace(/^\s*(?:(?:\u00a7[0-9a-fk-or]|&#[0-9a-f]{6})*\s*)*[|•·\-–—]+\s*/i, "")
    .replace(
      /(?:(?:\s*(?:\u00a7[0-9a-fk-or]|&#[0-9a-f]{6}))*\s*[|•·\-–—]+(?:\s*(?:\u00a7[0-9a-fk-or]|&#[0-9a-f]{6}))*\s*)+$/i,
      "",
    )
    .replace(/(?:\s*(?:\u00a7[0-9a-fk-or]|&#[0-9a-f]{6}))+\s*$/i, "")
    .replace(/\s+/g, " ")
    .trim();
}

/** Strips formatting codes and Discord ads, returning clean plain MOTD text. */
export function cleanServerMotd(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const withoutDiscord = stripDiscordPromos(raw);
  const cleaned = withoutDiscord
    .replace(/\u00a7x(?:\u00a7[0-9a-f]){6}/gi, "")
    .replace(FORMAT_CODE_RE, "")
    .replace(/[\r\n]+/g, " ")
    .replace(/\s+/g, " ")
    .trim();
  return cleaned || null;
}

/** Keeps Minecraft `§`/`&#rrggbb` formatting codes intact while removing Discord promos. */
export function preserveColoredServerMotd(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const cleaned = stripDiscordPromos(raw);
  return cleanServerMotd(cleaned) ? cleaned : null;
}

/** Parses Minecraft `§0`–`§f`, `§x§R...`, `&#RRGGBB`, and `§l/o/n/m/r` codes into styled segments. */
export function parseMinecraftMotd(raw: string | null | undefined): MotdSegment[] {
  const sanitized = preserveColoredServerMotd(raw);
  if (!sanitized) return [];

  const segments: MotdSegment[] = [];
  let color: string | null = null;
  let bold = false;
  let italic = false;
  let underline = false;
  let strikethrough = false;
  let buf = "";

  const flush = () => {
    if (!buf) return;
    const prev = segments[segments.length - 1];
    if (
      prev &&
      prev.color === color &&
      prev.bold === bold &&
      prev.italic === italic &&
      prev.underline === underline &&
      prev.strikethrough === strikethrough
    ) {
      prev.text += buf;
    } else {
      segments.push({ text: buf, color, bold, italic, underline, strikethrough });
    }
    buf = "";
  };

  let i = 0;
  while (i < sanitized.length) {
    const ch = sanitized[i];
    if (ch === "\u00a7" && i + 1 < sanitized.length) {
      const code = sanitized[i + 1].toLowerCase();
      if (code === "x" && i + 13 < sanitized.length) {
        const hexChunk = sanitized.slice(i + 2, i + 14);
        if (/^(\u00a7[0-9a-f]){6}$/i.test(hexChunk)) {
          flush();
          color = `#${hexChunk.replace(/\u00a7/g, "").toUpperCase()}`;
          bold = false;
          italic = false;
          underline = false;
          strikethrough = false;
          i += 14;
          continue;
        }
      }
      if (MC_COLORS[code]) {
        flush();
        color = MC_COLORS[code];
        bold = false;
        italic = false;
        underline = false;
        strikethrough = false;
        i += 2;
        continue;
      }
      if (code === "l") {
        flush();
        bold = true;
        i += 2;
        continue;
      }
      if (code === "o") {
        flush();
        italic = true;
        i += 2;
        continue;
      }
      if (code === "n") {
        flush();
        underline = true;
        i += 2;
        continue;
      }
      if (code === "m") {
        flush();
        strikethrough = true;
        i += 2;
        continue;
      }
      if (code === "k") {
        i += 2;
        continue;
      }
      if (code === "r") {
        flush();
        color = null;
        bold = false;
        italic = false;
        underline = false;
        strikethrough = false;
        i += 2;
        continue;
      }
    }
    if (ch === "&" && sanitized[i + 1] === "#" && i + 7 < sanitized.length) {
      const hex = sanitized.slice(i + 2, i + 8);
      if (/^[0-9a-f]{6}$/i.test(hex)) {
        flush();
        color = `#${hex.toUpperCase()}`;
        bold = false;
        italic = false;
        underline = false;
        strikethrough = false;
        i += 8;
        continue;
      }
    }
    buf += ch;
    i += 1;
  }
  flush();
  return segments;
}

function sanitizeCachedServerIcon(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const trimmed = raw.trim();
  if (!trimmed || trimmed.length > MAX_CACHED_ICON_CHARS) return null;
  if (trimmed.startsWith("data:image/") || trimmed.startsWith("https://")) {
    return trimmed;
  }
  return null;
}

export function normalizeServerAddress(raw: string | null | undefined): string | null {
  const cleaned = (raw ?? "")
    .trim()
    .replace(/^minecraft:\/\//i, "")
    .replace(/\/+$/, "");
  if (!cleaned || /\s/.test(cleaned) || cleaned.length > 253) return null;
  // Strip default Java port :25565 for canonical deduplication
  return cleaned.replace(/:25565$/i, "").toLowerCase();
}

function displayServerAddress(raw: string): string {
  return raw
    .trim()
    .replace(/^minecraft:\/\//i, "")
    .replace(/\/+$/, "")
    .replace(/:25565$/i, "");
}

function defaultStorage(): Pick<Storage, "getItem" | "setItem"> | null {
  try {
    return typeof window !== "undefined" && window.localStorage ? window.localStorage : null;
  } catch {
    return null;
  }
}

export function readRecentServers(
  storage: Pick<Storage, "getItem"> | null = defaultStorage(),
): RecentServerEntry[] {
  if (!storage) return [];
  try {
    const raw = storage.getItem(RECENT_SERVERS_STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    const list: RecentServerEntry[] = [];
    const seen = new Set<string>();
    for (const item of parsed) {
      if (!item || typeof item !== "object") continue;
      const normalized = normalizeServerAddress(typeof item.address === "string" ? item.address : "");
      if (!normalized || seen.has(normalized)) continue;
      seen.add(normalized);
      list.push({
        address: displayServerAddress(item.address),
        lastJoinedAt: Number.isFinite(item.lastJoinedAt) ? Number(item.lastJoinedAt) : 0,
        lastLeftAt: Number.isFinite(item.lastLeftAt) ? Number(item.lastLeftAt) : null,
        instanceId: typeof item.instanceId === "string" && item.instanceId ? item.instanceId : null,
        instanceName: typeof item.instanceName === "string" && item.instanceName ? item.instanceName : null,
        minecraft: typeof item.minecraft === "string" && item.minecraft ? item.minecraft : null,
        serverName: typeof item.serverName === "string" && item.serverName.trim() ? item.serverName.trim() : null,
        motd: typeof item.motd === "string" ? cleanServerMotd(item.motd) : null,
        motdFormatted: typeof item.motdFormatted === "string" ? preserveColoredServerMotd(item.motdFormatted) : null,
        icon: typeof item.icon === "string" ? sanitizeCachedServerIcon(item.icon) : null,
      });
    }
    return list
      .sort((a, b) => (b.lastLeftAt ?? b.lastJoinedAt) - (a.lastLeftAt ?? a.lastJoinedAt))
      .slice(0, MAX_RECENT_SERVERS);
  } catch {
    return [];
  }
}

function writeRecentServers(
  entries: RecentServerEntry[],
  storage: Pick<Storage, "setItem"> | null = defaultStorage(),
): void {
  if (!storage) return;
  try {
    storage.setItem(RECENT_SERVERS_STORAGE_KEY, JSON.stringify(entries.slice(0, MAX_RECENT_SERVERS)));
    if (typeof window !== "undefined") {
      window.dispatchEvent(new CustomEvent(RECENT_SERVERS_EVENT));
    }
  } catch {
    /* quota/storage unavailable */
  }
}

export function recordRecentServer(
  input: {
    address: string;
    instanceId?: string | null;
    instanceName?: string | null;
    minecraft?: string | null;
    serverName?: string | null;
    motd?: string | null;
    motdFormatted?: string | null;
    icon?: string | null;
    at?: number;
  },
  storage: Pick<Storage, "getItem" | "setItem"> | null = defaultStorage(),
): RecentServerEntry[] {
  const key = normalizeServerAddress(input.address);
  if (!key) return readRecentServers(storage);
  const now = input.at ?? Date.now();
  const current = readRecentServers(storage);
  const existing = current.find((e) => normalizeServerAddress(e.address) === key);
  const updated: RecentServerEntry = {
    address: displayServerAddress(input.address),
    lastJoinedAt: Math.max(now, existing?.lastJoinedAt ?? 0),
    lastLeftAt: existing?.lastLeftAt ?? null,
    instanceId: input.instanceId ?? existing?.instanceId ?? null,
    instanceName: input.instanceName ?? existing?.instanceName ?? null,
    minecraft: input.minecraft ?? existing?.minecraft ?? null,
    serverName: input.serverName?.trim() || existing?.serverName || null,
    motd: cleanServerMotd(input.motd) ?? existing?.motd ?? null,
    motdFormatted: preserveColoredServerMotd(input.motdFormatted) ?? existing?.motdFormatted ?? null,
    icon: sanitizeCachedServerIcon(input.icon) ?? existing?.icon ?? null,
  };
  const next = [updated, ...current.filter((e) => normalizeServerAddress(e.address) !== key)].slice(
    0,
    MAX_RECENT_SERVERS,
  );
  writeRecentServers(next, storage);
  return next;
}

/**
 * Stamps the server a player was last connected to when Minecraft closes (or transitions out),
 * keeping that server at the top of Latest servers.
 */
export function markRecentServerClosed(
  address: string,
  meta: {
    instanceId?: string | null;
    instanceName?: string | null;
    minecraft?: string | null;
    at?: number;
  } = {},
  storage: Pick<Storage, "getItem" | "setItem"> | null = defaultStorage(),
): RecentServerEntry[] {
  const key = normalizeServerAddress(address);
  if (!key) return readRecentServers(storage);
  const now = meta.at ?? Date.now();
  const current = readRecentServers(storage);
  const existing = current.find((e) => normalizeServerAddress(e.address) === key);
  const stamped: RecentServerEntry = {
    address: existing?.address ?? displayServerAddress(address),
    lastJoinedAt: existing?.lastJoinedAt ?? now,
    lastLeftAt: now,
    instanceId: meta.instanceId ?? existing?.instanceId ?? null,
    instanceName: meta.instanceName ?? existing?.instanceName ?? null,
    minecraft: meta.minecraft ?? existing?.minecraft ?? null,
    serverName: existing?.serverName ?? null,
    motd: existing?.motd ?? null,
    motdFormatted: existing?.motdFormatted ?? null,
    icon: existing?.icon ?? null,
  };
  const next = [stamped, ...current.filter((e) => normalizeServerAddress(e.address) !== key)].slice(
    0,
    MAX_RECENT_SERVERS,
  );
  writeRecentServers(next, storage);
  return next;
}

/** Updates cached display metadata (server name, MOTD, icon) for a saved recent server without reordering. */
export function updateRecentServerMetadata(
  address: string,
  meta: {
    serverName?: string | null;
    motd?: string | null;
    motdFormatted?: string | null;
    icon?: string | null;
  },
  storage: Pick<Storage, "getItem" | "setItem"> | null = defaultStorage(),
): RecentServerEntry[] {
  const key = normalizeServerAddress(address);
  if (!key) return readRecentServers(storage);
  const current = readRecentServers(storage);
  let changed = false;
  const next = current.map((entry) => {
    if (normalizeServerAddress(entry.address) !== key) return entry;
    const nextName = meta.serverName?.trim() || entry.serverName || null;
    const nextMotd = cleanServerMotd(meta.motd) ?? entry.motd ?? null;
    const nextFormatted = preserveColoredServerMotd(meta.motdFormatted) ?? entry.motdFormatted ?? null;
    const nextIcon = sanitizeCachedServerIcon(meta.icon) ?? entry.icon ?? null;
    if (
      nextName === (entry.serverName ?? null) &&
      nextMotd === (entry.motd ?? null) &&
      nextFormatted === (entry.motdFormatted ?? null) &&
      nextIcon === (entry.icon ?? null)
    ) {
      return entry;
    }
    changed = true;
    return {
      ...entry,
      serverName: nextName,
      motd: nextMotd,
      motdFormatted: nextFormatted,
      icon: nextIcon,
    };
  });
  if (changed) writeRecentServers(next, storage);
  return next;
}

export function removeRecentServer(
  address: string,
  storage: Pick<Storage, "getItem" | "setItem"> | null = defaultStorage(),
): RecentServerEntry[] {
  const key = normalizeServerAddress(address);
  if (!key) return readRecentServers(storage);
  const next = readRecentServers(storage).filter((e) => normalizeServerAddress(e.address) !== key);
  writeRecentServers(next, storage);
  return next;
}

export function clearRecentServers(
  storage: Pick<Storage, "setItem"> | null = defaultStorage(),
): RecentServerEntry[] {
  writeRecentServers([], storage);
  return [];
}

export function subscribeRecentServers(listener: () => void): () => void {
  if (typeof window === "undefined") return () => {};
  const onStorage = (e: StorageEvent) => {
    if (e.key === RECENT_SERVERS_STORAGE_KEY) listener();
  };
  window.addEventListener(RECENT_SERVERS_EVENT, listener);
  window.addEventListener("storage", onStorage);
  return () => {
    window.removeEventListener(RECENT_SERVERS_EVENT, listener);
    window.removeEventListener("storage", onStorage);
  };
}
