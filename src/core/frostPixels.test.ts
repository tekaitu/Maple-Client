import test from "node:test";
import assert from "node:assert/strict";
import {
  CORNER_FROST_MAP,
  CORNER_FROST_PIXELS,
  CORNER_FROST_SIZE,
  FROST_TEXEL_SIZE,
  parseFrostGrid,
} from "./frostPixels";

test("frost grids match declared Minecraft texel dimensions and contain only valid tones", () => {
  assert.equal(FROST_TEXEL_SIZE, 4);
  assert.equal(CORNER_FROST_MAP.length, CORNER_FROST_SIZE);
  for (const row of CORNER_FROST_MAP) {
    assert.equal(row.length, CORNER_FROST_SIZE);
  }

  for (const px of CORNER_FROST_PIXELS) {
    assert.equal(Number.isInteger(px.x), true);
    assert.equal(Number.isInteger(px.y), true);
    assert.ok(px.tone >= 1 && px.tone <= 5);
  }
});

test("parseFrostGrid ignores empty cells and marks isolated highlight flecks as sparkles", () => {
  const parsed = parseFrostGrid(["12.", ".5."]);
  assert.deepEqual(parsed, [
    { x: 0, y: 0, tone: 1 },
    { x: 1, y: 0, tone: 2 },
    { x: 1, y: 1, tone: 5, sparkle: true },
  ]);
});
