import { useSyncExternalStore } from "react";
import type { SocialFriend, SocialPresence } from "../api/types";
import { markMilestoneFlag } from "./insights";

export type ActivityEventKind = "came_online" | "started_playing" | "joined_server";

export interface FriendActivityEvent {
  id: string;
  peerUuid: string;
  username: string;
  kind: ActivityEventKind;
  detail: string;
  at: number;
}

export interface SharedSessionObservation {
  id: string;
  peerUuid: string;
  username: string;
  serverOrActivity: string;
  startedAt: number;
  lastSeenAt: number;
}

const FEED_KEY = "maple.social.activityFeed.v1";
const SESSIONS_KEY = "maple.social.sharedSessions.v1";
const MAX_FEED = 60;
const MAX_SESSIONS = 40;

function loadJson<T>(key: string): T[] {
  try {
    const raw = window.localStorage.getItem(key);
    const parsed = raw ? JSON.parse(raw) : [];
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

let feed: FriendActivityEvent[] = loadJson<FriendActivityEvent>(FEED_KEY).slice(0, MAX_FEED);
let sharedSessions: SharedSessionObservation[] = loadJson<SharedSessionObservation>(SESSIONS_KEY).slice(0, MAX_SESSIONS);
const prevPresenceMap = new Map<string, { status: string; activity: string }>();
const listeners = new Set<() => void>();

function persist(): void {
  try {
    window.localStorage.setItem(FEED_KEY, JSON.stringify(feed));
    window.localStorage.setItem(SESSIONS_KEY, JSON.stringify(sharedSessions));
  } catch {
    /* ignore */
  }
  listeners.forEach((l) => l());
}

/**
 * Observe genuine live friend presence transitions to build a real privacy-aware
 * activity feed and shared session log. Respects blocked UUIDs and hidden presence;
 * never fabricates events.
 */
export function observeFriendsPresence(
  friends: SocialFriend[],
  blockedUuids: Set<string>,
  myServerAddress?: string | null,
  now: number = Date.now(),
): void {
  let changed = false;
  const activeFriends = friends.filter((f) => !blockedUuids.has(f.player.minecraftUuid));

  for (const friend of activeFriends) {
    const uuid = friend.player.minecraftUuid;
    const p: SocialPresence | undefined = friend.presence;
    const isHidden = Boolean(p?.hidden);
    const rawStatus = isHidden ? "offline" : String(p?.status || "offline").toLowerCase();
    const isOnline = rawStatus !== "offline" && !isHidden;
    const serverAddr = isHidden ? "" : (p?.serverAddress || "").trim();
    const activity = serverAddr || (!isHidden && p?.clientSurface === "in_game" ? "In Minecraft" : "");
    const prev = prevPresenceMap.get(uuid);

    if (prev && isOnline) {
      if (prev.status === "offline") {
        feed = [
          {
            id: `act-${now.toString(36)}-${uuid.slice(0, 6)}-on`,
            peerUuid: uuid,
            username: friend.player.username,
            kind: "came_online" as const,
            detail: "Came online",
            at: now,
          },
          ...feed,
        ].slice(0, MAX_FEED);
        changed = true;
      } else if (activity && activity !== prev.activity) {
        const isServer = Boolean(serverAddr);
        const kind: ActivityEventKind = isServer ? "joined_server" : "started_playing";
        feed = [
          {
            id: `act-${now.toString(36)}-${uuid.slice(0, 6)}-act`,
            peerUuid: uuid,
            username: friend.player.username,
            kind,
            detail: isServer ? `Playing on ${serverAddr}` : activity,
            at: now,
          },
          ...feed,
        ].slice(0, MAX_FEED);
        changed = true;
      }
    }

    const peerServer = serverAddr.toLowerCase();
    const ownServer = (myServerAddress || "").trim().toLowerCase();
    if (isOnline && peerServer && ownServer && peerServer === ownServer) {
      const existingIdx = sharedSessions.findIndex(
        (s) => s.peerUuid === uuid && now - s.lastSeenAt < 10 * 60_000,
      );
      if (existingIdx >= 0) {
        sharedSessions = sharedSessions.map((s, idx) =>
          idx === existingIdx ? { ...s, lastSeenAt: now } : s,
        );
      } else {
        sharedSessions = [
          {
            id: `sh-${now.toString(36)}-${uuid.slice(0, 6)}`,
            peerUuid: uuid,
            username: friend.player.username,
            serverOrActivity: serverAddr,
            startedAt: now,
            lastSeenAt: now,
          },
          ...sharedSessions,
        ].slice(0, MAX_SESSIONS);
        markMilestoneFlag("firstSharedSession");
      }
      changed = true;
    }

    prevPresenceMap.set(uuid, { status: rawStatus, activity });
  }

  if (changed) persist();
}

export function visibleActivityFeed(
  events: FriendActivityEvent[],
  blockedUuids: Set<string>,
): FriendActivityEvent[] {
  return events.filter((e) => !blockedUuids.has(e.peerUuid));
}

export function clearActivityFeed(): void {
  feed = [];
  persist();
}

/** Test helper. */
export function resetSocialActivity(): void {
  feed = [];
  sharedSessions = [];
  prevPresenceMap.clear();
  try {
    window.localStorage.removeItem(FEED_KEY);
    window.localStorage.removeItem(SESSIONS_KEY);
  } catch {
    /* ignore */
  }
  listeners.forEach((l) => l());
}

export function useFriendActivityFeed(): FriendActivityEvent[] {
  return useSyncExternalStore(
    (cb) => {
      listeners.add(cb);
      return () => listeners.delete(cb);
    },
    () => feed,
    () => [],
  );
}

export function useSharedSessions(): SharedSessionObservation[] {
  return useSyncExternalStore(
    (cb) => {
      listeners.add(cb);
      return () => listeners.delete(cb);
    },
    () => sharedSessions,
    () => [],
  );
}
