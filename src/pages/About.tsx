import { useState } from "react";
import { api, errorMessage } from "../api/client";
import { BrandIcon } from "../components/BrandIcon";
import { DiagnosticsIcon, DownloadIcon, InfoIcon, ShieldIcon, SparkIcon } from "../components/Icons";
import { CloudMark, Wordmark } from "../components/Logo";
import type { PageId } from "../components/Navigation";
import { Banner, Card } from "../components/ui";
import { MAPLE_ABOUT } from "../core/brand";
import type { AppData } from "../hooks/useAppData";
import { useTranslation } from "../i18n";

const CREDITS: Array<{ name: string; what: string }> = [
  { name: "Maple In-Game Suite", what: "Built-in HUD, friends panel, wardrobe, and client features" },
  { name: "Fabric", what: "The mod loader Maple installs for you" },
  { name: "Modrinth", what: "Where the Mods page finds mods, packs, and shaders" },
  { name: "Eclipse Temurin (Adoptium)", what: "The Java runtime Maple can install" },
  { name: "Tauri, React and Rust", what: "What Maple Client is built with" },
];

/** Update information, credits and support links. */
export function AboutPage({
  data,
  onLicense,
  onNavigate,
}: {
  data: AppData;
  onLicense: () => void;
  onNavigate?: (page: PageId, section?: string) => void;
}) {
  const { t } = useTranslation();
  const [error, setError] = useState<string | null>(null);
  const target = data.app.status === "ready" ? data.app.data.target_minecraft : null;

  const open = (action: () => Promise<void>) => {
    setError(null);
    void action().catch((e: unknown) => setError(errorMessage(e)));
  };

  return (
    <div className="page about-page">
      <header className="page-head">
        <h1>{t("about.title")}</h1>
        <p className="muted">{t("about.subtitle")}</p>
      </header>

      <section className="about-hero" aria-label="Maple Client">
        <span className="about-mark" aria-hidden="true">
          <CloudMark size={64} />
        </span>
        <div>
          <Wordmark height={34} />
          <p className="about-tagline">Your world, your way.</p>
          {target && <p className="muted small mono">{`Minecraft ${target}`}</p>}
        </div>
      </section>

      {error && <Banner tone="bad" title={t("common.unknownError")}>{error}</Banner>}

      <div className="about-grid">
        {onNavigate && (
          <Card title={t("about.supportSectionTitle")} tone="blue" icon={<ShieldIcon />} description={t("about.supportSectionBody")}>
            <button type="button" className="btn btn-primary" onClick={() => onNavigate("settings", "support")}>
              <ShieldIcon />
              {t("common.openSupport")}
            </button>
          </Card>
        )}

        <Card title={t("settings.tabs.updates")} icon={<DownloadIcon />} description={t("settings.tabs.updates")}>
          <p className="muted small">{MAPLE_ABOUT.updateSummary}</p>
          {onNavigate ? (
            <button type="button" className="btn" onClick={() => onNavigate("settings", "updates")}>
              <DownloadIcon />
              {t("settings.tabs.updates")}
            </button>
          ) : (
            <button type="button" className="btn" onClick={() => open(() => api.openCommunity())}>
              <BrandIcon name="discord" />
              {t("settings.general.joinDiscord")}
            </button>
          )}
        </Card>

        <Card title={t("settings.general.communityTitle")} icon={<SparkIcon />} description={t("settings.general.communityDescription")}>
          <div className="link-rows">
            <div>
              <div>
                <strong>Discord</strong>
                <p className="muted small">{t("settings.general.communityDescription")}</p>
              </div>
              <button type="button" className="btn btn-discord" onClick={() => open(() => api.openCommunity())}>
                <BrandIcon name="discord" />
                {t("about.openDiscord")}
              </button>
            </div>
          </div>
        </Card>

        {onNavigate && (
          <Card title={t("diagnostics.title")} icon={<DiagnosticsIcon />} description={t("diagnostics.subtitle")}>
            <p className="muted small">{t("diagnostics.subtitle")}</p>
            <button type="button" className="btn" onClick={() => onNavigate("diagnostics")}>
              <DiagnosticsIcon />
              {t("about.diagnosticsButton")}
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
            {t("about.licenseButton")}
          </button>
        </Card>
      </div>
    </div>
  );
}
