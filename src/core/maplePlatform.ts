import type {
  MapleAccountSnapshot,
  MapleBackendBadge,
  MapleCosmeticItem,
  MapleEntitlement,
} from "../api/types";

export type MapleRoleColor = "red" | "blue" | "green" | "purple" | "partner" | "orange";
export type MapleBadgeCategory = "role" | "partner" | "subscription" | "purchasable" | "earned";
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
  "maple+": {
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
  "maple_+": {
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
  if (rawCategory !== "purchasable" && rawCategory !== "earned" && rawCategory !== "subscription") {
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

export function isValidSha256Hex(raw: string | null | undefined): boolean {
  if (!raw) return false;
  return /^[0-9a-f]{64}$/i.test(raw.trim());
}

export function isApprovedCosmeticAssetUrl(
  rawUrl: string | null | undefined,
  approvedCdnHosts?: readonly string[] | null,
): boolean {
  if (!rawUrl) return false;
  const trimmed = rawUrl.trim();
  if (!trimmed) return false;
  let parsed: URL;
  try {
    parsed = new URL(trimmed);
  } catch {
    return false;
  }
  if (parsed.protocol !== "https:") return false;
  if (parsed.username || parsed.password) return false;
  const host = parsed.hostname.trim().toLowerCase();
  if (!host) return false;
  if (host === "mapleclient.net" || host.endsWith(".mapleclient.net")) {
    return true;
  }
  if (approvedCdnHosts && approvedCdnHosts.length > 0) {
    for (const candidate of approvedCdnHosts) {
      const clean = candidate.trim().toLowerCase();
      if (clean && !clean.includes("*") && host === clean) {
        return true;
      }
    }
  }
  return false;
}

export function hasVerified3dModelAsset(
  item: MapleCosmeticItem | null | undefined,
  approvedCdnHosts?: readonly string[] | null,
): boolean {
  if (!item) return false;
  if ((item.modelFormat ?? "").trim().toLowerCase() !== "bbmodel") return false;
  if (!isApprovedCosmeticAssetUrl(item.modelUrl, approvedCdnHosts)) return false;
  if (item.modelSha256 != null && item.modelSha256.trim() !== "" && !isValidSha256Hex(item.modelSha256)) {
    return false;
  }
  if (item.textureSha256 != null && item.textureSha256.trim() !== "" && !isValidSha256Hex(item.textureSha256)) {
    return false;
  }
  return true;
}

