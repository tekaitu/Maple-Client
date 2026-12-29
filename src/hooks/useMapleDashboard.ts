import { useEffect, useSyncExternalStore } from "react";
import { api } from "../api/client";
import type { MapleAnnouncement } from "../api/types";

/** How long the website's answer is reused before the launcher asks for it again. */
const KEEP_MS = 30 * 60_000;

export interface MapleDashboardState {
  phase: "loading" | "ready" | "unavailable";
  storeUrl: string | null;
  news: MapleAnnouncement[];
}

const EMPTY: MapleDashboardState = { phase: "loading", storeUrl: null, news: [] };
let state = EMPTY;
let loadedAt = 0;
let asking: Promise<void> | null = null;
const listeners = new Set<() => void>();

function set(next: MapleDashboardState) {
  state = next;
  listeners.forEach((listener) => listener());
}

function load(): Promise<void> {
  if (asking) return asking;
  if (loadedAt > 0 && Date.now() - loadedAt < KEEP_MS) return Promise.resolve();
  const request = Promise.resolve(api.mapleDashboard())
    .then((found) => {
      if (asking !== request) return;
      loadedAt = Date.now();
      set({ phase: "ready", storeUrl: found.storeUrl, news: found.news });
    })
    .catch(() => {
      // What is already shown stays; a first failure is said out loud by the News section.
      if (asking === request && state.phase === "loading") set({ ...EMPTY, phase: "unavailable" });
    })
    .finally(() => {
      if (asking === request) asking = null;
    });
  asking = request;
  return request;
}

/** Tests only: forget the website's answer so each case starts from a real request. */
export function resetMapleDashboard() {
  state = EMPTY;
  loadedAt = 0;
  asking = null;
}

/** The store link and announcements of the Maple website, asked once and shared by every part of the launcher. */
export function useMapleDashboard(): MapleDashboardState {
  const current = useSyncExternalStore(
    (listener) => {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    () => state,
  );
  useEffect(() => {
    void load();
  }, []);
  return current;
}
