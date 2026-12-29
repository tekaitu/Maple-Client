import { useSyncExternalStore } from "react";
import type { InstanceView } from "../api/types";

export interface GamingSessionRecord {
  id: string;
  instanceId: string | null;
  instanceName: string;
  minecraft: string;
  loader: string;
  startedAt: number;
  endedAt: number;
  durationMs: number;
}

export interface MilestoneItem {
  id: string;
  title: string;
  description: string;
  category: "play" | "library" | "social" | "cosmetics" | "reliability";
  earned: boolean;
  progressLabel: string;
}

export interface GamingInsightsSummary {
  totalMs: number;
  sessionCount: number;
  avgSessionMs: number;
  mostPlayedInstance: { id: string; name: string; ms: number } | null;
  versionBreakdown: { version: string; ms: number; sharePct: number }[];
  loaderBreakdown: { loader: string; ms: number; sharePct: number }[];
  recentSessions: GamingSessionRecord[];
}

const STORAGE_KEY = "maple.insights.sessions.v1";
const FLAGS_KEY = "maple.milestones.flags.v1";
const MAX_SESSIONS = 120;

interface MilestoneFlags {
  firstFriend: boolean;
  firstCosmetic: boolean;
  firstSnapshot: boolean;
  firstLaunch: boolean;
  firstSharedSession: boolean;
}

function loadSessions(): GamingSessionRecord[] {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter((s): s is GamingSessionRecord => Boolean(s && typeof s.id === "string" && typeof s.durationMs === "number"))
      .slice(0, MAX_SESSIONS);
  } catch {
    return [];
  }
}

function loadFlags(): MilestoneFlags {
  try {
    const raw = window.localStorage.getItem(FLAGS_KEY);
    const parsed = raw ? (JSON.parse(raw) as Partial<MilestoneFlags>) : {};
    return {
      firstFriend: Boolean(parsed.firstFriend),
      firstCosmetic: Boolean(parsed.firstCosmetic),
      firstSnapshot: Boolean(parsed.firstSnapshot),
      firstLaunch: Boolean(parsed.firstLaunch),
      firstSharedSession: Boolean(parsed.firstSharedSession),
    };
  } catch {
    return {
      firstFriend: false,
      firstCosmetic: false,
      firstSnapshot: false,
      firstLaunch: false,
      firstSharedSession: false,
    };
  }
}

let sessions: GamingSessionRecord[] = loadSessions();
let flags: MilestoneFlags = loadFlags();
const listeners = new Set<() => void>();

function emit(): void {
  listeners.forEach((l) => l());
}

export function recordGamingSession(input: {
  instanceId: string | null;
  instanceName: string;
  minecraft: string;
  loader: string;
  startedAt: number;
  endedAt: number;
}): GamingSessionRecord | null {
  const durationMs = Math.max(0, input.endedAt - input.startedAt);
  if (durationMs < 5_000) return null; // ignore accidental immediate exits under 5s
  const record: GamingSessionRecord = {
    id: `sess-${input.startedAt.toString(36)}-${Math.random().toString(36).slice(2, 6)}`,
    instanceId: input.instanceId,
    instanceName: input.instanceName || input.minecraft,
    minecraft: input.minecraft,
    loader: input.loader || "vanilla",
    startedAt: input.startedAt,
    endedAt: input.endedAt,
    durationMs,
  };
  sessions = [record, ...sessions].slice(0, MAX_SESSIONS);
  flags = { ...flags, firstLaunch: true };
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(sessions));
    window.localStorage.setItem(FLAGS_KEY, JSON.stringify(flags));
  } catch {
    /* ignore storage failures */
  }
  emit();
  return record;
}

export function markMilestoneFlag(key: keyof MilestoneFlags): void {
  if (flags[key]) return;
  flags = { ...flags, [key]: true };
  try {
    window.localStorage.setItem(FLAGS_KEY, JSON.stringify(flags));
  } catch {
    /* ignore storage failures */
  }
  emit();
}

export function buildGamingInsights(
  instances: InstanceView[],
  recordedSessions: GamingSessionRecord[] = sessions,
): GamingInsightsSummary {
  const byVersion = new Map<string, number>();
  const byLoader = new Map<string, number>();
  let totalMs = 0;
  let mostPlayedInstance: { id: string; name: string; ms: number } | null = null;

  for (const inst of instances) {
    const ms = Math.max(0, inst.playTimeMs ?? 0);
    totalMs += ms;
    byVersion.set(inst.minecraft, (byVersion.get(inst.minecraft) ?? 0) + ms);
    const loader = inst.loader === "fabric" ? "Fabric" : "Vanilla";
    byLoader.set(loader, (byLoader.get(loader) ?? 0) + ms);
    if (ms > 0 && (!mostPlayedInstance || ms > mostPlayedInstance.ms)) {
      mostPlayedInstance = { id: inst.id, name: inst.name, ms };
    }
  }

  // Only add recorded sessions when instance playtime hasn't captured them (avoid double counting).
  const sessionTotal = recordedSessions.reduce((acc, s) => acc + s.durationMs, 0);
  if (totalMs === 0 && sessionTotal > 0) {
    totalMs = sessionTotal;
    for (const s of recordedSessions) {
      byVersion.set(s.minecraft, (byVersion.get(s.minecraft) ?? 0) + s.durationMs);
      const loader = s.loader === "fabric" ? "Fabric" : "Vanilla";
      byLoader.set(loader, (byLoader.get(loader) ?? 0) + s.durationMs);
    }
  }

  const versionBreakdown = Array.from(byVersion.entries())
    .map(([version, ms]) => ({
      version,
      ms,
      sharePct: totalMs > 0 ? Math.round((ms / totalMs) * 100) : 0,
    }))
    .sort((a, b) => b.ms - a.ms)
    .slice(0, 6);

  const loaderBreakdown = Array.from(byLoader.entries())
    .map(([loader, ms]) => ({
      loader,
      ms,
      sharePct: totalMs > 0 ? Math.round((ms / totalMs) * 100) : 0,
    }))
    .sort((a, b) => b.ms - a.ms);

  return {
    totalMs,
    sessionCount: recordedSessions.length,
    avgSessionMs: recordedSessions.length > 0 ? Math.round(sessionTotal / recordedSessions.length) : 0,
    mostPlayedInstance,
    versionBreakdown,
    loaderBreakdown,
    recentSessions: recordedSessions.slice(0, 10),
  };
}

/** Days in a row with a recorded session, and which of the last seven days (oldest first) had one. */
export function playStreak(
  recordedSessions: GamingSessionRecord[],
  now: number = Date.now(),
): { days: number; week: boolean[] } {
  const dayOf = (at: number) => new Date(at).toDateString();
  const played = new Set<string>();
  for (const s of recordedSessions) {
    played.add(dayOf(s.startedAt));
    played.add(dayOf(s.endedAt));
  }
  const back = (days: number) => {
    const d = new Date(now);
    d.setDate(d.getDate() - days);
    return d.toDateString();
  };
  // A streak is still alive until the end of the day after the last session.
  let offset = played.has(back(0)) ? 0 : 1;
  let days = 0;
  while (played.has(back(offset))) {
    days += 1;
    offset += 1;
  }
  return { days, week: [6, 5, 4, 3, 2, 1, 0].map((n) => played.has(back(n))) };
}

export function evaluateMilestones(input: {
  instances: InstanceView[];
  totalPlayMs: number;
  friendCount: number;
  ownedCosmeticCount: number;
  snapshotCount: number;
  sharedSessionCount: number;
  hasLaunched?: boolean;
}): MilestoneItem[] {
  const moddedCount = input.instances.filter((i) => i.loader === "fabric" || i.modCount > 0).length;
  const hours = input.totalPlayMs / 3_600_000;
  const launched = Boolean(input.hasLaunched || flags.firstLaunch || input.totalPlayMs > 0);
  const hasFriend = flags.firstFriend || input.friendCount > 0;
  const hasCosmetic = flags.firstCosmetic || input.ownedCosmeticCount > 0;
  const hasSnapshot = flags.firstSnapshot || input.snapshotCount > 0;
  const hasShared = flags.firstSharedSession || input.sharedSessionCount > 0;

  return [
    {
      id: "first-instance",
      title: "World Builder",
      description: "Create or configure your first Minecraft instance.",
      category: "library",
      earned: input.instances.length > 0,
      progressLabel: input.instances.length > 0 ? "Unlocked" : "0 / 1 instance",
    },
    {
      id: "first-launch",
      title: "First Launch",
      description: "Launch Minecraft successfully through Maple Client.",
      category: "play",
      earned: launched,
      progressLabel: launched ? "Unlocked" : "Ready when you launch",
    },
    {
      id: "modded-explorer",
      title: "Modded Explorer",
      description: "Set up a Fabric instance with mods installed.",
      category: "library",
      earned: moddedCount > 0,
      progressLabel: moddedCount > 0 ? "Unlocked" : "0 / 1 modded instance",
    },
    {
      id: "one-hour",
      title: "Seasoned Adventurer",
      description: "Record 1 hour of real gameplay across your instances.",
      category: "play",
      earned: hours >= 1,
      progressLabel: hours >= 1 ? "Unlocked" : `${Math.round(hours * 60)} / 60 min`,
    },
    {
      id: "ten-hours",
      title: "Maple Regular",
      description: "Record 10 hours of real gameplay across your instances.",
      category: "play",
      earned: hours >= 10,
      progressLabel: hours >= 10 ? "Unlocked" : `${hours.toFixed(1)} / 10 hrs`,
    },
    {
      id: "first-friend",
      title: "First Friend",
      description: "Connect with a friend on Maple Social.",
      category: "social",
      earned: hasFriend,
      progressLabel: hasFriend ? "Unlocked" : "Add a friend to unlock",
    },
    {
      id: "first-shared-session",
      title: "Playing Together",
      description: "Share an active online session observed with a friend.",
      category: "social",
      earned: hasShared,
      progressLabel: hasShared ? "Unlocked" : "Play alongside a friend",
    },
    {
      id: "first-cosmetic",
      title: "Styled in Maple",
      description: "Own or unlock your first Maple cosmetic or cape.",
      category: "cosmetics",
      earned: hasCosmetic,
      progressLabel: hasCosmetic ? "Unlocked" : "No cosmetics owned yet",
    },
    {
      id: "snapshot-keeper",
      title: "Snapshot Keeper",
      description: "Create a configuration snapshot to protect an instance.",
      category: "reliability",
      earned: hasSnapshot,
      progressLabel: hasSnapshot ? "Unlocked" : "0 / 1 snapshot",
    },
  ];
}

export function useGamingSessions(): GamingSessionRecord[] {
  return useSyncExternalStore(
    (cb) => {
      listeners.add(cb);
      return () => listeners.delete(cb);
    },
    () => sessions,
    () => [],
  );
}
