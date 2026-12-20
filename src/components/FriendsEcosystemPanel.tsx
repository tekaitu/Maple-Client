import { useEffect, useMemo } from "react";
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

export function FriendsEcosystemPanel({
  friends,
  blocked,
}: {
  friends: SocialFriend[];
  blocked: SocialBlockEntry[];
}) {
  const rawFeed = useFriendActivityFeed();
  const sharedSessions = useSharedSessions();
  const blockedSet = useMemo(() => new Set(blocked.map((b) => b.blockedUuid)), [blocked]);

  useEffect(() => {
    if (friends.length > 0) {
      markMilestoneFlag("firstFriend");
    }
    observeFriendsPresence(friends, blockedSet);
  }, [friends, blockedSet]);

  const feed = useMemo(() => visibleActivityFeed(rawFeed, blockedSet), [rawFeed, blockedSet]);

  return (
    <section className="eco-panel" aria-label="Friends activity and shared sessions">
      <div className="eco-panel-head">
        <div>
          <span className="section-kicker">SOCIAL ACTIVITY</span>
          <h2 className="eco-panel-title">Activity Feed &amp; Shared Sessions</h2>
        </div>
        {feed.length > 0 && (
          <button type="button" className="btn btn-small" onClick={clearActivityFeed}>
            Clear feed
          </button>
        )}
      </div>

      <div className="eco-share-grid">
        <div className="eco-share-box">
          <h3>Live Activity Feed</h3>
          {feed.length === 0 ? (
            <p className="muted small">
              Live status changes and server activity from friends appear here automatically. Hidden players and blocked accounts are excluded.
            </p>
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
          <h3>Shared Gaming Sessions</h3>
          {sharedSessions.length === 0 ? (
            <p className="muted small">
              Sessions played alongside friends on the same server are recorded here automatically.
            </p>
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

      <p className="muted small eco-infra-note">
        Party invites and Maple Voice Rooms require dedicated Website WebSocket / WebRTC signaling infrastructure and are not simulated offline.
      </p>
    </section>
  );
}
