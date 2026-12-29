import { insideTauri } from "./windowFrame";

/**
 * The Website's light/dark palettes are the launcher defaults. Colorful remains
 * an optional Forest palette for players who prefer the older botanical look.
 *
 * The first-launch chooser offers Website Light and Dark; Forest stays in Settings.
 */

export interface ThemeInfo {
  id: "classic" | "colorful" | "light";
  label: string;
  blurb: string;
  /** Preview colours: page, card, raised card. */
  swatch: [string, string, string];
  /** Accent used for the preview's button. */
  accent: string;
}

export const BRAND_ORANGE = "#E25303";

export const THEMES: readonly ThemeInfo[] = [
  {
    id: "light",
    label: "Light",
    blurb: "Website cream canvas, white surfaces, dark ink, and Maple orange actions",
    swatch: ["#FFF3EC", "#FFF8F4", "#FFFFFF"],
    accent: BRAND_ORANGE,
  },
  {
    id: "classic",
    label: "Dark",
    blurb: "Website warm charcoal surfaces, soft ivory type, and muted ember accents",
    swatch: ["#0D0D0F", "#19191D", "#202024"],
    accent: "#C65A24",
  },
  {
    id: "colorful",
    label: "Colorful",
    blurb: "Optional forest surfaces with the Maple orange brand accent",
    swatch: ["#0F1613", "#1B2822", "#23332B"],
    accent: BRAND_ORANGE,
  },
];

/** Website defaults first, with Forest remaining available in Settings. */
export const WELCOME_THEMES = THEMES.filter((t) => t.id !== "colorful");

export type ThemeId = ThemeInfo["id"];

export const DEFAULT_THEME: ThemeId = "light";

const THEME_KEY = "unlimited.theme";

function read(key: string): string | null {
  try {
    return window.localStorage.getItem(key);
  } catch {
    return null;
  }
}
function write(key: string, value: string) {
  try {
    window.localStorage.setItem(key, value);
  } catch {
    /* the look is remembered when possible, never required */
  }
}

type ThemeListener = () => void;
const listeners = new Set<ThemeListener>();

/** Notified whenever the look changes, so views that depend on it can redraw. */
export function subscribeTheme(listener: ThemeListener): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

/** Legacy unrecognized values fall back to the Website's light default. */
export function getTheme(): ThemeId {
  const saved = read(THEME_KEY);
  if (saved === "classic" || saved === "light" || saved === "colorful") return saved;
  return DEFAULT_THEME;
}

/** False until the player has chosen or an older build has saved a look. */
export function hasThemeChoice(): boolean {
  return read(THEME_KEY) !== null;
}

function apply(theme: ThemeId) {
  const root = document.documentElement;
  root.dataset.theme = theme;
  delete root.dataset.accent;
  root.style.colorScheme = theme === "light" ? "light" : "dark";
  applyWindowBackground(theme);
  listeners.forEach((listener) => listener());
}

export function setTheme(id: ThemeId) {
  if (!THEMES.some((t) => t.id === id)) return;
  write(THEME_KEY, id);
  apply(id);
}

/** Returns the hex accent colour associated with the active (or specified) launcher theme. */
export function getLauncherThemeAccent(theme: ThemeId = getTheme()): string {
  return THEMES.find((t) => t.id === theme)?.accent ?? BRAND_ORANGE;
}

/** Native WebView surface colour used before the frontend has painted. */
export function getLauncherWindowBackground(theme: ThemeId = getTheme()): string {
  return THEMES.find((t) => t.id === theme)?.swatch[0] ?? THEMES[0].swatch[0];
}

function applyWindowBackground(theme: ThemeId) {
  if (!insideTauri()) return;
  const color = getLauncherWindowBackground(theme);
  void import("@tauri-apps/api/window")
    .then(({ getCurrentWindow }) => getCurrentWindow().setBackgroundColor(color))
    .catch((error: unknown) => {
      console.warn("Could not update the Maple window background for the active theme.", error);
    });
}

/** Call once before the first render so the window never flashes the wrong colours. */
export function initTheme() {
  apply(getTheme());
}
