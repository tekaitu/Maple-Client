import { useCallback, useEffect, useState, type FocusEvent, type PointerEvent } from "react";
import { createPortal } from "react-dom";

interface Tip {
  text: string;
  top: number;
  left?: number;
  right?: number;
}

/**
 * Names for the icons of the minimized menu, beside the icon that is pointed at or focused.
 * One tooltip serves the whole menu: elements ask for it with `data-rail-tip`.
 */
export function useRailTip(enabled: boolean) {
  const [tip, setTip] = useState<Tip | null>(null);
  const hide = useCallback(() => setTip(null), []);
  useEffect(() => {
    if (!enabled) setTip(null);
  }, [enabled]);
  useEffect(() => {
    if (!tip) return;
    const onKey = (event: KeyboardEvent) => event.key === "Escape" && hide();
    window.addEventListener("keydown", onKey);
    window.addEventListener("resize", hide);
    return () => {
      window.removeEventListener("keydown", onKey);
      window.removeEventListener("resize", hide);
    };
  }, [tip, hide]);

  const show = (target: EventTarget) => {
    const row = enabled && target instanceof Element ? target.closest<HTMLElement>("[data-rail-tip]") : null;
    if (!row) return hide();
    const box = row.getBoundingClientRect();
    const rtl = getComputedStyle(row).direction === "rtl";
    setTip({
      text: row.dataset.railTip ?? "",
      top: box.top + box.height / 2,
      ...(rtl ? { right: window.innerWidth - box.left + 14 } : { left: box.right + 14 }),
    });
  };

  return {
    handlers: {
      onPointerOver: (event: PointerEvent) => event.pointerType !== "touch" && show(event.target),
      onPointerLeave: hide,
      onPointerDown: hide,
      onFocus: (event: FocusEvent) => event.target.matches(":focus-visible") && show(event.target),
      onBlur: hide,
    },
    tip:
      tip &&
      createPortal(
        <div className="rail-tip glass" aria-hidden="true" style={{ top: tip.top, left: tip.left, right: tip.right }}>
          {tip.text}
        </div>,
        document.body,
      ),
  };
}
