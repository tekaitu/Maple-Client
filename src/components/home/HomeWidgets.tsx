import { useEffect, useMemo, useState } from "react";
import type { InstanceView } from "../../api/types";
import { useHomeLayout } from "../../core/homeLayout";
import { gameInstallView } from "../../core/installProgress";
import { useInstanceMetaMap } from "../../core/instanceMeta";
import { recentlyPlayed, requiredJava } from "../../core/instances";
import {
  PRESET_CATEGORY_LABEL,
  createPlayPreset,
  deletePlayPreset,
  markPresetUsed,
  resolvePresetForInstance,
  usePlayPresets,
  type PresetCategory,
} from "../../core/playPresets";
import { formatAgo, readRecent } from "../../core/recent";
import type { AppData } from "../../hooks/useAppData";
import { useTranslation } from "../../i18n";
import { Button } from "../Button";
import { FrontIcon } from "../FrontPrimitives";
import { InstanceIconBadge } from "../InstanceIconBadge";
import { SectionHeading } from "../LauncherDesign";
import type { PageId } from "../Navigation";

interface WidgetProps {
  data: AppData;
  instances: InstanceView[];
  wide: boolean;
  onNavigate: (page: PageId, section?: string) => void;
}

function RecentInstances({ data, instances, wide, onNavigate }: WidgetProps) {
  const { t } = useTranslation();
  const metaMap = useInstanceMetaMap();
  const recent = useMemo(() => recentlyPlayed(instances, readRecent()), [instances]);
  const { selection } = data;
  const instance = selection.instance;
  return (
    <section className={`mh-panel instances-panel ${wide ? "is-wide" : ""}`.trim()} aria-label={t("home.recentTitle")}>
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
}

function PlayPresets({ data, instances, wide }: WidgetProps) {
  const { t } = useTranslation();
  const { selection } = data;
  const instance = selection.instance;
  const playPresets = usePlayPresets();
  const [presetDraftOpen, setPresetDraftOpen] = useState(false);
  const [presetName, setPresetName] = useState("");
  const [presetCategory, setPresetCategory] = useState<PresetCategory>("pvp");
  const [presetRam, setPresetRam] = useState("");
  const [presetHint, setPresetHint] = useState<string | null>(null);
  const [confirmDeletePresetId, setConfirmDeletePresetId] = useState<string | null>(null);

  const categoryLabel = (cat: PresetCategory): string => {
    switch (cat) {
      case "pvp": return t("ecosystem.home.categoryPvp");
      case "survival": return t("ecosystem.home.categorySurvival");
      case "performance": return t("ecosystem.home.categoryPerformance");
      case "recording": return t("ecosystem.home.categoryRecording");
      default: return t("ecosystem.home.categoryCustom");
    }
  };

  const handleCreatePreset = () => {
    const targetInstance = instance ?? recentlyPlayed(instances, readRecent())[0] ?? instances[0];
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

  return (
    <section className={`mh-panel eco-home-card ${wide ? "is-wide" : ""}`.trim()} aria-label={t("ecosystem.home.playPresetsTitle")}>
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
}

function QuickJoin({ data, wide, onNavigate }: WidgetProps) {
  const { t } = useTranslation();
  const instance = data.selection.instance;
  return (
    <section className={`mh-panel quick-join-panel ${wide ? "is-wide" : ""}`.trim()} aria-label={t("ecosystem.home.quickJoinKicker")}>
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
}

function DownloadsWidget({ data, wide, onNavigate, onOpenDownloads }: WidgetProps & { onOpenDownloads: () => void }) {
  const { t } = useTranslation();
  const { game, selection } = data;
  const javaNeeded = requiredJava(selection.version, selection.loader);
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

  const taskTitle = gameProgressView
    ? gameProgressView.stageLabel
    : javaInstallerProgress
      ? `Installing Java ${javaNeeded}`
      : javaMissing
        ? `Java ${javaNeeded} setup needed`
        : game.status?.installed
          ? "Maple Client & game files ready"
          : `Minecraft ${selection.version} is not downloaded yet`;

  const taskPercent = gameProgressView
    ? (gameProgressView.percent ?? 0)
    : javaInstallerProgress && javaInstallerProgress.total
      ? Math.min(100, Math.round((javaInstallerProgress.downloaded / javaInstallerProgress.total) * 100))
      : game.status?.installed
        ? 100
        : 0;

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
          : "Play downloads the game files first";

  return (
    <section aria-label={t("ecosystem.home.backgroundTaskKicker")} className={`mh-panel download-panel ${wide ? "is-wide" : ""}`.trim()}>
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
          onClick={onOpenDownloads}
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
    </section>
  );
}

/** The part of the Play screen that players arrange themselves (Customize the Play screen). */
export function HomeWidgets(props: Omit<WidgetProps, "wide"> & { onOpenDownloads: () => void }) {
  const { widgets } = useHomeLayout();
  const { onOpenDownloads, ...rest } = props;
  const shown = widgets.flatMap((widget) => {
    if (!widget.visible) return [];
    const own = { ...rest, wide: widget.size === "wide" };
    if (widget.id === "recentInstances") return <RecentInstances key={widget.id} {...own} />;
    if (widget.id === "playPresets") return <PlayPresets key={widget.id} {...own} />;
    if (widget.id === "quickJoin") return <QuickJoin key={widget.id} {...own} />;
    if (widget.id === "downloads") return <DownloadsWidget key={widget.id} {...own} onOpenDownloads={onOpenDownloads} />;
    return [];
  });
  return shown.length > 0 ? <div className="mh-widgets">{shown}</div> : null;
}
