import { useMemo, useState } from "react";
import type { SocialBlockEntry, SocialFriend } from "../../api/types";
import { formatAgo } from "../../core/recent";
import { normalizePresenceBucket, sortFriends } from "../../core/social";
import { clearActivityFeed, useFriendActivityFeed, useSharedSessions, visibleActivityFeed } from "../../core/socialActivity";
import { useTranslation } from "../../i18n";
import { Button } from "../Button";
import { Icon } from "../Icon";
import { SkinHead } from "../SkinHead";
import { FriendCard, FriendsEmpty, serverOf } from "./FriendParts";

/** What Friends shows while no chat is open: who is here now, and what happened lately. */
export function FriendsOverview({ friends, blocked, joining, onJoin, onMessage, onProfile, onFind }: {
  friends: readonly SocialFriend[];
  blocked: readonly SocialBlockEntry[];
  joining: string | null;
  onJoin: ((server: string) => void) | null;
  onMessage: (friend: SocialFriend) => void;
  onProfile: (friend: SocialFriend) => void;
  onFind: () => void;
}) {
  const { t } = useTranslation();
  const [clearing, setClearing] = useState(false);
  const blockedIds = useMemo(() => new Set(blocked.map((entry) => entry.blockedUuid)), [blocked]);
  const rawFeed = useFriendActivityFeed();
  const feed = useMemo(() => visibleActivityFeed(rawFeed, blockedIds).slice(0, 6), [rawFeed, blockedIds]);
  const together = useSharedSessions().filter((session) => !blockedIds.has(session.peerUuid)).slice(0, 4);
  const online = useMemo(() => {
    const here = sortFriends(friends).filter((friend) => normalizePresenceBucket(friend.presence) !== "offline");
    // Whoever can be joined comes first.
    return [...here.filter((friend) => serverOf(friend.presence)), ...here.filter((friend) => !serverOf(friend.presence))];
  }, [friends]);

  if (friends.length === 0) {
    return (
      <div className="fr-chat-empty">
        <FriendsEmpty
          icon={<Icon name="multiplayer" />}
          title={t("friends.noFriendsTitle")}
          body={t("friends.noFriendsBody")}
          action={
            <Button variant="primary" onClick={onFind}>
              {t("friends.findPlayersCta")}
            </Button>
          }
        />
      </div>
    );
  }

  return (
    <div className="fr-overview">
      <section aria-labelledby="fr-now">
        <h2 id="fr-now">{online.length > 0 ? t("friends.playingNow") : t("friends.nobodyOnline")}</h2>
        {online.length > 0 ? (
          <div className="fr-cards">
            {online.map((friend) => (
              <FriendCard
                key={friend.friendshipId}
                friend={friend}
                joining={joining !== null && joining === serverOf(friend.presence)}
                onJoin={onJoin}
                onMessage={() => onMessage(friend)}
                onProfile={() => onProfile(friend)}
              />
            ))}
          </div>
        ) : (
          <p className="muted">{t("friends.nobodyOnlineBody")}</p>
        )}
      </section>

      {feed.length > 0 && (
        <section aria-labelledby="fr-lately">
          <header className="fr-overview-head">
            <h2 id="fr-lately">{t("friends.activity")}</h2>
            {clearing ? (
              <span className="fr-overview-sure">
                <Button size="sm" variant="ghost" onClick={() => setClearing(false)}>
                  {t("common.cancel")}
                </Button>
                <Button
                  size="sm"
                  onClick={() => {
                    clearActivityFeed();
                    setClearing(false);
                  }}
                >
                  {t("ecosystem.friends.clearFeed")}
                </Button>
              </span>
            ) : (
              <Button size="sm" variant="ghost" onClick={() => setClearing(true)}>
                {t("friends.clearActivity")}
              </Button>
            )}
          </header>
          <ul className="fr-events">
            {feed.map((event) => (
              <li key={event.id}>
                <SkinHead uuid={event.peerUuid} name={event.username} size={24} />
                <strong>{event.username}</strong>
                <span>{event.detail}</span>
                <time>{formatAgo(event.at)}</time>
              </li>
            ))}
          </ul>
        </section>
      )}

      {together.length > 0 && (
        <section aria-labelledby="fr-together">
          <h2 id="fr-together">{t("friends.playedTogether")}</h2>
          <ul className="fr-events">
            {together.map((session) => (
              <li key={session.id}>
                <SkinHead uuid={session.peerUuid} name={session.username} size={24} />
                <strong>{session.username}</strong>
                <span>{session.serverOrActivity}</span>
                <time>{formatAgo(session.lastSeenAt)}</time>
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
}
