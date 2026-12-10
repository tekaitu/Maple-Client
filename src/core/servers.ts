/**
 * The partnered servers the launcher lists.
 *
 * Cleared intentionally until Maple's backend/dashboard partner listing feed
 * is linked. Every entry will come from that backend configuration rather than
 * hardcoded servers.
 *
 * Live numbers — online state, player counts, version, MOTD, icon — are never
 * stored here. They come from `server_status`, the game's own ping, at runtime.
 */
export interface PartnerServer {
  id: string;
  name: string;
  /** The published Minecraft hostname, never a resolved numeric address. */
  address: string;
  description: string;
  /** Official artwork for the wide card; null when the listing has none. */
  banner: string | null;
  /** Official server icon, used beside the name. */
  icon: string | null;
  /** The Minecraft version the server recommends, as published. */
  version: string | null;
  software: string | null;
  region: string | null;
  language: string | null;
  tags: string[];
  featured: boolean;
  visible: boolean;
  displayOrder: number;
  /** Where the details above were published, so they can be checked. */
  source: string;
}

export const PARTNER_SERVERS: PartnerServer[] = [];

/** The servers the launcher may show, in the order the configuration asks for. */
export function visibleServers(list: PartnerServer[] = PARTNER_SERVERS): PartnerServer[] {
  return list
    .filter((server) => server.visible)
    .slice()
    .sort((a, b) => a.displayOrder - b.displayOrder);
}

/** Every tag that at least one shown server actually carries; nothing is invented. */
export function serverTags(list: PartnerServer[]): string[] {
  const seen: string[] = [];
  for (const server of list) {
    for (const tag of server.tags) {
      if (!seen.some((t) => t.toLowerCase() === tag.toLowerCase())) seen.push(tag);
    }
  }
  return seen;
}

/** Search matches the name, the address and the server's own tags. */
export function matchesServer(server: PartnerServer, query: string, tag: string | null): boolean {
  if (tag && !server.tags.some((t) => t.toLowerCase() === tag.toLowerCase())) return false;
  const q = query.trim().toLowerCase();
  if (!q) return true;
  return [server.name, server.address, server.description, ...server.tags]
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
  icon?: string | null;
}

export const RECENT_SERVERS_STORAGE_KEY = "maple.recentServers.v1";
const RECENT_SERVERS_EVENT = "maple:recent-servers";
const MAX_RECENT_SERVERS = 12;
const MAX_CACHED_ICON_CHARS = 180_000;

/** Strips legacy Minecraft `§` formatting codes and collapses whitespace for clean MOTD display. */
export function cleanServerMotd(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const cleaned = raw
    .replace(/\u00a7[0-9a-fk-or]/gi, "")
    .replace(/[\r\n]+/g, " ")
    .replace(/\s+/g, " ")
    .trim();
  return cleaned || null;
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
        icon: typeof item.icon === "string" ? sanitizeCachedServerIcon(item.icon) : null,
      });
    }
    return list.sort((a, b) => (b.lastLeftAt ?? b.lastJoinedAt) - (a.lastLeftAt ?? a.lastJoinedAt));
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
    const nextIcon = sanitizeCachedServerIcon(meta.icon) ?? entry.icon ?? null;
    if (nextName === (entry.serverName ?? null) && nextMotd === (entry.motd ?? null) && nextIcon === (entry.icon ?? null)) {
      return entry;
    }
    changed = true;
    return {
      ...entry,
      serverName: nextName,
      motd: nextMotd,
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
