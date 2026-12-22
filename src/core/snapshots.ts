import { useSyncExternalStore } from "react";
import type { InstanceView } from "../api/types";
import { markMilestoneFlag } from "./insights";

export interface InstanceSnapshotPayload {
  name: string;
  minecraft: string;
  loader: "vanilla" | "fabric";
  loaderVersion: string | null;
  memoryMb: number;
  jvmArgs: string;
  icon: number;
  modCount: number;
  tags: string[];
  description: string;
}

export interface InstanceSnapshot {
  id: string;
  instanceId: string;
  label: string;
  createdAt: number;
  /** FNV-1a 64-bit hex integrity checksum of canonical JSON payload. */
  integrityHash: string;
  sizeBytes: number;
  payload: InstanceSnapshotPayload;
}

export interface SnapshotDiffField {
  field: string;
  before: string;
  after: string;
}

export interface MapleShareCodePayload {
  v: 1;
  kind: "instance-preset";
  label: string;
  minecraft: string;
  loader: "vanilla" | "fabric";
  loaderVersion: string | null;
  memoryMb: number;
  jvmArgs: string;
  tags: string[];
  description: string;
  exportedAt: number;
}

const STORAGE_KEY = "maple.instanceSnapshots.v1";
const MAX_SNAPSHOTS = 40;
const SHARE_PREFIX = "MAPLE1:";

/** Deterministic 64-bit FNV-1a hex hash for integrity checks (sync & browser-safe). */
export function computeIntegrityHash(input: string): string {
  let h1 = 0xdeadbeef ^ input.length;
  let h2 = 0x41c6ce57 ^ input.length;
  for (let i = 0; i < input.length; i++) {
    const ch = input.charCodeAt(i);
    h1 = Math.imul(h1 ^ ch, 2654435761);
    h2 = Math.imul(h2 ^ ch, 1597334677);
  }
  h1 = Math.imul(h1 ^ (h1 >>> 16), 2246822507) ^ Math.imul(h2 ^ (h2 >>> 13), 3266489909);
  h2 = Math.imul(h2 ^ (h2 >>> 16), 2246822507) ^ Math.imul(h1 ^ (h1 >>> 13), 3266489909);
  return (h2 >>> 0).toString(16).padStart(8, "0") + (h1 >>> 0).toString(16).padStart(8, "0");
}

function loadSnapshots(): InstanceSnapshot[] {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter((s): s is InstanceSnapshot => Boolean(s && typeof s.id === "string" && s.payload && typeof s.integrityHash === "string"))
      .slice(0, MAX_SNAPSHOTS);
  } catch {
    return [];
  }
}

let snapshots: InstanceSnapshot[] = loadSnapshots();
const listeners = new Set<() => void>();

function commit(next: InstanceSnapshot[]): void {
  snapshots = next.slice(0, MAX_SNAPSHOTS);
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(snapshots));
  } catch {
    /* ignore storage failures */
  }
  listeners.forEach((l) => l());
}

export function getSnapshots(): InstanceSnapshot[] {
  return snapshots;
}

export function createInstanceSnapshot(
  instance: InstanceView,
  label: string,
  meta?: { tags?: string[]; description?: string },
): InstanceSnapshot {
  const payload: InstanceSnapshotPayload = {
    name: instance.name,
    minecraft: instance.minecraft,
    loader: instance.loader === "fabric" ? "fabric" : "vanilla",
    loaderVersion: instance.loaderVersion ?? null,
    memoryMb: instance.memoryMb || 4096,
    jvmArgs: instance.jvmArgs || "",
    icon: instance.icon ?? 0,
    modCount: instance.modCount ?? 0,
    tags: meta?.tags ? [...meta.tags].slice(0, 8) : [],
    description: meta?.description?.slice(0, 180) ?? "",
  };
  const json = JSON.stringify(payload);
  const snap: InstanceSnapshot = {
    id: `snap-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 6)}`,
    instanceId: instance.id,
    label: label.trim().slice(0, 60) || `${instance.name} snapshot`,
    createdAt: Date.now(),
    integrityHash: computeIntegrityHash(json),
    sizeBytes: new TextEncoder().encode(json).length,
    payload,
  };
  commit([snap, ...snapshots]);
  markMilestoneFlag("firstSnapshot");
  return snap;
}

export function deleteInstanceSnapshot(id: string): void {
  commit(snapshots.filter((s) => s.id !== id));
}

export function verifySnapshotIntegrity(snap: InstanceSnapshot): boolean {
  return computeIntegrityHash(JSON.stringify(snap.payload)) === snap.integrityHash;
}

export function diffSnapshotAgainstInstance(
  snap: InstanceSnapshot,
  current: InstanceView,
): SnapshotDiffField[] {
  const diffs: SnapshotDiffField[] = [];
  const p = snap.payload;
  if (p.name !== current.name) diffs.push({ field: "Name", before: p.name, after: current.name });
  if (p.minecraft !== current.minecraft) diffs.push({ field: "Minecraft", before: p.minecraft, after: current.minecraft });
  if (p.loader !== current.loader) diffs.push({ field: "Loader", before: p.loader, after: current.loader });
  if ((p.loaderVersion ?? "") !== (current.loaderVersion ?? "")) {
    diffs.push({
      field: "Loader version",
      before: p.loaderVersion ?? "default",
      after: current.loaderVersion ?? "default",
    });
  }
  if (p.memoryMb !== (current.memoryMb || 4096)) {
    diffs.push({
      field: "Memory",
      before: `${p.memoryMb} MB`,
      after: `${current.memoryMb || 4096} MB`,
    });
  }
  if ((p.jvmArgs || "") !== (current.jvmArgs || "")) {
    diffs.push({
      field: "JVM args",
      before: p.jvmArgs || "(none)",
      after: current.jvmArgs || "(none)",
    });
  }
  if (p.modCount !== current.modCount) {
    diffs.push({
      field: "Mods count (metadata)",
      before: String(p.modCount),
      after: String(current.modCount),
    });
  }
  return diffs;
}

function toBase64Url(text: string): string {
  const bytes = new TextEncoder().encode(text);
  let binary = "";
  for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

function fromBase64Url(b64: string): string {
  const padded = b64.replace(/-/g, "+").replace(/_/g, "/").padEnd(Math.ceil(b64.length / 4) * 4, "=");
  const binary = atob(padded);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return new TextDecoder().decode(bytes);
}

/** Generate a versioned, checksum-verified Maple Share Code (never embeds scripts or secrets). */
export function generateShareCode(
  instance: InstanceView,
  meta?: { tags?: string[]; description?: string },
): string {
  const payload: MapleShareCodePayload = {
    v: 1,
    kind: "instance-preset",
    label: instance.name.trim().slice(0, 48),
    minecraft: instance.minecraft.trim().slice(0, 24),
    loader: instance.loader === "fabric" ? "fabric" : "vanilla",
    loaderVersion: instance.loaderVersion ? instance.loaderVersion.trim().slice(0, 32) : null,
    memoryMb: Math.max(512, Math.min(65536, Math.round(instance.memoryMb || 4096))),
    jvmArgs: (instance.jvmArgs || "").trim().slice(0, 256),
    tags: (meta?.tags ?? []).slice(0, 8),
    description: (meta?.description ?? "").trim().slice(0, 180),
    exportedAt: Date.now(),
  };
  const bodyJson = JSON.stringify(payload);
  const hash = computeIntegrityHash(bodyJson);
  return `${SHARE_PREFIX}${hash}.${toBase64Url(bodyJson)}`;
}

export type ShareCodeParseResult =
  | { ok: true; payload: MapleShareCodePayload; hash: string }
  | { ok: false; error: string };

/** Safely parse and validate an untrusted Maple Share Code without executing anything. */
export function parseShareCode(raw: string): ShareCodeParseResult {
  const clean = raw.trim();
  if (!clean.startsWith(SHARE_PREFIX)) {
    return { ok: false, error: "Share codes must start with MAPLE1:." };
  }
  const rest = clean.slice(SHARE_PREFIX.length);
  const dotIdx = rest.indexOf(".");
  if (dotIdx <= 0) {
    return { ok: false, error: "Malformed share code format." };
  }
  const expectedHash = rest.slice(0, dotIdx);
  const encoded = rest.slice(dotIdx + 1);
  let json: string;
  try {
    json = fromBase64Url(encoded);
  } catch {
    return { ok: false, error: "Could not decode share code data." };
  }
  const actualHash = computeIntegrityHash(json);
  if (actualHash !== expectedHash) {
    return { ok: false, error: "Share code integrity check failed. The code may be incomplete or altered." };
  }
  let parsed: unknown;
  try {
    parsed = JSON.parse(json);
  } catch {
    return { ok: false, error: "Share code payload is not valid JSON." };
  }
  if (!parsed || typeof parsed !== "object") {
    return { ok: false, error: "Invalid share code payload." };
  }
  const r = parsed as Record<string, unknown>;
  if (r.v !== 1 || r.kind !== "instance-preset") {
    return { ok: false, error: "Unsupported share code version or type." };
  }
  if (typeof r.minecraft !== "string" || !/^[0-9a-zA-Z.\-_+]{2,24}$/.test(r.minecraft)) {
    return { ok: false, error: "Share code has an invalid Minecraft version." };
  }
  const loader: "vanilla" | "fabric" = r.loader === "fabric" ? "fabric" : "vanilla";
  const payload: MapleShareCodePayload = {
    v: 1,
    kind: "instance-preset",
    label: typeof r.label === "string" && r.label.trim() ? r.label.trim().slice(0, 48) : `Shared ${r.minecraft}`,
    minecraft: r.minecraft,
    loader,
    loaderVersion: typeof r.loaderVersion === "string" && r.loaderVersion.trim() ? r.loaderVersion.trim().slice(0, 32) : null,
    memoryMb:
      typeof r.memoryMb === "number" && Number.isFinite(r.memoryMb)
        ? Math.max(512, Math.min(65536, Math.round(r.memoryMb)))
        : 4096,
    jvmArgs: typeof r.jvmArgs === "string" ? r.jvmArgs.trim().slice(0, 256) : "",
    tags: Array.isArray(r.tags) ? r.tags.filter((t): t is string => typeof t === "string").slice(0, 8) : [],
    description: typeof r.description === "string" ? r.description.trim().slice(0, 180) : "",
    exportedAt: typeof r.exportedAt === "number" ? r.exportedAt : Date.now(),
  };
  return { ok: true, payload, hash: actualHash };
}

export function useInstanceSnapshots(): InstanceSnapshot[] {
  return useSyncExternalStore(
    (cb) => {
      listeners.add(cb);
      return () => listeners.delete(cb);
    },
    getSnapshots,
    () => [],
  );
}
