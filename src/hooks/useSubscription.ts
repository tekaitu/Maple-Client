import { useSyncExternalStore } from "react";

/**
 * Whether this player is on Maple+.
 *
 * The subscription itself lives on mapleclient.net; the site records the
 * outcome in localStorage under this key, so the window can show the Maple+
 * state without a second sign-in. Until something writes it, everyone is on the
 * free tier and the header offers Subscribe.
 */

const KEY = "unlimited.subscribed";
const CHANGE = "cirrus:subscribed";

function read(): boolean {
  try {
    const value = window.localStorage.getItem(KEY);
    return value === "1" || value === "true";
  } catch {
    return false;
  }
}

function subscribe(onChange: () => void): () => void {
  const on = () => onChange();
  window.addEventListener(CHANGE, on);
  window.addEventListener("storage", on);
  return () => {
    window.removeEventListener(CHANGE, on);
    window.removeEventListener("storage", on);
  };
}

function write(on: boolean) {
  try {
    if (on) window.localStorage.setItem(KEY, "1");
    else window.localStorage.removeItem(KEY);
  } catch {
    /* the flag is a convenience only */
  }
  window.dispatchEvent(new Event(CHANGE));
}

/** True while this player's Maple+ subscription is active. */
export function useSubscribed(): boolean {
  return useSyncExternalStore(subscribe, read, read);
}

/** Records the subscription state the site reported. */
export function setSubscribed(on: boolean) {
  write(on);
}
