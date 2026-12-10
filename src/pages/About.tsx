import { useState } from "react";
import { api, errorMessage } from "../api/client";
import { BrandIcon } from "../components/BrandIcon";
import { DiagnosticsIcon, DownloadIcon, InfoIcon, SparkIcon } from "../components/Icons";
import { CloudMark, Wordmark } from "../components/Logo";
import type { PageId } from "../components/Navigation";
import { Banner, Card } from "../components/ui";
import { MAPLE_ABOUT } from "../core/brand";
import type { AppData } from "../hooks/useAppData";

const CREDITS: Array<{ name: string; what: string }> = [
  { name: "Maple Core (Built-In)", what: "Mandatory in-game UI, HUD, and account integration component" },
  { name: "Fabric", what: "The mod loader Maple installs for you" },
  { name: "Modrinth", what: "Where the Mods page finds mods, packs, and shaders" },
  { name: "Eclipse Temurin (Adoptium)", what: "The Java runtime Maple can install" },
  { name: "Tauri, React and Rust", what: "What Maple Client is built with" },
];

/** Update information, credits and links. */
export function AboutPage({
  data,
  onLicense,
  onNavigate,
}: {
  data: AppData;
  onLicense: () => void;
  onNavigate?: (page: PageId) => void;
}) {
  const [error, setError] = useState<string | null>(null);
  const target = data.app.status === "ready" ? data.app.data.target_minecraft : null;

  const open = (action: () => Promise<void>) => {
    setError(null);
    void action().catch((e: unknown) => setError(errorMessage(e)));
  };

  return (
    <div className="page about-page">
      <header className="page-head">
        <h1>About</h1>
      </header>

      <section className="about-hero" aria-label="Maple Client">
        <span className="about-mark" aria-hidden="true">
          <CloudMark size={64} />
        </span>
        <div>
          <Wordmark height={34} />
          <p className="about-tagline">Your world, your way.</p>
          {target && <p className="muted small mono">{`Built for Minecraft ${target}`}</p>}
        </div>
      </section>

      {error && <Banner tone="bad" title="The link could not be opened">{error}</Banner>}

      <div className="about-grid">
        <Card title="Updates" icon={<DownloadIcon />} description="How you get a newer version.">
          <p className="muted small">{MAPLE_ABOUT.updateSummary}</p>
          <button type="button" className="btn" onClick={() => open(() => api.openCommunity())}>
            <BrandIcon name="discord" />
            Ask in Discord
          </button>
        </Card>

        <Card title="Community" icon={<SparkIcon />} description="Where to find other players.">
          <div className="link-rows">
            <div>
              <div>
                <strong>Discord</strong>
                <p className="muted small">Questions, bug reports and ideas.</p>
              </div>
              <button type="button" className="btn btn-discord" onClick={() => open(() => api.openCommunity())}>
                <BrandIcon name="discord" />
                Open Discord
              </button>
            </div>
          </div>
        </Card>

        {onNavigate && (
          <Card title="Tools" icon={<DiagnosticsIcon />} description="Inspect hardware, Java runtimes, and shareable diagnostics reports.">
            <p className="muted small">Open the live diagnostics view to verify Java compatibility or export a report.</p>
            <button type="button" className="btn" onClick={() => onNavigate("diagnostics")}>
              <DiagnosticsIcon />
              Open Diagnostics
            </button>
          </Card>
        )}

        <Card title="Credits" icon={<InfoIcon />} description="Projects Maple Client relies on.">
          <ul className="credit-list">
            {CREDITS.map((c) => (
              <li key={c.name}>
                <strong>{c.name}</strong>
                <span className="muted small">{c.what}</span>
              </li>
            ))}
          </ul>
          <p className="about-notice">
            NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
          </p>
          <button type="button" className="btn" onClick={onLicense}>
            Read the license
          </button>
        </Card>
      </div>
    </div>
  );
}
