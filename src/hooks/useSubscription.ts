import { useSyncExternalStore } from "react";

/**
 * Authoritative Maple+ entitlement state synchronized from the Maple backend.
 * Client-side storage is never trusted to grant entitlements.
 */

let authoritativePlus = false;
const listeners = new Set<() => void>();

// Clear legacy client-side flag if present from older builds.
try {
  window.localStorage.removeItem("unlimited.subscribed");
} catch {
  /* ignore */
}

function subscribe(onChange: () => void): () => void {
  listeners.add(onChange);
  return () => {
    listeners.delete(onChange);
  };
}

function read(): boolean {
  return authoritativePlus;
}

/** True while this player's authoritative Maple+ subscription is active. */
export function useSubscribed(): boolean {
  return useSyncExternalStore(subscribe, read, read);
}

/** Updates the in-memory subscription indicator from backend account state. */
export function setSubscribed(on: boolean) {
  const next = Boolean(on);
  if (authoritativePlus === next) return;
  authoritativePlus = next;
  listeners.forEach((cb) => cb());
}
