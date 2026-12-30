import { useEffect, useRef } from "react";
import type { SocialFriend, UpdateCheck } from "../api/types";
import { GridBoard } from "../components/GridBoard";
import { ActivityCard } from "../components/home/ActivityCard";
import { FriendsRail } from "../components/home/FriendsRail";
import { HomeEditBar } from "../components/home/HomeEditBar";
import { DownloadsWidget, PlayPresets, RecentInstances, Shortcuts } from "../components/home/HomeWidgets";
import { LaunchHero } from "../components/home/LaunchHero";
import { NewsStrip } from "../components/home/NewsStrip";
import { ServerStrip } from "../components/home/ServerStrip";
import type { PageId } from "../components/Navigation";
import { hideHomeWidget, homeGrid, setHomeItems, useHomeLayout, type HomeWidgetId } from "../core/homeLayout";
import type { AppData } from "../hooks/useAppData";
import { useTranslation } from "../i18n";

const NO_INSTANCES: never[] = [];

/** The Play area, which always keeps its place, and below it the board of widgets that players arrange themselves. */
export function HomePage({
  data,
  editing,
  onEditDone,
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
  editing: boolean;
  onEditDone: () => void;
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
  const { t } = useTranslation();
  const instances = data.instances.status === "ready" ? data.instances.data : NO_INSTANCES;
  const { items } = useHomeLayout();
  const board = useRef<HTMLDivElement>(null);
  // In a small window the widgets start below the fold, so editing brings them up.
  useEffect(() => {
    if (editing) board.current?.scrollIntoView?.({ block: "start", behavior: "smooth" });
  }, [editing]);

  const labels: Record<HomeWidgetId, string> = {
    servers: t("launcher.servers"),
    friends: t("friends.pageTitle"),
    news: t("launcher.news"),
    instances: t("launcher.recentTitle"),
    presets: t("ecosystem.home.playPresetsTitle"),
    activity: t("launcher.activity"),
    shortcuts: t("launcher.shortcuts"),
    downloads: t("launcher.downloads"),
  };

  const render = (id: HomeWidgetId) => {
    switch (id) {
      case "servers":
        return <ServerStrip data={data} onNavigate={onNavigate} onOpenAccount={onOpenAccount} />;
      case "friends":
        return (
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
        );
      case "news":
        return <NewsStrip check={updateCheck} version={data.selection.version} onOpenNews={() => onNavigate("news")} />;
      case "instances":
        return <RecentInstances data={data} instances={instances} onNavigate={onNavigate} />;
      case "presets":
        return <PlayPresets data={data} instances={instances} onNavigate={onNavigate} />;
      case "activity":
        return <ActivityCard data={data} instances={instances} friendCount={friends.length} />;
      case "shortcuts":
        return <Shortcuts data={data} onNavigate={onNavigate} />;
      case "downloads":
        return <DownloadsWidget data={data} onOpenDownloads={onOpenDownloads} />;
    }
  };

  return (
    <div className={`home ${editing ? "is-editing" : ""}`.trim()}>
      <LaunchHero data={data} instances={instances} onNavigate={onNavigate} onOpenAccount={onOpenAccount} />
      {editing && <p className="home-fixed">{t("launcher.editFixed")}</p>}
      <div ref={board} className="home-board">
      <GridBoard
        engine={homeGrid}
        items={items}
        editing={editing}
        label={(id) => labels[id]}
        render={render}
        onChange={setHomeItems}
        onHide={hideHomeWidget}
      />
      </div>
      {editing && <HomeEditBar label={(id) => labels[id]} onDone={onEditDone} />}
    </div>
  );
}
