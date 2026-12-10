import type { DiscordPresence } from "../api/types";
import type { PageId } from "../components/Navigation";

const KEY = "cirrus.discordPresence";

export const MAPLE_LOGO_ASSET = "https://mapleclient.net/apple-touch-icon.png";
export const MAPLE_APP_NAME = "Maple Client";

export interface KnownServerEntry {
  name: string;
  canonicalHost: string;
  domains: readonly string[];
}

export interface WellKnownServerMatch {
  name: string;
  canonicalHost: string;
  displayIp: string;
  logoUrl: string;
}

export const WELL_KNOWN_SERVERS: readonly KnownServerEntry[] = [
  { name: "Hypixel", canonicalHost: "mc.hypixel.net", domains: ["hypixel.net"] },
  { name: "2b2t", canonicalHost: "2b2t.org", domains: ["2b2t.org"] },
  { name: "Minemen Club", canonicalHost: "minemen.club", domains: ["minemen.club"] },
  { name: "PvP Legacy", canonicalHost: "pvplegacy.net", domains: ["pvplegacy.net"] },
  { name: "Hoplite", canonicalHost: "hoplite.gg", domains: ["hoplite.gg"] },
  { name: "DonutSMP", canonicalHost: "donutsmp.net", domains: ["donutsmp.net"] },
  { name: "Wynncraft", canonicalHost: "play.wynncraft.com", domains: ["wynncraft.com", "wynncraft.net"] },
  { name: "CubeCraft", canonicalHost: "play.cubecraft.net", domains: ["cubecraft.net", "cubecraftgames.net"] },
  { name: "MCC Island", canonicalHost: "play.mccisland.net", domains: ["mccisland.net"] },
  { name: "MCPvP Club", canonicalHost: "mcpvp.club", domains: ["mcpvp.club"] },
  { name: "PikaNetwork", canonicalHost: "pika.host", domains: ["pika.host", "pikanetwork.net", "pika-network.net"] },
  { name: "JartexNetwork", canonicalHost: "jartexnetwork.com", domains: ["jartexnetwork.com", "jartex.fun"] },
  { name: "GommeHD", canonicalHost: "gommehd.net", domains: ["gommehd.net"] },
  { name: "ManaCube", canonicalHost: "manacube.com", domains: ["manacube.com"] },
  { name: "Complex Gaming", canonicalHost: "hub.mc-complex.com", domains: ["mc-complex.com"] },
  { name: "BedwarsPractice", canonicalHost: "bedwarspractice.club", domains: ["bedwarspractice.club"] },
  { name: "Origin Realms", canonicalHost: "originrealms.com", domains: ["originrealms.com"] },
  { name: "Mineberry", canonicalHost: "mc.mineberry.org", domains: ["mineberry.org"] },
  { name: "Purple Prison", canonicalHost: "purpleprison.org", domains: ["purpleprison.org", "purpleprison.net"] },
  { name: "Universocraft", canonicalHost: "play.universocraft.com", domains: ["universocraft.com"] },
  { name: "Lunar Network", canonicalHost: "lunar.gg", domains: ["lunar.gg"] },
  { name: "TubNet", canonicalHost: "tubnet.gg", domains: ["tubnet.gg"] },
  { name: "Stray", canonicalHost: "stray.gg", domains: ["stray.gg"] },
  { name: "The Hive", canonicalHost: "play.hivemc.com", domains: ["hivemc.com", "hivebedrock.network"] },
  { name: "BlocksMC", canonicalHost: "blocksmc.com", domains: ["blocksmc.com", "blockmc.com"] },
  { name: "Minehut", canonicalHost: "mc.minehut.com", domains: ["minehut.com", "minehut.gg"] },
];

/** Normalizes a server address (strips whitespace, trailing dot, and default `:25565`). */
export function normalizeServerAddress(raw: string | null | undefined): { host: string; displayIp: string } | null {
  if (!raw) return null;
  const trimmed = raw.trim();
  if (!trimmed || trimmed.length > 255) return null;
  const colon = trimmed.lastIndexOf(":");
  let rawHost = trimmed;
  let port: number | null = null;
  if (colon !== -1) {
    if (trimmed.indexOf(":") !== colon) return null;
    rawHost = trimmed.slice(0, colon);
    const parsed = Number(trimmed.slice(colon + 1));
    if (!Number.isInteger(parsed) || parsed < 1 || parsed > 65535) return null;
    port = parsed;
  }
  const host = rawHost.replace(/\.+$/, "").toLowerCase();
  if (!host || !/^[a-z0-9._-]+$/.test(host)) return null;
  const displayIp = port !== null && port !== 25565 ? `${host}:${port}` : host;
  return { host, displayIp };
}

function hostMatchesDomain(host: string, domain: string): boolean {
  return host === domain || host.endsWith(`.${domain}`);
}

/** Resolves a server address against well-known Minecraft servers. */
export function matchWellKnownServer(raw: string | null | undefined): WellKnownServerMatch | null {
  const parsed = normalizeServerAddress(raw);
  if (!parsed) return null;
  for (const entry of WELL_KNOWN_SERVERS) {
    if (entry.domains.some((d) => hostMatchesDomain(parsed.host, d))) {
      return {
        name: entry.name,
        canonicalHost: entry.canonicalHost,
        displayIp: parsed.displayIp,
        logoUrl: `https://api.mcstatus.io/v2/icon/${entry.canonicalHost}`,
      };
    }
  }
  return null;
}

/** Discord Presence is on unless the person switched it off. */
export function readDiscordEnabled(): boolean {
  try {
    return window.localStorage.getItem(KEY) !== "off";
  } catch {
    return true;
  }
}

export function writeDiscordEnabled(on: boolean): void {
  try {
    window.localStorage.setItem(KEY, on ? "on" : "off");
  } catch {
    /* it just resets to "on" next time */
  }
}

const PAGE_LINES: Record<PageId, string> = {
  home: "On the home screen",
  versions: "Choosing a version to play",
  library: "In the library",
  browse: "Browsing mods",
  mods: "Managing mods",
  modpacks: "Managing modpacks",
  skins: "Choosing a skin",
  servers: "Looking at servers",
  accounts: "Managing accounts",
  settings: "Tuning settings",
  about: "Reading about Maple Client",
  diagnostics: "Checking diagnostics",
};

/** Normalizes a Minecraft UUID to 32 lowercase hex digits, or null when invalid. */
export function cleanPlayerUuid(uuid: string | null | undefined): string | null {
  if (!uuid) return null;
  const hex = uuid.trim().replace(/-/g, "").toLowerCase();
  return /^[0-9a-f]{32}$/.test(hex) ? hex : null;
}

/**
 * Builds a public HTTPS URL for the player's rendered Minecraft head/helm avatar.
 * Never embeds auth tokens or credentials; uses only public UUID + optional short texture hash.
 */
export function skinAvatarUrl(uuid: string | null | undefined, skinHash?: string | null): string | null {
  const clean = cleanPlayerUuid(uuid);
  if (!clean) return null;
  const hash = skinHash?.trim();
  if (hash && /^[a-zA-Z0-9]+$/.test(hash)) {
    return `https://crafthead.net/helm/${clean}/256.png?v=${hash.slice(0, 12)}`;
  }
  return `https://crafthead.net/helm/${clean}/256.png`;
}

export function formatLoaderName(loader: string): string {
  const trimmed = loader.trim();
  if (!trimmed) return "Vanilla";
  return trimmed.toLowerCase() === "vanilla"
    ? "Vanilla"
    : trimmed.charAt(0).toUpperCase() + trimmed.slice(1);
}

export function defaultInstanceName(version: string, loader: string): string {
  return `Minecraft ${version} (${formatLoaderName(loader)})`;
}

export interface PresenceInput {
  page: PageId;
  running: boolean;
  version: string;
  loader: string;
  /** Actual running instance/profile name (supports custom instance names). */
  instanceName?: string | null;
  /** Active player's Minecraft IGN. */
  playerName?: string | null;
  /** Authenticated Microsoft Minecraft UUID (null when offline or signed out). */
  playerUuid?: string | null;
  /** Optional public Mojang skin texture hash so skin changes invalidate Discord's cache. */
  skinHash?: string | null;
  /** Active multiplayer server IP/host when connected (optional). */
  serverAddress?: string | null;
  /** Unix seconds: when the game started (if running) or when the launcher opened. */
  startedAt: number;
}

/** Pure: what to show on Discord for the current state of the launcher. */
export function presenceFor(i: PresenceInput): DiscordPresence {
  const ign = i.playerName?.trim() || null;
  if (i.running) {
    const knownServer = matchWellKnownServer(i.serverAddress);
    if (knownServer) {
      return {
        details: ign ? `Playing as ${ign}` : `Playing Minecraft ${i.version}`,
        state: `Server: ${knownServer.displayIp}`,
        startedAt: i.startedAt,
        largeImage: knownServer.logoUrl,
        largeText: knownServer.name,
        smallImage: MAPLE_LOGO_ASSET,
        smallText: MAPLE_APP_NAME,
        serverAddress: knownServer.displayIp,
        inGame: true,
      };
    }

    const instance = i.instanceName?.trim() || defaultInstanceName(i.version, i.loader);
    const avatar = skinAvatarUrl(i.playerUuid, i.skinHash);
    return {
      details: ign ? `Playing as ${ign}` : `Playing Minecraft ${i.version}`,
      state: `Instance: ${instance}`,
      startedAt: i.startedAt,
      largeImage: MAPLE_LOGO_ASSET,
      largeText: MAPLE_APP_NAME,
      ...(avatar ? { smallImage: avatar, smallText: ign ?? MAPLE_APP_NAME } : {}),
      inGame: true,
    };
  }
  return {
    details: PAGE_LINES[i.page],
    state: "Maple Client launcher",
    startedAt: i.startedAt,
    largeImage: MAPLE_LOGO_ASSET,
    largeText: MAPLE_APP_NAME,
    inGame: false,
  };
}

/** Stable comparison key used to skip identical Discord RPC updates. */
export function presenceKey(p: DiscordPresence): string {
  return JSON.stringify([
    p.details,
    p.state ?? null,
    p.startedAt ?? null,
    p.largeImage ?? null,
    p.largeText ?? null,
    p.smallImage ?? null,
    p.smallText ?? null,
    p.serverAddress ?? null,
    Boolean(p.inGame),
  ]);
}
