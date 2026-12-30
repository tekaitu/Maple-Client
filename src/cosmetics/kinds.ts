import type { TranslationKey } from "../i18n";
import { boundsOf, IDENTITY, movePiece, moved, multiply, scaled, STRIDE, type Bounds, type Matrix } from "./shape";

/**
 * Every kind of cosmetic Maple has. The ids are the website's categories. To add a kind, add it
 * here: the closet, the previews and the placement on the player all read this list.
 */
export const KINDS = ["cloaks", "wings", "hats", "back_items", "nametags", "pets", "other"] as const;
export type Kind = (typeof KINDS)[number];

type Parts = ReadonlyArray<{ corners: Float32Array }>;
type Measure = (size: readonly [number, number, number], parts: Parts, bounds: Bounds) => number;

export interface KindRules {
  label: TranslationKey;
  /** `cape` draws the texture as Minecraft's cape. `model` draws the .bbmodel. */
  drawn: "cape" | "model";
  /** What the preview turns to, in degrees: 0 shows the player's face, 180 the back. */
  view: number;
  /** Whether a model already sits where this kind belongs. Then it stays exactly as it was made. */
  inPlace: (middle: readonly [number, number, number], bounds: Bounds) => boolean;
  /**
   * What `measure` finds has to be between `min` and `max` pixels. What is a little outside is brought
   * to the nearer of the two; `fit` is for a model that was plainly drawn in another unit.
   */
  size: { measure: Measure; min: number; max: number; fit: number };
  /** Where a model that was made around the origin goes. `inside` is the lowest surface over its middle. */
  seat: (bounds: Bounds, inside: number) => [number, number, number];
}

/** Artists who draw something that stands on the ground start it at 0. */
const stands = (b: Bounds) => Math.abs(b.min[1]) < 0.6;
/** Something worn around the body, such as a belt or boots, has the body inside it. */
const wraps = (b: Bounds) => b.min[0] <= -3.9 && b.max[0] >= 3.9 && b.min[2] <= -1.9 && b.max[2] >= 1.9;

const widest = (size: readonly number[]) => Math.max(...size);
const centre = (b: Bounds, axis: number) => (b.min[axis] + b.max[axis]) / 2;
/** Where the artist's middle is. Something drawn about 0 keeps that, even if one side hangs out further. */
const middle = (b: Bounds, axis: number) => (Math.abs(centre(b, axis)) < 3 ? 0 : centre(b, axis));
const anywhere = { measure: widest, min: 0, max: Infinity, fit: 1 };

/** What touches the back stands off a little, so that it doesn't cut into the jacket. */
const BACK = 2.3;
const ON_THE_HEAD = 32.1;
/** A brim may not get wider than this, however small the crown was drawn. */
const WIDEST_HAT = 18;

export const KIND_RULES: Record<Kind, KindRules> = {
  cloaks: {
    label: "closet.kinds.cloaks",
    drawn: "cape",
    view: 205,
    inPlace: () => true,
    size: anywhere,
    seat: () => [0, 0, 0],
  },
  wings: {
    label: "closet.kinds.wings",
    drawn: "model",
    view: 200,
    inPlace: ([x, y], b) => Math.abs(x) < 6 && y > 8 && y < 34 && b.max[2] > 2 && b.min[2] < 6,
    size: { measure: ([w, h]) => Math.max(w, h), min: 14, max: 38, fit: 26 },
    seat: (b) => [-middle(b, 0), 18.5 - centre(b, 1), BACK - b.min[2]],
  },
  hats: {
    label: "closet.kinds.hats",
    drawn: "model",
    view: 28,
    inPlace: ([x, y, z], b) => Math.abs(x) < 5 && Math.abs(z) < 8 && y > 24 && b.min[1] > 16 && b.min[1] < 38,
    // The head is 8 wide and its second layer 9. What has to go around it is the crown, not the brim.
    size: { measure: crown, min: 9.2, max: 12, fit: 9.2 },
    // The head goes into a hat until it touches the inside. A brim can hang lower than that, but not much.
    seat: (b, inside) => [-middle(b, 0), ON_THE_HEAD - Math.min(inside, b.min[1] + 4), -middle(b, 2)],
  },
  back_items: {
    label: "closet.kinds.backItems",
    drawn: "model",
    view: 208,
    inPlace: ([x, y], b) => Math.abs(x) < 6 && y > 8 && y < 32 && b.max[2] > 2 && b.min[2] < 6,
    size: { measure: widest, min: 6, max: 18, fit: 11.5 },
    seat: (b) => [-middle(b, 0), 18.5 - centre(b, 1), BACK - b.min[2]],
  },
  nametags: {
    label: "closet.kinds.nametags",
    drawn: "model",
    view: 0,
    inPlace: ([x], b) => Math.abs(x) < 6 && b.min[1] >= 31 && b.min[1] < 48,
    size: { measure: ([w]) => w, min: 8, max: 24, fit: 16 },
    seat: (b) => [-middle(b, 0), 34.6 - b.min[1], -centre(b, 2)],
  },
  pets: {
    label: "closet.kinds.pets",
    drawn: "model",
    view: 24,
    // Beside the player, or on a shoulder.
    inPlace: ([x, y]) => Math.abs(x) > 5 && Math.abs(x) < 32 && y < 44,
    size: { measure: widest, min: 5, max: 16, fit: 12 },
    seat: (b) => [Math.min(-12.5, -9 - (b.max[0] - b.min[0]) / 2) - centre(b, 0), stands(b) ? -b.min[1] : 22 - centre(b, 1), 1 - centre(b, 2)],
  },
  other: {
    label: "closet.kinds.other",
    drawn: "model",
    view: 24,
    inPlace: ([x], b) => Math.abs(x) > 6.5 || wraps(b) || (b.min[1] > 6 && b.max[1] > 12),
    size: { measure: widest, min: 6, max: 16, fit: 11 },
    seat: (b) => [Math.min(-13.5, -9 - (b.max[0] - b.min[0]) / 2) - centre(b, 0), stands(b) ? -b.min[1] : 14 - centre(b, 1), -centre(b, 2)],
  },
};

const ALIASES: Record<string, Kind> = {
  cape: "cloaks", capes: "cloaks", cloak: "cloaks", cloaks: "cloaks",
  wing: "wings", wings: "wings", aura: "wings", auras: "wings",
  hat: "hats", hats: "hats", head: "hats", helm: "hats", crown: "hats",
  back: "back_items", back_item: "back_items", back_items: "back_items", backpack: "back_items",
  nametag: "nametags", nametags: "nametags", emblem: "nametags",
  pet: "pets", pets: "pets", companion: "pets", companions: "pets",
};

/** The kind for whatever name the website or an older build gives it. An unknown one is `other`. */
export function kindOf(name: string): Kind {
  return ALIASES[name.trim().toLowerCase().replace(/[\s-]+/g, "_")] ?? "other";
}

/**
 * How a model gets to its place on the player. One that was drawn on the player keeps its size and
 * place to the pixel. A hat that says how Minecraft should put it on a head (`worn`) is worn like
 * that. Any other one that was drawn around the origin is seated where its kind belongs.
 */
export function placement(kind: Kind, parts: Parts, worn: Matrix | null = null): Matrix {
  const rules = KIND_RULES[kind];
  const bounds = boundsOf(parts);
  if (!bounds) return IDENTITY;
  const centres = [centre(bounds, 0), centre(bounds, 1), centre(bounds, 2)] as const;
  if (rules.inPlace(centres, bounds)) return IDENTITY;
  if (kind === "hats" && worn && fitsAHead(parts, worn)) return worn;
  const size = [0, 1, 2].map((axis) => bounds.max[axis] - bounds.min[axis]) as [number, number, number];
  const { measure, min, max, fit } = rules.size;
  const measured = Math.max(measure(size, parts, bounds), 0.5);
  let by = 1;
  if (measured < min / 2 || measured > max * 2) by = fit / measured;
  else if (measured < min) by = min / measured;
  else if (measured > max) by = max / measured;
  if (kind === "hats") by = Math.min(by, Math.max(1, WIDEST_HAT / Math.max(size[0], size[2])));
  const matrix = scaled([by, by, by]);
  const now = parts.map((part) => movePiece({ texture: null, corners: part.corners }, matrix));
  const around = boundsOf(now)!;
  return multiply(moved(rules.seat(around, lowestOver(middle(around, 0), middle(around, 2), now) ?? around.min[1])), matrix);
}

/** Whether what a file says about being worn really puts it on a head. Many files hold leftovers there. */
function fitsAHead(parts: Parts, worn: Matrix): boolean {
  const now = parts.map((part) => movePiece({ texture: null, corners: part.corners }, worn));
  const b = boundsOf(now)!;
  const widths = [b.max[0] - b.min[0], b.max[2] - b.min[2]];
  return Math.abs(centre(b, 0)) < 6 && Math.abs(centre(b, 2)) < 8 && b.min[1] > 18 && b.min[1] < 36 && Math.min(...widths) >= 6 && Math.max(...widths) <= 32;
}

/**
 * How wide a hat is where the head goes in. It is cut at several heights: the brim is the few cuts
 * that are much wider than the others.
 */
function crown(size: readonly [number, number, number], parts: Parts, bounds: Bounds): number {
  const cuts: number[] = [];
  for (let i = 1; i <= 12; i += 1) {
    const width = widthAt(bounds.min[1] + (size[1] * i) / 20, parts);
    if (width > 0) cuts.push(width);
  }
  if (cuts.length === 0) return Math.max(size[0], size[2]);
  cuts.sort((a, b) => a - b);
  const usual = cuts[Math.floor(cuts.length / 2)];
  return Math.max(...cuts.filter((width) => width <= usual * 1.35));
}

/** How wide the model is at a height, between its width and its depth. */
function widthAt(y: number, parts: Parts): number {
  let [x0, x1, z0, z1] = [Infinity, -Infinity, Infinity, -Infinity];
  for (const { corners: c } of parts) {
    for (let i = 0; i < c.length; i += 3 * STRIDE) {
      for (let edge = 0; edge < 3; edge += 1) {
        const a = i + edge * STRIDE;
        const b = i + ((edge + 1) % 3) * STRIDE;
        if (c[a + 1] < y === c[b + 1] < y) continue;
        const share = (y - c[a + 1]) / (c[b + 1] - c[a + 1]);
        const x = c[a] + share * (c[b] - c[a]);
        const z = c[a + 2] + share * (c[b + 2] - c[a + 2]);
        [x0, x1, z0, z1] = [Math.min(x0, x), Math.max(x1, x), Math.min(z0, z), Math.max(z1, z)];
      }
    }
  }
  return x1 > x0 ? Math.sqrt((x1 - x0) * Math.max(z1 - z0, 0)) : 0;
}

/** The height of the lowest surface right above or below a point, or null where there is none. */
function lowestOver(x: number, z: number, parts: Parts): number | null {
  let lowest: number | null = null;
  for (const { corners: c } of parts) {
    for (let i = 0; i < c.length; i += 3 * STRIDE) {
      const [j, k] = [i + STRIDE, i + 2 * STRIDE];
      const area = (c[j] - c[i]) * (c[k + 2] - c[i + 2]) - (c[j + 2] - c[i + 2]) * (c[k] - c[i]);
      if (Math.abs(area) < 1e-6) continue;
      const a = ((c[j] - x) * (c[k + 2] - z) - (c[j + 2] - z) * (c[k] - x)) / area;
      const b = ((c[k] - x) * (c[i + 2] - z) - (c[k + 2] - z) * (c[i] - x)) / area;
      if (a < 0 || b < 0 || a + b > 1) continue;
      const y = a * c[i + 1] + b * c[j + 1] + (1 - a - b) * c[k + 1];
      if (lowest === null || y < lowest) lowest = y;
    }
  }
  return lowest;
}
