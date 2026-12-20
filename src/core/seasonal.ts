import { useSyncExternalStore } from "react";

export type SeasonalPreference = "auto" | "none" | "winter" | "halloween" | "summer";
export type ActiveSeason = "none" | "winter" | "halloween" | "summer";

const STORAGE_KEY = "maple.seasonal.preference";
const VALID = new Set<SeasonalPreference>(["auto", "none", "winter", "halloween", "summer"]);

export interface SeasonMeta {
  id: ActiveSeason;
  label: string;
  description: string;
  accentTint: string;
}

export const SEASON_META: Record<SeasonalPreference, { label: string; description: string }> = {
  auto: {
    label: "Auto (by date)",
    description: "Shows subtle seasonal accents for Winter, Halloween, and Summer automatically.",
  },
  none: {
    label: "Off (Classic Maple)",
    description: "Keep the clean default Maple Client look year-round.",
  },
  winter: {
    label: "Winter Frost",
    description: "Crisp frost along the top chrome and calm winter highlights.",
  },
  halloween: {
    label: "Autumn & Halloween",
    description: "Warm ember atmosphere inspired by autumn nights.",
  },
  summer: {
    label: "Summer Solstice",
    description: "Light golden glow with subtle warm horizon accents.",
  },
};

export function resolveActiveSeason(pref: SeasonalPreference, now: Date = new Date()): ActiveSeason {
  if (pref !== "auto") return pref;
  const month = now.getMonth(); // 0-indexed: 0 = Jan, 9 = Oct, 11 = Dec
  const day = now.getDate();
  if (month === 11 || month === 0) return "winter";
  if (month === 9 && day >= 15) return "halloween";
  if (month === 5 || month === 6 || month === 7) return "summer";
  return "none";
}

function readStored(): SeasonalPreference {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY) as SeasonalPreference | null;
    if (raw && VALID.has(raw)) return raw;
  } catch {
    /* ignore storage failures */
  }
  return "auto";
}

let currentPref: SeasonalPreference = readStored();
const listeners = new Set<() => void>();

export function getSeasonalPreference(): SeasonalPreference {
  return currentPref;
}

export function setSeasonalPreference(next: SeasonalPreference): void {
  if (!VALID.has(next)) return;
  currentPref = next;
  try {
    window.localStorage.setItem(STORAGE_KEY, next);
  } catch {
    /* ignore storage failures */
  }
  listeners.forEach((l) => l());
}

export function subscribeSeasonalPreference(cb: () => void): () => void {
  listeners.add(cb);
  return () => listeners.delete(cb);
}

export function useSeasonalExperience(): {
  preference: SeasonalPreference;
  activeSeason: ActiveSeason;
  setPreference: (next: SeasonalPreference) => void;
} {
  const preference = useSyncExternalStore(
    subscribeSeasonalPreference,
    getSeasonalPreference,
    () => "auto" as SeasonalPreference,
  );
  return {
    preference,
    activeSeason: resolveActiveSeason(preference),
    setPreference: setSeasonalPreference,
  };
}
