import { Fragment, type ReactNode, type RefObject } from "react";
import { api, errorMessage } from "../api/client";
import { Icon, type IconName } from "./Icon";
import { LogoBox } from "./FrontPrimitives";
import { NotificationBell } from "./NotificationBell";
import { BrandIcon } from "./BrandIcon";
import { useRailTip } from "./RailTip";
import { ShardIcon } from "./ShardIcon";
import { SkinHead } from "./SkinHead";
import { isMaplePlusActive } from "../core/maplePlatform";
import { shardsUrl } from "../core/shards";
import { useMapleDashboard } from "../hooks/useMapleDashboard";
import { getOrAssignOfflineSkin } from "../core/defaultSkins";
import { notify, type NotificationTarget } from "../core/notifications";
import { useCustomFrame, windowActions } from "../core/windowFrame";
import { useNarrowWindow } from "../hooks/useNarrowWindow";
import { useSubscribed } from "../hooks/useSubscription";
import type { MapleAccount } from "../hooks/useMapleAccount";
import { useTranslation } from "../i18n";

export type PageId =
  | "home"
  | "versions"
  | "library"
  | "browse"
  | "mods"
  | "modpacks"
  | "skins"
  | "capes"
  | "closet"
  | "servers"
  | "friends"
  | "news"
  | "accounts"
  | "settings"
  | "about"
  | "diagnostics";

export const PAGE_TITLES: Record<PageId, string> = {
  home: "Play",
  versions: "Versions",
  library: "Instances",
  browse: "Mods",
  mods: "Mods",
  modpacks: "Modpacks",
  skins: "Skins",
  capes: "Capes",
  closet: "Closet",
  servers: "Servers",
  friends: "Friends",
  news: "News",
  accounts: "Accounts",
  settings: "Settings",
  about: "About",
  diagnostics: "Diagnostics",
};

interface NavItem {
  id: PageId;
  labelKey:
    | "nav.home"
    | "nav.versions"
    | "nav.mods"
    | "nav.servers"
    | "nav.friends"
    | "nav.news"
    | "nav.skins"
    | "nav.capes"
    | "nav.closet";
  icon: IconName;
  /** Starts a new group: playing, how the player looks, what is new. */
  group?: boolean;
}

/**
 * Primary destinations inside `<nav aria-label="Main">`.
 */
export const NAV_ITEMS: NavItem[] = [
  { id: "home", labelKey: "nav.home", icon: "duo:nav_play" },
  { id: "versions", labelKey: "nav.versions", icon: "duo:nav_versions" },
  { id: "mods", labelKey: "nav.mods", icon: "duo:nav_mods" },
  { id: "servers", labelKey: "nav.servers", icon: "duo:server" },
  { id: "friends", labelKey: "nav.friends", icon: "duo:chat" },
  { id: "skins", labelKey: "nav.skins", icon: "duo:skin", group: true },
  { id: "capes", labelKey: "nav.capes", icon: "duo:cosmetics" },
  { id: "closet", labelKey: "nav.closet", icon: "duo:nav_closet" },
  { id: "news", labelKey: "nav.news", icon: "duo:nav_news", group: true },
];

interface SidebarProps {
  page: PageId;
  settingsOpen?: boolean;
  collapsed: boolean;
  onToggleCollapse: () => void;
  onNavigate: (page: PageId, section?: string) => void;
  appVersion?: string | null;
  maple?: MapleAccount;
  socialBadgeCount?: number;
  newsUnread?: boolean;
  /** Null until the update check has answered, or when it is switched off. */
  updateAvailable?: boolean | null;
}

function report(title: string) {
  return (error: unknown) => notify({ title, body: errorMessage(error), tone: "bad", category: "system" });
}

/**
 * Collapsible left navigation rail.
 */
export function Sidebar({
  page,
  settingsOpen = false,
  collapsed,
  onToggleCollapse,
  onNavigate,
  appVersion,
  updateAvailable = null,
  maple,
  socialBadgeCount = 0,
  newsUnread = false,
}: SidebarProps) {
  const { t, lang } = useTranslation();
  const { storeUrl } = useMapleDashboard();
  const narrow = useNarrowWindow();
  const slim = collapsed || narrow;
  const snap = maple?.snapshot;
  const shards = snap?.signedIn ? snap.shardsBalance : null;

  const isCurrent = (item: NavItem) => {
    if (settingsOpen) return false;
    if (item.id === "versions" && (page === "versions" || page === "library")) return true;
    if (item.id === "mods" && (page === "mods" || page === "modpacks" || page === "browse")) return true;
    return page === item.id;
  };

  const { handlers, tip } = useRailTip(slim);
  const count = shards === null ? "" : shards.toLocaleString(lang);

  return (
    <aside className="rail" {...handlers}>
      <button type="button" className="rail-brand" onClick={() => onNavigate("home")} aria-label={t("nav.homeBrandAria")}>
        <LogoBox />
        <span className="rail-text">
          <strong>Maple Client</strong>
          {appVersion && (
            <small>
              v{appVersion}
              {updateAvailable !== null && (
                <em className={updateAvailable ? "is-update" : ""}>
                  {t(updateAvailable ? "launcher.updateAvailable" : "launcher.upToDate")}
                </em>
              )}
            </small>
          )}
        </span>
      </button>

      <nav aria-label={t("nav.mainAria")}>
        {NAV_ITEMS.map((item) => {
          const label = t(item.labelKey);
          return (
            <Fragment key={item.id}>
              <RailRow icon={<Icon name={item.icon} size={24} />} label={label} active={isCurrent(item)} group={item.group} onClick={() => onNavigate(item.id)}>
                {item.id === "friends" && socialBadgeCount > 0 && (
                  <span className="rail-badge" aria-label={t("nav.pendingRequestsAria", { count: socialBadgeCount })}>
                    {socialBadgeCount > 99 ? "99+" : socialBadgeCount}
                  </span>
                )}
                {item.id === "news" && newsUnread && <span className="rail-pip" aria-label={t("nav.unreadNews")} />}
              </RailRow>
              {item.id === "closet" && storeUrl && (
                <RailRow
                  icon={<Icon name="duo:nav_shop" size={24} />}
                  label={t("launcher.shop")}
                  title={t("launcher.shopTitle")}
                  onClick={() => void api.openMaplePage(storeUrl).catch(report("Could not open the Maple store"))}
                >
                  <Icon name="external" size={16} className="rail-out" />
                </RailRow>
              )}
            </Fragment>
          );
        })}
        <RailRow
          icon={<Icon name="duo:nav_settings" size={24} />}
          label={t("nav.settings")}
          active={settingsOpen}
          group
          dialog
          onClick={() => onNavigate("settings")}
        />
      </nav>

      <div className="rail-foot">
        {shards !== null && (
          <RailRow
            icon={<ShardIcon size={22} />}
            label={t("profile.shards", { count })}
            title={t("nav.shardsOpen")}
            onClick={() => void api.openMaplePage(shardsUrl(storeUrl)).catch(report("Could not open the Maple store"))}
          />
        )}
        <RailRow
          icon={<BrandIcon name="discord" size={18} />}
          label="Discord"
          title={t("launcher.discord")}
          onClick={() => void api.openCommunity().catch(report("Could not open Discord"))}
        />
        {!narrow && (
          <button
            type="button"
            className="rail-row rail-toggle"
            aria-label={collapsed ? t("nav.expandMenu") : t("nav.collapseMenu")}
            aria-pressed={collapsed}
            data-rail-tip={t("nav.expandMenu")}
            onClick={onToggleCollapse}
          >
            <span className="rail-icon is-small">
              <Icon name="chevron" size={16} />
            </span>
            <span className="rail-text">{t("nav.collapseMenu")}</span>
          </button>
        )}
      </div>
      {tip}
    </aside>
  );
}

function RailRow({ icon, label, title, active, group = false, dialog = false, onClick, children }: {
  icon: ReactNode;
  label: string;
  /** What the row does, where its name alone does not say it. */
  title?: string;
  active?: boolean;
  group?: boolean;
  /** Opens a window instead of a page. */
  dialog?: boolean;
  onClick: () => void;
  children?: ReactNode;
}) {
  return (
    <button
      type="button"
      className={`rail-row ${active ? "is-active" : ""} ${group ? "starts-group" : ""}`.trim()}
      aria-label={label}
      aria-current={active && !dialog ? "page" : undefined}
      aria-expanded={dialog ? Boolean(active) : undefined}
      aria-haspopup={dialog ? "dialog" : undefined}
      data-rail-tip={title ?? label}
      onClick={onClick}
    >
      <span className="rail-icon">{icon}</span>
      <span className="rail-text">{label}</span>
      {children}
    </button>
  );
}

interface HeaderProps {
  page: PageId;
  onOpenSearch: () => void;
  onOpenDownloads: () => void;
  downloadsOpen?: boolean;
  downloadsButtonRef?: RefObject<HTMLButtonElement>;
  editingHome: boolean;
  onEditHome: () => void;
  /** Downloads that are running right now. */
  activeDownloads: number;
  onAccountToggle: () => void;
  onNotificationTarget?: (target: NotificationTarget) => void;
  accountOpen: boolean;
  accountButtonRef?: RefObject<HTMLButtonElement>;
  player: { name: string; id: string | null; offline?: boolean } | null;
  maple?: MapleAccount;
}

export function Header({
  page,
  onOpenSearch,
  onOpenDownloads,
  downloadsOpen = false,
  downloadsButtonRef,
  editingHome,
  onEditHome,
  activeDownloads,
  onAccountToggle,
  onNotificationTarget,
  accountOpen,
  accountButtonRef,
  player,
  maple,
}: HeaderProps) {
  const { t } = useTranslation();
  const subscribed = useSubscribed();
  const maplePlus = subscribed || isMaplePlusActive(maple?.snapshot);
  const customFrame = useCustomFrame();

  return (
    <header className="topbar" data-tauri-drag-region>
      {page === "home" && (
        <button
          type="button"
          className={`icon-button ${editingHome ? "active" : ""}`.trim()}
          aria-label={t("launcher.editHome")}
          aria-pressed={editingHome}
          title={t("launcher.editHome")}
          onClick={onEditHome}
        >
          <Icon name="edit" />
        </button>
      )}
      <button type="button" className="ms-search" aria-label={t("launcher.searchAria")} aria-keyshortcuts="Control+K" onClick={onOpenSearch}>
        <Icon name="search" size={16} />
        <span>{t("launcher.search")}</span>
        <kbd>Ctrl K</kbd>
      </button>

      <div className="top-actions">
        <NotificationBell onSelectTarget={onNotificationTarget} />

        <button
          ref={downloadsButtonRef}
          type="button"
          className={`icon-button ${downloadsOpen ? "active" : ""}`.trim()}
          aria-expanded={downloadsOpen}
          aria-haspopup="dialog"
          aria-label={activeDownloads > 0 ? t("launcher.downloadsActive", { count: activeDownloads }) : t("launcher.downloads")}
          title={t("launcher.downloads")}
          onClick={onOpenDownloads}
        >
          <Icon name="download" />
          {activeDownloads > 0 && <span className="bell-dot" aria-hidden="true" />}
        </button>

        <button
          type="button"
          className={`plus-button ${maplePlus ? "is-plus" : ""}`.trim()}
          aria-label="Maple+"
          title={maplePlus ? t("nav.maplePlusActiveTitle") : t("nav.maplePlusExploreTitle")}
          onClick={() => void api.openWebsite().catch(report("Could not open the Maple website"))}
        >
          <img src="/assets/ranks/maple_plus.png" alt="" className="maple-plus-leaf" aria-hidden="true" draggable={false} />
          <span dir="ltr">Maple+</span>
        </button>

        <button
          ref={accountButtonRef}
          type="button"
          className={`account-button hdr-account ${player?.offline ? "is-offline" : ""}`}
          aria-label={t("header.account")}
          aria-expanded={accountOpen}
          aria-haspopup="dialog"
          onClick={onAccountToggle}
        >
          <SkinHead
            uuid={player?.id ?? null}
            name={player?.name ?? null}
            size={28}
            skinUrl={player?.offline ? getOrAssignOfflineSkin(player.name).texture : undefined}
            model={
              player?.offline
                ? getOrAssignOfflineSkin(player.name).model === "classic"
                  ? "Steve"
                  : "Alex"
                : undefined
            }
          />
          <div className="account-copy">
            <strong>{player ? player.name : t("header.signIn")}</strong>
            <small>{player ? (player.offline ? t("header.offline") : t("header.microsoft")) : t("header.microsoftAccount")}</small>
          </div>
          <Icon name="chevron_down" size={16} />
        </button>

        {customFrame && (
          <div className="hdr-win" role="group" aria-label={t("header.windowAria")}>
            <button type="button" aria-label={t("header.minimize")} onClick={windowActions.minimize}>
              <Icon name="minimize" />
            </button>
            <button type="button" aria-label={t("header.maximize")} onClick={windowActions.toggleMaximize}>
              <Icon name="maximize" />
            </button>
            <button type="button" className="hdr-win-close" aria-label={t("header.close")} onClick={windowActions.close}>
              <Icon name="close" />
            </button>
          </div>
        )}
      </div>
    </header>
  );
}
