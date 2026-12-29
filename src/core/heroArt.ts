import { useSyncExternalStore } from "react";
import { versionArt } from "./art";

/** The picture behind the launch console: the version's own art, a fixed one, or none. */
export type HeroArtChoice = "auto" | "plain" | "1.21" | "1.20" | "1.19" | "1.18" | "1.16" | "1.12" | "1.8";

export const HERO_ART_CHOICES: readonly HeroArtChoice[] = [
  "auto", "1.21", "1.20", "1.19", "1.18", "1.16", "1.12", "1.8", "plain",
];

const KEY = "maple.heroArt.v1";
const listeners = new Set<() => void>();

function read(): HeroArtChoice {
  try {
    const saved = window.localStorage.getItem(KEY) as HeroArtChoice | null;
    if (saved && HERO_ART_CHOICES.includes(saved)) return saved;
  } catch {
    /* the default is fine */
  }
  return "auto";
}

let choice = read();

export function setHeroArt(next: HeroArtChoice): void {
  choice = next;
  try {
    window.localStorage.setItem(KEY, next);
  } catch {
    /* remembered when possible */
  }
  listeners.forEach((listener) => listener());
}

export function useHeroArt(): HeroArtChoice {
  return useSyncExternalStore(
    (listener) => {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    () => choice,
  );
}

export function heroArtSrc(art: HeroArtChoice, version: string): string | null {
  if (art === "plain") return null;
  return versionArt(art === "auto" ? version : art);
}
