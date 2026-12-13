/**
 * The launcher's looks and customizable accent color.
 *
 * - Default Maple (`classic`): Warm obsidian graphite with restrained Maple orange (#E25303).
 * - Dark (`dark`): Deep neutral obsidian inspired by Lunar and Feather clients.
 * - Colorful (`colorful`): Deep botanical forest backdrop with crisp surface depth.
 * - Light (`light`): Warm parchment surface palette.
 */

export interface ThemeInfo {
  id: "classic" | "dark" | "colorful" | "light";
  label: string;
  blurb: string;
  /** Preview colours: page, card, raised card. */
  swatch: [string, string, string];
  /** Accent used for the preview's button. */
  accent: string;
}

export const BRAND_ORANGE = "#e25303";
export const DEFAULT_ACCENT = "#e25303";

export interface AccentPreset {
  id: string;
  label: string;
  hex: string;
}

export const ACCENT_PRESETS: readonly AccentPreset[] = [
  { id: "maple", label: "Maple Orange", hex: "#e25303" },
  { id: "crimson", label: "Crimson", hex: "#ef4444" },
  { id: "azure", label: "Azure", hex: "#3b82f6" },
  { id: "emerald", label: "Emerald", hex: "#22c55e" },
  { id: "violet", label: "Violet", hex: "#a855f7" },
  { id: "gold", label: "Gold", hex: "#f59e0b" },
  { id: "magenta", label: "Magenta", hex: "#ec4899" },
  { id: "cyan", label: "Cyan", hex: "#06b6d4" },
];

export const THEMES: readonly ThemeInfo[] = [
  {
    id: "classic",
    label: "Default Maple",
    blurb: "Refined obsidian surfaces (#101214 / #15181b), warm ink, and balanced Maple accents",
    swatch: ["#101214", "#15181b", "#1c2025"],
    accent: "#e25303",
  },
  {
    id: "dark",
    label: "Dark",
    blurb: "Deep neutral obsidian (#0b0d10 / #101318) with crisp hairline cards and high-contrast typography",
    swatch: ["#0b0d10", "#101318", "#171b22"],
    accent: "#e25303",
  },
  {
    id: "colorful",
    label: "Colorful",
    blurb: "Deep botanical surfaces with warm forest greens and dynamic accent highlights",
    swatch: ["#0f1613", "#1b2822", "#23332b"],
    accent: "#e25303",
  },
  {
    id: "light",
    label: "Light",
    blurb: "Warm parchment shell (#eae5dc / #f7f4ed), crisp ivory cards, and clean contrast",
    swatch: ["#eae5dc", "#f7f4ed", "#fffdf9"],
    accent: "#e25303",
  },
];

/** Themes presented prominently on first launch. */
export const WELCOME_THEMES = THEMES.filter((t) => t.id !== "light");

export type ThemeId = ThemeInfo["id"];

export const DEFAULT_THEME: ThemeId = "classic";

const THEME_KEY = "unlimited.theme";
const ACCENT_KEY = "maple.accent";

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
function remove(key: string) {
  try {
    window.localStorage.removeItem(key);
  } catch {
    /* ignore */
  }
}

export function normalizeHexColor(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const trimmed = raw.trim().replace(/^#/, "");
  if (/^[0-9a-fA-F]{6}$/.test(trimmed)) {
    return `#${trimmed.toLowerCase()}`;
  }
  if (/^[0-9a-fA-F]{3}$/.test(trimmed)) {
    const expanded = trimmed
      .split("")
      .map((ch) => ch + ch)
      .join("");
    return `#${expanded.toLowerCase()}`;
  }
  return null;
}

function hexToRgb(hex: string): [number, number, number] {
  const clean = normalizeHexColor(hex) ?? DEFAULT_ACCENT;
  const n = parseInt(clean.slice(1), 16);
  return [(n >> 16) & 255, (n >> 8) & 255, n & 255];
}

function mixRgb(
  [r1, g1, b1]: [number, number, number],
  [r2, g2, b2]: [number, number, number],
  t: number,
): string {
  const mix = (a: number, b: number) => Math.round(a + (b - a) * t);
  const toHex = (v: number) => Math.max(0, Math.min(255, v)).toString(16).padStart(2, "0");
  return `#${toHex(mix(r1, r2))}${toHex(mix(g1, g2))}${toHex(mix(b1, b2))}`;
}

function relativeLuminance([r, g, b]: [number, number, number]): number {
  const channel = (c: number) => {
    const s = c / 255;
    return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
  };
  return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b);
}

type ThemeListener = () => void;
const listeners = new Set<ThemeListener>();

/** Notified whenever the look or accent changes, so views that depend on it can redraw. */
export function subscribeTheme(listener: ThemeListener): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

export function getTheme(): ThemeId {
  const saved = read(THEME_KEY);
  if (saved === "dark" || saved === "light" || saved === "colorful") return saved;
  return DEFAULT_THEME;
}

export function getAccentColor(): string {
  return normalizeHexColor(read(ACCENT_KEY)) ?? DEFAULT_ACCENT;
}

/** False until the player has chosen or an older build has saved a look. */
export function hasThemeChoice(): boolean {
  return read(THEME_KEY) !== null;
}

function syncNativeAppearance(theme: ThemeId, accent: string) {
  if (typeof window === "undefined" || !("__TAURI_INTERNALS__" in window)) return;
  void import("@tauri-apps/api/core")
    .then(({ invoke }) => invoke("set_launcher_appearance", { theme, accent }))
    .catch(() => {});
}

function apply(theme: ThemeId, accent: string) {
  const root = document.documentElement;
  root.dataset.theme = theme;
  root.dataset.accent = accent;
  root.style.colorScheme = theme === "light" ? "light" : "dark";

  const rgb = hexToRgb(accent);
  const strong = mixRgb(rgb, [0, 0, 0], 0.24);
  const bright = mixRgb(rgb, [255, 255, 255], 0.18);
  const softText = theme === "light" ? mixRgb(rgb, [0, 0, 0], 0.22) : mixRgb(rgb, [255, 255, 255], 0.42);
  const onAccent = relativeLuminance(rgb) > 0.46 ? "#111312" : "#ffffff";

  root.style.setProperty("--maple", accent);
  root.style.setProperty("--maple-dark", strong);
  root.style.setProperty("--brand", accent);
  root.style.setProperty("--accent", accent);
  root.style.setProperty("--accent-strong", strong);
  root.style.setProperty("--accent-bright", bright);
  root.style.setProperty("--accent-soft-text", softText);
  root.style.setProperty("--accent-2", softText);
  root.style.setProperty("--accent-3", bright);
  root.style.setProperty("--accent-rgb", `${rgb[0]} ${rgb[1]} ${rgb[2]}`);
  root.style.setProperty("--accent-soft", `rgb(${rgb[0]} ${rgb[1]} ${rgb[2]} / ${theme === "light" ? 0.12 : 0.15})`);
  root.style.setProperty("--focus", `0 0 0 3px rgb(${rgb[0]} ${rgb[1]} ${rgb[2]} / 0.24)`);
  root.style.setProperty("--depth-edge-hover", `rgb(${rgb[0]} ${rgb[1]} ${rgb[2]} / 0.36)`);
  root.style.setProperty("--on-accent", onAccent);
  root.style.setProperty("--sky-glow", theme === "light" ? "#ffffff" : accent);

  syncNativeAppearance(theme, accent);
  listeners.forEach((listener) => listener());
}

export function setTheme(id: ThemeId) {
  if (!THEMES.some((t) => t.id === id)) return;
  write(THEME_KEY, id);
  apply(id, getAccentColor());
}

export function setAccentColor(hex: string): boolean {
  const normalized = normalizeHexColor(hex);
  if (!normalized) return false;
  write(ACCENT_KEY, normalized);
  apply(getTheme(), normalized);
  return true;
}

export function resetAccentColor() {
  remove(ACCENT_KEY);
  apply(getTheme(), DEFAULT_ACCENT);
}

/** Call once before the first render so the window never flashes the wrong colours. */
export function initTheme() {
  apply(getTheme(), getAccentColor());
}
