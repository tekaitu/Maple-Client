import { useSyncExternalStore } from "react";

export type HomeWidgetId =
  | "recentInstances"
  | "playPresets"
  | "quickJoin"
  | "recentServer"
  | "downloads"
  | "insights";

export type WidgetSize = "normal" | "wide";

export interface HomeWidgetConfig {
  id: HomeWidgetId;
  visible: boolean;
  size: WidgetSize;
}

export interface HomeLayoutPreset {
  id: string;
  name: string;
  widgets: HomeWidgetConfig[];
  savedAt: number;
}

export interface HomeLayoutState {
  widgets: HomeWidgetConfig[];
  savedLayouts: HomeLayoutPreset[];
}

export const HOME_WIDGET_META: Record<HomeWidgetId, { label: string; description: string }> = {
  recentInstances: {
    label: "Recent Instances",
    description: "Quick access to your recently played Minecraft installations.",
  },
  playPresets: {
    label: "Play Presets",
    description: "Saved PvP, Survival, Performance, and Recording launch presets.",
  },
  quickJoin: {
    label: "Quick Join",
    description: "Jump straight into your selected instance or browse versions.",
  },
  recentServer: {
    label: "Recent Server",
    description: "Reconnect to the last multiplayer server you joined.",
  },
  downloads: {
    label: "Background Task & Downloads",
    description: "Live game installation, Java setup, and download queue.",
  },
  insights: {
    label: "Gaming Insights & Milestones",
    description: "Your real playtime stats and earned Maple milestones.",
  },
};

/** Quick join and downloads start hidden: the launch console and the top bar already offer both. */
export const DEFAULT_HOME_WIDGETS: HomeWidgetConfig[] = [
  { id: "recentInstances", visible: true, size: "normal" },
  { id: "playPresets", visible: true, size: "normal" },
  { id: "recentServer", visible: true, size: "normal" },
  { id: "quickJoin", visible: false, size: "normal" },
  { id: "downloads", visible: false, size: "normal" },
  { id: "insights", visible: true, size: "normal" },
];

const STORAGE_KEY = "maple.homeLayout.v1";
const ALL_IDS = new Set<HomeWidgetId>(DEFAULT_HOME_WIDGETS.map((w) => w.id));
const PREVIOUS_DEFAULT_ORDER: HomeWidgetId[] = [
  "recentInstances",
  "playPresets",
  "quickJoin",
  "recentServer",
  "downloads",
  "insights",
];

function normalizeWidgets(raw: unknown, migrateDefaultOrder = false): HomeWidgetConfig[] {
  if (
    migrateDefaultOrder &&
    Array.isArray(raw) &&
    raw.length === PREVIOUS_DEFAULT_ORDER.length &&
    raw.every((item, index) => {
      if (!item || typeof item !== "object") return false;
      const widget = item as Record<string, unknown>;
      return widget.id === PREVIOUS_DEFAULT_ORDER[index] && widget.visible === true && widget.size === "normal";
    })
  ) {
    return DEFAULT_HOME_WIDGETS.map((widget) => ({ ...widget }));
  }

  const seen = new Set<HomeWidgetId>();
  const out: HomeWidgetConfig[] = [];
  if (Array.isArray(raw)) {
    for (const item of raw) {
      if (!item || typeof item !== "object") continue;
      const r = item as Record<string, unknown>;
      const id = r.id as HomeWidgetId;
      if (!ALL_IDS.has(id) || seen.has(id)) continue;
      seen.add(id);
      out.push({
        id,
        visible: typeof r.visible === "boolean" ? r.visible : true,
        size: r.size === "wide" ? "wide" : "normal",
      });
    }
  }
  for (const def of DEFAULT_HOME_WIDGETS) {
    if (!seen.has(def.id)) out.push({ ...def });
  }
  return out;
}

function loadState(): HomeLayoutState {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return { widgets: DEFAULT_HOME_WIDGETS.map((w) => ({ ...w })), savedLayouts: [] };
    const parsed = JSON.parse(raw) as Partial<HomeLayoutState>;
    const savedLayouts = Array.isArray(parsed.savedLayouts)
      ? parsed.savedLayouts
          .filter((l): l is HomeLayoutPreset => Boolean(l && typeof l.id === "string" && typeof l.name === "string"))
          .slice(0, 8)
          .map((l) => ({
            id: l.id,
            name: l.name.trim().slice(0, 36),
            widgets: normalizeWidgets(l.widgets),
            savedAt: typeof l.savedAt === "number" ? l.savedAt : Date.now(),
          }))
      : [];
    return { widgets: normalizeWidgets(parsed.widgets, true), savedLayouts };
  } catch {
    return { widgets: DEFAULT_HOME_WIDGETS.map((w) => ({ ...w })), savedLayouts: [] };
  }
}

let state: HomeLayoutState = loadState();
const listeners = new Set<() => void>();

function commit(next: HomeLayoutState): void {
  state = next;
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
  } catch {
    /* ignore storage failures */
  }
  listeners.forEach((l) => l());
}

export function getHomeLayout(): HomeLayoutState {
  return state;
}

export function toggleHomeWidget(id: HomeWidgetId): void {
  commit({
    ...state,
    widgets: state.widgets.map((w) => (w.id === id ? { ...w, visible: !w.visible } : w)),
  });
}

export function setHomeWidgetSize(id: HomeWidgetId, size: WidgetSize): void {
  commit({
    ...state,
    widgets: state.widgets.map((w) => (w.id === id ? { ...w, size } : w)),
  });
}

export function moveHomeWidget(id: HomeWidgetId, direction: "up" | "down"): void {
  const idx = state.widgets.findIndex((w) => w.id === id);
  if (idx < 0) return;
  const target = direction === "up" ? idx - 1 : idx + 1;
  if (target < 0 || target >= state.widgets.length) return;
  const copy = [...state.widgets];
  const [item] = copy.splice(idx, 1);
  copy.splice(target, 0, item);
  commit({ ...state, widgets: copy });
}

export function saveNamedHomeLayout(name: string): HomeLayoutPreset | null {
  const clean = name.trim().slice(0, 36);
  if (!clean) return null;
  const preset: HomeLayoutPreset = {
    id: `layout-${Date.now().toString(36)}`,
    name: clean,
    widgets: state.widgets.map((w) => ({ ...w })),
    savedAt: Date.now(),
  };
  commit({ ...state, savedLayouts: [preset, ...state.savedLayouts].slice(0, 8) });
  return preset;
}

export function applyNamedHomeLayout(id: string): void {
  const found = state.savedLayouts.find((l) => l.id === id);
  if (!found) return;
  commit({ ...state, widgets: found.widgets.map((w) => ({ ...w })) });
}

export function deleteNamedHomeLayout(id: string): void {
  commit({ ...state, savedLayouts: state.savedLayouts.filter((l) => l.id !== id) });
}

export function resetHomeLayout(): void {
  commit({ ...state, widgets: DEFAULT_HOME_WIDGETS.map((w) => ({ ...w })) });
}

export function useHomeLayout(): HomeLayoutState {
  return useSyncExternalStore(
    (cb) => {
      listeners.add(cb);
      return () => listeners.delete(cb);
    },
    getHomeLayout,
    () => ({ widgets: DEFAULT_HOME_WIDGETS, savedLayouts: [] }),
  );
}
