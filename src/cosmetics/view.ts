import { STRIDE, type Piece } from "./shape";

/** From where the player is looked at. */
export interface View {
  /** 0 shows the face, 180 the back. */
  turn: number;
  /** Above 0 looks down on the player. */
  tilt: number;
  /** The point in the middle of the picture, in pixels of the player. */
  at: readonly [number, number, number];
  /** How much of the world fits into the picture from top to bottom. */
  height: number;
}

/** x, y, depth and w for the graphics card, u, v, and how light the surface is. */
export const SCREEN_STRIDE = 7;

/** Far enough away that a player keeps their proportions, near enough that depth can be seen. */
const DISTANCE = 130;
const NEAR = 40;
const FAR = 240;

/** Where the light comes from, as the viewer sees it: from above, the left and the front. */
const LIGHT = [-0.36, 0.7, 0.62] as const;

/** Turns a piece into what is seen of it. The light stays with the viewer when the player turns. */
export function project<T>(piece: Piece<T>, view: View, aspect: number): Float32Array {
  const { corners } = piece;
  const out = new Float32Array((corners.length / STRIDE) * SCREEN_STRIDE);
  const [st, ct] = [Math.sin((view.turn * Math.PI) / 180), Math.cos((view.turn * Math.PI) / 180)];
  const [sp, cp] = [Math.sin((view.tilt * Math.PI) / 180), Math.cos((view.tilt * Math.PI) / 180)];
  const zoom = (2 * DISTANCE) / view.height;
  for (let i = 0, o = 0; i < corners.length; i += STRIDE, o += SCREEN_STRIDE) {
    // The viewer stands in front of the face (-z), so right for them is the player's left (-x).
    const x0 = -(corners[i] - view.at[0]);
    const y0 = corners[i + 1] - view.at[1];
    const z0 = -(corners[i + 2] - view.at[2]);
    const x = x0 * ct + z0 * st;
    const z1 = -x0 * st + z0 * ct;
    const y = y0 * cp - z1 * sp;
    const z = y0 * sp + z1 * cp;
    const w = DISTANCE - z;
    out[o] = (x * zoom) / aspect;
    out[o + 1] = y * zoom;
    out[o + 2] = ((FAR + NEAR) * w - 2 * FAR * NEAR) / (FAR - NEAR);
    out[o + 3] = w;
    out[o + 4] = corners[i + 3];
    out[o + 5] = corners[i + 4];

    const [nx0, ny0, nz0] = [-corners[i + 5], corners[i + 6], -corners[i + 7]];
    const nx = nx0 * ct + nz0 * st;
    const nz1 = -nx0 * st + nz0 * ct;
    let ny = ny0 * cp - nz1 * sp;
    let nz = ny0 * sp + nz1 * cp;
    let side = nx;
    // The back of a thin surface is lit like its front.
    if (nz * w + (nx * -x + ny * -y) < 0) {
      side = -nx;
      ny = -ny;
      nz = -nz;
    }
    const length = Math.hypot(side, ny, nz) || 1;
    const lit = Math.max(0, (side * LIGHT[0] + ny * LIGHT[1] + nz * LIGHT[2]) / length);
    out[o + 6] = Math.min(1.06, 0.64 + 0.46 * lit);
  }
  return out;
}

/** The triangles from far to near, for surfaces that let light through. */
export function farToNear(screen: Float32Array): Float32Array {
  const size = SCREEN_STRIDE * 3;
  const order = Array.from({ length: screen.length / size }, (_, i) => i);
  const depth = order.map((i) => screen[i * size + 3] + screen[i * size + 3 + SCREEN_STRIDE] + screen[i * size + 3 + 2 * SCREEN_STRIDE]);
  order.sort((a, b) => depth[b] - depth[a]);
  const out = new Float32Array(screen.length);
  order.forEach((from, to) => out.set(screen.subarray(from * size, (from + 1) * size), to * size));
  return out;
}
