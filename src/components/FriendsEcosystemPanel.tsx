import { useEffect, useMemo, useState } from "react";
import type { SocialBlockEntry, SocialFriend } from "../api/types";
import { markMilestoneFlag } from "../core/insights";
import { formatAgo } from "../core/recent";
import {
  clearActivityFeed,
  observeFriendsPresence,
  useFriendActivityFeed,
  useSharedSessions,
  visibleActivityFeed,
} from "../core/socialActivity";
import { useTranslation } from "../i18n";

export function FriendsEcosystemPanel({
  friends,
  blocked,
}: {
  friends: SocialFriend[];
  blocked: SocialBlockEntry[];
}) {
  const { t } = useTranslation();
  const rawFeed = useFriendActivityFeed();
  const sharedSessions = useSharedSessions();
  const [confirmClear, setConfirmClear] = useState(false);
  const blockedSet = useMemo(() => new Set(blocked.map((b) => b.blockedUuid)), [blocked]);

  useEffect(() => {
    if (friends.length > 0) {
      markMilestoneFlag("firstFriend");
    }
    observeFriendsPresence(friends, blockedSet);
  }, [friends, blockedSet]);

  const feed = useMemo(() => visibleActivityFeed(rawFeed, blockedSet), [rawFeed, blockedSet]);

  return (
    <section className="eco-panel" aria-label={t("ecosystem.friends.title")}>
      <div className="eco-panel-head">
        <div>
          <span className="section-kicker">{t("ecosystem.friends.kicker")}</span>
          <h2 className="eco-panel-title">{t("ecosystem.friends.title")}</h2>
        </div>
        {feed.length > 0 &&
          (confirmClear ? (
            <div className="row" style={{ gap: 6 }}>
              <button
                type="button"
                className="btn btn-small btn-primary"
                onClick={() => {
                  clearActivityFeed();
                  setConfirmClear(false);
                }}
              >
                {t("ecosystem.common.confirm")}
              </button>
              <button type="button" className="btn btn-small" onClick={() => setConfirmClear(false)}>
                {t("ecosystem.common.cancel")}
              </button>
            </div>
          ) : (
            <button type="button" className="btn btn-small" onClick={() => setConfirmClear(true)}>
              {t("ecosystem.friends.clearFeed")}
            </button>
          ))}
      </div>

      <div className="eco-share-grid">
        <div className="eco-share-box">
          <h3>{t("ecosystem.friends.liveFeed")}</h3>
          {feed.length === 0 ? (
            <p className="muted small">{t("ecosystem.friends.feedEmpty")}</p>
          ) : (
            <ul className="eco-issue-list">
              {feed.slice(0, 8).map((ev) => (
                <li key={ev.id} className="eco-issue-row">
                  <div>
                    <strong>{ev.username}</strong>
                    <p className="muted small">{ev.detail}</p>
                  </div>
                  <small className="muted mono">{formatAgo(ev.at)}</small>
                </li>
              ))}
            </ul>
          )}
        </div>

        <div className="eco-share-box">
          <h3>{t("ecosystem.friends.sharedSessions")}</h3>
          {sharedSessions.length === 0 ? (
            <p className="muted small">{t("ecosystem.friends.sharedEmpty")}</p>
          ) : (
            <ul className="eco-issue-list">
              {sharedSessions.slice(0, 6).map((s) => (
                <li key={s.id} className="eco-issue-row">
                  <div>
                    <strong>{s.username}</strong>
                    <p className="muted small">{s.serverOrActivity}</p>
                  </div>
                  <small className="muted mono">{formatAgo(s.lastSeenAt)}</small>
                </li>
              ))}
            </ul>
          )}
        </div>
      </div>

      <p className="muted small eco-infra-note">{t("ecosystem.friends.infraNote")}</p>
    </section>
  );
}
