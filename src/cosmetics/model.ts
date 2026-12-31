import { readClips, type Bone, type Clip } from "./animation";
import type { MapleRuntimeCosmeticInterpretation } from "../api/types";
import { addSide, apply, around, IDENTITY, moved, multiply, scaled, SIDES, STRIDE, turned, unfolded, type Area, type BoxSide, type Matrix, type Side, type Vec3 } from "./shape";

const MAX_BYTES = 8 * 1024 * 1024;
const MAX_ELEMENTS = 2048;
const MAX_GROUPS = 512;
const MAX_TEXTURES = 16;
const MAX_CORNERS = 300_000;
const MAX_PLACE = 256;

export interface ModelTexture {
  /** A PNG as a data address, stored in the model. */
  source: string;
  /** The size that the model's areas on it are measured in. */
  unit: [number, number];
  /** How long a frame of a moving texture stays, in milliseconds. */
  frameMs: number;
}

export interface ModelPart {
  bone: number;
  /** Index into `textures`, or -1 for a part without one. */
  texture: number;
  corners: Float32Array;
}

export interface Model {
  bones: Bone[];
  parts: ModelPart[];
  textures: ModelTexture[];
  clips: Clip[];
  /** How the file says that Minecraft puts it on a head, or null. */
  worn: Matrix | null;
  /** Authored attachment transform from a validated Maple runtime package. */
  runtimeTransform?: Matrix;
}

type Raw = Record<string, unknown>;
const isObject = (value: unknown): value is Raw => Boolean(value) && typeof value === "object" && !Array.isArray(value);
const objects = (value: unknown): Raw[] => (Array.isArray(value) ? value.filter(isObject) : []);
const text = (value: unknown): string => (typeof value === "string" ? value : "");
/** Blockbench writes some numbers as text. */
const number = (value: unknown, fallback = 0): number => {
  const read = typeof value === "string" && value.trim() !== "" ? Number(value) : value;
  return typeof read === "number" && Number.isFinite(read) ? read : fallback;
};
const point = (value: unknown): Vec3 => {
  const given = Array.isArray(value) ? value : [];
  return [0, 1, 2].map((i) => Math.min(MAX_PLACE, Math.max(-MAX_PLACE, number(given[i])))) as Vec3;
};
const shown = (item: Raw) => item.visibility !== false && item.export !== false;

/** Reads a Blockbench project file of version 4 or 5: cubes, meshes, groups, textures and animations. */
export function readModel(json: string): Model {
  if (json.length > MAX_BYTES) throw new Error("The model is larger than 8 MB.");
  let root: unknown;
  try {
    root = JSON.parse(json);
  } catch {
    throw new Error("This is not a Blockbench model.");
  }
  if (!isObject(root) || !Array.isArray(root.elements)) throw new Error("This is not a Blockbench model.");
  const meta = isObject(root.meta) ? root.meta : {};
  const elements = objects(root.elements);
  if (elements.length > MAX_ELEMENTS) throw new Error(`The model has ${elements.length} pieces.`);

  const { textures, find, fallback } = readTextures(root, meta);
  const bones: Bone[] = [{ parent: -1, id: "", name: "", origin: [0, 0, 0], rotation: [0, 0, 0] }];
  const shapes = new Map<string, number[]>();
  const waiting = new Map<string, Raw>();
  elements.forEach((element, index) => waiting.set(text(element.uuid) || `#${index}`, element));

  const standIn = playersIn(elements);
  // Blockbench's block and item models stand around the middle of a block, not around 0.
  const shift: Vec3 = meta.model_format === "java_block" ? [-8, 0, -8] : [0, 0, 0];

  let count = 0;
  const add = (id: string, bone: number, visible: boolean) => {
    const element = waiting.get(id);
    if (!element) return;
    waiting.delete(id);
    if (standIn.has(element)) return;
    if (!visible || !shown(element)) return;
    const into = (texture: number) => {
      const key = `${bone}/${texture}`;
      let corners = shapes.get(key);
      if (!corners) shapes.set(key, (corners = []));
      return corners;
    };
    const which = (value: unknown) => {
      // Blockbench writes null for a side that is switched off, and false for one without a texture.
      if (value === null) return null;
      const index = value === undefined ? fallback : find(value);
      return index >= 0 ? index : fallback;
    };
    const unit = (texture: number) => textures[texture]?.unit ?? [16, 16];
    const before = count;
    if (element.type === undefined || element.type === "cube") {
      count += addCube(element, meta.box_uv === true, into, which, unit);
    } else if (element.type === "mesh") {
      count += addMesh(element, into, which, unit);
    }
    if (count > MAX_CORNERS && count > before) throw new Error("The model has too many surfaces.");
  };

  // Since version 5 the outline only refers to the groups.
  const groups = new Map(objects(root.groups).map((group) => [text(group.uuid), group]));
  const walk = (nodes: unknown, bone: number, visible: boolean) => {
    for (const node of Array.isArray(nodes) ? nodes : []) {
      if (typeof node === "string") {
        add(node, bone, visible);
      } else if (isObject(node)) {
        if (bones.length > MAX_GROUPS) throw new Error("The model has too many groups.");
        const group = groups.get(text(node.uuid)) ?? node;
        bones.push({
          parent: bone,
          id: text(node.uuid) || text(group.uuid),
          name: text(group.name),
          origin: point(group.origin),
          rotation: point(group.rotation),
        });
        walk(node.children, bones.length - 1, visible && shown(group));
      }
    }
  };
  walk(root.outliner, 0, true);
  // Whatever the outline leaves out.
  for (const id of [...waiting.keys()]) add(id, 0, true);

  const parts = [...shapes].map(([key, corners]): ModelPart => {
    const [bone, texture] = key.split("/").map(Number);
    for (let i = 0; i < corners.length; i += STRIDE) for (let axis = 0; axis < 3; axis += 1) corners[i + axis] += shift[axis];
    return { bone, texture, corners: new Float32Array(corners) };
  });
  if (parts.length === 0) throw new Error("The model shows nothing.");
  for (const bone of bones) bone.origin = bone.origin.map((value, axis) => value + shift[axis]) as Vec3;
  const version = Number.parseFloat(text(meta.format_version)) || 4;
  return { bones, parts, textures, clips: readClips(root.animations, version < 5), worn: meta.model_format === "java_block" ? wornOnHead(root) : null };
}

/** Converts Maple-UI's parsed result into the Closet's viewport coordinate space. */
export function runtimeInterpretationToPreview(parsed: MapleRuntimeCosmeticInterpretation): Model {
  if (!parsed || parsed.ok !== true || !Array.isArray(parsed.parts) || parsed.parts.length < 1 || parsed.parts.length > 32) {
    throw new Error("Maple-UI returned an invalid runtime model.");
  }
  const textureSize = parsed.texture;
  if (!textureSize || !Number.isInteger(textureSize.width) || !Number.isInteger(textureSize.height) ||
    textureSize.width < 1 || textureSize.height < 1 || textureSize.width > 16384 || textureSize.height > 16384) {
    throw new Error("Maple-UI returned invalid texture dimensions.");
  }
  const pivots: Record<string, Vec3> = {
    head: [0, 0, 0], body: [0, 0, 0], right_arm: [-5, 2, 0], left_arm: [5, 2, 0], right_leg: [-1.9, 12, 0], left_leg: [1.9, 12, 0],
  };
  let total = 0;
  const parts = parsed.parts.map((entry): ModelPart => {
    if (!pivots[entry.bone]) throw new Error("Maple-UI returned an unsupported preview bone.");
    // Runtime package v1 is a static attachment in both the native runtime and Minecraft layer.
    // Maple-UI preserves these legacy part-motion labels in its geometry result, but packaged
    // rendering does not execute them, so the launcher preview must not reject those packages.
    if (!["still", "cape", "pet", "right_wing", "left_wing"].includes(entry.motion)) {
      throw new Error("Maple-UI returned an unsupported package motion.");
    }
    if (!Array.isArray(entry.corners) || entry.corners.length === 0 || entry.corners.length % STRIDE !== 0) {
      throw new Error("The compiled model has incomplete geometry.");
    }
    total += entry.corners.length;
    if (total > MAX_CORNERS) throw new Error("The compiled model has too many vertices.");
    const pivot = pivots[entry.bone];
    const corners = new Float32Array(entry.corners.length);
    for (let i = 0; i < entry.corners.length; i += STRIDE) {
      // Maple's shared geometry is in Minecraft model blocks, x-left/y-down. The web preview
      // uses player pixels, x-right/y-up, so restore the player-space coordinates once here.
      const x = entry.corners[i];
      const y = entry.corners[i + 1];
      const z = entry.corners[i + 2];
      const u = entry.corners[i + 3];
      const v = entry.corners[i + 4];
      const nx = entry.corners[i + 5];
      const ny = entry.corners[i + 6];
      const nz = entry.corners[i + 7];
      if (![x, y, z, u, v, nx, ny, nz].every(Number.isFinite)) throw new Error("Maple-UI returned invalid geometry.");
      corners[i] = -(x * 16 + pivot[0]);
      corners[i + 1] = 24 - (y * 16 + pivot[1]);
      corners[i + 2] = z * 16 + pivot[2];
      corners[i + 3] = u;
      corners[i + 4] = v;
      corners[i + 5] = -nx;
      corners[i + 6] = -ny;
      corners[i + 7] = nz;
    }
    return {bone: 0, texture: 0, corners};
  });
  if (!isObject(parsed.preserved)) throw new Error("Maple-UI did not retain runtime hierarchy metadata.");
  const {pivot, position, rotationDegrees, scale} = parsed.attachment;
  const runtimeTransform = multiply(moved(position), around(pivot, multiply(turned(rotationDegrees), scaled(scale))));
  return {
    bones: [{parent: -1, id: "", name: "", origin: [0, 0, 0], rotation: [0, 0, 0]}],
    parts,
    textures: [{source: "", unit: [textureSize.width, textureSize.height], frameMs: 0}],
    clips: [],
    worn: null,
    runtimeTransform,
  };
}

/**
 * Block and item models can say how they are shown on a head. The game shrinks an item there to
 * five eighths and holds its middle in the middle of the head; the rest is up to the artist.
 */
function wornOnHead(root: Raw): Matrix | null {
  const head = isObject(root.display) ? root.display.head : null;
  if (!isObject(head) || !["translation", "rotation", "scale"].some((key) => Array.isArray(head[key]))) return null;
  const [x, y, z] = point(head.rotation);
  const within = (values: Vec3, most: number) => values.map((value) => Math.min(most, Math.max(-most, value))) as Vec3;
  const size = Array.isArray(head.scale) ? within(point(head.scale), 4) : ([1, 1, 1] as Vec3);
  return [
    moved([0, 28, 0]),
    scaled([0.625, 0.625, 0.625]),
    moved(within(point(head.translation), 80)),
    turned([x, 0, 0]),
    turned([0, y, 0]),
    turned([0, 0, z]),
    scaled(size),
    // The model already stands around the middle of the block, except for its height.
    moved([0, -8, 0]),
  ].reduce(multiply);
}

/** The lowest and highest corner of the player's head, body, arms and legs. Slim arms are 3 wide. */
const PLAYER_BOXES: ReadonlyArray<readonly [Vec3, Vec3]> = [
  [[-4, 24, -4], [4, 32, 4]],
  [[-4, 12, -2], [4, 24, 2]],
  [[4, 12, -2], [8, 24, 2]],
  [[-8, 12, -2], [-4, 24, 2]],
  [[4, 12, -2], [7, 24, 2]],
  [[-7, 12, -2], [-4, 24, 2]],
  [[0, 0, -2], [4, 12, 2]],
  [[-4, 0, -2], [0, 12, 2]],
];

/**
 * Artists often leave the grey player that they fitted the cosmetic on in the file. It is found by
 * its exact size and place, and it takes most of a player to count, so that a box which happens to
 * look like one arm stays.
 */
function playersIn(elements: Raw[]): Set<Raw> {
  const near = (a: Vec3, b: Vec3) => a.every((value, axis) => Math.abs(value - b[axis]) < 0.3);
  const found = elements.filter((element) => {
    if ((element.type !== undefined && element.type !== "cube") || point(element.rotation).some((value) => value !== 0)) return false;
    const [from, to] = [point(element.from), point(element.to)];
    return PLAYER_BOXES.some(([low, high]) => near(from, low) && near(to, high));
  });
  return new Set(found.length >= 5 && found.length < elements.length ? found : []);
}

function readTextures(root: Raw, meta: Raw) {
  const raw = objects(root.textures).slice(0, MAX_TEXTURES);
  const resolution = isObject(root.resolution) ? root.resolution : {};
  const size = (value: unknown, or: number) => (number(value) >= 1 && number(value) <= 16384 ? number(value) : or);
  const common: [number, number] = [size(resolution.width, 64), size(resolution.height, 64)];
  // Generic models have a size for each texture. Elsewhere the one of the project counts.
  const own = meta.model_format === "free";
  const textures = raw.map((texture): ModelTexture => {
    const source = text(texture.source);
    return {
      source: /^data:image\/png;base64,/i.test(source) ? source : "",
      unit: own ? [size(texture.uv_width, common[0]), size(texture.uv_height, common[1])] : common,
      // Counted in the game's ticks, of which there are 20 in a second.
      frameMs: Math.min(100, Math.max(1, number(texture.frame_time, 1))) * 50,
    };
  });
  const find = (value: unknown): number => {
    if (typeof value === "number") return Number.isInteger(value) && value < textures.length ? value : -1;
    if (typeof value !== "string" || value === "") return -1;
    const named = raw.findIndex((texture) => texture.uuid === value);
    return named >= 0 ? named : raw.findIndex((texture) => String(texture.id) === value);
  };
  const marked = raw.findIndex((texture) => texture.use_as_default === true);
  return { textures, find, fallback: marked >= 0 ? marked : raw.length > 0 ? 0 : -1 };
}

type Into = (texture: number) => number[];
type Which = (value: unknown) => number | null;
type Unit = (texture: number) => [number, number];

function addCube(element: Raw, boxUv: boolean, into: Into, which: Which, unit: Unit): number {
  const [a, b] = [point(element.from), point(element.to)];
  const inflate = Math.min(16, Math.max(-16, number(element.inflate)));
  // An old way to write a stretched cube: about its middle.
  const stretch = Array.isArray(element.stretch) ? point(element.stretch) : ([1, 1, 1] as Vec3);
  const ends = [0, 1, 2].map((axis) => {
    const middle = (a[axis] + b[axis]) / 2;
    const half = Math.max(0, (Math.abs(b[axis] - a[axis]) / 2 + inflate) * (stretch[axis] || 1));
    return [middle - half, middle + half];
  });
  const from = ends.map((end) => end[0]) as Vec3;
  const to = ends.map((end) => end[1]) as Vec3;
  const rotation = point(element.rotation);
  const matrix = rotation.some((value) => value !== 0) ? around(point(element.origin), turned(rotation)) : IDENTITY;
  const faces = isObject(element.faces) ? element.faces : null;
  const folded = typeof element.box_uv === "boolean" ? element.box_uv : boxUv;

  let areas: Record<Side, Area> | null = null;
  if (folded || !faces) {
    const start = Array.isArray(element.uv_offset) ? element.uv_offset : [];
    const whole = [0, 1, 2].map((axis) => Math.floor(Math.abs(b[axis] - a[axis]) + 1e-4)) as Vec3;
    areas = unfolded(whole, number(start[0]), number(start[1]), element.mirror_uv === true);
  }
  let count = 0;
  for (const side of SIDES) {
    const face = faces?.[side];
    if (!areas && !isObject(face)) continue;
    const texture = which(isObject(face) ? face.texture : undefined);
    if (texture === null) continue;
    let drawn: BoxSide;
    if (areas) {
      drawn = { area: areas[side] };
    } else {
      const uv = (face as Raw).uv;
      if (!Array.isArray(uv) || uv.length !== 4 || !uv.every((value) => Number.isFinite(value))) continue;
      const turns = Math.round(number((face as Raw).rotation) / 90);
      drawn = { area: uv as unknown as Area, turns: ((turns % 4) + 4) % 4 };
    }
    addSide(into(texture), side, from, to, drawn, unit(texture), matrix);
    count += 6;
  }
  return count;
}

function addMesh(element: Raw, into: Into, which: Which, unit: Unit): number {
  const origin = point(element.origin);
  const matrix = turned(point(element.rotation));
  const vertices = new Map(
    Object.entries(isObject(element.vertices) ? element.vertices : {}).map(([key, value]) => {
      const [x, y, z] = apply(matrix, point(value));
      return [key, [x + origin[0], y + origin[1], z + origin[2]] as Vec3];
    }),
  );
  let count = 0;
  for (const face of Object.values(isObject(element.faces) ? element.faces : {})) {
    if (!isObject(face) || !Array.isArray(face.vertices)) continue;
    const texture = which(face.texture);
    const keys = inOrder(face.vertices.filter((key): key is string => typeof key === "string" && vertices.has(key)), vertices);
    if (texture === null || keys.length < 3) continue;
    const uv = isObject(face.uv) ? face.uv : {};
    const [w, h] = unit(texture);
    const normal = facing(keys.map((key) => vertices.get(key)!));
    const out = into(texture);
    for (let i = 1; i + 1 < keys.length; i += 1) {
      for (const key of [keys[0], keys[i], keys[i + 1]]) {
        const at = Array.isArray(uv[key]) ? (uv[key] as unknown[]) : [];
        out.push(...vertices.get(key)!, number(at[0]) / w, number(at[1]) / h, ...normal);
      }
      count += 3;
    }
  }
  return count;
}

/** Blockbench lists the corners of a four-sided face in any order. This walks around its edge. */
function inOrder(keys: string[], vertices: Map<string, Vec3>): string[] {
  if (keys.length !== 4) return keys;
  const [a, b, c, d] = keys.map((key) => vertices.get(key)!);
  const minus = (p: Vec3, q: Vec3): Vec3 => [p[0] - q[0], p[1] - q[1], p[2] - q[2]];
  /** Whether two corners lie on different sides of the line between two others. */
  const apart = (from: Vec3, to: Vec3, p: Vec3, q: Vec3) => {
    const line = minus(to, from);
    return dot(cross(line, minus(p, from)), cross(line, minus(q, from))) < 0;
  };
  if (apart(a, c, b, d)) return keys;
  if (apart(a, b, c, d)) return [keys[0], keys[2], keys[1], keys[3]];
  return [keys[0], keys[1], keys[3], keys[2]];
}

const cross = (a: Vec3, b: Vec3): Vec3 => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
const dot = (a: Vec3, b: Vec3) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];

function facing(points: Vec3[]): Vec3 {
  const sum: Vec3 = [0, 0, 0];
  points.forEach((p, i) => {
    const q = points[(i + 1) % points.length];
    const part = cross(p, q);
    for (let axis = 0; axis < 3; axis += 1) sum[axis] += part[axis];
  });
  const length = Math.hypot(...sum) || 1;
  return [sum[0] / length, sum[1] / length, sum[2] / length];
}
