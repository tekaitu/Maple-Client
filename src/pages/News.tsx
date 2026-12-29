import { useState } from "react";
import type { UpdateCheck } from "../api/types";
import { api, errorMessage } from "../api/client";
import { Button } from "../components/Button";
import { SectionHeading } from "../components/LauncherDesign";
import { UpdateIcon } from "../components/Icons";
import { useTranslation } from "../i18n";

export function NewsPage({
  check,
  checking,
  error,
  onCheck,
}: {
  check: UpdateCheck | null;
  checking: boolean;
  error: string | null;
  onCheck: () => void;
}) {
  const { t } = useTranslation();
  const [openError, setOpenError] = useState<string | null>(null);
  const [opening, setOpening] = useState(false);

  const openRelease = async () => {
    if (!check?.pageUrl) return;
    setOpening(true);
    setOpenError(null);
    try {
      await api.openUpdatePage(check.pageUrl);
    } catch (reason) {
      setOpenError(errorMessage(reason));
    } finally {
      setOpening(false);
    }
  };

  return (
    <div className="news-page">
      <SectionHeading
        eyebrow="MAPLE CLIENT"
        title={t("home.newsTitle")}
        description="Official Maple Client release notes and update information."
        action={
          <Button variant="secondary" size="sm" onClick={onCheck} disabled={checking} loading={checking}>
            {checking ? "Checking…" : "Check for updates"}
          </Button>
        }
      />

      {error && <p className="news-feedback news-feedback--error" role="alert">{error}</p>}
      {openError && <p className="news-feedback news-feedback--error" role="alert">{openError}</p>}

      {check ? (
        <article className="news-release" aria-labelledby="news-release-title">
          <div className="news-release-mark" aria-hidden="true"><UpdateIcon /></div>
          <div className="news-release-copy">
            <div className="news-release-meta">
              <span className={check.available ? "news-release-badge is-new" : "news-release-badge"}>
                {check.available ? "UPDATE AVAILABLE" : "RELEASE CHANNEL"}
              </span>
              {check.publishedAt && <time dateTime={check.publishedAt}>{new Date(check.publishedAt).toLocaleDateString()}</time>}
            </div>
            <h2 id="news-release-title">Maple Client {check.latest}</h2>
            <p className="news-release-summary">
              {check.available
                ? `Version ${check.latest} is available. You are currently running ${check.current}.`
                : `You are up to date on Maple Client ${check.current}.`}
            </p>
            {check.notes ? (
              <pre className="news-release-notes">{check.notes}</pre>
            ) : (
              <p className="news-release-notes news-release-notes--empty">No release notes were published for this version.</p>
            )}
            {check.installMessage && <p className="news-install-note">{check.installMessage}</p>}
            <div className="news-release-actions">
              <Button variant="primary" size="sm" onClick={() => void openRelease()} disabled={!check.pageUrl || opening} loading={opening}>
                Open official release
              </Button>
              {check.downloadUrl && (
                <a className="news-download-link" href={check.downloadUrl} target="_blank" rel="noreferrer">
                  Release download
                </a>
              )}
            </div>
          </div>
        </article>
      ) : (
        <div className="news-empty" role="status">
          <span className="news-empty-icon" aria-hidden="true"><UpdateIcon /></span>
          <h2>{checking ? "Checking the official release feed…" : "Release information is not loaded"}</h2>
          <p>{error ? "Try checking again when the network is available." : "Maple reads release details from its official update feed."}</p>
          <Button variant="secondary" size="sm" onClick={onCheck} disabled={checking} loading={checking}>
            {checking ? "Checking…" : "Check for updates"}
          </Button>
        </div>
      )}
    </div>
  );
}
