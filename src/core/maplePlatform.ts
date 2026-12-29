import type {
  MapleAccountSnapshot,
  MapleBackendBadge,
  MapleCosmeticItem,
  MapleEntitlement,
} from "../api/types";

export type MapleRoleColor =
  | "red"
  | "blue"
  | "green"
  | "purple"
  | "partner"
  | "orange"
  | "yellow"
  | "cyan"
  | "pink";
export type MapleBadgeCategory =
  | "role"
  | "partner"
  | "subscription"
  | "purchasable"
  | "earned"
  | "badge"
  | "event"
  | "special"
  | "creator"
  | "community";
export type MapleBadgeTone = "role-red" | "role-blue" | "role-green" | "partner" | "info";

export interface MaplePlatformBadge {
  id: string;
  label: string;
  category: MapleBadgeCategory;
  color: MapleRoleColor;
  colorHex: string;
  colorToken: string;
  tone: MapleBadgeTone;
  variantClass?: string;
  priority: number;
}

const ROLE_ALLOWLIST: Record<string, MaplePlatformBadge> = {
  owner: {
    id: "owner",
    label: "Owner",
    category: "role",
    color: "red",
    colorHex: "#EF4444",
    colorToken: "red",
    tone: "role-red",
    priority: 10,
  },
  manager: {
    id: "manager",
    label: "Manager",
    category: "role",
    color: "red",
    colorHex: "#EF4444",
    colorToken: "red",
    tone: "role-red",
    priority: 20,
  },
  admin: {
    id: "admin",
    label: "Admin",
    category: "role",
    color: "red",
    colorHex: "#EF4444",
    colorToken: "red",
    tone: "role-red",
    priority: 30,
  },
  administrator: {
    id: "admin",
    label: "Admin",
    category: "role",
    color: "red",
    colorHex: "#EF4444",
    colorToken: "red",
    tone: "role-red",
    priority: 30,
  },
  administration: {
    id: "admin",
    label: "Admin",
    category: "role",
    color: "red",
    colorHex: "#EF4444",
    colorToken: "red",
    tone: "role-red",
    priority: 30,
  },
  head: {
    id: "head",
    label: "Head",
    category: "role",
    color: "yellow",
    colorHex: "#E3DF74",
    colorToken: "yellow",
    tone: "info",
    priority: 35,
  },
  developer: {
    id: "developer",
    label: "Developer",
    category: "role",
    color: "blue",
    colorHex: "#3B82F6",
    colorToken: "blue",
    tone: "role-blue",
    priority: 40,
  },
  dev: {
    id: "developer",
    label: "Developer",
    category: "role",
    color: "blue",
    colorHex: "#3B82F6",
    colorToken: "blue",
    tone: "role-blue",
    priority: 40,
  },
  development: {
    id: "development",
    label: "Development",
    category: "role",
    color: "blue",
    colorHex: "#617AEB",
    colorToken: "blue",
    tone: "role-blue",
    priority: 42,
  },
  developement: {
    id: "development",
    label: "Development",
    category: "role",
    color: "blue",
    colorHex: "#617AEB",
    colorToken: "blue",
    tone: "role-blue",
    priority: 42,
  },
  moderation: {
    id: "moderation",
    label: "Moderation",
    category: "role",
    color: "cyan",
    colorHex: "#73E6CF",
    colorToken: "cyan",
    tone: "info",
    priority: 45,
  },
  moderator: {
    id: "moderation",
    label: "Moderation",
    category: "role",
    color: "cyan",
    colorHex: "#73E6CF",
    colorToken: "cyan",
    tone: "info",
    priority: 45,
  },
  mod: {
    id: "moderation",
    label: "Moderation",
    category: "role",
    color: "cyan",
    colorHex: "#73E6CF",
    colorToken: "cyan",
    tone: "info",
    priority: 45,
  },
  production: {
    id: "production",
    label: "Production",
    category: "role",
    color: "green",
    colorHex: "#5EF072",
    colorToken: "green",
    tone: "role-green",
    priority: 48,
  },
  maple_team: {
    id: "maple_team",
    label: "Maple Team",
    category: "role",
    color: "green",
    colorHex: "#22C55E",
    colorToken: "green",
    tone: "role-green",
    priority: 50,
  },
  team: {
    id: "maple_team",
    label: "Maple Team",
    category: "role",
    color: "green",
    colorHex: "#22C55E",
    colorToken: "green",
    tone: "role-green",
    priority: 50,
  },
  staff: {
    id: "maple_team",
    label: "Maple Team",
    category: "role",
    color: "green",
    colorHex: "#22C55E",
    colorToken: "green",
    tone: "role-green",
    priority: 50,
  },
  creator_partner: {
    id: "creator_partner",
    label: "Creator Partner",
    category: "partner",
    color: "partner",
    colorHex: "#A855F7",
    colorToken: "purple",
    tone: "partner",
    variantClass: "badge-color-purple",
    priority: 60,
  },
  creator: {
    id: "creator_partner",
    label: "Creator Partner",
    category: "partner",
    color: "partner",
    colorHex: "#A855F7",
    colorToken: "purple",
    tone: "partner",
    variantClass: "badge-color-purple",
    priority: 60,
  },
  partner: {
    id: "partner",
    label: "Partner",
    category: "partner",
    color: "partner",
    colorHex: "#7A00B6",
    colorToken: "purple",
    tone: "partner",
    variantClass: "badge-color-purple",
    priority: 65,
  },
  server_partner: {
    id: "server_partner",
    label: "Server Partner",
    category: "partner",
    color: "partner",
    colorHex: "#F59E0B",
    colorToken: "amber",
    tone: "partner",
    variantClass: "badge-color-amber",
    priority: 70,
  },
  booster: {
    id: "booster",
    label: "Booster",
    category: "earned",
    color: "pink",
    colorHex: "#FF74DC",
    colorToken: "pink",
    tone: "info",
    priority: 75,
  },
  maple_plus: {
    id: "maple_plus",
    label: "Maple+",
    category: "subscription",
    color: "orange",
    colorHex: "#E25303",
    colorToken: "orange",
    tone: "info",
    variantClass: "badge-color-orange",
    priority: 80,
  },
};

function toneFromToken(token: string): { tone: MapleBadgeTone; color: MapleRoleColor; variantClass?: string } {
  switch (token.trim().toLowerCase()) {
    case "red":
      return { tone: "role-red", color: "red" };
    case "blue":
      return { tone: "role-blue", color: "blue" };
    case "green":
      return { tone: "role-green", color: "green" };
    case "purple":
      return { tone: "partner", color: "purple", variantClass: "badge-color-purple" };
    case "amber":
      return { tone: "partner", color: "partner", variantClass: "badge-color-amber" };
    case "yellow":
    case "gold":
      return { tone: "info", color: "yellow" };
    case "cyan":
    case "aqua":
    case "teal":
      return { tone: "info", color: "cyan" };
    case "pink":
    case "rose":
    case "magenta":
      return { tone: "info", color: "pink" };
    default:
      return { tone: "info", color: "orange", variantClass: "badge-color-orange" };
  }
}

export function normalizeMapleBadge(
  raw: string | MapleBackendBadge | null | undefined,
  nowMs = Date.now(),
): MaplePlatformBadge | null {
  if (!raw) return null;
  if (typeof raw === "string") {
    const key = raw.trim().toLowerCase().replace(/[\s-]+/g, "_");
    return ROLE_ALLOWLIST[key] ?? null;
  }

  if (raw.equipped === false) return null;
  const rawExp = raw.expiresAtIso?.trim();
  if (rawExp) {
    const expMs = Date.parse(rawExp);
    if (!Number.isFinite(expMs) || expMs <= nowMs) return null;
  }

  const key = raw.id?.trim().toLowerCase().replace(/[\s-]+/g, "_") ?? "";
  if (!key) return null;
  const canonical = ROLE_ALLOWLIST[key];
  if (canonical) {
    const token = raw.colorToken?.trim() || canonical.colorToken;
    const styled = canonical.id === "creator_partner" || canonical.id === "server_partner"
      ? canonical
      : { ...canonical, ...toneFromToken(token) };
    return {
      ...canonical,
      label: raw.label?.trim() || raw.name?.trim() || canonical.label,
      colorHex: raw.colorHex?.trim() || canonical.colorHex,
      colorToken: token,
      variantClass: styled.variantClass,
      priority: typeof raw.priority === "number" ? raw.priority : canonical.priority,
    };
  }

  const rawCategory = raw.category?.trim().toLowerCase();
  if (
    rawCategory !== "purchasable" &&
    rawCategory !== "earned" &&
    rawCategory !== "subscription" &&
    rawCategory !== "badge" &&
    rawCategory !== "event" &&
    rawCategory !== "special" &&
    rawCategory !== "creator" &&
    rawCategory !== "community" &&
    rawCategory !== "partner"
  ) {
    return null;
  }
  const token = raw.colorToken?.trim() || raw.color?.trim() || "orange";
  const mapped = toneFromToken(token);
  return {
    id: key,
    label: raw.label?.trim() || raw.name?.trim() || key,
    category: rawCategory,
    color: mapped.color,
    colorHex: raw.colorHex?.trim() || "#E25303",
    colorToken: token,
    tone: mapped.tone,
    variantClass: mapped.variantClass,
    priority: typeof raw.priority === "number" ? raw.priority : 100,
  };
}

/**
 * Normalizes backend role & badge strings or `MapleBackendBadge` objects against the authoritative
 * allowlist & catalog categories.
 * Fail-closed: unknown role strings or unauthenticated snapshots produce zero badges.
 */
export function normalizeMapleBadges(
  role: string | null | undefined,
  rawBadges?: readonly (string | MapleBackendBadge)[] | null,
  signedIn = true,
  badgeDetails?: readonly MapleBackendBadge[] | null,
  nowMs = Date.now(),
): MaplePlatformBadge[] {
  if (!signedIn) return [];
  const seen = new Map<string, MaplePlatformBadge>();
  const candidates: Array<string | MapleBackendBadge | null | undefined> = [
    ...(badgeDetails ?? []),
    role,
    ...(rawBadges ?? []),
  ];
  for (const raw of candidates) {
    const badge = normalizeMapleBadge(raw, nowMs);
    if (badge && !seen.has(badge.id)) {
      seen.set(badge.id, badge);
    }
  }
  return Array.from(seen.values()).sort(
    (a, b) => a.priority - b.priority || a.label.localeCompare(b.label),
  );
}

/**
 * Fail-closed Maple+ entitlement check. Requires `signedIn === true`,
 * `entitlement.maplePlus === true`, and `expiresAt` either null or strictly in the future.
 */
export function isMaplePlusActive(
  snapshot: Pick<MapleAccountSnapshot, "signedIn" | "entitlement"> | null | undefined,
  nowMs = Date.now(),
): boolean {
  if (!snapshot?.signedIn) return false;
  return isEntitlementActive(snapshot.entitlement, nowMs);
}

export function isEntitlementActive(
  entitlement: MapleEntitlement | null | undefined,
  nowMs = Date.now(),
): boolean {
  if (!entitlement?.maplePlus) return false;
  const rawExpires = entitlement.expiresAt?.trim();
  if (!rawExpires) return true;
  const parsedMs = Date.parse(rawExpires);
  if (!Number.isFinite(parsedMs)) return false;
  return parsedMs > nowMs;
}

export function isEntitlementExpired(
  snapshot: Pick<MapleAccountSnapshot, "signedIn" | "entitlement"> | null | undefined,
  nowMs = Date.now(),
): boolean {
  if (!snapshot?.signedIn || !snapshot.entitlement?.maplePlus) return false;
  return !isEntitlementActive(snapshot.entitlement, nowMs);
}

const COSMETIC_KIND_LABELS: Record<string, string> = {
  cape: "Cape",
  capes: "Cape",
  cloak: "Cape",
  cloaks: "Cape",
  wings: "Wings",
  wing: "Wings",
  hat: "Hat",
  hats: "Hat",
  pet: "Pet",
  pets: "Pet",
  emote: "Emote",
  emotes: "Emote",
};

export function formatCosmeticKind(kind: string): string {
  const norm = kind.trim().toLowerCase();
  return COSMETIC_KIND_LABELS[norm] ?? (kind.trim() || "Cosmetic");
}

export function groupCosmeticsByKind(
  cosmetics: readonly MapleCosmeticItem[],
): Array<{ kind: string; label: string; items: MapleCosmeticItem[] }> {
  const buckets = new Map<string, { kind: string; label: string; items: MapleCosmeticItem[] }>();
  for (const item of cosmetics) {
    const key = item.kind.trim().toLowerCase() || "other";
    const existing = buckets.get(key);
    if (existing) {
      existing.items.push(item);
    } else {
      buckets.set(key, {
        kind: key,
        label: formatCosmeticKind(key),
        items: [item],
      });
    }
  }
  return Array.from(buckets.values());
}

const SHA256_HEX_RE = /^[0-9a-f]{64}$/i;

export function normalizeSha256Hex(raw: string | null | undefined): string | null {
  const trimmed = raw?.trim();
  if (!trimmed || !SHA256_HEX_RE.test(trimmed)) return null;
  return trimmed.toLowerCase();
}

export function isValidSha256Hex(raw: string | null | undefined): boolean {
  return normalizeSha256Hex(raw) !== null;
}

function isTrustedMapleAssetHost(host: string, approvedCdnHosts?: readonly string[]): boolean {
  const lower = host.trim().toLowerCase();
  if (!lower) return false;
  if (lower === "mapleclient.net" || lower.endsWith(".mapleclient.net")) {
    return true;
  }
  if (approvedCdnHosts?.some((h) => h.trim().toLowerCase() === lower)) {
    return true;
  }
  return false;
}

export function validateCosmeticAssetUrl(
  raw: string | null | undefined,
  approvedCdnHosts?: readonly string[],
): string | null {
  const trimmed = raw?.trim();
  if (!trimmed || trimmed.length > 2048 || trimmed.includes("..")) return null;
  let parsed: URL;
  try {
    parsed = new URL(trimmed);
  } catch {
    return null;
  }
  if (parsed.protocol !== "https:") return null;
  if (parsed.username || parsed.password) return null;
  if (!isTrustedMapleAssetHost(parsed.hostname, approvedCdnHosts)) return null;
  return trimmed;
}

export function sanitizeCosmeticItem(
  item: MapleCosmeticItem,
  approvedCdnHosts?: readonly string[],
): MapleCosmeticItem {
  const modelFormat =
    item.modelFormat?.trim().toLowerCase() === "bbmodel" ? "bbmodel" : null;
  const rawModelSha = item.modelSha256?.trim() ?? "";
  const modelSha256 = normalizeSha256Hex(rawModelSha);
  const modelUrl =
    rawModelSha && !modelSha256
      ? null
      : validateCosmeticAssetUrl(item.modelUrl, approvedCdnHosts);

  const rawTextureSha = item.textureSha256?.trim() ?? "";
  const textureSha256 = normalizeSha256Hex(rawTextureSha);
  const textureUrl =
    rawTextureSha && !textureSha256
      ? null
      : validateCosmeticAssetUrl(item.textureUrl, approvedCdnHosts);

  return {
    ...item,
    modelFormat,
    assetVersion: item.assetVersion?.trim() || null,
    modelSha256,
    modelUrl,
    textureSha256,
    textureUrl,
  };
}

/** The small picture the website's store shows for this cosmetic. A new version has a new address. */
export function cosmeticThumbnail(item: MapleCosmeticItem): string | null {
  const id = (item.cosmeticId ?? item.id).trim();
  if (!/^[\w-]{1,80}$/.test(id)) return null;
  const version = item.assetVersion?.trim();
  return `https://mapleclient.net/api/v1/client/cosmetics/${id}/thumbnail${version ? `?v=${encodeURIComponent(version)}` : ""}`;
}
