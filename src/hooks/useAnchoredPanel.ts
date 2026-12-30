import { useEffect, useMemo, useRef, useState, type CSSProperties, type RefObject } from "react";
import { announceFloatingLayer, nextFloatingLayerId, subscribeFloatingLayer } from "../core/floating";
import { useTranslation } from "../i18n";

const GAP = 8;
const MARGIN = 12;

/**
 * A panel that hangs under a button of the top bar: placed beside the button's outer edge, one open at a time, closed by
 * Escape, by a press anywhere else and by another menu. Focus goes in when it opens and back to the button on Escape.
 */
export function useAnchoredPanel(kind: string, open: boolean, anchorRef: RefObject<HTMLElement>, onClose: () => void) {
  const { isRtl } = useTranslation();
  const layerId = useMemo(() => nextFloatingLayerId(kind), [kind]);
  const panel = useRef<HTMLDivElement>(null);
  const [place, setPlace] = useState<{ top: number; side: number } | null>(null);
  const close = useRef(onClose);
  close.current = onClose;

  useEffect(() => {
    if (!open) return;
    announceFloatingLayer(layerId);
    const unsubscribe = subscribeFloatingLayer((other) => {
      if (other !== layerId) close.current();
    });
    const anchor = anchorRef.current;
    const measure = () => {
      const box = anchor?.getBoundingClientRect();
      setPlace({
        top: (box?.bottom || 48) + GAP,
        side: Math.max(MARGIN, box ? (isRtl ? box.left : window.innerWidth - box.right) : MARGIN),
      });
    };
    measure();
    panel.current?.focus({ preventScroll: true });
    const press = (event: MouseEvent) => {
      const target = event.target as Node;
      if (!panel.current?.contains(target) && !anchor?.contains(target)) close.current();
    };
    const key = (event: KeyboardEvent) => {
      if (event.key !== "Escape") return;
      event.preventDefault();
      event.stopPropagation();
      close.current();
      anchor?.focus();
    };
    window.addEventListener("resize", measure);
    document.addEventListener("mousedown", press);
    window.addEventListener("keydown", key, true);
    return () => {
      unsubscribe();
      window.removeEventListener("resize", measure);
      document.removeEventListener("mousedown", press);
      window.removeEventListener("keydown", key, true);
    };
  }, [open, layerId, anchorRef, isRtl]);

  const style: CSSProperties = place
    ? { top: place.top, maxHeight: `calc(100vh - ${place.top + MARGIN}px)`, [isRtl ? "left" : "right"]: place.side }
    : { visibility: "hidden" };
  return { panel, style, layerId };
}
