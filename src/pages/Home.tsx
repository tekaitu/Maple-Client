import { useEffect, useMemo, useState } from "react";
import type { InstanceView } from "../api/types";
import { PlayPanel } from "../components/PlayPanel";
import { RecentServerCard } from "../components/RecentServerCard";
import { Button } from "../components/Button";
import { CustomSelect, FrontIcon, type CustomSelectOption } from "../components/FrontPrimitives";
import { InstanceIconBadge } from "../components/InstanceIconBadge";
import { gameInstallView } from "../core/installProgress";
import { formatPlaytime, recentlyPlayed, requiredJava, sortInstances, summarizePlaytime } from "../core/instances";
import { formatAgo, readRecent } from "../core/recent";
import type { PageId } from "../components/Navigation";
import type { AppData } from "../hooks/useAppData";
import { formatPlaytimeLocalized, useTranslation } from "../i18n";
import mapleAmbientUrl from "../../assets/maple-client/v1/backgrounds/main-menu-ambient.png";

/**
 * The Maple Client Home launch console, recent instances, quick join,
 * and active background download task.
 */
export function HomePage({
  data,
  onNavigate,
  onOpenAccount,
}: {
  data: AppData;
  onNavigate: (page: PageId, section?: string) => void;
  onOpenAccount: () => void;
}) {
  const { t, lang } = useTranslation();
  const { selection, game } = data;
  const instances = data.instances.status === "ready" ? data.instances.data : [];
  const playtime = useMemo(
    () => summarizePlaytime(instances, data.playtime?.status === "ready" ? data.playtime.data : null),
    [instances, data.playtime],
  );
  const recent = useMemo(() => recentlyPlayed(instances, readRecent()), [instances]);
  const instance = selection.instance;
  const loader = instance ? instance.loader : selection.loader;
  const running = game.run.phase === "running" || game.run.phase === "starting";
  const installing = game.installer.phase === "running" || data.installer.state.phase === "running";

  const { instanceMap, instanceOptions, selectedDropdownValue } = useMemo(() => {
    const orderedInstances = sortInstances(instances, "recent");
    const byId = new Map<string, InstanceView>();
    const existingKeys = new Set<string>();
    for (const item of orderedInstances) {
      byId.set(item.id, item);
      if (item.loader === selection.loader) {
        existingKeys.add(item.minecraft);
      }
    }

    const quickReleases = selection.versions.filter((v) => !existingKeys.has(v)).slice(0, 6);
    if (!instance && selection.version && !existingKeys.has(selection.version) && !quickReleases.includes(selection.version)) {
      quickReleases.unshift(selection.version);
    }

    const opts: CustomSelectOption[] = [
      ...orderedInstances.map((item) => ({
        value: `inst:${item.id}`,
        label: item.name,
        note: `${item.minecraft} · ${item.loader === "fabric" ? "Fabric" : "Vanilla"}`,
        group: "Instances",
      })),
      ...quickReleases.map((v) => ({
        value: `ver:${v}`,
        label: `${selection.loader === "fabric" ? "Fabric" : "Vanilla"} ${v}`,
        note: "Quick release",
        group: "Quick releases",
      })),
    ];

    const selectedVal = instance
      ? `inst:${instance.id}`
      : opts.some((o) => o.value === `ver:${selection.version}`)
        ? `ver:${selection.version}`
        : (opts[0]?.value ?? `ver:${selection.version}`);

    return { instanceMap: byId, instanceOptions: opts, selectedDropdownValue: selectedVal };
  }, [instances, instance, selection.loader, selection.versions, selection.version]);

  const handleInstanceDropdown = (val: string) => {
    if (val.startsWith("inst:")) {
      const found = instanceMap.get(val.slice(5));
      if (found) selection.selectInstance(found);
    } else if (val.startsWith("ver:")) {
      selection.setVersion(val.slice(4));
    }
  };

  // Active download / background task state
  const [downloadStartedAt, setDownloadStartedAt] = useState(0);
  useEffect(() => {
    if (game.installer.phase === "running") setDownloadStartedAt((at) => (at === 0 ? Date.now() : at));
    else setDownloadStartedAt(0);
  }, [game.installer.phase]);

  const gameProgressView =
    game.installer.phase === "running"
      ? gameInstallView(game.installer.progress, downloadStartedAt || Date.now(), Date.now())
      : null;

  const javaInstallerProgress =
    data.installer.state.phase === "running" ? data.installer.state.progress : null;

  const javaNeeded = requiredJava(selection.version);
  const javaMissing = data.java.status === "ready" && !data.java.data.selected;

  const lastPlayedAt =
    instance?.lastPlayed && instance.lastPlayed > 0
      ? instance.lastPlayed
      : (recent[0]?.lastPlayed ?? 0);

  const versionSummary = instance
    ? `Minecraft ${instance.minecraft} · ${loader === "fabric" ? "Fabric" : "Vanilla"}${
        instance.loader === "fabric" && instance.loaderVersion ? ` ${instance.loaderVersion}` : ""
      }`
    : selection.version
      ? `Minecraft ${selection.version} · ${selection.loader === "fabric" ? "Fabric" : "Vanilla"} · no instance selected`
      : "Pick a version and start your first world.";

  const taskTitle = gameProgressView
    ? gameProgressView.stageLabel
    : javaInstallerProgress
      ? `Installing Java ${javaNeeded}`
      : javaMissing
        ? `Java ${javaNeeded} setup needed`
        : game.status?.installed
          ? "Maple Client & game files ready"
          : "Updating Maple libraries";

  const taskPercent = gameProgressView
    ? (gameProgressView.percent ?? 45)
    : javaInstallerProgress && javaInstallerProgress.total
      ? Math.min(100, Math.round((javaInstallerProgress.downloaded / javaInstallerProgress.total) * 100))
      : game.status?.installed
        ? 100
        : javaMissing
          ? 0
          : 100;

  const activeGameProgress = game.installer.phase === "running" ? game.installer.progress : null;
  const taskDetail = gameProgressView
    ? activeGameProgress && activeGameProgress.total > 0
      ? `${activeGameProgress.done} of ${activeGameProgress.total} files`
      : "Preparing game files…"
    : javaInstallerProgress
      ? javaInstallerProgress.message
      : javaMissing
        ? `Java ${javaNeeded} will be installed automatically on launch`
        : game.status?.installed
          ? `Minecraft ${selection.version} verified`
          : "Libraries synced and ready";

  return (
    <div className="home home-redesign">
      {/* Maple Launch Console */}
      <section className="launch-console" aria-labelledby="hero-title">
        <div className="console-backdrop" aria-hidden="true">
          <img
            className="console-bg-img"
            src={mapleAmbientUrl}
            alt=""
            referrerPolicy="no-referrer"
            draggable={false}
          />
        </div>
        <div className="console-copy">
          <div className="eyebrow">
            <span />
            {running
              ? t("home.eyebrowRunning")
              : installing
                ? t("home.eyebrowPreparing")
                : game.status?.installed
                  ? t("home.eyebrowReady")
                  : t("home.eyebrowSetup")}
          </div>
          <h1 id="hero-title">{t("home.heroTitle")}</h1>
          <p className="console-version-line" aria-label="Selected version">
            <span className="mono">{versionSummary}</span>
            {instance && <span>· {instance.name}</span>}
          </p>
          <p className="console-desc">
            {instance
              ? t("home.heroSubtitleInstance")
              : t("home.heroSubtitle")}
          </p>

          <div className="launch-controls">
            <PlayPanel data={data} onNavigate={onNavigate} onOpenAccount={onOpenAccount} variant="quick" />
            <CustomSelect
              label={t("home.instanceLabel")}
              ariaLabel="Select instance or version"
              value={selectedDropdownValue}
              options={instanceOptions}
              onChange={handleInstanceDropdown}
            />
          </div>

          <div className="console-links">
            <button type="button" className="link-inline" onClick={() => onNavigate("versions")}>
              {instance ? t("home.anotherVersion") : t("home.chooseVersion")}
            </button>
            <span className="dot-sep" aria-hidden="true">
              ·
            </span>
            <button type="button" className="link-inline" onClick={() => onNavigate("library")}>
              {instance ? t("home.manageInstances") : t("home.openLibrary")}
            </button>
            <span className="dot-sep" aria-hidden="true">
              ·
            </span>
            <button type="button" className="link-inline" onClick={() => onNavigate("settings", "support")}>
              {t("home.supportCta")}
            </button>
          </div>
        </div>

        <div className="console-meta">
          <span>
            <i />
            {running ? t("home.gameActive") : game.status?.installed ? t("home.clientReady") : t("home.readyToInstall")}
          </span>
          <span>
            <FrontIcon name="clock" size={13} />
            <strong>{t("playtime.totalLabel")}:</strong>{" "}
            {formatPlaytimeLocalized(playtime.totalMs, lang)} ({t("playtime.totalAcrossGames")})
            {instance ? ` · ${t("playtime.thisInstanceLabel")}: ${formatPlaytime(instance.playTimeMs ?? 0)}` : ""}
          </span>
          <span>
            <FrontIcon name="clock" size={13} />
            {lastPlayedAt > 0
              ? t("home.lastPlayedAgo", { ago: formatAgo(lastPlayedAt) })
              : t("home.readyForFirstLaunch")}
          </span>
        </div>
      </section>

      <section className="client-grid home-lower-grid" aria-label="Activity and instances">
        {/* Recent Instances / Installations */}
        <section className="panel instances-panel" aria-label={t("home.recentTitle")}>
          <div className="panel-top">
            <div>
              <span className="section-kicker">{t("home.recentKicker")}</span>
              <h2 id="recent-title">{t("home.recentTitle")}</h2>
            </div>
            <button
              type="button"
              className="square-button"
              aria-label="Create instance"
              title="Browse versions & create instance"
              onClick={() => onNavigate("versions")}
            >
              <FrontIcon name="plus" size={18} />
            </button>
          </div>

          {recent.length === 0 ? (
            <div className="instances-empty">
              <p>Nothing played yet</p>
              <Button variant="secondary" size="sm" onClick={() => onNavigate("versions")}>
                Install a version
              </Button>
            </div>
          ) : (
            <div className="instance-rows">
              {recent.slice(0, 4).map((item: InstanceView) => {
                const isSelected = instance?.id === item.id;
                return (
                  <article key={item.id} className="instance-row-card">
                    <button
                      type="button"
                      className={`instance-row ${isSelected ? "is-current" : ""}`.trim()}
                      aria-label={`Select ${item.name}`}
                      aria-pressed={isSelected}
                      onClick={() => selection.selectInstance(item)}
                    >
                      <span className="instance-icon instance-icon--real" aria-hidden="true">
                        <InstanceIconBadge icon={item.icon} instanceId={item.id} size={37} />
                      </span>
                      <span>
                        <strong>{item.name}</strong>
                        <small>
                          Minecraft {item.minecraft} · {item.loader === "fabric" ? "Fabric" : "Vanilla"} · {item.modCount}{" "}
                          {item.modCount === 1 ? "mod" : "mods"}
                          {item.lastPlayed > 0 ? ` · Played ${formatAgo(item.lastPlayed)}` : ""}
                        </small>
                      </span>
                      {isSelected && <em>CURRENT</em>}
                      <FrontIcon name="chevron" size={16} />
                    </button>
                  </article>
                );
              })}
            </div>
          )}
        </section>

        <div className="home-side-stack">
          {/* Quick join */}
          <section className="panel quick-join-panel" aria-label="Quick join">
            <div className="panel-top">
              <div>
                <span className="section-kicker">QUICK JOIN</span>
                <h3 id="quick-title">{instance ? instance.name : "Your next world"}</h3>
                <p className="muted small">
                  {instance
                    ? `Minecraft ${instance.minecraft} · ${instance.loader === "fabric" ? "Fabric" : "Vanilla"} · ${
                        instance.modCount > 0 ? `${instance.modCount} ${instance.modCount === 1 ? "mod" : "mods"}` : "no mods"
                      }`
                    : "Pick an instance in the Library or install a version."}
                </p>
              </div>
              <button type="button" className="ghost-button" onClick={() => onNavigate(instance ? "library" : "versions")}>
                {instance ? "Manage instances" : "Browse versions"}
              </button>
            </div>
          </section>

          {/* Recent Server */}
          <RecentServerCard data={data} onNavigate={onNavigate} onOpenAccount={onOpenAccount} />

          {/* Background Task */}
          <article className="panel download-panel">
            <div className="download-icon">
              <FrontIcon name="download" size={21} />
            </div>
            <div className="download-copy">
              <span className="section-kicker">BACKGROUND TASK</span>
              <h3>{taskTitle}</h3>
              <div className="progress">
                <span style={{ width: `${taskPercent}%` }} />
              </div>
              <small>
                <span>{taskDetail}</span>
                <b>{taskPercent}%</b>
              </small>
            </div>
                        <button
              type="button"
              className="more-button"
              aria-label="Open diagnostics"
              title="Diagnostics"
              onClick={() => onNavigate("diagnostics")}
            >
              <FrontIcon name="more" size={18} />
            </button>
          </article>
        </div>
      </section>
    </div>
  );
}
