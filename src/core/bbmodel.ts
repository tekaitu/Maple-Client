import type { SkinLimbId } from "./skinGeometry";
import type { BbAnimationClip, BbAnimationKeyframe, BbBoneAnimationTrack } from "./cosmeticsAnimation";

export type BbFaceName = "north" | "south" | "east" | "west" | "up" | "down";

export interface BbFaceRect {
  u: number;
  v: number;
  u2: number;
  v2: number;
  rotation: number;
  enabled: boolean;
}

export interface BbCube {
  id: string;
  name: string;
  /** Center in CSS skin-pixel coords relative to figure center (+Y down, 16px = 1 block). */
  cx: number;
  cy: number;
  cz: number;
  w: number;
  h: number;
  d: number;
  originCss: [number, number, number];
  rotDeg: [number, number, number];
  visible: boolean;
  faces: Record<BbFaceName, BbFaceRect>;
}

export interface BbGroup {
  id: string;
  name: string;
  limb: SkinLimbId;
  originCss: [number, number, number];
  rotDeg: [number, number, number];
  visible: boolean;
  cubes: BbCube[];
  children: BbGroup[];
}

export interface ParsedBbModel {
  name: string;
  resW: number;
  resH: number;
  textureDataUrl: string | null;
  groups: BbGroup[];
  cubeCount: number;
  animations?: BbAnimationClip[];
}

const MAX_ELEMENTS = 512;
const MAX_GROUPS = 128;

function clamp(n: number, min: number, max: number): number {
  if (!Number.isFinite(n)) return 0;
  return Math.max(min, Math.min(max, n));
}

function vec3(raw: unknown, def: [number, number, number] = [0, 0, 0]): [number, number, number] {
  if (!Array.isArray(raw) || raw.length < 3) return def;
  return [
    clamp(Number(raw[0] ?? def[0]), -256, 256),
    clamp(Number(raw[1] ?? def[1]), -256, 256),
    clamp(Number(raw[2] ?? def[2]), -256, 256),
  ];
}

function bbToCss(bb: [number, number, number]): [number, number, number] {
  return [bb[0], 16 - bb[1], -bb[2]];
}

export function matchBoneAnchor(name?: string | null, kindHint?: string | null): SkinLimbId {
  const n = (name ?? "").trim().toLowerCase().replace(/[-\s]+/g, "_");
  if (n) {
    if (/(right_arm|rightarm|arm_right|r_arm|arm_r)/.test(n)) return "right-arm";
    if (/(left_arm|leftarm|arm_left|l_arm|arm_l)/.test(n)) return "left-arm";
    if (/(right_leg|rightleg|leg_right|r_leg|leg_r|right_boot|right_shoe)/.test(n)) return "right-leg";
    if (/(left_leg|leftleg|leg_left|l_leg|leg_l|left_boot|left_shoe)/.test(n)) return "left-leg";
    if (/(head|hat|crown|halo|helmet|helm|glasses|horns|ears|visor|mask)/.test(n)) return "head";
    if (/(body|torso|chest|back|wing|wings|tail|backpack|waist|spine|cape|cloak|pet|companion|shoulder)/.test(n)) {
      return "body";
    }
  }
  const k = (kindHint ?? "").trim().toLowerCase();
  if (["hat", "hats", "head", "helm"].includes(k)) return "head";
  return "body";
}

function makeDisabledFaces(): Record<BbFaceName, BbFaceRect> {
  const empty: BbFaceRect = { u: 0, v: 0, u2: 0, v2: 0, rotation: 0, enabled: false };
  return {
    north: { ...empty },
    south: { ...empty },
    east: { ...empty },
    west: { ...empty },
    up: { ...empty },
    down: { ...empty },
  };
}

function parseCube(raw: Record<string, unknown>, idx: number, resW: number, resH: number, defaultBoxUv: boolean): BbCube {
  const uuid = typeof raw.uuid === "string" && raw.uuid.trim() ? raw.uuid.trim() : `cube-${idx}`;
  const name = typeof raw.name === "string" ? raw.name.trim() : uuid;
  const from = vec3(raw.from, [0, 0, 0]);
  const to = vec3(raw.to, [0, 0, 0]);
  const inflate = clamp(Number(raw.inflate ?? 0), -16, 16);
  const originBb = vec3(raw.origin, [0, 0, 0]);
  const rotBb = vec3(raw.rotation, [0, 0, 0]);
  const visible = raw.visibility !== false && raw.export !== false;
  const boxUv = typeof raw.box_uv === "boolean" ? raw.box_uv : defaultBoxUv;
  const mirrorUv = raw.mirror_uv === true;

  const minX = Math.min(from[0], to[0]) - inflate;
  const maxX = Math.max(from[0], to[0]) + inflate;
  const minY = Math.min(from[1], to[1]) - inflate;
  const maxY = Math.max(from[1], to[1]) + inflate;
  const minZ = Math.min(from[2], to[2]) - inflate;
  const maxZ = Math.max(from[2], to[2]) + inflate;

  const w = Math.max(0.01, maxX - minX);
  const h = Math.max(0.01, maxY - minY);
  const d = Math.max(0.01, maxZ - minZ);

  const centerCss = bbToCss([(minX + maxX) / 2, (minY + maxY) / 2, (minZ + maxZ) / 2]);
  const originCss = bbToCss(originBb);
  const faces = makeDisabledFaces();

  const rawFaces = raw.faces;
  let parsedAny = false;
  if (!boxUv && rawFaces && typeof rawFaces === "object" && !Array.isArray(rawFaces)) {
    const faceMap = rawFaces as Record<string, unknown>;
    for (const dir of ["north", "south", "east", "west", "up", "down"] as BbFaceName[]) {
      const fObj = faceMap[dir];
      if (!fObj || typeof fObj !== "object" || Array.isArray(fObj)) continue;
      const rec = fObj as Record<string, unknown>;
      const texEnabled = !("texture" in rec) || rec.texture !== null;
      const uv = Array.isArray(rec.uv) && rec.uv.length >= 4 ? rec.uv : null;
      if (uv) {
        faces[dir] = {
          u: Number(uv[0] ?? 0) / resW,
          v: Number(uv[1] ?? 0) / resH,
          u2: Number(uv[2] ?? 0) / resW,
          v2: Number(uv[3] ?? 0) / resH,
          rotation: Math.round(Number(rec.rotation ?? 0)),
          enabled: texEnabled,
        };
        parsedAny = true;
      } else if (!texEnabled) {
        faces[dir] = { u: 0, v: 0, u2: 0, v2: 0, rotation: 0, enabled: false };
        parsedAny = true;
      }
    }
  }

  if (boxUv || !parsedAny) {
    const off = Array.isArray(raw.uv_offset) && raw.uv_offset.length >= 2 ? raw.uv_offset : [0, 0];
    const u = Number(off[0] ?? 0);
    const v = Number(off[1] ?? 0);
    const dx = Math.floor(Math.abs(to[0] - from[0]) + 1e-4);
    const dy = Math.floor(Math.abs(to[1] - from[1]) + 1e-4);
    const dz = Math.floor(Math.abs(to[2] - from[2]) + 1e-4);
    const put = (dir: BbFaceName, px0: number, py0: number, px1: number, py1: number, mirrorH = false) => {
      faces[dir] = {
        u: (mirrorH ? px1 : px0) / resW,
        v: py0 / resH,
        u2: (mirrorH ? px0 : px1) / resW,
        v2: py1 / resH,
        rotation: 0,
        enabled: true,
      };
    };
    put("up", u + dz, v, u + dz + dx, v + dz, mirrorUv);
    put("down", u + dz + dx, v + dz, u + dz + dx + dx, v, mirrorUv);
    if (!mirrorUv) {
      put("west", u, v + dz, u + dz, v + dz + dy);
      put("north", u + dz, v + dz, u + dz + dx, v + dz + dy);
      put("east", u + dz + dx, v + dz, u + dz + dx + dz, v + dz + dy);
      put("south", u + dz + dx + dz, v + dz, u + dz + dx + dz + dx, v + dz + dy);
    } else {
      put("east", u + dz, v + dz, u, v + dz + dy);
      put("north", u + dz + dx, v + dz, u + dz, v + dz + dy);
      put("west", u + dz + dx + dz, v + dz, u + dz + dx, v + dz + dy);
      put("south", u + dz + dx + dz + dx, v + dz, u + dz + dx + dz, v + dz + dy);
    }
  }

  return {
    id: uuid,
    name,
    cx: centerCss[0],
    cy: centerCss[1],
    cz: centerCss[2],
    w,
    h,
    d,
    originCss,
    rotDeg: [-rotBb[0], -rotBb[1], rotBb[2]],
    visible,
    faces,
  };
}

function extractEmbeddedTexture(textures: unknown): string | null {
  if (!Array.isArray(textures)) return null;
  for (const item of textures) {
    if (!item || typeof item !== "object") continue;
    const src = (item as Record<string, unknown>).source;
    if (typeof src === "string" && /^data:image\/png;base64,[A-Za-z0-9+/=]+$/i.test(src.trim())) {
      return src.trim();
    }
  }
  return null;
}

/**
 * Parses a Blockbench `.bbmodel` JSON payload into bone-anchored CSS 3D groups for live preview.
 */
export function parseBbModel(input: unknown, kindHint?: string | null): ParsedBbModel {
  const root: unknown = typeof input === "string" ? JSON.parse(input) : input;
  if (!root || typeof root !== "object" || Array.isArray(root)) {
    throw new Error("Invalid .bbmodel JSON object");
  }
  const obj = root as Record<string, unknown>;
  const name = typeof obj.name === "string" && obj.name.trim() ? obj.name.trim() : "Cosmetic";
  const meta = obj.meta && typeof obj.meta === "object" ? (obj.meta as Record<string, unknown>) : {};
  const defaultBoxUv = meta.box_uv === true;

  const res = obj.resolution && typeof obj.resolution === "object" ? (obj.resolution as Record<string, unknown>) : {};
  const resW = clamp(Math.round(Number(res.width ?? 64)) || 64, 1, 4096);
  const resH = clamp(Math.round(Number(res.height ?? 64)) || 64, 1, 4096);

  const rawElements = Array.isArray(obj.elements) ? obj.elements : [];
  if (rawElements.length > MAX_ELEMENTS) {
    throw new Error(`Too many .bbmodel elements (${rawElements.length})`);
  }
  const cubesById = new Map<string, BbCube>();
  const allCubes: BbCube[] = [];
  rawElements.forEach((el, idx) => {
    if (!el || typeof el !== "object" || Array.isArray(el)) return;
    const rec = el as Record<string, unknown>;
    if (typeof rec.type === "string" && rec.type.toLowerCase() !== "cube") return;
    const cube = parseCube(rec, idx, resW, resH, defaultBoxUv);
    cubesById.set(cube.id, cube);
    allCubes.push(cube);
  });

  const assigned = new Set<string>();
  let groupCounter = 0;

  const parseGroupNode = (node: Record<string, unknown>, inherited: SkinLimbId, depth: number): BbGroup => {
    if (depth > 24) throw new Error("Outliner nesting too deep");
    groupCounter += 1;
    if (groupCounter > MAX_GROUPS) throw new Error("Too many groups in .bbmodel");
    const gName = typeof node.name === "string" ? node.name.trim() : `group-${groupCounter}`;
    const gId = typeof node.uuid === "string" && node.uuid.trim() ? node.uuid.trim() : `group-${groupCounter}`;
    const limb = node.name ? matchBoneAnchor(gName, kindHint) : inherited;
    const originCss = bbToCss(vec3(node.origin, [0, 0, 0]));
    const rotBb = vec3(node.rotation, [0, 0, 0]);
    const visible = node.visibility !== false && node.export !== false;
    const cubes: BbCube[] = [];
    const children: BbGroup[] = [];
    const kids = Array.isArray(node.children) ? node.children : [];
    for (const kid of kids) {
      if (typeof kid === "string") {
        const c = cubesById.get(kid.trim());
        if (c && !assigned.has(c.id)) {
          assigned.add(c.id);
          cubes.push(c);
        }
      } else if (kid && typeof kid === "object" && !Array.isArray(kid)) {
        children.push(parseGroupNode(kid as Record<string, unknown>, limb, depth + 1));
      }
    }
    return {
      id: gId,
      name: gName,
      limb,
      originCss,
      rotDeg: [-rotBb[0], -rotBb[1], rotBb[2]],
      visible,
      cubes,
      children,
    };
  };

  const defaultLimb = matchBoneAnchor(null, kindHint);
  const groups: BbGroup[] = [];
  const looseCubes: BbCube[] = [];
  const outliner = Array.isArray(obj.outliner) ? obj.outliner : [];
  for (const node of outliner) {
    if (typeof node === "string") {
      const c = cubesById.get(node.trim());
      if (c && !assigned.has(c.id)) {
        assigned.add(c.id);
        looseCubes.push(c);
      }
    } else if (node && typeof node === "object" && !Array.isArray(node)) {
      groups.push(parseGroupNode(node as Record<string, unknown>, defaultLimb, 0));
    }
  }
  if (looseCubes.length > 0) {
    groups.push({
      id: "root-loose",
      name: "root",
      limb: defaultLimb,
      originCss: [0, -8, 0],
      rotDeg: [0, 0, 0],
      visible: true,
      cubes: looseCubes,
      children: [],
    });
  }

  const ungrouped = allCubes.filter((c) => !assigned.has(c.id));
  if (ungrouped.length > 0) {
    groups.push({
      id: "root-ungrouped",
      name: kindHint?.trim() || "root",
      limb: defaultLimb,
      originCss: [0, -8, 0],
      rotDeg: [0, 0, 0],
      visible: true,
      cubes: ungrouped,
      children: [],
    });
  }

function parseBbAnimations(rawAnims: unknown): BbAnimationClip[] {
  if (!Array.isArray(rawAnims)) return [];
  const clips: BbAnimationClip[] = [];
  for (const item of rawAnims.slice(0, 16)) {
    if (!item || typeof item !== "object" || Array.isArray(item)) continue;
    const rec = item as Record<string, unknown>;
    const name = typeof rec.name === "string" && rec.name.trim() ? rec.name.trim() : `anim-${clips.length}`;
    const loop = rec.loop !== "once";
    const lengthSec = clamp(Number(rec.length ?? 1), 0.05, 600);
    const bones: Record<string, BbBoneAnimationTrack> = {};
    const animators = rec.animators && typeof rec.animators === "object" ? (rec.animators as Record<string, unknown>) : {};
    for (const val of Object.values(animators)) {
      if (!val || typeof val !== "object" || Array.isArray(val)) continue;
      const boneObj = val as Record<string, unknown>;
      const boneName = typeof boneObj.name === "string" ? boneObj.name.trim() : "";
      if (!boneName) continue;
      const track: BbBoneAnimationTrack = { rotation: [], position: [], scale: [] };
      const kfs = Array.isArray(boneObj.keyframes) ? boneObj.keyframes : [];
      for (const kfRaw of kfs) {
        if (!kfRaw || typeof kfRaw !== "object" || Array.isArray(kfRaw)) continue;
        const kf = kfRaw as Record<string, unknown>;
        const channel = typeof kf.channel === "string" ? kf.channel.trim().toLowerCase() : "";
        const time = clamp(Number(kf.time ?? 0), 0, 600);
        const dp = Array.isArray(kf.data_points) && kf.data_points[0] && typeof kf.data_points[0] === "object"
          ? (kf.data_points[0] as Record<string, unknown>)
          : null;
        if (!dp) continue;
        const entry: BbAnimationKeyframe = {
          time,
          value: [
            clamp(Number(dp.x ?? 0), -720, 720),
            clamp(Number(dp.y ?? 0), -720, 720),
            clamp(Number(dp.z ?? 0), -720, 720),
          ],
        };
        if (channel === "rotation") track.rotation.push(entry);
        else if (channel === "position") track.position.push(entry);
        else if (channel === "scale") track.scale.push(entry);
      }
      track.rotation.sort((a, b) => a.time - b.time);
      track.position.sort((a, b) => a.time - b.time);
      track.scale.sort((a, b) => a.time - b.time);
      bones[boneName] = track;
    }
    clips.push({ name, loop, lengthSec, bones });
  }
  return clips;
}

  const animations = parseBbAnimations(obj.animations);

  return {
    name,
    resW,
    resH,
    textureDataUrl: extractEmbeddedTexture(obj.textures),
    groups,
    cubeCount: allCubes.length,
    ...(animations.length > 0 ? { animations } : {}),
  };
}
