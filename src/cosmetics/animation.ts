import { expression, type Expression } from "./molang";
import { around, IDENTITY, moved, multiply, scaled, turned, type Matrix, type Vec3 } from "./shape";

export type Channel = "rotation" | "position" | "scale";
type Curve = "linear" | "catmullrom" | "bezier" | "step";

interface Keyframe {
  time: number;
  /** What the value is when the time reaches this point, and what it is right after. */
  before: [Expression, Expression, Expression];
  after: [Expression, Expression, Expression];
  curve: Curve;
  /** For bezier: how far the handles reach, in seconds and in value. */
  left: { time: Vec3; value: Vec3 };
  right: { time: Vec3; value: Vec3 };
}

type Track = Partial<Record<Channel, Keyframe[]>>;

export interface Clip {
  name: string;
  length: number;
  /** `hold` stays at the end, `once` goes back to the start. */
  loop: "loop" | "once" | "hold";
  /** By the group's uuid, or its name where an older file has no uuid. */
  tracks: Map<string, Track>;
}

const CHANNELS: Channel[] = ["rotation", "position", "scale"];
const MAX_KEYFRAMES = 20_000;

type Raw = Record<string, unknown>;
const object = (value: unknown): Raw => (value && typeof value === "object" ? (value as Raw) : {});
const list = (value: unknown): unknown[] => (Array.isArray(value) ? value : []);
const three = (value: unknown, fallback: number): Vec3 => {
  const given = list(value);
  return [0, 1, 2].map((i) => (Number.isFinite(Number(given[i] ?? fallback)) ? Number(given[i] ?? fallback) : fallback)) as Vec3;
};

/**
 * Reads the animations of a Blockbench file. Before format 5 the files count x of moves and x and
 * y of turns the other way round, which `mirrored` puts right.
 */
export function readClips(raw: unknown, mirrored: boolean): Clip[] {
  let left = MAX_KEYFRAMES;
  return list(raw).map((entry): Clip => {
    const clip = object(entry);
    const tracks = new Map<string, Track>();
    let last = 0;
    for (const [id, value] of Object.entries(object(clip.animators))) {
      const animator = object(value);
      const track: Track = {};
      for (const item of list(animator.keyframes)) {
        const frame = object(item);
        const channel = frame.channel as Channel;
        if (!CHANNELS.includes(channel) || (left -= 1) < 0) continue;
        const sign = (axis: number) =>
          mirrored && ((axis === 0 && channel !== "scale") || (axis === 1 && channel === "rotation")) ? -1 : 1;
        const signed = (v: Vec3) => v.map((n, axis) => n * sign(axis)) as Vec3;
        const point = (at: unknown) =>
          (["x", "y", "z"] as const).map((axis, i) => {
            const given = object(at)[axis];
            const value = expression(given ?? (channel === "scale" ? 1 : 0));
            return sign(i) < 0 ? (t: number) => -value(t) : value;
          }) as Keyframe["before"];
        const points = list(frame.data_points);
        const time = Math.max(0, Number(frame.time) || 0);
        last = Math.max(last, time);
        (track[channel] ??= []).push({
          time,
          before: point(points[0]),
          after: point(points[1] ?? points[0]),
          curve: (["catmullrom", "bezier", "step"] as const).find((c) => c === frame.interpolation) ?? "linear",
          left: { time: three(frame.bezier_left_time, -0.1), value: signed(three(frame.bezier_left_value, 0)) },
          right: { time: three(frame.bezier_right_time, 0.1), value: signed(three(frame.bezier_right_value, 0)) },
        });
      }
      for (const channel of CHANNELS) track[channel]?.sort((a, b) => a.time - b.time);
      if (CHANNELS.some((channel) => track[channel])) {
        tracks.set(id, track);
        if (typeof animator.name === "string") tracks.set(`name:${animator.name.toLowerCase()}`, track);
      }
    }
    return {
      name: typeof clip.name === "string" ? clip.name : "",
      length: Number(clip.length) > 0 ? Number(clip.length) : last,
      loop: clip.loop === true || clip.loop === "loop" ? "loop" : clip.loop === "hold" ? "hold" : "once",
      tracks,
    };
  }).filter((clip) => clip.tracks.size > 0);
}

/**
 * The clip a cosmetic shows while its player stands still: the one named for it, else one that
 * repeats, else the first.
 */
export function idleClip(clips: Clip[]): Clip | null {
  const named = (words: RegExp) => clips.find((clip) => words.test(clip.name));
  return named(/idle|stand|rest/i) ?? clips.find((clip) => clip.loop === "loop") ?? named(/float|fly|walk/i) ?? clips[0] ?? null;
}

/** Where in the clip `seconds` falls. A clip that is not made to repeat starts again after a pause. */
export function clipTime(clip: Clip, seconds: number): number {
  if (clip.length <= 0) return 0;
  if (clip.loop === "loop") return seconds % clip.length;
  if (clip.loop === "hold") return Math.min(seconds, clip.length);
  const inTurn = seconds % (clip.length + 1.5);
  return inTurn > clip.length ? 0 : inTurn;
}

function sample(frames: Keyframe[], time: number): Vec3 {
  const at = (read: (axis: number) => number) => [read(0), read(1), read(2)] as Vec3;
  let next = frames.findIndex((frame) => frame.time > time);
  if (next < 0) next = frames.length;
  if (next === 0) return at((axis) => frames[0].before[axis](time));
  const a = frames[next - 1];
  const b = frames[next];
  if (!b || a.curve === "step") return at((axis) => a.after[axis](time));
  const part = (time - a.time) / Math.max(1e-6, b.time - a.time);
  return at((axis) => {
    const [from, to] = [a.after[axis](time), b.before[axis](time)];
    if (a.curve === "bezier" || b.curve === "bezier") return bezier(a, b, axis, from, to, time);
    if (a.curve === "catmullrom" || b.curve === "catmullrom") {
      const p0 = frames[next - 2]?.after[axis](time) ?? from;
      const p3 = frames[next + 1]?.before[axis](time) ?? to;
      return catmullRom(p0, from, to, p3, part);
    }
    return from + (to - from) * part;
  });
}

function catmullRom(p0: number, p1: number, p2: number, p3: number, t: number): number {
  const [v0, v1] = [(p2 - p0) / 2, (p3 - p1) / 2];
  return (2 * p1 - 2 * p2 + v0 + v1) * t ** 3 + (-3 * p1 + 3 * p2 - 2 * v0 - v1) * t ** 2 + v0 * t + p1;
}

function bezier(a: Keyframe, b: Keyframe, axis: number, from: number, to: number, time: number): number {
  const gap = b.time - a.time;
  const out = a.curve === "bezier" ? a.right : null;
  const into = b.curve === "bezier" ? b.left : null;
  const x1 = Math.min(gap, Math.max(0, out?.time[axis] ?? 0));
  const x2 = gap + Math.max(-gap, Math.min(0, into?.time[axis] ?? 0));
  const y1 = from + (out?.value[axis] ?? 0);
  const y2 = to + (into?.value[axis] ?? 0);
  const curve = (p0: number, p1: number, p2: number, p3: number, t: number) =>
    (1 - t) ** 3 * p0 + 3 * (1 - t) ** 2 * t * p1 + 3 * (1 - t) * t ** 2 * p2 + t ** 3 * p3;
  let [low, high] = [0, 1];
  for (let i = 0; i < 24; i += 1) {
    const middle = (low + high) / 2;
    if (curve(0, x1, x2, gap, middle) < time - a.time) low = middle;
    else high = middle;
  }
  return curve(from, y1, y2, to, (low + high) / 2);
}

export interface Bone {
  /** The bone this one hangs on. It always comes earlier in the list. -1 for none. */
  parent: number;
  id: string;
  name: string;
  origin: Vec3;
  rotation: Vec3;
}

/** Where every bone is. Without a clip that is the pose the model was drawn in. */
export function pose(bones: readonly Bone[], clip: Clip | null = null, seconds = 0): Matrix[] {
  const time = clip ? clipTime(clip, seconds) : 0;
  const out: Matrix[] = [];
  for (const bone of bones) {
    const track = clip && (clip.tracks.get(bone.id) ?? clip.tracks.get(`name:${bone.name.toLowerCase()}`));
    const turn = track?.rotation && sample(track.rotation, time);
    const move = track?.position && sample(track.position, time);
    const size = track?.scale && sample(track.scale, time);
    const degrees = turn ? (bone.rotation.map((value, axis) => value + turn[axis]) as Vec3) : bone.rotation;
    let own: Matrix = IDENTITY;
    if (degrees.some((value) => value !== 0) || size) {
      own = around(bone.origin, size ? multiply(turned(degrees), scaled(size)) : turned(degrees));
    }
    if (move) own = multiply(moved(move), own);
    const parent = bone.parent < 0 ? IDENTITY : out[bone.parent];
    out.push(parent === IDENTITY ? own : own === IDENTITY ? parent : multiply(parent, own));
  }
  return out;
}
