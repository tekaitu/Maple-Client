import { useEffect, useState } from "react";
import { createPortal } from "react-dom";
import {
  applyNamedHomeLayout,
  deleteNamedHomeLayout,
  moveHomeWidget,
  resetHomeLayout,
  saveNamedHomeLayout,
  setHomeWidgetSize,
  toggleHomeWidget,
  useHomeLayout,
  type HomeWidgetId,
} from "../core/homeLayout";
import { useSeasonalExperience, type SeasonalPreference } from "../core/seasonal";
import { Icon } from "./Icon";
import { useTranslation } from "../i18n";

/** These two have their own place on the Play screen, so they can only be shown or hidden. */
const FIXED_PLACE = new Set<HomeWidgetId>(["recentServer", "insights"]);

export function HomeLayoutEditor({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { t, dir } = useTranslation();
  const layout = useHomeLayout();
  const seasonal = useSeasonalExperience();
  const [presetName, setPresetName] = useState("");
  const [notice, setNotice] = useState<string | null>(null);
  const [confirmReset, setConfirmReset] = useState(false);
  const [confirmDeleteId, setConfirmDeleteId] = useState<string | null>(null);

  useEffect(() => {
    if (!open) return;
    setNotice(null);
    setConfirmReset(false);
    setConfirmDeleteId(null);
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        e.preventDefault();
        e.stopPropagation();
        onClose();
      }
    };
    window.addEventListener("keydown", onKey, true);
    return () => window.removeEventListener("keydown", onKey, true);
  }, [open, onClose]);

  if (!open) return null;

  const widgetText = (id: HomeWidgetId): { label: string; description: string } => {
    switch (id) {
      case "recentInstances":
        return { label: t("ecosystem.layout.widgetRecentInstances"), description: t("ecosystem.layout.widgetRecentInstancesDesc") };
      case "playPresets":
        return { label: t("ecosystem.layout.widgetPlayPresets"), description: t("ecosystem.layout.widgetPlayPresetsDesc") };
      case "quickJoin":
        return { label: t("ecosystem.layout.widgetQuickJoin"), description: t("ecosystem.layout.widgetQuickJoinDesc") };
      case "recentServer":
        return { label: t("launcher.servers"), description: t("ecosystem.layout.widgetRecentServerDesc") };
      case "downloads":
        return { label: t("ecosystem.layout.widgetDownloads"), description: t("ecosystem.layout.widgetDownloadsDesc") };
      case "insights":
        return { label: t("launcher.activity"), description: t("ecosystem.layout.widgetInsightsDesc") };
    }
  };

  const seasonText = (pref: SeasonalPreference): { label: string; description: string } => {
    switch (pref) {
      case "auto":
        return { label: t("ecosystem.layout.seasonAuto"), description: t("ecosystem.layout.seasonAutoDesc") };
      case "none":
        return { label: t("ecosystem.layout.seasonOff"), description: t("ecosystem.layout.seasonOffDesc") };
      case "winter":
        return { label: t("ecosystem.layout.seasonWinter"), description: t("ecosystem.layout.seasonWinterDesc") };
      case "halloween":
        return { label: t("ecosystem.layout.seasonHalloween"), description: t("ecosystem.layout.seasonHalloweenDesc") };
      case "summer":
        return { label: t("ecosystem.layout.seasonSummer"), description: t("ecosystem.layout.seasonSummerDesc") };
    }
  };

  const handleSavePreset = () => {
    const clean = presetName.trim();
    if (!clean) return;
    const saved = saveNamedHomeLayout(clean);
    if (saved) {
      setPresetName("");
      setNotice(t("ecosystem.layout.savedNotice", { name: saved.name }));
    }
  };

  const handleReset = () => {
    resetHomeLayout();
    setConfirmReset(false);
    setNotice(t("ecosystem.layout.restoredNotice"));
  };

  const seasons: SeasonalPreference[] = ["auto", "none", "winter", "halloween", "summer"];

  return createPortal(
    <div className="modal-backdrop" dir={dir} onClick={onClose}>
      <div
        className="modal eco-modal"
        role="dialog"
        aria-modal="true"
        aria-label={t("ecosystem.layout.title")}
        onClick={(e) => e.stopPropagation()}
      >
        <header className="game-modal-head">
          <div>
            <h2 className="modal-title">{t("ecosystem.layout.title")}</h2>
            <p className="muted small">{t("ecosystem.layout.subtitle")}</p>
          </div>
          <button type="button" className="icon-btn" aria-label={t("ecosystem.common.close")} onClick={onClose}>
            <Icon name="close" />
          </button>
        </header>

        {notice && (
          <p className="eco-inline-notice" role="status">
            {notice}
          </p>
        )}

        <div className="eco-modal-section">
          <h3 className="eco-section-label">{t("ecosystem.layout.widgetsHeading")}</h3>
          <ul className="eco-layout-list">
            {layout.widgets.map((widget, idx) => {
              const meta = widgetText(widget.id);
              const movable = !FIXED_PLACE.has(widget.id);
              return (
                <li key={widget.id} className={`eco-layout-row ${widget.visible ? "" : "is-hidden"}`.trim()}>
                  <div className="eco-layout-info">
                    <strong>{meta.label}</strong>
                    <span className="muted small">{meta.description}</span>
                  </div>
                  <div className="eco-layout-controls">
                    {movable && (
                      <>
                        <button
                          type="button"
                          className="btn btn-small"
                          disabled={idx === 0}
                          aria-label={t("ecosystem.layout.moveUp", { name: meta.label })}
                          title={t("ecosystem.layout.moveUp", { name: meta.label })}
                          onClick={() => moveHomeWidget(widget.id, "up")}
                        >
                          ↑
                        </button>
                        <button
                          type="button"
                          className="btn btn-small"
                          disabled={idx === layout.widgets.length - 1}
                          aria-label={t("ecosystem.layout.moveDown", { name: meta.label })}
                          title={t("ecosystem.layout.moveDown", { name: meta.label })}
                          onClick={() => moveHomeWidget(widget.id, "down")}
                        >
                          ↓
                        </button>
                        <button
                          type="button"
                          className={`btn btn-small ${widget.size === "wide" ? "is-active" : ""}`.trim()}
                          onClick={() => setHomeWidgetSize(widget.id, widget.size === "wide" ? "normal" : "wide")}
                          aria-pressed={widget.size === "wide"}
                        >
                          {widget.size === "wide" ? t("ecosystem.layout.sizeWide") : t("ecosystem.layout.sizeNormal")}
                        </button>
                      </>
                    )}
                    <button
                      type="button"
                      className={`btn btn-small ${widget.visible ? "btn-primary" : ""}`.trim()}
                      aria-pressed={widget.visible}
                      onClick={() => toggleHomeWidget(widget.id)}
                    >
                      {widget.visible ? t("ecosystem.layout.shown") : t("ecosystem.layout.hidden")}
                    </button>
                  </div>
                </li>
              );
            })}
          </ul>
        </div>

        <div className="eco-modal-section">
          <h3 className="eco-section-label">{t("ecosystem.layout.seasonalHeading")}</h3>
          <div className="eco-season-grid" role="radiogroup" aria-label={t("ecosystem.layout.seasonalHeading")}>
            {seasons.map((key) => {
              const info = seasonText(key);
              const selected = seasonal.preference === key;
              return (
                <button
                  key={key}
                  type="button"
                  role="radio"
                  aria-checked={selected}
                  className={`eco-season-btn ${selected ? "is-selected" : ""} ${key === "auto" ? "eco-season-btn--full" : ""}`.trim()}
                  onClick={() => seasonal.setPreference(key)}
                >
                  <strong>{info.label}</strong>
                  <span className="muted small">{info.description}</span>
                </button>
              );
            })}
          </div>
        </div>

        <div className="eco-modal-section">
          <h3 className="eco-section-label">{t("ecosystem.layout.savedHeading")}</h3>
          <form
            className="eco-toolbar"
            onSubmit={(e) => {
              e.preventDefault();
              handleSavePreset();
            }}
          >
            <input
              type="text"
              className="input"
              placeholder={t("ecosystem.layout.layoutNamePlaceholder")}
              value={presetName}
              maxLength={36}
              onChange={(e) => setPresetName(e.target.value)}
            />
            <button type="submit" className="btn btn-primary" disabled={!presetName.trim()}>
              {t("ecosystem.layout.saveLayout")}
            </button>
            {confirmReset ? (
              <div className="row" style={{ gap: 6 }}>
                <button type="button" className="btn btn-primary" onClick={handleReset}>
                  {t("ecosystem.layout.restoreConfirm")}
                </button>
                <button type="button" className="btn" onClick={() => setConfirmReset(false)}>
                  {t("ecosystem.common.cancel")}
                </button>
              </div>
            ) : (
              <button type="button" className="btn" onClick={() => setConfirmReset(true)}>
                {t("ecosystem.layout.restoreDefault")}
              </button>
            )}
          </form>
          {layout.savedLayouts.length > 0 && (
            <ul className="eco-saved-layouts">
              {layout.savedLayouts.map((saved) => {
                const confirming = confirmDeleteId === saved.id;
                return (
                  <li key={saved.id} className="eco-saved-layout-row">
                    <span>{saved.name}</span>
                    <div className="row" style={{ gap: 6 }}>
                      <button
                        type="button"
                        className="btn btn-small"
                        onClick={() => {
                          applyNamedHomeLayout(saved.id);
                          setNotice(t("ecosystem.layout.appliedNotice", { name: saved.name }));
                        }}
                      >
                        {t("ecosystem.common.apply")}
                      </button>
                      {confirming ? (
                        <>
                          <button
                            type="button"
                            className="btn btn-small btn-primary"
                            onClick={() => {
                              deleteNamedHomeLayout(saved.id);
                              setConfirmDeleteId(null);
                            }}
                          >
                            {t("ecosystem.common.confirmDelete")}
                          </button>
                          <button type="button" className="btn btn-small" onClick={() => setConfirmDeleteId(null)}>
                            {t("ecosystem.common.cancel")}
                          </button>
                        </>
                      ) : (
                        <button type="button" className="btn btn-small" onClick={() => setConfirmDeleteId(saved.id)}>
                          {t("ecosystem.common.delete")}
                        </button>
                      )}
                    </div>
                  </li>
                );
              })}
            </ul>
          )}
        </div>
      </div>
    </div>,
    document.body,
  );
}
