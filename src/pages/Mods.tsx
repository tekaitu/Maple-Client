import { notify } from "../core/notifications";
import { useEffect, useMemo, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { api, errorMessage } from "../api/client";
import type { InstalledMod, InstanceView, LibraryEntry, ModVersion, MrpackInspection } from "../api/types";
import {
  CompassIcon,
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
import { LibraryBrowser } from "../components/library/LibraryBrowser";
import { LibraryDialog } from "../components/library/LibraryDialog";
import { ModDetailsDialog, type DetailsTarget, type InstalledCopy } from "../components/library/ModDetailsDialog";
import { InstanceIconBadge } from "../components/InstanceIconBadge";
import { ModEcosystemTools } from "../components/ModEcosystemTools";
import { ModUpload } from "../components/ModUpload";
import { PackBrowser } from "../components/PackBrowser";
import { Select } from "../components/Select";
import { ShaderNote } from "../components/ShaderNote";
import type { PageId } from "../components/Navigation";
import { Badge, Banner, Card, Spinner } from "../components/ui";
import { nameList } from "../core/library";
import { filterAndRankInstalledMods, formatFileSize, type ModCompatibilityTarget } from "../core/mods";
import { formatPlaytime, lastPlayedText, sortInstances, supportsFabric } from "../core/instances";
import { formatBytes, groupProblems, mrpackFileProblem, readBase64 } from "../core/upload";
import type { AppData } from "../hooks/useAppData";
import { useModJobs } from "../hooks/useModJobs";
import { useModLibrary } from "../hooks/useModLibrary";
import { useTranslation } from "../i18n";

/** How the installed shelf is ordered; the browse results keep their own sort. */
const INSTALLED_SORTS = [
  { value: "name", label: "Name (A-Z)" },
  { value: "name-desc", label: "Name (Z-A)" },
  { value: "version", label: "Version" },
];

export function ModsPage({ data, mode, onNavigate }: { data: AppData; mode: "manage" | "browse"; onNavigate: (page: PageId) => void }) {
  const { t } = useTranslation();
  const { selection, game } = data;
  const version = selection.version;
  const profileId = selection.instance?.id;
  const [busy, setBusy] = useState<string | null>(null);
  const [notice, setNotice] = useState<{ tone: "good" | "bad"; text: string } | null>(null);
  const [modFilter, setModFilter] = useState("");
  const [sortInstalled, setSortInstalled] = useState("name");
  const [filter, setFilter] = useState<"all" | "on" | "off">("all");
  const view = mode;
  /** Browse shows mods, texture packs or shaders; the rest of the page stays the same. */
  const [tab, setTab] = useState<"mods" | "packs" | "shaders">("mods");
  /** The name of something that was about to be installed, while the launcher asks for an instance. */
  const [needInstance, setNeedInstance] = useState<string | null>(null);
  /** A project opened from the installed list, and the tab its details start with. */
  const [opened, setOpened] = useState<{ stack: DetailsTarget[]; tab: "about" | "versions" } | null>(null);
  /** A mod that others need, waiting for a second yes before it is removed or switched off. */
  const [asking, setAsking] = useState<{ mod: InstalledMod; title: string; act: "remove" | "off"; neededBy: string[] } | null>(null);
  const [mrpackOpen, setMrpackOpen] = useState(false);
  const [mrpackDropping, setMrpackDropping] = useState(false);
  const [mrpackFile, setMrpackFile] = useState<File | null>(null);
  const [mrpackData, setMrpackData] = useState<string | null>(null);
  const [mrpackInfo, setMrpackInfo] = useState<MrpackInspection | null>(null);
  const [mrpackName, setMrpackName] = useState("");
  const [mrpackBusy, setMrpackBusy] = useState<"reading" | "installing" | null>(null);
  const [mrpackError, setMrpackError] = useState<string | null>(null);
  const mrpackInput = useRef<HTMLInputElement>(null);
  const mounted = useRef(true);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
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

  const library = useModLibrary(version, profileId, fabricReady);
  const { installed, entries, refresh: refreshInstalled, checking } = library;
  const { reloadInstances } = data;
  const jobs = useModJobs(version, profileId, library, reloadInstances);
  const updates = useMemo(() => {
    const found: Record<string, ModVersion> = {};
    for (const [fileName, entry] of entries) if (entry.update) found[fileName] = entry.update;
    return found;
  }, [entries]);

  useEffect(() => {
    setNotice(null);
  }, [version, profileId, view, tab]);

  const remove = async (fileName: string) => {
    setBusy(fileName);
    try {
      await (profileId ? api.removeMod(version, fileName, profileId) : api.removeMod(version, fileName));
      await refreshInstalled();
      reloadInstances();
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

  /** Removes or switches a mod off, after asking when other mods would stop working. */
  const askFirst = (mod: InstalledMod, act: "remove" | "off") => {
    const neededBy = mod.enabled === false ? [] : (entries.get(mod.fileName)?.neededBy ?? []);
    if (neededBy.length > 0) setAsking({ mod, title: mod.name ?? mod.fileName, act, neededBy });
    else void (act === "remove" ? remove(mod.fileName) : toggle(mod));
  };

  const checkUpdates = async () => {
    setNotice(null);
    const count = await library.checkUpdates();
    if (!mounted.current) return;
    setNotice(
      count === null
        ? { tone: "bad", text: "Modrinth could not be asked for updates. Check your internet connection and try again." }
        : {
            tone: "good",
            text:
              count > 0
                ? `${count} mod${count === 1 ? "" : "s"} can be updated for Minecraft ${version}.`
                : `Every mod is up to date for Minecraft ${version}.`,
          },
    );
  };

  /** Updates one mod, replacing the file that is there. Returns whether it worked. */
  const update = (mod: InstalledMod, chosen?: ModVersion, quiet = false) => {
    const entry = entries.get(mod.fileName);
    const next = chosen ?? entry?.update;
    if (!entry?.projectId || !next) return Promise.resolve(false);
    return jobs.install(
      { id: entry.projectId, title: mod.name ?? mod.fileName },
      { versionId: next.id, replace: [mod.fileName], quiet },
    );
  };

  /** Asks for the version that is there: it stays, and what it needs and does not have is installed. */
  const repair = (mod: InstalledMod, entry: LibraryEntry) =>
    jobs.install(
      { id: entry.projectId!, title: mod.name ?? mod.fileName },
      { versionId: entry.versionId!, replace: [mod.fileName], repair: true },
    );

  const updateAll = async () => {
    const waiting = installed.filter((m) => updates[m.fileName]);
    setNotice(null);
    let good = 0;
    for (const mod of waiting) if (await update(mod, undefined, true)) good += 1;
    if (!mounted.current) return;
    const bad = waiting.length - good;
    setNotice(
      bad === 0
        ? { tone: "good", text: `${good} mod${good === 1 ? " is" : "s are"} up to date again.` }
        : { tone: "bad", text: `${bad} of ${waiting.length} mods could not be updated and stayed as they were. The reason is shown at each mod.` },
    );
  };

  const copyOf = (projectId: string): { mod: InstalledMod; copy: InstalledCopy } | null => {
    const mod = installed.find((m) => entries.get(m.fileName)?.projectId === projectId);
    const entry = mod && entries.get(mod.fileName);
    if (!mod || !entry) return null;
    return { mod, copy: { ...entry, off: mod.enabled === false } };
  };

  const shownMods = useMemo(
    () => filterAndRankInstalledMods(installed, modFilter, filter, sortInstalled),
    [installed, modFilter, filter, sortInstalled],
  );
  const { offCount, enabledCount } = useMemo(() => {
    const off = installed.filter((m) => m.enabled === false).length;
    return { offCount: off, enabledCount: installed.length - off };
  }, [installed]);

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

  const blocked =
    selection.loader !== "fabric"
      ? "Mods need Fabric. Switch this instance to Fabric first."
      : selection.instance && !fabricReady
        ? `Set up Minecraft ${version} with Fabric first.`
        : null;
  const opening = opened?.stack[opened.stack.length - 1] ?? null;
  const openedCopy = opening ? copyOf(opening.id) : null;
  const problemCount = installed.filter((m) => (entries.get(m.fileName)?.problems.length ?? 0) > 0).length;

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
          <p className="eyebrow">{view === "browse" ? t("mods.eyebrowDiscover") : t("mods.eyebrowLibrary")}</p>
          <h1>
            {view === "browse"
              ? tab === "packs"
                ? t("mods.browsePacksTitle")
                : tab === "shaders"
                  ? t("mods.browseShadersTitle")
                  : t("mods.browseTitle")
              : t("mods.manageTitle")}
          </h1>
          <p>
            {view === "browse" && tab === "packs"
              ? `Resource packs for Minecraft ${version}, from Modrinth.`
              : view === "browse" && tab === "shaders"
                ? `Shaders for Minecraft ${version}, from Modrinth. Iris or OptiFine draws them in game.`
                : view === "browse"
                  ? `Fabric mods for Minecraft ${version}, from Modrinth.`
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
          {view === "browse" && !locked && (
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
            supportsFabric(version) ? (
              <button type="button" className="btn btn-pill" onClick={() => selection.setLoader("fabric")}>
                Switch to Fabric
              </button>
            ) : (
              <button type="button" className="btn btn-pill" onClick={() => onNavigate("versions")}>
                Choose version
              </button>
            )
          }
        >
          {supportsFabric(version)
            ? "Vanilla Minecraft cannot load mods. Switch the loader to Fabric to add mods."
            : `Minecraft ${version} uses Vanilla and does not support Fabric mods. Choose a 1.14 or newer version to mod.`}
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
            id="mod-manager"
            title="Installed mods"
            icon={<ModsIcon />}
            description="Update them, switch them on or off, or change their version."
            action={
              <div className="row">
                {library.online === false ? <Badge tone="warn">Modrinth not reachable</Badge> : library.online && <Badge tone="good">Modrinth connected</Badge>}
                <button type="button" className="btn btn-small" onClick={() => onNavigate("browse")}>
                  <CompassIcon /> Browse Modrinth
                </button>
              </div>
            }
          >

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
                {problemCount > 0 && (
                  <Banner tone="warn" title={problemCount === 1 ? "One mod needs attention" : `${problemCount} mods need attention`}>
                    Minecraft may not start like this. What is wrong is written under each mod.
                  </Banner>
                )}
                {library.online === false && (
                  <p className="muted small" role="status">
                    Modrinth cannot be reached, so updates are unknown. Your mods still work, and you can switch them on
                    and off or remove them.
                  </p>
                )}
                {shownMods.length === 0 && <p className="muted small">No installed mod matches.</p>}
                <ul className="mods-rows" aria-label="Installed mods">
                  {shownMods.map((m) => {
                    const off = m.enabled === false;
                    const label = m.fileName.replace(/\.disabled$/i, "");
                    const title = m.name ?? label;
                    const entry = entries.get(m.fileName);
                    const project = entry?.projectId ?? null;
                    const running = project !== null && jobs.working.has(project);
                    const message = project ? jobs.messages.get(project) : undefined;
                    const show = (startTab: "about" | "versions") =>
                      project && setOpened({ stack: [{ id: project, title, iconUrl: m.icon ?? null, author: m.authors?.[0] }], tab: startTab });
                    return (
                      <li key={m.fileName} className={`mods-row ${off ? "is-off" : ""}`}>
                        <div className="mods-row-main">
                          <span className="mods-row-icon" aria-hidden="true">
                            {m.icon ? <img src={m.icon} alt="" loading="lazy" /> : title.slice(0, 1).toUpperCase()}
                          </span>
                          <span className="mods-row-text">
                            <strong title={title}>
                              {project ? (
                                <button type="button" className="ml-name" aria-haspopup="dialog" onClick={() => show("about")}>
                                  {title}
                                </button>
                              ) : (
                                title
                              )}
                            </strong>
                            <small title={m.description ?? undefined}>
                              {m.authors && m.authors.length > 0
                                ? `by ${m.authors.join(", ")}`
                                : m.description
                                  ? m.description
                                  : "Installed file"}
                            </small>
                            {entry?.problems.map((p) => (
                              <small key={p} className="ml-row-note">
                                <WarningIcon /> {p}
                              </small>
                            ))}
                            {entry?.projectId && entry.versionId && library.online && entry.problems.some((p) => /which is (not installed|switched off)\.$/.test(p)) && (
                              <button
                                type="button"
                                className="ml-fix"
                                disabled={busy !== null || running}
                                aria-label={`Install what ${title} needs`}
                                onClick={() => void repair(m, entry)}
                              >
                                {running ? "Installing…" : "Install what it needs"}
                              </button>
                            )}
                            {message && (
                              <small className="ml-row-note" role={message.tone === "bad" ? "alert" : "status"}>
                                <WarningIcon /> {message.text}
                              </small>
                            )}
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
                          {entry?.update && (
                            <button
                              type="button"
                              className="btn btn-small btn-primary"
                              disabled={busy !== null || running}
                              title={`Update to ${entry.update.name}`}
                              aria-label={`Update ${title}`}
                              onClick={() => void update(m)}
                            >
                              <UpdateIcon />
                              {running ? "Updating…" : "Update"}
                            </button>
                          )}
                          {project && (
                            <button
                              type="button"
                              className="icon-btn"
                              disabled={busy !== null || running}
                              aria-label={`Change version of ${title}`}
                              aria-haspopup="dialog"
                              title="Change version"
                              onClick={() => show("versions")}
                            >
                              <RefreshIcon />
                            </button>
                          )}
                          <button
                            type="button"
                            role="switch"
                            aria-checked={!off}
                            aria-label={`${off ? "Enable" : "Disable"} ${label}`}
                            className="toggle"
                            disabled={busy !== null}
                            onClick={() => (off ? void toggle(m) : askFirst(m, "off"))}
                          />
                          <button
                            type="button"
                            className="icon-btn icon-btn-danger"
                            disabled={busy !== null}
                            aria-label={`Remove ${m.fileName}`}
                            title="Remove"
                            onClick={() => askFirst(m, "remove")}
                          >
                            <TrashIcon />
                          </button>
                        </div>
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

          <ModUpload
            version={version}
            profileId={profileId}
            fabricReady={fabricReady}
            onInstalled={async () => {
              await refreshInstalled();
            }}
            key={`${version}-${profileId ?? "default"}`}
          />
        </>
      )}

      {view === "browse" && tab === "packs" && (
        <PackBrowser version={version} profileId={profileId} gameInstalled={game.status?.installed === true} />
      )}

      {view === "browse" && tab === "shaders" && (
        <LibraryBrowser
          key="shaders"
          kind="shader"
          version={version}
          profileId={profileId}
          compat={compatTarget}
          library={library}
          jobs={jobs}
          blocked={blocked}
          onNeedInstance={setNeedInstance}
        >
          <ShaderNote library={library} jobs={jobs} blocked={blocked} onNeedInstance={profileId ? undefined : setNeedInstance} />
        </LibraryBrowser>
      )}

      {view === "browse" && tab === "mods" && (
        <LibraryBrowser
          key="mods"
          kind="mod"
          version={version}
          profileId={profileId}
          compat={compatTarget}
          library={library}
          jobs={jobs}
          blocked={blocked}
          onNeedInstance={setNeedInstance}
        />
      )}

      {opened && opening && (
        <ModDetailsDialog
          target={opening}
          kind="mod"
          compat={compatTarget}
          installed={openedCopy?.copy ?? null}
          blocked={blocked}
          canPlan={fabricReady}
          profileId={profileId}
          working={jobs.working.has(opening.id)}
          message={jobs.messages.get(opening.id) ?? null}
          initialTab={opened.tab}
          onInstall={(chosen) => {
            if (openedCopy) void update(openedCopy.mod, chosen);
            else void jobs.install(opening, chosen ? { versionId: chosen.id, replace: [] } : undefined);
          }}
          onRemove={() => {
            if (openedCopy) void jobs.remove(opening, openedCopy.mod).then((done) => done && setOpened(null));
          }}
          onOpenProject={(p) =>
            setOpened({ stack: [...opened.stack, { id: p.projectId, title: p.title, iconUrl: p.iconUrl }], tab: "about" })
          }
          onBack={opened.stack.length > 1 ? () => setOpened({ ...opened, stack: opened.stack.slice(0, -1) }) : undefined}
          onClose={() => setOpened(null)}
        />
      )}

      {asking && (
        <LibraryDialog
          label={asking.act === "remove" ? `Remove ${asking.title}?` : `Switch off ${asking.title}?`}
          className="ml-ask"
          onClose={() => setAsking(null)}
        >
          <h2 className="modal-title">{asking.act === "remove" ? `Remove ${asking.title}?` : `Switch off ${asking.title}?`}</h2>
          <p>
            {nameList(asking.neededBy)} {asking.neededBy.length === 1 ? "needs" : "need"} it. Minecraft may not start
            without it.
          </p>
          <div className="row">
            <button type="button" className="btn" onClick={() => setAsking(null)}>
              Keep it
            </button>
            <button
              type="button"
              className="btn btn-primary"
              onClick={() => {
                setAsking(null);
                void (asking.act === "remove" ? remove(asking.mod.fileName) : toggle(asking.mod));
              }}
            >
              {asking.act === "remove" ? "Remove anyway" : "Switch off anyway"}
            </button>
          </div>
        </LibraryDialog>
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

      {view === "manage" && (
        <ModEcosystemTools
          instance={selection.instance}
          installed={installed}
          updates={updates}
          javaMajor={data.java.status === "ready" ? data.java.data.selected?.major ?? null : null}
        />
      )}
    </div>
  );
}
