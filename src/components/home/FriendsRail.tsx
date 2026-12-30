import { Icon } from "../Icon";
import { useState } from "react";
import type { SocialFriend } from "../../api/types";
import type { AppData } from "../../hooks/useAppData";
import { useServerJoin } from "../../hooks/useServerJoin";
import { useTranslation } from "../../i18n";
import { Button } from "../Button";
import { SkinHead } from "../SkinHead";
import { serverOf, whereText } from "../friends/FriendParts";
import { HomePanel } from "./HomePanel";

const isOnline = (friend: SocialFriend) =>
  !friend.presence.hidden && friend.presence.status.toLowerCase() !== "offline";

function FriendRow({ friend, onOpen, onJoin, joining }: {
  friend: SocialFriend;
  onOpen: () => void;
  onJoin?: () => void;
  joining?: boolean;
}) {
  const { t } = useTranslation();
  const online = isOnline(friend);
  const activity = whereText(friend.presence, t);
  return (
    <li className={`mh-friend ${online ? "is-online" : ""}`.trim()}>
      <button type="button" className="mh-friend__main" onClick={onOpen}>
        <span className="mh-friend__face">
          <SkinHead uuid={friend.player.minecraftUuid} name={friend.player.username} skinUrl={friend.player.skinUrl ?? undefined} size={32} />
          <i aria-hidden="true" />
        </span>
        <span className="mh-friend__copy">
          <strong>{friend.player.username}</strong>
          <small>{activity}</small>
        </span>
      </button>
      {onJoin && (
        <Button size="sm" variant="primary" loading={joining} aria-label={`${t("launcher.join")} ${friend.player.username}`} onClick={onJoin}>
          {t("launcher.join")}
        </Button>
      )}
    </li>
  );
}

/** Friends on Home: who is online, where, and a way to join them. */
export function FriendsRail({
  data,
  friends,
  loading,
  eligible,
  pendingCount,
  onOpenFriends,
  onAddFriend,
  onOpenAccount,
}: {
  data: AppData;
  friends: SocialFriend[];
  loading: boolean;
  eligible: boolean;
  pendingCount: number;
  onOpenFriends: () => void;
  onAddFriend: () => void;
  onOpenAccount: () => void;
}) {
  const { t } = useTranslation();
  const { join, joining } = useServerJoin(data, onOpenAccount);
  const [notice, setNotice] = useState<string | null>(null);
  const [showOffline, setShowOffline] = useState(false);
  const online = friends.filter(isOnline);
  const offline = friends.filter((friend) => !isOnline(friend));

  return (
    <HomePanel
      title={t("friends.pageTitle")}
      className="mh-friends"
      actions={
        eligible && (
          <>
            {pendingCount > 0 && (
              <button type="button" className="mh-badge is-new" onClick={onOpenFriends} aria-label={`${pendingCount} pending friend requests`}>
                {pendingCount}
              </button>
            )}
            <Button size="sm" iconOnly aria-label={t("launcher.addFriend")} title={t("launcher.addFriend")} onClick={onAddFriend}>
              <Icon name="add_friend" size={16} />
            </Button>
          </>
        )
      }
    >

      {!eligible ? (
        <div className="mh-friends__empty">
          <Icon name="multiplayer" size={24} />
          <strong>Sign in to open Friends</strong>
          <span>Your Minecraft account powers Maple Friends.</span>
          <Button size="sm" onClick={onOpenAccount}>{t("header.signIn")}</Button>
        </div>
      ) : (
        <>
          {loading && friends.length === 0 ? (
            <p className="mh-empty" role="status">Loading your Friends list…</p>
          ) : friends.length === 0 ? (
            <p className="mh-empty">No friends yet. Add a player to see them here.</p>
          ) : (
            <div className="mh-friends__lists">
              <h3>{t("launcher.onlineGroup")} ({online.length})</h3>
              {online.length > 0 && (
                <ul>
                  {online.map((friend) => {
                    const address = serverOf(friend.presence);
                    return (
                      <FriendRow
                        key={friend.friendshipId}
                        friend={friend}
                        onOpen={onOpenFriends}
                        joining={Boolean(address) && joining === address}
                        onJoin={address ? () => setNotice(join(address)) : undefined}
                      />
                    );
                  })}
                </ul>
              )}
              {offline.length > 0 && (
                <>
                  <button type="button" className="mh-friends__toggle" aria-expanded={showOffline} onClick={() => setShowOffline((v) => !v)}>
                    {t("launcher.offlineGroup")} ({offline.length})
                    <Icon name="chevron_down" size={16} />
                  </button>
                  {showOffline && (
                    <ul>
                      {offline.map((friend) => (
                        <FriendRow key={friend.friendshipId} friend={friend} onOpen={onOpenFriends} />
                      ))}
                    </ul>
                  )}
                </>
              )}
            </div>
          )}
          {notice && <p className="mh-notice" role="status">{notice}</p>}
        </>
      )}
    </HomePanel>
  );
}
