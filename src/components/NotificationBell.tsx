import { useEffect, useMemo, useRef, useState } from "react";
import { createPortal } from "react-dom";
import {
  clearNotifications,
  markAllRead,
  markNotificationRead,
  useNotifications,
  type AppNotification,
  type NotificationTarget,
} from "../core/notifications";
import { formatAgo } from "../core/recent";
import { FrontIcon } from "./FrontPrimitives";
import {
  announceFloatingLayer,
  nextFloatingLayerId,
  subscribeFloatingLayer,
} from "../core/floating";

/** The bell in the top bar: an unread indicator and actionable notifications with direct navigation. */
export function NotificationBell({
  onSelectTarget,
}: {
  onSelectTarget?: (target: NotificationTarget) => void;
}) {
  const layerId = useMemo(() => nextFloatingLayerId("bell"), []);
  const items = useNotifications();
  const [open, setOpen] = useState(false);
  const [place, setPlace] = useState<{ top: number; right: number; maxHeight: number } | null>(null);
  const root = useRef<HTMLDivElement>(null);
  const buttonRef = useRef<HTMLButtonElement>(null);
  const panelRef = useRef<HTMLDivElement>(null);
  const unread = items.filter((i) => !i.read).length;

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
      const top = Math.min(Math.max(margin, rect.bottom + 10), Math.max(margin, window.innerHeight - 220));
      const right = Math.max(margin, window.innerWidth - rect.right);
      const maxHeight = Math.max(180, Math.min(440, window.innerHeight - top - margin));
      setPlace({ top, right, maxHeight });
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
  }, [open, layerId]);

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
        aria-label={unread > 0 ? `Notifications, ${unread} new` : "Notifications"}
        aria-expanded={open}
        aria-haspopup="dialog"
        data-tip="Notifications"
        onClick={() => setOpen((o) => !o)}
      >
        <FrontIcon name="bell" size={18} />
        {unread > 0 && <span className="bell-dot" aria-hidden="true" />}
      </button>
      {open &&
        createPortal(
          <div
            ref={panelRef}
            className="bell-panel"
            role="dialog"
            aria-label="Notifications"
            style={
              place
                ? {
                    position: "fixed",
                    top: place.top,
                    right: place.right,
                    maxHeight: place.maxHeight,
                  }
                : { position: "fixed", top: 76, right: 24 }
            }
          >
            <div className="bell-head">
              <strong>
                Notifications
                {unread > 0 ? ` (${unread})` : ""}
              </strong>
              <div className="bell-head-actions">
                {unread > 0 && (
                  <button type="button" className="link-inline" onClick={markAllRead}>
                    Mark read
                  </button>
                )}
                {items.length > 0 && (
                  <button type="button" className="link-inline" onClick={clearNotifications}>
                    Clear all
                  </button>
                )}
              </div>
            </div>
            {items.length === 0 ? (
              <p className="bell-empty">You&apos;re all caught up.</p>
            ) : (
              <ul className="bell-list">
                {items.map((n) => (
                  <li key={n.id} className={`bell-item bell-${n.tone} ${n.read ? "is-read" : "is-unread"}`.trim()}>
                    <button
                      type="button"
                      className="bell-item-btn"
                      onClick={() => handleActivate(n)}
                    >
                      <span className="bell-tone" aria-hidden="true" />
                      <div className="bell-item-copy">
                        <p className="bell-title">{n.title}</p>
                        {n.body && <p className="bell-body">{n.body}</p>}
                        <p className="bell-time">{formatAgo(n.at)}</p>
                      </div>
                      {!n.read && <span className="bell-item-unread" aria-label="Unread" />}
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </div>,
          document.body,
        )}
    </div>
  );
}
