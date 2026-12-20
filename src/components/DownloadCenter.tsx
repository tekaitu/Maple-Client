import { createPortal } from "react-dom";
import { clearDownloadHistory, useDownloadHistory } from "../core/downloads";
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
  const { dir } = useTranslation();
  const history = useDownloadHistory();

  if (!open) return null;

  const gameProg = data.game.installer.phase === "running" ? data.game.installer.progress : null;
  const gameRunning = data.game.installer.phase === "running";
  const gameProgress = gameRunning
    ? gameInstallView(gameProg, Date.now(), Date.now())
    : null;
  const javaRunning = data.installer.state.phase === "running";
  const javaProgress = data.installer.state.phase === "running" ? data.installer.state.progress : null;
  const javaPct =
    javaProgress && javaProgress.total
      ? Math.min(100, Math.round((javaProgress.downloaded / javaProgress.total) * 100))
      : null;

  const activeCount = (gameRunning ? 1 : 0) + (javaRunning ? 1 : 0);

  return createPortal(
    <div className="modal-backdrop" dir={dir} onClick={onClose}>
      <div
        className="modal eco-modal"
        role="dialog"
        aria-modal="true"
        aria-label="Download Center"
        onClick={(e) => e.stopPropagation()}
      >
        <header className="game-modal-head">
          <div>
            <h2 className="modal-title">Download Center</h2>
            <p className="muted small">
              {activeCount > 0
                ? `${activeCount} active task${activeCount === 1 ? "" : "s"} running now.`
                : "No downloads running right now."}
            </p>
          </div>
          <button type="button" className="icon-btn" aria-label="Close" onClick={onClose}>
            <CloseIcon />
          </button>
        </header>

        <div className="eco-modal-section">
          <h3 className="eco-section-label">Active Queue</h3>
          {activeCount === 0 ? (
            <div className="eco-empty">
              <DownloadIcon />
              <span>Active Minecraft, Java, mod, and modpack downloads appear here with live progress.</span>
            </div>
          ) : (
            <div className="eco-dl-list">
              {gameRunning && gameProgress && (
                <div className="eco-dl-card">
                  <div className="eco-dl-head">
                    <strong>{gameProgress.stageLabel}</strong>
                    <span className="mono">{gameProgress.percent !== null ? `${gameProgress.percent}%` : "Working…"}</span>
                  </div>
                  <div className="progress">
                    <span style={{ width: `${gameProgress.percent ?? 35}%` }} />
                  </div>
                  <small className="muted">
                    {gameProg && gameProg.total > 0
                      ? `${gameProg.done} of ${gameProg.total} files`
                      : "Preparing verified files…"}
                  </small>
                </div>
              )}
              {javaRunning && javaProgress && (
                <div className="eco-dl-card">
                  <div className="eco-dl-head">
                    <strong>Installing Java runtime</strong>
                    <span className="mono">{javaPct !== null ? `${javaPct}%` : "Working…"}</span>
                  </div>
                  <div className="progress">
                    <span style={{ width: `${javaPct ?? 35}%` }} />
                  </div>
                  <small className="muted">{javaProgress.message}</small>
                </div>
              )}
            </div>
          )}
        </div>

        <div className="eco-modal-section">
          <div className="row" style={{ justifyContent: "space-between", alignItems: "center" }}>
            <h3 className="eco-section-label" style={{ margin: 0 }}>Recent History</h3>
            {history.length > 0 && (
              <button type="button" className="link-inline" onClick={clearDownloadHistory}>
                Clear history
              </button>
            )}
          </div>
          {history.length === 0 ? (
            <p className="muted small">Completed and failed downloads will be recorded here automatically.</p>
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
                    <span className="eco-status-tag">{item.status}</span>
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
