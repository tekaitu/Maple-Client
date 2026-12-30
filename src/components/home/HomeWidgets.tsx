import { api, errorMessage } from "../../api/client";
import { notify } from "../../core/notifications";
import { Icon } from "../Icon";
import { useEffect, useMemo, useState } from "react";
import type { InstanceView } from "../../api/types";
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
import { InstanceIconBadge } from "../InstanceIconBadge";
import { Select } from "../Select";
import { HomePanel } from "./HomePanel";
import type { PageId } from "../Navigation";

interface WidgetProps {
  data: AppData;
  instances: InstanceView[];
  onNavigate: (page: PageId, section?: string) => void;
}

export function RecentInstances({ data, instances, onNavigate }: WidgetProps) {
  const { t } = useTranslation();
  const metaMap = useInstanceMetaMap();
  const recent = useMemo(() => recentlyPlayed(instances, readRecent()), [instances]);
  const { selection } = data;
  const instance = selection.instance;
  return (
    <HomePanel
      title={t("launcher.recentTitle")}
      actions={
        <Button size="sm" iconOnly aria-label="Create instance" title="Browse versions & create instance" onClick={() => onNavigate("versions")}>
          <Icon name="add" size={16} />
        </Button>
      }
    >

      {recent.length === 0 ? (
        <div className="hw-empty">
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
                      {itemMeta?.favorite && <Icon name="star_full" size={16} />}
                    </strong>
                    <small>
                      Minecraft {item.minecraft}, {item.loader === "fabric" ? "Fabric" : "Vanilla"},{" "}
                      {item.modCount} {item.modCount === 1 ? "mod" : "mods"}
                      {item.lastPlayed > 0 ? `, played ${formatAgo(item.lastPlayed)}` : ""}
                    </small>
                  </span>
                  {isSelected && <Icon name="check" size={16} />}
                </button>
              </article>
            );
          })}
        </div>
      )}
    </HomePanel>
  );
}

export function PlayPresets({ data, instances }: WidgetProps) {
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
    <HomePanel
      title={t("ecosystem.home.playPresetsTitle")}
      actions={
          <Button
            size="sm"
            iconOnly={!presetDraftOpen}
            aria-label={presetDraftOpen ? undefined : t("ecosystem.home.newPreset")}
            title={presetDraftOpen ? undefined : t("ecosystem.home.newPreset")}
            onClick={() => {
              setPresetDraftOpen((v) => !v);
              setConfirmDeletePresetId(null);
            }}
          >
            {presetDraftOpen ? t("ecosystem.common.cancel") : <Icon name="add" />}
          </Button>
      }
    >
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
            <Select
              value={presetCategory}
              onChange={(next) => setPresetCategory(next as PresetCategory)}
              ariaLabel={t("ecosystem.home.playPresetsLabel")}
              options={(Object.keys(PRESET_CATEGORY_LABEL) as PresetCategory[]).map((cat) => ({ value: cat, label: categoryLabel(cat) }))}
            />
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
        <div className="hw-empty">
          <p>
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
                    {categoryLabel(preset.category)}, {resolved.instance ? resolved.instance.name : t("ecosystem.common.none")}, {resolved.summary}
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
                    <Icon name="close" size={16} />
                  </button>
                )}
              </li>
            );
          })}
        </ul>
      )}
    </HomePanel>
  );
}

/** Places a player opens again and again for the instance that is selected. */
export function Shortcuts({ data, onNavigate }: Omit<WidgetProps, "instances">) {
  const { t } = useTranslation();
  const instance = data.selection.instance;
  const openFolder = () => {
    const opened = instance ? api.openInstanceFolder(instance.id) : api.openGameFolder("game");
    opened.catch((error: unknown) =>
      notify({ title: "The folder could not be opened", body: errorMessage(error), tone: "bad", category: "system" }),
    );
  };
  return (
    <HomePanel title={t("launcher.shortcuts")}>
      <div className="hw-shortcuts">
        <button type="button" onClick={openFolder}><Icon name="folder" />{t("launcher.shortcutFolder")}</button>
        <button type="button" onClick={() => onNavigate("mods")}><Icon name="grid" />{t("launcher.shortcutMods")}</button>
        <button type="button" onClick={() => onNavigate("modpacks")}><Icon name="box" />{t("launcher.shortcutPacks")}</button>
        <button type="button" onClick={() => onNavigate("diagnostics")}><Icon name="tools" />{t("launcher.shortcutProblems")}</button>
      </div>
    </HomePanel>
  );
}

export function DownloadsWidget({ data, onOpenDownloads }: { data: AppData; onOpenDownloads: () => void }) {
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
    <HomePanel
      title={t("launcher.downloads")}
      actions={<Button size="sm" variant="ghost" onClick={onOpenDownloads}>{t("launcher.showAll")}</Button>}
    >
      <div className="hw-task">
        <strong>{taskTitle}</strong>
        <div className="progress">
          <span style={{ width: `${taskPercent}%` }} />
        </div>
        <small>
          <span>{taskDetail}</span>
          <b>{taskPercent}%</b>
        </small>
      </div>
    </HomePanel>
  );
}
