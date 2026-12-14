import { useSyncExternalStore } from "react";

export type NoticeTone = "info" | "good" | "warn" | "bad";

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
  at: number;
  read: boolean;
  target?: NotificationTarget;
  dedupeKey?: string;
}

const KEY = "cirrus.notifications";
const MAX = 30;
const DEDUPE_WINDOW_MS = 10_000;

function load(): AppNotification[] {
  try {
    const raw = window.localStorage.getItem(KEY);
    const list = raw ? (JSON.parse(raw) as AppNotification[]) : [];
    return Array.isArray(list) ? list.slice(0, MAX) : [];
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
  target?: NotificationTarget;
  dedupeKey?: string;
}): void {
  const at = Date.now();
  const id = `${at}-${Math.random().toString(36).slice(2, 7)}`;
  const tone = n.tone ?? "info";
  const dedupeKey = n.dedupeKey?.trim() || undefined;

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
      at,
      target: n.target ?? existingDuplicate.target,
      dedupeKey: dedupeKey ?? existingDuplicate.dedupeKey,
    };
    commit([updated, ...items.filter((i) => i.id !== existingDuplicate.id)]);
    return;
  }

  commit([{ id, title: n.title, body: n.body, tone, at, read: false, target: n.target, dedupeKey }, ...items]);
  const filteredToasts = dedupeKey ? toasts.filter((t) => t.dedupeKey !== dedupeKey) : toasts;
  commitToasts([{ id, title: n.title, body: n.body, tone, at, dedupeKey }, ...filteredToasts]);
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
