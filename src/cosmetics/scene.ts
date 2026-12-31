import type { SkinModel } from "../api/types";
import { idleClip, pose, type Clip } from "./animation";
import { capeUnit, frameAt, type CapeFrames } from "./cape";
import { KIND_RULES, placement, type Kind } from "./kinds";
import type { Model } from "./model";
import { capeCorners, playerCorners } from "./player";
import { Rasterizer } from "./rasterizer";
import { boundsOf, IDENTITY, movePiece, moved, multiply, type Bounds, type Matrix, type Piece } from "./shape";
import type { Texture } from "./texture";
import { farToNear, project, SCREEN_STRIDE, type View } from "./view";
import { graphics, type Drawn } from "./webgl";

/** Something to draw. `at` gives its pieces for a moment, `next` when they will look different. */
export interface Actor {
  at: (ms: number) => ReadonlyArray<Piece<Texture>>;
  /** Milliseconds until the next change: 0 for the next picture on the screen, Infinity for never. */
  next: (ms: number) => number;
}

/** The player, who always stands still. */
export function player(skin: Texture, model: SkinModel, legacy: boolean): Actor {
  const pieces = [{ texture: skin, corners: playerCorners(model, legacy) }];
  return { at: () => pieces, next: () => Infinity };
}

export interface CapeSheet {
  texture: Texture;
  frames: CapeFrames;
}

/** A cape on the player's back. Only its picture moves, at the speed of its frames. */
export function cape({ texture, frames }: CapeSheet): Actor {
  const still = capeCorners(capeUnit(frames.width, frames.height));
  const cut = (frame: number): Piece<Texture>[] => {
    const corners = still.slice();
    const [column, row] = [frame % frames.columns, Math.floor(frame / frames.columns)];
    for (let i = 0; i < corners.length; i += 8) {
      corners[i + 3] = ((column + corners[i + 3]) * frames.width) / texture.width;
      corners[i + 4] = ((row + corners[i + 4]) * frames.height) / texture.height;
    }
    return [{ texture, corners }];
  };
  const made = new Map<number, Piece<Texture>[]>();
  return {
    at: (ms) => {
      const { frame } = frameAt(frames, ms);
      let pieces = made.get(frame);
      if (!pieces) made.set(frame, (pieces = cut(frame)));
      return pieces;
    },
    next: (ms) => frameAt(frames, ms).left,
  };
}

export interface ReadyModel {
  model: Model;
  /** In the order of the model's own list. Null where a picture is missing. */
  textures: ReadonlyArray<Texture | null>;
}

/** How a pet without an animation of its own moves in the game: gently up and down. */
function hover(ms: number): Matrix {
  return moved([0, Math.sin((ms / 1000) * 2.4) * 0.65, 0]);
}

/**
 * A model where its kind belongs. Pets play their animation; without one they hover like in the
 * game. Every other kind keeps still, except where its texture itself has frames.
 */
export function cosmetic({ model, textures }: ReadyModel, kind: Kind, onPlayer = true): Actor {
  const rest = pose(model.bones);
  const resting = model.parts.map((part) => movePiece({ texture: null, corners: part.corners }, rest[part.bone]));
  const place = onPlayer ? (model.runtimeTransform ?? placement(kind, resting, model.worn)) : IDENTITY;
  const clip: Clip | null = kind === "pets" ? idleClip(model.clips) : null;
  const sheets = textures.map((texture, i) => {
    const [w, h] = model.textures[i].unit;
    const frames = texture ? texture.height / texture.width / (h / w) : 1;
    return Number.isInteger(frames) && frames > 1 && frames <= 512 ? { frames, every: model.textures[i].frameMs } : null;
  });

  const build = (ms: number): Piece<Texture>[] => {
    const bones = clip ? pose(model.bones, clip, ms / 1000) : rest;
    const all = kind === "pets" && !clip ? multiply(place, hover(ms)) : place;
    return model.parts.flatMap((part) => {
      const texture = textures[part.texture];
      if (!texture) return [];
      const bone = bones[part.bone];
      const piece = movePiece({ texture, corners: part.corners }, bone === IDENTITY ? all : all === IDENTITY ? bone : multiply(all, bone));
      const sheet = sheets[part.texture];
      if (sheet) {
        if (piece.corners === part.corners) piece.corners = part.corners.slice();
        const frame = Math.floor(ms / sheet.every) % sheet.frames;
        for (let i = 4; i < piece.corners.length; i += 8) piece.corners[i] = (frame + piece.corners[i]) / sheet.frames;
      }
      return [piece];
    });
  };
  const moving = kind === "pets";
  const every = Math.min(Infinity, ...sheets.map((sheet) => sheet?.every ?? Infinity));
  let last: { key: number; pieces: Piece<Texture>[] } | null = null;
  return {
    at: (ms) => {
      const key = moving ? ms : Math.floor(ms / every);
      if (last?.key !== key) last = { key, pieces: build(ms) };
      return last.pieces;
    },
    next: (ms) => (moving ? 0 : every === Infinity ? Infinity : every - (ms % every)),
  };
}

/** The kinds that have a model of their own to draw. */
export function isDrawnAsCape(kind: Kind): boolean {
  return KIND_RULES[kind].drawn === "cape";
}

export function boundsOfActors(actors: readonly Actor[], ms = 0): Bounds | null {
  return boundsOf(actors.flatMap((actor) => actor.at(ms)));
}

const PLAYER: Bounds = { min: [-8, 0, -4], max: [8, 33, 4] };

export function joined(a: Bounds, b: Bounds | null): Bounds {
  if (!b) return a;
  return {
    min: a.min.map((value, i) => Math.min(value, b.min[i])) as Bounds["min"],
    max: a.max.map((value, i) => Math.max(value, b.max[i])) as Bounds["max"],
  };
}

/** What a preview of the whole player has to show: the player and everything worn around them. */
export function aroundPlayer(actors: readonly Actor[]): Bounds {
  return joined(PLAYER, boundsOfActors(actors));
}

/**
 * A view that shows all of `bounds`. With `every` it does so from all sides, so that nothing grows
 * or shrinks while the player is turned.
 */
export function framing(bounds: Bounds, turn: number, tilt: number, aspect: number, every = false, margin = 1.1): View {
  const at = [0, 1, 2].map((axis) => (bounds.min[axis] + bounds.max[axis]) / 2) as [number, number, number];
  const [x0, y0, z0] = bounds.min;
  const [x1, y1, z1] = bounds.max;
  const corners = new Float32Array(
    [x0, x1].flatMap((x) => [y0, y1].flatMap((y) => [z0, z1].flatMap((z) => [x, y, z, 0, 0, 0, 0, 1]))),
  );
  const view: View = { turn, tilt, at, height: 100 };
  let height = 0;
  for (const from of every ? [0, 30, 60, 90, 120, 150] : [turn]) {
    let own = 100;
    // Twice, because things look larger from nearer.
    for (let i = 0; i < 2; i += 1) {
      const screen = project({ texture: null, corners }, { ...view, turn: from, height: own }, aspect);
      let most = 0;
      for (let c = 0; c < screen.length; c += SCREEN_STRIDE) {
        most = Math.max(most, Math.abs(screen[c] / screen[c + 3]), Math.abs(screen[c + 1] / screen[c + 3]));
      }
      own *= most * margin;
    }
    height = Math.max(height, own);
  }
  return { ...view, height };
}

const pixels = new WeakMap<Texture, ImageData>();
function pixelsOf(texture: Texture): ImageData {
  let data = pixels.get(texture);
  if (!data) {
    data = texture.image.getContext("2d", { willReadFrequently: true })!.getImageData(0, 0, texture.width, texture.height);
    pixels.set(texture, data);
  }
  return data;
}

/** Draws the actors into `target`, which keeps its size. Earlier actors win where two surfaces meet. */
export function draw(target: HTMLCanvasElement, actors: readonly Actor[], view: View, ms: number): void {
  const { width, height } = target;
  const context = target.getContext("2d");
  if (!context || width < 1 || height < 1) return;
  const pieces = actors.flatMap((actor) => actor.at(ms));
  const drawn = pieces.flatMap((piece): Drawn[] => {
    const screen = project(piece, view, width / height);
    const solid = { screen, texture: piece.texture, glass: false };
    return piece.texture.blends ? [solid, { screen: farToNear(screen), texture: piece.texture, glass: true }] : [solid];
  });
  context.clearRect(0, 0, width, height);
  const gl = graphics();
  // Small pictures are drawn larger and made smaller, or their pixels would crumble.
  const longest = Math.max(width, height);
  const by = longest <= 300 ? 3 : longest <= 1600 ? 2 : 1;
  if (gl) {
    const from = gl.draw(width * by, height * by, drawn);
    context.imageSmoothingEnabled = by > 1;
    context.imageSmoothingQuality = "high";
    context.drawImage(from, 0, from.height - height * by, width * by, height * by, 0, 0, width, height);
    return;
  }
  const fine = longest > 700 ? 1 : by;
  const slow = canvasFor(width * fine, height * fine);
  slow.raster.clear();
  for (const pass of ["solid", "glass"] as const) {
    for (const piece of drawn) if (piece.glass === (pass === "glass")) slow.raster.draw(piece.screen, pixelsOf(piece.texture), pass);
  }
  slow.context.putImageData(slow.image, 0, 0);
  context.imageSmoothingEnabled = fine > 1;
  context.imageSmoothingQuality = "high";
  context.drawImage(slow.context.canvas, 0, 0, width, height);
}

interface Sheet {
  raster: Rasterizer;
  image: ImageData;
  context: CanvasRenderingContext2D;
}
/** The last two sizes drawn without a graphics card: the player and the cards beside them. */
const sheets: Sheet[] = [];

function canvasFor(width: number, height: number): Sheet {
  const known = sheets.findIndex(({ image }) => image.width === width && image.height === height);
  const [sheet] = known >= 0 ? sheets.splice(known, 1) : [newSheet(width, height)];
  sheets.unshift(sheet);
  sheets.length = Math.min(sheets.length, 2);
  return sheet;
}

function newSheet(width: number, height: number): Sheet {
  const canvas = document.createElement("canvas");
  canvas.width = width;
  canvas.height = height;
  const image = new ImageData(width, height);
  return { raster: new Rasterizer(width, height, image.data), image, context: canvas.getContext("2d")! };
}
