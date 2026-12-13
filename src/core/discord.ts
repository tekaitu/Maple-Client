import type { DiscordPresence, ServerIdentity } from "../api/types";
import type { PageId } from "../components/Navigation";
import {
  MAPLE_MULTIPLAYER_ASSET,
  normalizeServerTarget,
  sanitizeServerIconUrl,
} from "./serverRecognition";

const KEY = "maple.discordPresence";
const LEGACY_KEY = "cirrus.discordPresence";

export const MAPLE_LOGO_ASSET = "https://mapleclient.net/apple-touch-icon.png";
export const MAPLE_APP_NAME = "Maple Client";
export { MAPLE_MULTIPLAYER_ASSET };

/** Normalizes a server address (strips whitespace, trailing dot, and default `:25565`). */
export function normalizeServerAddress(
  raw: string | null | undefined,
): { host: string; displayIp: string } | null {
  const target = normalizeServerTarget(raw);
  return target ? { host: target.host, displayIp: target.displayIp } : null;
}

/** Discord Presence is on unless the person switched it off. */
export function readDiscordEnabled(): boolean {
  try {
    const val = window.localStorage.getItem(KEY);
    if (val !== null) return val !== "off";
    const legacy = window.localStorage.getItem(LEGACY_KEY);
    if (legacy !== null) {
      window.localStorage.setItem(KEY, legacy);
      window.localStorage.removeItem(LEGACY_KEY);
      return legacy !== "off";
    }
    return true;
  } catch {
    return true;
  }
}

export function writeDiscordEnabled(on: boolean): void {
  try {
    window.localStorage.setItem(KEY, on ? "on" : "off");
    window.localStorage.removeItem(LEGACY_KEY);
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
  social: "Chatting with friends",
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
  /** Dynamically resolved server identity for `serverAddress` (optional). */
  serverIdentity?: ServerIdentity | null;
  /** Unix seconds: when the game started (if running) or when the launcher opened. */
  startedAt: number;
}

/** Pure: what to show on Discord for the current state of the launcher. */
export function presenceFor(i: PresenceInput): DiscordPresence {
  const ign = i.playerName?.trim() || null;
  if (i.running) {
    const serverTarget = normalizeServerTarget(i.serverAddress);
    if (serverTarget) {
      const identityTarget = normalizeServerTarget(i.serverIdentity?.address);
      const matchesIdentity =
        Boolean(i.serverIdentity?.recognized) &&
        identityTarget?.lookupKey === serverTarget.lookupKey;

      if (matchesIdentity && i.serverIdentity) {
        const serverName = i.serverIdentity.serverName?.trim() || "Minecraft Server";
        const safeIcon = i.serverIdentity.hasUsableIcon
          ? sanitizeServerIconUrl(i.serverIdentity.iconUrl)
          : null;
        return {
          details: `Playing on ${serverName}`,
          state: `Server: ${serverTarget.displayIp}`,
          startedAt: i.startedAt,
          largeImage: safeIcon ?? MAPLE_MULTIPLAYER_ASSET,
          largeText: serverName,
          smallImage: MAPLE_LOGO_ASSET,
          smallText: MAPLE_APP_NAME,
          serverAddress: serverTarget.displayIp,
          inGame: true,
        };
      }

      return {
        details: "Playing Multiplayer",
        state: `Server: ${serverTarget.displayIp}`,
        startedAt: i.startedAt,
        largeImage: MAPLE_MULTIPLAYER_ASSET,
        largeText: "Minecraft Multiplayer",
        smallImage: MAPLE_LOGO_ASSET,
        smallText: MAPLE_APP_NAME,
        serverAddress: serverTarget.displayIp,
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
