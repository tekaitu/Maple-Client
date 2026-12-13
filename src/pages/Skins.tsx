import { useCallback, useEffect, useMemo, useRef, useState, type ChangeEvent, type DragEvent, type FormEvent } from "react";
import { api, errorMessage } from "../api/client";
import type { MapleCosmeticItem, OwnedCape, SkinEntry, SkinModel } from "../api/types";
import { Button } from "../components/Button";
import {
  PlusIcon,
  RefreshArrowIcon,
  ShirtIcon,
  TrashIcon,
  UploadIcon,
  WarningIcon,
} from "../components/Icons";
import { SkinViewer } from "../components/SkinViewer";
import type { PreviewCosmeticLayer } from "../components/SkinModel";
import { SkinHead } from "../components/SkinHead";
import { FrontIcon, PixelHead } from "../components/FrontPrimitives";
import { parseBbModel, type ParsedBbModel } from "../core/bbmodel";
import type { CapeSpriteSheetSpec } from "../core/capeFormat";
import { getOrAssignOfflineSkin } from "../core/defaultSkins";
import { Badge, Banner, Skeleton } from "../components/ui";
import { formatCosmeticKind } from "../core/maplePlatform";
import { usePlayerAppearance } from "../hooks/useAppearance";
import type { AppData } from "../hooks/useAppData";
import { usePlayAs } from "../hooks/usePlayAs";
import type { PageId } from "../components/Navigation";

const APPLIED_KEY = "maple.appliedSkin";
const PREVIOUS_KEY = "maple.previousSkin";
const LEGACY_KEYS: Record<string, string> = {
  [APPLIED_KEY]: "cirrus.appliedSkin",
  [PREVIOUS_KEY]: "cirrus.previousSkin",
};

function read(key: string): string | null {
  try {
    const val = window.localStorage.getItem(key);
    if (val !== null) return val;
    const legacyKey = LEGACY_KEYS[key];
    if (legacyKey) {
      const legacy = window.localStorage.getItem(legacyKey);
      if (legacy !== null) {
        window.localStorage.setItem(key, legacy);
        window.localStorage.removeItem(legacyKey);
        return legacy;
      }
    }
    return null;
  } catch {
    return null;
  }
}

function remember(key: string, value: string | null) {
  try {
    if (value) window.localStorage.setItem(key, value);
    else window.localStorage.removeItem(key);
    const legacyKey = LEGACY_KEYS[key];
    if (legacyKey) window.localStorage.removeItem(legacyKey);
  } catch {
    /* only used to mark which skin is in use */
  }
}

const MODEL_LABEL: Record<SkinModel, string> = { classic: "Classic", slim: "Slim" };

/** Reads a chosen file as base64 (without the "data:" prefix). */
function readFileBase64(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(new Error("The file could not be read."));
    reader.onload = () => {
      const text = String(reader.result ?? "");
      resolve(text.slice(text.indexOf(",") + 1));
    };
    reader.readAsDataURL(file);
  });
}

function sourceLabel(source: string): string {
  if (source.startsWith("player:")) return `Copied from ${source.slice(7)}`;
  if (source === "url") return "From a link";
  return "From a file";
}

type CosmeticFilter = "all" | "capes" | "wings" | "hats" | "pets";

const COSMETIC_FILTERS: ReadonlyArray<{ id: CosmeticFilter; label: string }> = [
  { id: "all", label: "All" },
  { id: "capes", label: "Capes" },
  { id: "wings", label: "Wings" },
  { id: "hats", label: "Hats" },
  { id: "pets", label: "Pets" },
];

function matchesCosmeticFilter(kind: string, filter: CosmeticFilter): boolean {
  if (filter === "all") return true;
  const k = kind.trim().toLowerCase();
  if (filter === "capes") return k.includes("cape") || k.includes("cloak");
  if (filter === "wings") return k.includes("wing");
  if (filter === "hats") return k.includes("hat") || k.includes("helm") || k.includes("head");
  if (filter === "pets") return k.includes("pet") || k.includes("companion");
  return false;
}

function safeAssetUrl(raw?: string | null): string | null {
  if (!raw) return null;
  const trimmed = raw.trim();
  if (trimmed.startsWith("data:image/png;base64,")) return trimmed;
  if (!trimmed.startsWith("https://")) return null;
  try {
    const u = new URL(trimmed);
    return u.protocol === "https:" ? u.toString() : null;
  } catch {
    return null;
  }
}

const bbModelMemoryCache = new Map<string, ParsedBbModel | null>();
const verifiedPngMemoryCache = new Map<string, string | null>();
const pendingAssetFetches = new Map<string, Promise<unknown>>();

async function loadVerifiedBbModel(
  url: string,
  sha256: string | null | undefined,
  kind: string,
): Promise<ParsedBbModel | null> {
  const key = `${url}#${sha256 ?? ""}`;
  if (bbModelMemoryCache.has(key)) return bbModelMemoryCache.get(key) ?? null;
  const existing = pendingAssetFetches.get(`bb:${key}`);
  if (existing) return (await existing) as ParsedBbModel | null;
  const work = (async (): Promise<ParsedBbModel | null> => {
    try {
      if (typeof api.mapleFetchVerifiedCosmeticAsset !== "function") return null;
      const rawJson = await api.mapleFetchVerifiedCosmeticAsset(url, sha256 ?? null, "bbmodel");
      const parsed = parseBbModel(rawJson, kind);
      bbModelMemoryCache.set(key, parsed);
      return parsed;
    } catch {
      bbModelMemoryCache.set(key, null);
      return null;
    } finally {
      pendingAssetFetches.delete(`bb:${key}`);
    }
  })();
  pendingAssetFetches.set(`bb:${key}`, work);
  return work;
}

async function loadVerifiedPng(
  url: string,
  sha256: string | null | undefined,
): Promise<string | null> {
  if (url.startsWith("data:image/png;base64,")) return url;
  const key = `${url}#${sha256 ?? ""}`;
  if (verifiedPngMemoryCache.has(key)) return verifiedPngMemoryCache.get(key) ?? null;
  const existing = pendingAssetFetches.get(`png:${key}`);
  if (existing) return (await existing) as string | null;
  const work = (async (): Promise<string | null> => {
    try {
      if (typeof api.mapleFetchVerifiedCosmeticAsset !== "function") return null;
      const dataUrl = await api.mapleFetchVerifiedCosmeticAsset(url, sha256 ?? null, "png");
      verifiedPngMemoryCache.set(key, dataUrl);
      return dataUrl;
    } catch {
      verifiedPngMemoryCache.set(key, null);
      return null;
    } finally {
      pendingAssetFetches.delete(`png:${key}`);
    }
  })();
  pendingAssetFetches.set(`png:${key}`, work);
  return work;
}

/**
 * Skins: the signed-in account's real Minecraft character in the middle, its own
 * skin, arm model and equipped cape on screen, and the ways to change that skin
 * through the account. Everything the figure shows is the appearance Mojang
 * returns for this account; the library only holds skins the player added or
 * uploaded themselves.
 */
export function SkinsPage({ data, onNavigate }: { data: AppData; onNavigate: (page: PageId) => void }) {
  const [skins, setSkins] = useState<SkinEntry[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [notice, setNotice] = useState<{ tone: "good" | "bad"; text: string } | null>(null);
  const [input, setInput] = useState("");
  const [newModel, setNewModel] = useState<SkinModel>("classic");
  const [busy, setBusy] = useState(false);
  const [applied, setApplied] = useState<string | null>(() => read(APPLIED_KEY));
  const [previous, setPrevious] = useState<string | null>(() => read(PREVIOUS_KEY));
  const [confirmDelete, setConfirmDelete] = useState<string | null>(null);
  const [dropping, setDropping] = useState(false);
  const [preview, setPreview] = useState<"account" | "library">("account");
  // The arm type the figure is drawn with right now. A library skin's saved
  // model is the truth, but the toggle updates this first so the preview
  // changes the moment it is clicked, then follows the saved copy.
  const [previewModel, setPreviewModel] = useState<SkinModel | null>(null);
  const [capes, setCapes] = useState<OwnedCape[] | null>(null);
  const [capeId, setCapeId] = useState<string | null>(null);
  const [cosmeticTab, setCosmeticTab] = useState<"owned" | "catalog">("owned");
  const [cosmeticFilter, setCosmeticFilter] = useState<CosmeticFilter>("all");
  const [selectedCosmeticId, setSelectedCosmeticId] = useState<string | null>(null);
  const [previewCosmeticId, setPreviewCosmeticId] = useState<string | null>(null);
  const [previewDisabled, setPreviewDisabled] = useState(false);
  const [previewBbModel, setPreviewBbModel] = useState<ParsedBbModel | null>(null);
  const [previewModelLoading, setPreviewModelLoading] = useState(false);
  const [resolvedLayers, setResolvedLayers] = useState<PreviewCosmeticLayer[]>([]);
  const [previewMapleCapeDataUrl, setPreviewMapleCapeDataUrl] = useState<string | null>(null);
  const fileRef = useRef<HTMLInputElement>(null);

  const playAs = usePlayAs();
  const offlineMode = playAs.mode === "offline";
  const offlineName = offlineMode ? playAs.name.trim() : "";
  const account = data.account.state;
  const player = account.phase === "signedIn" ? account.profile : null;
  const { appearance, loading, error, reload } = usePlayerAppearance(player?.id ?? null);
  const assignedDefaultSkin = useMemo(
    () => getOrAssignOfflineSkin(offlineMode ? offlineName : null),
    [offlineMode, offlineName],
  );

  const reloadLibrary = useCallback(async () => {
    try {
      const list = await api.listSkins();
      setSkins(list);
      setLoadError(null);
      setSelectedId((cur) => (cur && list.some((s) => s.id === cur) ? cur : (list[0]?.id ?? null)));
    } catch (e) {
      setLoadError(errorMessage(e));
      setSkins([]);
    }
  }, []);
  useEffect(() => {
    void reloadLibrary();
  }, [reloadLibrary]);

  // A new account means a new character: show it, not a skin from the old one.
  useEffect(() => {
    setPreview("account");
    setConfirmDelete(null);
    setPreviewModel(null);
  }, [player?.id]);

  // The capes this account owns, read from Minecraft's own profile. Without a
  // session the equipped cape from the appearance request is used instead.
  useEffect(() => {
    setCapes(null);
    setCapeId(null);
    if (!player?.id) return;
    let live = true;
    void (async () => {
      try {
        const list = await api.accountCapes();
        if (live) setCapes(list);
      } catch {
        if (live) setCapes([]);
      }
    })();
    return () => {
      live = false;
    };
  }, [player?.id]);

  const selected = skins?.find((s) => s.id === selectedId) ?? null;
  const showingLibrary = preview === "library" && selected !== null;
  const accountModel = appearance?.model ?? "classic";
  // The toggle wins for the moment it takes the library to save the new type.
  const stageModel: SkinModel = showingLibrary
    ? (previewModel ?? selected?.model ?? accountModel)
    : accountModel;

  const effectiveModel: "Steve" | "Alex" = showingLibrary
    ? stageModel === "classic"
      ? "Steve"
      : "Alex"
    : player && appearance
      ? appearance.model === "classic"
        ? "Steve"
        : "Alex"
      : assignedDefaultSkin.model === "classic"
        ? "Steve"
        : "Alex";

  // Every cape this account can show: the full library when Minecraft lists
  // it, otherwise the one cape the session profile reports as equipped.
  const ownedCapes: OwnedCape[] =
    capes && capes.length > 0
      ? capes
      : appearance?.cape
        ? [{ id: "account", alias: "Minecraft cape", active: true, cape: appearance.cape }]
        : [];
  const chosenCape =
    capeId === "none"
      ? null
      : (ownedCapes.find((c) => c.id === capeId) ?? ownedCapes.find((c) => c.active) ?? ownedCapes[0] ?? null);

  const mapleOwnedCosmetics = useMemo<MapleCosmeticItem[]>(() => {
    const raw = data.maple?.snapshot?.cosmetics ?? [];
    return raw.filter((c) => c.owned !== false).map((c) => ({ ...c, owned: true }));
  }, [data.maple?.snapshot?.cosmetics]);

  const mapleCatalogCosmetics = useMemo<MapleCosmeticItem[]>(() => {
    const ownedMap = new Map(mapleOwnedCosmetics.map((c) => [c.id, c]));
    const catalog = data.maple?.snapshot?.catalogCosmetics ?? [];
    const merged = new Map<string, MapleCosmeticItem>();
    for (const item of catalog) {
      const own = ownedMap.get(item.id);
      merged.set(item.id, {
        ...item,
        owned: Boolean(own) || item.owned === true,
        equipped: own ? own.equipped : Boolean(item.equipped),
      });
    }
    for (const item of data.maple?.snapshot?.cosmetics ?? []) {
      if (!merged.has(item.id)) {
        const own = ownedMap.get(item.id);
        merged.set(item.id, {
          ...item,
          owned: Boolean(own) || item.owned === true,
          equipped: own ? own.equipped : Boolean(item.equipped),
        });
      }
    }
    return Array.from(merged.values());
  }, [data.maple?.snapshot?.catalogCosmetics, data.maple?.snapshot?.cosmetics, mapleOwnedCosmetics]);

  const visibleCosmetics = useMemo(() => {
    const source = cosmeticTab === "catalog" ? mapleCatalogCosmetics : mapleOwnedCosmetics;
    return source.filter((c) => matchesCosmeticFilter(c.kind, cosmeticFilter));
  }, [cosmeticTab, cosmeticFilter, mapleCatalogCosmetics, mapleOwnedCosmetics]);

  const activeCosmeticDetail = useMemo(
    () =>
      visibleCosmetics.find((c) => c.id === selectedCosmeticId) ??
      mapleCatalogCosmetics.find((c) => c.id === selectedCosmeticId) ??
      visibleCosmetics[0] ??
      null,
    [visibleCosmetics, mapleCatalogCosmetics, selectedCosmeticId],
  );

  const previewCosmetic = useMemo(() => {
    if (previewDisabled) return null;
    if (previewCosmeticId) {
      return mapleCatalogCosmetics.find((c) => c.id === previewCosmeticId) ?? null;
    }
    return mapleOwnedCosmetics.find((c) => c.equipped) ?? null;
  }, [previewDisabled, previewCosmeticId, mapleCatalogCosmetics, mapleOwnedCosmetics]);

  const activeCosmeticItems = useMemo(() => {
    if (previewDisabled) return [] as MapleCosmeticItem[];
    const list: MapleCosmeticItem[] = [];
    const seenIds = new Set<string>();
    const addIfModel = (item: MapleCosmeticItem) => {
      if (seenIds.has(item.id)) return;
      if (matchesCosmeticFilter(item.kind, "capes")) return;
      seenIds.add(item.id);
      list.push(item);
    };
    for (const item of mapleOwnedCosmetics) {
      if (item.equipped) addIfModel(item);
    }
    if (previewCosmetic) addIfModel(previewCosmetic);
    return list;
  }, [previewDisabled, mapleOwnedCosmetics, previewCosmetic]);

  useEffect(() => {
    if (activeCosmeticItems.length === 0) {
      setResolvedLayers([]);
      setPreviewBbModel(null);
      setPreviewModelLoading(false);
      return;
    }
    let cancelled = false;
    setPreviewModelLoading(true);
    void Promise.all(
      activeCosmeticItems.map(async (item): Promise<PreviewCosmeticLayer | null> => {
        if (item.modelFormat?.toLowerCase() !== "bbmodel" || !item.modelUrl) return null;
        const mUrl = safeAssetUrl(item.modelUrl);
        if (!mUrl) return null;
        const tUrl = safeAssetUrl(item.textureUrl);
        const [model, tex] = await Promise.all([
          loadVerifiedBbModel(mUrl, item.modelSha256, item.kind),
          tUrl ? loadVerifiedPng(tUrl, item.textureSha256) : Promise.resolve(null),
        ]);
        if (!model) return null;
        return {
          id: item.id,
          kind: item.kind,
          model,
          texture: tex ?? model.textureDataUrl,
        };
      }),
    )
      .then((results) => {
        if (cancelled) return;
        const layers = results.filter((l): l is PreviewCosmeticLayer => l !== null);
        setResolvedLayers(layers);
        const focusedId = previewCosmetic?.id;
        const focusedLayer = focusedId ? layers.find((l) => l.id === focusedId) : layers[0];
        setPreviewBbModel(focusedLayer?.model ?? null);
      })
      .finally(() => {
        if (!cancelled) setPreviewModelLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [activeCosmeticItems, previewCosmetic?.id]);

  const activeMapleCapeItem = useMemo(() => {
    if (previewDisabled) return null;
    if (previewCosmetic && matchesCosmeticFilter(previewCosmetic.kind, "capes")) {
      return previewCosmetic;
    }
    return mapleOwnedCosmetics.find((c) => c.equipped && matchesCosmeticFilter(c.kind, "capes")) ?? null;
  }, [previewDisabled, previewCosmetic, mapleOwnedCosmetics]);

  useEffect(() => {
    const rawUrl = safeAssetUrl(activeMapleCapeItem?.textureUrl);
    if (!activeMapleCapeItem || !rawUrl) {
      setPreviewMapleCapeDataUrl(null);
      return;
    }
    let cancelled = false;
    void loadVerifiedPng(rawUrl, activeMapleCapeItem.textureSha256).then((dataUrl) => {
      if (!cancelled) setPreviewMapleCapeDataUrl(dataUrl);
    });
    return () => {
      cancelled = true;
    };
  }, [activeMapleCapeItem]);

  const effectivePreviewCape =
    capeId === "none"
      ? null
      : capeId !== null
        ? (chosenCape?.cape ?? previewMapleCapeDataUrl ?? null)
        : (previewMapleCapeDataUrl ?? chosenCape?.cape ?? null);

  const effectiveCapeAnimation: CapeSpriteSheetSpec | null =
    effectivePreviewCape && effectivePreviewCape === previewMapleCapeDataUrl
      ? (activeMapleCapeItem?.animation ?? null)
      : null;

  const isMapleCapeActive = Boolean(
    effectivePreviewCape && previewMapleCapeDataUrl && effectivePreviewCape === previewMapleCapeDataUrl,
  );

  const run = async (work: () => Promise<SkinEntry | void>, done: (r: SkinEntry | void) => string) => {
    setBusy(true);
    setNotice(null);
    try {
      const result = await work();
      setNotice({ tone: "good", text: done(result) });
    } catch (e) {
      setNotice({ tone: "bad", text: errorMessage(e) });
    } finally {
      setBusy(false);
    }
  };

  const addFile = (file: File) => {
    if (!/\.png$/i.test(file.name) && file.type !== "image/png") {
      setNotice({ tone: "bad", text: "Choose a PNG skin: Maple only sends PNG files to Minecraft." });
      return;
    }
    void run(
      async () => {
        const base64 = await readFileBase64(file);
        const name = file.name.replace(/\.png$/i, "").slice(0, 32) || "My skin";
        const added = await api.addSkinFile(name, newModel, base64);
        await reloadLibrary();
        setSelectedId(added.id);
        setPreview("library");
        return added;
      },
      (r) => `Added “${(r as SkinEntry).name}”. Check it, then apply it to your account.`,
    );
  };

  const onFile = (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = "";
    if (file) addFile(file);
  };

  const onDrop = (e: DragEvent<HTMLDivElement>) => {
    e.preventDefault();
    setDropping(false);
    const file = e.dataTransfer.files?.[0];
    if (file) addFile(file);
  };

  const addFromInput = (e: FormEvent) => {
    e.preventDefault();
    const text = input.trim();
    if (!text) {
      setNotice({ tone: "bad", text: "Enter a Minecraft username or a skin link first." });
      return;
    }
    const isLink = /^https?:\/\//i.test(text);
    void run(
      async () => {
        const added = isLink ? await api.addSkinUrl(text, "Skin from a link", newModel) : await api.addSkinPlayer(text);
        setInput("");
        await reloadLibrary();
        setSelectedId(added.id);
        setPreview("library");
        return added;
      },
      (r) => `Added “${(r as SkinEntry).name}”.`,
    );
  };

  const changeModel = (model: SkinModel) => {
    if (!selected) return;
    // Draw the new arm type immediately, then save it. No second upload and no
    // second click: the figure follows the toggle straight away.
    setPreviewModel(model);
    setBusy(true);
    setNotice(null);
    void api
      .setSkinModel(selected.id, model)
      .then(async () => {
        await reloadLibrary();
        setPreviewModel(null);
        setNotice({ tone: "good", text: `Skin type changed to ${MODEL_LABEL[model]}.` });
      })
      .catch((e: unknown) => {
        setPreviewModel(null);
        setNotice({ tone: "bad", text: errorMessage(e) });
      })
      .finally(() => setBusy(false));
  };

  const chooseModelPref = (model: "Steve" | "Alex") => {
    if (selected && showingLibrary) {
      changeModel(model === "Steve" ? "classic" : "slim");
    }
  };

  const apply = () => {
    if (!selected) return;
    const target = selected;
    void run(
      async () => {
        await api.applySkin(target.id);
        // Keep the skin that was in use so it can be restored with one click.
        if (applied && applied !== target.id) {
          remember(PREVIOUS_KEY, applied);
          setPrevious(applied);
        }
        remember(APPLIED_KEY, target.id);
        setApplied(target.id);
        setPreview("account");
        // Ask Mojang for the account's new look instead of keeping the old figure.
        reload();
      },
      () => `“${target.name}” is now your skin. It shows up in game after the next launch.`,
    );
  };

  const restorePrevious = () => {
    const target = skins?.find((s) => s.id === previous);
    if (!target) return;
    const before = applied;
    void run(
      async () => {
        await api.applySkin(target.id);
        remember(APPLIED_KEY, target.id);
        remember(PREVIOUS_KEY, before);
        setApplied(target.id);
        setPrevious(before);
        setSelectedId(target.id);
        setPreview("account");
        reload();
      },
      () => `Restored “${target.name}”.`,
    );
  };

  const remove = (id: string) => {
    if (confirmDelete !== id) {
      setConfirmDelete(id);
      return;
    }
    setConfirmDelete(null);
    void run(
      async () => {
        await api.removeSkin(id);
        await reloadLibrary();
      },
      () => "Skin removed from the library.",
    );
  };

  const saveAccountSkin = () => {
    if (!player) return;
    void run(
      async () => {
        const added = await api.addSkinPlayer(player.name);
        await reloadLibrary();
        setSelectedId(added.id);
        return added;
      },
      () => "Your current skin was saved to the library.",
    );
  };

  const applyBlocked = !player
    ? "Sign in with Microsoft to change your account's skin. Offline players have no account skin."
    : null;

  return (
    <div className="page studio-page">
      <header className="page-head">
        <p className="eyebrow">Skins &amp; capes</p>
        <h1>Skins</h1>
        <p className="muted">
          {player
            ? `${player.name}'s Minecraft character, read from the account Maple is signed in with.`
            : "Sign in with Microsoft to see and change your Minecraft character."}
        </p>
      </header>

      {notice && (
        <Banner tone={notice.tone} title={notice.tone === "good" ? "Done" : "That did not work"}>
          {notice.text}
        </Banner>
      )}
      {loadError && (
        <Banner tone="warn" title="Your saved skins are only available in the desktop app">
          {loadError}
        </Banner>
      )}

      <div className="studio-grid">
        <section className="studio-stage-card" aria-label="Skin preview">
          <div
            className={`studio-stage ${dropping ? "is-dropping" : ""}`.trim()}
            onDragOver={(e) => {
              e.preventDefault();
              setDropping(true);
            }}
            onDragLeave={() => setDropping(false)}
            onDrop={onDrop}
          >
            {!player && !showingLibrary ? (
              <>
                <div className="studio-figure">
                  <SkinViewer
                    key={`default-preview-${assignedDefaultSkin.id}`}
                    skin={assignedDefaultSkin.texture}
                    model={assignedDefaultSkin.model}
                    cape={previewMapleCapeDataUrl}
                    capeAnimation={effectiveCapeAnimation}
                    cosmetics={resolvedLayers}
                    initialScale={11}
                    label={`${offlineMode ? "Offline random" : "Default"} Minecraft character preview`}
                  />
                </div>
                <div className="studio-badge-row">
                  <span className="studio-badge">
                    {assignedDefaultSkin.model === "classic" ? "Classic" : "Slim"} model
                  </span>
                  <span className="studio-badge">
                    {offlineMode ? "Random offline skin" : "Automatic default look"}
                  </span>
                  {previewCosmetic && (
                    <span className="studio-badge studio-badge-accent">
                      {previewCosmetic.name}
                      {previewModelLoading ? " · loading 3D…" : previewBbModel ? " · 3D" : ""}
                    </span>
                  )}
                </div>
                <div className="studio-stage-signedout">
                  <p className="muted small">
                    {offlineMode
                      ? "Offline mode automatically assigns a random default Minecraft skin."
                      : "Sign in with Microsoft to load your own skin and cape."}
                  </p>
                  <Button variant="primary" size="sm" onClick={() => onNavigate("accounts")}>
                    {offlineMode ? "Manage account" : "Sign in with Microsoft"}
                  </Button>
                </div>
              </>
            ) : !player && showingLibrary && selected ? (
              <>
                <div className="studio-figure">
                  <SkinViewer
                    key={`library-${selected.id}`}
                    skin={selected.dataUrl}
                    model={stageModel}
                    legacy={false}
                    cape={previewMapleCapeDataUrl}
                    capeAnimation={effectiveCapeAnimation}
                    cosmetics={resolvedLayers}
                    initialScale={11}
                    label={`${selected.name}, ${MODEL_LABEL[stageModel]} model, preview`}
                  />
                </div>
                <div className="studio-badge-row">
                  <span className="studio-badge">{MODEL_LABEL[stageModel]} model</span>
                  <span className="studio-badge">Preview only</span>
                  {applied !== selected.id && (
                    <span className="studio-badge studio-badge-accent">Not applied yet</span>
                  )}
                </div>
              </>
            ) : loading && !appearance ? (
              <div className="studio-stage-loading" role="status" aria-label="Loading your Minecraft character">
                <Skeleton lines={4} label="Loading your Minecraft character" />
              </div>
            ) : !appearance ? (
              <div className="studio-stage-empty" role="alert">
                <span className="studio-stage-icon studio-stage-icon-bad" aria-hidden="true">
                  <WarningIcon />
                </span>
                <h2>Your character could not be loaded</h2>
                <p className="muted small">{error ?? "Minecraft did not return a skin for this account."}</p>
                <Button variant="secondary" size="md" icon={<RefreshArrowIcon />} onClick={reload}>
                  Try again
                </Button>
              </div>
            ) : (
              <>
                <div className="studio-figure">
                  <SkinViewer
                    key={`${showingLibrary ? "library" : "account"}-${showingLibrary ? selected?.id : appearance.id}`}
                    skin={showingLibrary && selected ? selected.dataUrl : appearance.skin}
                    model={stageModel}
                    legacy={showingLibrary ? false : (appearance.legacy ?? false)}
                    cape={effectivePreviewCape}
                    capeAnimation={effectiveCapeAnimation}
                    cosmetics={resolvedLayers}
                    initialScale={11}
                    label={
                      showingLibrary && selected
                        ? `${selected.name}, ${MODEL_LABEL[stageModel]} model, preview${effectivePreviewCape ? ", cape" : ""}`
                        : `${appearance.name}, ${MODEL_LABEL[appearance.model]} model${effectivePreviewCape ? ", cape" : ""}`
                    }
                  />
                </div>
                <div className="studio-badge-row">
                  <span className="studio-badge">{MODEL_LABEL[stageModel]} model</span>
                  <span className="studio-badge">
                    {showingLibrary
                      ? isMapleCapeActive
                        ? "Maple cape"
                        : "Preview only"
                      : isMapleCapeActive
                        ? "Maple cape"
                        : effectivePreviewCape
                          ? "Account cape"
                          : "No cape"}
                  </span>
                  {previewCosmetic && (
                    <span className="studio-badge studio-badge-accent">
                      {previewCosmetic.name}
                      {previewModelLoading ? " · loading 3D…" : previewBbModel ? " · 3D .bbmodel" : ""}
                    </span>
                  )}
                  {showingLibrary && applied !== selected?.id && (
                    <span className="studio-badge studio-badge-accent">Not applied yet</span>
                  )}
                </div>
              </>
            )}
            <div className="studio-drop">
              <UploadIcon />
              <span>Drop a 64 × 64 PNG skin here</span>
            </div>
          </div>

          <div className="studio-toolbar">
            <div className="studio-toolbar-end">
              {showingLibrary && (
                <Button size="sm" variant="ghost" onClick={() => setPreview("account")}>
                  Back to my character
                </Button>
              )}
              <span className={`studio-sync studio-sync-${error ? "bad" : loading ? "busy" : "good"}`}>
                <span className="dot" aria-hidden="true" />
                {error ? "Out of sync" : loading ? "Syncing…" : "In sync with Minecraft"}
              </span>
            </div>
          </div>
        </section>

        <aside className="studio-side">
          <section className="studio-panel" aria-label="Account appearance">
            <div className="studio-panel-head">
              <h2>Your account</h2>
              {player && <Badge tone="info">{appearance ? MODEL_LABEL[accountModel] : "Loading"}</Badge>}
            </div>
            {player ? (
              <>
                <p className="studio-account-name">{player.name}</p>
                <dl className="studio-facts">
                  <div>
                    <dt>Skin</dt>
                    <dd>{appearance ? "From your Minecraft profile" : loading ? "Loading…" : "Unavailable"}</dd>
                  </div>
                  <div>
                    <dt>Cape</dt>
                    <dd className="studio-cape-fact">
                      {appearance?.cape ? "Equipped and synced" : "No cape equipped"}
                    </dd>
                  </div>
                </dl>
                {!appearance?.cape && (
                  <p className="muted small">
                    Capes can only be equipped on minecraft.net. Maple shows the cape your account already owns and
                    never adds one that is not there.
                  </p>
                )}
                <div className="studio-panel-actions">
                  <Button
                    size="sm"
                    variant="secondary"
                    icon={<RefreshArrowIcon />}
                    loading={loading}
                    loadingLabel="Refreshing…"
                    onClick={reload}
                  >
                    Refresh
                  </Button>
                  <Button size="sm" variant="ghost" disabled={busy || !appearance} onClick={saveAccountSkin}>
                    Save skin to library
                  </Button>
                </div>
              </>
            ) : (
              <p className="muted small">
                Sign in with Microsoft to load the character, skin and cape that belong to your account.
              </p>
            )}
          </section>

          <section className="studio-panel" aria-label="Character model">
            <div className="panel-top">
              <div>
                <span className="section-kicker">PLAYER PROFILE</span>
                <h2>Character model</h2>
              </div>
              <span className={`connected-pill ${!player && !offlineMode ? "is-off" : ""}`}>
                <i /> {player ? "Connected" : offlineMode ? "Offline" : "Signed out"}
              </span>
            </div>

            <div className="player-profile">
              <div className="avatar-large">
                <SkinHead
                  uuid={player?.id ?? null}
                  name={player?.name ?? (offlineName || "Offline")}
                  size={57}
                  model={effectiveModel}
                  skinUrl={!player && !showingLibrary ? assignedDefaultSkin.texture : undefined}
                />
              </div>
              <div className="player-copy">
                <strong>
                  {player ? player.name : offlineName || (offlineMode ? "No offline name" : "Random default")}
                </strong>
                <small>
                  {player
                    ? "UUID synced with Microsoft"
                    : offlineMode
                      ? "Random offline skin assigned automatically"
                      : "Sign in with Microsoft to use a custom skin"}
                </small>
              </div>
            </div>

            {showingLibrary ? (
              <div className="model-selector" aria-label="Choose player model">
                {(["Steve", "Alex"] as const).map((model) => (
                  <button
                    key={model}
                    type="button"
                    className={effectiveModel === model ? "is-selected" : ""}
                    onClick={() => chooseModelPref(model)}
                  >
                    <PixelHead small model={model} />
                    <span>
                      <strong>{model}</strong>
                      <small>{model === "Steve" ? "Classic arms" : "Slim arms"}</small>
                    </span>
                    {effectiveModel === model && <FrontIcon name="check" size={15} />}
                  </button>
                ))}
              </div>
            ) : !player ? (
              <p className="muted small">
                Offline players receive a randomly assigned Minecraft default skin automatically.
              </p>
            ) : null}
          </section>

          <section className="studio-panel" aria-label="Capes">
            <div className="studio-panel-head">
              <h2>Capes</h2>
              {player && (
                <Badge tone={ownedCapes.length ? "good" : "info"}>
                  {ownedCapes.length ? `${ownedCapes.length} owned` : "None"}
                </Badge>
              )}
            </div>
            {!player ? (
              <p className="muted small">Sign in with Microsoft to see the capes your account owns.</p>
            ) : !appearance ? (
              <p className="muted small">{loading ? "Loading your capes…" : "Capes are unavailable for this account."}</p>
            ) : ownedCapes.length > 0 ? (
              <>
                <div className="cape-options" role="radiogroup" aria-label="Capes on this account">
                  {ownedCapes.map((cape) => {
                    const on = chosenCape?.id === cape.id;
                    return (
                      <button
                        key={cape.id}
                        type="button"
                        role="radio"
                        aria-checked={on}
                        aria-label={`${cape.alias}${cape.active ? ", equipped" : ""}`}
                        className={`cape-option ${on ? "cape-option-on" : ""}`.trim()}
                        onClick={() => setCapeId(cape.id)}
                      >
                        <span className="cape-art" aria-hidden="true">
                          {cape.cape ? (
                            <span className="cape-art-crop" style={{ backgroundImage: `url(${cape.cape})` }} />
                          ) : (
                            <ShirtIcon />
                          )}
                        </span>
                        <span className="cape-option-name">
                          <span>{cape.alias}</span>
                          {cape.active && <Badge tone="good">Equipped</Badge>}
                        </span>
                      </button>
                    );
                  })}
                  <button
                    type="button"
                    role="radio"
                    aria-checked={chosenCape === null}
                    aria-label="Hide cape"
                    className={`cape-option ${chosenCape === null ? "cape-option-on" : ""}`.trim()}
                    onClick={() => setCapeId("none")}
                  >
                    <span className="cape-art cape-art-off" aria-hidden="true">
                      <ShirtIcon />
                    </span>
                    <span className="cape-option-name">
                      <span>Hide cape</span>
                    </span>
                  </button>
                </div>
                <p className="muted small">
                  These are the capes your account owns, synced from Minecraft. Pick one to preview it on the figure;
                  Minecraft has no public way for another launcher to change a cape, so equip it on minecraft.net and
                  it then appears here as equipped.
                </p>
              </>
            ) : (
              <>
                <p className="muted small">No cape is equipped on this account.</p>
                <p className="muted small">
                  Capes are granted by Mojang or event organisers. Once your account has one, it is shown here and on the
                  figure above; Maple never adds a cape that is not there.
                </p>
              </>
            )}
            <p className="muted small">
              Owned or catalog Maple capes automatically preview above and sync in-game through Maple Core.
            </p>
          </section>

          <section className="studio-panel" aria-label="Change skin">
            <div className="studio-panel-head">
              <h2>Change skin</h2>
            </div>
            <p className="muted small">
              Upload a 64 × 64 PNG or copy a skin from a username or link. Pick it in the library, then apply it to your
              account.
            </p>

            <button type="button" className="studio-upload" disabled={busy} onClick={() => fileRef.current?.click()}>
              <span className="studio-upload-icon" aria-hidden="true">
                <UploadIcon />
              </span>
              <span>
                <strong>Choose a PNG file</strong>
                <span className="muted small">or drop it on the preview</span>
              </span>
            </button>
            <input
              ref={fileRef}
              type="file"
              accept="image/png"
              aria-label="Skin file"
              className="visually-hidden"
              tabIndex={-1}
              onChange={onFile}
            />

            <form className="studio-add" onSubmit={addFromInput} role="search">
              <input
                type="text"
                aria-label="Username or skin link"
                placeholder="Username or textures.minecraft.net link"
                value={input}
                onChange={(e) => setInput(e.target.value)}
                disabled={busy}
              />
              <Button type="submit" size="md" variant="secondary" icon={<PlusIcon />} disabled={busy}>
                Add
              </Button>
            </form>

            <div className="studio-model-row">
              <span id="new-skin-type" className="field-label">
                Type for new skins
              </span>
              <div className="seg" role="radiogroup" aria-labelledby="new-skin-type">
                {(["classic", "slim"] as SkinModel[]).map((m) => (
                  <button
                    key={m}
                    type="button"
                    role="radio"
                    aria-checked={newModel === m}
                    aria-label={`${MODEL_LABEL[m]} for new skins`}
                    className={newModel === m ? "seg-on" : ""}
                    onClick={() => setNewModel(m)}
                  >
                    {MODEL_LABEL[m]}
                  </button>
                ))}
              </div>
            </div>

            {selected && (
              <div className="studio-selected">
                <div>
                  <p className="studio-selected-name">{selected.name}</p>
                  <p className="muted small">
                    {MODEL_LABEL[selected.model]} · {sourceLabel(selected.source)}
                    {applied === selected.id ? " · currently applied" : ""}
                  </p>
                </div>
                <Button
                  variant="primary"
                  size="md"
                  block
                  className="studio-apply"
                  icon={<ShirtIcon />}
                  loading={busy}
                  loadingLabel="Applying…"
                  disabled={busy || applyBlocked !== null}
                  onClick={apply}
                >
                  Apply to my account
                </Button>
                {applyBlocked && <p className="muted small">{applyBlocked}</p>}
                {previous && previous !== applied && skins?.some((s) => s.id === previous) && (
                  <Button
                    variant="secondary"
                    size="sm"
                    className="btn-wide"
                    icon={<RefreshArrowIcon />}
                    disabled={busy || applyBlocked !== null}
                    onClick={restorePrevious}
                  >
                    Restore previous skin
                  </Button>
                )}
              </div>
            )}
          </section>

          <section className="studio-panel" aria-label="Skin library">
            <div className="studio-panel-head">
              <h2>Library</h2>
              {skins && skins.length > 0 && <span className="muted small mono">{skins.length}</span>}
            </div>

            {skins === null && <Skeleton label="Loading skins" lines={2} />}
            {skins && skins.length === 0 && (
              <div className="empty">
                <ShirtIcon />
                <h2>No skins yet</h2>
                <p className="muted small">
                  Upload a PNG, add a username, or save your current skin{player ? " above." : " after signing in."}
                </p>
              </div>
            )}
            {skins && skins.length > 0 && (
              <ul className="studio-library">
                {skins.map((s) => (
                  <li key={s.id} className={`studio-library-item ${selectedId === s.id ? "is-selected" : ""}`.trim()}>
                    <button
                      type="button"
                      className="studio-library-main"
                      aria-label={`Select ${s.name}`}
                      aria-pressed={selectedId === s.id}
                      onClick={() => {
                        setSelectedId(s.id);
                        setPreviewModel(null);
                        setPreview("library");
                        setConfirmDelete(null);
                      }}
                    >
                      <span className="studio-library-art">
                        <SkinHead dataUrl={s.dataUrl} name={s.name} size={40} />
                      </span>
                      <span className="studio-library-text">
                        <span className="studio-library-name">{s.name}</span>
                        <span className="muted small">{MODEL_LABEL[s.model]}</span>
                      </span>
                      {applied === s.id && <Badge tone="good">In use</Badge>}
                    </button>
                    <button
                      type="button"
                      className={`icon-btn icon-btn-danger studio-library-delete ${
                        confirmDelete === s.id ? "confirm" : ""
                      }`.trim()}
                      aria-label={confirmDelete === s.id ? `Confirm removing ${s.name}` : `Remove ${s.name}`}
                      title={confirmDelete === s.id ? "Click again to remove" : "Remove"}
                      disabled={busy}
                      onClick={() => remove(s.id)}
                    >
                      <TrashIcon />
                    </button>
                  </li>
                ))}
              </ul>
            )}

            {selected && (
              <div className="studio-type">
                <span id="skin-type-label" className="field-label">
                  Skin type
                </span>
                <div className="seg" role="radiogroup" aria-labelledby="skin-type-label">
                  {(["classic", "slim"] as SkinModel[]).map((m) => (
                    <button
                      key={m}
                      type="button"
                      role="radio"
                      aria-checked={selected.model === m}
                      className={selected.model === m ? "seg-on" : ""}
                      disabled={busy}
                      onClick={() => changeModel(m)}
                    >
                      {MODEL_LABEL[m]}
                    </button>
                  ))}
                </div>
              </div>
            )}
          </section>

          <section className="studio-panel" aria-label="Maple cosmetics">
            <div className="studio-panel-head">
              <h2>Maple Cosmetics</h2>
              <div className="row">
                {data.maple?.snapshot?.signedIn && (
                  <>
                    <Badge tone="good">{mapleOwnedCosmetics.length} owned</Badge>
                    <Button
                      type="button"
                      variant="ghost"
                      size="sm"
                      disabled={data.maple.busy}
                      icon={<RefreshArrowIcon />}
                      onClick={() => void data.maple?.refreshCosmetics()}
                    >
                      Refresh
                    </Button>
                  </>
                )}
              </div>
            </div>

            {data.maple?.snapshot?.signedIn ? (
              <>
                <div className="cosmetics-tabs">
                  <div className="seg" role="tablist" aria-label="Cosmetic collections">
                    <button
                      type="button"
                      role="tab"
                      aria-selected={cosmeticTab === "owned"}
                      className={cosmeticTab === "owned" ? "seg-on" : ""}
                      onClick={() => setCosmeticTab("owned")}
                    >
                      Owned ({mapleOwnedCosmetics.length})
                    </button>
                    <button
                      type="button"
                      role="tab"
                      aria-selected={cosmeticTab === "catalog"}
                      className={cosmeticTab === "catalog" ? "seg-on" : ""}
                      onClick={() => setCosmeticTab("catalog")}
                    >
                      Catalog ({mapleCatalogCosmetics.length})
                    </button>
                  </div>
                  {previewCosmetic && (
                    <Button
                      type="button"
                      variant="ghost"
                      size="sm"
                      onClick={() => {
                        setPreviewDisabled(true);
                        setPreviewCosmeticId(null);
                      }}
                    >
                      Clear preview
                    </Button>
                  )}
                </div>

                <div className="cosmetics-cat-row" role="group" aria-label="Filter cosmetics by category">
                  {COSMETIC_FILTERS.map((cat) => (
                    <button
                      key={cat.id}
                      type="button"
                      className={`cosmetics-cat-btn ${cosmeticFilter === cat.id ? "is-on" : ""}`.trim()}
                      aria-pressed={cosmeticFilter === cat.id}
                      onClick={() => setCosmeticFilter(cat.id)}
                    >
                      {cat.label}
                    </button>
                  ))}
                </div>

                {data.maple.error && (
                  <Banner tone="bad" title="Cosmetics sync error">
                    {data.maple.error}
                  </Banner>
                )}

                {visibleCosmetics.length === 0 ? (
                  <p className="muted small">
                    {cosmeticTab === "catalog"
                      ? "No cosmetics matched this filter in the Maple catalog."
                      : "No Maple cosmetics unlocked in this category yet. Visit mapleclient.net to explore Maple capes, wings, hats, and pets."}
                  </p>
                ) : (
                  <ul className="studio-library">
                    {visibleCosmetics.map((cos) => {
                      const thumbUrl = safeAssetUrl(cos.previewUrl) ?? safeAssetUrl(cos.textureUrl);
                      const isSelected = activeCosmeticDetail?.id === cos.id;
                      return (
                        <li
                          key={cos.id}
                          className={`studio-library-item ${isSelected || cos.equipped ? "is-selected" : ""}`.trim()}
                        >
                          <button
                            type="button"
                            className="studio-library-main"
                            aria-label={`Inspect ${cos.name}`}
                            aria-pressed={isSelected}
                            onClick={() => {
                              setSelectedCosmeticId(cos.id);
                              setPreviewDisabled(false);
                              setPreviewCosmeticId(cos.id);
                            }}
                          >
                            <span className="cosmetic-thumb" aria-hidden="true">
                              {thumbUrl ? <img src={thumbUrl} alt="" /> : <ShirtIcon />}
                            </span>
                            <span className="studio-library-text">
                              <span className="studio-library-name">{cos.name}</span>
                              <span className="muted small">
                                {formatCosmeticKind(cos.kind)}
                                {cos.modelFormat === "bbmodel" ? " · 3D" : ""}
                                {cos.owned === false ? " · Catalog" : ""}
                              </span>
                            </span>
                          </button>
                          {cos.owned !== false ? (
                            <Button
                              type="button"
                              variant={cos.equipped ? "secondary" : "primary"}
                              size="sm"
                              disabled={data.maple.busy}
                              onClick={() => void data.maple.equipCosmetic(cos.id, !cos.equipped)}
                            >
                              {cos.equipped ? "Equipped" : "Equip"}
                            </Button>
                          ) : (
                            <Badge tone="info">Preview</Badge>
                          )}
                        </li>
                      );
                    })}
                  </ul>
                )}

                {activeCosmeticDetail && (
                  <div className="cosmetic-detail-box" aria-label="Selected cosmetic details">
                    <div className="studio-panel-head">
                      <strong>{activeCosmeticDetail.name}</strong>
                      <Badge tone={activeCosmeticDetail.owned !== false ? "good" : "info"}>
                        {activeCosmeticDetail.owned !== false ? "Owned" : "Catalog preview"}
                      </Badge>
                    </div>
                    <p className="muted small">
                      {formatCosmeticKind(activeCosmeticDetail.kind)}
                      {activeCosmeticDetail.modelFormat ? ` · ${activeCosmeticDetail.modelFormat.toUpperCase()}` : ""}
                      {activeCosmeticDetail.assetVersion ? ` · ${activeCosmeticDetail.assetVersion}` : ""}
                    </p>
                    {activeCosmeticDetail.description && (
                      <p className="muted small">{activeCosmeticDetail.description}</p>
                    )}
                    <div className="studio-panel-actions">
                      <Button
                        type="button"
                        variant="secondary"
                        size="sm"
                        onClick={() => {
                          setPreviewDisabled(false);
                          setPreviewCosmeticId(activeCosmeticDetail.id);
                        }}
                      >
                        {previewCosmetic?.id === activeCosmeticDetail.id ? "Previewing" : "Preview on character"}
                      </Button>
                      {activeCosmeticDetail.owned !== false && (
                        <Button
                          type="button"
                          variant={activeCosmeticDetail.equipped ? "ghost" : "primary"}
                          size="sm"
                          disabled={data.maple.busy}
                          onClick={() =>
                            void data.maple.equipCosmetic(activeCosmeticDetail.id, !activeCosmeticDetail.equipped)
                          }
                        >
                          {activeCosmeticDetail.equipped ? "Unequip" : "Equip"}
                        </Button>
                      )}
                    </div>
                  </div>
                )}
              </>
            ) : (
              <div className="studio-selected">
                <p className="muted small">
                  Connect your Maple Account to synchronize owned Maple capes, wings, hats, pets, and badges into Minecraft.
                </p>
                <Button type="button" variant="secondary" size="sm" onClick={() => onNavigate("accounts")}>
                  Open Accounts
                </Button>
              </div>
            )}
          </section>
        </aside>
      </div>
    </div>
  );
}
