import { useSyncExternalStore } from "react";

export type NoticeTone = "info" | "good" | "warn" | "bad";

export interface AppNotification {
  id: string;
  title: string;
  body?: string;
  tone: NoticeTone;
  at: number;
  read: boolean;
}

const KEY = "maple.notifications";
const LEGACY_KEY = "cirrus.notifications";
const MAX = 30;

function load(): AppNotification[] {
  try {
    let raw = window.localStorage.getItem(KEY);
    if (!raw) {
      const legacy = window.localStorage.getItem(LEGACY_KEY);
      if (legacy) {
        raw = legacy;
        window.localStorage.setItem(KEY, legacy);
        window.localStorage.removeItem(LEGACY_KEY);
      }
    }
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
    window.localStorage.removeItem(LEGACY_KEY);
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
}

const MAX_TOASTS = 3;
let toasts: AppToast[] = [];
const toastListeners = new Set<() => void>();

function commitToasts(next: AppToast[]) {
  toasts = next.slice(0, MAX_TOASTS);
  toastListeners.forEach((l) => l());
}

/** Adds a notification to the bell and a matching toast. Only call this for something that really happened. */
export function notify(n: { title: string; body?: string; tone?: NoticeTone }): void {
  const at = Date.now();
  const id = `${at}-${Math.random().toString(36).slice(2, 7)}`;
  const tone = n.tone ?? "info";
  commit([{ id, title: n.title, body: n.body, tone, at, read: false }, ...items]);
  commitToasts([{ id, title: n.title, body: n.body, tone, at }, ...toasts]);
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
