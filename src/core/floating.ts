export interface AnchorRect {
  left: number;
  right: number;
  top: number;
  bottom: number;
  width: number;
}

export interface FloatingBox {
  left: number;
  top: number;
  maxHeight: number;
  placement: "bottom" | "top";
}

export interface ContextMenuBox {
  left: number;
  top: number;
  maxHeight: number;
  placement: "bottom" | "top";
}

function clamp(value: number, min: number, max: number): number {
  if (max <= min) return min;
  return Math.max(min, Math.min(value, max));
}

/**
 * Computes a viewport-clamped position for an anchored floating menu/popover,
 * flipping above the trigger if there isn't enough room below.
 */
export function computeFloatingPosition(opts: {
  anchor: AnchorRect;
  menuWidth: number;
  estimatedHeight: number;
  viewportWidth: number;
  viewportHeight: number;
  align?: "start" | "end";
  gap?: number;
  margin?: number;
  maxMenuHeight?: number;
}): FloatingBox {
  const margin = opts.margin ?? 8;
  const gap = opts.gap ?? 6;
  const maxMenuHeight = opts.maxMenuHeight ?? 320;

  const usableWidth = Math.min(opts.menuWidth, Math.max(120, opts.viewportWidth - margin * 2));
  const rawLeft = opts.align === "end" ? opts.anchor.right - usableWidth : opts.anchor.left;
  const left = clamp(rawLeft, margin, opts.viewportWidth - usableWidth - margin);

  const spaceBelow = opts.viewportHeight - opts.anchor.bottom - margin - gap;
  const spaceAbove = opts.anchor.top - margin - gap;
  const needed = Math.min(opts.estimatedHeight, maxMenuHeight);

  const openAbove = spaceBelow < needed && spaceAbove > spaceBelow;
  const available = openAbove ? spaceAbove : spaceBelow;
  const maxHeight = Math.max(120, Math.min(maxMenuHeight, available));
  const renderedHeight = Math.min(opts.estimatedHeight, maxHeight);

  const rawTop = openAbove ? opts.anchor.top - gap - renderedHeight : opts.anchor.bottom + gap;
  const top = clamp(rawTop, margin, opts.viewportHeight - renderedHeight - margin);

  return {
    left,
    top,
    maxHeight,
    placement: openAbove ? "top" : "bottom",
  };
}

/**
 * Computes a viewport-clamped position for a right-click context menu, flipping
 * horizontally and/or vertically when triggered near any viewport edge.
 */
export function computeContextMenuPosition(opts: {
  x: number;
  y: number;
  menuWidth: number;
  menuHeight: number;
  viewportWidth: number;
  viewportHeight: number;
  margin?: number;
  preferUp?: boolean;
}): ContextMenuBox {
  const margin = opts.margin ?? 8;
  const safeWidth = Math.min(opts.menuWidth, Math.max(160, opts.viewportWidth - margin * 2));
  const maxHeight = Math.max(120, opts.viewportHeight - margin * 2);
  const safeHeight = Math.min(opts.menuHeight, maxHeight);

  const fitsRight = opts.x + safeWidth <= opts.viewportWidth - margin;
  const rawLeft = fitsRight ? opts.x : opts.x - safeWidth;
  const left = clamp(rawLeft, margin, opts.viewportWidth - safeWidth - margin);

  const spaceBelow = opts.viewportHeight - opts.y - margin;
  const spaceAbove = opts.y - margin;
  const openAbove = opts.preferUp
    ? spaceAbove >= safeHeight || spaceAbove > spaceBelow
    : spaceBelow < safeHeight && spaceAbove > spaceBelow;

  const rawTop = openAbove ? opts.y - safeHeight : opts.y;
  const top = clamp(rawTop, margin, opts.viewportHeight - safeHeight - margin);

  return {
    left,
    top,
    maxHeight,
    placement: openAbove ? "top" : "bottom",
  };
}

type FloatingListener = (openedLayerId: string) => void;
const floatingListeners = new Set<FloatingListener>();
let floatingSeq = 0;

export function nextFloatingLayerId(prefix = "floating"): string {
  floatingSeq += 1;
  return `${prefix}:${floatingSeq}`;
}

export function announceFloatingLayer(layerId: string): void {
  for (const listener of floatingListeners) {
    try {
      listener(layerId);
    } catch {
      /* ignore individual listener errors */
    }
  }
}

export function subscribeFloatingLayer(listener: FloatingListener): () => void {
  floatingListeners.add(listener);
  return () => {
    floatingListeners.delete(listener);
  };
}
