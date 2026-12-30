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

export const CORNER_FROST_PIXELS: readonly FrostPixel[] = parseFrostGrid(CORNER_FROST_MAP, { sparkleRowOffset: 1 });
