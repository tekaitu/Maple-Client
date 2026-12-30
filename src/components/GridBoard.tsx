import { useEffect, useRef, useState, type CSSProperties, type KeyboardEvent, type PointerEvent, type ReactNode } from "react";
import type { GridEngine, GridItem } from "../core/gridLayout";
import { useTranslation } from "../i18n";
import { Icon } from "./Icon";

/** Height of one row and the gap between widgets, in pixels. maple-home.css uses the same numbers. */
const ROW = 24;
const GAP = 12;
const PITCH = ROW + GAP;
/** How close to the edge of the view a drag starts to scroll. */
const EDGE = 56;

interface Drag<Id extends string> {
  id: Id;
  kind: "move" | "resize";
  startX: number;
  startY: number;
  startScroll: number;
  dx: number;
  dy: number;
  preview: GridItem<Id>[];
}

function slot(item: GridItem, columns: number): CSSProperties {
  const column = (cells: number) => `calc((100% + ${GAP}px) * ${cells / columns}`;
  return {
    insetInlineStart: `${column(item.x)})`,
    width: `${column(item.w)} - ${GAP}px)`,
    top: item.y * PITCH,
    height: item.h * PITCH - GAP,
  };
}

function scroller(element: HTMLElement | null): HTMLElement | null {
  for (let at = element?.parentElement ?? null; at; at = at.parentElement) {
    const { overflowY } = getComputedStyle(at);
    if (overflowY === "auto" || overflowY === "scroll") return at;
  }
  return null;
}

/**
 * Widgets on a grid. While `editing`, they are moved and resized right where they are, with the pointer or the keyboard;
 * the engine shows where everything will land. Placement is plain CSS, so nothing is measured or listened to otherwise.
 */
export function GridBoard<Id extends string>({
  engine,
  items,
  editing,
  label,
  render,
  onChange,
  onHide,
}: {
  engine: GridEngine<Id>;
  items: readonly GridItem<Id>[];
  editing: boolean;
  label: (id: Id) => string;
  render: (id: Id) => ReactNode;
  onChange: (items: GridItem<Id>[]) => void;
  onHide: (id: Id) => void;
}) {
  const { t, dir } = useTranslation();
  const board = useRef<HTMLDivElement>(null);
  const [drag, setDrag] = useState<Drag<Id> | null>(null);
  const pointer = useRef({ x: 0, y: 0 });
  const [said, setSaid] = useState("");
  const { columns } = engine;

  const follow = (from: Drag<Id>, scroll: HTMLElement | null): Drag<Id> => {
    const base = items.find((item) => item.id === from.id);
    const width = (board.current?.clientWidth ?? 0) + GAP;
    if (!base || width <= GAP) return from;
    const dx = pointer.current.x - from.startX;
    const dy = pointer.current.y - from.startY + (scroll?.scrollTop ?? 0) - from.startScroll;
    const cellsX = (dir === "rtl" ? -dx : dx) / (width / columns);
    const cellsY = dy / PITCH;
    const preview =
      from.kind === "move"
        ? engine.move(items, from.id, base.x + cellsX, base.y + cellsY)
        : engine.resize(items, from.id, base.w + cellsX, base.h + cellsY);
    return { ...from, dx, dy, preview };
  };

  const dragging = drag !== null;
  useEffect(() => {
    if (!dragging) return;
    // Holding a widget at the edge scrolls the page on.
    const scroll = scroller(board.current);
    let frame = requestAnimationFrame(function step() {
      frame = requestAnimationFrame(step);
      if (!scroll) return;
      const view = scroll.getBoundingClientRect();
      const above = pointer.current.y - view.top;
      const below = view.bottom - pointer.current.y;
      const speed = above < EDGE ? -(EDGE - above) / 5 : below < EDGE ? (EDGE - below) / 5 : 0;
      const before = scroll.scrollTop;
      if (speed !== 0) scroll.scrollTop += speed;
      if (scroll.scrollTop !== before) setDrag((now) => now && follow(now, scroll));
    });
    const cancel = (event: globalThis.KeyboardEvent) => {
      if (event.key !== "Escape") return;
      event.preventDefault();
      event.stopPropagation();
      setDrag(null);
    };
    window.addEventListener("keydown", cancel, true);
    return () => {
      cancelAnimationFrame(frame);
      window.removeEventListener("keydown", cancel, true);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [dragging]);

  const start = (event: PointerEvent<HTMLElement>, id: Id, kind: Drag<Id>["kind"]) => {
    if (event.button !== 0 || drag) return;
    event.stopPropagation();
    event.currentTarget.setPointerCapture(event.pointerId);
    pointer.current = { x: event.clientX, y: event.clientY };
    setDrag({
      id,
      kind,
      startX: event.clientX,
      startY: event.clientY,
      startScroll: scroller(board.current)?.scrollTop ?? 0,
      dx: 0,
      dy: 0,
      preview: [...items],
    });
  };
  const handlers = (id: Id, kind: Drag<Id>["kind"]) => ({
    onPointerDown: (event: PointerEvent<HTMLElement>) => start(event, id, kind),
    onPointerMove: (event: PointerEvent<HTMLElement>) => {
      pointer.current = { x: event.clientX, y: event.clientY };
      setDrag((now) => now && follow(now, scroller(board.current)));
    },
    onPointerUp: () => {
      if (drag) onChange(drag.preview);
      setDrag(null);
    },
    onPointerCancel: () => setDrag(null),
  });

  const onKeyDown = (event: KeyboardEvent<HTMLElement>, item: GridItem<Id>) => {
    if (event.key === "Delete" || event.key === "Backspace") {
      event.preventDefault();
      onHide(item.id);
      setSaid(t("launcher.editSaidHidden", { name: label(item.id) }));
      return;
    }
    const arrows = { ArrowLeft: "left", ArrowRight: "right", ArrowUp: "up", ArrowDown: "down" } as const;
    const pressed = arrows[event.key as keyof typeof arrows];
    if (!pressed) return;
    event.preventDefault();
    const forward = dir === "rtl" ? "left" : "right";
    const sideways = pressed === "left" || pressed === "right";
    const next = event.shiftKey
      ? engine.resize(
          items,
          item.id,
          item.w + (sideways ? (pressed === forward ? 1 : -1) : 0),
          item.h + (pressed === "down" ? 1 : pressed === "up" ? -1 : 0),
        )
      : engine.step(items, item.id, sideways ? (pressed === forward ? "right" : "left") : pressed);
    onChange(next);
    const now = next.find((candidate) => candidate.id === item.id) ?? item;
    setSaid(t("launcher.editSaidPlace", { name: label(item.id), column: now.x + 1, row: now.y + 1, width: now.w, height: now.h }));
  };

  const shown = drag?.preview ?? items;
  return (
    <div
      ref={board}
      className={`grid-board ${editing ? "is-editing" : ""} ${drag ? "is-dragging" : ""}`.trim()}
      style={{ height: Math.max(0, engine.rows(shown) * PITCH - GAP) }}
    >
      {drag && shown.flatMap((item) => (item.id === drag.id ? [<div key="target" className="grid-target" style={slot(item, columns)} />] : []))}
      {/* Always in the same order, so that moving a widget never rebuilds it. */}
      {[...shown]
        .sort((a, b) => (a.id < b.id ? -1 : 1))
        .map((item) => {
          const held = drag?.id === item.id ? drag : null;
          const from = held ? items.find((base) => base.id === item.id) ?? item : item;
          const place = slot(from, columns);
          const style: CSSProperties = held
            ? held.kind === "move"
              ? { ...place, transform: `translate(${held.dx}px, ${held.dy}px)` }
              : {
                  ...place,
                  width: `max(160px, ${String(place.width)} + ${dir === "rtl" ? -held.dx : held.dx}px)`,
                  height: Math.max(110, Number(place.height) + held.dy),
                }
            : place;
          return (
            <div key={item.id} className={`grid-item ${held ? "is-held" : ""}`.trim()} data-widget={item.id} style={style}>
              <div className="grid-item__content" {...(editing ? { inert: "" } : {})}>
                {render(item.id)}
              </div>
              {editing && (
                <>
                  <div
                    className="grid-item__grip"
                    tabIndex={0}
                    role="group"
                    aria-roledescription={t("launcher.editWidgetRole")}
                    aria-label={label(item.id)}
                    aria-describedby="grid-board-help"
                    onKeyDown={(event) => onKeyDown(event, item)}
                    {...handlers(item.id, "move")}
                  />
                  <span className="grid-item__name" aria-hidden="true">{label(item.id)}</span>
                  <button
                    type="button"
                    className="grid-item__hide"
                    aria-label={t("launcher.editHide", { name: label(item.id) })}
                    title={t("launcher.editHide", { name: label(item.id) })}
                    onClick={() => onHide(item.id)}
                  >
                    <Icon name="close" size={16} />
                  </button>
                  <span className="grid-item__resize" aria-hidden="true" {...handlers(item.id, "resize")} />
                </>
              )}
            </div>
          );
        })}
      {editing && (
        <>
          <p id="grid-board-help" hidden>{t("launcher.editKeys")}</p>
          <p className="visually-hidden" role="status">{said}</p>
        </>
      )}
    </div>
  );
}
