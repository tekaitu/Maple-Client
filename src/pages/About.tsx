import { useState } from "react";
import { api, errorMessage } from "../api/client";
import { BrandIcon } from "../components/BrandIcon";
import { Icon } from "../components/Icon";
import { Wordmark } from "../components/Logo";
import type { PageId } from "../components/Navigation";
import { Banner, Card, PageHeader } from "../components/ui";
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
      <PageHeader title={t("about.title")}>{t("about.subtitle")}</PageHeader>

      <section className="about-hero" aria-label="Maple Client">
        <div>
          <Wordmark height={34} />
          <p className="about-tagline">Your world, your way.</p>
          {target && <p className="muted small mono">{`Minecraft ${target}`}</p>}
        </div>
      </section>

      {error && <Banner tone="bad" title={t("about.linkFailed")}>{error}</Banner>}

      <div className="about-grid">
        {onNavigate && (
          <Card title={t("about.supportSectionTitle")} icon={<Icon name="shield" />}>
            <p className="muted small">{t("about.supportSectionBody")}</p>
            <button type="button" className="btn" onClick={() => onNavigate("settings", "support")}>
              <Icon name="shield" />
              {t("common.openSupport")}
            </button>
          </Card>
        )}

        <Card title={t("settings.tabs.updates")} icon={<Icon name="download" />}>
          <p className="muted small">{MAPLE_ABOUT.updateSummary}</p>
          {onNavigate ? (
            <button type="button" className="btn" onClick={() => onNavigate("settings", "updates")}>
              <Icon name="download" />
              {t("settings.tabs.updates")}
            </button>
          ) : (
            <button type="button" className="btn" onClick={() => open(() => api.openCommunity())}>
              <BrandIcon name="discord" />
              {t("settings.general.joinDiscord")}
            </button>
          )}
        </Card>

        <Card title={t("settings.general.communityTitle")} icon={<Icon name="sparkles" />}>
          <p className="muted small">{t("settings.general.communityDescription")}</p>
          <button type="button" className="btn" onClick={() => open(() => api.openCommunity())}>
            <BrandIcon name="discord" />
            {t("about.openDiscord")}
          </button>
        </Card>

        {onNavigate && (
          <Card title={t("diagnostics.title")} icon={<Icon name="signal" />}>
            <p className="muted small">{t("diagnostics.subtitle")}</p>
            <button type="button" className="btn" onClick={() => onNavigate("diagnostics")}>
              <Icon name="signal" />
              {t("about.diagnosticsButton")}
            </button>
          </Card>
        )}

        <Card title="Credits" icon={<Icon name="info" />} description="Projects Maple Client relies on.">
          <ul className="credit-list">
            {CREDITS.map((c) => (
              <li key={c.name}>
                <strong>{c.name}</strong>
                <span className="muted small">{c.what}</span>
              </li>
            ))}
          </ul>
          <p className="about-notice">Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.</p>
          <button type="button" className="btn" onClick={onLicense}>
            {t("about.licenseButton")}
          </button>
        </Card>
      </div>
    </div>
  );
}
