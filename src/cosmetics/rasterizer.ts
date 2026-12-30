import { SCREEN_STRIDE } from "./view";

export interface Pixels {
  width: number;
  height: number;
  /** Red, green, blue and how solid each pixel is. */
  data: Uint8ClampedArray;
}

/**
 * Draws without a graphics card, with the same result as `webgl.ts`. The launcher uses it on Linux
 * and wherever there is no graphics card, and the tests look at what it draws. `screen` comes from `project`.
 */
export class Rasterizer {
  readonly picture: Pixels;
  private readonly depth: Float32Array;

  constructor(width: number, height: number, data = new Uint8ClampedArray(width * height * 4)) {
    this.picture = { width, height, data };
    this.depth = new Float32Array(width * height).fill(Infinity);
  }

  /** Makes room for the next picture. */
  clear(): void {
    this.picture.data.fill(0);
    this.depth.fill(Infinity);
  }

  /** `solid` draws the pixels that hide what is behind them, `glass` the rest. */
  draw(screen: Float32Array, texture: Pixels, pass: "solid" | "glass"): void {
    for (let i = 0; i < screen.length; i += SCREEN_STRIDE * 3) this.triangle(screen, i, texture, pass);
  }

  private triangle(s: Float32Array, at: number, texture: Pixels, pass: "solid" | "glass"): void {
    const { width, height, data } = this.picture;
    const [a, b, c] = [at, at + SCREEN_STRIDE, at + 2 * SCREEN_STRIDE];
    const x = (i: number) => ((s[i] / s[i + 3] + 1) / 2) * width;
    const y = (i: number) => ((1 - s[i + 1] / s[i + 3]) / 2) * height;
    const [ax, ay, bx, by, cx, cy] = [x(a), y(a), x(b), y(b), x(c), y(c)];
    const area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
    if (Math.abs(area) < 1e-9) return;
    const [x0, x1] = [Math.max(0, Math.floor(Math.min(ax, bx, cx))), Math.min(width - 1, Math.ceil(Math.max(ax, bx, cx)))];
    const [y0, y1] = [Math.max(0, Math.floor(Math.min(ay, by, cy))), Math.min(height - 1, Math.ceil(Math.max(ay, by, cy)))];
    const { depth } = this;
    const [tw, th, from] = [texture.width, texture.height, texture.data];
    const [ia, ib, ic] = [1 / s[a + 3], 1 / s[b + 3], 1 / s[c + 3]];
    // Everything below changes evenly along a row, so it is worked out once and then only added up.
    const [stepA, stepB] = [(by - cy) / area, (cy - ay) / area];
    const across = (va: number, vb: number, vc: number) => va * stepA + vb * stepB - vc * (stepA + stepB);
    const [ua, ub, uc] = [s[a + 4] * tw * ia, s[b + 4] * tw * ib, s[c + 4] * tw * ic];
    const [va, vb, vc] = [s[a + 5] * th * ia, s[b + 5] * th * ib, s[c + 5] * th * ic];
    const [stepI, stepU, stepV] = [across(ia, ib, ic), across(ua, ub, uc), across(va, vb, vc)];
    // A side is flat, so its light is the same everywhere on it.
    const light = (s[a + 6] + s[b + 6] + s[c + 6]) / 3;
    const wantsSolid = pass === "solid";
    for (let py = y0; py <= y1; py += 1) {
      const [mx, my] = [x0 + 0.5, py + 0.5];
      let wa = ((bx - mx) * (cy - my) - (by - my) * (cx - mx)) / area;
      let wb = ((cx - mx) * (ay - my) - (cy - my) * (ax - mx)) / area;
      const wc = 1 - wa - wb;
      let i = wa * ia + wb * ib + wc * ic;
      let u = wa * ua + wb * ub + wc * uc;
      let v = wa * va + wb * vb + wc * vc;
      let to = py * width + x0;
      for (let px = x0; px <= x1; px += 1, to += 1, wa += stepA, wb += stepB, i += stepI, u += stepU, v += stepV) {
        if (wa < 0 || wb < 0 || wa + wb > 1) continue;
        const w = 1 / i;
        // Where two surfaces meet, the first one stays.
        if (w >= depth[to] - 0.0005) continue;
        const tx = u * w;
        const ty = v * w;
        const x = tx <= 0 ? 0 : tx >= tw ? tw - 1 : tx | 0;
        const y = ty <= 0 ? 0 : ty >= th ? th - 1 : ty | 0;
        const at = (y * tw + x) * 4;
        const opaque = from[at + 3];
        const solid = opaque >= SOLID * 255;
        if (opaque < 8 || solid !== wantsSolid) continue;
        const o = to * 4;
        if (solid) {
          data[o] = from[at] * light;
          data[o + 1] = from[at + 1] * light;
          data[o + 2] = from[at + 2] * light;
          data[o + 3] = 255;
          depth[to] = w;
          continue;
        }
        const alpha = opaque / 255;
        const under = (data[o + 3] / 255) * (1 - alpha);
        const total = alpha + under;
        for (let k = 0; k < 3; k += 1) data[o + k] = (from[at + k] * light * alpha + data[o + k] * under) / total;
        data[o + 3] = total * 255;
      }
    }
  }
}

export const SOLID = 0.97;
