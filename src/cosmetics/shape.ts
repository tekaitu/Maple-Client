/**
 * The shapes the previews are made of. Everything uses Blockbench's axes, which are also the
 * player's: +x is the player's right, y goes up from the feet, and the player looks towards -z.
 * One unit is one skin pixel, so a player is 32 high.
 */
export type Vec3 = [number, number, number];

/** A turn, a stretch and a move: three rows of the turn, each followed by the move. */
export type Matrix = readonly number[];

export const IDENTITY: Matrix = [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0];

export function multiply(a: Matrix, b: Matrix): Matrix {
  const out: number[] = [];
  for (let row = 0; row < 12; row += 4) {
    for (let column = 0; column < 4; column += 1) {
      out.push(
        a[row] * b[column] + a[row + 1] * b[column + 4] + a[row + 2] * b[column + 8] + (column === 3 ? a[row + 3] : 0),
      );
    }
  }
  return out;
}

export function moved([x, y, z]: Vec3): Matrix {
  return [1, 0, 0, x, 0, 1, 0, y, 0, 0, 1, z];
}

export function scaled([x, y, z]: Vec3): Matrix {
  return [x, 0, 0, 0, 0, y, 0, 0, 0, 0, z, 0];
}

/** Turns around x, then y, then z, as Blockbench does. */
export function turned([x, y, z]: Vec3): Matrix {
  const [sx, cx] = [Math.sin((x * Math.PI) / 180), Math.cos((x * Math.PI) / 180)];
  const [sy, cy] = [Math.sin((y * Math.PI) / 180), Math.cos((y * Math.PI) / 180)];
  const [sz, cz] = [Math.sin((z * Math.PI) / 180), Math.cos((z * Math.PI) / 180)];
  return [
    cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx, 0,
    sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx, 0,
    -sy, cy * sx, cy * cx, 0,
  ];
}

/** Does `matrix` with `origin` as the centre. */
export function around(origin: Vec3, matrix: Matrix): Matrix {
  return multiply(moved(origin), multiply(matrix, moved([-origin[0], -origin[1], -origin[2]])));
}

export function apply(m: Matrix, [x, y, z]: Vec3): Vec3 {
  return [
    m[0] * x + m[1] * y + m[2] * z + m[3],
    m[4] * x + m[5] * y + m[6] * z + m[7],
    m[8] * x + m[9] * y + m[10] * z + m[11],
  ];
}

/** x, y, z, u, v and the direction the surface faces. Three corners in a row make a triangle. */
export const STRIDE = 8;

/** Triangles that share a texture. `u` and `v` go from 0 to 1. */
export interface Piece<T> {
  texture: T;
  corners: Float32Array;
}

export interface Bounds {
  min: Vec3;
  max: Vec3;
}

export function boundsOf(pieces: Iterable<{ corners: Float32Array }>, matrix: Matrix = IDENTITY): Bounds | null {
  const min: Vec3 = [Infinity, Infinity, Infinity];
  const max: Vec3 = [-Infinity, -Infinity, -Infinity];
  for (const { corners } of pieces) {
    for (let i = 0; i < corners.length; i += STRIDE) {
      const point = apply(matrix, [corners[i], corners[i + 1], corners[i + 2]]);
      for (let axis = 0; axis < 3; axis += 1) {
        min[axis] = Math.min(min[axis], point[axis]);
        max[axis] = Math.max(max[axis], point[axis]);
      }
    }
  }
  return min[0] <= max[0] ? { min, max } : null;
}

export function movePiece<T>(piece: Piece<T>, matrix: Matrix): Piece<T> {
  if (matrix === IDENTITY) return piece;
  const from = piece.corners;
  const corners = new Float32Array(from.length);
  for (let i = 0; i < from.length; i += STRIDE) {
    const [x, y, z] = [from[i], from[i + 1], from[i + 2]];
    const [nx, ny, nz] = [from[i + 5], from[i + 6], from[i + 7]];
    for (let row = 0; row < 3; row += 1) {
      const at = row * 4;
      corners[i + row] = matrix[at] * x + matrix[at + 1] * y + matrix[at + 2] * z + matrix[at + 3];
      corners[i + 5 + row] = matrix[at] * nx + matrix[at + 1] * ny + matrix[at + 2] * nz;
    }
    corners[i + 3] = from[i + 3];
    corners[i + 4] = from[i + 4];
  }
  return { texture: piece.texture, corners };
}

/** The rectangle on a texture that a side shows: its upper left corner, then the opposite one. */
export type Area = readonly [number, number, number, number];

export const SIDES = ["north", "east", "south", "west", "up", "down"] as const;
export type Side = (typeof SIDES)[number];

const FACING: Record<Side, Vec3> = {
  north: [0, 0, -1],
  east: [1, 0, 0],
  south: [0, 0, 1],
  west: [-1, 0, 0],
  up: [0, 1, 0],
  down: [0, -1, 0],
};

/** Upper left, upper right, lower right, lower left, as someone in front of the side sees them. */
const CORNERS: Record<Side, ReadonlyArray<Vec3>> = {
  north: [[1, 1, 0], [0, 1, 0], [0, 0, 0], [1, 0, 0]],
  east: [[1, 1, 1], [1, 1, 0], [1, 0, 0], [1, 0, 1]],
  south: [[0, 1, 1], [1, 1, 1], [1, 0, 1], [0, 0, 1]],
  west: [[0, 1, 0], [0, 1, 1], [0, 0, 1], [0, 0, 0]],
  up: [[0, 1, 0], [1, 1, 0], [1, 1, 1], [0, 1, 1]],
  down: [[0, 0, 1], [1, 0, 1], [1, 0, 0], [0, 0, 0]],
};

/** How far the two sides of a flat piece are moved apart. In the same place they would flicker. */
const FLAT = 0.02;

/** The areas of a box whose sides lie next to each other on the texture, as on a player's skin. */
export function unfolded([w, h, d]: Vec3, u: number, v: number, mirrored = false): Record<Side, Area> {
  const front = u + d;
  const back = front + w + d;
  const areas: Record<Side, Area> = {
    east: [u, v + d, u + d, v + d + h],
    north: [front, v + d, front + w, v + d + h],
    west: [front + w, v + d, back, v + d + h],
    south: [back, v + d, back + w, v + d + h],
    up: [front + w, v + d, front, v],
    down: [front + w + w, v, front + w, v + d],
  };
  if (!mirrored) return areas;
  const flip = ([a, b, c, e]: Area): Area => [c, b, a, e];
  return {
    north: flip(areas.north),
    south: flip(areas.south),
    up: flip(areas.up),
    down: flip(areas.down),
    east: flip(areas.west),
    west: flip(areas.east),
  };
}

export interface BoxSide {
  area: Area;
  /** Quarter turns of the texture, the way a clock turns. */
  turns?: number;
}

/** Adds one side of a box to `out`. `unit` is the size that the areas are measured in. */
export function addSide(
  out: number[],
  side: Side,
  from: Vec3,
  to: Vec3,
  { area, turns = 0 }: BoxSide,
  unit: readonly [number, number],
  matrix: Matrix = IDENTITY,
): void {
  const normal = FACING[side];
  let apart = 0;
  for (let axis = 0; axis < 3; axis += 1) {
    if (Math.abs(to[axis] - from[axis]) >= 1e-4) continue;
    // A side without a width shows nothing.
    if (normal[axis] === 0) return;
    apart = FLAT;
  }
  const [nx, ny, nz] = apply([...matrix.slice(0, 3), 0, ...matrix.slice(4, 7), 0, ...matrix.slice(8, 11), 0], normal);
  const corner = (index: number) => {
    const ends = CORNERS[side][index];
    const point = apply(matrix, [
      (ends[0] ? to[0] : from[0]) + normal[0] * apart,
      (ends[1] ? to[1] : from[1]) + normal[1] * apart,
      (ends[2] ? to[2] : from[2]) + normal[2] * apart,
    ]);
    const on = (index + 4 - turns) % 4;
    out.push(...point, area[on === 0 || on === 3 ? 0 : 2] / unit[0], area[on < 2 ? 1 : 3] / unit[1], nx, ny, nz);
  };
  for (const index of [0, 1, 2, 0, 2, 3]) corner(index);
}

export function addBox(out: number[], from: Vec3, to: Vec3, areas: Record<Side, Area>, unit: readonly [number, number]): void {
  for (const side of SIDES) addSide(out, side, from, to, { area: areas[side] }, unit);
}
