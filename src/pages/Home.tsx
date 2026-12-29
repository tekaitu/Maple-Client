import type { SocialFriend, UpdateCheck } from "../api/types";
import { ActivityCard } from "../components/home/ActivityCard";
import { FriendsRail } from "../components/home/FriendsRail";
import { HomeWidgets } from "../components/home/HomeWidgets";
import { LaunchHero } from "../components/home/LaunchHero";
import { NewsStrip } from "../components/home/NewsStrip";
import { ServerStrip } from "../components/home/ServerStrip";
import type { PageId } from "../components/Navigation";
import { useHomeLayout } from "../core/homeLayout";
import type { AppData } from "../hooks/useAppData";

const NO_INSTANCES: never[] = [];

/** The Play screen: launch console, servers and news, with friends and activity beside them. */
export function HomePage({
  data,
  onNavigate,
  onOpenAccount,
  onOpenDownloads,
  friends,
  friendsLoading,
  friendsEligible,
  pendingRequestCount,
  onOpenFriends,
  onAddFriend,
  updateCheck,
}: {
  data: AppData;
  onNavigate: (page: PageId, section?: string) => void;
  onOpenAccount: () => void;
  onOpenDownloads: () => void;
  friends: SocialFriend[];
  friendsLoading: boolean;
  friendsEligible: boolean;
  pendingRequestCount: number;
  onOpenFriends: () => void;
  onAddFriend: () => void;
  updateCheck: UpdateCheck | null;
}) {
  const instances = data.instances.status === "ready" ? data.instances.data : NO_INSTANCES;
  const { widgets } = useHomeLayout();
  const visible = (id: string) => widgets.some((widget) => widget.id === id && widget.visible);

  return (
    <div className="mh">
      <div className="mh-main">
        <LaunchHero data={data} instances={instances} onNavigate={onNavigate} onOpenAccount={onOpenAccount} />
        {visible("recentServer") && <ServerStrip data={data} onNavigate={onNavigate} onOpenAccount={onOpenAccount} />}
        <NewsStrip check={updateCheck} version={data.selection.version} onOpenNews={() => onNavigate("news")} />
        <HomeWidgets data={data} instances={instances} onNavigate={onNavigate} onOpenDownloads={onOpenDownloads} />
      </div>
      <div className="mh-rail">
        <FriendsRail
          data={data}
          friends={friends}
          loading={friendsLoading}
          eligible={friendsEligible}
          pendingCount={pendingRequestCount}
          onOpenFriends={onOpenFriends}
          onAddFriend={onAddFriend}
          onOpenAccount={onOpenAccount}
        />
        {visible("insights") && <ActivityCard data={data} instances={instances} friendCount={friends.length} />}
      </div>
    </div>
  );
}
