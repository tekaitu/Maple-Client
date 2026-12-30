import { useMemo, useRef, useState } from "react";
import { createPortal } from "react-dom";
import {
  clearNotifications,
  markAllRead,
  markNotificationRead,
  removeNotifications,
  stackNotifications,
  useNotifications,
  type NotificationCategory,
  type NotificationStack,
  type NotificationTarget,
} from "../core/notifications";
import { formatAgo } from "../core/recent";
import { useAnchoredPanel } from "../hooks/useAnchoredPanel";
import { useTranslation } from "../i18n";
import { Icon, type IconName } from "./Icon";

const CATEGORY_ICON: Record<NotificationCategory, IconName> = {
  friends: "players",
  messages: "chat",
  downloads: "box",
  updates: "refresh",
  cosmetics: "skin",
  announcements: "news",
  system: "info",
};

/** The bell and what it holds: new entries first, then the ones already seen. Which kinds appear is chosen in Settings. */
export function NotificationBell({ onSelectTarget }: { onSelectTarget?: (target: NotificationTarget) => void }) {
  const { t, dir } = useTranslation();
  const items = useNotifications();
  const [open, setOpen] = useState(false);
  const button = useRef<HTMLButtonElement>(null);
  const { panel, style, layerId } = useAnchoredPanel("bell", open, button, () => setOpen(false));
  const unread = items.filter((item) => !item.read).length;
  const groups = useMemo(
    () => [
      { title: t("notifications.groupNew"), stacks: stackNotifications(items.filter((item) => !item.read)) },
      { title: t("notifications.groupEarlier"), stacks: stackNotifications(items.filter((item) => item.read)) },
    ],
    [items, t],
  );

  const activate = ({ latest, ids }: NotificationStack) => {
    ids.forEach(markNotificationRead);
    if (!latest.target || !onSelectTarget) return;
    setOpen(false);
    onSelectTarget(latest.target);
  };

  return (
    <div className="bell">
      <button
        ref={button}
        type="button"
        className={`icon-button notification ${open ? "active" : ""}`.trim()}
        aria-label={unread > 0 ? t("notifications.bellNewLabel", { count: unread }) : t("notifications.bellLabel")}
        aria-expanded={open}
        aria-haspopup="dialog"
        title={t("notifications.title")}
        onClick={() => setOpen((o) => !o)}
      >
        <Icon name="bell" />
        {unread > 0 && <span className="bell-dot" aria-hidden="true" />}
      </button>
      {open &&
        createPortal(
          <div ref={panel} className="notices anchored-panel glass" dir={dir} role="dialog" aria-label={t("notifications.title")} tabIndex={-1} style={style}>
            <header>
              <h2>{t("notifications.title")}</h2>
              {onSelectTarget && (
                <button
                  type="button"
                  className="notices-icon"
                  aria-label={t("notifications.settings")}
                  title={t("notifications.settings")}
                  onClick={() => {
                    setOpen(false);
                    onSelectTarget({ page: "settings", section: "general" });
                  }}
                >
                  <Icon name="settings" size={16} />
                </button>
              )}
            </header>
            {items.length === 0 ? (
              <div className="notices-empty">
                <Icon name="bell" size={24} />
                <p>{t("notifications.emptyAll")}</p>
              </div>
            ) : (
              <>
                <div className="notices-list">
                  {groups.map(
                    ({ title, stacks }, group) =>
                      stacks.length > 0 && (
                        <section key={title} aria-labelledby={`${layerId}-${group}`}>
                          <h3 id={`${layerId}-${group}`}>{title}</h3>
                          <ul>
                            {stacks.map((stack) => (
                              <Notice key={stack.latest.id} stack={stack} onActivate={() => activate(stack)} />
                            ))}
                          </ul>
                        </section>
                      ),
                  )}
                </div>
                <footer>
                  <button type="button" disabled={unread === 0} onClick={markAllRead}>{t("notifications.markRead")}</button>
                  <button type="button" onClick={clearNotifications}>{t("notifications.clearAll")}</button>
                </footer>
              </>
            )}
          </div>,
          document.body,
        )}
    </div>
  );
}

function Notice({ stack, onActivate }: { stack: NotificationStack; onActivate: () => void }) {
  const { t } = useTranslation();
  const { latest, ids } = stack;
  return (
    <li className={`notice is-${latest.tone} ${latest.importance === "important" ? "is-important" : ""} ${latest.read ? "" : "is-new"}`}>
      <button type="button" className="notice-main" onClick={onActivate}>
        <span className="notice-mark" aria-hidden="true"><Icon name={CATEGORY_ICON[latest.category]} size={16} /></span>
        <span className="notice-copy">
          <strong>{latest.title}</strong>
          {latest.body && <span>{latest.body}</span>}
          <small>
            {formatAgo(latest.at)}
            {ids.length > 1 && <b>{t("notifications.similar", { count: ids.length })}</b>}
          </small>
        </span>
      </button>
      <button type="button" className="notices-icon notice-remove" aria-label={`${t("notifications.remove")}: ${latest.title}`} title={t("notifications.remove")} onClick={() => removeNotifications(ids)}>
        <Icon name="close" size={16} />
      </button>
    </li>
  );
}
