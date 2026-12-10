import test from "node:test";
import assert from "node:assert/strict";
import {
  CORNER_FROST_MAP,
  CORNER_FROST_PIXELS,
  CORNER_FROST_SIZE,
  EDGE_FROST_COLS,
  EDGE_FROST_MAP,
  EDGE_FROST_PIXELS,
  EDGE_FROST_ROWS,
  FROST_TEXEL_SIZE,
  SIDE_FROST_COLS,
  SIDE_FROST_MAP,
  SIDE_FROST_PIXELS,
  SIDE_FROST_ROWS,
  parseFrostGrid,
} from "./frostPixels";

test("frost grids match declared Minecraft texel dimensions and contain only valid tones", () => {
  assert.equal(FROST_TEXEL_SIZE, 4);
  assert.equal(SIDE_FROST_MAP.length, SIDE_FROST_ROWS);
  for (const row of SIDE_FROST_MAP) {
    assert.equal(row.length, SIDE_FROST_COLS);
  }
  assert.equal(EDGE_FROST_MAP.length, EDGE_FROST_ROWS);
  for (const row of EDGE_FROST_MAP) {
    assert.equal(row.length, EDGE_FROST_COLS);
  }
  assert.equal(CORNER_FROST_MAP.length, CORNER_FROST_SIZE);
  for (const row of CORNER_FROST_MAP) {
    assert.equal(row.length, CORNER_FROST_SIZE);
  }

  for (const px of [...SIDE_FROST_PIXELS, ...EDGE_FROST_PIXELS, ...CORNER_FROST_PIXELS]) {
    assert.equal(Number.isInteger(px.x), true);
    assert.equal(Number.isInteger(px.y), true);
    assert.ok(px.tone >= 1 && px.tone <= 5);
  }
});

test("side frost tapers organically inward without forming a flat solid rectangle", () => {
  const countCol = (col: number) => SIDE_FROST_PIXELS.filter((px) => px.x === col).length;
  const outerBorderCount = countCol(0);
  const midCount = countCol(2);
  const innerFlecksCount = countCol(3);
  const sparkleCount = SIDE_FROST_PIXELS.filter((px) => px.sparkle).length;

  assert.equal(outerBorderCount, SIDE_FROST_ROWS);
  assert.ok(midCount > 0 && midCount < outerBorderCount);
  assert.ok(innerFlecksCount > 0 && innerFlecksCount < midCount);
  assert.ok(sparkleCount > 0);
});

test("parseFrostGrid ignores empty cells and marks isolated highlight flecks as sparkles", () => {
  const parsed = parseFrostGrid(["12.", ".5."]);
  assert.deepEqual(parsed, [
    { x: 0, y: 0, tone: 1 },
    { x: 1, y: 0, tone: 2 },
    { x: 1, y: 1, tone: 5, sparkle: true },
  ]);
});
