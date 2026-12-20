import { useSyncExternalStore } from "react";

export interface InstanceMeta {
  instanceId: string;
  favorite: boolean;
  tags: string[];
  description: string;
  notes: string;
  /** Optional contextual Home accent override (hex string). Never alters global theme. */
  accentHex: string | null;
  /** Optional artwork path/URL displayed behind the Home hero card when this instance is active. */
  artworkUrl: string | null;
  updatedAt: number;
}

const STORAGE_KEY = "maple.instanceMeta.v1";

export const CONTEXTUAL_ACCENTS: { id: string; label: string; hex: string | null }[] = [
  { id: "maple", label: "Maple Default", hex: null },
  { id: "ember", label: "Ember Orange", hex: "#E25303" },
  { id: "moss", label: "Forest Moss", hex: "#4CAF6E" },
  { id: "sky", label: "Glacier Sky", hex: "#38BDF8" },
  { id: "amber", label: "Harvest Gold", hex: "#EAB308" },
  { id: "plum", label: "Twilight Plum", hex: "#A855F7" },
];

export const SAFE_HEX_RE = /^#[0-9a-fA-F]{6}$/;

function sanitizeMeta(id: string, raw: unknown): InstanceMeta {
  const r = raw && typeof raw === "object" ? (raw as Record<string, unknown>) : {};
  const tags = Array.isArray(r.tags)
    ? Array.from(
        new Set(
          r.tags
            .filter((t): t is string => typeof t === "string")
            .map((t) => t.trim().slice(0, 24))
            .filter(Boolean),
        ),
      ).slice(0, 8)
    : [];
  const accentHex = typeof r.accentHex === "string" && SAFE_HEX_RE.test(r.accentHex) ? r.accentHex : null;
  const artworkRaw = typeof r.artworkUrl === "string" ? r.artworkUrl.trim() : "";
  const artworkUrl =
    artworkRaw && (artworkRaw.startsWith("/") || artworkRaw.startsWith("https://")) ? artworkRaw.slice(0, 300) : null;
  return {
    instanceId: id,
    favorite: Boolean(r.favorite),
    tags,
    description: typeof r.description === "string" ? r.description.trim().slice(0, 180) : "",
    notes: typeof r.notes === "string" ? r.notes.slice(0, 800) : "",
    accentHex,
    artworkUrl,
    updatedAt: typeof r.updatedAt === "number" ? r.updatedAt : Date.now(),
  };
}

function loadAll(): Record<string, InstanceMeta> {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return {};
    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== "object") return {};
    const out: Record<string, InstanceMeta> = {};
    for (const [id, val] of Object.entries(parsed)) {
      if (id && id.length <= 128) out[id] = sanitizeMeta(id, val);
    }
    return out;
  } catch {
    return {};
  }
}

let store: Record<string, InstanceMeta> = loadAll();
const listeners = new Set<() => void>();

function commit(next: Record<string, InstanceMeta>): void {
  store = next;
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(store));
  } catch {
    /* ignore storage failures */
  }
  listeners.forEach((l) => l());
}

export function getInstanceMeta(instanceId: string | null | undefined): InstanceMeta {
  if (!instanceId) {
    return {
      instanceId: "",
      favorite: false,
      tags: [],
      description: "",
      notes: "",
      accentHex: null,
      artworkUrl: null,
      updatedAt: 0,
    };
  }
  return (
    store[instanceId] ?? {
      instanceId,
      favorite: false,
      tags: [],
      description: "",
      notes: "",
      accentHex: null,
      artworkUrl: null,
      updatedAt: 0,
    }
  );
}

export function getAllInstanceMeta(): Record<string, InstanceMeta> {
  return store;
}

export function updateInstanceMeta(
  instanceId: string,
  patch: Partial<Omit<InstanceMeta, "instanceId" | "updatedAt">>,
): InstanceMeta {
  const prev = getInstanceMeta(instanceId);
  const nextMeta = sanitizeMeta(instanceId, { ...prev, ...patch, updatedAt: Date.now() });
  commit({ ...store, [instanceId]: nextMeta });
  return nextMeta;
}

export function toggleInstanceFavorite(instanceId: string): boolean {
  const prev = getInstanceMeta(instanceId);
  const next = updateInstanceMeta(instanceId, { favorite: !prev.favorite });
  return next.favorite;
}

export function collectAllTags(metaMap: Record<string, InstanceMeta>): string[] {
  const set = new Set<string>();
  for (const m of Object.values(metaMap)) {
    for (const tag of m.tags) set.add(tag);
  }
  return Array.from(set).sort((a, b) => a.localeCompare(b));
}

export function useInstanceMetaMap(): Record<string, InstanceMeta> {
  return useSyncExternalStore(
    (cb) => {
      listeners.add(cb);
      return () => listeners.delete(cb);
    },
    getAllInstanceMeta,
    () => ({}),
  );
}
