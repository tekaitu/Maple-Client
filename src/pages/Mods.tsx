import { notify } from "../core/notifications";
import { FormEvent, useCallback, useEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { api, errorMessage } from "../api/client";
import type { InstalledMod, ModHit, ModProvider, ModVersion } from "../api/types";
import {
  CheckIcon,
  CloseIcon,
  CompassIcon,
  DownloadIcon,
  ExternalIcon,
  EyeIcon,
  GridIcon,
  ListIcon,
  ModsIcon,
  PackageIcon,
  PlusIcon,
  RefreshIcon,
  SearchIcon,
  SparkIcon,
  TrashIcon,
  UpdateIcon,
} from "../components/Icons";
import { ModUpload } from "../components/ModUpload";
import { PackBrowser } from "../components/PackBrowser";
import { Pagination } from "../components/Pagination";
import { Select } from "../components/Select";
import { ShaderBrowser } from "../components/ShaderBrowser";
import type { PageId } from "../components/Navigation";
import { Banner, Card, Spinner } from "../components/ui";
import {
  MOD_CATEGORIES,
  MOD_PACKS,
  MOD_SORTS,
  PAGE_SIZE,
  formatDownloads,
  formatFileSize,
  installedFor,
  sameVersion,
  type ModPack,
} from "../core/mods";
import { iconGlyph, lastPlayedText, sortInstances } from "../core/instances";
import type { AppData } from "../hooks/useAppData";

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
  /** Versions of one project, loaded when its version picker is opened. */
  const [versions, setVersions] = useState<Record<string, ModVersion[]>>({});
  const [versionOpen, setVersionOpen] = useState<string | null>(null);
  const [versionsBusy, setVersionsBusy] = useState<string | null>(null);
  const [previewHit, setPreviewHit] = useState<ModHit | null>(null);
  /** Newer builds found by "Check for updates", keyed by installed file name. */
  const [updates, setUpdates] = useState<Record<string, ModVersion>>({});
  const [checking, setChecking] = useState(false);
  const mounted = useRef(true);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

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

  const search = useCallback(
    async (text: string, pageNo: number, cat: string = category, order: string = sort) => {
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

  useEffect(() => {
    setDone([]);
  }, [profileId]);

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

  const installPack = async (pack: ModPack) => {
    if (!requireInstance(pack.title)) return;
    setBusy(`pack:${pack.id}`);
    setNotice(null);
    const failed: string[] = [];
    const skipped: string[] = [];
    for (const mod of pack.mods) {
      try {
        await (profileId ? api.installMod("modrinth", mod.slug, version, profileId) : api.installMod("modrinth", mod.slug, version));
      } catch (e) {
        const text = errorMessage(e);
        if (text.startsWith("No version of this mod is available")) skipped.push(mod.name);
        else failed.push(`${mod.name} (${text})`);
      }
    }
    if (!mounted.current) return;
    const skippedText = skipped.length ? ` Not available for Minecraft ${version} yet: ${skipped.join(", ")}.` : "";
    setNotice(
      failed.length === 0
        ? { tone: "good", text: `${pack.title} installed. Start the game to use it.${skippedText}` }
        : { tone: "bad", text: `Some mods could not be installed: ${failed.join("; ")}.${skippedText}` },
    );
    setBusy(null);
    await refreshInstalled();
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

  /** Opens (or closes) the version list of one project, asking the site once per project. */
  const loadVersions = async (key: string, project: string, kind: "mod" | "shader" = "mod") => {
    if (versionOpen === key) {
      setVersionOpen(null);
      return;
    }
    setVersionOpen(key);
    if (versions[key]) return;
    setVersionsBusy(key);
    try {
      const list = await api.modVersions(project, version, kind);
      if (mounted.current) setVersions((all) => ({ ...all, [key]: list }));
    } catch (e) {
      if (mounted.current) {
        setVersions((all) => ({ ...all, [key]: [] }));
        setNotice({ tone: "bad", text: errorMessage(e) });
      }
    } finally {
      if (mounted.current) setVersionsBusy(null);
    }
  };

  /** Opens the Mod Preview dialog and preloads compatible builds when on Modrinth. */
  const openPreview = (hit: ModHit) => {
    setPreviewHit(hit);
    if (hit.provider !== "modrinth") return;
    const key = `${hit.provider}:${hit.id}`;
    if (versions[key]) return;
    setVersionsBusy(key);
    void api
      .modVersions(hit.id, version, "mod")
      .then((list) => {
        if (mounted.current) setVersions((all) => ({ ...all, [key]: list }));
      })
      .catch(() => {
        if (mounted.current) setVersions((all) => ({ ...all, [key]: [] }));
      })
      .finally(() => {
        if (mounted.current) setVersionsBusy((cur) => (cur === key ? null : cur));
      });
  };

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
      setVersionOpen(null);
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

  const shownMods = installed
    .filter((m) => {
      if (filter !== "all" && (m.enabled === false) !== (filter === "off")) return false;
      return m.fileName.toLowerCase().includes(modFilter.trim().toLowerCase());
    })
    .sort((a, b) => {
      if (sortInstalled === "version") {
        return (b.version ?? "").localeCompare(a.version ?? "", undefined, { numeric: true });
      }
      const left = (a.name ?? a.fileName).toLowerCase();
      const right = (b.name ?? b.fileName).toLowerCase();
      return sortInstalled === "name-desc" ? right.localeCompare(left) : left.localeCompare(right);
    });
  const offCount = installed.filter((m) => m.enabled === false).length;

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
  const packs = sortInstances(data.instances.status === "ready" ? data.instances.data : [], "recent");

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
              ...packs.map((pack) => ({ value: pack.id, label: pack.name, note: pack.minecraft })),
            ]}
            onChange={(next) => selection.selectInstance(packs.find((pack) => pack.id === next) ?? null)}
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
            description="An instance is a modpack: pick one, then install mods into it."
            action={
              <button type="button" className="btn btn-small" onClick={() => onNavigate("versions")}>
                <PlusIcon /> New modpack
              </button>
            }
          >
            {packs.length === 0 ? (
              <p className="muted small">
                No instance yet. Install a version and it becomes a modpack you can add mods to.
              </p>
            ) : (
              <ul className="pack-picker" aria-label="Modpacks">
                {packs.map((pack) => {
                  const active = profileId === pack.id;
                  return (
                    <li key={pack.id}>
                      <button
                        type="button"
                        className={`pack-pick ${active ? "is-on" : ""}`.trim()}
                        aria-pressed={active}
                        onClick={() => selection.selectInstance(pack)}
                      >
                        <span className="pack-pick-icon" aria-hidden="true">
                          {iconGlyph(pack.icon)}
                        </span>
                        <span className="pack-pick-main">
                          <strong>{pack.name}</strong>
                          <small>
                            {pack.minecraft} · {pack.loader === "fabric" ? "Fabric" : "Vanilla"} · {pack.modCount}{" "}
                            {pack.modCount === 1 ? "mod" : "mods"}
                          </small>
                        </span>
                        <span className="pack-pick-last muted small">{lastPlayedText(pack.lastPlayed)}</span>
                      </button>
                    </li>
                  );
                })}
              </ul>
            )}
            <p className="muted small">
              Mods you install below go into the pack you pick here, in its own mods folder.
            </p>
          </Card>

          <Card
            id="mod-manager"
            title="Installed mods"
            icon={<ModsIcon />}
          >
            {installed.length === 0 ? (
              <div className="empty empty-big">
                <ModsIcon />
                <p>
                  <strong>{fabricReady ? "No mods installed yet" : "Nothing to show yet"}</strong>
                </p>
                <p className="muted small">
                  {fabricReady
                    ? "Install a pack below or browse for a mod. Installed mods appear here, where you can switch them off or remove them."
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
                              {m.authors && m.authors.length > 0 ? `by ${m.authors.join(", ")}` : "Installed file"}
                            </small>
                          </span>
                        </div>
                        <div className="mods-row-version">
                          <strong>{m.version ?? formatFileSize(m.size)}</strong>
                          {label !== title && (
                            <small title={label}>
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
                              aria-expanded={versionOpen === `mod:${m.fileName}`}
                              title="Change version"
                              onClick={() => void loadVersions(`mod:${m.fileName}`, String(m.id), "mod")}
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
                        {m.id && versionOpen === `mod:${m.fileName}` && (
                          <div className="mods-row-versions">
                            <VersionList
                              versions={versions[`mod:${m.fileName}`]}
                              busy={versionsBusy === `mod:${m.fileName}` || busy !== null}
                              version={version}
                              onPick={(chosen) => void useVersion(String(m.id), title, chosen, [m.fileName])}
                            />
                          </div>
                        )}
                      </li>
                    );
                  })}
                </ul>
                <p className="muted small">
                  Switched-off mods stay installed but are not loaded the next time the game starts.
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

          <section className="packs" aria-label="Quick packs">
            {MOD_PACKS.map((pack) => (
              <Card
                key={pack.id}
                title={pack.title}
                tone={pack.id === "hud" ? "cyan" : undefined}
                description={pack.description}
                action={
                  <button
                    type="button"
                    className="btn btn-primary btn-pill"
                    disabled={!fabricReady || busy !== null}
                    onClick={() => void installPack(pack)}
                  >
                    <SparkIcon />
                    {busy === `pack:${pack.id}` ? "Installing…" : `Install ${pack.id === "hud" ? "HUD pack" : "performance pack"}`}
                  </button>
                }
              >
                <ul className="pack-list">
                  {pack.mods.map((m) => (
                    <li key={m.slug}>
                      <strong>{m.name}</strong> <span className="muted small">{m.why}</span>
                    </li>
                  ))}
                </ul>
              </Card>
            ))}
          </section>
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
                <input type="text" aria-label="Search mods" placeholder="Search for content…" value={query} onChange={(e) => setQuery(e.target.value)} />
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
            {hits && hits.length === 0 && !searching && !searchError && <p className="muted">No Fabric mods found for Minecraft {version}.</p>}
            {hits && hits.length > 0 && (
              <ul className={`mod-results ${layout === "list" ? "mod-results-list" : ""} ${searching ? "is-loading" : ""}`}>
                {hits.map((h) => {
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
                        <h3>
                          <button type="button" className="mod-title-btn" onClick={() => openPreview(h)}>
                            {h.title}
                          </button>
                        </h3>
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
                          {formatDownloads(h.downloads)}
                          <span className="visually-hidden"> downloads</span>
                        </span>
                        <div className="mod-foot-actions">
                          <button
                            type="button"
                            className="btn btn-small"
                            aria-label={`Preview ${h.title}`}
                            onClick={() => openPreview(h)}
                          >
                            <EyeIcon />
                            Preview
                          </button>
                          {h.provider === "modrinth" && (
                            <button
                              type="button"
                              className="btn btn-small"
                              aria-expanded={versionOpen === key}
                              aria-label={`Versions of ${h.title}`}
                              onClick={() => void loadVersions(key, h.id, "mod")}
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
                      {versionOpen === key && (
                        <div className="mod-versions">
                          <VersionList
                            versions={versions[key]}
                            busy={versionsBusy === key || busy !== null}
                            version={version}
                            onPick={(chosen) =>
                              void useVersion(h.id, h.title, chosen, installedNow ? [installedNow.fileName] : [])
                            }
                          />
                        </div>
                      )}
                    </li>
                  );
                })}
              </ul>
            )}
            <Pagination page={page} pages={pages} onPage={(n) => void search(query, n)} />
          </div>
        </div>
      )}

      {previewHit &&
        createPortal(
          <div className="modal-backdrop" role="presentation" onClick={() => setPreviewHit(null)}>
            <div
              className="modal mod-preview-modal"
              role="dialog"
              aria-modal="true"
              aria-labelledby="mod-preview-title"
              onClick={(e) => e.stopPropagation()}
            >
              <div className="mod-preview-head">
                {previewHit.iconUrl ? (
                  <img
                    className="mod-preview-icon"
                    src={previewHit.iconUrl}
                    alt=""
                    width={52}
                    height={52}
                    referrerPolicy="no-referrer"
                  />
                ) : (
                  <span className="mod-preview-icon" aria-hidden="true">
                    {previewHit.title.slice(0, 1).toUpperCase()}
                  </span>
                )}
                <div className="mod-preview-title-wrap">
                  <h2 id="mod-preview-title">{previewHit.title}</h2>
                  <p className="mod-preview-meta">
                    {previewHit.author ? `by ${previewHit.author} · ` : ""}
                    {formatDownloads(previewHit.downloads)} downloads · {previewHit.provider === "modrinth" ? "Modrinth" : "CurseForge"}
                  </p>
                </div>
                <button
                  type="button"
                  className="icon-btn"
                  aria-label="Close mod preview"
                  onClick={() => setPreviewHit(null)}
                >
                  <CloseIcon />
                </button>
              </div>

              <div className="mod-preview-body">
                <div>
                  <p className="mod-preview-section-title">About</p>
                  <p className="mod-preview-desc">{previewHit.description || "No summary provided."}</p>
                </div>

                {previewHit.provider === "modrinth" && (
                  <div>
                    <p className="mod-preview-section-title">Compatible versions for Minecraft {version}</p>
                    <VersionList
                      versions={versions[`${previewHit.provider}:${previewHit.id}`]}
                      busy={versionsBusy === `${previewHit.provider}:${previewHit.id}` || busy !== null}
                      version={version}
                      onPick={(chosen) => {
                        const installedNow = installedFor(previewHit, installed);
                        void useVersion(
                          previewHit.id,
                          previewHit.title,
                          chosen,
                          installedNow ? [installedNow.fileName] : [],
                        );
                        setPreviewHit(null);
                      }}
                    />
                  </div>
                )}
              </div>

              <div className="mod-preview-foot">
                <div>
                  {previewHit.pageUrl && (
                    <a
                      href={previewHit.pageUrl}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="btn btn-small"
                    >
                      <ExternalIcon />
                      View project page
                    </a>
                  )}
                </div>
                <div className="mod-preview-foot-right">
                  <button type="button" className="btn" onClick={() => setPreviewHit(null)}>
                    Close
                  </button>
                  <button
                    type="button"
                    className="btn btn-primary"
                    disabled={
                      !fabricReady ||
                      busy !== null ||
                      done.includes(`${previewHit.provider}:${previewHit.id}`) ||
                      installedFor(previewHit, installed) !== null
                    }
                    aria-label={`Install latest ${previewHit.title}`}
                    onClick={() => {
                      void install(previewHit.provider, previewHit.id, previewHit.title);
                      setPreviewHit(null);
                    }}
                  >
                    {done.includes(`${previewHit.provider}:${previewHit.id}`) || installedFor(previewHit, installed) !== null
                      ? "Installed"
                      : "Install latest"}
                  </button>
                </div>
              </div>
            </div>
          </div>,
          document.body,
        )}

      {needInstance &&
        createPortal(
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
          </div>,
          document.body,
        )}
    </div>
  );
}

/** The versions of one project, with the button that installs the chosen one. */
function VersionList({
  versions,
  busy,
  version,
  onPick,
}: {
  versions: ModVersion[] | undefined;
  busy: boolean;
  version: string;
  onPick: (chosen: ModVersion) => void;
}) {
  if (versions === undefined) return <p className="muted small mv-note">Looking up the versions…</p>;
  if (versions.length === 0)
    return <p className="muted small mv-note">No version of this is available for Minecraft {version} yet.</p>;
  return (
    <ul className="mv-list" aria-label={`Versions for Minecraft ${version}`}>
      {versions.slice(0, 24).map((v) => (
        <li key={v.id} className="mv-row">
          <span className="mv-name">{v.name}</span>
          <span className={`mv-kind mv-${v.versionType}`}>{v.versionType}</span>
          <button type="button" className="btn btn-small" disabled={busy} onClick={() => onPick(v)}>
            Use this
          </button>
        </li>
      ))}
    </ul>
  );
}
