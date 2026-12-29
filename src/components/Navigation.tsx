import { Fragment, type RefObject } from "react";
import { api, errorMessage } from "../api/client";
import { CloseIcon, LeafIcon, MaximizeIcon, MinimizeIcon } from "./Icons";
import { FrontIcon, LogoBox, type FrontIconName } from "./FrontPrimitives";
import { NotificationBell } from "./NotificationBell";
import { BrandIcon } from "./BrandIcon";
import { SkinHead } from "./SkinHead";
import { useMapleDashboard } from "../hooks/useMapleDashboard";
import { setTheme } from "../core/theme";
import { getOrAssignOfflineSkin } from "../core/defaultSkins";
import { notify, type NotificationTarget } from "../core/notifications";
import { useCustomFrame, windowActions } from "../core/windowFrame";
import { usePlayAs } from "../hooks/usePlayAs";
import { useSubscribed } from "../hooks/useSubscription";
import { useTheme } from "../hooks/useTheme";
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
  servers: "Servers",
  friends: "Chat",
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
    | "nav.skins";
  icon: FrontIconName;
  section?: string;
}

/**
 * Primary destinations inside `<nav aria-label="Main">`.
 */
export const NAV_ITEMS: NavItem[] = [
  { id: "home", labelKey: "nav.home", icon: "home" },
  { id: "versions", labelKey: "nav.versions", icon: "cube" },
  { id: "mods", labelKey: "nav.mods", icon: "mods" },
  { id: "servers", labelKey: "nav.servers", icon: "server" },
  { id: "friends", labelKey: "nav.friends", icon: "chat" },
  { id: "skins", labelKey: "nav.skins", icon: "shirt" },
  { id: "news", labelKey: "nav.news", icon: "news" },
];

interface SidebarProps {
  page: PageId;
  section?: string;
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
  section,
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
  const { t } = useTranslation();
  const { storeUrl } = useMapleDashboard();
  const subscribed = useSubscribed();
  const snap = maple?.snapshot;
  const maplePlus =
    subscribed ||
    (Boolean(snap?.signedIn && snap.entitlement?.maplePlus) &&
      (!snap?.entitlement?.expiresAt || Date.parse(snap.entitlement.expiresAt) > Date.now()));
  const shards = snap?.signedIn ? snap.shardsBalance : null;

  const isCurrent = (item: NavItem) => {
    if (settingsOpen) return false;
    if (item.id === "versions" && (page === "versions" || page === "library")) return true;
    if (item.id === "mods" && (page === "mods" || page === "modpacks" || page === "browse")) return true;
    return item.section ? page === item.id && section === item.section : page === item.id && !section;
  };

  return (
    <aside className="sidebar">
      <div className="brand-row">
        <button
          type="button"
          className="brand-link"
          onClick={() => onNavigate("home")}
          aria-label={t("nav.homeBrandAria")}
        >
          <LogoBox />
          <span className="brand-copy">
            <strong>MAPLE CLIENT</strong>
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
        <button
          type="button"
          className="collapse-button"
          onClick={onToggleCollapse}
          aria-label={collapsed ? t("nav.expandMenu") : t("nav.collapseMenu")}
          aria-pressed={collapsed}
        >
          <FrontIcon name={collapsed ? "arrow" : "menu"} size={18} />
        </button>
      </div>

      <nav aria-label={t("nav.mainAria")}>
        <p className="nav-caption">{t("nav.captionLauncher")}</p>
        {NAV_ITEMS.map((item) => {
          const active = isCurrent(item);
          const label = t(item.labelKey);
          return (
            <Fragment key={item.id}>
            <button
              type="button"
              className={`nav-item ${active ? "is-active" : ""}`}
              aria-label={label}
              aria-current={active ? "page" : undefined}
              title={collapsed ? label : undefined}
              onClick={() => onNavigate(item.id, item.section)}
            >
              <FrontIcon name={item.icon} size={19} />
              <span>{label}</span>
              {item.id === "friends" && socialBadgeCount > 0 && (
                <span className="nav-item-badge mono" aria-label={t("nav.pendingRequestsAria", { count: socialBadgeCount })}>
                  {socialBadgeCount > 99 ? "99+" : socialBadgeCount}
                </span>
              )}
              {item.id === "news" && newsUnread && (
                <span className="nav-item-unread-pip" aria-label={t("nav.unreadNews")} title={t("nav.unreadNews")} />
              )}
            </button>
            {item.id === "skins" && storeUrl && (
              <button
                type="button"
                className="nav-item"
                aria-label={t("launcher.shop")}
                title={t("launcher.shopTitle")}
                onClick={() => void api.openMaplePage(storeUrl).catch(report("Could not open the Maple store"))}
              >
                <FrontIcon name="bag" size={19} />
                <span>{t("launcher.shop")}</span>
                <FrontIcon name="external" size={13} />
              </button>
            )}
            </Fragment>
          );
        })}

        <p className="nav-caption nav-caption--second">{t("nav.captionSystem")}</p>
        <button
          type="button"
          className={`nav-item ${settingsOpen ? "is-active" : ""}`}
          aria-label={t("nav.settings")}
          aria-expanded={settingsOpen}
          aria-haspopup="dialog"
          title={collapsed ? t("nav.settings") : undefined}
          onClick={() => onNavigate("settings")}
        >
          <FrontIcon name="settings" size={19} />
          <span>{t("nav.settings")}</span>
        </button>
      </nav>

      <div className="sidebar-bottom">
        <button
          type="button"
          className={`sidebar-maple-btn ${maplePlus ? "is-plus" : ""}`.trim()}
          aria-label="Maple+"
          title={maplePlus ? t("nav.maplePlusActiveTitle") : t("nav.maplePlusExploreTitle")}
          onClick={() => void api.openWebsite().catch(report("Could not open the Maple website"))}
        >
          <img src="/assets/ranks/maple_plus.png" alt="" className="maple-plus-leaf" aria-hidden="true" draggable={false} />
          <span>Maple+</span>
        </button>
        <div className="sidebar-links">
          {shards !== null && (
            <span className="sidebar-shards" title={t("nav.shardsTitle", { count: shards })}>
              <LeafIcon />
              <span className="mono">{shards}</span>
            </span>
          )}
          <button
            type="button"
            className="icon-button"
            aria-label={t("launcher.discord")}
            title={t("launcher.discord")}
            onClick={() => void api.openCommunity().catch(report("Could not open Discord"))}
          >
            <BrandIcon name="discord" size={18} />
          </button>
        </div>
      </div>
    </aside>
  );
}

interface HeaderProps {
  page: PageId;
  onOpenSearch: () => void;
  onOpenDownloads: () => void;
  onCustomize: () => void;
  /** Downloads that are running right now. */
  activeDownloads: number;
  onOpenAccount: () => void;
  onAccountToggle: () => void;
  onNotificationTarget?: (target: NotificationTarget) => void;
  accountOpen: boolean;
  accountButtonRef?: RefObject<HTMLButtonElement>;
  player: { name: string; id: string | null; offline?: boolean } | null;
}

export function Header({
  page,
  onOpenSearch,
  onOpenDownloads,
  onCustomize,
  activeDownloads,
  onOpenAccount,
  onAccountToggle,
  onNotificationTarget,
  accountOpen,
  accountButtonRef,
  player,
}: HeaderProps) {
  const { t } = useTranslation();
  const customFrame = useCustomFrame();
  const playAs = usePlayAs();
  const offline = playAs.mode === "offline";
  const theme = useTheme();
  const dark = theme !== "light";

  const toggleTheme = () => {
    setTheme(dark ? "light" : "classic");
  };

  return (
    <header className="topbar" data-tauri-drag-region>
      {page === "home" && (
        <button
          type="button"
          className="icon-button"
          aria-label={t("launcher.customize")}
          title={t("launcher.customize")}
          onClick={onCustomize}
        >
          <FrontIcon name="pencil" size={18} />
        </button>
      )}
      <button type="button" className="ms-search" aria-label={t("launcher.searchAria")} aria-keyshortcuts="Control+K" onClick={onOpenSearch}>
        <FrontIcon name="search" size={16} />
        <span>{t("launcher.search")}</span>
        <kbd>Ctrl K</kbd>
      </button>

      <div className="top-actions">
        <div className="mode-switch mode-switch-compact" role="radiogroup" aria-label={t("header.playModeAria")}>
          <button
            type="button"
            role="radio"
            aria-checked={!offline}
            aria-label={t("header.onlineModeAria")}
            className={!offline ? "is-on" : ""}
            onClick={() => playAs.useMicrosoft()}
          >
            {t("header.online")}
          </button>
          <button
            type="button"
            role="radio"
            aria-checked={offline}
            aria-label={t("header.offlineModeAria")}
            className={offline ? "is-on" : ""}
            onClick={() => {
              playAs.setMode("offline");
              if (!playAs.name.trim()) onOpenAccount();
            }}
          >
            {t("header.offline")}
          </button>
        </div>

        <NotificationBell onSelectTarget={onNotificationTarget} />

        <button
          type="button"
          className="icon-button"
          onClick={toggleTheme}
          aria-label={dark ? t("header.useLightTheme") : t("header.useDarkTheme")}
          title={dark ? t("header.switchToLight") : t("header.switchToDark")}
        >
          <FrontIcon name={dark ? "sun" : "moon"} size={18} />
        </button>

        <button
          type="button"
          className="icon-button"
          aria-label={activeDownloads > 0 ? t("launcher.downloadsActive", { count: activeDownloads }) : t("launcher.downloads")}
          title={t("launcher.downloads")}
          onClick={onOpenDownloads}
        >
          <FrontIcon name="download" size={18} />
          {activeDownloads > 0 && <span className="bell-dot" aria-hidden="true" />}
        </button>

        <button
          ref={accountButtonRef}
          type="button"
          className="account-button hdr-account"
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
          <FrontIcon name="chevron" size={16} />
        </button>

        {customFrame && (
          <div className="hdr-win" role="group" aria-label={t("header.windowAria")}>
            <button type="button" aria-label={t("header.minimize")} onClick={windowActions.minimize}>
              <MinimizeIcon />
            </button>
            <button type="button" aria-label={t("header.maximize")} onClick={windowActions.toggleMaximize}>
              <MaximizeIcon />
            </button>
            <button type="button" className="hdr-win-close" aria-label={t("header.close")} onClick={windowActions.close}>
              <CloseIcon />
            </button>
          </div>
        )}
      </div>
    </header>
  );
}
