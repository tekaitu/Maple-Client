import { useState } from "react";
import { WELCOME_THEMES, getAccentColor, getTheme, setTheme, type ThemeId } from "../core/theme";

/**
 * First launch chooser: Default Maple, Dark, and Colorful. Picking one applies
 * it immediately and remembers it; Settings can also change themes and accents anytime.
 */
export function ThemeChooser({ onChosen }: { onChosen: (id: ThemeId) => void }) {
  const [current, setCurrent] = useState<ThemeId>(() => getTheme());
  const accent = getAccentColor();
  const choose = (id: ThemeId) => {
    setTheme(id);
    setCurrent(id);
    onChosen(id);
  };

  return (
    <div className="modal-backdrop welcome-backdrop">
      <div className="welcome" role="dialog" aria-modal="true" aria-labelledby="welcome-title">
        <header className="welcome-head">
          <p className="eyebrow">Welcome to Maple</p>
          <h1 id="welcome-title">Choose your Maple experience</h1>
          <p className="muted">
            Choose the look you want for your launcher. You can change this and your accent color anytime in Settings —
            every theme shares your accounts, instances, mods, and settings.
          </p>
        </header>

        <div className="welcome-grid" role="radiogroup" aria-label="Launcher theme">
          {WELCOME_THEMES.map((theme) => (
            <button
              key={theme.id}
              type="button"
              role="radio"
              aria-checked={current === theme.id}
              aria-label={`${theme.label} theme`}
              className={`welcome-card welcome-${theme.id} ${current === theme.id ? "is-on" : ""}`}
              onClick={() => choose(theme.id)}
            >
              <span className="welcome-preview" aria-hidden="true" style={{ background: theme.swatch[0] }}>
                <span className="wp-side" style={{ background: theme.swatch[2] }}>
                  <i />
                  <i />
                  <i />
                </span>
                <span className="wp-body">
                  <span className="wp-hero" style={{ background: theme.swatch[1] }} />
                  <span className="wp-card" style={{ background: theme.swatch[2] }}>
                    <i className="wp-badge" style={{ background: accent || theme.accent }} />
                  </span>
                  <span className="wp-form" style={{ background: theme.swatch[1] }} />
                  <span className="wp-line" />
                  <span className="wp-line short" />
                </span>
              </span>
              <span className="welcome-title">
                {theme.label}
                {current === theme.id && <span className="welcome-check">Selected</span>}
              </span>
              <span className="welcome-blurb">{theme.blurb}</span>
            </button>
          ))}
        </div>

        <p className="welcome-foot muted small">Maple keeps every instance, account and setting when you change theme.</p>
      </div>
    </div>
  );
}
