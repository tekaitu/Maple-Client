import { useEffect, useLayoutEffect, useMemo, useRef, useState, type ReactNode } from "react";
import { createPortal } from "react-dom";
import {
  announceFloatingLayer,
  computeContextMenuPosition,
  nextFloatingLayerId,
  subscribeFloatingLayer,
} from "../core/floating";

export interface ContextMenuItem {
  label: string;
  detail?: string;
  icon?: ReactNode;
  tone?: "default" | "danger";
  disabled?: boolean;
  dividerBefore?: boolean;
  onSelect: () => void;
}

/**
 * Custom right-click menu rendered inside a fixed top-level portal.
 * Automatically flips/clamps within viewport bounds, coordinates with sibling
 * floating menus, and supports Escape + ArrowUp/ArrowDown/Home/End navigation.
 */
export function ContextMenu({
  x,
  y,
  title,
  items,
  preferUp = false,
  onClose,
}: {
  x: number;
  y: number;
  title?: string;
  items: ContextMenuItem[];
  preferUp?: boolean;
  onClose: () => void;
}) {
  const layerId = useMemo(() => nextFloatingLayerId("ctx"), []);
  const menuRef = useRef<HTMLDivElement>(null);
  const width = 248;

  const estimatedHeight = useMemo(() => {
    const titleH = title ? 26 : 0;
    const itemsH = items.reduce((sum, item) => sum + (item.detail ? 44 : 34) + (item.dividerBefore ? 9 : 0), 0);
    return Math.min(360, titleH + itemsH + 14);
  }, [title, items]);

  const [pos, setPos] = useState(() =>
    computeContextMenuPosition({
      x,
      y,
      menuWidth: width,
      menuHeight: estimatedHeight,
      viewportWidth: typeof window !== "undefined" ? window.innerWidth : 1280,
      viewportHeight: typeof window !== "undefined" ? window.innerHeight : 720,
      preferUp,
    }),
  );

  const enabledIndices = useMemo(
    () => items.map((item, idx) => (item.disabled ? -1 : idx)).filter((idx) => idx >= 0),
    [items],
  );
  const [activeIndex, setActiveIndex] = useState<number>(() => enabledIndices[0] ?? -1);

  useEffect(() => {
    announceFloatingLayer(layerId);
    const unsub = subscribeFloatingLayer((opened) => {
      if (opened !== layerId) onClose();
    });
    return unsub;
  }, [layerId, onClose]);

  useLayoutEffect(() => {
    const el = menuRef.current;
    if (!el) return;
    const rect = el.getBoundingClientRect();
    const next = computeContextMenuPosition({
      x,
      y,
      menuWidth: rect.width || width,
      menuHeight: rect.height || estimatedHeight,
      viewportWidth: window.innerWidth,
      viewportHeight: window.innerHeight,
      preferUp,
    });
    setPos(next);
  }, [x, y, width, estimatedHeight, preferUp, items.length]);

  useEffect(() => {
    menuRef.current?.focus();
  }, []);

  useEffect(() => {
    const onResize = () => onClose();
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        event.preventDefault();
        event.stopPropagation();
        onClose();
        return;
      }
      if (enabledIndices.length === 0) return;
      if (event.key === "ArrowDown") {
        event.preventDefault();
        const cur = enabledIndices.indexOf(activeIndex);
        const next = enabledIndices[(cur + 1) % enabledIndices.length];
        setActiveIndex(next);
      } else if (event.key === "ArrowUp") {
        event.preventDefault();
        const cur = enabledIndices.indexOf(activeIndex);
        const next = enabledIndices[(cur - 1 + enabledIndices.length) % enabledIndices.length];
        setActiveIndex(next);
      } else if (event.key === "Home") {
        event.preventDefault();
        setActiveIndex(enabledIndices[0]);
      } else if (event.key === "End") {
        event.preventDefault();
        setActiveIndex(enabledIndices[enabledIndices.length - 1]);
      } else if (event.key === "Enter" && activeIndex >= 0) {
        const picked = items[activeIndex];
        if (picked && !picked.disabled) {
          event.preventDefault();
          onClose();
          picked.onSelect();
        }
      }
    };
    window.addEventListener("resize", onResize);
    window.addEventListener("keydown", onKey, true);
    return () => {
      window.removeEventListener("resize", onResize);
      window.removeEventListener("keydown", onKey, true);
    };
  }, [onClose, enabledIndices, activeIndex, items]);

  return createPortal(
    <>
      <div
        className="ctx-scrim"
        onClick={onClose}
        onContextMenu={(event) => {
          event.preventDefault();
          onClose();
        }}
      />
      <div
        ref={menuRef}
        className="ctx-menu float-menu glass"
        role="menu"
        aria-label={title || "Actions"}
        tabIndex={-1}
        style={{
          left: pos.left,
          top: pos.top,
          width,
          maxHeight: pos.maxHeight,
          overflowY: "auto",
        }}
      >
        {title && <p className="ctx-menu-title">{title}</p>}
        {items.map((item, idx) => (
          <div key={`${item.label}-${idx}`}>
            {item.dividerBefore && <div className="ctx-divider" role="separator" />}
            <button
              type="button"
              role="menuitem"
              disabled={item.disabled}
              className={`ctx-item ${item.tone === "danger" ? "is-danger" : ""} ${idx === activeIndex ? "is-active" : ""}`.trim()}
              onMouseEnter={() => {
                if (!item.disabled) setActiveIndex(idx);
              }}
              onClick={() => {
                if (item.disabled) return;
                onClose();
                item.onSelect();
              }}
            >
              <span className="ctx-item-row">
                {item.icon && (
                  <span className="ctx-item-icon" aria-hidden="true">
                    {item.icon}
                  </span>
                )}
                <span className="ctx-item-label">{item.label}</span>
              </span>
              {item.detail && <small>{item.detail}</small>}
            </button>
          </div>
        ))}
      </div>
    </>,
    document.body,
  );
}
