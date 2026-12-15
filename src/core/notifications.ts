import { useSyncExternalStore } from "react";

export type NoticeTone = "info" | "good" | "warn" | "bad";
export type NotificationImportance = "important" | "routine";

export type NotificationTarget =
  | {
      page: "friends";
      tab?: "friends" | "recent" | "requests" | "find";
      conversationId?: string;
      peerUuid?: string;
    }
  | {
      page: "accounts" | "diagnostics" | "versions" | "home" | "settings";
      section?: string;
    };

export interface AppNotification {
  id: string;
  title: string;
  body?: string;
  tone: NoticeTone;
  importance: NotificationImportance;
  at: number;
  read: boolean;
  target?: NotificationTarget;
  dedupeKey?: string;
}

const KEY = "cirrus.notifications";
const MAX = 30;
const DEDUPE_WINDOW_MS = 10_000;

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
  target?: NotificationTarget;
  dedupeKey?: string;
}): void {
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
      at,
      target: n.target ?? existingDuplicate.target,
      dedupeKey: dedupeKey ?? existingDuplicate.dedupeKey,
    };
    commit([updated, ...items.filter((i) => i.id !== existingDuplicate.id)]);
    return;
  }

  commit([
    { id, title: n.title, body: n.body, tone, importance, at, read: false, target: n.target, dedupeKey },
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

export function countByImportance(list: readonly AppNotification[]): {
  all: number;
  important: number;
  routine: number;
  unreadImportant: number;
  unreadRoutine: number;
} {
  let important = 0;
  let routine = 0;
  let unreadImportant = 0;
  let unreadRoutine = 0;
  for (const item of list) {
    if (item.importance === "important") {
      important += 1;
      if (!item.read) unreadImportant += 1;
    } else {
      routine += 1;
      if (!item.read) unreadRoutine += 1;
    }
  }
  return {
    all: list.length,
    important,
    routine,
    unreadImportant,
    unreadRoutine,
  };
}
