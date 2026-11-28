import { useEffect } from "react";
import { createPortal } from "react-dom";

export interface ContextMenuItem {
  label: string;
  detail?: string;
  onSelect: () => void;
}

/**
 * A right-click menu drawn by the launcher, not by the browser.
 *
 * It opens at the pointer, flips to stay inside the window, closes on Escape,
 * on a click outside or on a second right-click, and is a `menu` with real
 * `menuitem` buttons so it can be reached and dismissed from the keyboard.
 */
export function ContextMenu({
  x,
  y,
  title,
  items,
  onClose,
}: {
  x: number;
  y: number;
  title: string;
  items: ContextMenuItem[];
  onClose: () => void;
}) {
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") onClose();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onClose]);

  const width = 252;
  const left = Math.max(8, Math.min(x, window.innerWidth - width - 8));
  // Opens upward from the pointer, which is where a footer button lives.
  const bottom = Math.max(8, window.innerHeight - y);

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
      <div className="ctx-menu" role="menu" aria-label={title} style={{ left, bottom, width }}>
        <p className="ctx-menu-title">{title}</p>
        {items.map((item) => (
          <button
            key={item.label}
            type="button"
            role="menuitem"
            className="ctx-item"
            onClick={() => {
              onClose();
              item.onSelect();
            }}
          >
            <span>{item.label}</span>
            {item.detail && <small>{item.detail}</small>}
          </button>
        ))}
      </div>
    </>,
    document.body,
  );
}
