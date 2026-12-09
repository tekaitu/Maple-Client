import { useEffect, useState } from "react";
import markUrl from "../assets/brand/maple-mark.png";
import type { InstanceView } from "../api/types";
import { PlayPanel } from "../components/PlayPanel";
import { Button } from "../components/Button";
import { CustomSelect, FrontIcon, type CustomSelectOption } from "../components/FrontPrimitives";
import { gameInstallView } from "../core/installProgress";
import { recentlyPlayed, requiredJava } from "../core/instances";
import { formatAgo, readRecent } from "../core/recent";
import type { PageId } from "../components/Navigation";
import type { AppData } from "../hooks/useAppData";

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
  const { selection, game } = data;
  const instances = data.instances.status === "ready" ? data.instances.data : [];
  const recent = recentlyPlayed(instances, readRecent());
  const instance = selection.instance;
  const loader = instance ? instance.loader : selection.loader;
  const running = game.run.phase === "running" || game.run.phase === "starting";
  const installing = game.installer.phase === "running" || data.installer.state.phase === "running";

  const recentVersions = selection.versions
    .filter((v) => !instances.some((i) => i.minecraft === v && i.loader === selection.loader))
    .slice(0, 6);
  if (
    !instance &&
    selection.version &&
    !recentVersions.includes(selection.version) &&
    !instances.some((i) => i.minecraft === selection.version && i.loader === selection.loader)
  ) {
    recentVersions.unshift(selection.version);
  }

  // Instance / version dropdown options synced with real instances and catalog versions
  const instanceOptions: CustomSelectOption[] = [
    ...instances.map((item) => ({
      value: `inst:${item.id}`,
      label: item.name,
      note: `${item.minecraft} · ${item.loader === "fabric" ? "Fabric" : "Vanilla"}`,
    })),
    ...recentVersions.map((v) => ({
      value: `ver:${v}`,
      label: `${selection.loader === "fabric" ? "Fabric" : "Vanilla"} ${v}`,
      note: "Quick release",
    })),
  ];

  const selectedDropdownValue = instance
    ? `inst:${instance.id}`
    : instanceOptions.some((o) => o.value === `ver:${selection.version}`)
      ? `ver:${selection.version}`
      : (instanceOptions[0]?.value ?? `ver:${selection.version}`);

  const handleInstanceDropdown = (val: string) => {
    if (val.startsWith("inst:")) {
      const id = val.slice(5);
      const found = instances.find((i) => i.id === id);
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
          ? "Maple Core & game files ready"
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
      {/* Emerald Voxel Launch Console */}
      <section className="launch-console" aria-labelledby="hero-title">
        <div className="console-copy">
          <div className="eyebrow">
            <span />
            {running
              ? "MINECRAFT RUNNING"
              : installing
                ? "PREPARING FILES"
                : game.status?.installed
                  ? "READY TO PLAY"
                  : "SETUP & LAUNCH"}
          </div>
          <h1 id="hero-title">Your world, your way.</h1>
          <p className="console-version-line" aria-label="Selected version">
            <span className="mono">{versionSummary}</span>
            {instance && <span>· {instance.name}</span>}
          </p>
          <p className="console-desc">
            {instance
              ? "Your selected instance is configured and ready. Maple applies your mods, memory, and runtime settings automatically."
              : "Choose an instance or Minecraft release below. Maple sets up Java, Fabric, and your game files in one click."}
          </p>

          <div className="launch-controls">
            <PlayPanel data={data} onNavigate={onNavigate} onOpenAccount={onOpenAccount} variant="quick" />
            <CustomSelect
              label="INSTANCE"
              ariaLabel="Select instance or version"
              value={selectedDropdownValue}
              options={instanceOptions}
              onChange={handleInstanceDropdown}
            />
          </div>

          <div className="console-links">
            <button type="button" className="link-inline" onClick={() => onNavigate("versions")}>
              {instance ? "Install another version" : "Choose a version"}
            </button>
            <span className="dot-sep" aria-hidden="true">
              ·
            </span>
            <button type="button" className="link-inline" onClick={() => onNavigate("library")}>
              {instance ? "Manage instances" : "Open the Library"}
            </button>
          </div>
        </div>

        <div className="console-graphic" aria-hidden="true">
          <div className="voxel-sun" />
          <div className="voxel hill-back" />
          <div className="voxel hill-front" />
          <div className="voxel-tree tree-one">
            <i />
            <b />
          </div>
          <div className="voxel-tree tree-two">
            <i />
            <b />
          </div>
          <img src={markUrl} alt="" />
        </div>

        <div className="console-meta">
          <span>
            <i />
            {running ? "Game active" : game.status?.installed ? "Client ready" : "Ready to install"}
          </span>
          <span>
            <FrontIcon name="clock" size={13} />
            {lastPlayedAt > 0 ? `Last played ${formatAgo(lastPlayedAt)}` : "Ready for first launch"}
          </span>
        </div>
      </section>

      <section className="client-grid home-lower-grid" aria-label="Activity and instances">
        {/* Recent Instances / Installations */}
        <section className="panel instances-panel" aria-label="Recently played">
          <div className="panel-top">
            <div>
              <span className="section-kicker">RECENT INSTANCES</span>
              <h2 id="recent-title">Recently played</h2>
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
                      <span
                        className={`instance-icon ${item.loader === "fabric" ? "grass-block" : "stone-block"}`}
                        aria-hidden="true"
                      >
                        <i />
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
              •••
            </button>
          </article>
        </div>
      </section>
    </div>
  );
}
