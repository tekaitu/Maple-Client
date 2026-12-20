import { useState } from "react";
import { createPortal } from "react-dom";
import {
  HOME_WIDGET_META,
  applyNamedHomeLayout,
  deleteNamedHomeLayout,
  moveHomeWidget,
  resetHomeLayout,
  saveNamedHomeLayout,
  setHomeWidgetSize,
  toggleHomeWidget,
  useHomeLayout,
} from "../core/homeLayout";
import { SEASON_META, useSeasonalExperience, type SeasonalPreference } from "../core/seasonal";
import { CloseIcon } from "./Icons";
import { useTranslation } from "../i18n";

export function HomeLayoutEditor({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { dir } = useTranslation();
  const layout = useHomeLayout();
  const seasonal = useSeasonalExperience();
  const [presetName, setPresetName] = useState("");

  if (!open) return null;

  const handleSavePreset = () => {
    if (!presetName.trim()) return;
    saveNamedHomeLayout(presetName);
    setPresetName("");
  };

  return createPortal(
    <div className="modal-backdrop" dir={dir} onClick={onClose}>
      <div
        className="modal eco-modal"
        role="dialog"
        aria-modal="true"
        aria-label="Customize Home layout"
        onClick={(e) => e.stopPropagation()}
      >
        <header className="game-modal-head">
          <div>
            <h2 className="modal-title">Customize Home</h2>
            <p className="muted small">Reorder, show, hide, or resize widgets. Changes save automatically.</p>
          </div>
          <button type="button" className="icon-btn" aria-label="Close" onClick={onClose}>
            <CloseIcon />
          </button>
        </header>

        <div className="eco-modal-section">
          <h3 className="eco-section-label">Widgets</h3>
          <ul className="eco-layout-list">
            {layout.widgets.map((widget, idx) => {
              const meta = HOME_WIDGET_META[widget.id];
              return (
                <li key={widget.id} className={`eco-layout-row ${widget.visible ? "" : "is-hidden"}`.trim()}>
                  <div className="eco-layout-info">
                    <strong>{meta.label}</strong>
                    <span className="muted small">{meta.description}</span>
                  </div>
                  <div className="eco-layout-controls">
                    <button
                      type="button"
                      className="btn btn-small"
                      disabled={idx === 0}
                      aria-label={`Move ${meta.label} up`}
                      onClick={() => moveHomeWidget(widget.id, "up")}
                    >
                      ↑
                    </button>
                    <button
                      type="button"
                      className="btn btn-small"
                      disabled={idx === layout.widgets.length - 1}
                      aria-label={`Move ${meta.label} down`}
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
                      {widget.size === "wide" ? "Wide" : "Normal"}
                    </button>
                    <button
                      type="button"
                      className={`btn btn-small ${widget.visible ? "btn-primary" : ""}`.trim()}
                      aria-pressed={widget.visible}
                      onClick={() => toggleHomeWidget(widget.id)}
                    >
                      {widget.visible ? "Shown" : "Hidden"}
                    </button>
                  </div>
                </li>
              );
            })}
          </ul>
        </div>

        <div className="eco-modal-section">
          <h3 className="eco-section-label">Seasonal Experience</h3>
          <div className="eco-season-grid" role="radiogroup" aria-label="Seasonal experience">
            {(Object.keys(SEASON_META) as SeasonalPreference[]).map((key) => {
              const info = SEASON_META[key];
              const selected = seasonal.preference === key;
              return (
                <button
                  key={key}
                  type="button"
                  role="radio"
                  aria-checked={selected}
                  className={`eco-season-btn ${selected ? "is-selected" : ""}`.trim()}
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
          <h3 className="eco-section-label">Saved Layouts</h3>
          <div className="row" style={{ gap: 8 }}>
            <input
              type="text"
              className="input"
              placeholder="Layout name (e.g. Compact PvP)"
              value={presetName}
              maxLength={36}
              onChange={(e) => setPresetName(e.target.value)}
            />
            <button type="button" className="btn btn-primary" onClick={handleSavePreset} disabled={!presetName.trim()}>
              Save layout
            </button>
            <button type="button" className="btn" onClick={resetHomeLayout}>
              Restore default
            </button>
          </div>
          {layout.savedLayouts.length > 0 && (
            <ul className="eco-saved-layouts">
              {layout.savedLayouts.map((saved) => (
                <li key={saved.id} className="eco-saved-layout-row">
                  <span>{saved.name}</span>
                  <div className="row" style={{ gap: 6 }}>
                    <button type="button" className="btn btn-small" onClick={() => applyNamedHomeLayout(saved.id)}>
                      Apply
                    </button>
                    <button type="button" className="btn btn-small" onClick={() => deleteNamedHomeLayout(saved.id)}>
                      Delete
                    </button>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </div>
      </div>
    </div>,
    document.body,
  );
}
