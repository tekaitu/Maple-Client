/** Whether Maple looks for a newer official release on start-up. On unless switched off. */

const KEY = "unlimited.updates.auto";
const LAST_SEEN_RELEASE_KEY = "maple.news.lastSeenRelease.v1";

export function readAutoUpdateCheck(): boolean {
  try {
    return window.localStorage.getItem(KEY) !== "off";
  } catch {
    return true;
  }
}

export function writeAutoUpdateCheck(enabled: boolean) {
  try {
    window.localStorage.setItem(KEY, enabled ? "on" : "off");
  } catch {
    /* a preference that cannot be stored still applies for this session */
  }
}

export function readLastSeenRelease(): string | null {
  try {
    return window.localStorage.getItem(LAST_SEEN_RELEASE_KEY);
  } catch {
    return null;
  }
}

export function markReleaseSeen(version: string): void {
  const clean = version.trim();
  if (!clean) return;
  try {
    window.localStorage.setItem(LAST_SEEN_RELEASE_KEY, clean);
  } catch {
    /* the unread marker lasts for this session when storage is unavailable */
  }
}
