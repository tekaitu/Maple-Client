import { useEffect, useState } from "react";
import { createPortal } from "react-dom";
import { clearDownloadHistory, useDownloadHistory, type DownloadJobStatus } from "../core/downloads";
import { gameInstallView } from "../core/installProgress";
import { formatAgo } from "../core/recent";
import type { AppData } from "../hooks/useAppData";
import { CloseIcon, DownloadIcon } from "./Icons";
import { useTranslation } from "../i18n";

export function DownloadCenter({
  open,
  onClose,
  data,
}: {
  open: boolean;
  onClose: () => void;
  data: AppData;
}) {
  const { t, dir } = useTranslation();
  const history = useDownloadHistory();
  const [confirmClear, setConfirmClear] = useState(false);
  const [startedAt, setStartedAt] = useState(0);
  const [now, setNow] = useState(() => Date.now());

  const gameRunning = data.game.installer.phase === "running";
  const javaRunning = data.installer.state.phase === "running";
  const activeCount = (gameRunning ? 1 : 0) + (javaRunning ? 1 : 0);

  useEffect(() => {
    if (!open) return;
    setConfirmClear(false);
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

  useEffect(() => {
    if (gameRunning) {
      setStartedAt((prev) => (prev === 0 ? Date.now() : prev));
    } else {
      setStartedAt(0);
    }
  }, [gameRunning]);

  useEffect(() => {
    if (!open || activeCount === 0) return;
    const id = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(id);
  }, [open, activeCount]);

  if (!open) return null;

  const gameProg = data.game.installer.phase === "running" ? data.game.installer.progress : null;
  const gameProgress = gameRunning ? gameInstallView(gameProg, startedAt || now, now) : null;
  const javaProgress = data.installer.state.phase === "running" ? data.installer.state.progress : null;
  const javaPct =
    javaProgress && javaProgress.total
      ? Math.min(100, Math.round((javaProgress.downloaded / javaProgress.total) * 100))
      : null;

  const statusLabel = (status: DownloadJobStatus): string => {
    switch (status) {
      case "queued":
        return t("ecosystem.downloads.statusQueued");
      case "running":
        return t("ecosystem.downloads.statusRunning");
      case "done":
        return t("ecosystem.downloads.statusDone");
      case "failed":
        return t("ecosystem.downloads.statusFailed");
      case "cancelled":
        return t("ecosystem.downloads.statusCancelled");
    }
  };

  return createPortal(
    <div className="modal-backdrop" dir={dir} onClick={onClose}>
      <div
        className="modal eco-modal"
        role="dialog"
        aria-modal="true"
        aria-label={t("ecosystem.downloads.title")}
        onClick={(e) => e.stopPropagation()}
      >
        <header className="game-modal-head">
          <div>
            <h2 className="modal-title">{t("ecosystem.downloads.title")}</h2>
            <p className="muted small">
              {activeCount === 1
                ? t("ecosystem.downloads.activeCountOne")
                : activeCount > 1
                  ? t("ecosystem.downloads.activeCountMany", { count: activeCount })
                  : t("ecosystem.downloads.idleSubtitle")}
            </p>
          </div>
          <button type="button" className="icon-btn" aria-label={t("ecosystem.common.close")} onClick={onClose}>
            <CloseIcon />
          </button>
        </header>

        <div className="eco-modal-section">
          <h3 className="eco-section-label">{t("ecosystem.downloads.activeQueue")}</h3>
          {activeCount === 0 ? (
            <div className="eco-empty">
              <DownloadIcon />
              <span>{t("ecosystem.downloads.emptyQueue")}</span>
            </div>
          ) : (
            <div className="eco-dl-list">
              {gameRunning && gameProgress && (
                <div className="eco-dl-card">
                  <div className="eco-dl-head">
                    <strong>{gameProgress.stageLabel}</strong>
                    <span className="mono">
                      {gameProgress.percent !== null ? `${gameProgress.percent}%` : t("ecosystem.downloads.working")}
                    </span>
                  </div>
                  <div className="progress">
                    <span style={{ width: `${gameProgress.percent ?? 35}%` }} />
                  </div>
                  <small className="muted">
                    {gameProg && gameProg.total > 0
                      ? t("ecosystem.downloads.filesProgress", { done: gameProg.done, total: gameProg.total })
                      : t("ecosystem.downloads.preparingFiles")}
                  </small>
                </div>
              )}
              {javaRunning && javaProgress && (
                <div className="eco-dl-card">
                  <div className="eco-dl-head">
                    <strong>{t("ecosystem.downloads.installingJava")}</strong>
                    <span className="mono">{javaPct !== null ? `${javaPct}%` : t("ecosystem.downloads.working")}</span>
                  </div>
                  <div className="progress">
                    <span style={{ width: `${javaPct ?? 35}%` }} />
                  </div>
                  <small className="muted">{javaProgress.message}</small>
                </div>
              )}
            </div>
          )}
          <p className="muted small eco-hint-line">{t("ecosystem.downloads.pauseNote")}</p>
        </div>

        <div className="eco-modal-section">
          <div className="row" style={{ justifyContent: "space-between", alignItems: "center", gap: 8 }}>
            <h3 className="eco-section-label" style={{ margin: 0 }}>{t("ecosystem.downloads.recentHistory")}</h3>
            {history.length > 0 &&
              (confirmClear ? (
                <div className="row" style={{ gap: 6 }}>
                  <button
                    type="button"
                    className="btn btn-small btn-primary"
                    onClick={() => {
                      clearDownloadHistory();
                      setConfirmClear(false);
                    }}
                  >
                    {t("ecosystem.downloads.clearHistoryConfirm")}
                  </button>
                  <button type="button" className="btn btn-small" onClick={() => setConfirmClear(false)}>
                    {t("ecosystem.common.cancel")}
                  </button>
                </div>
              ) : (
                <button type="button" className="link-inline" onClick={() => setConfirmClear(true)}>
                  {t("ecosystem.downloads.clearHistory")}
                </button>
              ))}
          </div>
          {history.length === 0 ? (
            <p className="muted small">{t("ecosystem.downloads.emptyHistory")}</p>
          ) : (
            <ul className="eco-dl-history">
              {history.map((item) => (
                <li key={item.id} className={`eco-dl-history-row is-${item.status}`}>
                  <div>
                    <strong>{item.title}</strong>
                    <span className="muted small">
                      {item.detail}
                      {item.error ? ` · ${item.error}` : ""}
                    </span>
                  </div>
                  <div className="eco-dl-meta">
                    <span className={`eco-status-tag is-${item.status}`}>{statusLabel(item.status)}</span>
                    <small className="muted">{formatAgo(item.finishedAt ?? item.startedAt)}</small>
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
