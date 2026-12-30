import type { MapleCosmeticAnimation } from "../api/types";

export const MAX_FRAMES = 128;

/** How a cape's texture is divided into frames, and when each one shows. */
export interface CapeFrames {
  /** The size of one frame, in pixels. */
  width: number;
  height: number;
  columns: number;
  rows: number;
  /** The frames in the order they play, each with the time it ends at. */
  steps: ReadonlyArray<{ frame: number; until: number }>;
  loops: boolean;
}

/** Sizes a cape can have: 64 by 32 and its multiples, 22 by 17 and its multiples, or a square with the cape in its upper half. */
function isCape(width: number, height: number): boolean {
  return width >= 22 && height >= 17 && (width === height * 2 || width * 17 === height * 22 || width === height);
}

/** The size that Minecraft's cape areas are measured in, for a frame of this shape. */
export function capeUnit(width: number, height: number): [number, number] {
  if (width * 17 === height * 22) return [22, 17];
  return width === height ? [64, 64] : [64, 32];
}

const positive = (value: unknown): number | null => (Number.isFinite(Number(value)) && Number(value) > 0 ? Number(value) : null);

/**
 * Works out the frames of a cape texture of `width` by `height` pixels. Throws where the picture
 * can't be a cape, instead of stretching it to fit.
 */
export function capeFrames(width: number, height: number, animation?: MapleCosmeticAnimation | null): CapeFrames {
  const count = Math.round(positive(animation?.frameCount) ?? 1);
  if (!animation || count <= 1) {
    if (isCape(width, height)) return { width, height, columns: 1, rows: 1, steps: [{ frame: 0, until: 1 }], loops: false };
    // A sheet that lost its description still shows its first frame in the right shape.
    if (height > width / 2 && height % (width / 2) === 0 && height / (width / 2) <= MAX_FRAMES) {
      return { width, height: width / 2, columns: 1, rows: height / (width / 2), steps: [{ frame: 0, until: 1 }], loops: false };
    }
    throw new Error(`A cape can't be ${width} by ${height} pixels.`);
  }
  if (count > MAX_FRAMES) throw new Error("The cape has too many frames.");

  const layout = String(animation.layout ?? "vertical").toLowerCase();
  const columns = layout === "horizontal" ? count : layout === "grid" ? Math.round(positive(animation.columns) ?? 1) : 1;
  const rows = layout === "horizontal" ? 1 : layout === "grid" ? Math.round(positive(animation.rows) ?? Math.ceil(count / columns)) : count;
  const frame = { width: width / columns, height: height / rows };
  if (columns * rows < count || !Number.isInteger(frame.width) || !Number.isInteger(frame.height) || !isCape(frame.width, frame.height)) {
    throw new Error("The cape's frames don't fit its picture.");
  }

  const every = positive(animation.frameTimeMs) ?? 1000 / (positive(animation.fps) ?? 10);
  const delays = Array.isArray(animation.frameDelaysMs) && animation.frameDelaysMs.length === count ? animation.frameDelaysMs : null;
  let until = 0;
  const steps = order(count, animation).map((index) => {
    until += Math.min(5000, Math.max(16, positive(delays?.[index]) ?? every));
    return { frame: index, until };
  });
  return { ...frame, columns, rows, steps, loops: animation.loop !== false };
}

function order(count: number, animation: MapleCosmeticAnimation): number[] {
  const given = (animation.frames ?? []).filter((i) => Number.isInteger(i) && i >= 0 && i < count).slice(0, 512);
  if (given.length > 0) return given;
  const all = Array.from({ length: count }, (_, i) => i);
  const way = String(animation.playbackOrder ?? "").toLowerCase().replace("-", "_");
  if (way === "reverse") return all.reverse();
  if (way === "ping_pong" || way === "pingpong") return [...all, ...all.slice(1, -1).reverse()];
  return all;
}

/** Which frame shows after this many milliseconds, and how long it still stays. */
export function frameAt({ steps, loops }: CapeFrames, ms: number): { frame: number; left: number } {
  const total = steps[steps.length - 1].until;
  if (!loops && ms >= total) return { frame: steps[steps.length - 1].frame, left: Infinity };
  const at = ms % total;
  const step = steps.find((it) => at < it.until) ?? steps[0];
  return { frame: step.frame, left: steps.length > 1 ? step.until - at : Infinity };
}
