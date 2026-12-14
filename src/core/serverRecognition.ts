import type { ServerIdentity } from "../api/types";

export const DIRECTORY_URL = "https://servermappings.lunarclientcdn.com/servers.json";
export const MAPLE_MULTIPLAYER_ASSET = "https://api.mcstatus.io/v2/icon?format=png";

const DIRECTORY_TTL_MS = 6 * 60 * 60 * 1000;
const DIRECTORY_ERROR_COOLDOWN_MS = 60 * 1000;
const POSITIVE_CACHE_TTL_MS = 15 * 60 * 1000;
const NEGATIVE_CACHE_TTL_MS = 3 * 60 * 1000;
const REQUEST_TIMEOUT_MS = 4000;
const MAX_URL_CHARS = 256;

const SENSITIVE_QUERY_KEYS = new Set([
  "token",
  "access_token",
  "refresh_token",
  "mc_token",
  "secret",
  "auth",
  "code",
  "key",
  "password",
]);

/**
 * Multi-tenant hosting domains where subdomains belong to unrelated third-party servers.
 * Prevents wildcard matching such as `bob123.aternos.me` inheriting a directory host.
 */
const SHARED_HOST_SUFFIXES = new Set([
  "aternos.me",
  "exaroton.me",
  "falixsrv.me",
  "minefort.com",
  "minehut.gg",
  "playit.gg",
  "ngrok.io",
  "ngrok-free.app",
  "duckdns.org",
  "no-ip.com",
  "no-ip.org",
  "ddns.net",
  "mcserv.co",
  "apexmc.co",
  "shockbyte.com",
  "mcpro.co",
  "server.pro",
]);

export interface NormalizedServerTarget {
  host: string;
  port: number | null;
  displayIp: string;
  lookupKey: string;
  isIp: boolean;
}

export interface DirectoryImages {
  logo?: string;
  "logo-256"?: string;
  "logo-128"?: string;
}

export interface DirectoryServerEntry {
  id: string;
  name: string;
  primaryAddress?: string;
  addresses?: string[];
  inactive?: boolean;
  images?: DirectoryImages;
}

export interface ApiProbeResult {
  online: boolean;
  motd: string | null;
  motdFormatted?: string | null;
  version: string | null;
  playersOnline: number | null;
  playersMax: number | null;
  faviconDataUrl: string | null;
  srvTarget: NormalizedServerTarget | null;
  source: string;
}

function isValidIpv4(host: string): boolean {
  const parts = host.split(".");
  if (parts.length !== 4) return false;
  return parts.every((part) => {
    if (!/^\d{1,3}$/.test(part)) return false;
    const n = Number(part);
    return n >= 0 && n <= 255;
  });
}

function isValidBareIpv6(host: string): boolean {
  if (!host.includes(":") || host.includes("/") || host.includes("[") || host.includes("]")) {
    return false;
  }
  try {
    const parsed = new URL(`http://[${host}]`);
    return Boolean(parsed.hostname.startsWith("[") && parsed.hostname.endsWith("]"));
  } catch {
    return false;
  }
}

/**
 * Normalizes hostnames, IPv4, bracketed/raw IPv6, `minecraft://`, trailing DNS dots,
 * Java `host/ip:port` formatting, and custom ports (stripping default `:25565`).
 */
export function normalizeServerTarget(raw: string | null | undefined): NormalizedServerTarget | null {
  if (!raw) return null;
  let trimmed = raw.trim();
  if (!trimmed || trimmed.length > 255 || /[\x00-\x1f\x7f]/.test(trimmed)) return null;

  trimmed = trimmed.replace(/^minecraft:\/\//i, "").trim().replace(/\/+$/, "");
  if (!trimmed || trimmed.includes("..") || /\s/.test(trimmed)) return null;

  const slash = trimmed.indexOf("/");
  if (slash !== -1) {
    if (trimmed.indexOf("/", slash + 1) !== -1) return null;
    const left = trimmed.slice(0, slash);
    const right = trimmed.slice(slash + 1);
    if (!left) {
      trimmed = right;
    } else {
      const rightColon = right.lastIndexOf(":");
      const portStr = rightColon !== -1 ? right.slice(rightColon + 1) : "";
      if (!left.includes(":") && /^\d{1,5}$/.test(portStr)) {
        const portNum = Number(portStr);
        if (portNum >= 1 && portNum <= 65535) {
          return normalizeServerTarget(`${left}:${portNum}`);
        }
      }
      trimmed = left;
    }
  }

  let rawHost: string;
  let port: number | null = null;
  let isIpv6 = false;

  if (trimmed.startsWith("[")) {
    const endBracket = trimmed.indexOf("]");
    if (endBracket <= 1) return null;
    const inner = trimmed.slice(1, endBracket);
    const rest = trimmed.slice(endBracket + 1);
    if (!isValidBareIpv6(inner)) return null;
    if (rest) {
      if (!rest.startsWith(":")) return null;
      const pNum = Number(rest.slice(1));
      if (!Number.isInteger(pNum) || pNum < 1 || pNum > 65535) return null;
      port = pNum;
    }
    rawHost = new URL(`http://[${inner}]`).hostname.toLowerCase();
    isIpv6 = true;
  } else if (isValidBareIpv6(trimmed)) {
    rawHost = new URL(`http://[${trimmed}]`).hostname.toLowerCase();
    isIpv6 = true;
  } else {
    const colon = trimmed.lastIndexOf(":");
    let hostPart = trimmed;
    if (colon !== -1) {
      if (trimmed.indexOf(":") !== colon) return null;
      hostPart = trimmed.slice(0, colon);
      const pStr = trimmed.slice(colon + 1);
      if (!hostPart || !/^\d{1,5}$/.test(pStr)) return null;
      const pNum = Number(pStr);
      if (!Number.isInteger(pNum) || pNum < 1 || pNum > 65535) return null;
      port = pNum;
    }
    rawHost = hostPart.replace(/\.+$/, "").toLowerCase();
    if (!rawHost || !/^[a-z0-9][a-z0-9._-]*$/.test(rawHost)) return null;
  }

  const isIp = isIpv6 || isValidIpv4(rawHost);
  const normalizedPort = port !== null && port !== 25565 ? port : null;
  const displayIp = normalizedPort !== null ? `${rawHost}:${normalizedPort}` : rawHost;
  return {
    host: rawHost,
    port: normalizedPort,
    displayIp,
    lookupKey: displayIp,
    isIp,
  };
}

function hostMatchesDomain(host: string, domain: string): boolean {
  return host === domain || host.endsWith(`.${domain}`);
}

function isSharedHostingDomain(domain: string): boolean {
  for (const suffix of SHARED_HOST_SUFFIXES) {
    if (hostMatchesDomain(domain, suffix)) return true;
  }
  return false;
}

export function isPrivateOrLocalHost(host: string): boolean {
  const bare = host.replace(/^\[/, "").replace(/\]$/, "").toLowerCase();
  if (bare === "localhost" || bare.endsWith(".local") || bare === "::1" || bare === "::") return true;
  if (!isValidIpv4(bare)) return false;
  const [a, b] = bare.split(".").map(Number);
  return (
    a === 127 ||
    a === 10 ||
    a === 0 ||
    (a === 172 && b >= 16 && b <= 31) ||
    (a === 192 && b === 168) ||
    (a === 169 && b === 254)
  );
}

/** Validates HTTPS server icon URLs permitted in Discord Rich Presence payloads. */
export function sanitizeServerIconUrl(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const trimmed = raw.trim();
  if (!trimmed || trimmed.length > MAX_URL_CHARS || /[\x00-\x1f\x7f]/.test(trimmed)) return null;

  let normalizedUrl = trimmed;
  if (
    normalizedUrl.startsWith("https://servermappings.lunarclientcdn.com/") &&
    normalizedUrl.includes("format=auto")
  ) {
    normalizedUrl = normalizedUrl.replace("format=auto", "format=png");
  }

  let parsed: URL;
  try {
    parsed = new URL(normalizedUrl);
  } catch {
    return null;
  }
  if (parsed.protocol !== "https:" || parsed.username || parsed.password || parsed.port) return null;
  for (const [k] of parsed.searchParams.entries()) {
    if (SENSITIVE_QUERY_KEYS.has(k.toLowerCase())) return null;
  }
  const host = parsed.hostname.toLowerCase();
  if (host === "servermappings.lunarclientcdn.com") {
    if (parsed.pathname.startsWith("/assets/") || parsed.pathname.startsWith("/cdn-cgi/image/")) {
      return normalizedUrl;
    }
    return null;
  }
  if (host === "api.mcstatus.io") {
    if (parsed.pathname === "/v2/icon") return normalizedUrl;
    if (parsed.pathname.startsWith("/v2/icon/")) {
      const target = parsed.pathname.slice("/v2/icon/".length);
      if (target && /^[a-zA-Z0-9._-]+$/.test(target)) return normalizedUrl;
    }
    return null;
  }
  return null;
}

export function directoryLogoUrl(entry: DirectoryServerEntry): string | null {
  const imgs = entry.images;
  if (!imgs) return null;
  for (const candidate of [imgs["logo-256"], imgs.logo, imgs["logo-128"]]) {
    const clean = sanitizeServerIconUrl(candidate);
    if (clean) return clean;
  }
  return null;
}

export interface DirectoryMatch {
  entry: DirectoryServerEntry;
  canonicalHost: string;
  logoUrl: string | null;
  specificity: number;
}

function matchSingleTarget(
  target: NormalizedServerTarget,
  directory: readonly DirectoryServerEntry[],
  baseBonus: number,
): DirectoryMatch | null {
  let best: DirectoryMatch | null = null;

  for (const entry of directory) {
    if (entry.inactive || !entry.name?.trim()) continue;
    const rawList = [
      ...(entry.primaryAddress ? [entry.primaryAddress] : []),
      ...(entry.addresses ?? []),
    ];
    const candidates = rawList
      .map((addr) => normalizeServerTarget(addr))
      .filter((t): t is NormalizedServerTarget => t !== null);

    let explicitPortsForHost = false;
    let matchedExplicitPort = false;
    for (const cand of candidates) {
      if (cand.host === target.host && cand.port !== null) {
        explicitPortsForHost = true;
        if (cand.port === target.port) matchedExplicitPort = true;
      }
    }
    if (explicitPortsForHost && !matchedExplicitPort) {
      continue;
    }

    let bestScore = 0;
    for (const cand of candidates) {
      if (cand.port !== null) {
        if (cand.host === target.host && cand.port === target.port) {
          bestScore = Math.max(bestScore, 4);
        }
        continue;
      }
      if (target.port !== null) {
        continue;
      }
      if (cand.host === target.host) {
        bestScore = Math.max(bestScore, 3);
      } else if (
        !target.isIp &&
        !cand.isIp &&
        !isSharedHostingDomain(cand.host) &&
        hostMatchesDomain(target.host, cand.host)
      ) {
        bestScore = Math.max(bestScore, 2);
      }
    }

    if (bestScore === 0) continue;

    const specificity = bestScore * 10 + baseBonus;
    if (!best || specificity > best.specificity) {
      const canonical =
        normalizeServerTarget(entry.primaryAddress)?.displayIp ?? target.displayIp;
      best = {
        entry,
        canonicalHost: canonical,
        logoUrl: directoryLogoUrl(entry),
        specificity,
      };
    }
  }

  return best;
}

export function matchDirectoryServer(
  target: NormalizedServerTarget,
  directory: readonly DirectoryServerEntry[],
  srvTarget?: NormalizedServerTarget | null,
): DirectoryMatch | null {
  const direct = matchSingleTarget(target, directory, 5);
  if (direct) return direct;
  if (srvTarget && !srvTarget.isIp && !isSharedHostingDomain(srvTarget.host)) {
    return matchSingleTarget(srvTarget, directory, 0);
  }
  return null;
}

export function parseMcStatusResponse(json: unknown): ApiProbeResult {
  const obj = (json && typeof json === "object" ? json : {}) as Record<string, unknown>;
  const online = Boolean(obj.online);
  let srvTarget: NormalizedServerTarget | null = null;
  if (obj.srv_record && typeof obj.srv_record === "object") {
    const srv = obj.srv_record as Record<string, unknown>;
    const host = typeof srv.host === "string" ? srv.host.trim() : "";
    const port = typeof srv.port === "number" && srv.port > 0 && srv.port <= 65535 ? srv.port : null;
    if (host) {
      srvTarget = normalizeServerTarget(port && port !== 25565 ? `${host}:${port}` : host);
    }
  }
  const motdObj = obj.motd && typeof obj.motd === "object" ? (obj.motd as Record<string, unknown>) : null;
  const motdClean = typeof motdObj?.clean === "string" ? motdObj.clean.replace(/\s+/g, " ").trim() : "";
  const motdRaw = typeof motdObj?.raw === "string" ? motdObj.raw.replace(/[\r\n]+/g, " ").trim() : "";
  const verObj = obj.version && typeof obj.version === "object" ? (obj.version as Record<string, unknown>) : null;
  const verRaw = typeof verObj?.name_clean === "string" ? verObj.name_clean : typeof verObj?.name_raw === "string" ? verObj.name_raw : "";
  const playersObj = obj.players && typeof obj.players === "object" ? (obj.players as Record<string, unknown>) : null;
  const icon = typeof obj.icon === "string" && obj.icon.startsWith("data:image/") && obj.icon.length <= 400_000 ? obj.icon.trim() : null;

  return {
    online,
    motd: motdClean || null,
    motdFormatted: motdRaw || motdClean || null,
    version: verRaw.trim() || null,
    playersOnline: typeof playersObj?.online === "number" ? playersObj.online : null,
    playersMax: typeof playersObj?.max === "number" ? playersObj.max : null,
    faviconDataUrl: icon,
    srvTarget,
    source: "mcstatus",
  };
}

export function parseMcSrvStatResponse(json: unknown): ApiProbeResult {
  const obj = (json && typeof json === "object" ? json : {}) as Record<string, unknown>;
  const online = Boolean(obj.online);
  let srvTarget: NormalizedServerTarget | null = null;
  if (typeof obj.hostname === "string" && obj.hostname.trim()) {
    const port = typeof obj.port === "number" && obj.port > 0 && obj.port <= 65535 ? obj.port : null;
    srvTarget = normalizeServerTarget(port && port !== 25565 ? `${obj.hostname}:${port}` : obj.hostname);
  }
  const motdObj = obj.motd && typeof obj.motd === "object" ? (obj.motd as Record<string, unknown>) : null;
  const motdClean = Array.isArray(motdObj?.clean)
    ? motdObj.clean
        .filter((l): l is string => typeof l === "string")
        .join(" ")
        .replace(/\s+/g, " ")
        .trim()
    : "";
  const motdRaw = Array.isArray(motdObj?.raw)
    ? motdObj.raw
        .filter((l): l is string => typeof l === "string")
        .join(" ")
        .replace(/[\r\n]+/g, " ")
        .trim()
    : "";
  const playersObj = obj.players && typeof obj.players === "object" ? (obj.players as Record<string, unknown>) : null;
  const icon = typeof obj.icon === "string" && obj.icon.startsWith("data:image/") && obj.icon.length <= 400_000 ? obj.icon.trim() : null;

  return {
    online,
    motd: motdClean || null,
    motdFormatted: motdRaw || motdClean || null,
    version: typeof obj.version === "string" && obj.version.trim() ? obj.version.trim() : null,
    playersOnline: typeof playersObj?.online === "number" ? playersObj.online : null,
    playersMax: typeof playersObj?.max === "number" ? playersObj.max : null,
    faviconDataUrl: icon,
    srvTarget,
    source: "mcsrvstat",
  };
}

export type HttpFetch = (url: string, init?: { signal?: AbortSignal }) => Promise<Response>;

export interface ResolverOptions {
  fetchFn?: HttpFetch;
  now?: () => number;
  directoryOverride?: DirectoryServerEntry[];
}

function parseRetryAfterMs(headers: Headers): number {
  const raw = headers.get("retry-after");
  const secs = raw ? Number.parseInt(raw.trim(), 10) : 60;
  const clamped = Number.isFinite(secs) ? Math.min(600, Math.max(5, secs)) : 60;
  return clamped * 1000;
}

export class ServerMetadataResolver {
  private readonly fetchFn: HttpFetch;
  private readonly now: () => number;
  private directoryEntries: DirectoryServerEntry[];
  private directoryLoadedAt: number | null;
  private directoryErrorAt: number | null = null;
  private directoryPromise: Promise<DirectoryServerEntry[]> | null = null;
  private readonly cache = new Map<string, { identity: ServerIdentity; expiresAt: number }>();
  private readonly inFlight = new Map<string, Promise<ServerIdentity | null>>();
  private readonly backoffUntil = new Map<string, number>();

  constructor(options: ResolverOptions = {}) {
    this.fetchFn = options.fetchFn ?? ((url, init) => fetch(url, init));
    this.now = options.now ?? (() => Date.now());
    if (options.directoryOverride) {
      this.directoryEntries = options.directoryOverride;
      this.directoryLoadedAt = this.now();
    } else {
      this.directoryEntries = [];
      this.directoryLoadedAt = null;
    }
  }

  clearCache(): void {
    this.cache.clear();
    this.inFlight.clear();
    this.backoffUntil.clear();
  }

  getCached(raw: string): ServerIdentity | null {
    const target = normalizeServerTarget(raw);
    if (!target) return null;
    const hit = this.cache.get(target.lookupKey);
    if (hit && this.now() < hit.expiresAt) return hit.identity;
    if (this.directoryEntries.length > 0) {
      const m = matchDirectoryServer(target, this.directoryEntries, null);
      if (m) {
        return {
          address: target.displayIp,
          host: target.host,
          port: target.port,
          resolvedAddress: null,
          recognized: true,
          serverName: m.entry.name,
          canonicalHost: m.canonicalHost,
          iconUrl: m.logoUrl,
          faviconDataUrl: null,
          hasUsableIcon: m.logoUrl !== null,
          motd: null,
          version: null,
          playersOnline: null,
          playersMax: null,
          online: false,
          source: "directory-cache",
          discordLargeImage: m.logoUrl ?? MAPLE_MULTIPLAYER_ASSET,
        };
      }
    }
    return null;
  }

  private async fetchJsonWithBackoff(provider: string, url: string): Promise<unknown | null> {
    const until = this.backoffUntil.get(provider);
    if (until !== undefined && this.now() < until) return null;

    const ctrl = typeof AbortController !== "undefined" ? new AbortController() : null;
    const timer = ctrl ? setTimeout(() => ctrl.abort(), REQUEST_TIMEOUT_MS) : null;
    try {
      const res = await this.fetchFn(url, ctrl ? { signal: ctrl.signal } : undefined);
      if (res.status === 429) {
        this.backoffUntil.set(provider, this.now() + parseRetryAfterMs(res.headers));
        return null;
      }
      if (!res.ok) return null;
      return await res.json();
    } catch {
      return null;
    } finally {
      if (timer !== null) clearTimeout(timer);
    }
  }

  async ensureDirectory(): Promise<DirectoryServerEntry[]> {
    const ts = this.now();
    if (this.directoryLoadedAt !== null && ts - this.directoryLoadedAt < DIRECTORY_TTL_MS && this.directoryEntries.length > 0) {
      return this.directoryEntries;
    }
    if (this.directoryErrorAt !== null && ts - this.directoryErrorAt < DIRECTORY_ERROR_COOLDOWN_MS) {
      return this.directoryEntries;
    }
    if (this.directoryPromise) return this.directoryPromise;

    this.directoryPromise = (async () => {
      try {
        const data = await this.fetchJsonWithBackoff("directory", DIRECTORY_URL);
        if (Array.isArray(data) && data.length > 0) {
          this.directoryEntries = data as DirectoryServerEntry[];
          this.directoryLoadedAt = this.now();
          this.directoryErrorAt = null;
        } else {
          this.directoryErrorAt = this.now();
        }
      } catch {
        this.directoryErrorAt = this.now();
      } finally {
        this.directoryPromise = null;
      }
      return this.directoryEntries;
    })();

    return this.directoryPromise;
  }

  async resolve(raw: string): Promise<ServerIdentity | null> {
    const target = normalizeServerTarget(raw);
    if (!target) return null;

    const hit = this.cache.get(target.lookupKey);
    if (hit && this.now() < hit.expiresAt) return hit.identity;

    const pending = this.inFlight.get(target.lookupKey);
    if (pending) return pending;

    const work = (async (): Promise<ServerIdentity | null> => {
      try {
        const directory = await this.ensureDirectory();
        let matched = matchDirectoryServer(target, directory, null);

        let apiRes: ApiProbeResult | null = null;
        if (!isPrivateOrLocalHost(target.host)) {
          const primaryJson = await this.fetchJsonWithBackoff(
            "mcstatus",
            `https://api.mcstatus.io/v2/status/java/${encodeURIComponent(target.displayIp)}`,
          );
          if (primaryJson) {
            apiRes = parseMcStatusResponse(primaryJson);
          } else {
            const fallbackJson = await this.fetchJsonWithBackoff(
              "mcsrvstat",
              `https://api.mcsrvstat.us/3/${encodeURIComponent(target.displayIp)}`,
            );
            if (fallbackJson) apiRes = parseMcSrvStatResponse(fallbackJson);
          }
        }

        const resolvedSrv = apiRes?.srvTarget ?? null;
        if (!matched && resolvedSrv) {
          matched = matchDirectoryServer(target, directory, resolvedSrv);
        }

        const online = apiRes?.online ?? false;
        const faviconDataUrl = apiRes?.faviconDataUrl ?? null;

        let identity: ServerIdentity;
        if (matched) {
          const verifiedIcon =
            matched.logoUrl ??
            (online && faviconDataUrl && !target.isIp
              ? sanitizeServerIconUrl(`https://api.mcstatus.io/v2/icon/${matched.canonicalHost}?format=png`)
              : null);
          identity = {
            address: target.displayIp,
            host: target.host,
            port: target.port,
            resolvedAddress: resolvedSrv?.displayIp ?? null,
            recognized: true,
            serverName: matched.entry.name,
            canonicalHost: matched.canonicalHost,
            iconUrl: verifiedIcon,
            faviconDataUrl,
            hasUsableIcon: verifiedIcon !== null,
            motd: apiRes?.motd ?? null,
            motdFormatted: apiRes?.motdFormatted ?? null,
            version: apiRes?.version ?? null,
            playersOnline: apiRes?.playersOnline ?? null,
            playersMax: apiRes?.playersMax ?? null,
            online,
            source: "directory",
            discordLargeImage: verifiedIcon ?? MAPLE_MULTIPLAYER_ASSET,
          };
        } else {
          identity = {
            address: target.displayIp,
            host: target.host,
            port: target.port,
            resolvedAddress: resolvedSrv?.displayIp ?? null,
            recognized: false,
            serverName: null,
            canonicalHost: null,
            iconUrl: null,
            faviconDataUrl,
            hasUsableIcon: false,
            motd: apiRes?.motd ?? null,
            motdFormatted: apiRes?.motdFormatted ?? null,
            version: apiRes?.version ?? null,
            playersOnline: apiRes?.playersOnline ?? null,
            playersMax: apiRes?.playersMax ?? null,
            online,
            source: apiRes?.online ? apiRes.source : "fallback",
            discordLargeImage: MAPLE_MULTIPLAYER_ASSET,
          };
        }

        const ttl = identity.recognized || identity.online ? POSITIVE_CACHE_TTL_MS : NEGATIVE_CACHE_TTL_MS;
        this.cache.set(target.lookupKey, { identity, expiresAt: this.now() + ttl });
        return identity;
      } finally {
        this.inFlight.delete(target.lookupKey);
      }
    })();

    this.inFlight.set(target.lookupKey, work);
    return work;
  }
}

export const defaultServerResolver = new ServerMetadataResolver();

export interface CanonicalServerState {
  reportedRaw: string | null;
  canonicalAddress: string | null;
  canonicalIdentity: ServerIdentity | null;
  inServer: boolean;
}

export function initialCanonicalServerState(): CanonicalServerState {
  return {
    reportedRaw: null,
    canonicalAddress: null,
    canonicalIdentity: null,
    inServer: false,
  };
}

export function isProxySubNodeTarget(
  target: NormalizedServerTarget,
  canonicalHost: string | null | undefined,
): boolean {
  if (target.isIp || isPrivateOrLocalHost(target.host)) return true;
  if (target.host.endsWith(".internal") || target.host.endsWith(".lan") || target.host.endsWith(".home")) {
    return true;
  }
  if (canonicalHost) {
    const cleanCanon = canonicalHost.replace(/:\d+$/, "").toLowerCase();
    const labels = cleanCanon.split(".");
    const apex = labels.length >= 2 ? labels.slice(-2).join(".") : cleanCanon;
    if (hostMatchesDomain(target.host, apex)) return true;
  }
  return false;
}

/**
 * Resolves a server address transition while preserving canonical multiplayer network identity
 * across internal BungeeCord / Velocity backend proxy transfers (e.g. `mc.hypixel.net` -> `10.0.x.x`,
 * resolved proxy IP, or internal sub-node without disconnecting). Clears on disconnect/menu return
 * or switches when joining a genuinely different standalone server.
 */
export function resolveCanonicalServerTransition(
  prev: CanonicalServerState,
  nextRaw: string | null | undefined,
  gameRunning: boolean,
  resolvedIdentity: ServerIdentity | null = null,
): CanonicalServerState {
  if (!gameRunning || !nextRaw || !nextRaw.trim()) {
    return initialCanonicalServerState();
  }

  const target = normalizeServerTarget(nextRaw);
  if (!target) {
    return prev.inServer ? prev : initialCanonicalServerState();
  }

  if (prev.inServer && prev.canonicalIdentity?.recognized) {
    const prevCanon = prev.canonicalIdentity.canonicalHost ?? prev.canonicalAddress;
    if (resolvedIdentity?.recognized) {
      const incomingCanon = resolvedIdentity.canonicalHost ?? target.displayIp;
      if (prevCanon && incomingCanon && prevCanon.toLowerCase() === incomingCanon.toLowerCase()) {
        return {
          reportedRaw: target.displayIp,
          canonicalAddress: prev.canonicalAddress ?? target.displayIp,
          canonicalIdentity: resolvedIdentity,
          inServer: true,
        };
      }
      return {
        reportedRaw: target.displayIp,
        canonicalAddress: target.displayIp,
        canonicalIdentity: resolvedIdentity,
        inServer: true,
      };
    }

    if (isProxySubNodeTarget(target, prevCanon)) {
      return {
        reportedRaw: target.displayIp,
        canonicalAddress: prev.canonicalAddress,
        canonicalIdentity: prev.canonicalIdentity,
        inServer: true,
      };
    }
  }

  return {
    reportedRaw: target.displayIp,
    canonicalAddress: target.displayIp,
    canonicalIdentity: resolvedIdentity ?? (prev.canonicalAddress === target.displayIp ? prev.canonicalIdentity : null),
    inServer: true,
  };
}

