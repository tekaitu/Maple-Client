import { useEffect, useMemo, useRef, useState } from "react";
import { api, errorMessage } from "../api/client";
import type { InstanceView, SocialFriend, UpdateCheck } from "../api/types";
import { PlayPanel } from "../components/PlayPanel";
import { RecentServerCard } from "../components/RecentServerCard";
import { Button } from "../components/Button";
import { CustomSelect, FrontIcon, LogoBox, type CustomSelectOption } from "../components/FrontPrimitives";
import { InstanceIconBadge } from "../components/InstanceIconBadge";
import { HomeLayoutEditor } from "../components/HomeLayoutEditor";
import { DownloadCenter } from "../components/DownloadCenter";
import { SectionHeading } from "../components/LauncherDesign";
import { gameInstallView } from "../core/installProgress";
import { formatPlaytime, recentlyPlayed, requiredJava, sortInstances, summarizePlaytime } from "../core/instances";
import { formatAgo, readRecent } from "../core/recent";
import { useHomeLayout, type HomeWidgetId } from "../core/homeLayout";
import { useInstanceMetaMap } from "../core/instanceMeta";
import {
  PRESET_CATEGORY_LABEL,
  createPlayPreset,
  deletePlayPreset,
  markPresetUsed,
  resolvePresetForInstance,
  usePlayPresets,
  type PresetCategory,
} from "../core/playPresets";
import { buildGamingInsights, evaluateMilestones, useGamingSessions } from "../core/insights";
import { useInstanceSnapshots } from "../core/snapshots";
import { readRecentServers, subscribeRecentServers } from "../core/servers";
import { useSharedSessions } from "../core/socialActivity";
import type { PageId } from "../components/Navigation";
import type { AppData } from "../hooks/useAppData";
import { formatPlaytimeLocalized, useTranslation } from "../i18n";
import { SkinHead } from "../components/SkinHead";

/**
 * The Maple Client Adaptive Home launch console, customizable widgets,
 * Play Presets, recent instances, quick join, insights, milestones,
 * and background download center.
 */
export function HomePage({
  data,
  onNavigate,
  onOpenAccount,
  friendCount = 0,
  friends = [],
  friendsLoading = false,
  friendsEligible = false,
  pendingRequestCount = 0,
  onOpenFriends,
  updateCheck,
  updateCheckEnabled,
  onOpenNews,
}: {
  data: AppData;
  onNavigate: (page: PageId, section?: string) => void;
  onOpenAccount: () => void;
  friendCount?: number;
  friends?: SocialFriend[];
  friendsLoading?: boolean;
  friendsEligible?: boolean;
  pendingRequestCount?: number;
  onOpenFriends: () => void;
  updateCheck: UpdateCheck | null;
  updateCheckEnabled: boolean;
  onOpenNews: () => void;
}) {
  const { t, lang } = useTranslation();
  const { selection, game } = data;
  const instances = data.instances.status === "ready" ? data.instances.data : [];
  const metaMap = useInstanceMetaMap();
  const homeLayout = useHomeLayout();
  const playPresets = usePlayPresets();
  const recordedSessions = useGamingSessions();
  const snapshots = useInstanceSnapshots();
  const sharedSessions = useSharedSessions();

  const [hasRecentServers, setHasRecentServers] = useState(() => readRecentServers().length > 0);
  useEffect(() => {
    setHasRecentServers(readRecentServers().length > 0);
    return subscribeRecentServers(() => setHasRecentServers(readRecentServers().length > 0));
  }, []);

  const [layoutEditorOpen, setLayoutEditorOpen] = useState(false);
  const [downloadsOpen, setDownloadsOpen] = useState(false);
  const [presetDraftOpen, setPresetDraftOpen] = useState(false);
  const [presetName, setPresetName] = useState("");
  const [presetCategory, setPresetCategory] = useState<PresetCategory>("pvp");
  const [presetRam, setPresetRam] = useState("");
  const [presetHint, setPresetHint] = useState<string | null>(null);
  const [confirmDeletePresetId, setConfirmDeletePresetId] = useState<string | null>(null);
  const [repairingInstance, setRepairingInstance] = useState(false);
  const [repairFeedback, setRepairFeedback] = useState<string | null>(null);
  const gameRepairRequested = useRef(false);
  const javaRepairRequested = useRef(false);

  const playtime = useMemo(
    () => summarizePlaytime(instances, data.playtime?.status === "ready" ? data.playtime.data : null),
    [instances, data.playtime],
  );
  const recent = useMemo(() => recentlyPlayed(instances, readRecent()), [instances]);
  const instance = selection.instance;
  const loader = instance ? instance.loader : selection.loader;
  const javaNeeded = requiredJava(selection.version);
  const running = game.run.phase === "running" || game.run.phase === "starting";
  const installing = game.installer.phase === "running" || data.installer.state.phase === "running";

  const activeMeta = instance ? metaMap[instance.id] : undefined;

  useEffect(() => {
    if (!gameRepairRequested.current) return;
    if (game.installer.phase === "running") {
      setRepairFeedback("Verifying Minecraft and Fabric files…");
    } else if (game.installer.phase === "idle") {
      setRepairFeedback("Game files are verified and ready.");
      gameRepairRequested.current = false;
      data.game.refresh();
      data.reloadInstances();
    } else if (game.installer.phase === "error") {
      setRepairFeedback(game.installer.message);
      gameRepairRequested.current = false;
    } else if (game.installer.phase === "cancelled") {
      setRepairFeedback("Game file verification was cancelled.");
      gameRepairRequested.current = false;
    }
  }, [game.installer, data.game.refresh, data.reloadInstances]);

  useEffect(() => {
    if (!javaRepairRequested.current) return;
    const state = data.installer.state;
    if (state.phase === "running") {
      setRepairFeedback(`Checking Java ${javaNeeded}…`);
    } else if (state.phase === "done") {
      setRepairFeedback(state.result.message || `Java ${javaNeeded} is ready.`);
      javaRepairRequested.current = false;
      data.reloadJava();
    } else if (state.phase === "error") {
      setRepairFeedback(state.message);
      javaRepairRequested.current = false;
    } else if (state.phase === "cancelled") {
      setRepairFeedback("Java runtime check was cancelled.");
      javaRepairRequested.current = false;
    }
  }, [data.installer.state, data.reloadJava, javaNeeded]);

  const verifySelectedGame = async () => {
    if (repairingInstance || game.installer.phase === "running" || running) return;
    setRepairFeedback(null);
    if (!instance) {
      gameRepairRequested.current = true;
      setRepairFeedback("Verifying Minecraft and Fabric files…");
      game.install();
      return;
    }
    setRepairingInstance(true);
    try {
      const result = await api.repairInstance(instance.id);
      if (result.status === "installed") {
        data.game.refresh();
        data.reloadInstances();
        setRepairFeedback(`${instance.name} is verified and ready.`);
      } else {
        setRepairFeedback(result.message || "Maple could not verify this instance.");
      }
    } catch (error) {
      setRepairFeedback(errorMessage(error));
    } finally {
      setRepairingInstance(false);
    }
  };

  const repairJavaRuntime = () => {
    if (data.installer.state.phase === "running" || running) return;
    javaRepairRequested.current = true;
    setRepairFeedback(`Checking Java ${javaNeeded}…`);
    data.installer.start(javaNeeded);
  };

  const insights = useMemo(
    () => buildGamingInsights(instances, recordedSessions),
    [instances, recordedSessions],
  );
  const ownedCosmetics = data.maple?.snapshot?.cosmetics?.length ?? 0;
  const milestones = useMemo(
    () =>
      evaluateMilestones({
        instances,
        totalPlayMs: Math.max(playtime.totalMs, insights.totalMs),
        friendCount,
        ownedCosmeticCount: ownedCosmetics,
        snapshotCount: snapshots.length,
        sharedSessionCount: sharedSessions.length,
      }),
    [instances, playtime.totalMs, insights.totalMs, friendCount, ownedCosmetics, snapshots.length, sharedSessions.length],
  );
  const earnedMilestones = milestones.filter((m) => m.earned).length;

  const categoryLabel = (cat: PresetCategory): string => {
    switch (cat) {
      case "pvp": return t("ecosystem.home.categoryPvp");
      case "survival": return t("ecosystem.home.categorySurvival");
      case "performance": return t("ecosystem.home.categoryPerformance");
      case "recording": return t("ecosystem.home.categoryRecording");
      default: return t("ecosystem.home.categoryCustom");
    }
  };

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

  const handleCreatePreset = () => {
    const targetInstance = instance ?? recent[0] ?? instances[0];
    if (!targetInstance) {
      setPresetHint(t("ecosystem.home.presetNeedInstance"));
      return;
    }
    const ramMb = presetRam.trim() ? Number(presetRam) : null;
    const created = createPlayPreset({
      name: presetName,
      category: presetCategory,
      instanceId: targetInstance.id,
      memoryMb: ramMb && Number.isFinite(ramMb) ? ramMb : null,
    });
    if (created) {
      setPresetName("");
      setPresetRam("");
      setPresetHint(null);
      setPresetDraftOpen(false);
    }
  };

  const handleSelectPreset = (id: string) => {
    const found = playPresets.find((p) => p.id === id);
    if (!found) return;
    const resolved = resolvePresetForInstance(found, instances);
    if (resolved.instance) {
      selection.selectInstance(resolved.instance);
      markPresetUsed(found.id);
      setPresetHint(t("ecosystem.home.presetLoaded", { name: found.name, summary: resolved.summary }));
    } else {
      setPresetHint(t("ecosystem.home.presetMissingInstance", { name: found.name }));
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

  const renderWidget = (id: HomeWidgetId, wide: boolean) => {
    const wideClass = wide ? "eco-widget-wide" : "";
    switch (id) {
      case "recentInstances":
        return (
          <section key={id} className={`panel instances-panel ${wideClass}`.trim()} aria-label={t("home.recentTitle")}>
            <SectionHeading
              eyebrow={t("home.recentKicker")}
              title={t("home.recentTitle")}
              titleId="recent-title"
              action={
                <button
                  type="button"
                  className="square-button"
                  aria-label="Create instance"
                  title="Browse versions & create instance"
                  onClick={() => onNavigate("versions")}
                >
                  <FrontIcon name="plus" size={18} />
                </button>
              }
            />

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
                  const itemMeta = metaMap[item.id];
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
                          <strong>
                            {item.name}
                            {itemMeta?.favorite ? " ★" : ""}
                          </strong>
                          <small>
                            Minecraft {item.minecraft} · {item.loader === "fabric" ? "Fabric" : "Vanilla"} ·{" "}
                            {item.modCount} {item.modCount === 1 ? "mod" : "mods"}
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
        );

      case "playPresets":
        return (
          <section key={id} className={`panel eco-home-card ${wideClass}`.trim()} aria-label={t("ecosystem.home.playPresetsTitle")}>
            <SectionHeading
              eyebrow={t("ecosystem.home.playPresetsKicker")}
              title={t("ecosystem.home.playPresetsTitle")}
              level={3}
              action={
                <button
                  type="button"
                  className="ghost-button"
                  onClick={() => {
                    setPresetDraftOpen((v) => !v);
                    setConfirmDeletePresetId(null);
                  }}
                >
                  {presetDraftOpen ? t("ecosystem.common.cancel") : t("ecosystem.home.newPreset")}
                </button>
              }
            />
            {presetDraftOpen && (
              <form
                className="eco-preset-form"
                onSubmit={(e) => {
                  e.preventDefault();
                  handleCreatePreset();
                }}
              >
                <input
                  type="text"
                  className="input"
                  placeholder={t("ecosystem.home.presetNamePlaceholder")}
                  value={presetName}
                  maxLength={48}
                  onChange={(e) => setPresetName(e.target.value)}
                />
                <div className="row" style={{ gap: 8, flexWrap: "wrap" }}>
                  <select
                    className="input"
                    value={presetCategory}
                    onChange={(e) => setPresetCategory(e.target.value as PresetCategory)}
                    aria-label={t("ecosystem.home.playPresetsKicker")}
                  >
                    {(Object.keys(PRESET_CATEGORY_LABEL) as PresetCategory[]).map((cat) => (
                      <option key={cat} value={cat}>
                        {categoryLabel(cat)}
                      </option>
                    ))}
                  </select>
                  <input
                    type="number"
                    className="input"
                    placeholder={t("ecosystem.home.presetRamPlaceholder")}
                    value={presetRam}
                    min={512}
                    max={65536}
                    onChange={(e) => setPresetRam(e.target.value)}
                  />
                  <Button
                    type="submit"
                    variant="primary"
                    size="sm"
                    disabled={!presetName.trim()}
                  >
                    {t("ecosystem.common.save")}
                  </Button>
                </div>
              </form>
            )}
            {presetHint && <p className="muted small eco-hint-line" role="status">{presetHint}</p>}
            {playPresets.length === 0 ? (
              <div className="eco-empty">
                <p className="muted small" style={{ margin: 0 }}>
                  {t("ecosystem.home.presetEmpty")}
                </p>
              </div>
            ) : (
              <ul className="eco-preset-list">
                {playPresets.slice(0, 4).map((preset) => {
                  const resolved = resolvePresetForInstance(preset, instances);
                  const confirming = confirmDeletePresetId === preset.id;
                  return (
                    <li key={preset.id} className="eco-preset-row">
                      <button
                        type="button"
                        className="eco-preset-btn"
                        onClick={() => handleSelectPreset(preset.id)}
                      >
                        <strong>{preset.name}</strong>
                        <span className="muted small">
                          {categoryLabel(preset.category)} · {resolved.instance ? resolved.instance.name : t("ecosystem.common.none")} · {resolved.summary}
                        </span>
                      </button>
                      {confirming ? (
                        <div className="row" style={{ gap: 4, flex: "none" }}>
                          <button
                            type="button"
                            className="btn btn-small btn-primary"
                            onClick={() => {
                              deletePlayPreset(preset.id);
                              setConfirmDeletePresetId(null);
                            }}
                          >
                            {t("ecosystem.common.delete")}
                          </button>
                          <button
                            type="button"
                            className="btn btn-small"
                            onClick={() => setConfirmDeletePresetId(null)}
                          >
                            {t("ecosystem.common.cancel")}
                          </button>
                        </div>
                      ) : (
                        <button
                          type="button"
                          className="icon-btn"
                          aria-label={`${t("ecosystem.common.delete")} ${preset.name}`}
                          title={t("ecosystem.common.delete")}
                          onClick={() => setConfirmDeletePresetId(preset.id)}
                        >
                          ×
                        </button>
                      )}
                    </li>
                  );
                })}
              </ul>
            )}
          </section>
        );

      case "quickJoin":
        return (
          <section key={id} className={`panel quick-join-panel ${wideClass}`.trim()} aria-label={t("ecosystem.home.quickJoinKicker")}>
            <SectionHeading
              eyebrow={t("ecosystem.home.quickJoinKicker")}
              title={instance ? instance.name : t("ecosystem.home.quickJoinEmptyTitle")}
              titleId="quick-title"
              level={3}
              description={
                instance
                  ? `Minecraft ${instance.minecraft} · ${instance.loader === "fabric" ? "Fabric" : "Vanilla"} · ${
                      instance.modCount > 0 ? `${instance.modCount} ${instance.modCount === 1 ? "mod" : "mods"}` : "no mods"
                    }`
                  : t("ecosystem.home.quickJoinEmptyDesc")
              }
              action={
                <button type="button" className="ghost-button" onClick={() => onNavigate(instance ? "library" : "versions")}>
                  {instance ? t("ecosystem.home.manageInstances") : t("ecosystem.home.browseVersions")}
                </button>
              }
            />
          </section>
        );

      case "recentServer":
        return null;

      case "downloads":
        return (
          <article key={id} className={`panel download-panel ${wideClass}`.trim()}>
            <div className="download-icon">
              <FrontIcon name="download" size={21} />
            </div>
            <div className="download-copy">
              <span className="section-kicker">{t("ecosystem.home.backgroundTaskKicker")}</span>
              <h3>{taskTitle}</h3>
              <div className="progress">
                <span style={{ width: `${taskPercent}%` }} />
              </div>
              <small>
                <span>{taskDetail}</span>
                <b>{taskPercent}%</b>
              </small>
            </div>
            <div className="eco-dl-actions">
              <button
                type="button"
                className="ghost-button"
                onClick={() => setDownloadsOpen(true)}
                aria-label={t("ecosystem.downloads.title")}
              >
                {t("ecosystem.home.queueBtn")}
              </button>
              <button
                type="button"
                className="more-button"
                aria-label={t("diagnostics.title")}
                title={t("diagnostics.title")}
                onClick={() => onNavigate("diagnostics")}
              >
                <FrontIcon name="more" size={18} />
              </button>
            </div>
          </article>
        );

      case "insights":
        return (
          <section key={id} className={`panel eco-home-card ${wideClass}`.trim()} aria-label={t("ecosystem.home.insightsKicker")}>
            <SectionHeading
              eyebrow={t("ecosystem.home.insightsKicker")}
              title={formatPlaytimeLocalized(Math.max(playtime.totalMs, insights.totalMs), lang)}
              level={3}
              action={
                <span className="eco-milestone-count mono">
                  {earnedMilestones}/{milestones.length}
                </span>
              }
            />
            <div className="eco-insight-stats">
              <div>
                <span className="muted small">{t("ecosystem.home.sessionsLogged")}</span>
                <strong className="mono">{insights.sessionCount}</strong>
              </div>
              <div>
                <span className="muted small">{t("ecosystem.home.topVersion")}</span>
                <strong className="mono">{insights.versionBreakdown[0]?.version ?? "—"}</strong>
              </div>
              <div>
                <span className="muted small">{t("ecosystem.home.snapshotsSaved")}</span>
                <strong className="mono">{snapshots.length}</strong>
              </div>
            </div>
            <div className="eco-milestone-preview">
              {milestones.slice(0, 4).map((m) => (
                <div key={m.id} className={`eco-milestone-chip ${m.earned ? "is-earned" : ""}`.trim()}>
                  <strong>{m.title}</strong>
                  <span className="muted small">{m.progressLabel}</span>
                </div>
              ))}
            </div>
          </section>
        );
    }
  };

  const repairBusy = repairingInstance || game.installer.phase === "running" || data.installer.state.phase === "running";

  return (
    <div className="home home-redesign maple-launch-home">
      <div className="maple-launch-home-main">
      <section className="launch-console maple-home-hero" aria-labelledby="hero-title">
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
          <div className="maple-home-brand-mark" aria-hidden="true"><LogoBox compact /></div>
          <h1 id="hero-title">Maple Client</h1>
          <p className="console-version-line" aria-label="Selected version">
            <span className="mono">{versionSummary}</span>
            {instance && <span>· {instance.name}</span>}
          </p>
          <p className="console-desc">
            {activeMeta?.description ||
              (instance ? t("home.heroSubtitleInstance") : t("home.heroSubtitle"))}
          </p>

          <div className="launch-controls">
            <PlayPanel data={data} onNavigate={onNavigate} onOpenAccount={onOpenAccount} variant="quick" />
            <CustomSelect
              label={t("home.instanceLabel")}
              ariaLabel="Select instance or version"
              value={selectedDropdownValue}
              options={instanceOptions}
              onChange={handleInstanceDropdown}
              footerActions={[
                {
                  label: "Verify game & Fabric files",
                  onClick: () => void verifySelectedGame(),
                  disabled: running || repairBusy,
                  busy: repairingInstance || game.installer.phase === "running",
                },
                {
                  label: `Check / repair Java ${javaNeeded} runtime`,
                  onClick: repairJavaRuntime,
                  disabled: running || data.installer.state.phase === "running",
                  busy: data.installer.state.phase === "running",
                },
              ]}
            />
          </div>

          {repairFeedback && <p className="maple-repair-feedback" role="status">{repairFeedback}</p>}

          <div className="console-links maple-home-links">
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
            <button type="button" className="link-inline" onClick={() => setLayoutEditorOpen(true)}>
              {t("ecosystem.home.customizeHome")}
            </button>
            <span className="dot-sep" aria-hidden="true">
              ·
            </span>
            <button type="button" className="link-inline" onClick={() => onNavigate("settings", "support")}>
              {t("home.supportCta")}
            </button>
          </div>
        </div>

        <div className="console-meta maple-home-meta">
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

      <section className="maple-home-servers" aria-label="Quick play servers">
        {hasRecentServers ? (
          <RecentServerCard data={data} onNavigate={onNavigate} onOpenAccount={onOpenAccount} compact />
        ) : (
          <div className="maple-empty-server-strip">
            <div>
              <span className="section-kicker">QUICK PLAY</span>
              <strong>Connect to a server</strong>
            </div>
            <Button variant="secondary" size="sm" onClick={() => onNavigate("servers")}>Add a server</Button>
          </div>
        )}
      </section>

      <section className="maple-home-news" aria-label={t("home.newsTitle")}>
        <div className="maple-home-section-heading">
          <div>
            <span className="section-kicker">MAPLE CLIENT</span>
            <h2>{t("home.newsTitle")}</h2>
          </div>
          <button type="button" className="link-inline" onClick={onOpenNews}>Changelog / News <span aria-hidden="true">→</span></button>
        </div>
        <ReleasePreview check={updateCheck} enabled={updateCheckEnabled} onOpen={onOpenNews} />
      </section>

      <section className="eco-home-grid" aria-label="Activity and instances">
        {homeLayout.widgets
          .filter((w) => w.visible)
          .map((w) => renderWidget(w.id, w.size === "wide"))}
      </section>
      </div>

      <HomeFriendsRail
        friends={friends}
        loading={friendsLoading}
        eligible={friendsEligible}
        pendingCount={pendingRequestCount}
        onOpenFriends={onOpenFriends}
      />

      <HomeLayoutEditor open={layoutEditorOpen} onClose={() => setLayoutEditorOpen(false)} />
      <DownloadCenter open={downloadsOpen} onClose={() => setDownloadsOpen(false)} data={data} />
    </div>
  );
}

function ReleasePreview({
  check,
  enabled,
  onOpen,
}: {
  check: UpdateCheck | null;
  enabled: boolean;
  onOpen: () => void;
}) {
  if (!check) {
    return (
      <button type="button" className="maple-release-preview maple-release-preview--empty" onClick={onOpen}>
        <span className="maple-release-icon" aria-hidden="true"><FrontIcon name="news" size={19} /></span>
        <span className="maple-release-copy">
          <strong>{enabled ? "Checking the official release feed" : "Release updates are not checked automatically"}</strong>
          <small>{enabled ? "The latest Maple Client release notes will appear here." : "Open Changelog / News to check for a release."}</small>
        </span>
        <FrontIcon name="chevron" size={16} />
      </button>
    );
  }

  const notePreview = check.notes.trim().split(/\r?\n/).filter(Boolean).slice(0, 3).join(" · ");
  return (
    <button type="button" className={`maple-release-preview ${check.available ? "is-update" : ""}`.trim()} onClick={onOpen}>
      <span className="maple-release-icon" aria-hidden="true"><FrontIcon name="news" size={19} /></span>
      <span className="maple-release-copy">
        <strong>{check.available ? `Maple Client ${check.latest} is available` : `Maple Client ${check.current} is up to date`}</strong>
        <small>{notePreview || check.installMessage || "Open the official Maple release details."}</small>
      </span>
      <span className={`maple-release-state ${check.available ? "is-new" : ""}`}>{check.available ? "NEW" : "LATEST"}</span>
    </button>
  );
}

function HomeFriendsRail({
  friends,
  loading,
  eligible,
  pendingCount,
  onOpenFriends,
}: {
  friends: SocialFriend[];
  loading: boolean;
  eligible: boolean;
  pendingCount: number;
  onOpenFriends: () => void;
}) {
  const online = friends.filter((friend) => !friend.presence.hidden && friend.presence.status.toLowerCase() !== "offline");
  const offline = friends.filter((friend) => friend.presence.hidden || friend.presence.status.toLowerCase() === "offline");
  const ordered = [...online, ...offline].slice(0, 6);

  return (
    <aside className="maple-home-friends" aria-label="Friends">
      <div className="maple-home-friends-head">
        <div>
          <span className="section-kicker">SOCIAL</span>
          <h2>Friends <span>({online.length} online)</span></h2>
        </div>
        <button type="button" className="link-inline" onClick={onOpenFriends}>View all</button>
      </div>

      {pendingCount > 0 && (
        <button type="button" className="maple-pending-pill" onClick={onOpenFriends} aria-label={`${pendingCount} pending friend requests`}>
          <span aria-hidden="true" />
          {pendingCount} {pendingCount === 1 ? "request" : "requests"}
        </button>
      )}

      {!eligible ? (
        <button type="button" className="maple-friends-empty" onClick={onOpenFriends}>
          <FrontIcon name="users" size={22} />
          <strong>Sign in to open Friends</strong>
          <span>Your Minecraft account powers Maple Friends.</span>
        </button>
      ) : loading ? (
        <div className="maple-friends-loading" role="status">Loading your Friends list…</div>
      ) : ordered.length === 0 ? (
        <button type="button" className="maple-friends-empty" onClick={onOpenFriends}>
          <FrontIcon name="users" size={22} />
          <strong>No friends yet</strong>
          <span>Open Friends to find players and accept requests.</span>
        </button>
      ) : (
        <ul className="maple-friends-list">
          {ordered.map((friend) => {
            const isOnline = !friend.presence.hidden && friend.presence.status.toLowerCase() !== "offline";
            const activity = isOnline
              ? friend.presence.serverAddress?.trim() || (friend.presence.clientSurface === "in_game" ? "Playing Minecraft" : "Online")
              : "Offline";
            return (
              <li key={friend.friendshipId}>
                <button type="button" className="maple-friend-row" onClick={onOpenFriends}>
                  <span className="maple-friend-avatar"><SkinHead uuid={friend.player.minecraftUuid} name={friend.player.username} skinUrl={friend.player.skinUrl ?? undefined} size={34} /></span>
                  <span className="maple-friend-copy">
                    <strong>{friend.player.username}</strong>
                    <small>{activity}</small>
                  </span>
                  <span className={`maple-friend-presence ${isOnline ? "is-online" : ""}`} aria-label={isOnline ? "Online" : "Offline"} />
                </button>
              </li>
            );
          })}
        </ul>
      )}

      <button type="button" className="maple-friends-footer" onClick={onOpenFriends}>
        <FrontIcon name="users" size={15} />
        Open Friends & Chat
        <FrontIcon name="chevron" size={14} />
      </button>
    </aside>
  );
}
