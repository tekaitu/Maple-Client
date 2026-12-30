import { describe, expect, it } from "vitest";
import { GridEngine, overlaps, sameLayout, type GridItem } from "../src/core/gridLayout";

const rule = { minW: 2, minH: 2, maxW: 12, maxH: 10 };
const grid = new GridEngine<string>(12, () => rule);
const at = (id: string, x: number, y: number, w: number, h: number): GridItem => ({ id, x, y, w, h });
const place = (items: GridItem[], id: string) => {
  const found = items.find((item) => item.id === id)!;
  return [found.x, found.y];
};
const board = [at("a", 0, 0, 8, 4), at("b", 8, 0, 4, 8), at("c", 0, 4, 8, 6), at("d", 0, 10, 4, 3), at("e", 4, 10, 4, 3)];

function sound(items: GridItem[]) {
  for (const item of items) {
    expect(item.x).toBeGreaterThanOrEqual(0);
    expect(item.x + item.w).toBeLessThanOrEqual(12);
    expect(items.some((other) => other !== item && overlaps(item, other))).toBe(false);
  }
}

describe("grid layout", () => {
  it("repairs a damaged layout: overlaps, wrong sizes, places off the board and doubles", () => {
    const fixed = grid.settle([at("a", 0, 0, 8, 4), at("b", 4, 1, 40, 1), at("c", 99, NaN, 3, NaN), at("a", 0, 0, 2, 2)]);
    expect(fixed.map((item) => item.id).sort()).toEqual(["a", "b", "c"]);
    sound(fixed);
  });

  it("passes a neighbour once the leading edge crosses its middle, however tall the moved widget is", () => {
    expect(place(grid.move(board, "c", 0, 2.1), "c")).toEqual([0, 4]);
    expect(place(grid.move(board, "c", 0, 1.9), "c")).toEqual([0, 0]);
    expect(place(grid.move(board, "a", 0, 2.9), "a")).toEqual([0, 0]);
    expect(place(grid.move(board, "a", 0, 3.1), "a")).toEqual([0, 6]);
  });

  it("trades places with the widget beside it", () => {
    expect(place(grid.move(board, "d", 1, 10), "d")).toEqual([1, 10]);
    const traded = grid.move(board, "d", 2.5, 10);
    expect([place(traded, "d"), place(traded, "e")]).toEqual([[4, 10], [0, 10]]);
    const wide = grid.move(board, "b", 3, 0);
    expect([place(wide, "b"), place(wide, "a")]).toEqual([[0, 0], [4, 0]]);
  });

  it("moves with the keyboard in every direction and stays put at the edge", () => {
    expect(place(grid.step(board, "c", "up"), "c")).toEqual([0, 0]);
    expect(place(grid.step(board, "a", "down"), "a")).toEqual([0, 6]);
    expect(place(grid.step(board, "e", "left"), "e")).toEqual([0, 10]);
    expect(sameLayout(grid.step(board, "a", "up"), board)).toBe(true);
    expect(sameLayout(grid.step(board, "a", "left"), board)).toBe(true);
  });

  it("resizes within the rules and the board, and pushes others down", () => {
    const tall = grid.resize(board, "a", 20, 8);
    expect(tall.find((item) => item.id === "a")).toMatchObject({ w: 12, h: 8 });
    expect(place(tall, "c")[1]).toBeGreaterThanOrEqual(8);
    sound(tall);
    expect(grid.resize(board, "a", 0, 0).find((item) => item.id === "a")).toMatchObject({ w: 2, h: 2 });
  });

  it("puts a widget that comes back into the first gap", () => {
    const without = grid.remove(board, "e");
    expect(place(grid.add(without, "e", { w: 4, h: 3 }), "e")[0]).toBeGreaterThanOrEqual(4);
    expect(grid.add(board, "a", { w: 2, h: 2 })).toHaveLength(5);
  });

  it("stays sound through many random moves", () => {
    let seed = 7;
    const random = () => (seed = (seed * 48271) % 2147483647) / 2147483647;
    let items: GridItem[] = board;
    for (let i = 0; i < 2000; i += 1) {
      const id = "abcde"[Math.floor(random() * 5)];
      items = random() < 0.6 ? grid.move(items, id, random() * 14 - 1, random() * 26 - 1) : grid.resize(items, id, random() * 14, random() * 12);
      expect(items).toHaveLength(5);
      sound(items);
      expect(sameLayout(grid.settle(items), items)).toBe(true);
    }
  });
});
