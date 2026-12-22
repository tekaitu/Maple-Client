import { useSyncExternalStore } from "react";

export type DownloadJobKind = "game" | "java" | "mod" | "modpack" | "repair";
export type DownloadJobStatus = "queued" | "running" | "done" | "failed" | "cancelled";

export interface DownloadJob {
  id: string;
  kind: DownloadJobKind;
  title: string;
  detail: string;
  status: DownloadJobStatus;
  /** 0..100 when real progress bytes/counts are known, null when indeterminate. */
  percent: number | null;
  error?: string | null;
  startedAt: number;
  finishedAt?: number;
}

const HISTORY_KEY = "maple.downloads.history.v1";
const MAX_HISTORY = 25;

function loadHistory(): DownloadJob[] {
  try {
    const raw = window.localStorage.getItem(HISTORY_KEY);
    const parsed = raw ? JSON.parse(raw) : [];
    return Array.isArray(parsed) ? parsed.slice(0, MAX_HISTORY) : [];
  } catch {
    return [];
  }
}

let history: DownloadJob[] = loadHistory();
const listeners = new Set<() => void>();

function commit(next: DownloadJob[]): void {
  history = next.slice(0, MAX_HISTORY);
  try {
    window.localStorage.setItem(HISTORY_KEY, JSON.stringify(history));
  } catch {
    /* ignore */
  }
  listeners.forEach((l) => l());
}

export function recordDownloadJob(job: Omit<DownloadJob, "id"> & { id?: string }): DownloadJob {
  const entry: DownloadJob = {
    ...job,
    id: job.id ?? `dl-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 5)}`,
  };
  const idx = history.findIndex((h) => h.id === entry.id);
  if (idx >= 0) {
    const copy = [...history];
    copy[idx] = entry;
    commit(copy);
  } else {
    commit([entry, ...history]);
  }
  return entry;
}

export function clearDownloadHistory(): void {
  commit([]);
}

export function useDownloadHistory(): DownloadJob[] {
  return useSyncExternalStore(
    (cb) => {
      listeners.add(cb);
      return () => listeners.delete(cb);
    },
    () => history,
    () => [],
  );
}
