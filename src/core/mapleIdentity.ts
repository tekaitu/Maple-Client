import type { SocialPlayerCard } from "../api/types";

const SAFE_HEX_RE = /^#[0-9a-fA-F]{3,8}$/;

export interface MapleBadgeChip {
  label: string;
  colorHex: string;
  iconAssetUrl: string | null;
}

export interface MapleIdentityPresentation {
  /** Primary-Role-colored Maple leaf icon rendered before the username. */
  iconColorHex: string;
  iconAssetUrl: string | null;
  /** Accessible title/tooltip without exposing role text inline in the player row. */
  iconTitle: string;
  /** At most one equipped badge rendered strictly after the username. */
  equippedBadge: MapleBadgeChip | null;
}

export function sanitizeHexColor(raw: string | null | undefined, fallback: string): string {
  const trimmed = raw?.trim();
  return trimmed && SAFE_HEX_RE.test(trimmed) ? trimmed : fallback;
}

/**
 * Resolves a player's Maple identity presentation for Launcher UI:
 * - Pre-name: Primary-Role-colored Maple Leaf icon (no role text labels)
 * - Name: Player Minecraft username
 * - Post-name: 0..1 equipped badge only when equipped
 */
export function resolveMapleIdentityPresentation(player: SocialPlayerCard): MapleIdentityPresentation {
  const iconColorHex = sanitizeHexColor(
    player.mapleIcon?.colorHex ?? player.primaryRole?.iconColorHex,
    "var(--maple)",
  );
  const iconAssetUrl = player.mapleIcon?.iconAssetUrl?.trim() || null;
  const iconTitle = "Maple Client Player";

  const badge = player.equippedBadge;
  const isPostNameBadge =
    badge != null &&
    badge.equipped !== false &&
    badge.category?.toLowerCase() !== "role";
  const rawBadgeLabel = isPostNameBadge ? badge?.label?.trim() || badge?.name?.trim() || "" : "";
  const equippedBadge: MapleBadgeChip | null = rawBadgeLabel
    ? {
        label: rawBadgeLabel,
        colorHex: sanitizeHexColor(badge?.colorHex, "var(--accent-soft-text)"),
        iconAssetUrl: badge?.iconAssetUrl?.trim() || badge?.iconUrl?.trim() || null,
      }
    : null;

  return {
    iconColorHex,
    iconAssetUrl,
    iconTitle,
    equippedBadge,
  };
}
