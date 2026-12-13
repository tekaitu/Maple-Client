import { api } from "../api/client";
import { CloseIcon, MaximizeIcon, MinimizeIcon } from "./Icons";
import { FrontIcon, LogoBox, type FrontIconName } from "./FrontPrimitives";
import { MapleRankLeaf } from "./MapleIdentityTag";
import { NotificationBell } from "./NotificationBell";
import { SkinHead } from "./SkinHead";
import { resolveMapleRankIdentity } from "../core/maplePlatform";
import { setTheme } from "../core/theme";
import { getOrAssignOfflineSkin } from "../core/defaultSkins";
import { useCustomFrame, windowActions } from "../core/windowFrame";
import { usePlayAs } from "../hooks/usePlayAs";
import { useSubscribed } from "../hooks/useSubscription";
import { useTheme } from "../hooks/useTheme";
import type { MapleAccount } from "../hooks/useMapleAccount";

export type PageId =
  | "home"
  | "versions"
  | "library"
  | "browse"
  | "mods"
  | "modpacks"
  | "skins"
  | "servers"
  | "social"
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
  social: "Friends & Chat",
  accounts: "Accounts",
  settings: "Settings",
  about: "About",
  diagnostics: "Diagnostics",
};

interface NavItem {
  id: PageId;
  label: string;
  icon: FrontIconName;
  section?: string;
}

/**
 * The 5 primary destinations inside `<nav aria-label="Main">`.
 */
export const NAV_ITEMS: NavItem[] = [
  { id: "home", label: "Play", icon: "home" },
  { id: "versions", label: "Versions", icon: "cube" },
  { id: "mods", label: "Mods", icon: "mods" },
  { id: "servers", label: "Servers", icon: "server" },
  { id: "skins", label: "Skins", icon: "shirt" },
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
}

/**
 * Collapsible left navigation rail matching the new Maple Client design:
 * 236px expanded / 82px collapsed, separated LAUNCHER & SYSTEM sections,
 * active orange pill, and bottom Maple+ / client status badge.
 */
export function Sidebar({
  page,
  section,
  settingsOpen = false,
  collapsed,
  onToggleCollapse,
  onNavigate,
  maple,
}: SidebarProps) {
  const subscribed = useSubscribed();
  const snap = maple?.snapshot;
  const maplePlus = subscribed || (Boolean(snap?.signedIn && snap.entitlement?.maplePlus) && (!snap?.entitlement?.expiresAt || Date.parse(snap.entitlement.expiresAt) > Date.now()));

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
          aria-label="Maple Client home"
        >
          <LogoBox />
          <div className="brand-copy">
            <strong>MAPLE</strong>
            <span>CLIENT</span>
          </div>
        </button>
        <button
          type="button"
          className="collapse-button"
          onClick={onToggleCollapse}
          aria-label={collapsed ? "Expand menu" : "Collapse menu"}
          aria-pressed={collapsed}
        >
          <FrontIcon name={collapsed ? "arrow" : "menu"} size={18} />
        </button>
      </div>

      <nav aria-label="Main">
        <p className="nav-caption">LAUNCHER</p>
        {NAV_ITEMS.map((item) => {
          const active = isCurrent(item);
          return (
            <button
              key={item.id}
              type="button"
              className={`nav-item ${active ? "is-active" : ""}`}
              aria-label={item.label}
              aria-current={active ? "page" : undefined}
              title={collapsed ? item.label : undefined}
              onClick={() => onNavigate(item.id, item.section)}
            >
              <FrontIcon name={item.icon} size={19} />
              <span>{item.label}</span>
            </button>
          );
        })}

        <p className="nav-caption nav-caption--second">SYSTEM</p>
        <button
          type="button"
          className={`nav-item ${settingsOpen ? "is-active" : ""}`}
          aria-label="Settings"
          aria-expanded={settingsOpen}
          aria-haspopup="dialog"
          title={collapsed ? "Settings" : undefined}
          onClick={() => onNavigate("settings")}
        >
          <FrontIcon name="settings" size={19} />
          <span>Settings</span>
        </button>
      </nav>

      <div className="sidebar-bottom">
        <div className="sidebar-ecosystem">
          <button
            type="button"
            className={`sidebar-maple-btn ${maplePlus ? "is-plus" : ""}`.trim()}
            aria-label="Maple+"
            title={maplePlus ? "Maple+ is active" : "Explore Maple+ on mapleclient.net"}
            onClick={() => void api.openWebsite().catch(() => {})}
          >
            <img
              src="/assets/ranks/maple_plus.png"
              alt=""
              className="maple-plus-leaf"
              aria-hidden="true"
              draggable={false}
            />
            <span>Maple+</span>
          </button>
        </div>

        <div className="client-version">
          <span className="status-dot" aria-hidden="true" />
          <div>
            <strong>Maple Client</strong>
            <small>Ready</small>
          </div>
        </div>
      </div>
    </aside>
  );
}

interface HeaderProps {
  page: PageId;
  onOpenAccount: () => void;
  onAccountToggle: () => void;
  accountOpen: boolean;
  player: { name: string; id: string | null; offline?: boolean } | null;
  maple?: MapleAccount;
  unreadSocialCount?: number;
  pendingRequestCount?: number;
  onOpenSocial?: () => void;
}

/**
 * Workspace topbar matching the new design: mobile brand mark, current page title,
 * Online/Offline play-mode switch, Dark/Light theme toggle, notification bell,
 * friends & chat button, player account button, and optional Tauri window controls.
 */
export function Header({
  page,
  onOpenAccount,
  onAccountToggle,
  accountOpen,
  player,
  maple,
  unreadSocialCount = 0,
  pendingRequestCount = 0,
  onOpenSocial,
}: HeaderProps) {
  const totalSocialAlerts = unreadSocialCount + pendingRequestCount;
  const friendsAriaLabel =
    unreadSocialCount > 0
      ? `Friends (${unreadSocialCount} unread)`
      : pendingRequestCount > 0
        ? `Friends (${pendingRequestCount} friend ${pendingRequestCount === 1 ? "request" : "requests"})`
        : "Friends";
  const friendsTitle =
    unreadSocialCount > 0 && pendingRequestCount > 0
      ? `Friends & Private Chat (${unreadSocialCount} unread, ${pendingRequestCount} ${pendingRequestCount === 1 ? "request" : "requests"})`
      : unreadSocialCount > 0
        ? `Friends & Private Chat (${unreadSocialCount} unread)`
        : pendingRequestCount > 0
          ? `Friends & Private Chat (${pendingRequestCount} friend ${pendingRequestCount === 1 ? "request" : "requests"})`
          : "Friends & Private Chat";
  const customFrame = useCustomFrame();
  const playAs = usePlayAs();
  const offline = playAs.mode === "offline";
  const theme = useTheme();
  const dark = theme !== "light";
  const rank = resolveMapleRankIdentity(maple?.snapshot);

  const toggleTheme = () => {
    setTheme(dark ? "light" : "classic");
  };

  return (
    <header className="topbar" data-tauri-drag-region>
      <div className="mobile-brand" data-tauri-drag-region>
        <LogoBox compact />
        <strong>MAPLE</strong>
      </div>
      <div className="page-title" data-tauri-drag-region>
        <span>MAPLE CLIENT</span>
        <strong>{PAGE_TITLES[page]}</strong>
      </div>

      <div className="top-actions">
        <div className="mode-switch mode-switch-compact" role="radiogroup" aria-label="Play mode">
          <button
            type="button"
            role="radio"
            aria-checked={!offline}
            aria-label="Online mode (Microsoft account)"
            className={!offline ? "is-on" : ""}
            onClick={() => playAs.useMicrosoft()}
          >
            Online
          </button>
          <button
            type="button"
            role="radio"
            aria-checked={offline}
            aria-label="Offline mode"
            className={offline ? "is-on" : ""}
            onClick={() => {
              playAs.setMode("offline");
              if (!playAs.name.trim()) onOpenAccount();
            }}
          >
            Offline
          </button>
        </div>

        <button
          type="button"
          className="icon-button"
          onClick={toggleTheme}
          aria-label={dark ? "Use light theme" : "Use dark theme"}
          title={dark ? "Switch to light theme" : "Switch to dark theme"}
        >
          <FrontIcon name={dark ? "sun" : "moon"} size={18} />
        </button>

        <NotificationBell />

        {onOpenSocial && (
          <button
            type="button"
            className={`icon-button header-friends-btn ${page === "social" ? "is-active" : ""}`.trim()}
            onClick={onOpenSocial}
            aria-label={friendsAriaLabel}
            aria-current={page === "social" ? "page" : undefined}
            title={friendsTitle}
          >
            <FrontIcon name="users" size={18} />
            {totalSocialAlerts > 0 && (
              <span className="header-friends-badge" aria-hidden="true">
                {totalSocialAlerts > 99 ? "99+" : totalSocialAlerts}
              </span>
            )}
          </button>
        )}

        <button
          type="button"
          className="account-button hdr-account"
          aria-label="Account"
          aria-expanded={accountOpen}
          aria-haspopup="dialog"
          onClick={onAccountToggle}
        >
          <SkinHead
            uuid={player?.id ?? null}
            name={player?.name ?? null}
            size={37}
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
            <strong>
              {player && !player.offline && <MapleRankLeaf rank={rank} />}
              {player ? player.name : "Sign in"}
            </strong>
            <small>{player ? (player.offline ? "Offline" : "Microsoft") : "Minecraft Account"}</small>
          </div>
          <FrontIcon name="chevron" size={16} />
        </button>

        {customFrame && (
          <div className="hdr-win" role="group" aria-label="Window">
            <button type="button" aria-label="Minimize window" onClick={windowActions.minimize}>
              <MinimizeIcon />
            </button>
            <button type="button" aria-label="Maximize or restore window" onClick={windowActions.toggleMaximize}>
              <MaximizeIcon />
            </button>
            <button type="button" className="hdr-win-close" aria-label="Close window" onClick={windowActions.close}>
              <CloseIcon />
            </button>
          </div>
        )}
      </div>
    </header>
  );
}
