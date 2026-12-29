import { useCallback, useEffect, useSyncExternalStore } from "react";
import { api, errorMessage } from "../api/client";
import type { PartnerServer } from "../api/types";

/** How long the website's list is reused before the launcher asks for it again. */
const KEEP_MS = 10 * 60_000;

export interface PartnerServersState {
  servers: PartnerServer[];
  phase: "loading" | "ready" | "unavailable";
  message: string | null;
}

const EMPTY: PartnerServersState = { servers: [], phase: "loading", message: null };

let state = EMPTY;
let loadedAt = 0;
let asking: Promise<void> | null = null;
const listeners = new Set<() => void>();

function set(next: PartnerServersState) {
  state = next;
  listeners.forEach((listener) => listener());
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

/** Asks the website, unless its last answer is recent. A failure keeps the servers that are already shown. */
function load(force = false): Promise<void> {
  if (asking) return asking;
  if (!force && loadedAt > 0 && Date.now() - loadedAt < KEEP_MS) return Promise.resolve();
  if (state.phase === "unavailable") set({ ...state, phase: "loading", message: null });
  const request = api
    .maplePartnerServers()
    .then((servers) => {
      if (asking !== request) return;
      loadedAt = Date.now();
      set({ servers, phase: "ready", message: null });
    })
    .catch((e: unknown) => {
      if (asking !== request) return;
      set(
        state.servers.length > 0
          ? { ...state, phase: "ready", message: null }
          : { servers: [], phase: "unavailable", message: errorMessage(e) },
      );
    })
    .finally(() => {
      if (asking === request) asking = null;
    });
  asking = request;
  return request;
}

/** Tests only: forget the website's answer so each case starts from a real request. */
export function resetPartnerServers() {
  state = EMPTY;
  loadedAt = 0;
  asking = null;
}

/** The partner servers that the Maple team publishes on the website. Nothing is asked while `active` is false. */
export function usePartnerServers(active = true) {
  const current = useSyncExternalStore(subscribe, () => state);
  useEffect(() => {
    if (active) void load();
  }, [active]);
  const retry = useCallback(() => load(true), []);
  return { ...current, retry };
}
