import type { SkinModel } from "../api/types";
import { addBox, unfolded, type Area, type Side, type Vec3 } from "./shape";

/** One box of the player and where its pixels start on the skin. */
interface Limb {
  from: Vec3;
  size: Vec3;
  base: [number, number];
  /** Where the second layer starts, and how far it stands off. */
  outer: [number, number] | null;
  off: number;
  mirrored?: boolean;
}

/** A slim (Alex) arm is 3 pixels wide; a classic (Steve) arm is 4. */
export function armWidth(model: SkinModel): number {
  return model === "slim" ? 3 : 4;
}

function limbs(model: SkinModel, legacy: boolean): Limb[] {
  const arm = armWidth(model);
  const second = (u: number, v: number): [number, number] | null => (legacy ? null : [u, v]);
  // The second layers reach into each other. A hair's breadth between them keeps them from flickering.
  return [
    { from: [-4, 24, -4], size: [8, 8, 8], base: [0, 0], outer: [32, 0], off: 0.5 },
    { from: [-4, 12, -2], size: [8, 12, 4], base: [16, 16], outer: second(16, 32), off: 0.25 },
    { from: [4, 12, -2], size: [arm, 12, 4], base: [40, 16], outer: second(40, 32), off: 0.246 },
    { from: [-4 - arm, 12, -2], size: [arm, 12, 4], base: legacy ? [40, 16] : [32, 48], outer: second(48, 48), off: 0.246, mirrored: legacy },
    { from: [0, 0, -2], size: [4, 12, 4], base: [0, 16], outer: second(0, 32), off: 0.242 },
    { from: [-4, 0, -2], size: [4, 12, 4], base: legacy ? [0, 16] : [16, 48], outer: second(0, 48), off: 0.238, mirrored: legacy },
  ];
}

/**
 * The player, standing still. A 64 by 32 skin has one arm and one leg, which the other side shows
 * mirrored, and no second layer except the hat.
 */
export function playerCorners(model: SkinModel, legacy: boolean): Float32Array {
  const out: number[] = [];
  const unit: [number, number] = [64, legacy ? 32 : 64];
  const all = limbs(model, legacy);
  const box = ({ from, size, mirrored }: Limb, [u, v]: [number, number], off: number) => {
    const start = from.map((value) => value - off) as Vec3;
    const end = from.map((value, axis) => value + size[axis] + off) as Vec3;
    addBox(out, start, end, unfolded(size, u, v, mirrored), unit);
  };
  for (const limb of all) box(limb, limb.base, 0);
  for (const limb of all) if (limb.outer) box(limb, limb.outer, limb.off);
  return new Float32Array(out);
}

/** Which pixels Minecraft always draws solid, whatever the skin says: the first layer. */
export function solidAreas(legacy: boolean): Area[] {
  const areas: Area[] = [[0, 0, 32, 16], [0, 16, 56, 32]];
  if (!legacy) areas.push([16, 48, 48, 64]);
  return areas;
}

/** The game holds the cape the other way round, so its picture is on the side away from the player. */
const CAPE_SIDES: Record<Side, Area> = {
  north: [12, 1, 22, 17],
  east: [11, 1, 12, 17],
  south: [1, 1, 11, 17],
  west: [0, 1, 1, 17],
  up: [1, 0, 11, 1],
  down: [11, 1, 21, 0],
};

/**
 * Minecraft's cape: 10 by 16 by 1, hanging from the shoulders and leaning away from the legs a
 * little, as it does when the player stands still. `unit` is 64 by 32, or 22 by 17 for a picture
 * that has only the cape on it.
 */
export function capeCorners(unit: readonly [number, number], lean = 6): Float32Array {
  const out: number[] = [];
  addBox(out, [-5, 8, 2.3], [5, 24, 3.3], CAPE_SIDES, unit);
  const [s, c] = [Math.sin((lean * Math.PI) / 180), Math.cos((lean * Math.PI) / 180)];
  for (let i = 0; i < out.length; i += 8) {
    const [y, z, ny, nz] = [out[i + 1] - 24, out[i + 2] - 2.3, out[i + 6], out[i + 7]];
    out[i + 1] = 24 + y * c + z * s;
    out[i + 2] = 2.3 - y * s + z * c;
    out[i + 6] = ny * c + nz * s;
    out[i + 7] = -ny * s + nz * c;
  }
  return new Float32Array(out);
}
