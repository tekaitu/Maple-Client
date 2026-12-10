export type FrostTone = 1 | 2 | 3 | 4 | 5;

export interface FrostPixel {
  /** Column index in texels from the pattern origin. */
  x: number;
  /** Row index in texels from the pattern origin. */
  y: number;
  /** Minecraft frost palette index (1 = deep ice, 5 = crisp snow highlight). */
  tone: FrostTone;
  /** True for isolated glint pixels that pulse subtly in stepped ticks. */
  sparkle?: boolean;
}

/** Texel block size in CSS pixels for crisp Minecraft pixel-art edges. */
export const FROST_TEXEL_SIZE = 4;

/**
 * Side border tile (4 cols x 32 rows @ 4px = 16px x 128px repeating vertically).
 * Keeps Minecraft packed-ice & snow frost tight against the outer window edge.
 */
export const SIDE_FROST_COLS = 4;
export const SIDE_FROST_ROWS = 32;
export const SIDE_FROST_MAP: readonly string[] = [
  "432.",
  "3421",
  "321.",
  "21..",
  "432.",
  "5431",
  "432.",
  "32.5",
  "231.",
  "4321",
  "342.",
  "353.",
  "341.",
  "21..",
  "321.",
  "432.",
  "4431",
  "332.",
  "22..",
  "321.",
  "432.",
  "5421",
  "432.",
  "32.4",
  "321.",
  "4321",
  "342.",
  "23..",
  "321.",
  "432.",
  "3421",
  "521.",
];

/**
 * Top/bottom border tile (32 cols x 2 rows @ 4px = 128px x 8px repeating horizontally).
 * Stays strictly along the outermost 8px rim.
 */
export const EDGE_FROST_COLS = 32;
export const EDGE_FROST_ROWS = 2;
export const EDGE_FROST_MAP: readonly string[] = [
  "44323432134432134532234321343214",
  "33.122.1.232.1..331..221..22.1.2",
];

/**
 * Top-left corner frost cluster (12 cols x 12 rows @ 4px = 48px x 48px).
 * Mirrored via CSS transforms for top-right, bottom-left, and bottom-right corners.
 */
export const CORNER_FROST_SIZE = 12;
export const CORNER_FROST_MAP: readonly string[] = [
  "554433224332",
  "544332213221",
  "4432211.21..",
  "43221..5....",
  "3321........",
  "321.........",
  "431.4.......",
  "321.........",
  "32..........",
  "432.........",
  "331.........",
  "432.........",
];

/** Parses an ASCII frost texture grid into crisp integer-aligned pixel cells. */
export function parseFrostGrid(
  rows: readonly string[],
  options: { sparkleRowOffset?: number } = {},
): FrostPixel[] {
  const pixels: FrostPixel[] = [];
  const sparkleOffset = options.sparkleRowOffset ?? 0;

  rows.forEach((row, y) => {
    for (let x = 0; x < row.length; x += 1) {
      const ch = row[x];
      if (ch < "1" || ch > "5") continue;
      const tone = Number(ch) as FrostTone;
      const isolated =
        tone === 5 &&
        (x === 0 || row[x - 1] === ".") &&
        (x === row.length - 1 || row[x + 1] === ".");
      const sparkle = isolated || (tone === 5 && (x + y + sparkleOffset) % 7 === 0);
      pixels.push({ x, y, tone, ...(sparkle ? { sparkle: true } : {}) });
    }
  });

  return pixels;
}

export const SIDE_FROST_PIXELS: readonly FrostPixel[] = parseFrostGrid(SIDE_FROST_MAP);
export const EDGE_FROST_PIXELS: readonly FrostPixel[] = parseFrostGrid(EDGE_FROST_MAP, { sparkleRowOffset: 2 });
export const CORNER_FROST_PIXELS: readonly FrostPixel[] = parseFrostGrid(CORNER_FROST_MAP, { sparkleRowOffset: 1 });
