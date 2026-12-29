import { useState } from "react";
import type { UpdateCheck } from "../api/types";
import { versionArt } from "../core/art";
import { Button } from "../components/Button";
import { FrontIcon } from "../components/FrontPrimitives";
import { NewsCard, openNews, useNews } from "../components/home/NewsStrip";
import { FilterChips, PageHeading, StatusPill } from "../components/LauncherDesign";
import { useTranslation } from "../i18n";

/** The website's announcements and the notes of the newest release. */
export function NewsPage({
  check,
  version,
  checking,
  error,
  onCheck,
}: {
  check: UpdateCheck | null;
  version: string;
  checking: boolean;
  error: string | null;
  onCheck: () => void;
}) {
  const { t } = useTranslation();
  const { entries, unavailable, loading } = useNews(check);
  const [filter, setFilter] = useState<"all" | "update" | "announcement">("all");
  const release = entries.find((entry) => entry.kind === "update") ?? null;
  const announcements = entries.filter((entry) => entry.kind === "announcement");
  const checkButton = (
    <Button size="sm" onClick={onCheck} loading={checking} loadingLabel="Checking…">
      Check for updates
    </Button>
  );

  return (
    <div className="page news-page">
      <PageHeading
        eyebrow="MAPLE CLIENT"
        title={t("nav.news")}
        description="Announcements from the Maple team and official release notes."
        actions={
          <>
            {release && announcements.length > 0 && (
              <FilterChips
                label={t("nav.news")}
                value={filter}
                onChange={setFilter}
                options={[
                  { value: "all", label: t("launcher.filterAll") },
                  { value: "update", label: t("launcher.filterUpdates") },
                  { value: "announcement", label: t("launcher.filterAnnouncements") },
                ]}
              />
            )}
            {checkButton}
          </>
        }
      />

      {filter !== "announcement" &&
        (check && release ? (
          <article className="mh-panel mh-release" aria-labelledby="news-release-title">
            <div className="mh-panel__head">
              <h2 id="news-release-title">Maple Client {check.latest}</h2>
              <StatusPill tone={check.available ? "accent" : "good"}>
                {t(check.available ? "launcher.updateAvailable" : "launcher.upToDate")}
              </StatusPill>
              {check.publishedAt && <time dateTime={check.publishedAt}>{new Date(check.publishedAt).toLocaleDateString()}</time>}
            </div>
            <p>
              {check.available
                ? `Version ${check.latest} is available. You are currently running ${check.current}.`
                : `You are up to date on Maple Client ${check.current}.`}
            </p>
            {check.notes ? (
              <pre className="mh-release__notes">{check.notes}</pre>
            ) : (
              <p className="muted">No release notes were published for this version.</p>
            )}
            {check.installMessage && <p className="muted small">{check.installMessage}</p>}
            {release.url && (
              <Button size="sm" variant="primary" onClick={() => openNews(release)}>
                Open official release
              </Button>
            )}
          </article>
        ) : (
          <div className="mh-panel mh-release-note" role="status">
            <FrontIcon name="download" size={18} />
            <p>
              <strong>{checking ? "Checking the official release feed…" : error ?? "Updates have not been checked yet."}</strong>
            </p>
          </div>
        ))}

      {filter !== "update" &&
        (announcements.length > 0 ? (
          <div className="mh-news-list">
            {announcements.map((entry) => (
              <NewsCard key={entry.id} entry={entry} art={versionArt("1.19") ?? versionArt(version)} wide />
            ))}
          </div>
        ) : (
          <p className="mh-empty" role="status">
            {loading ? "…" : unavailable ? t("launcher.newsUnavailable") : t("launcher.newsEmpty")}
          </p>
        ))}
    </div>
  );
}
