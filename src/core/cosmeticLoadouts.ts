import { useSyncExternalStore } from "react";
import type { MapleCosmeticItem } from "../api/types";

export interface CosmeticLoadout {
  id: string;
  name: string;
  /** ID of a skin in the local skin library (optional). */
  skinId: string | null;
  /** Equipped cape ID if owned by the Minecraft account (optional). */
  capeId: string | null;
  /** Server-entitled Maple cosmetic IDs strictly filtered against the owned inventory. */
  cosmeticIds: string[];
  createdAt: number;
  updatedAt: number;
}

const FAV_SKINS_KEY = "maple.favoriteSkins.v1";
const LOADOUTS_KEY = "maple.cosmeticLoadouts.v1";
const MAX_LOADOUTS = 20;

function loadFavs(): string[] {
  try {
    const raw = window.localStorage.getItem(FAV_SKINS_KEY);
    const parsed = raw ? JSON.parse(raw) : [];
    return Array.isArray(parsed) ? parsed.filter((s): s is string => typeof s === "string") : [];
  } catch {
    return [];
  }
}

function loadLoadouts(): CosmeticLoadout[] {
  try {
    const raw = window.localStorage.getItem(LOADOUTS_KEY);
    const parsed = raw ? JSON.parse(raw) : [];
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter((l): l is CosmeticLoadout => Boolean(l && typeof l.id === "string" && typeof l.name === "string"))
      .slice(0, MAX_LOADOUTS);
  } catch {
    return [];
  }
}

let favoriteSkinIds: string[] = loadFavs();
let loadouts: CosmeticLoadout[] = loadLoadouts();
const listeners = new Set<() => void>();

function emit(): void {
  listeners.forEach((l) => l());
}

export function toggleFavoriteSkin(skinId: string): boolean {
  const exists = favoriteSkinIds.includes(skinId);
  favoriteSkinIds = exists
    ? favoriteSkinIds.filter((id) => id !== skinId)
    : [skinId, ...favoriteSkinIds];
  try {
    window.localStorage.setItem(FAV_SKINS_KEY, JSON.stringify(favoriteSkinIds));
  } catch {
    /* ignore */
  }
  emit();
  return !exists;
}

export function isFavoriteSkin(skinId: string): boolean {
  return favoriteSkinIds.includes(skinId);
}

/**
 * Strictly intersect requested cosmetic IDs against the server-verified owned inventory.
 * Paid or unentitled cosmetics can NEVER be added or equipped client-side.
 */
export function filterOwnedCosmeticIds(
  requestedIds: string[],
  ownedCatalog: MapleCosmeticItem[],
): string[] {
  const ownedSet = new Set(ownedCatalog.map((c) => c.id));
  return Array.from(new Set(requestedIds.filter((id) => ownedSet.has(id))));
}

export function createCosmeticLoadout(
  input: {
    name: string;
    skinId: string | null;
    capeId: string | null;
    cosmeticIds: string[];
  },
  ownedCatalog: MapleCosmeticItem[],
): CosmeticLoadout | null {
  const cleanName = input.name.trim().slice(0, 40);
  if (!cleanName) return null;
  const verifiedCosmetics = filterOwnedCosmeticIds(input.cosmeticIds, ownedCatalog);
  const now = Date.now();
  const loadout: CosmeticLoadout = {
    id: `loadout-${now.toString(36)}-${Math.random().toString(36).slice(2, 6)}`,
    name: cleanName,
    skinId: input.skinId,
    capeId: input.capeId,
    cosmeticIds: verifiedCosmetics,
    createdAt: now,
    updatedAt: now,
  };
  loadouts = [loadout, ...loadouts].slice(0, MAX_LOADOUTS);
  try {
    window.localStorage.setItem(LOADOUTS_KEY, JSON.stringify(loadouts));
  } catch {
    /* ignore */
  }
  emit();
  return loadout;
}

export function deleteCosmeticLoadout(id: string): void {
  loadouts = loadouts.filter((l) => l.id !== id);
  try {
    window.localStorage.setItem(LOADOUTS_KEY, JSON.stringify(loadouts));
  } catch {
    /* ignore */
  }
  emit();
}

export function useFavoriteSkins(): string[] {
  return useSyncExternalStore(
    (cb) => {
      listeners.add(cb);
      return () => listeners.delete(cb);
    },
    () => favoriteSkinIds,
    () => [],
  );
}

export function useCosmeticLoadouts(): CosmeticLoadout[] {
  return useSyncExternalStore(
    (cb) => {
      listeners.add(cb);
      return () => listeners.delete(cb);
    },
    () => loadouts,
    () => [],
  );
}
