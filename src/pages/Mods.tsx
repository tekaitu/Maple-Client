import { notify } from "../core/notifications";
import { FormEvent, useCallback, useEffect, useMemo, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { api, errorMessage } from "../api/client";
import type { CoreStatus, InstalledMod, InstanceView, ModHit, ModProvider, ModVersion, MrpackInspection } from "../api/types";
import {
  CheckIcon,
  CloseIcon,
  CompassIcon,
  DownloadIcon,
  GridIcon,
  ListIcon,
  ModsIcon,
  PackageIcon,
  PlusIcon,
  RefreshIcon,
  SearchIcon,
  TrashIcon,
  UpdateIcon,
  UploadIcon,
  WarningIcon,
} from "../components/Icons";
import { InstanceIconBadge } from "../components/InstanceIconBadge";
import { ModUpload } from "../components/ModUpload";
import { PackBrowser } from "../components/PackBrowser";
import { Pagination } from "../components/Pagination";
import { Select } from "../components/Select";
import { ShaderBrowser } from "../components/ShaderBrowser";
import type { PageId } from "../components/Navigation";
import { Badge, Banner, Card, Spinner } from "../components/ui";
import {
  MOD_CATEGORIES,
  MOD_SORTS,
  PAGE_SIZE,
  evaluateModVersionCompatibility,
  filterAndRankInstalledMods,
  formatDownloads,
  formatFileSize,
  installedFor,
  rankModHitsByQuery,
  sameVersion,
  sortModVersionsForTarget,
  type ModCompatibilityTarget,
} from "../core/mods";
import { formatPlaytime, lastPlayedText, sortInstances } from "../core/instances";
import { formatBytes, groupProblems, mrpackFileProblem, readBase64 } from "../core/upload";
import type { AppData } from "../hooks/useAppData";

interface VersionModalTarget {
  cacheKey: string;
  project: string;
  title: string;
  iconUrl?: string | null;
  replace: string[];
}

const PROVIDERS: Array<{ id: ModProvider; label: string }> = [
  { id: "modrinth", label: "Modrinth" },
  { id: "curseforge", label: "CurseForge" },
];

/** How the installed shelf is ordered; the browse results keep their own sort. */
const INSTALLED_SORTS = [
  { value: "name", label: "Name (A-Z)" },
  { value: "name-desc", label: "Name (Z-A)" },
  { value: "version", label: "Version" },
];

export function ModsPage({ data, mode, onNavigate }: { data: AppData; mode: "manage" | "browse"; onNavigate: (page: PageId) => void }) {
  const { selection, game } = data;
  const version = selection.version;
  const profileId = selection.instance?.id;
  const [provider, setProvider] = useState<ModProvider>("modrinth");
  const [curseforge, setCurseforge] = useState(false);
  const [query, setQuery] = useState("");
  const [hits, setHits] = useState<ModHit[] | null>(null);
  const [total, setTotal] = useState(0);
  const [searching, setSearching] = useState(false);
  const [searchError, setSearchError] = useState<string | null>(null);
  const [installed, setInstalled] = useState<InstalledMod[]>([]);
  const [busy, setBusy] = useState<string | null>(null);
  const [notice, setNotice] = useState<{ tone: "good" | "bad"; text: string } | null>(null);
  const [done, setDone] = useState<string[]>([]);
  const [modFilter, setModFilter] = useState("");
  const [sortInstalled, setSortInstalled] = useState("name");
  const [filter, setFilter] = useState<"all" | "on" | "off">("all");
  const view = mode;
  const [page, setPage] = useState(1);
  const [sort, setSort] = useState("");
  const [layout, setLayout] = useState<"grid" | "list">("grid");
  const [category, setCategory] = useState<string>("");
  /** Browse shows mods, texture packs or shaders; the rest of the page stays the same. */
  const [tab, setTab] = useState<"mods" | "packs" | "shaders">("mods");
  /** The name of something that was about to be installed, while the launcher asks for an instance. */
  const [needInstance, setNeedInstance] = useState<string | null>(null);
  /** Versions of one project, loaded when its version picker modal opens. */
  const [versions, setVersions] = useState<Record<string, ModVersion[]>>({});
  const [versionModal, setVersionModal] = useState<VersionModalTarget | null>(null);
  const [versionsBusy, setVersionsBusy] = useState<string | null>(null);
  const [versionFilter, setVersionFilter] = useState<"all" | "compatible">("all");
  /** Newer builds found by "Check for updates", keyed by installed file name. */
  const [updates, setUpdates] = useState<Record<string, ModVersion>>({});
  const [checking, setChecking] = useState(false);
  const [mrpackOpen, setMrpackOpen] = useState(false);
  const [mrpackDropping, setMrpackDropping] = useState(false);
  const [mrpackFile, setMrpackFile] = useState<File | null>(null);
  const [mrpackData, setMrpackData] = useState<string | null>(null);
  const [mrpackInfo, setMrpackInfo] = useState<MrpackInspection | null>(null);
  const [mrpackName, setMrpackName] = useState("");
  const [mrpackBusy, setMrpackBusy] = useState<"reading" | "installing" | null>(null);
  const [mrpackError, setMrpackError] = useState<string | null>(null);
  const [coreStatus, setCoreStatus] = useState<CoreStatus | null>(null);
  const [repairingCore, setRepairingCore] = useState(false);
  const mrpackInput = useRef<HTMLInputElement>(null);
  const debounceTimerRef = useRef<number | null>(null);
  const lastDispatchedBrowseKey = useRef<string>("");
  const mounted = useRef(true);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
      if (debounceTimerRef.current !== null) {
        window.clearTimeout(debounceTimerRef.current);
      }
    };
  }, []);

  const inspectMrpackFile = async (file: File | undefined) => {
    if (!file) return;
    setMrpackOpen(true);
    setMrpackError(null);
    setMrpackInfo(null);
    setMrpackData(null);
    setMrpackFile(file);
    const problem = mrpackFileProblem(file);
    if (problem) {
      setMrpackError(problem);
      return;
    }
    setMrpackBusy("reading");
    try {
      const encoded = await readBase64(file);
      const info = await api.inspectMrpack(file.name, encoded);
      if (!mounted.current) return;
      setMrpackData(encoded);
      setMrpackInfo(info);
      setMrpackName((info.name || file.name.replace(/\.mrpack$/i, "")).trim().slice(0, 40));
    } catch (e) {
      if (mounted.current) setMrpackError(errorMessage(e));
    } finally {
      if (mounted.current) setMrpackBusy(null);
    }
  };

  const installMrpackPack = async () => {
    if (!mrpackFile || !mrpackData || !mrpackInfo?.installable) return;
    setMrpackBusy("installing");
    setMrpackError(null);
    try {
      const result = await api.installMrpack(mrpackFile.name, mrpackData, mrpackName.trim() || null, 0);
      if (!mounted.current) return;
      data.reloadInstances();
      selection.selectInstance(result.instance);
      setNotice({
        tone: "good",
        text: `Installed modpack “${result.instance.name}” (${result.installedFiles} files${result.overrideFiles ? `, ${result.overrideFiles} overrides` : ""}).`,
      });
      notify({
        tone: "good",
        title: "Modpack installed",
        body: `${result.instance.name} (${result.instance.minecraft}) is ready.`,
      });
      setMrpackOpen(false);
      setMrpackFile(null);
      setMrpackData(null);
      setMrpackInfo(null);
      setMrpackName("");
    } catch (e) {
      if (mounted.current) setMrpackError(errorMessage(e));
    } finally {
      if (mounted.current) setMrpackBusy(null);
    }
  };

  const fabricReady = selection.loader === "fabric" && game.status?.installed === true;
  const locked = selection.instance !== null;

  /** Installs always belong to an instance; without one the launcher asks for it. */
  const requireInstance = (label: string): boolean => {
    if (selection.instance) return true;
    setNeedInstance(label);
    return false;
  };

  useEffect(() => {
    void Promise.resolve()
      .then(() => api.curseforgeAvailable())
      .then((ok) => mounted.current && setCurseforge(ok === true))
      .catch(() => {});
  }, []);

  const refreshInstalled = useCallback(async () => {
    try {
      const list = await (profileId ? api.listMods(version, profileId) : api.listMods(version));
      if (mounted.current) setInstalled(list);
    } catch {
      if (mounted.current) setInstalled([]);
    }
  }, [version, profileId]);

  const refreshCoreStatus = useCallback(async () => {
    if (selection.loader !== "fabric" || !version) {
      if (mounted.current) setCoreStatus(null);
      return;
    }
    try {
      const st = await api.mapleCoreStatus(version, profileId ?? undefined);
      if (mounted.current) setCoreStatus(st);
    } catch {
      if (mounted.current) setCoreStatus(null);
    }
  }, [selection.loader, version, profileId]);

  const repairCore = async () => {
    setRepairingCore(true);
    setNotice(null);
    try {
      const st = await api.repairMapleCore(version, profileId ?? undefined);
      if (!mounted.current) return;
      setCoreStatus(st);
      setNotice({
        tone: st.status === "ready" ? "good" : "bad",
        text: st.message,
      });
    } catch (e) {
      if (mounted.current) setNotice({ tone: "bad", text: errorMessage(e) });
    } finally {
      if (mounted.current) setRepairingCore(false);
    }
  };

  const search = useCallback(
    async (text: string, pageNo: number, cat: string = category, order: string = sort) => {
      if (debounceTimerRef.current !== null) {
        window.clearTimeout(debounceTimerRef.current);
        debounceTimerRef.current = null;
      }
      const trimmed = text.trim();
      lastDispatchedBrowseKey.current = `${provider}|${version}|${cat}|${order}|${pageNo}|${trimmed}`;
      setSearching(true);
      setSearchError(null);
      const offset = (pageNo - 1) * PAGE_SIZE;
      const catArg = cat && provider === "modrinth" ? cat : undefined;
      try {
        const result = await (order
          ? api.searchMods(provider, text, version, offset, catArg, order)
          : catArg
            ? api.searchMods(provider, text, version, offset, catArg)
            : api.searchMods(provider, text, version, offset));
        if (!mounted.current) return;
        setHits(result.hits);
        setTotal(result.total);
        setPage(pageNo);
      } catch (e) {
        if (mounted.current) {
          setSearchError(errorMessage(e));
          setHits([]);
        }
      } finally {
        if (mounted.current) setSearching(false);
      }
    },
    [provider, version, category, sort],
  );

  // Popular mods for the chosen version and site.
  useEffect(() => {
    setDone([]);
    setNotice(null);
    if (view === "browse" && tab === "mods") void search(query, 1);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [provider, version, category, sort, view, tab]);

  // Live prefix-first search as the player types into Browse Mods.
  useEffect(() => {
    if (view !== "browse" || tab !== "mods") return;
    const browseKey = `${provider}|${version}|${category}|${sort}|1|${query.trim()}`;
    if (browseKey === lastDispatchedBrowseKey.current) return;
    if (debounceTimerRef.current !== null) {
      window.clearTimeout(debounceTimerRef.current);
    }
    debounceTimerRef.current = window.setTimeout(() => {
      debounceTimerRef.current = null;
      void search(query, 1, category, sort);
    }, 260);
    return () => {
      if (debounceTimerRef.current !== null) {
        window.clearTimeout(debounceTimerRef.current);
        debounceTimerRef.current = null;
      }
    };
  }, [query, view, tab, provider, version, category, sort, search]);

  useEffect(() => {
    setDone([]);
  }, [profileId]);

  useEffect(() => {
    void refreshCoreStatus();
  }, [refreshCoreStatus]);

  useEffect(() => {
    if (fabricReady) void refreshInstalled();
    else setInstalled([]);
  }, [fabricReady, refreshInstalled]);

  const install = async (p: ModProvider, id: string, label: string) => {
    if (!requireInstance(label)) return;
    setBusy(id);
    setNotice(null);
    try {
      const report = await (profileId ? api.installMod(p, id, version, profileId) : api.installMod(p, id, version));
      const added = report.installed.length;
      setNotice({
        tone: "good",
        text:
          added > 0
            ? `${label} installed (${added} file${added === 1 ? "" : "s"}, including anything it requires).`
            : `${label} was already installed.`,
      });
      setDone((d) => [...d, `${p}:${id}`]);
      if (added > 0) notify({ title: `${label} installed`, body: `Minecraft ${version}`, tone: "good" });
      await refreshInstalled();
    } catch (e) {
      setNotice({ tone: "bad", text: `${label} could not be installed: ${errorMessage(e)}` });
    } finally {
      if (mounted.current) setBusy(null);
    }
  };

  const remove = async (fileName: string) => {
    setBusy(fileName);
    try {
      await (profileId ? api.removeMod(version, fileName, profileId) : api.removeMod(version, fileName));
      await refreshInstalled();
    } catch (e) {
      setNotice({ tone: "bad", text: errorMessage(e) });
    } finally {
      if (mounted.current) setBusy(null);
    }
  };

  const toggle = async (m: InstalledMod) => {
    setBusy(m.fileName);
    try {
      const on = m.enabled === false;
      await (profileId
        ? api.setModEnabled(version, m.fileName, on, profileId)
        : api.setModEnabled(version, m.fileName, on));
      await refreshInstalled();
    } catch (e) {
      setNotice({ tone: "bad", text: errorMessage(e) });
    } finally {
      if (mounted.current) setBusy(null);
    }
  };

  /** Opens the mod version popup window, loading all published versions to verify compatibility. */
  const openVersionsModal = async (
    project: string,
    title: string,
    replace: string[] = [],
    iconUrl?: string | null,
    kind: "mod" | "shader" = "mod",
  ) => {
    const useAll = typeof api.allModVersions === "function";
    const cacheKey = useAll ? project : `${project}:${version}`;
    setVersionFilter("all");
    setVersionModal({ cacheKey, project, title, iconUrl, replace });
    if (versions[cacheKey]) return;
    setVersionsBusy(cacheKey);
    try {
      const list = useAll ? await api.allModVersions(project) : await api.modVersions(project, version, kind);
      if (mounted.current) setVersions((all) => ({ ...all, [cacheKey]: list }));
    } catch (e) {
      if (mounted.current) {
        setVersions((all) => ({ ...all, [cacheKey]: [] }));
        setNotice({ tone: "bad", text: errorMessage(e) });
      }
    } finally {
      if (mounted.current) setVersionsBusy(null);
    }
  };

  useEffect(() => {
    if (!versionModal) return;
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        event.preventDefault();
        setVersionModal(null);
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [versionModal]);

  /** Installs one chosen version, replacing the copy of the same mod that is already there. */
  const useVersion = async (project: string, title: string, chosen: ModVersion, replace: string[]) => {
    if (!requireInstance(title)) return;
    setBusy(`version:${chosen.id}`);
    setNotice(null);
    try {
      const report = await api.installModVersion(project, chosen.id, version, profileId ?? undefined, replace);
      const replaced = report.removed?.length ?? 0;
      setNotice({
        tone: "good",
        text: `${title} ${chosen.name} is installed${replaced > 0 ? ", replacing the older copy" : ""}.`,
      });
      setVersionModal(null);
      setUpdates((all) => {
        const next = { ...all };
        replace.forEach((fileName) => delete next[fileName]);
        return next;
      });
      await refreshInstalled();
    } catch (e) {
      setNotice({ tone: "bad", text: `${title} could not be changed: ${errorMessage(e)}` });
    } finally {
      if (mounted.current) setBusy(null);
    }
  };

  /** Asks the site which installed mods have a newer build for this Minecraft version. */
  const checkUpdates = async () => {
    if (installed.length === 0) return;
    setChecking(true);
    setNotice(null);
    const found: Record<string, ModVersion> = {};
    try {
      for (const mod of installed) {
        if (!mod.id) continue;
        try {
          const list = await api.modVersions(mod.id, version, "mod");
          const latest = list.find((v) => v.versionType === "release") ?? list[0];
          if (latest && !sameVersion(latest.name, mod.version)) found[mod.fileName] = latest;
        } catch {
          /* a jar the site does not know is left exactly as it is */
        }
      }
      if (!mounted.current) return;
      setUpdates(found);
      const count = Object.keys(found).length;
      setNotice({
        tone: "good",
        text:
          count > 0
            ? `${count} mod${count === 1 ? "" : "s"} can be updated for Minecraft ${version}.`
            : `Every mod is up to date for Minecraft ${version}.`,
      });
    } finally {
      if (mounted.current) setChecking(false);
    }
  };

  const updateAll = async () => {
    for (const [fileName, latest] of Object.entries(updates)) {
      const mod = installed.find((m) => m.fileName === fileName);
      if (!mod?.id) continue;
      await useVersion(mod.id, mod.name ?? fileName, latest, [fileName]);
    }
  };

  const shownMods = useMemo(
    () => filterAndRankInstalledMods(installed, modFilter, filter, sortInstalled),
    [installed, modFilter, filter, sortInstalled],
  );
  const rankedHits = useMemo(() => {
    if (!hits) return null;
    if (!query.trim() || (sort && sort !== "relevance")) return hits;
    return rankModHitsByQuery(hits, query);
  }, [hits, query, sort]);
  const offCount = installed.filter((m) => m.enabled === false).length;
  const enabledCount = installed.length - offCount;

  const batchToggle = async (enable: boolean) => {
    const targets = installed.filter((m) => (enable ? m.enabled === false : m.enabled !== false));
    if (targets.length === 0) return;
    setBusy("batch");
    setNotice(null);
    try {
      for (const m of targets) {
        await (profileId
          ? api.setModEnabled(version, m.fileName, enable, profileId)
          : api.setModEnabled(version, m.fileName, enable));
      }
      await refreshInstalled();
    } catch (e) {
      setNotice({ tone: "bad", text: errorMessage(e) });
    } finally {
      if (mounted.current) setBusy(null);
    }
  };

  const onSubmit = (e: FormEvent) => {
    e.preventDefault();
    void search(query, 1);
  };

  const clearFilters = () => {
    setCategory("");
    setSort("");
    setQuery("");
    void search("", 1, "", "");
  };
  const pages = Math.max(1, Math.ceil(total / PAGE_SIZE));

  const versionLabel = `${version} · ${selection.loader === "fabric" ? "Fabric" : "Vanilla"}`;
  const updateCount = Object.keys(updates).length;
  // Every instance is a modpack: it owns a mods folder, so choosing one here is
  // how a mod ends up in that pack and nowhere else.
  const rawInstances = data.instances.status === "ready" ? data.instances.data : null;
  const { packs, packById } = useMemo(() => {
    const sorted = sortInstances(rawInstances ?? [], "recent");
    const byId = new Map<string, InstanceView>();
    for (const p of sorted) byId.set(p.id, p);
    return { packs: sorted, packById: byId };
  }, [rawInstances]);

  const compatTarget: ModCompatibilityTarget = useMemo(
    () => ({
      instanceName: selection.instance?.name ?? null,
      minecraft: version,
      loader: selection.loader,
    }),
    [selection.instance?.name, version, selection.loader],
  );

  return (
    <div className={`page mods-page ${view === "browse" ? "browse-page" : ""}`}>
      <header className="page-head page-head-row">
        <div>
          <p className="eyebrow">{view === "browse" ? "Discover" : "Library"}</p>
          <h1>
            {view === "browse"
              ? tab === "packs"
                ? "Browse texture packs"
                : tab === "shaders"
                  ? "Browse shaders"
                  : "Browse mods"
              : "Mod manager"}
          </h1>
          <p>
            {view === "browse" && tab === "packs"
              ? `Resource packs for Minecraft ${version}, from Modrinth and CurseForge.`
              : view === "browse" && tab === "shaders"
                ? `Shaders for Minecraft ${version}, from Modrinth. Iris or OptiFine draws them in game.`
                : view === "browse"
                  ? `Fabric mods for Minecraft ${version}, from Modrinth and CurseForge.`
                  : selection.instance
                    ? `Installed in your “${selection.instance.name}” instance · Minecraft ${version}`
                    : `Installed for Minecraft ${version} with Fabric. Each version keeps its own mods.`}
          </p>
        </div>
        <div className="page-actions">
          <Select
            className="instance-pick"
            label="instance"
            ariaLabel="Instance mods are installed in"
            value={profileId ?? ""}
            options={[
              { value: "", label: "No instance" },
              ...packs.map((pack) => ({
                value: pack.id,
                label: pack.name,
                note: `${pack.minecraft} · ${pack.loader === "fabric" ? "Fabric" : "Vanilla"}`,
              })),
            ]}
            onChange={(next) => selection.selectInstance(next ? (packById.get(next) ?? null) : null)}
            align="end"
          />
          {view === "manage" && !locked && <span className="chip">{versionLabel}</span>}
          {view === "browse" && tab !== "mods" && (
            <Select
              className={`for-picker ${locked ? "is-locked" : ""}`.trim()}
              label="for"
              ariaLabel="Minecraft version for mods"
              value={version}
              disabled={locked}
              title={locked ? `Locked to “${selection.instance?.name}”` : undefined}
              options={selection.versions.map((v) => ({
                value: v,
                label: v,
                note: selection.loader === "fabric" ? "Fabric" : "Vanilla",
              }))}
              onChange={(next) => selection.setVersion(next)}
              align="end"
            />
          )}
          {view === "browse" ? (
            <button type="button" className="btn" onClick={() => onNavigate("mods")}>
              Back to my mods
            </button>
          ) : (
            <button type="button" className="btn btn-primary" onClick={() => onNavigate("browse")}>
              <CompassIcon />
              Browse mods
            </button>
          )}
        </div>
      </header>

      {view === "browse" && (
        <div className="browse-switch" role="tablist" aria-label="Browse the library">
          <button
            type="button"
            role="tab"
            aria-selected={tab === "mods"}
            className={tab === "mods" ? "is-on" : ""}
            onClick={() => setTab("mods")}
          >
            Mods
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={tab === "packs"}
            className={tab === "packs" ? "is-on" : ""}
            onClick={() => setTab("packs")}
          >
            Texture Packs
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={tab === "shaders"}
            className={tab === "shaders" ? "is-on" : ""}
            onClick={() => setTab("shaders")}
          >
            Shaders
          </button>
        </div>
      )}

      {!selection.instance && (
        <Banner
          tone="info"
          title="Choose an instance"
          actions={
            <button type="button" className="btn btn-pill" onClick={() => onNavigate("versions")}>
              <PlusIcon /> Add instance
            </button>
          }
        >
          Mods, shaders and texture packs live inside an instance, with its own Minecraft version and mods folder. Pick
          one above, or add one.
        </Banner>
      )}

      {tab === "mods" && selection.loader !== "fabric" && (
        <Banner
          tone="warn"
          title="Mods need Fabric"
          actions={
            <button type="button" className="btn btn-pill" onClick={() => selection.setLoader("fabric")}>
              Switch to Fabric
            </button>
          }
        >
          Vanilla Minecraft cannot load mods. Switch the loader to Fabric to add mods.
        </Banner>
      )}
      {tab === "mods" && selection.loader === "fabric" && game.status && !game.status.installed && (
        <Banner tone="info" title={`Install Minecraft ${version} with Fabric first`}>
          Press <strong>Set up &amp; play</strong> on the Home or Versions page. Once it finishes, you can add mods here.
        </Banner>
      )}

      {notice && (
        <Banner tone={notice.tone} title={notice.tone === "good" ? "Done" : "Something went wrong"}>
          {notice.text}
        </Banner>
      )}

      {view === "manage" && (
        <>
          <Card
            id="modpacks"
            title="Modpacks"
            icon={<PackageIcon />}
            description="Pick an instance to manage its mods, or import a Modrinth .mrpack archive."
            action={
              <div className="row">
                <button
                  type="button"
                  className="btn btn-small"
                  onClick={() => {
                    if (mrpackOpen && !mrpackFile) {
                      setMrpackOpen(false);
                    } else {
                      setMrpackOpen(true);
                      mrpackInput.current?.click();
                    }
                  }}
                >
                  <UploadIcon /> Upload .mrpack
                </button>
                <button type="button" className="btn btn-small" onClick={() => onNavigate("versions")}>
                  <PlusIcon /> New modpack
                </button>
              </div>
            }
          >
            <input
              ref={mrpackInput}
              className="visually-hidden"
              type="file"
              accept=".mrpack"
              aria-label="Upload .mrpack modpack"
              onChange={(e) => {
                void inspectMrpackFile(e.target.files?.[0]);
                if (mrpackInput.current) mrpackInput.current.value = "";
              }}
            />

            {packs.length === 0 ? (
              <p className="muted small">
                No instance yet. Install a version or upload a .mrpack modpack to get started.
              </p>
            ) : (
              <ul className="pack-picker" aria-label="Modpacks">
                {packs.map((pack) => {
                  const active = profileId === pack.id;
                  const playedText = lastPlayedText(pack.lastPlayed);
                  const totalTime = pack.playTimeMs ? formatPlaytime(pack.playTimeMs) : null;
                  return (
                    <li key={pack.id}>
                      <button
                        type="button"
                        className={`pack-pick ${active ? "is-on" : ""}`.trim()}
                        aria-pressed={active}
                        onClick={() => selection.selectInstance(pack)}
                      >
                        <span className="pack-pick-icon" aria-hidden="true">
                          <InstanceIconBadge icon={pack.icon} instanceId={pack.id} size={22} />
                        </span>
                        <span className="pack-pick-main">
                          <span className="pack-pick-title">
                            <strong>{pack.name}</strong>
                            {active && <span className="pack-pick-active">Active</span>}
                          </span>
                          <small className="mono">
                            {pack.minecraft} · {pack.loader === "fabric" ? "Fabric" : "Vanilla"} · {pack.modCount}{" "}
                            {pack.modCount === 1 ? "mod" : "mods"}
                          </small>
                        </span>
                        <span className="pack-pick-last muted small">
                          {totalTime ? `${totalTime} · ${playedText}` : playedText}
                        </span>
                      </button>
                    </li>
                  );
                })}
              </ul>
            )}

            <div
              className={`mrpack-drop ${mrpackDropping ? "is-dropping" : ""}`.trim()}
              onDragOver={(e) => {
                e.preventDefault();
                setMrpackDropping(true);
              }}
              onDragLeave={() => setMrpackDropping(false)}
              onDrop={(e) => {
                e.preventDefault();
                setMrpackDropping(false);
                void inspectMrpackFile(e.dataTransfer.files?.[0]);
              }}
            >
              <div className="mrpack-drop-row">
                <div className="mrpack-drop-copy">
                  <strong>{mrpackFile ? mrpackFile.name : "Drop a .mrpack file to create a modpack instance"}</strong>
                  <span className="muted small">
                    {mrpackBusy === "reading"
                      ? "Inspecting .mrpack archive…"
                      : mrpackInfo
                        ? `${mrpackInfo.minecraft ?? "?"} · ${mrpackInfo.loader ?? "fabric"} · ${mrpackInfo.modCount} mods · ${formatBytes(mrpackInfo.size)}`
                        : "Supports Modrinth .mrpack archives (Fabric & Vanilla). Every download is SHA-512 verified."}
                  </span>
                </div>
                <div className="row">
                  <button
                    type="button"
                    className="btn btn-small"
                    disabled={mrpackBusy !== null}
                    onClick={() => mrpackInput.current?.click()}
                  >
                    <UploadIcon /> {mrpackFile ? "Choose another" : "Choose file"}
                  </button>
                  {(mrpackOpen || mrpackFile) && (
                    <button
                      type="button"
                      className="btn btn-small"
                      disabled={mrpackBusy !== null}
                      onClick={() => {
                        setMrpackOpen(false);
                        setMrpackFile(null);
                        setMrpackData(null);
                        setMrpackInfo(null);
                        setMrpackError(null);
                      }}
                    >
                      Clear
                    </button>
                  )}
                </div>
              </div>

              {mrpackError && (
                <Banner tone="bad" title="Modpack error">
                  {mrpackError}
                </Banner>
              )}

              {mrpackInfo && (
                <div className="mrpack-summary">
                  {mrpackInfo.summary && <p className="muted small">{mrpackInfo.summary}</p>}
                  <div className="mrpack-pills">
                    {mrpackInfo.minecraft && <Badge tone="neutral">MC {mrpackInfo.minecraft}</Badge>}
                    {mrpackInfo.loader && (
                      <Badge tone={mrpackInfo.unsupportedLoader ? "bad" : "good"}>
                        {mrpackInfo.loader === "fabric"
                          ? `Fabric ${mrpackInfo.loaderVersion ?? ""}`.trim()
                          : mrpackInfo.loader}
                      </Badge>
                    )}
                    <Badge tone="neutral">{mrpackInfo.modCount} mods</Badge>
                    {mrpackInfo.overrideCount > 0 && <Badge tone="neutral">{mrpackInfo.overrideCount} overrides</Badge>}
                  </div>
                  {(() => {
                    const grouped = groupProblems(mrpackInfo.problems);
                    return (
                      <>
                        {grouped.errors.length > 0 && (
                          <Banner tone="bad" title="This modpack cannot be installed">
                            {grouped.errors.join(" ")}
                          </Banner>
                        )}
                        {grouped.warnings.length > 0 && (
                          <Banner tone="warn" title="Modpack notice">
                            {grouped.warnings.join(" ")}
                          </Banner>
                        )}
                      </>
                    );
                  })()}
                  {mrpackInfo.installable && (
                    <div className="mrpack-install-bar">
                      <input
                        type="text"
                        aria-label="Modpack instance name"
                        value={mrpackName}
                        maxLength={40}
                        placeholder="Modpack name"
                        onChange={(e) => setMrpackName(e.target.value)}
                      />
                      <button
                        type="button"
                        className="btn btn-primary btn-small"
                        disabled={mrpackBusy !== null || !mrpackName.trim()}
                        onClick={() => void installMrpackPack()}
                      >
                        {mrpackBusy === "installing" ? <Spinner label="Installing modpack" /> : "Install modpack"}
                      </button>
                    </div>
                  )}
                </div>
              )}
            </div>
          </Card>

          <Card
            id="mod-manager"
            title="Installed mods"
            icon={<ModsIcon />}
            description="Connected with Modrinth for one-click installs, version switching, and automatic updates."
            action={
              <div className="row">
                <Badge tone="good">Modrinth connected</Badge>
                <button type="button" className="btn btn-small" onClick={() => onNavigate("browse")}>
                  <CompassIcon /> Browse Modrinth
                </button>
              </div>
            }
          >
            <div className="mods-core-pin" aria-label="Built-in Maple Core module">
              <div className="mods-core-pin-main">
                <span className="mods-core-pin-icon" aria-hidden="true">
                  <PackageIcon />
                </span>
                <span className="mods-core-pin-copy">
                  <span className="mods-core-pin-title">
                    <strong>Maple Core</strong>
                    <Badge tone={selection.loader === "fabric" && coreStatus?.status !== "incompatible" ? "good" : "neutral"}>
                      {selection.loader === "fabric"
                        ? coreStatus?.status === "needsRepair"
                          ? "Needs sync"
                          : coreStatus?.status === "incompatible"
                            ? "Incompatible"
                            : "Always active"
                        : "Built-in"}
                    </Badge>
                    <Badge tone="neutral">Protected</Badge>
                  </span>
                  <small>
                    {selection.loader !== "fabric"
                      ? "Part of every Maple Client instance · Switch loader to Fabric to load in-game HUD, skins, and capes."
                      : coreStatus?.status === "needsRepair" || coreStatus?.status === "incompatible"
                        ? coreStatus.message
                        : `${coreStatus?.version ? `v${coreStatus.version} · ` : ""}Built-in HUD, skins, capes & social runtime · Always active in this instance.`}
                  </small>
                </span>
              </div>
              {selection.loader === "fabric" &&
                (coreStatus?.status === "needsRepair" || coreStatus?.status === "notBundled" || !coreStatus?.installed) && (
                  <div className="mods-core-pin-actions">
                    <button
                      type="button"
                      className="btn btn-small"
                      disabled={repairingCore}
                      onClick={() => void repairCore()}
                    >
                      <RefreshIcon />
                      {repairingCore ? "Syncing…" : "Verify core"}
                    </button>
                  </div>
                )}
            </div>

            {installed.length === 0 ? (
              <div className="empty empty-big">
                <ModsIcon />
                <p>
                  <strong>{fabricReady ? "No mods installed yet" : "Nothing to show yet"}</strong>
                </p>
                <p className="muted small">
                  {fabricReady
                    ? "Browse Modrinth to install Fabric mods into your instance. Installed mods appear here, where you can check updates, switch versions, or toggle them."
                    : "Install Minecraft with Fabric first. Then your mods show up here."}
                </p>
                {fabricReady && (
                  <button type="button" className="btn btn-primary" onClick={() => onNavigate("browse")}>
                    Browse for mods
                  </button>
                )}
              </div>
            ) : (
              <>
                <div className="mods-table">
                  <div className="search-box mods-search">
                    <SearchIcon />
                    <input
                      type="text"
                      aria-label="Filter installed mods"
                      placeholder={`Search ${installed.length} mod${installed.length === 1 ? "" : "s"}…`}
                      value={modFilter}
                      onChange={(e) => setModFilter(e.target.value)}
                    />
                  </div>
                  <div className="mods-bar">
                    <Select
                      className="mods-sort"
                      ariaLabel="Sort installed mods"
                      value={sortInstalled}
                      options={INSTALLED_SORTS}
                      onChange={setSortInstalled}
                      align="start"
                    />
                    <div className="seg mods-pills" role="radiogroup" aria-label="Show mods">
                      {(
                        [
                          ["all", "All"],
                          ["on", "On"],
                          ["off", `Off${offCount ? ` (${offCount})` : ""}`],
                        ] as const
                      ).map(([id, label]) => (
                        <button
                          key={id}
                          type="button"
                          role="radio"
                          aria-checked={filter === id}
                          className={filter === id ? "seg-on" : ""}
                          onClick={() => setFilter(id)}
                        >
                          {label}
                        </button>
                      ))}
                    </div>
                    <div className="mods-bar-end">
                      <button
                        type="button"
                        className="mods-bar-link"
                        disabled={busy !== null || offCount === 0}
                        onClick={() => void batchToggle(true)}
                      >
                        Enable all
                      </button>
                      <button
                        type="button"
                        className="mods-bar-link"
                        disabled={busy !== null || enabledCount === 0}
                        onClick={() => void batchToggle(false)}
                      >
                        Disable all
                      </button>
                      <button
                        type="button"
                        className="mods-bar-link"
                        disabled={checking || busy !== null}
                        onClick={() => void checkUpdates()}
                      >
                        <UpdateIcon />
                        {checking ? "Checking…" : "Check for updates"}
                      </button>
                      {updateCount > 0 && (
                        <button
                          type="button"
                          className="btn btn-small btn-primary"
                          disabled={busy !== null}
                          onClick={() => void updateAll()}
                        >
                          Update {updateCount}
                        </button>
                      )}
                      <button type="button" className="mods-bar-link" onClick={() => void refreshInstalled()}>
                        <RefreshIcon />
                        Refresh
                      </button>
                    </div>
                  </div>
                  <div className="mods-headrow" aria-hidden="true">
                    <span>Project</span>
                    <span>Version</span>
                    <span>Actions</span>
                  </div>
                </div>
                {shownMods.length === 0 && <p className="muted small">No installed mod matches.</p>}
                <ul className="mods-rows" aria-label="Installed mods">
                  {shownMods.map((m) => {
                    const off = m.enabled === false;
                    const label = m.fileName.replace(/\.disabled$/i, "");
                    const title = m.name ?? label;
                    return (
                      <li key={m.fileName} className={`mods-row ${off ? "is-off" : ""}`}>
                        <div className="mods-row-main">
                          <span className="mods-row-icon" aria-hidden="true">
                            {m.icon ? <img src={m.icon} alt="" loading="lazy" /> : title.slice(0, 1).toUpperCase()}
                          </span>
                          <span className="mods-row-text">
                            <strong title={title}>{title}</strong>
                            <small title={m.description ?? undefined}>
                              {m.authors && m.authors.length > 0
                                ? `by ${m.authors.join(", ")}`
                                : m.description
                                  ? m.description
                                  : m.id
                                    ? "Synced with Modrinth"
                                    : "Installed file"}
                            </small>
                          </span>
                        </div>
                        <div className="mods-row-version">
                          <strong className="mono">{m.version ?? formatFileSize(m.size)}</strong>
                          {label !== title && (
                            <small className="mono" title={label}>
                              {label}
                            </small>
                          )}
                        </div>
                        <div className="mods-row-actions">
                          {updates[m.fileName] && m.id ? (
                            <button
                              type="button"
                              className="btn btn-small btn-primary"
                              disabled={busy !== null}
                              title={`Update to ${updates[m.fileName].name}`}
                              onClick={() => void useVersion(String(m.id), title, updates[m.fileName]!, [m.fileName])}
                            >
                              <DownloadIcon />
                              Update
                            </button>
                          ) : m.id ? (
                            <button
                              type="button"
                              className="icon-btn"
                              disabled={busy !== null}
                              aria-label={`Change version of ${title}`}
                              aria-haspopup="dialog"
                              title="Change version"
                              onClick={() => void openVersionsModal(String(m.id), title, [m.fileName], m.icon, "mod")}
                            >
                              <RefreshIcon />
                            </button>
                          ) : null}
                          <button
                            type="button"
                            role="switch"
                            aria-checked={!off}
                            aria-label={`${off ? "Enable" : "Disable"} ${label}`}
                            className="toggle"
                            disabled={busy !== null}
                            onClick={() => void toggle(m)}
                          />
                          <button
                            type="button"
                            className="icon-btn icon-btn-danger"
                            disabled={busy !== null}
                            aria-label={`Remove ${m.fileName}`}
                            title="Remove"
                            onClick={() => remove(m.fileName)}
                          >
                            <TrashIcon />
                          </button>
                        </div>
                      </li>
                    );
                  })}
                </ul>
                <p className="muted small">
                  Switched-off mods stay installed but are not loaded the next time the game starts. Maple Core stays
                  active automatically inside every Fabric instance and cannot be disabled or removed.
                </p>
              </>
            )}
          </Card>

          <ModUpload
            version={version}
            profileId={profileId}
            fabricReady={fabricReady}
            onInstalled={refreshInstalled}
            key={`${version}-${profileId ?? "default"}`}
          />
        </>
      )}

      {view === "browse" && tab === "packs" && (
        <PackBrowser version={version} profileId={profileId} gameInstalled={game.status?.installed === true} />
      )}

      {view === "browse" && tab === "shaders" && (
        <ShaderBrowser
          version={version}
          profileId={profileId}
          onNeedInstance={(label) => setNeedInstance(label)}
        />
      )}

      {view === "browse" && tab === "mods" && (
        <div className="browse mods-browser-layout">
          <aside className="browse-filters" aria-label="Filters">
            <div className="filter-block">
              <h2 className="filter-title">Site</h2>
              <div className="seg seg-stack" role="tablist" aria-label="Mod site">
                {PROVIDERS.map((p) => (
                  <button key={p.id} type="button" role="tab" aria-selected={provider === p.id} className={provider === p.id ? "seg-on" : ""} onClick={() => setProvider(p.id)}>
                    {p.label}
                  </button>
                ))}
              </div>
            </div>
            <div className="filter-block">
              <h2 className="filter-title">Minecraft version</h2>
              <div className={`version-pill ${locked ? "is-locked" : ""}`}>
                <Select
                  ariaLabel="Minecraft version"
                  value={version}
                  disabled={locked}
                  title={
                    locked
                      ? `Locked to “${selection.instance?.name}”. Choose “No instance” to switch.`
                      : "Choose the Minecraft version to browse"
                  }
                  options={selection.versions.map((v) => ({ value: v, label: v }))}
                  onChange={(next) => selection.setVersion(next)}
                />
              </div>
              <p className="muted small version-hint">
                {locked
                  ? `Locked to “${selection.instance?.name}”.`
                  : "No instance chosen, so the version is yours to pick."}
              </p>
            </div>
            {provider === "modrinth" && (
              <div className="filter-block filter-cats">
                <div className="filter-title-row">
                  <h2 className="filter-title" id="cat-label">
                    Categories
                  </h2>
                  <button type="button" className="link-inline" onClick={clearFilters}>
                    Clear filters
                  </button>
                </div>
                <div className="radio-list" role="radiogroup" aria-labelledby="cat-label">
                  {[{ id: "", label: "All" }, ...MOD_CATEGORIES].map((c) => (
                    <button key={c.id || "all"} type="button" role="radio" aria-checked={category === c.id} className={`radio-row ${category === c.id ? "radio-on" : ""}`} onClick={() => setCategory(c.id)}>
                      <span className="radio-dot" aria-hidden="true" />
                      {c.label}
                    </button>
                  ))}
                </div>
              </div>
            )}
          </aside>

          <div className="browse-main">
            {provider === "curseforge" && !curseforge && (
              <p className="muted small">
                CurseForge search needs an API key from CurseForge, which this build does not include. Modrinth works without one.
              </p>
            )}
            <div className="browse-bar">
              <div className="seg seg-icons" role="radiogroup" aria-label="Result layout">
                <button type="button" role="radio" aria-checked={layout === "grid"} aria-label="Grid results" className={layout === "grid" ? "seg-on" : ""} onClick={() => setLayout("grid")}>
                  <GridIcon />
                </button>
                <button type="button" role="radio" aria-checked={layout === "list"} aria-label="List results" className={layout === "list" ? "seg-on" : ""} onClick={() => setLayout("list")}>
                  <ListIcon />
                </button>
              </div>
              <form className="search-box search-grow" onSubmit={onSubmit} role="search">
                <SearchIcon />
                <input type="text" aria-label="Search mods" placeholder="Start typing a mod name…" value={query} onChange={(e) => setQuery(e.target.value)} />
                <button type="submit" className="btn btn-primary btn-small" disabled={searching}>
                  Search
                </button>
              </form>
              <Select
                className="sort-pick"
                ariaLabel="Sort by"
                value={sort}
                options={MOD_SORTS.map((o) => ({ value: o.id, label: o.label }))}
                onChange={setSort}
                align="end"
              />
            </div>

            {searchError && <p className="error-text" role="alert">{searchError}</p>}
            {searching && hits === null && <Spinner label="Searching" />}
            {rankedHits && rankedHits.length === 0 && !searching && !searchError && <p className="muted">No Fabric mods found for Minecraft {version}.</p>}
            {rankedHits && rankedHits.length > 0 && (
              <ul className={`mod-results ${layout === "list" ? "mod-results-list" : ""} ${searching ? "is-loading" : ""}`}>
                {rankedHits.map((h) => {
                  const key = `${h.provider}:${h.id}`;
                  const installedNow = installedFor(h, installed);
                  const isDone = done.includes(key) || installedNow !== null;
                  return (
                    <li key={key} className="mod-card">
                      <div className="mod-card-art" aria-hidden="true">
                        {h.iconUrl ? (
                          <img className="mod-icon" src={h.iconUrl} alt="" loading="lazy" width={72} height={72} referrerPolicy="no-referrer" />
                        ) : (
                          <span className="mod-icon mod-icon-empty">{h.title.slice(0, 1).toUpperCase()}</span>
                        )}
                      </div>
                      <div className="mod-body">
                        <h3>{h.title}</h3>
                        <p className="mod-by">{h.author ? `by ${h.author}` : "\u00a0"}</p>
                        <p className="mod-desc">{h.description}</p>
                        {installedNow && (
                          <p className="mod-installed" title={installedNow.fileName}>
                            <CheckIcon />
                            Installed{installedNow.version ? ` · ${installedNow.version}` : ""}
                          </p>
                        )}
                      </div>
                      <div className="mod-foot">
                        <span className="mod-downloads">
                          <DownloadIcon />
                          <span className="mono">{formatDownloads(h.downloads)}</span>
                          <span className="visually-hidden"> downloads</span>
                        </span>
                        <div className="mod-foot-actions">
                          {h.provider === "modrinth" && (
                            <button
                              type="button"
                              className="btn btn-small"
                              aria-haspopup="dialog"
                              aria-label={`Versions of ${h.title}`}
                              onClick={() =>
                                void openVersionsModal(
                                  h.id,
                                  h.title,
                                  installedNow ? [installedNow.fileName] : [],
                                  h.iconUrl,
                                  "mod",
                                )
                              }
                            >
                              Versions
                            </button>
                          )}
                          <button
                            type="button"
                            className="btn btn-primary btn-small"
                            disabled={!fabricReady || busy !== null || isDone}
                            aria-label={`Install ${h.title}`}
                            onClick={() => install(h.provider, h.id, h.title)}
                          >
                            {isDone ? "Installed" : busy === h.id ? "Installing…" : "Install"}
                          </button>
                        </div>
                      </div>
                    </li>
                  );
                })}
              </ul>
            )}
            <Pagination page={page} pages={pages} onPage={(n) => void search(query, n)} />
          </div>
        </div>
      )}

      {versionModal && (
        <ModVersionsModal
          target={versionModal}
          compatTarget={compatTarget}
          hasInstance={selection.instance !== null}
          fabricReady={fabricReady}
          rawVersions={versions[versionModal.cacheKey]}
          loading={versionsBusy === versionModal.cacheKey}
          busy={busy !== null}
          filter={versionFilter}
          onFilterChange={setVersionFilter}
          onClose={() => setVersionModal(null)}
          onPick={(chosen) => void useVersion(versionModal.project, versionModal.title, chosen, versionModal.replace)}
        />
      )}

      {needInstance &&
        (() => {
          const dialog = (
            <div className="modal-backdrop" role="presentation" onClick={() => setNeedInstance(null)}>
              <div
                className="modal add-instance-modal"
                role="dialog"
                aria-modal="true"
                aria-labelledby="add-instance-title"
                onClick={(e) => e.stopPropagation()}
              >
                <h2 className="modal-title" id="add-instance-title">
                  Add an instance first
                </h2>
                <p>
                  Mods, shaders and texture packs live inside an instance, with its own Minecraft version and mods folder.
                  Make one, then install <strong>{needInstance}</strong> into it.
                </p>
                <div className="row add-instance-actions">
                  <button type="button" className="btn" onClick={() => setNeedInstance(null)}>
                    Not now
                  </button>
                  <button
                    type="button"
                    className="btn btn-primary"
                    onClick={() => {
                      setNeedInstance(null);
                      onNavigate("versions");
                    }}
                  >
                    <PlusIcon /> Add instance
                  </button>
                </div>
              </div>
            </div>
          );
          const target = typeof document !== "undefined" ? (document.getElementById("root") ?? document.body) : null;
          return target ? createPortal(dialog, target) : dialog;
        })()}
    </div>
  );
}

/** Popup dialog revealing published mod versions and whether each works with the target instance. */
function ModVersionsModal({
  target,
  compatTarget,
  hasInstance,
  fabricReady,
  rawVersions,
  loading,
  busy,
  filter,
  onFilterChange,
  onClose,
  onPick,
}: {
  target: VersionModalTarget;
  compatTarget: ModCompatibilityTarget;
  hasInstance: boolean;
  fabricReady: boolean;
  rawVersions: ModVersion[] | undefined;
  loading: boolean;
  busy: boolean;
  filter: "all" | "compatible";
  onFilterChange: (next: "all" | "compatible") => void;
  onClose: () => void;
  onPick: (chosen: ModVersion) => void;
}) {
  const rows = useMemo(() => {
    if (!rawVersions) return [];
    const sorted = sortModVersionsForTarget(rawVersions, compatTarget);
    return sorted.map((v) => ({
      version: v,
      compat: evaluateModVersionCompatibility(v, compatTarget),
    }));
  }, [rawVersions, compatTarget]);

  const compatibleCount = useMemo(() => rows.filter((r) => r.compat.compatible).length, [rows]);
  const visibleRows = filter === "compatible" ? rows.filter((r) => r.compat.compatible) : rows;
  const loaderName = compatTarget.loader === "fabric" ? "Fabric" : "Vanilla";

  const modal = (
    <div className="modal-backdrop mod-versions-backdrop" role="presentation" onClick={onClose}>
      <div
        className="modal mod-versions-modal"
        role="dialog"
        aria-modal="true"
        aria-labelledby="mod-versions-modal-title"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="mv-modal-head">
          <div className="mv-modal-title-wrap">
            {target.iconUrl ? (
              <img className="mv-modal-icon" src={target.iconUrl} alt="" referrerPolicy="no-referrer" />
            ) : (
              <span className="mv-modal-icon mv-modal-icon-fallback" aria-hidden="true">
                {target.title.slice(0, 1).toUpperCase()}
              </span>
            )}
            <div className="mv-modal-heading">
              <h2 className="modal-title" id="mod-versions-modal-title">
                {target.title} versions
              </h2>
              <p className="muted small">
                Checking compatibility against{" "}
                <strong>{compatTarget.instanceName ?? `Minecraft ${compatTarget.minecraft}`}</strong> (
                {compatTarget.minecraft} · {loaderName})
              </p>
            </div>
          </div>
          <button type="button" className="icon-btn mv-modal-close" aria-label="Close versions window" onClick={onClose}>
            <CloseIcon />
          </button>
        </div>

        <div className="mv-popup-summary">
          <div className="mv-popup-counts">
            {rawVersions !== undefined ? (
              <>
                <Badge tone={compatibleCount > 0 ? "good" : "warn"}>
                  {compatibleCount} compatible
                </Badge>
                <span className="muted small mono">{rows.length} total releases</span>
              </>
            ) : (
              <span className="muted small">Loading releases…</span>
            )}
          </div>
          <div className="seg" role="radiogroup" aria-label="Filter mod versions">
            {(
              [
                ["all", "All versions"],
                ["compatible", "Compatible only"],
              ] as const
            ).map(([id, label]) => (
              <button
                key={id}
                type="button"
                role="radio"
                aria-checked={filter === id}
                className={filter === id ? "seg-on" : ""}
                onClick={() => onFilterChange(id)}
              >
                {label}
              </button>
            ))}
          </div>
        </div>

        {!hasInstance && (
          <div className="mv-popup-notice" role="status">
            <WarningIcon />
            <span>Select a Fabric instance in the header to install a mod version directly into it.</span>
          </div>
        )}
        {hasInstance && compatTarget.loader !== "fabric" && (
          <div className="mv-popup-notice mv-popup-notice-bad" role="status">
            <WarningIcon />
            <span>
              <strong>{compatTarget.instanceName}</strong> runs Vanilla Minecraft, so mods cannot work with it unless
              its loader is Fabric.
            </span>
          </div>
        )}
        {hasInstance && compatTarget.loader === "fabric" && !fabricReady && (
          <div className="mv-popup-notice" role="status">
            <WarningIcon />
            <span>
              Install Minecraft {compatTarget.minecraft} with Fabric on this instance first before adding mod files.
            </span>
          </div>
        )}

        <div className="mv-popup-body">
          {loading || rawVersions === undefined ? (
            <div className="mv-popup-loading">
              <Spinner label="Looking up releases and compatibility" />
            </div>
          ) : visibleRows.length === 0 ? (
            <p className="muted small mv-note">
              {rows.length === 0
                ? "No published versions were found for this mod."
                : `No compatible release was found for ${compatTarget.instanceName ?? `Minecraft ${compatTarget.minecraft}`} (${compatTarget.minecraft} · ${loaderName}). Switch to "All versions" to inspect other releases.`}
            </p>
          ) : (
            <ul className="mv-popup-list" aria-label={`Available versions of ${target.title}`}>
              {visibleRows.slice(0, 60).map(({ version: v, compat }) => {
                const canInstall = compat.compatible && hasInstance && fabricReady && !busy;
                const disabledReason = !compat.compatible
                  ? compat.reason
                  : !hasInstance
                    ? "Choose a Fabric instance first"
                    : !fabricReady
                      ? `Install Minecraft ${compatTarget.minecraft} with Fabric first`
                      : undefined;
                return (
                  <li
                    key={v.id}
                    className={`mv-popup-row ${compat.compatible ? "is-compatible" : "is-incompatible"}`}
                  >
                    <div className="mv-popup-main">
                      <div className="mv-popup-top">
                        <strong className="mv-name mono">{v.name}</strong>
                        <span className={`mv-kind mv-${v.versionType}`}>{v.versionType}</span>
                        <span className={`mv-compat-pill ${compat.compatible ? "is-good" : "is-bad"}`}>
                          {compat.compatible ? "Compatible" : "Incompatible"}
                        </span>
                      </div>
                      <div className="mv-popup-meta">
                        <span className="mono">{compat.loadersLabel}</span>
                        <span>·</span>
                        <span className="mono">MC {compat.versionsLabel}</span>
                        <span>·</span>
                        <span className="mono">{formatDownloads(v.downloads)} downloads</span>
                      </div>
                      <p className={`mv-compat-reason ${compat.compatible ? "is-good" : "is-bad"}`}>
                        {compat.reason}
                      </p>
                    </div>
                    <button
                      type="button"
                      className={`btn btn-small ${canInstall ? "btn-primary" : ""}`.trim()}
                      disabled={!canInstall}
                      title={disabledReason}
                      onClick={() => onPick(v)}
                    >
                      {target.replace.length > 0 ? "Use this" : "Install"}
                    </button>
                  </li>
                );
              })}
            </ul>
          )}
        </div>

        <div className="mv-modal-foot">
          <span className="muted small">Showing releases evaluated for {compatTarget.minecraft} ({loaderName})</span>
          <button type="button" className="btn" onClick={onClose}>
            Close
          </button>
        </div>
      </div>
    </div>
  );

  const portalTarget = typeof document !== "undefined" ? (document.getElementById("root") ?? document.body) : null;
  return portalTarget ? createPortal(modal, portalTarget) : modal;
}
