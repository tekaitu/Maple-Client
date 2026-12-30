import { useSyncExternalStore } from "react";
import { GridEngine, sameLayout, type GridItem, type SizeRule } from "./gridLayout";

/** The widgets under the Play area. The Play area itself is not one of them: it has a fixed place. */
export const HOME_WIDGETS = {
  servers: { size: { w: 8, h: 6 }, rule: { minW: 4, minH: 4, maxW: 12, maxH: 12 }, shown: true },
  friends: { size: { w: 4, h: 14 }, rule: { minW: 3, minH: 5, maxW: 6, maxH: 20 }, shown: true },
  news: { size: { w: 8, h: 8 }, rule: { minW: 4, minH: 5, maxW: 12, maxH: 12 }, shown: true },
  instances: { size: { w: 4, h: 7 }, rule: { minW: 4, minH: 4, maxW: 12, maxH: 14 }, shown: true },
  presets: { size: { w: 4, h: 7 }, rule: { minW: 4, minH: 4, maxW: 12, maxH: 14 }, shown: true },
  activity: { size: { w: 4, h: 7 }, rule: { minW: 3, minH: 5, maxW: 12, maxH: 9 }, shown: true },
  shortcuts: { size: { w: 4, h: 5 }, rule: { minW: 3, minH: 4, maxW: 12, maxH: 7 }, shown: false },
  downloads: { size: { w: 4, h: 4 }, rule: { minW: 4, minH: 4, maxW: 12, maxH: 6 }, shown: false },
} as const satisfies Record<string, { size: { w: number; h: number }; rule: SizeRule; shown: boolean }>;

export type HomeWidgetId = keyof typeof HOME_WIDGETS;
export type HomeItem = GridItem<HomeWidgetId>;

export const HOME_WIDGET_IDS = Object.keys(HOME_WIDGETS) as HomeWidgetId[];
export const homeGrid = new GridEngine<HomeWidgetId>(12, (id) => HOME_WIDGETS[id].rule);

const place = (id: HomeWidgetId, x: number, y: number): HomeItem => ({ id, x, y, ...HOME_WIDGETS[id].size });

export const DEFAULT_HOME_ITEMS: readonly HomeItem[] = homeGrid.settle([
  place("servers", 0, 0),
  place("friends", 8, 0),
  place("news", 0, 6),
  place("instances", 0, 14),
  place("presets", 4, 14),
  place("activity", 8, 14),
]);

export interface HomeLayoutPreset {
  id: string;
  name: string;
  items: HomeItem[];
}

export interface HomeLayoutState {
  items: HomeItem[];
  /** Size of the widgets that are hidden, so they come back the way they left. */
  hiddenSizes: Partial<Record<HomeWidgetId, { w: number; h: number }>>;
  savedLayouts: HomeLayoutPreset[];
}

const STORAGE_KEY = "maple.homeLayout.v2";
const OLD_STORAGE_KEY = "maple.homeLayout.v1";
export const MAX_SAVED_LAYOUTS = 8;
const MAX_NAME = 36;

const isRecord = (value: unknown): value is Record<string, unknown> => typeof value === "object" && value !== null;
const isWidget = (id: unknown): id is HomeWidgetId => typeof id === "string" && Object.prototype.hasOwnProperty.call(HOME_WIDGETS, id);

/** Keeps every widget this version knows. Unknown ones, from a newer version or taken out since, are left out. */
function readItems(raw: unknown): HomeItem[] | null {
  if (!Array.isArray(raw)) return null;
  const items = raw.flatMap((item): HomeItem[] => {
    if (!isRecord(item) || !isWidget(item.id)) return [];
    return [{ id: item.id, x: Number(item.x), y: Number(item.y), w: Number(item.w), h: Number(item.h) }];
  });
  return homeGrid.settle(items);
}

/** Widgets that came with an update join the player's layout below what is there, if they are shown by default. */
function withNewWidgets(items: HomeItem[], known: unknown): HomeItem[] {
  if (!Array.isArray(known)) return items;
  const added = HOME_WIDGET_IDS.filter((id) => !known.includes(id) && HOME_WIDGETS[id].shown);
  return added.reduce((layout, id) => homeGrid.add(layout, id, HOME_WIDGETS[id].size), items);
}

const OLD_NAMES: Record<string, HomeWidgetId> = {
  recentInstances: "instances",
  playPresets: "presets",
  quickJoin: "shortcuts",
  recentServer: "servers",
  downloads: "downloads",
  insights: "activity",
};

/**
 * Up to version 0.4 a layout was a list: what is shown, in which order, and which widgets are wide. Friends and News had no
 * entry because they could not be hidden. What the player had chosen becomes the same choice on the board.
 */
function fromOldList(raw: unknown): HomeItem[] | null {
  if (!Array.isArray(raw)) return null;
  const list = raw.filter(isRecord).flatMap((entry) => {
    const id = OLD_NAMES[String(entry.id)];
    return id ? [{ id, visible: entry.visible !== false, wide: entry.size === "wide" }] : [];
  });
  if (list.length === 0) return null;
  const hidden = new Set(list.filter((entry) => !entry.visible).map((entry) => entry.id));
  const movable: HomeWidgetId[] = ["instances", "presets", "shortcuts", "downloads"];
  const order = list.filter((entry) => movable.includes(entry.id) && entry.visible);
  // An early version showed everything. Nobody chose that, so it counts as untouched too.
  const everything = raw.length === 6 && list.length === 6 && list.every((entry) => entry.visible && !entry.wide) && String(raw[1]?.id) === "playPresets" && String(raw[2]?.id) === "quickJoin";
  if (everything) return [...DEFAULT_HOME_ITEMS];
  const untouched = order.map((entry) => entry.id).join() === "instances,presets" && !order.some((entry) => entry.wide);
  if (untouched) return homeGrid.settle(DEFAULT_HOME_ITEMS.filter((item) => !hidden.has(item.id)));

  let items = homeGrid.settle(DEFAULT_HOME_ITEMS.filter((item) => !movable.includes(item.id) && item.id !== "activity" && !hidden.has(item.id)));
  let x = 0;
  let y = homeGrid.rows(items);
  for (const { id, wide } of [...order, ...(hidden.has("activity") ? [] : [{ id: "activity" as const, wide: false }])]) {
    const size = { ...HOME_WIDGETS[id].size, w: wide ? 12 : 4 };
    if (x + size.w > 12) {
      x = 0;
      y = homeGrid.rows(items);
    }
    items = homeGrid.settle([...items, { id, x, y, ...size }]);
    x += size.w;
  }
  return items;
}

function readLayouts(raw: unknown, read: (value: Record<string, unknown>) => HomeItem[] | null): HomeLayoutPreset[] {
  if (!Array.isArray(raw)) return [];
  return raw
    .flatMap((saved): HomeLayoutPreset[] => {
      if (!isRecord(saved) || typeof saved.id !== "string" || typeof saved.name !== "string") return [];
      const items = read(saved);
      const name = saved.name.trim().slice(0, MAX_NAME);
      return items && name ? [{ id: saved.id, name, items }] : [];
    })
    .slice(0, MAX_SAVED_LAYOUTS);
}

function parse(key: string): Record<string, unknown> | null {
  try {
    const parsed: unknown = JSON.parse(window.localStorage.getItem(key) ?? "null");
    return isRecord(parsed) ? parsed : null;
  } catch {
    return null;
  }
}

function loadState(): HomeLayoutState {
  const saved = parse(STORAGE_KEY);
  const items = saved && readItems(saved.items);
  if (saved && items) {
    const sizes = isRecord(saved.hiddenSizes) ? saved.hiddenSizes : {};
    return {
      items: withNewWidgets(items, saved.known),
      hiddenSizes: Object.fromEntries(
        Object.entries(sizes).filter(([id, size]) => isWidget(id) && isRecord(size) && Number(size.w) > 0 && Number(size.h) > 0),
      ),
      savedLayouts: readLayouts(saved.savedLayouts, (layout) => readItems(layout.items)),
    };
  }
  // The old entry stays where it is, so going back to an older version finds its own layout.
  const old = parse(OLD_STORAGE_KEY);
  return {
    items: (old && fromOldList(old.widgets)) ?? [...DEFAULT_HOME_ITEMS],
    hiddenSizes: {},
    savedLayouts: old ? readLayouts(old.savedLayouts, (layout) => fromOldList(layout.widgets)) : [],
  };
}

let state = loadState();
let history: HomeLayoutState[] = [];
const listeners = new Set<() => void>();

function show(next: HomeLayoutState): void {
  state = next;
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify({ ...state, known: HOME_WIDGET_IDS }));
  } catch {
    /* the layout still holds until the launcher closes */
  }
  listeners.forEach((listener) => listener());
}

function change(items: HomeItem[], hiddenSizes = state.hiddenSizes): void {
  if (sameLayout(items, state.items)) return;
  history = [...history.slice(-29), state];
  show({ ...state, items, hiddenSizes });
}

export const getHomeLayout = (): HomeLayoutState => state;

export const setHomeItems = (items: HomeItem[]): void => change(homeGrid.settle(items));

export function hideHomeWidget(id: HomeWidgetId): void {
  const item = state.items.find((candidate) => candidate.id === id);
  if (item) change(homeGrid.remove(state.items, id), { ...state.hiddenSizes, [id]: { w: item.w, h: item.h } });
}

export function showHomeWidget(id: HomeWidgetId): void {
  change(homeGrid.add(state.items, id, state.hiddenSizes[id] ?? HOME_WIDGETS[id].size));
}

export const resetHomeLayout = (): void => change([...DEFAULT_HOME_ITEMS]);

export const canUndoHomeLayout = (): boolean => history.length > 0;

export function undoHomeLayout(): void {
  const previous = history[history.length - 1];
  if (!previous) return;
  history = history.slice(0, -1);
  // Saved layouts are not part of an arrangement: undoing never deletes or brings back one.
  show({ ...previous, savedLayouts: state.savedLayouts });
}

/** Undo reaches back to when editing began. */
export function forgetHomeHistory(): void {
  history = [];
  listeners.forEach((listener) => listener());
}

/** Saves the arrangement under a name. The same name again replaces that layout. */
export function saveNamedHomeLayout(name: string): HomeLayoutPreset | null {
  const clean = name.trim().slice(0, MAX_NAME);
  if (!clean) return null;
  const existing = state.savedLayouts.find((layout) => layout.name.toLowerCase() === clean.toLowerCase());
  const preset: HomeLayoutPreset = {
    id: existing?.id ?? `layout-${Date.now().toString(36)}`,
    name: clean,
    items: state.items.map((item) => ({ ...item })),
  };
  const others = state.savedLayouts.filter((layout) => layout !== existing);
  if (others.length >= MAX_SAVED_LAYOUTS) return null;
  show({ ...state, savedLayouts: [preset, ...others] });
  return preset;
}

export function applyNamedHomeLayout(id: string): void {
  const found = state.savedLayouts.find((layout) => layout.id === id);
  if (found) change(found.items.map((item) => ({ ...item })));
}

export function deleteNamedHomeLayout(id: string): void {
  show({ ...state, savedLayouts: state.savedLayouts.filter((layout) => layout.id !== id) });
}

export function useHomeLayout(): HomeLayoutState {
  return useSyncExternalStore((listener) => {
    listeners.add(listener);
    return () => listeners.delete(listener);
  }, getHomeLayout);
}
