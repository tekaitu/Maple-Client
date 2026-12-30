/**
 * A small layout engine for boards of widgets: a fixed number of columns, rows as deep as needed, and gravity.
 *
 * Every layout it returns is settled: nothing overlaps, nothing leaves the board, and nothing floats above a gap in its
 * columns. That holds for whatever goes in, so a damaged or outdated saved layout is repaired just by settling it.
 * It knows nothing about React or about what the widgets are.
 */
export interface GridItem<Id extends string = string> {
  id: Id;
  x: number;
  y: number;
  w: number;
  h: number;
}

export interface SizeRule {
  minW: number;
  minH: number;
  maxW: number;
  maxH: number;
}

export type SizeRules<Id extends string> = (id: Id) => SizeRule;

const clamp = (value: number, min: number, max: number) => Math.min(max, Math.max(min, value));
const whole = (value: number, fallback: number) => (Number.isFinite(value) ? Math.round(value) : fallback);
const sharesColumn = (a: GridItem, b: GridItem) => a.x < b.x + b.w && b.x < a.x + a.w;
const middle = (item: GridItem) => item.y + item.h / 2;

export const overlaps = (a: GridItem, b: GridItem) => sharesColumn(a, b) && a.y < b.y + b.h && b.y < a.y + a.h;

function fit<Id extends string>(item: GridItem<Id>, columns: number, rule: SizeRule): GridItem<Id> {
  const w = clamp(whole(item.w, rule.minW), Math.min(rule.minW, columns), Math.min(rule.maxW, columns));
  const h = clamp(whole(item.h, rule.minH), rule.minH, rule.maxH);
  return { ...item, w, h, x: clamp(whole(item.x, 0), 0, columns - w), y: Math.max(0, Number.isFinite(item.y) ? item.y : 0) };
}

const inOrder = <Id extends string>(items: readonly GridItem<Id>[]) => [...items].sort((a, b) => a.y - b.y || a.x - b.x);

/** Lets the items fall into place one after another. */
function drop<Id extends string>(ordered: readonly GridItem<Id>[]): GridItem<Id>[] {
  const placed: GridItem<Id>[] = [];
  for (const item of ordered) {
    const y = placed.reduce((floor, other) => (sharesColumn(item, other) ? Math.max(floor, other.y + other.h) : floor), 0);
    placed.push({ ...item, y });
  }
  return placed;
}

export class GridEngine<Id extends string> {
  constructor(
    readonly columns: number,
    private readonly rules: SizeRules<Id>,
  ) {}

  settle(items: readonly GridItem<Id>[]): GridItem<Id>[] {
    const seen = new Set<Id>();
    const own = items.filter((item) => !seen.has(item.id) && seen.add(item.id));
    return drop(inOrder(own.map((item) => fit(item, this.columns, this.rules(item.id)))));
  }

  /**
   * Puts an item at a place. It passes a neighbour above or below once its leading edge crosses the neighbour's middle, so
   * small and large widgets change places equally early, and it trades places with one beside it once it covers half of it.
   * `x` and `y` may lie between cells.
   */
  move(items: readonly GridItem<Id>[], id: Id, x: number, y: number): GridItem<Id>[] {
    const own = items.find((item) => item.id === id);
    if (!own) return [...items];
    const moved = fit({ ...own, x, y }, this.columns, this.rules(id));
    if (Math.abs(moved.y - own.y) < own.h / 2) {
      const right = this.beside(items, own, "right");
      if (right && x + own.w > right.x + right.w / 2) return this.trade(items, own, right);
      const left = this.beside(items, own, "left");
      if (left && x < left.x + left.w / 2) return this.trade(items, left, own);
    }
    const others = inOrder(items.filter((item) => item.id !== id));
    const goesBefore = (other: GridItem<Id>) => {
      if (!sharesColumn(own, other)) return middle(moved) <= middle(other);
      return other.y < own.y ? moved.y < middle(other) : moved.y + moved.h <= middle(other);
    };
    const before = others.findIndex((other) => sharesColumn(moved, other) && goesBefore(other));
    const at = before < 0 ? others.length : before;
    return drop([...others.slice(0, at), moved, ...others.slice(at)]);
  }

  /** The item that begins in the same row, wall to wall with this one. */
  private beside(items: readonly GridItem<Id>[], own: GridItem<Id>, side: "left" | "right"): GridItem<Id> | undefined {
    return items.find((item) => item.y === own.y && (side === "right" ? item.x === own.x + own.w : item.x + item.w === own.x));
  }

  private trade(items: readonly GridItem<Id>[], left: GridItem<Id>, right: GridItem<Id>): GridItem<Id>[] {
    return this.settle(
      items.map((item) => (item.id === right.id ? { ...item, x: left.x } : item.id === left.id ? { ...item, x: left.x + right.w } : item)),
    );
  }

  /** One step with the keyboard: past the neighbour in that direction, or a column to the side where nothing is in the way. */
  step(items: readonly GridItem<Id>[], id: Id, direction: "left" | "right" | "up" | "down"): GridItem<Id>[] {
    const own = items.find((item) => item.id === id);
    if (!own) return [...items];
    if (direction === "left" || direction === "right") {
      const next = this.beside(items, own, direction);
      if (next) return direction === "right" ? this.trade(items, own, next) : this.trade(items, next, own);
      return this.move(items, id, own.x + (direction === "right" ? 1 : -1), own.y);
    }
    const neighbours = inOrder(items.filter((item) => item.id !== id && sharesColumn(item, own)));
    const next =
      direction === "up"
        ? neighbours.filter((item) => item.y < own.y).pop()
        : neighbours.find((item) => item.y > own.y);
    if (!next) return [...items];
    return this.move(items, id, own.x, direction === "up" ? middle(next) - 0.5 : middle(next) - own.h + 0.5);
  }

  resize(items: readonly GridItem<Id>[], id: Id, w: number, h: number): GridItem<Id>[] {
    const rule = this.rules(id);
    return drop(
      inOrder(items).map((item) =>
        item.id === id ? fit({ ...item, w: Math.min(w, this.columns - item.x), h }, this.columns, { ...rule, maxW: Math.min(rule.maxW, this.columns - item.x) }) : item,
      ),
    );
  }

  /** Adds an item in the first gap that holds it, or below everything. */
  add(items: readonly GridItem<Id>[], id: Id, size: { w: number; h: number }): GridItem<Id>[] {
    if (items.some((item) => item.id === id)) return [...items];
    const item = fit({ id, x: 0, y: 0, ...size }, this.columns, this.rules(id));
    const rows = this.rows(items);
    for (let y = 0; y <= rows; y += 1) {
      for (let x = 0; x + item.w <= this.columns; x += 1) {
        const spot = { ...item, x, y };
        if (!items.some((other) => overlaps(spot, other))) return this.settle([...items, spot]);
      }
    }
    return this.settle([...items, { ...item, y: rows }]);
  }

  remove(items: readonly GridItem<Id>[], id: Id): GridItem<Id>[] {
    return this.settle(items.filter((item) => item.id !== id));
  }

  rows(items: readonly GridItem<Id>[]): number {
    return items.reduce((bottom, item) => Math.max(bottom, item.y + item.h), 0);
  }
}

export function sameLayout(a: readonly GridItem[], b: readonly GridItem[]): boolean {
  return (
    a.length === b.length &&
    a.every((item) => {
      const other = b.find((candidate) => candidate.id === item.id);
      return other && other.x === item.x && other.y === item.y && other.w === item.w && other.h === item.h;
    })
  );
}
