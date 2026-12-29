import { useState } from "react";
import { api } from "../api/client";
import { notify } from "../core/notifications";
import { summarizePlaytime } from "../core/instances";
import type { AppData } from "../hooks/useAppData";
import { useResource } from "../hooks/useResource";
import { formatPlaytimeLocalized, useTranslation } from "../i18n";
import { ClockIcon } from "./Icons";
import { Badge, Card } from "./ui";

/** One session in the list, whether the website or this PC counted it. */
interface Row {
  id: string;
  version: string;
  startedAt: number;
  playedMs: number;
  server: string | null;
}

/** Playtime on this PC and on all PCs, the last sessions, and what is sent to the Maple website. */
export function PlaytimeCard({ data }: { data: AppData }) {
  const { t, lang } = useTranslation();
  const instances = data.instances.status === "ready" ? data.instances.data : [];
  const stats = data.playtime?.status === "ready" ? data.playtime.data : null;
  const here = summarizePlaytime(instances, stats);
  const player = data.account.state.phase === "signedIn" ? data.account.state.profile.id : null;
  // Reloads when a session has ended, together with the totals of this PC.
  const key = `${player ?? "nobody"}:${here.totalMs}`;
  const activity = useResource(() => api.playActivity(), key);
  const account = useResource(() => api.accountPlaytime(), key);
  const [confirming, setConfirming] = useState(false);
  const [busy, setBusy] = useState(false);

  const local = activity.state.status === "ready" ? activity.state.data : null;
  const remote = account.state.status === "ready" ? account.state.data : null;
  const time = (ms: number) => formatPlaytimeLocalized(ms, lang);
  const date = (ms: number) => new Date(ms).toLocaleString(lang, { dateStyle: "medium", timeStyle: "short" });

  const rows = new Map<string, Row>();
  for (const s of remote?.playtime.recentSessions ?? []) {
    rows.set(s.sessionId, {
      id: s.sessionId,
      version: s.minecraftVersion,
      startedAt: Date.parse(s.startedAtIso),
      playedMs: s.seconds * 1000,
      server: s.serverAddress,
    });
  }
  // This PC knows its own sessions best, also before they are sent.
  for (const s of local?.sessions ?? []) {
    rows.set(s.sessionId, {
      id: s.sessionId,
      version: s.minecraftVersion,
      startedAt: s.startedAtMs,
      playedMs: s.playedMs,
      server: s.serverAddress,
    });
  }
  const recent = [...rows.values()].sort((a, b) => b.startedAt - a.startedAt).slice(0, 5);
  const last = recent[0];
  const versions = (remote?.playtime.versions ?? []).slice(0, 4);
  const most = Math.max(1, ...versions.map((v) => v.seconds));

  const share = (on: boolean) =>
    void api
      .setPlaytimeSharing(on)
      .then(activity.set)
      .catch(() => activity.reload());

  const remove = () => {
    setBusy(true);
    void api
      .deleteAccountPlaytime()
      .then(() => notify({ title: t("playtime.deleted"), body: "", tone: "good", category: "system" }))
      .catch(() => notify({ title: t("playtime.deleteFailed"), body: "", tone: "bad", category: "system" }))
      .finally(() => {
        setBusy(false);
        setConfirming(false);
        account.reload();
      });
  };

  return (
    <Card
      title={t("accounts.playtimeCardTitle")}
      icon={<ClockIcon />}
      description={t("playtime.totalAcrossGames")}
      action={remote?.playtime.playingNow && !remote.offline ? <Badge tone="good">{t("playtime.playingNow")}</Badge> : undefined}
    >
      <div className="playtime-summary-grid">
        <div className="playtime-stat-box">
          <small>{t("playtime.syncStatusLocal")}</small>
          <strong className="playtime-time" dir="auto">{time(here.totalMs)}</strong>
          <small>{t("playtime.sessionsLabel", { count: here.totalSessions })}</small>
        </div>
        {remote && (
          <>
            <div className="playtime-stat-box">
              <small>{t("playtime.accountTotal")}</small>
              <strong className="playtime-time" dir="auto">{time(remote.playtime.totalSeconds * 1000)}</strong>
              <small>{t("playtime.sessionsLabel", { count: remote.playtime.sessionCount })}</small>
            </div>
            <div className="playtime-stat-box">
              <small>{t("playtime.last7Days")}</small>
              <strong className="playtime-time" dir="auto">{time(remote.playtime.last7DaysSeconds * 1000)}</strong>
            </div>
          </>
        )}
        {last && (
          <div className="playtime-stat-box">
            <small>{t("playtime.lastSession")}</small>
            <strong className="mono">{last.version}</strong>
            {last.server && <small dir="ltr">{last.server}</small>}
          </div>
        )}
      </div>

      {here.archivedMs > 0 && (
        <p className="muted small playtime-note">{t("playtime.archivedHint", { duration: time(here.archivedMs) })}</p>
      )}
      {(stats?.recoveredCrashMs ?? 0) > 0 && (
        <p className="muted small playtime-note">{t("playtime.crashRecoveredNotice")}</p>
      )}
      {remote?.offline && (
        <p className="muted small playtime-note" role="status">
          {t("playtime.offlineCopy", { time: date(remote.fetchedAtMs) })}
        </p>
      )}
      {account.state.status === "error" && (
        <p className="muted small playtime-note" role="status">{t("playtime.unreachable")}</p>
      )}

      {versions.length > 0 && (
        <>
          <h3 className="playtime-heading">{t("playtime.versionsTitle")}</h3>
          <ul className="playtime-versions">
            {versions.map((v) => (
              <li key={v.minecraftVersion}>
                <span className="mono">{v.minecraftVersion}</span>
                <i aria-hidden="true"><b style={{ width: `${Math.max(2, (v.seconds / most) * 100)}%` }} /></i>
                <span className="playtime-time" dir="auto">{time(v.seconds * 1000)}</span>
              </li>
            ))}
          </ul>
        </>
      )}

      <h3 className="playtime-heading">{t("playtime.recentTitle")}</h3>
      {recent.length === 0 ? (
        <p className="muted small">{t("playtime.nothingYet")}</p>
      ) : (
        <ul className="playtime-sessions">
          {recent.map((s) => (
            <li key={s.id}>
              <strong className="mono">{s.version}</strong>
              <span className="muted small">
                {date(s.startedAt)}
                {s.server && <> {t("playtime.onServer", { server: s.server })}</>}
              </span>
              <span className="playtime-time" dir="auto">{time(s.playedMs)}</span>
            </li>
          ))}
        </ul>
      )}

      <label className="playtime-share">
        <input
          type="checkbox"
          checked={local?.share ?? false}
          disabled={!local}
          onChange={(e) => share(e.target.checked)}
        />
        <span>
          <strong>{t("playtime.shareLabel")}</strong>
          <small className="muted">{t("playtime.shareHint")}</small>
        </span>
      </label>
      {local && local.share && local.waiting > 0 && (
        <p className="muted small playtime-note">{t("playtime.waiting", { count: local.waiting })}</p>
      )}
      {!player && <p className="muted small playtime-note">{t("playtime.signInHint")}</p>}
      {remote && !remote.offline && remote.playtime.sessionCount > 0 &&
        (confirming ? (
          <div className="playtime-confirm" role="group" aria-label={t("playtime.deleteHistory")}>
            <p className="small">{t("playtime.deleteConfirm")}</p>
            <button type="button" className="btn btn-danger btn-small" disabled={busy} onClick={remove}>
              {t("playtime.deleteYes")}
            </button>
            <button type="button" className="btn btn-quiet btn-small" disabled={busy} onClick={() => setConfirming(false)}>
              {t("playtime.deleteNo")}
            </button>
          </div>
        ) : (
          <button type="button" className="btn btn-quiet btn-small" onClick={() => setConfirming(true)}>
            {t("playtime.deleteHistory")}
          </button>
        ))}
    </Card>
  );
}
