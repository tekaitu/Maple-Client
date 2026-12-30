import { useEffect, useState, type RefObject } from "react";
import { createPortal } from "react-dom";
import { clearDownloadHistory, useDownloadHistory, type DownloadJobStatus } from "../core/downloads";
import { gameInstallView } from "../core/installProgress";
import { formatAgo } from "../core/recent";
import type { AppData } from "../hooks/useAppData";
import { useAnchoredPanel } from "../hooks/useAnchoredPanel";
import { Button } from "./Button";
import { Icon } from "./Icon";
import { useTranslation } from "../i18n";

export function DownloadCenter({
  open,
  onClose,
  data,
  anchorRef,
}: {
  open: boolean;
  onClose: () => void;
  data: AppData;
  anchorRef: RefObject<HTMLElement>;
}) {
  const { t, dir } = useTranslation();
  const history = useDownloadHistory();
  const [confirmClear, setConfirmClear] = useState(false);
  const [startedAt, setStartedAt] = useState(0);
  const [now, setNow] = useState(() => Date.now());

  const gameRunning = data.game.installer.phase === "running";
  const javaRunning = data.installer.state.phase === "running";
  const activeCount = (gameRunning ? 1 : 0) + (javaRunning ? 1 : 0);

  const { panel, style } = useAnchoredPanel("downloads", open, anchorRef, onClose);
  useEffect(() => {
    if (open) setConfirmClear(false);
  }, [open]);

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
    <div ref={panel} className="notices downloads anchored-panel glass" dir={dir} role="dialog" aria-label={t("ecosystem.downloads.title")} tabIndex={-1} style={style}>
      <header>
        <h2>{t("ecosystem.downloads.title")}</h2>
        {history.length > 0 &&
          (confirmClear ? (
            <span>
              <Button size="sm" variant="ghost" onClick={() => setConfirmClear(false)}>{t("ecosystem.common.cancel")}</Button>
              <Button
                size="sm"
                variant="danger"
                onClick={() => {
                  clearDownloadHistory();
                  setConfirmClear(false);
                }}
              >
                {t("ecosystem.downloads.clearHistoryConfirm")}
              </Button>
            </span>
          ) : (
            <Button size="sm" variant="ghost" onClick={() => setConfirmClear(true)}>{t("ecosystem.downloads.clearHistory")}</Button>
          ))}
      </header>

      {gameProgress && (
        <Running
          title={gameProgress.stageLabel}
          percent={gameProgress.percent}
          detail={
            gameProg && gameProg.total > 0
              ? t("ecosystem.downloads.filesProgress", { done: gameProg.done, total: gameProg.total })
              : t("ecosystem.downloads.preparingFiles")
          }
        />
      )}
      {javaProgress && <Running title={t("ecosystem.downloads.installingJava")} percent={javaPct} detail={javaProgress.message} />}

      {activeCount === 0 && history.length === 0 ? (
        <div className="notices-empty">
          <Icon name="download" size={24} />
          <p>{t("ecosystem.downloads.idleSubtitle")}</p>
        </div>
      ) : (
        <ul className="dl-past">
          {history.map((item) => (
            <li key={item.id}>
              <span className="dl-name">
                <strong>{item.title}</strong>
                <small>{item.error ?? item.detail}</small>
              </span>
              <span className={`dl-state is-${item.status}`}>
                {statusLabel(item.status)}
                <small>{formatAgo(item.finishedAt ?? item.startedAt)}</small>
              </span>
            </li>
          ))}
        </ul>
      )}
    </div>,
    document.body,
  );
}

function Running({ title, percent, detail }: { title: string; percent: number | null; detail: string }) {
  return (
    <div className="dl-now">
      <div>
        <strong>{title}</strong>
        {percent !== null && <span>{percent}%</span>}
      </div>
      <div className={`dl-bar ${percent === null ? "is-open" : ""}`.trim()} role="progressbar" aria-label={title} aria-valuemin={0} aria-valuemax={100} aria-valuenow={percent ?? undefined}>
        <span style={{ width: `${percent ?? 30}%` }} />
      </div>
      <small>{detail}</small>
    </div>
  );
}
