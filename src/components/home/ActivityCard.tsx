import { useMemo } from "react";
import type { InstanceView } from "../../api/types";
import { buildGamingInsights, evaluateMilestones, playStreak, useGamingSessions } from "../../core/insights";
import { summarizePlaytime } from "../../core/instances";
import { useInstanceSnapshots } from "../../core/snapshots";
import { useSharedSessions } from "../../core/socialActivity";
import type { AppData } from "../../hooks/useAppData";
import { formatPlaytimeLocalized, useTranslation } from "../../i18n";

/** Play time, the current streak and milestones, all counted from this launcher's own records. */
export function ActivityCard({ data, instances, friendCount }: { data: AppData; instances: InstanceView[]; friendCount: number }) {
  const { t, lang } = useTranslation();
  const sessions = useGamingSessions();
  const snapshots = useInstanceSnapshots();
  const shared = useSharedSessions();
  const playtime = useMemo(
    () => summarizePlaytime(instances, data.playtime?.status === "ready" ? data.playtime.data : null),
    [instances, data.playtime],
  );
  const insights = useMemo(() => buildGamingInsights(instances, sessions), [instances, sessions]);
  const streak = useMemo(() => playStreak(sessions), [sessions]);
  // The session history can reach further back than the counters, so the total never goes down
  // when an instance gets its first playtime.
  const totalMs = Math.max(playtime.totalMs, insights.totalMs, insights.recordedMs);
  const milestones = evaluateMilestones({
    instances,
    totalPlayMs: totalMs,
    friendCount,
    ownedCosmeticCount: data.maple?.snapshot?.cosmetics?.length ?? 0,
    snapshotCount: snapshots.length,
    sharedSessionCount: shared.length,
  });
  const earned = milestones.filter((m) => m.earned).length;
  const next = milestones.find((m) => !m.earned);

  return (
    <section className="mh-panel mh-activity" aria-label={t("launcher.activity")}>
      <div className="mh-panel__head">
        <h2>{t("launcher.activity")}</h2>
      </div>
      <p className="mh-activity__total">
        <strong>{formatPlaytimeLocalized(totalMs, lang)}</strong>
        <span>{t("playtime.totalLabel")}</span>
      </p>
      <p className="mh-activity__streak">
        {streak.days === 0
          ? t("launcher.streakNone")
          : streak.days === 1
            ? t("launcher.streakOne")
            : t("launcher.streakMany", { count: streak.days })}
      </p>
      <span className="mh-activity__week" role="img" aria-label={`${t("launcher.thisWeek")}: ${streak.week.filter(Boolean).length} / 7`}>
        {streak.week.map((played, day) => (
          <i key={day} className={played ? "is-played" : ""} />
        ))}
      </span>
      <div className="mh-activity__goals">
        <span>{t("launcher.milestones")}</span>
        <strong>{earned} / {milestones.length}</strong>
        {next && <small title={next.description}>{next.title}: {next.progressLabel}</small>}
      </div>
    </section>
  );
}
