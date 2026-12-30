import { useEffect, useMemo, useRef, useState, type MouseEvent } from "react";
import { api, errorMessage } from "../api/client";
import type { InstanceView, OptifineEdition, VersionEntry } from "../api/types";
import { Button } from "../components/Button";
import { ContextMenu, type ContextMenuItem } from "../components/ContextMenu";
import { CreateInstanceDialog } from "../components/CreateInstance";
import { InstallDialog } from "../components/InstallDialog";
import { InstanceCard } from "../components/InstanceCard";
import { InstanceEditor } from "../components/InstanceEditor";
import { InstanceIconBadge } from "../components/InstanceIconBadge";
import { InstanceLibraryTools } from "../components/InstanceLibraryTools";
import { Select } from "../components/Select";
import { Badge, Banner, PageHeader, Skeleton } from "../components/ui";
import { Icon } from "../components/Icon";
import type { PageId } from "../components/Navigation";
import { FALLBACK_SVG_ART } from "../core/art";
import {
  NO_MAPLE_BUILD,
  familyOf,
  groupByFamily,
  lastPlayedText,
  requiredJava,
  sortInstances,
  supportsFabric,
  supportsOptifine,
  type FamilyGroup,
} from "../core/instances";
import { gameInstallView } from "../core/installProgress";
import { toggleInstanceFavorite, useInstanceMetaMap } from "../core/instanceMeta";
import { useLocalPlaytime } from "../core/insights";
import { javaForVersion } from "../core/java";
import { usernameError } from "../core/game";
import { readBase64 } from "../core/upload";
import type { AppData } from "../hooks/useAppData";
import { usePlayAs } from "../hooks/usePlayAs";
import { formatPlaytimeLocalized, useTranslation } from "../i18n";

/** How many release chips a family card shows before the `+n` control opens the rest. */
const CHIPS_SHOWN = 6;
/** From this many on, the list of instances gets its own search. */
const MANY_INSTANCES = 6;

/** Short version label for a family card: `1.21` for the modern families, `other` never shows. */
function familyLabel(key: string): string {
  if (key === "year") return "26";
  return key === "other" ? "1.9 to 1.15" : key;
}

/**
 * Versions: what is on this PC first, then everything that can still be installed, one card per
 * Minecraft family. The panel on the right is about the release that is chosen: what it needs, its
 * loader, the instances made from it, and Play or Install.
 */
export function VersionsPage({
  data,
  onNavigate,
  onOpenAccount,
}: {
  data: AppData;
  onNavigate: (page: PageId) => void;
  onOpenAccount: () => void;
}) {
  const { t, lang } = useTranslation();
  const { selection, game } = data;
  const playAs = usePlayAs();
  const [catalog, setCatalog] = useState<VersionEntry[] | null>(null);
  const [catalogError, setCatalogError] = useState<string | null>(null);
  const [text, setText] = useState("");
  const [instanceText, setInstanceText] = useState("");
  const instanceMeta = useInstanceMetaMap();
  const [familyFilter, setFamilyFilter] = useState<"all" | "installed" | "modern" | "classic">("all");
  const [snapshotsOpen, setSnapshotsOpen] = useState(false);
  /** Families whose chips have been opened past the first row. */
  const [openedFamilies, setOpenedFamilies] = useState<string[]>([]);
  const [installing, setInstalling] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);
  const [editing, setEditing] = useState<string | null>(null);
  const [pending, setPending] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [optifineBusy, setOptifineBusy] = useState(false);
  const [optifineNotice, setOptifineNotice] = useState<{ tone: "good" | "bad"; text: string } | null>(null);
  const [optifineEditions, setOptifineEditions] = useState<OptifineEdition[]>([]);
  const [optifineEditionsLoading, setOptifineEditionsLoading] = useState(false);
  const [selectedOptifineFile, setSelectedOptifineFile] = useState("");
  const [instanceMenu, setInstanceMenu] = useState<{
    x: number;
    y: number;
    title: string;
    items: ContextMenuItem[];
  } | null>(null);
  const optifineFile = useRef<HTMLInputElement>(null);

  const version = selection.version;
  const loader = selection.loader;
  const fabricAllowed = supportsFabric(version);
  const instances = data.instances.status === "ready" ? data.instances.data : [];
  const playedHere = useLocalPlaytime(instances, data.playtime?.status === "ready" ? data.playtime.data : null);
  const loaded = data.instances.status === "ready";
  const instancesLoading = data.instances.status === "loading";
  const missingOwnership =
    data.account.state.phase === "signedIn" && data.account.state.profile.ownsMinecraft === false;
  const installedVersionIds = useMemo(() => {
    const ids = new Set<string>();
    if (!missingOwnership) {
      for (const inst of instances) ids.add(inst.minecraft);
      if (game.status?.installed && game.status.minecraft) ids.add(game.status.minecraft);
    }
    return ids;
  }, [instances, game.status?.installed, game.status?.minecraft, missingOwnership]);

  useEffect(() => {
    let alive = true;
    void api
      .listVersionCatalog()
      .then((list) => {
        if (alive) setCatalog(list);
      })
      .catch((e) => {
        if (!alive) return;
        setCatalogError(errorMessage(e));
        // Without the desktop backend the picker still offers the versions the
        // launcher knows about, marked as releases with no date.
        setCatalog(
          data.selection.versions.map((id) => ({
            id,
            kind: "release",
            released: null,
            supported: true,
            javaMajor: null,
          })),
        );
      });
    return () => {
      alive = false;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    setOptifineNotice(null);
    if (!supportsOptifine(version) || typeof api.listOptifineEditions !== "function") {
      setOptifineEditions([]);
      setSelectedOptifineFile("");
      setOptifineEditionsLoading(false);
      return;
    }
    let alive = true;
    setOptifineEditionsLoading(true);
    void Promise.resolve(api.listOptifineEditions(version))
      .then((list) => {
        if (!alive) return;
        const safeList = Array.isArray(list) ? list : [];
        setOptifineEditions(safeList);
        setSelectedOptifineFile(safeList[0]?.fileName ?? "");
      })
      .catch(() => {
        if (!alive) return;
        setOptifineEditions([]);
        setSelectedOptifineFile("");
      })
      .finally(() => {
        if (alive) setOptifineEditionsLoading(false);
      });
    return () => {
      alive = false;
    };
  }, [version]);

  const grouped = useMemo<{ groups: FamilyGroup[]; snapshots: number }>(() => {
    if (!catalog) return { groups: [], snapshots: 0 };
    return groupByFamily(catalog);
  }, [catalog]);

  const snapshotIds = useMemo(
    () => (catalog ?? []).filter((entry) => entry.kind === "snapshot").map((entry) => entry.id).slice(0, 14),
    [catalog],
  );

  const shown = useMemo(() => {
    const q = text.trim().toLowerCase();
    return grouped.groups
      .filter((group) => {
        if (familyFilter === "installed") {
          return !missingOwnership && group.versions.some((v) => installedVersionIds.has(v.id));
        }
        if (familyFilter === "modern") {
          return group.family.minor === "year" || (typeof group.family.minor === "number" && group.family.minor >= 16);
        }
        if (familyFilter === "classic") {
          return group.family.minor === "other" || (typeof group.family.minor === "number" && group.family.minor < 16);
        }
        return true;
      })
      .map((group) => ({
        ...group,
        versions: group.versions.filter((v) => {
          if (familyFilter === "installed" && !installedVersionIds.has(v.id)) return false;
          if (!q) return true;
          return v.id.toLowerCase().includes(q) || group.family.title.toLowerCase().includes(q);
        }),
      }))
      .filter((group) => group.versions.length > 0);
  }, [grouped.groups, text, familyFilter, installedVersionIds, missingOwnership]);

  const current = grouped.groups.find((g) => g.family.key === familyOf(version).key) ?? null;
  const currentFamily = current?.family ?? familyOf(version);
  const installedHere = instances.filter((i) => i.minecraft === version);
  const chosen =
    installedHere.find((i) => i.id === selection.instance?.id && i.loader === loader) ??
    installedHere.find((i) => i.loader === loader) ??
    null;
  // OptiFine belongs to a Vanilla instance, whichever loader the rail is showing.
  const optifineTarget = installedHere.find((i) => i.loader === "vanilla") ?? null;
  const installed = game.status?.installed === true && game.status.minecraft === version;
  const running = game.run.phase === "running" || game.run.phase === "starting";
  const downloading = game.installer.phase === "running";
  // Speed and time left are in the download list; here only how far it is.
  const install = game.installer.phase === "running" ? gameInstallView(game.installer.progress, 0, 0) : null;
  const launchVersion = selection.instance?.minecraft ?? version;
  const javaNeeded = requiredJava(launchVersion, selection.instance?.loader ?? loader);
  const java = data.java.status === "ready" ? javaForVersion(data.java.data, javaNeeded) : null;
  const versionJava = requiredJava(version, loader);
  const launchJavaPath = selection.instance?.javaPath ?? java?.path ?? null;
  const nameProblem = playAs.mode === "offline" ? usernameError(playAs.name) : null;
  const released = current?.versions.find((v) => v.id === version)?.released ?? null;

  // The row selects first; the launch itself waits for that instance's status.
  useEffect(() => {
    if (!pending) return;
    if (selection.instance?.id !== pending) return;
    if (!game.status) return;
    setPending(null);
    if (!game.status.installed) {
      setInstalling(selection.instance?.minecraft ?? version);
      return;
    }
    if (!launchJavaPath) {
      setActionError(
        `Java ${javaNeeded} is needed before Minecraft ${launchVersion} can start. Install Java ${javaNeeded} in Settings.`,
      );
      return;
    }
    game.play(launchJavaPath, playAs.mode, playAs.name);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [pending, selection.instance?.id, game.status, launchJavaPath, javaNeeded, launchVersion, playAs.mode, playAs.name]);

  const launch = (instance: InstanceView) => {
    setActionError(null);
    if (running) {
      setActionError("Minecraft is already starting or running.");
      return;
    }
    if (downloading) {
      setActionError("A download is running. Wait for it to finish, then play.");
      return;
    }
    if (nameProblem) {
      setActionError(nameProblem);
      onOpenAccount();
      return;
    }
    selection.selectInstance(instance);
    setPending(instance.id);
  };

  const start = () => {
    setActionError(null);
    if (running) {
      setActionError("Minecraft is already starting or running.");
      return;
    }
    if (downloading) {
      setActionError("A download is running. Wait for it to finish, then play.");
      return;
    }
    if (nameProblem) {
      setActionError(nameProblem);
      onOpenAccount();
      return;
    }
    // Without an instance for this release the install dialog is the next step,
    // because a version becomes an instance only after its files are on disk.
    if (!chosen) {
      setInstalling(version);
      return;
    }
    launch(chosen);
  };

  /** The jar is checked in Rust; this only reads the file and reports the answer. */
  const addOptifine = async (file: File | undefined) => {
    if (!file || !optifineTarget) return;
    setOptifineBusy(true);
    setOptifineNotice(null);
    try {
      const dataBase64 = await readBase64(file);
      await api.installOptifine(optifineTarget.id, file.name, dataBase64);
      await data.reloadInstances();
      setOptifineNotice({ tone: "good", text: `${file.name} is installed. Play starts it through OptiFine.` });
    } catch (e) {
      setOptifineNotice({ tone: "bad", text: errorMessage(e) });
    } finally {
      setOptifineBusy(false);
      if (optifineFile.current) optifineFile.current.value = "";
    }
  };

  const downloadOptifine = async () => {
    if (!optifineTarget || typeof api.downloadOptifine !== "function") return;
    setOptifineBusy(true);
    setOptifineNotice(null);
    try {
      const fileArg = selectedOptifineFile || optifineEditions[0]?.fileName || undefined;
      const saved = await api.downloadOptifine(optifineTarget.id, fileArg);
      await data.reloadInstances();
      setOptifineNotice({
        tone: "good",
        text: `OptiFine ${saved.optifine ?? fileArg ?? ""} is installed. Play starts “${optifineTarget.name}” through OptiFine.`.replace(
          /\s+/g,
          " ",
        ),
      });
    } catch (e) {
      setOptifineNotice({ tone: "bad", text: errorMessage(e) });
    } finally {
      setOptifineBusy(false);
    }
  };

  const dropOptifine = async (instance: InstanceView) => {
    setOptifineBusy(true);
    setOptifineNotice(null);
    try {
      await api.removeOptifine(instance.id);
      await data.reloadInstances();
      setOptifineNotice({ tone: "good", text: "OptiFine is no longer used by this instance. Its jar stays on disk." });
    } catch (e) {
      setOptifineNotice({ tone: "bad", text: errorMessage(e) });
    } finally {
      setOptifineBusy(false);
    }
  };

  const openInstanceMenu = (event: MouseEvent<HTMLElement>, instance: InstanceView) => {
    event.preventDefault();
    const items: ContextMenuItem[] = [
      {
        label: running ? "Minecraft running" : "Play instance",
        icon: <Icon name="play" />,
        disabled: running || downloading,
        onSelect: () => launch(instance),
      },
      {
        label: "Select instance",
        icon: <Icon name="layers" />,
        onSelect: () => selection.selectInstance(instance),
      },
      ...(instance.loader === "fabric"
        ? [
            {
              label: "Manage mods",
              icon: <Icon name="grid" />,
              onSelect: () => {
                selection.selectInstance(instance);
                onNavigate("mods");
              },
            },
          ]
        : []),
      {
        label: "Open folder",
        icon: <Icon name="folder" />,
        dividerBefore: true,
        onSelect: () => openFolder(instance.id),
      },
      {
        label: "Instance settings",
        icon: <Icon name="settings" />,
        onSelect: () => setEditing(instance.id),
      },
    ];
    setInstanceMenu({
      x: event.clientX,
      y: event.clientY,
      title: instance.name,
      items,
    });
  };

  const openFolder = (id: string) => void api.openInstanceFolder(id).catch((e) => setActionError(errorMessage(e)));
  const instanceQuery = instances.length >= MANY_INSTANCES ? instanceText.trim().toLowerCase() : "";
  const listed = sortInstances(instances, "recent")
    .filter((instance) => {
      const meta = instanceMeta[instance.id];
      return `${instance.name} ${instance.minecraft} ${instance.loader} ${meta?.tags.join(" ") ?? ""} ${meta?.description ?? ""}`.toLowerCase().includes(instanceQuery);
    })
    // Favourites stay on top; within each part the last played one is first.
    .sort((a, b) => Number(Boolean(instanceMeta[b.id]?.favorite)) - Number(Boolean(instanceMeta[a.id]?.favorite)));

  const instanceList = (
    <section className="vx-instances" aria-labelledby="vx-instances-title">
      <header className="vx-head">
        <div>
          <h2 id="vx-instances-title">{t("versions.yourInstancesTitle")}</h2>
          <p>
            {loaded
              ? instances.length === 0
                ? t("versions.noInstances")
                : `${instances.length === 1 ? t("versions.oneInstance") : t("versions.manyInstances", { count: instances.length })}, ${t("versions.playedInAll", { duration: formatPlaytimeLocalized(playedHere.totalMs, lang) })}`
              : instancesLoading
                ? t("versions.loadingInstances")
                : data.instances.status === "error"
                  ? t("versions.instancesFailed")
                  : t("versions.instancesDesktopOnly")}
          </p>
        </div>
        <div className="vx-head-actions">
          {instances.length >= MANY_INSTANCES && (
            <label className="search-box vx-inst-search">
              <Icon name="search" />
              <input type="search" aria-label={t("versions.findInstance")} placeholder={t("versions.findInstance")} value={instanceText} onChange={(e) => setInstanceText(e.target.value)} />
            </label>
          )}
          <Button size="sm" icon={<Icon name="grid" />} onClick={() => onNavigate("mods")}>
            Modpacks
          </Button>
          <Button size="sm" variant="primary" icon={<Icon name="add" />} onClick={() => setCreating(true)}>
            Create instance
          </Button>
        </div>
      </header>
      {instancesLoading && <Skeleton label={t("versions.loadingInstances")} lines={3} />}
      {instances.length > 0 && (
        <div className="inst-list">
          {listed.map((instance) => (
            <InstanceCard
              key={instance.id}
              instance={instance}
              meta={instanceMeta[instance.id]}
              onFavorite={() => toggleInstanceFavorite(instance.id)}
              selected={selection.instance?.id === instance.id}
              onSelect={() => selection.selectInstance(instance)}
              onLaunch={() => launch(instance)}
              onMods={() => {
                selection.selectInstance(instance);
                onNavigate("mods");
              }}
              onSettings={() => setEditing(instance.id)}
              onFolder={() => openFolder(instance.id)}
              onContextMenu={(e) => openInstanceMenu(e, instance)}
              launchDisabled={running || downloading}
              launchTitle={running ? "Minecraft is already running." : downloading ? "A download is running." : "Start this instance"}
            />
          ))}
          {listed.length === 0 && <p className="muted">{t("versions.noInstanceMatch", { query: instanceText.trim() })}</p>}
        </div>
      )}
    </section>
  );

  const editingInstance = editing ? (instances.find((i) => i.id === editing) ?? null) : null;

  return (
    <div className="page versions-page vx-page">
      <PageHeader
        title={t("versions.title")}
      >
        {t("versions.subtitle")}
      </PageHeader>

      {actionError && (
        <Banner tone="warn" title="That needs something first">
          {actionError}
        </Banner>
      )}

      <div className="vx">
        <div className="vx-main">
          {(instances.length > 0 || instancesLoading) && instanceList}
          <div className="vx-head">
            <div>
              <h2>{t("versions.catalogTitle")}</h2>
              <p>{t("versions.catalogSubtitle")}</p>
            </div>
          </div>
          <div className="vx-bar">
            <div className="search-box vx-search">
              <Icon name="search" />
              <input
                type="search"
                aria-label="Search a version"
                placeholder="Search a version, e.g. 1.8.9…"
                value={text}
                onChange={(e) => setText(e.target.value)}
              />
            </div>
            <div className="seg vx-filters" role="radiogroup" aria-label="Filter versions">
              {(
                [
                  ["all", "All"],
                  ["installed", "Installed"],
                  ["modern", "Modern"],
                  ["classic", "Classic"],
                ] as const
              ).map(([id, label]) => (
                <button
                  key={id}
                  type="button"
                  role="radio"
                  aria-checked={familyFilter === id}
                  className={familyFilter === id ? "seg-on" : ""}
                  onClick={() => setFamilyFilter(id)}
                >
                  {label}
                </button>
              ))}
            </div>
            <button
              type="button"
              className={`btn vx-snap-toggle ${snapshotsOpen ? "is-on" : ""}`}
              aria-pressed={snapshotsOpen}
              onClick={() => setSnapshotsOpen((v) => !v)}
            >
              Snapshots
              <Icon name="chevron_down" />
            </button>
          </div>

          {catalogError && (
            <Banner tone="warn" title="Mojang's version list could not be read">
              {catalogError} Only the versions built into this launcher are shown.
            </Banner>
          )}

          {!catalog && <Skeleton label="Loading Minecraft versions" lines={4} />}

          {snapshotsOpen && (
            <div className="vx-snapshots" aria-label="Snapshots">
              {snapshotIds.length === 0 ? (
                <p className="muted small">Mojang lists no snapshots this build knows about.</p>
              ) : (
                <>
                  <p className="muted small vx-snap-label">
                    Snapshots, {grouped.snapshots} listed by Mojang, none installable here
                  </p>
                  <div className="vx-snap-row">
                    {snapshotIds.map((id) => (
                      <span key={id} className="vx-chip is-off" title="Snapshots cannot be installed by this build.">
                        {id}
                      </span>
                    ))}
                  </div>
                </>
              )}
            </div>
          )}

          {catalog && familyFilter === "installed" && instancesLoading && (
            <Skeleton label="Loading installed versions" lines={3} />
          )}

          {catalog && !(familyFilter === "installed" && instancesLoading) && shown.length === 0 && (
            <div className="empty empty-big">
              <Icon name="cube" />
              {familyFilter === "installed" && missingOwnership ? (
                <>
                  <h2>No entitled Minecraft versions</h2>
                  <p className="muted">
                    This Microsoft account does not own Minecraft: Java Edition. Switch accounts or browse available
                    versions.
                  </p>
                  <div className="row">
                    <button type="button" className="btn btn-primary" onClick={onOpenAccount}>
                      Switch account
                    </button>
                    <button type="button" className="btn" onClick={() => setFamilyFilter("all")}>
                      Browse all versions
                    </button>
                  </div>
                </>
              ) : familyFilter === "installed" && !text.trim() ? (
                <>
                  <h2>No versions installed yet</h2>
                  <p className="muted">
                    Only Minecraft versions you have installed appear here. Install a version to get started.
                  </p>
                  <button type="button" className="btn btn-primary" onClick={() => setFamilyFilter("all")}>
                    Browse all versions
                  </button>
                </>
              ) : (
                <>
                  <h2>{familyFilter === "installed" ? "No installed versions match" : "No versions match"}</h2>
                  <p className="muted">Try another search.</p>
                  <div className="row">
                    <button type="button" className="btn" onClick={() => setText("")}>
                      Clear the search
                    </button>
                    {familyFilter === "installed" && (
                      <button type="button" className="btn" onClick={() => setFamilyFilter("all")}>
                        Browse all versions
                      </button>
                    )}
                  </div>
                </>
              )}
            </div>
          )}

          {shown.length > 0 && (
            <div className="vx-grid">
              {shown.map(({ family, versions }) => {
                const active = family.key === familyOf(version).key;
                const installedInFamily = versions.filter((v) => installedVersionIds.has(v.id)).length;
                const opened = openedFamilies.includes(family.key);
                const chips = opened ? versions : versions.slice(0, CHIPS_SHOWN);
                return (
                  <article key={family.key} className={`vx-card ${active ? "is-active" : ""} ${opened ? "is-opened" : ""}`.trim()}>
                    <button
                      type="button"
                      className="vx-card-main"
                      aria-label={`Minecraft ${familyLabel(family.key)}`}
                      aria-pressed={active}
                      onClick={() => selection.setVersion(versions[0].id)}
                    >
                      <img
                        className="vx-card-art"
                        src={family.art}
                        alt=""
                        aria-hidden="true"
                        loading="lazy"
                        referrerPolicy="no-referrer"
                        onError={(e) => {
                          if (e.currentTarget.dataset.fallback === "1") return;
                          e.currentTarget.dataset.fallback = "1";
                          e.currentTarget.src = FALLBACK_SVG_ART;
                        }}
                      />
                      <span className="vx-card-shade" aria-hidden="true" />
                      <span className="vx-card-title">{familyLabel(family.key)}</span>
                      {installedInFamily > 0 && (
                        <span className="vx-card-installed" title={t("versions.installedHere", { count: installedInFamily })}>
                          <Icon name="check" /> {installedInFamily}
                        </span>
                      )}
                    </button>
                    <div className="vx-chips">
                      {chips.map((v) => (
                        <button
                          key={v.id}
                          type="button"
                          className={`vx-chip ${v.id === version ? "is-on" : ""} ${installedVersionIds.has(v.id) ? "is-here" : ""}`.trim()}
                          aria-pressed={v.id === version}
                          title={installedVersionIds.has(v.id) ? `${v.id}, installed` : v.id}
                          onClick={() => selection.setVersion(v.id)}
                        >
                          {v.id}
                        </button>
                      ))}
                      {versions.length > CHIPS_SHOWN && (
                        <button
                          type="button"
                          className={`vx-chip is-more ${opened ? "is-open" : ""}`.trim()}
                          aria-expanded={opened}
                          aria-label={
                            opened
                              ? `Show fewer versions of Minecraft ${familyLabel(family.key)}`
                              : `Show all ${versions.length} versions of Minecraft ${familyLabel(family.key)}`
                          }
                          title={opened ? "Show fewer versions" : `Show all ${versions.length} versions`}
                          onClick={() =>
                            setOpenedFamilies((all) =>
                              opened ? all.filter((key) => key !== family.key) : [...all, family.key],
                            )
                          }
                        >
                          {opened ? "Less" : `+${versions.length - CHIPS_SHOWN}`}
                        </button>
                      )}
                    </div>
                  </article>
                );
              })}
            </div>
          )}

          {instances.length === 0 && !instancesLoading && instanceList}
        </div>

        <aside className="vx-rail" aria-label={`Minecraft ${version}`}>
          <div className="vx-rail-head">
            <img
              className="vx-rail-art"
              src={currentFamily.art}
              alt=""
              aria-hidden="true"
              referrerPolicy="no-referrer"
              onError={(e) => {
                if (e.currentTarget.dataset.fallback === "1") return;
                e.currentTarget.dataset.fallback = "1";
                e.currentTarget.src = FALLBACK_SVG_ART;
              }}
            />
            <span className="vx-rail-shade" aria-hidden="true" />
            <div className="vx-rail-title">
              <strong>{version}</strong>
              {installed && (
                <span className="vx-badge vx-badge-good">
                  <Icon name="check" /> {t("versions.installed")}
                </span>
              )}
            </div>
          </div>

          <div className="seg vx-rail-loaders" role="radiogroup" aria-label="Loader">
            {(
              [
                ["vanilla", "Vanilla"],
                ["fabric", "Fabric"],
              ] as const
            ).map(([id, label]) => {
              const disabled = id === "fabric" && !fabricAllowed;
              return (
                <button
                  key={id}
                  type="button"
                  role="radio"
                  aria-checked={loader === id}
                  className={loader === id ? "seg-on" : ""}
                  disabled={disabled}
                  title={disabled ? NO_MAPLE_BUILD : undefined}
                  onClick={() => !disabled && selection.setLoader(id)}
                >
                  {label}
                </button>
              );
            })}
          </div>

          <dl className="vx-facts">
            {released && (
              <div>
                <dt>{t("versions.released")}</dt>
                <dd>{new Date(released).toLocaleDateString(lang, { dateStyle: "medium" })}</dd>
              </div>
            )}
            <div>
              <dt>Java</dt>
              <dd>{data.java.status === "ready" && !javaForVersion(data.java.data, versionJava) ? t("versions.javaMissing", { version: versionJava }) : versionJava}</dd>
            </div>
            <div>
              <dt>{t("versions.mapleInGame")}</dt>
              <dd>{loader === "fabric" ? t("versions.mapleYes") : fabricAllowed ? t("versions.mapleNeedsFabric") : t("versions.mapleNo")}</dd>
            </div>
          </dl>

          {optifineTarget && supportsOptifine(version) && (
            <div className="vx-optifine-block">
              <div className="vx-optifine-head">
                <span className="vx-optifine-name">
                  <Icon name="eye" /> OptiFine
                </span>
                {optifineTarget.optifine ? (
                  <>
                    <span className="vx-badge vx-badge-good">{optifineTarget.optifine}</span>
                    <button
                      type="button"
                      className="link-inline"
                      disabled={optifineBusy}
                      onClick={() => void dropOptifine(optifineTarget)}
                    >
                      Remove
                    </button>
                  </>
                ) : (
                  <div className="vx-optifine-actions">
                    <button
                      type="button"
                      className="btn btn-primary btn-small"
                      disabled={optifineBusy || optifineEditionsLoading}
                      onClick={() => void downloadOptifine()}
                    >
                      {optifineBusy ? "Downloading…" : "Download OptiFine"}
                    </button>
                    <button
                      type="button"
                      className="btn btn-small"
                      disabled={optifineBusy}
                      onClick={() => optifineFile.current?.click()}
                    >
                      Choose jar…
                    </button>
                  </div>
                )}
              </div>
              {!optifineTarget.optifine && optifineEditions.length > 1 && (
                <Select
                  className="vx-optifine-select"
                  ariaLabel="OptiFine edition"
                  value={selectedOptifineFile || optifineEditions[0].fileName}
                  options={optifineEditions.map((ed) => ({
                    value: ed.fileName,
                    label: ed.edition,
                  }))}
                  onChange={setSelectedOptifineFile}
                />
              )}
              <p className="muted small">
                {optifineTarget.optifine
                  ? `“${optifineTarget.name}” starts Minecraft ${version} through OptiFine ${optifineTarget.optifine}.`
                  : `Download OptiFine for ${version} directly for “${optifineTarget.name}”, or choose a local OptiFine .jar file.`}
              </p>
              {optifineNotice && (
                <p className={`vx-optifine-note small vx-note-${optifineNotice.tone}`} role="status">
                  {optifineNotice.text}
                </p>
              )}
              <input
                ref={optifineFile}
                className="visually-hidden"
                type="file"
                accept=".jar"
                aria-label="OptiFine jar"
                onChange={(e) => void addOptifine(e.target.files?.[0])}
              />
            </div>
          )}

          {!optifineTarget && supportsOptifine(version) && (
            <p className="vx-optifine muted small">
              {installedHere.length === 0 ? (
                <>
                  <strong>OptiFine</strong> can be added once {version} is installed: it attaches to an instance, not to a
                  download.
                </>
              ) : (
                <>
                  <strong>OptiFine</strong> needs a Vanilla instance of {version}: this version is only installed with a
                  loader, and OptiFine replaces the game&apos;s own launcher.
                </>
              )}
            </p>
          )}

          <div className="vx-rail-section">
            <header>
              <h2>Instances</h2>
            </header>
            {installedHere.length === 0 ? (
              <p className="muted small">No instance uses Minecraft {version} yet.</p>
            ) : (
              <ul className="vx-packs">
                {installedHere.map((instance) => {
                  const on = selection.instance?.id === instance.id;
                  return (
                    <li key={instance.id}>
                      <button
                        type="button"
                        className={`vx-pack ${on ? "is-on" : ""}`}
                        aria-pressed={on}
                        onClick={() => selection.selectInstance(instance)}
                        onContextMenu={(e) => openInstanceMenu(e, instance)}
                      >
                        <span className="vx-pack-icon" aria-hidden="true">
                          <InstanceIconBadge icon={instance.icon} instanceId={instance.id} size={20} />
                        </span>
                        <span className="vx-pack-main">
                          <strong>{instance.name}</strong>
                          <small>{lastPlayedText(instance.lastPlayed)}</small>
                        </span>
                        {instance.modCount > 0 && (
                          <Badge tone="neutral">
                            {instance.modCount} {instance.modCount === 1 ? "mod" : "mods"}
                          </Badge>
                        )}
                      </button>
                    </li>
                  );
                })}
              </ul>
            )}
          </div>

          {install && (
            <div className="vx-progress" role="status">
              <div>
                <strong>{install.stageLabel}</strong>
                <span>{install.percent !== null ? `${install.percent}%` : ""}</span>
              </div>
              <progress max={100} value={install.percent ?? undefined} aria-label={install.stageLabel} />
              <p>{install.message}</p>
              <Button size="sm" onClick={() => void game.cancelInstall()} disabled={!install.canCancel}>
                {t("common.cancel")}
              </Button>
            </div>
          )}

          <div className="vx-rail-actions">
            <Button
              variant="primary"
              size="lg"
              icon={<Icon name={chosen ? "play" : "download"} />}
              onClick={start}
              disabled={running || downloading}
              title={running ? "Minecraft is already running." : downloading ? "A download is running." : undefined}
            >
              {!chosen ? `Install ${version}` : installed ? "Play" : "Set up & play"}
            </Button>
            {chosen && (
              <div className="vx-rail-more">
                {chosen.loader === "fabric" && (
                  <Button size="sm" icon={<Icon name="grid" />} onClick={() => onNavigate("mods")}>
                    Mods
                  </Button>
                )}
                <Button size="sm" iconOnly aria-label="Open folder" title="Open folder" onClick={() => openFolder(chosen.id)}>
                  <Icon name="folder" />
                </Button>
                <Button size="sm" iconOnly aria-label="Instance settings" title="Instance settings" onClick={() => setEditing(chosen.id)}>
                  <Icon name="settings" />
                </Button>
              </div>
            )}
          </div>
        </aside>
      </div>

      {instances.length > 0 && <InstanceLibraryTools data={data} />}

      {installing && (
        <InstallDialog version={installing} data={data} onClose={() => setInstalling(null)} onNavigate={onNavigate} />
      )}

      {creating && (
        <CreateInstanceDialog
          data={data}
          onClose={() => setCreating(false)}
          onCreated={(instance) => {
            setCreating(false);
            void data.reloadInstances();
            selection.selectInstance(instance);
          }}
        />
      )}

      {editingInstance && (
        <InstanceEditor
          instance={editingInstance}
          data={data}
          onClose={() => setEditing(null)}
          onChanged={() => data.reloadInstances()}
        />
      )}

      {instanceMenu && (
        <ContextMenu
          x={instanceMenu.x}
          y={instanceMenu.y}
          title={instanceMenu.title}
          items={instanceMenu.items}
          onClose={() => setInstanceMenu(null)}
        />
      )}
    </div>
  );
}

// `familyOf` is exported for the Home page's shortcuts and tests.
export { familyOf };
