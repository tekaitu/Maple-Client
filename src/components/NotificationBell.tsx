import { Icon } from "./Icon";
import { useEffect, useMemo, useRef, useState } from "react";
import { createPortal } from "react-dom";
import {
  NOTIFICATION_CATEGORY_LABELS,
  clearNotifications,
  countByImportance,
  markAllRead,
  markNotificationRead,
  setNotificationCategoryEnabled,
  useNotificationPreferences,
  useNotifications,
  type AppNotification,
  type NotificationCategory,
  type NotificationTarget,
} from "../core/notifications";
import { formatAgo } from "../core/recent";
import {
  announceFloatingLayer,
  nextFloatingLayerId,
  subscribeFloatingLayer,
} from "../core/floating";
import { useTranslation } from "../i18n";

type NotificationFilter = "all" | "important" | "routine";
const ALL_CATEGORIES = Object.keys(NOTIFICATION_CATEGORY_LABELS) as NotificationCategory[];

/** The Maple Notification Center: importance tabs, category filters, and per-category preferences. */
export function NotificationBell({
  onSelectTarget,
}: {
  onSelectTarget?: (target: NotificationTarget) => void;
}) {
  const { t, isRtl, dir } = useTranslation();
  const layerId = useMemo(() => nextFloatingLayerId("bell"), []);
  const items = useNotifications();
  const prefs = useNotificationPreferences();
  const [open, setOpen] = useState(false);
  const [filter, setFilter] = useState<NotificationFilter>("all");
  const [categoryFilter, setCategoryFilter] = useState<NotificationCategory | "all">("all");
  const [prefsOpen, setPrefsOpen] = useState(false);
  const [place, setPlace] = useState<{ top: number; left?: number; right?: number; maxHeight: number } | null>(null);
  const root = useRef<HTMLDivElement>(null);
  const buttonRef = useRef<HTMLButtonElement>(null);
  const panelRef = useRef<HTMLDivElement>(null);

  const counts = useMemo(() => countByImportance(items), [items]);
  const unread = counts.unreadImportant + counts.unreadRoutine;

  /** Only the kinds there is something of, plus the chosen one. */
  const present = ALL_CATEGORIES.filter((cat) => cat === categoryFilter || items.some((item) => item.category === cat));

  const categoryLabel = (cat: NotificationCategory): string => {
    switch (cat) {
      case "friends": return t("ecosystem.notifications.catFriends");
      case "messages": return t("ecosystem.notifications.catMessages");
      case "downloads": return t("ecosystem.notifications.catDownloads");
      case "updates": return t("ecosystem.notifications.catUpdates");
      case "cosmetics": return t("ecosystem.notifications.catCosmetics");
      case "announcements": return t("ecosystem.notifications.catAnnouncements");
      case "system": return t("ecosystem.notifications.catSystem");
    }
  };

  const filteredItems = useMemo(() => {
    return items.filter((i) => {
      if (filter === "important" && i.importance !== "important") return false;
      if (filter === "routine" && i.importance !== "routine") return false;
      if (categoryFilter !== "all" && i.category !== categoryFilter) return false;
      return true;
    });
  }, [items, filter, categoryFilter]);

  useEffect(() => {
    if (!open) return;
    announceFloatingLayer(layerId);
    const unsub = subscribeFloatingLayer((opened) => {
      if (opened !== layerId) setOpen(false);
    });
    const measure = () => {
      const rect = buttonRef.current?.getBoundingClientRect();
      if (!rect) return;
      const margin = 12;
      const top = Math.min(Math.max(margin, rect.bottom + 10), Math.max(margin, window.innerHeight - 240));
      const maxHeight = Math.max(200, Math.min(520, window.innerHeight - top - margin));
      if (isRtl) {
        const left = Math.max(margin, Math.min(rect.left, window.innerWidth - 380 - margin));
        setPlace({ top, left, maxHeight });
      } else {
        const right = Math.max(margin, window.innerWidth - rect.right);
        setPlace({ top, right, maxHeight });
      }
    };
    measure();

    const onDown = (e: MouseEvent) => {
      const target = e.target as Node;
      if (root.current?.contains(target) || panelRef.current?.contains(target)) return;
      setOpen(false);
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        e.preventDefault();
        e.stopPropagation();
        setOpen(false);
      }
    };
    window.addEventListener("resize", measure);
    window.addEventListener("scroll", measure, true);
    document.addEventListener("mousedown", onDown);
    document.addEventListener("keydown", onKey, true);
    return () => {
      unsub();
      window.removeEventListener("resize", measure);
      window.removeEventListener("scroll", measure, true);
      document.removeEventListener("mousedown", onDown);
      document.removeEventListener("keydown", onKey, true);
    };
  }, [open, layerId, isRtl]);

  const handleActivate = (n: AppNotification) => {
    markNotificationRead(n.id);
    setOpen(false);
    if (n.target && onSelectTarget) {
      onSelectTarget(n.target);
    }
  };

  return (
    <div className="bell" ref={root}>
      <button
        ref={buttonRef}
        type="button"
        className={`icon-button notification ${open ? "active" : ""}`.trim()}
        aria-label={unread > 0 ? t("notifications.bellNewLabel", { count: unread }) : t("notifications.bellLabel")}
        aria-expanded={open}
        aria-haspopup="dialog"
        data-tip={t("notifications.title")}
        onClick={() => setOpen((o) => !o)}
      >
        <Icon name="bell" />
        {unread > 0 && <span className="bell-dot" aria-hidden="true" />}
      </button>
      {open &&
        createPortal(
          <div
            ref={panelRef}
            className="bell-panel"
            dir={dir}
            role="dialog"
            aria-label={t("notifications.title")}
            style={
              place
                ? {
                    position: "fixed",
                    top: place.top,
                    left: place.left,
                    right: place.right,
                    maxHeight: place.maxHeight,
                  }
                : isRtl
                  ? { position: "fixed", top: 76, left: 24 }
                  : { position: "fixed", top: 76, right: 24 }
            }
          >
            <div className="bell-head">
              <strong>
                {t("notifications.title")}
                {unread > 0 ? ` (${unread})` : ""}
              </strong>
              <div className="bell-head-actions">
                <button type="button" className="link-inline" onClick={() => setPrefsOpen((v) => !v)}>
                  {prefsOpen ? t("ecosystem.common.done") : t("ecosystem.notifications.prefs")}
                </button>
                {unread > 0 && (
                  <button type="button" className="link-inline" onClick={markAllRead}>
                    {t("notifications.markRead")}
                  </button>
                )}
                {items.length > 0 && (
                  <button type="button" className="link-inline" onClick={clearNotifications}>
                    {t("notifications.clearAll")}
                  </button>
                )}
              </div>
            </div>

            {prefsOpen ? (
              <div className="eco-notif-prefs" aria-label={t("ecosystem.notifications.prefs")}>
                <p className="muted small" style={{ margin: 0 }}>{t("ecosystem.notifications.prefsHelp")}</p>
                {ALL_CATEGORIES.map((cat) => (
                  <label key={cat} className="eco-pref-toggle">
                    <span>{categoryLabel(cat)}</span>
                    <input
                      type="checkbox"
                      checked={prefs[cat] !== false}
                      onChange={(e) => setNotificationCategoryEnabled(cat, e.target.checked)}
                    />
                  </label>
                ))}
              </div>
            ) : (
              <>
                <div className="bell-tabs" role="tablist" aria-label={t("notifications.title")}>
                  <button
                    type="button"
                    role="tab"
                    aria-selected={filter === "all"}
                    className={`bell-tab ${filter === "all" ? "is-active" : ""}`.trim()}
                    onClick={() => setFilter("all")}
                  >
                    <span>{t("notifications.tabAll")}</span>
                    <small className="mono">{counts.all}</small>
                  </button>
                  <button
                    type="button"
                    role="tab"
                    aria-selected={filter === "important"}
                    className={`bell-tab ${filter === "important" ? "is-active" : ""}`.trim()}
                    onClick={() => setFilter("important")}
                  >
                    <span>{t("notifications.tabImportant")}</span>
                    <small className="mono">{counts.important}</small>
                  </button>
                  <button
                    type="button"
                    role="tab"
                    aria-selected={filter === "routine"}
                    className={`bell-tab ${filter === "routine" ? "is-active" : ""}`.trim()}
                    onClick={() => setFilter("routine")}
                  >
                    <span>{t("notifications.tabRoutine")}</span>
                    <small className="mono">{counts.routine}</small>
                  </button>
                </div>

                {present.length > 1 && (
                  <div className="eco-cat-bar" role="group" aria-label={t("notifications.title")}>
                    <button
                      type="button"
                      className={`eco-cat-btn ${categoryFilter === "all" ? "is-active" : ""}`.trim()}
                      onClick={() => setCategoryFilter("all")}
                    >
                      {t("ecosystem.common.all")}
                    </button>
                    {present.map((cat) => (
                      <button
                        key={cat}
                        type="button"
                        className={`eco-cat-btn ${categoryFilter === cat ? "is-active" : ""}`.trim()}
                        onClick={() => setCategoryFilter(cat)}
                      >
                        {categoryLabel(cat)}
                      </button>
                    ))}
                  </div>
                )}

                {filteredItems.length === 0 ? (
                  <div className="bell-empty-wrap">
                    <p className="bell-empty">
                      {filter === "important"
                        ? t("notifications.emptyImportant")
                        : filter === "routine"
                          ? t("notifications.emptyRoutine")
                          : t("notifications.emptyAll")}
                    </p>
                    {categoryFilter !== "all" && (
                      <button
                        type="button"
                        className="link-inline"
                        onClick={() => setCategoryFilter("all")}
                      >
                        {t("ecosystem.notifications.clearCategoryFilter")}
                      </button>
                    )}
                  </div>
                ) : (
                  <ul className="bell-list">
                    {filteredItems.map((n) => (
                      <li key={n.id} className={`bell-item bell-${n.tone} ${n.read ? "is-read" : "is-unread"}`.trim()}>
                        <button type="button" className="bell-item-btn" onClick={() => handleActivate(n)}>
                          <span className="bell-tone" aria-hidden="true" />
                          <div className="bell-item-copy">
                            <div className="row" style={{ gap: 6, alignItems: "center", flexWrap: "wrap" }}>
                              <p className="bell-title" style={{ margin: 0 }}>{n.title}</p>
                              <span className={`bell-importance-chip is-${n.importance}`}>
                                {n.importance === "important"
                                  ? t("notifications.importantBadge")
                                  : t("notifications.routineBadge")}
                              </span>
                              <span className="eco-cat-tag">{categoryLabel(n.category)}</span>
                            </div>
                            {n.body && <p className="bell-body">{n.body}</p>}
                            <p className="bell-time">{formatAgo(n.at)}</p>
                          </div>
                          {!n.read && <span className="bell-item-unread" aria-label={t("notifications.unreadLabel")} />}
                        </button>
                      </li>
                    ))}
                  </ul>
                )}
              </>
            )}
          </div>,
          document.body,
        )}
    </div>
  );
}
