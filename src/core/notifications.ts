import { useSyncExternalStore } from "react";

export type NoticeTone = "info" | "good" | "warn" | "bad";
export type NotificationImportance = "important" | "routine";
export type NotificationCategory =
  | "friends"
  | "messages"
  | "downloads"
  | "updates"
  | "cosmetics"
  | "announcements"
  | "system";

export const NOTIFICATION_CATEGORY_LABELS: Record<NotificationCategory, string> = {
  friends: "Friends",
  messages: "Messages",
  downloads: "Downloads",
  updates: "Updates",
  cosmetics: "Cosmetics",
  announcements: "Announcements",
  system: "System",
};

export type NotificationTarget =
  | {
      page: "friends";
      tab?: "friends" | "recent" | "requests" | "find";
      conversationId?: string;
      peerUuid?: string;
    }
  | {
      page: "accounts" | "diagnostics" | "versions" | "home" | "settings" | "skins" | "mods";
      section?: string;
    };

export interface AppNotification {
  id: string;
  title: string;
  body?: string;
  tone: NoticeTone;
  importance: NotificationImportance;
  category: NotificationCategory;
  at: number;
  read: boolean;
  target?: NotificationTarget;
  dedupeKey?: string;
}

const KEY = "cirrus.notifications";
const PREFS_KEY = "maple.notificationPrefs.v1";
const MAX = 30;
const DEDUPE_WINDOW_MS = 10_000;

export function inferNotificationCategory(input: {
  title?: string;
  target?: NotificationTarget;
  dedupeKey?: string;
  category?: NotificationCategory;
}): NotificationCategory {
  if (input.category) return input.category;
  const dk = (input.dedupeKey ?? "").toLowerCase();
  const title = (input.title ?? "").toLowerCase();
  if (dk.startsWith("dm:") || input.target?.page === "friends" && input.target.conversationId) return "messages";
  if (dk.startsWith("friend") || input.target?.page === "friends") return "friends";
  if (dk.startsWith("update") || title.includes("update available")) return "updates";
  if (dk.startsWith("dl:") || title.includes("download") || title.includes("installed") || title.includes("modpack")) return "downloads";
  if (dk.startsWith("cosmetic") || input.target?.page === "skins" || title.includes("skin") || title.includes("cape")) return "cosmetics";
  if (dk.startsWith("announce") || title.includes("announcement")) return "announcements";
  return "system";
}

export function inferNotificationImportance(input: {
  tone?: NoticeTone;
  importance?: NotificationImportance;
  target?: NotificationTarget;
  dedupeKey?: string;
}): NotificationImportance {
  if (input.importance === "important" || input.importance === "routine") {
    return input.importance;
  }
  if (input.tone === "bad" || input.tone === "warn") {
    return "important";
  }
  const dk = input.dedupeKey?.toLowerCase() ?? "";
  if (
    dk.startsWith("ms-auth") ||
    dk.startsWith("mc-crash") ||
    dk.startsWith("mc-launch") ||
    dk.startsWith("dm:") ||
    dk.startsWith("friend-req:") ||
    dk.startsWith("support:")
  ) {
    return "important";
  }
  if (input.target?.page === "friends") {
    if (input.target.tab === "requests" || Boolean(input.target.conversationId)) {
      return "important";
    }
  }
  if (input.target?.page === "accounts") {
    return "important";
  }
  if (input.target?.page === "settings" && input.target.section === "support") {
    return "important";
  }
  return "routine";
}

function load(): AppNotification[] {
  try {
    const raw = window.localStorage.getItem(KEY);
    const list = raw ? (JSON.parse(raw) as Array<Partial<AppNotification> & { id: string; title: string }>) : [];
    if (!Array.isArray(list)) return [];
    return list.slice(0, MAX).map((item) => {
      const tone: NoticeTone = item.tone ?? "info";
      return {
        id: String(item.id),
        title: String(item.title),
        body: typeof item.body === "string" ? item.body : undefined,
        tone,
        importance: inferNotificationImportance({
          tone,
          importance: item.importance,
          target: item.target,
          dedupeKey: item.dedupeKey,
        }),
        category: inferNotificationCategory({
          title: item.title,
          target: item.target,
          dedupeKey: item.dedupeKey,
          category: item.category,
        }),
        at: typeof item.at === "number" ? item.at : Date.now(),
        read: Boolean(item.read),
        target: item.target,
        dedupeKey: typeof item.dedupeKey === "string" ? item.dedupeKey : undefined,
      };
    });
  } catch {
    return [];
  }
}

let items: AppNotification[] = load();
const listeners = new Set<() => void>();

function commit(next: AppNotification[]) {
  items = next.slice(0, MAX);
  try {
    window.localStorage.setItem(KEY, JSON.stringify(items));
  } catch {
    /* the list just will not survive a restart */
  }
  listeners.forEach((l) => l());
}

/** A short-lived message in the corner. The bell keeps the full record. */
export interface AppToast {
  id: string;
  title: string;
  body?: string;
  tone: NoticeTone;
  importance: NotificationImportance;
  at: number;
  dedupeKey?: string;
}

const MAX_TOASTS = 3;
let toasts: AppToast[] = [];
const toastListeners = new Set<() => void>();

function commitToasts(next: AppToast[]) {
  toasts = next.slice(0, MAX_TOASTS);
  toastListeners.forEach((l) => l());
}

/** Adds a notification to the bell and a matching toast, deduplicating repeated alerts. */
export function notify(n: {
  title: string;
  body?: string;
  tone?: NoticeTone;
  importance?: NotificationImportance;
  category?: NotificationCategory;
  target?: NotificationTarget;
  dedupeKey?: string;
}): void {
  const category = inferNotificationCategory({
    title: n.title,
    target: n.target,
    dedupeKey: n.dedupeKey,
    category: n.category,
  });
  if (isCategoryMuted(category) && n.tone !== "bad") {
    return;
  }
  const at = Date.now();
  const id = `${at}-${Math.random().toString(36).slice(2, 7)}`;
  const tone = n.tone ?? "info";
  const dedupeKey = n.dedupeKey?.trim() || undefined;
  const importance = inferNotificationImportance({
    tone,
    importance: n.importance,
    target: n.target,
    dedupeKey,
  });

  const existingDuplicate = items.find((i) => {
    if (dedupeKey && i.dedupeKey === dedupeKey && !i.read) return true;
    return !i.read && i.title === n.title && (i.body ?? "") === (n.body ?? "") && at - i.at < DEDUPE_WINDOW_MS;
  });

  if (existingDuplicate) {
    const updated: AppNotification = {
      ...existingDuplicate,
      title: n.title,
      body: n.body,
      tone,
      importance,
      category,
      at,
      target: n.target ?? existingDuplicate.target,
      dedupeKey: dedupeKey ?? existingDuplicate.dedupeKey,
    };
    commit([updated, ...items.filter((i) => i.id !== existingDuplicate.id)]);
    return;
  }

  commit([
    { id, title: n.title, body: n.body, tone, importance, category, at, read: false, target: n.target, dedupeKey },
    ...items,
  ]);
  const filteredToasts = dedupeKey ? toasts.filter((t) => t.dedupeKey !== dedupeKey) : toasts;
  commitToasts([{ id, title: n.title, body: n.body, tone, importance, at, dedupeKey }, ...filteredToasts]);
}

export function dismissToast(id: string): void {
  if (toasts.some((t) => t.id === id)) commitToasts(toasts.filter((t) => t.id !== id));
}

export function resetToasts(): void {
  commitToasts([]);
}

export function useToasts(): AppToast[] {
  return useSyncExternalStore(
    (cb) => {
      toastListeners.add(cb);
      return () => toastListeners.delete(cb);
    },
    () => toasts,
    () => toasts,
  );
}

export function getToasts(): AppToast[] {
  return toasts;
}

export function markNotificationRead(id: string): void {
  if (items.some((i) => i.id === id && !i.read)) {
    commit(items.map((i) => (i.id === id ? { ...i, read: true } : i)));
  }
}

export function markAllRead(): void {
  if (items.some((i) => !i.read)) commit(items.map((i) => ({ ...i, read: true })));
}

export function removeNotifications(ids: readonly string[]): void {
  commit(items.filter((i) => !ids.includes(i.id)));
}

export function clearNotifications(): void {
  commit([]);
}

/** Test helper. */
export function resetNotifications(): void {
  commit([]);
  resetToasts();
}

export function useNotifications(): AppNotification[] {
  return useSyncExternalStore(
    (cb) => {
      listeners.add(cb);
      return () => listeners.delete(cb);
    },
    () => items,
    () => items,
  );
}

export function getNotifications(): AppNotification[] {
  return items;
}

export function unreadCount(): number {
  return items.filter((i) => !i.read).length;
}

export interface NotificationStack {
  /** The newest of them, which stands for all. */
  latest: AppNotification;
  ids: string[];
}

/** Ten finished downloads in a row are one entry with a count, not ten. The order stays: newest first. */
export function stackNotifications(list: readonly AppNotification[]): NotificationStack[] {
  const stacks: NotificationStack[] = [];
  for (const item of list) {
    const last = stacks[stacks.length - 1];
    const same = last && last.latest.category === item.category && last.latest.title === item.title && last.latest.tone === item.tone;
    if (same) last.ids.push(item.id);
    else stacks.push({ latest: item, ids: [item.id] });
  }
  return stacks;
}

export type NotificationPreferences = Record<NotificationCategory, boolean>;

const DEFAULT_PREFS: NotificationPreferences = {
  friends: true,
  messages: true,
  downloads: true,
  updates: true,
  cosmetics: true,
  announcements: true,
  system: true,
};

function loadPrefs(): NotificationPreferences {
  try {
    const raw = window.localStorage.getItem(PREFS_KEY);
    if (!raw) return { ...DEFAULT_PREFS };
    const parsed = JSON.parse(raw) as Partial<NotificationPreferences>;
    return { ...DEFAULT_PREFS, ...parsed };
  } catch {
    return { ...DEFAULT_PREFS };
  }
}

let prefs: NotificationPreferences = loadPrefs();
const prefListeners = new Set<() => void>();

export function getNotificationPreferences(): NotificationPreferences {
  return prefs;
}

export function isCategoryMuted(category: NotificationCategory): boolean {
  return prefs[category] === false;
}

export function setNotificationCategoryEnabled(category: NotificationCategory, enabled: boolean): void {
  prefs = { ...prefs, [category]: enabled };
  try {
    window.localStorage.setItem(PREFS_KEY, JSON.stringify(prefs));
  } catch {
    /* ignore */
  }
  prefListeners.forEach((l) => l());
}

export function useNotificationPreferences(): NotificationPreferences {
  return useSyncExternalStore(
    (cb) => {
      prefListeners.add(cb);
      return () => prefListeners.delete(cb);
    },
    getNotificationPreferences,
    () => DEFAULT_PREFS,
  );
}
