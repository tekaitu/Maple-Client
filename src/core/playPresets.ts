import { useSyncExternalStore } from "react";
import type { InstanceView } from "../api/types";

export type PresetCategory = "pvp" | "survival" | "performance" | "recording" | "custom";

export interface PlayPreset {
  id: string;
  name: string;
  category: PresetCategory;
  instanceId: string;
  description: string;
  /** Optional launch overrides applied only when explicitly launching via this preset. */
  memoryMb: number | null;
  windowWidth: number | null;
  windowHeight: number | null;
  jvmArgs: string | null;
  createdAt: number;
  lastUsedAt: number;
}

const STORAGE_KEY = "maple.playPresets.v1";
const MAX_PRESETS = 24;

export const PRESET_CATEGORY_LABEL: Record<PresetCategory, string> = {
  pvp: "PvP",
  survival: "Survival",
  performance: "Performance",
  recording: "Recording",
  custom: "Custom",
};

function sanitizePreset(raw: unknown): PlayPreset | null {
  if (!raw || typeof raw !== "object") return null;
  const r = raw as Record<string, unknown>;
  if (typeof r.id !== "string" || !r.id.trim()) return null;
  if (typeof r.name !== "string" || !r.name.trim()) return null;
  if (typeof r.instanceId !== "string" || !r.instanceId.trim()) return null;
  const cat = r.category as PresetCategory;
  const category: PresetCategory =
    cat === "pvp" || cat === "survival" || cat === "performance" || cat === "recording" ? cat : "custom";
  return {
    id: r.id.slice(0, 64),
    name: r.name.trim().slice(0, 48),
    category,
    instanceId: r.instanceId.slice(0, 128),
    description: typeof r.description === "string" ? r.description.trim().slice(0, 160) : "",
    memoryMb:
      typeof r.memoryMb === "number" && Number.isFinite(r.memoryMb) && r.memoryMb >= 512 && r.memoryMb <= 65536
        ? Math.round(r.memoryMb)
        : null,
    windowWidth:
      typeof r.windowWidth === "number" && Number.isFinite(r.windowWidth) && r.windowWidth >= 320 && r.windowWidth <= 7680
        ? Math.round(r.windowWidth)
        : null,
    windowHeight:
      typeof r.windowHeight === "number" &&
      Number.isFinite(r.windowHeight) &&
      r.windowHeight >= 240 &&
      r.windowHeight <= 4320
        ? Math.round(r.windowHeight)
        : null,
    jvmArgs: typeof r.jvmArgs === "string" && r.jvmArgs.trim() ? r.jvmArgs.trim().slice(0, 512) : null,
    createdAt: typeof r.createdAt === "number" ? r.createdAt : Date.now(),
    lastUsedAt: typeof r.lastUsedAt === "number" ? r.lastUsedAt : 0,
  };
}

function loadPresets(): PlayPreset[] {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed.map(sanitizePreset).filter((p): p is PlayPreset => p !== null).slice(0, MAX_PRESETS);
  } catch {
    return [];
  }
}

let presets: PlayPreset[] = loadPresets();
const listeners = new Set<() => void>();

function commit(next: PlayPreset[]): void {
  presets = next.slice(0, MAX_PRESETS);
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(presets));
  } catch {
    /* ignore storage failures */
  }
  listeners.forEach((l) => l());
}

export function getPlayPresets(): PlayPreset[] {
  return presets;
}

export function createPlayPreset(input: {
  name: string;
  category: PresetCategory;
  instanceId: string;
  description?: string;
  memoryMb?: number | null;
  windowWidth?: number | null;
  windowHeight?: number | null;
  jvmArgs?: string | null;
}): PlayPreset | null {
  const cleanName = input.name.trim().slice(0, 48);
  if (!cleanName || !input.instanceId.trim()) return null;
  const preset: PlayPreset = {
    id: `preset-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 7)}`,
    name: cleanName,
    category: input.category,
    instanceId: input.instanceId.trim(),
    description: (input.description ?? "").trim().slice(0, 160),
    memoryMb: input.memoryMb ?? null,
    windowWidth: input.windowWidth ?? null,
    windowHeight: input.windowHeight ?? null,
    jvmArgs: input.jvmArgs?.trim() || null,
    createdAt: Date.now(),
    lastUsedAt: 0,
  };
  commit([preset, ...presets]);
  return preset;
}

export function updatePlayPreset(
  id: string,
  patch: Partial<Omit<PlayPreset, "id" | "createdAt">>,
): PlayPreset | null {
  let updated: PlayPreset | null = null;
  const next = presets.map((p) => {
    if (p.id !== id) return p;
    updated = {
      ...p,
      ...patch,
      name: (patch.name ?? p.name).trim().slice(0, 48) || p.name,
      description: (patch.description ?? p.description).trim().slice(0, 160),
    };
    return updated;
  });
  if (updated) commit(next);
  return updated;
}

export function markPresetUsed(id: string): void {
  const next = presets.map((p) => (p.id === id ? { ...p, lastUsedAt: Date.now() } : p));
  commit(next);
}

export function deletePlayPreset(id: string): void {
  commit(presets.filter((p) => p.id !== id));
}

export function resolvePresetForInstance(
  preset: PlayPreset,
  instances: InstanceView[],
): { instance: InstanceView | null; summary: string } {
  const instance = instances.find((i) => i.id === preset.instanceId) ?? null;
  const parts: string[] = [];
  if (preset.memoryMb) parts.push(`${(preset.memoryMb / 1024).toFixed(preset.memoryMb % 1024 === 0 ? 0 : 1)} GB RAM`);
  if (preset.windowWidth && preset.windowHeight) parts.push(`${preset.windowWidth}×${preset.windowHeight}`);
  if (preset.jvmArgs) parts.push("Custom JVM flags");
  return {
    instance,
    summary: parts.length > 0 ? parts.join(" · ") : "Uses instance defaults",
  };
}

export function usePlayPresets(): PlayPreset[] {
  return useSyncExternalStore(
    (cb) => {
      listeners.add(cb);
      return () => listeners.delete(cb);
    },
    getPlayPresets,
    () => [],
  );
}
