/**
 * The launcher's looks, aligned with the Maple Client website palette and linked
 * via `maple_theme_v1` + URL sync so website and launcher themes stay paired.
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

export const BRAND_ORANGE = "#e25303";
export const WEBSITE_ORIGIN = "https://mapleclient.net";

export const THEMES: readonly ThemeInfo[] = [
  {
    id: "classic",
    label: "Classic",
    blurb: "Maple obsidian (#0D0D0F), crisp dark panels and burnt maple orange",
    swatch: ["#0d0d0f", "#16161a", "#202026"],
    accent: "#e25303",
  },
  {
    id: "colorful",
    label: "Colorful",
    blurb: "Bright Minecraft key art behind translucent obsidian panels and maple orange",
    swatch: ["#111013", "#1d191c", "#292224"],
    accent: "#ff7a45",
  },
  {
    id: "light",
    label: "Light",
    blurb: "Maple cream (#FFF3EC), crisp white cards and slate ink from mapleclient.net",
    swatch: ["#fff3ec", "#ffffff", "#ffe8da"],
    accent: "#e25303",
  },
];

/** The two themes the first-launch screen offers, in order. */
export const WELCOME_THEMES = THEMES.filter((t) => t.id !== "light");

export type ThemeId = ThemeInfo["id"];
export type WebsiteThemeMode = "dark" | "light";

export const DEFAULT_THEME: ThemeId = "classic";

const THEME_KEY = "unlimited.theme";
export const WEBSITE_THEME_KEY = "maple_theme_v1";
const THEME_LINK_KEY = "maple.themeLink";
const DARK_VARIANT_KEY = "maple.darkThemeVariant";
const SYNC_CHANNEL = "maple-theme-sync";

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

function readPreferredDarkVariant(): "classic" | "colorful" {
  return read(DARK_VARIANT_KEY) === "colorful" ? "colorful" : "classic";
}

export function isWebsiteThemeLinked(): boolean {
  return read(THEME_LINK_KEY) !== "off";
}

export function setWebsiteThemeLinked(linked: boolean) {
  write(THEME_LINK_KEY, linked ? "on" : "off");
  if (linked) {
    const current = getTheme();
    write(WEBSITE_THEME_KEY, current === "light" ? "light" : "dark");
    broadcastTheme(current);
  }
  listeners.forEach((listener) => listener());
}

export function getWebsiteThemeMode(theme: ThemeId = getTheme()): WebsiteThemeMode {
  return theme === "light" ? "light" : "dark";
}

/** Parses a website URL, query string, or plain keyword (`dark` / `light`) into a website theme mode. */
export function parseThemeLinkInput(raw: string): WebsiteThemeMode | null {
  const trimmed = raw.trim();
  if (!trimmed) return null;
  const lower = trimmed.toLowerCase();
  if (lower === "dark" || lower === "light") return lower;
  try {
    const url = new URL(trimmed.startsWith("http") ? trimmed : `https://mapleclient.net/${trimmed.replace(/^\/+/, "")}`);
    const q = (url.searchParams.get("theme") ?? url.searchParams.get("maple_theme") ?? "").toLowerCase();
    if (q === "dark" || q === "light") return q;
    if (url.hash) {
      const hashParams = new URLSearchParams(url.hash.replace(/^#/, ""));
      const h = (hashParams.get("theme") ?? hashParams.get("maple_theme") ?? "").toLowerCase();
      if (h === "dark" || h === "light") return h;
    }
  } catch {
    /* not a full URL; check query fragments below */
  }
  const match = lower.match(/(?:^|[?&#])(?:theme|maple_theme)=(dark|light)(?:$|[&#])/);
  return match ? (match[1] as WebsiteThemeMode) : null;
}

export function getLinkedWebsiteUrl(baseUrl = WEBSITE_ORIGIN): string {
  const mode = getWebsiteThemeMode();
  try {
    const url = new URL(baseUrl);
    url.searchParams.set("theme", mode);
    url.searchParams.set("maple_theme", mode);
    return url.toString();
  } catch {
    return `${WEBSITE_ORIGIN}/?theme=${mode}&maple_theme=${mode}`;
  }
}

type ThemeListener = () => void;
const listeners = new Set<ThemeListener>();

let syncChannel: BroadcastChannel | null = null;
function getChannel(): BroadcastChannel | null {
  if (typeof BroadcastChannel === "undefined") return null;
  if (!syncChannel) {
    try {
      syncChannel = new BroadcastChannel(SYNC_CHANNEL);
    } catch {
      return null;
    }
  }
  return syncChannel;
}

function broadcastTheme(theme: ThemeId) {
  const channel = getChannel();
  if (!channel) return;
  try {
    channel.postMessage({
      type: "maple-theme",
      theme,
      websiteTheme: theme === "light" ? "light" : "dark",
    });
  } catch {
    /* ignore cross-window channel errors */
  }
}

/** Notified whenever the look changes, so views that depend on it can redraw. */
export function subscribeTheme(listener: ThemeListener): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

/** Anything an older build saved (Dark, Ocean, Forest, …) becomes Classic. */
export function getTheme(): ThemeId {
  const saved = read(THEME_KEY);
  if (saved === "light" || saved === "colorful") return saved;
  if (saved === "classic") return "classic";
  if (saved === null && isWebsiteThemeLinked()) {
    const webSaved = read(WEBSITE_THEME_KEY);
    if (webSaved === "light") return "light";
    if (webSaved === "dark") return readPreferredDarkVariant();
  }
  return DEFAULT_THEME;
}

/** False until the player has chosen, linked from the website, or an older build has saved a look. */
export function hasThemeChoice(): boolean {
  if (read(THEME_KEY) !== null) return true;
  if (isWebsiteThemeLinked()) {
    const webSaved = read(WEBSITE_THEME_KEY);
    if (webSaved === "light" || webSaved === "dark") return true;
  }
  return false;
}

function apply(theme: ThemeId) {
  const root = document.documentElement;
  root.dataset.theme = theme;
  delete root.dataset.accent;
  root.style.colorScheme = theme === "light" ? "light" : "dark";
  root.classList.toggle("dark", theme !== "light");
  listeners.forEach((listener) => listener());
}

export function setTheme(id: ThemeId) {
  if (!THEMES.some((t) => t.id === id)) return;
  write(THEME_KEY, id);
  if (id === "classic" || id === "colorful") {
    write(DARK_VARIANT_KEY, id);
  }
  if (isWebsiteThemeLinked()) {
    write(WEBSITE_THEME_KEY, id === "light" ? "light" : "dark");
    broadcastTheme(id);
  }
  apply(id);
}

export function applyWebsiteTheme(mode: WebsiteThemeMode) {
  write(WEBSITE_THEME_KEY, mode);
  const target: ThemeId = mode === "light" ? "light" : readPreferredDarkVariant();
  write(THEME_KEY, target);
  if (isWebsiteThemeLinked()) {
    broadcastTheme(target);
  }
  apply(target);
}

let listenersBound = false;
function bindSyncListeners() {
  if (listenersBound || typeof window === "undefined") return;
  listenersBound = true;

  window.addEventListener("storage", (e) => {
    if (e.key === THEME_KEY) {
      apply(getTheme());
    } else if (e.key === WEBSITE_THEME_KEY && isWebsiteThemeLinked()) {
      if (e.newValue === "light" || e.newValue === "dark") {
        const next: ThemeId = e.newValue === "light" ? "light" : readPreferredDarkVariant();
        write(THEME_KEY, next);
        apply(next);
      }
    } else if (e.key === THEME_LINK_KEY) {
      listeners.forEach((listener) => listener());
    }
  });

  const channel = getChannel();
  if (channel) {
    channel.addEventListener("message", (event) => {
      if (!isWebsiteThemeLinked()) return;
      const msg = event.data as { type?: string; theme?: ThemeId; websiteTheme?: WebsiteThemeMode } | null;
      if (!msg || msg.type !== "maple-theme") return;
      if (msg.theme && THEMES.some((t) => t.id === msg.theme)) {
        write(THEME_KEY, msg.theme);
        apply(msg.theme);
      } else if (msg.websiteTheme === "light" || msg.websiteTheme === "dark") {
        const next: ThemeId = msg.websiteTheme === "light" ? "light" : readPreferredDarkVariant();
        write(THEME_KEY, next);
        apply(next);
      }
    });
  }
}

/** Call once before the first render so the window never flashes the wrong colours. */
export function initTheme() {
  bindSyncListeners();
  if (typeof window !== "undefined" && isWebsiteThemeLinked()) {
    try {
      const params = new URLSearchParams(window.location.search);
      const urlTheme = params.get("theme") ?? params.get("maple_theme");
      if (urlTheme === "light" || urlTheme === "dark") {
        applyWebsiteTheme(urlTheme);
        return;
      }
      if (window.location.hash) {
        const hashParams = new URLSearchParams(window.location.hash.replace(/^#/, ""));
        const hashTheme = hashParams.get("theme") ?? hashParams.get("maple_theme");
        if (hashTheme === "light" || hashTheme === "dark") {
          applyWebsiteTheme(hashTheme);
          return;
        }
      }
    } catch {
      /* ignore URL parsing issues */
    }
  }
  apply(getTheme());
}
