import { useEffect, useState } from "react";
import {
  ACCENT_PRESETS,
  DEFAULT_ACCENT,
  getAccentColor,
  normalizeHexColor,
  resetAccentColor,
  setAccentColor,
  subscribeTheme,
} from "../core/theme";

export function AccentPicker({ compact = false }: { compact?: boolean }) {
  const [accent, setAccent] = useState<string>(() => getAccentColor());
  const [hexInput, setHexInput] = useState<string>(() => getAccentColor().toUpperCase());

  useEffect(() => {
    return subscribeTheme(() => {
      const next = getAccentColor();
      setAccent(next);
      setHexInput(next.toUpperCase());
    });
  }, []);

  const pick = (hex: string) => {
    if (setAccentColor(hex)) {
      const norm = normalizeHexColor(hex) ?? DEFAULT_ACCENT;
      setAccent(norm);
      setHexInput(norm.toUpperCase());
    }
  };

  const applyManualHex = (value: string) => {
    setHexInput(value);
    const norm = normalizeHexColor(value);
    if (norm) {
      setAccentColor(norm);
      setAccent(norm);
    }
  };

  return (
    <div className={`accent-picker${compact ? " is-compact" : ""}`}>
      <div className="accent-picker-head">
        <span id="accent-color-label" className="field-label">
          Accent color
        </span>
        <span className="muted small mono">{accent.toUpperCase()}</span>
      </div>

      <div className="accent-swatches" role="radiogroup" aria-labelledby="accent-color-label">
        {ACCENT_PRESETS.map((preset) => {
          const active = accent.toLowerCase() === preset.hex.toLowerCase();
          return (
            <button
              key={preset.id}
              type="button"
              role="radio"
              aria-checked={active}
              aria-label={`${preset.label} accent (${preset.hex})`}
              title={preset.label}
              className={`accent-swatch${active ? " is-on" : ""}`}
              style={{ background: preset.hex }}
              onClick={() => pick(preset.hex)}
            />
          );
        })}

        <label className="accent-custom-wheel" title="Custom accent color">
          <input
            type="color"
            aria-label="Custom accent color picker"
            value={accent}
            onChange={(e) => pick(e.target.value)}
          />
          <span>Custom</span>
        </label>

        <input
          type="text"
          className="accent-hex-input mono"
          aria-label="Accent hex code"
          placeholder="#E25303"
          maxLength={7}
          value={hexInput}
          onChange={(e) => applyManualHex(e.target.value)}
        />

        {accent.toLowerCase() !== DEFAULT_ACCENT && (
          <button
            type="button"
            className="btn btn-sm ghost"
            onClick={() => resetAccentColor()}
          >
            Reset
          </button>
        )}
      </div>
    </div>
  );
}
