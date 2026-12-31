import { readFileSync } from "node:fs";
import { createHash } from "node:crypto";
import { describe, expect, it } from "vitest";
import { clipTime, idleClip, pose, readClips } from "../src/cosmetics/animation";
import { capeFrames, capeUnit, frameAt } from "../src/cosmetics/cape";
import { KINDS, KIND_RULES, kindOf, placement } from "../src/cosmetics/kinds";
import { readModel, runtimeInterpretationToPreview } from "../src/cosmetics/model";
import { expression } from "../src/cosmetics/molang";
import { capeCorners, playerCorners } from "../src/cosmetics/player";
import { Rasterizer, type Pixels } from "../src/cosmetics/rasterizer";
import { cape, cosmetic, framing } from "../src/cosmetics/scene";
import { boundsOf, movePiece } from "../src/cosmetics/shape";
import type { Texture } from "../src/cosmetics/texture";
import { farToNear, project, type View } from "../src/cosmetics/view";
import { readPng } from "./helpers/pictures";

const file = (path: string) => readFileSync(new URL(path, import.meta.url));
const fixture = (name: string) => file(`./fixtures/cosmetics/${name}`);
const model = (name: string) => readModel(fixture(name).toString());
const decode = (address: string) => readPng(Buffer.from(address.split(",")[1], "base64"));

const FRONT: View = { turn: 0, tilt: 0, at: [0, 16, 0], height: 40 };
const SIZE = 400;
/** How many pixels of the picture one pixel of the player is, about. */
const SCALE = SIZE / FRONT.height;

function render(pieces: Array<{ corners: Float32Array; texture: Pixels }>, view: View = FRONT): Pixels {
  const picture = new Rasterizer(SIZE, SIZE);
  for (const pass of ["solid", "glass"] as const) {
    for (const piece of pieces) {
      const screen = project(piece, view, 1);
      picture.draw(pass === "glass" ? farToNear(screen) : screen, piece.texture, pass);
    }
  }
  return picture.picture;
}
/** The colour at a place on the player, as seen from the front: x to the right of the picture, y up from the feet. */
function at(picture: Pixels, x: number, y: number): number[] {
  const px = Math.round(SIZE / 2 + x * SCALE);
  const py = Math.round(SIZE / 2 - (y - 16) * SCALE);
  return [...picture.data.slice((py * SIZE + px) * 4, (py * SIZE + px) * 4 + 4)];
}
const CLEAR = [0, 0, 0, 0];

/** A skin where every pixel says where it is, so that a wrong or mirrored area can't go unseen. */
const chart = (height: number): Pixels => {
  const data = new Uint8ClampedArray(64 * height * 4);
  for (let y = 0; y < height; y += 1) for (let x = 0; x < 64; x += 1) data.set([x * 3 + 40, y * 3 + 40, 0, 255], (y * 64 + x) * 4);
  return { width: 64, height, data };
};
/** Where on the skin a drawn colour comes from. The first two channels are darkened alike, so this holds for a front view. */
const FACING_LIGHT = 0.64 + 0.46 * (0.62 / Math.hypot(0.36, 0.7, 0.62));
const place = ([r, g]: number[]) => [Math.round((r / FACING_LIGHT - 40) / 3), Math.round((g / FACING_LIGHT - 40) / 3)];

describe("the player", () => {
  it("adapts Maple-UI's parsed hat fixture into the Closet viewport coordinates", () => {
    const modelBytes = fixture("hat.maple-model-v1.json");
    const textureBytes = fixture("hat-runtime.png");
    expect(createHash("sha256").update(modelBytes).digest("hex")).toBe("042c4689eb3e802116a97844579593c5c5dba0741239cdc4aa005fc0760e7bf9");
    expect(createHash("sha256").update(textureBytes).digest("hex")).toBe("922b23476723269a333faf29ac14a67006d9823149068437b823939b0d4f16c3");

    const texture = readPng(textureBytes);
    const parsed = JSON.parse(fixture("hat.maple-ui-interpretation.json").toString("utf8"));
    const runtime = runtimeInterpretationToPreview(parsed);
    expect(runtime.parts).toHaveLength(1);
    expect(runtime.parts[0].corners).toHaveLength(72 * 8);
    const bounds = boundsOf(runtime.parts)!;
    expect(bounds.min[0]).toBeCloseTo(-6, 5);
    expect(bounds.max[0]).toBeCloseTo(8.0178738, 5);
    expect(bounds.min[1]).toBeCloseTo(32, 5);
    expect(bounds.max[1]).toBeCloseTo(42.4572372, 5);
    expect(bounds.min[2]).toBeCloseTo(-6, 5);
    expect(bounds.max[2]).toBeCloseTo(6, 5);

    const preview = cosmetic({model: runtime, textures: [{...texture, image: null, blends: true} as unknown as Texture]}, "hats");
    expect(preview.at(0)).toHaveLength(1);
  });

  it("applies Maple-UI's parsed package attachment transform to the Closet preview", () => {
    const parsed = JSON.parse(fixture("hat.maple-ui-interpretation.json").toString("utf8"));
    const base = runtimeInterpretationToPreview(parsed);
    const movedPackage = structuredClone(parsed);
    movedPackage.attachment.position = [1, 0, 0];
    const movedModel = runtimeInterpretationToPreview(movedPackage);
    const actor = cosmetic({model: movedModel, textures: [chart(32) as unknown as Texture]}, "hats");
    const baseBounds = boundsOf(base.parts)!;
    const previewBounds = boundsOf(actor.at(0))!;
    expect(previewBounds.min).toEqual([baseBounds.min[0] + 1, baseBounds.min[1], baseBounds.min[2]]);
    expect(previewBounds.max).toEqual([baseBounds.max[0] + 1, baseBounds.max[1], baseBounds.max[2]]);
  });

  it("keeps unsupported native motion out of the static Closet preview", () => {
    const parsed = JSON.parse(fixture("hat.maple-ui-interpretation.json").toString("utf8"));
    parsed.parts[0].motion = "cape";
    expect(() => runtimeInterpretationToPreview(parsed)).toThrow("does not support this parsed motion yet");
  });

  it("shows the first layer of a skin in the right places, from the front", () => {
    const all = playerCorners("classic", false);
    // Without the second layer, which comes last.
    const picture = render([{ corners: all.slice(0, all.length / 2), texture: chart(64) }]);
    // The player's right side is on the left of the picture.
    expect(place(at(picture, -3.5, 31.8))).toEqual([8, 8]);
    expect(place(at(picture, 3.5, 24.5))).toEqual([15, 15]);
    expect(place(at(picture, -3.5, 23.5))).toEqual([20, 20]);
    expect(place(at(picture, -7.5, 23.5))).toEqual([44, 20]);
    expect(place(at(picture, 7.5, 12.5))).toEqual([39, 63]);
    expect(place(at(picture, -3.5, 0.5))).toEqual([4, 31]);
    expect(place(at(picture, 3.5, 11.5))).toEqual([23, 52]);
  });

  it("gives Alex arms of 3 pixels and Steve arms of 4", () => {
    for (const [arms, edge] of [["classic", 8], ["slim", 7]] as const) {
      const all = playerCorners(arms, false);
      expect(boundsOf([{ corners: all.slice(0, all.length / 2) }])).toEqual({ min: [-edge, 0, -4], max: [edge, 32, 4] });
      const picture = render([{ corners: all.slice(0, all.length / 2), texture: chart(64) }]);
      expect(at(picture, edge - 0.4, 18)[3]).toBe(255);
      expect(at(picture, edge + 0.4, 18)).toEqual(CLEAR);
      expect(place(at(picture, edge - 0.5, 23.5))).toEqual([arms === "slim" ? 38 : 39, 52]);
    }
  });

  it("mirrors the one arm and leg of an old skin for the other side", () => {
    const all = playerCorners("classic", true);
    const picture = render([{ corners: all, texture: chart(32) }]);
    expect(place(at(picture, -7.6, 18.5))[0]).toBe(44);
    expect(place(at(picture, 7.6, 18.5))[0]).toBe(44);
    expect(place(at(picture, 3.5, 5.5))[0]).toBe(4);
  });

  it("draws the real Steve and Alex", () => {
    for (const [name, arms] of [["steve", "classic"], ["alex", "slim"]] as const) {
      const skin = readPng(file(`../src/assets/skins/${name}.png`));
      const picture = render([{ corners: playerCorners(arms, false), texture: skin }]);
      // The white of an eye, brighter than the skin around it.
      const eye = at(picture, -2.5, 27.5);
      const cheek = at(picture, -2.5, 25.5);
      expect(eye[2]).toBeGreaterThan(cheek[2]);
      expect(eye[3]).toBe(255);
    }
  });
});

describe("capes", () => {
  const back: View = { ...FRONT, turn: 180 };

  it("show their picture on the back, not mirrored, and nothing in front of the player", () => {
    const texture = readPng(fixture("cape.png"));
    const pieces = [{ corners: capeCorners([64, 32], 0), texture }];
    const picture = render(pieces, back);
    const top = at(picture, 0, 23.5);
    const body = at(picture, 0.5, 15.5);
    expect(top[2]).toBeGreaterThan(180);
    expect(body[0]).toBeGreaterThan(body[2] + 80);
    expect(at(picture, 5.6, 16)).toEqual(CLEAR);
    expect(boundsOf(pieces)!.min[2]).toBeGreaterThan(2);
    // The chart shows that the left edge of the picture is the left edge of the cape.
    const areas = render([{ corners: capeCorners([64, 32], 0), texture: chart(32) }], back);
    expect(place(at(areas, -4.5, 23.5))).toEqual([1, 1]);
    expect(place(at(areas, 4.5, 8.6))).toEqual([10, 16]);
  });

  it("keep holes open and let glass through", () => {
    const skin: Pixels = { width: 1, height: 1, data: new Uint8ClampedArray([255, 0, 0, 255]) };
    const texture = readPng(fixture("cape-glass.png"));
    const capeOnly = render([{ corners: capeCorners([64, 32], 0), texture }], back);
    const together = render([{ corners: capeCorners([64, 32], 0), texture }, { corners: playerCorners("classic", false), texture: skin }], back);
    // The lower part is glass: the dark side towards the player shows through the blue.
    expect(at(capeOnly, 0, 10)[2]).toBeLessThan(at(capeOnly, 0, 22)[2] - 60);
    expect(at(capeOnly, 0, 10)[2]).toBeGreaterThan(80);
    // Nothing is drawn where the picture has a hole; the dark side behind it is solid.
    expect(at(capeOnly, 0, 18)[2]).toBeLessThan(60);
    expect(at(together, 0, 10)[3]).toBe(255);
    expect(at(together, 0, 22)[2]).toBeGreaterThan(180);
  });

  it("take the sizes Minecraft and the website use and refuse to stretch others", () => {
    for (const [w, h] of [[64, 32], [128, 64], [1024, 512], [22, 17], [44, 34], [64, 64]]) {
      expect(capeFrames(w, h)).toMatchObject({ width: w, height: h, rows: 1 });
    }
    expect(capeUnit(22, 17)).toEqual([22, 17]);
    expect(capeUnit(256, 128)).toEqual([64, 32]);
    expect(() => capeFrames(100, 100 / 3)).toThrow("can't be");
    expect(() => capeFrames(256, 1900, { frameCount: 15 })).toThrow("don't fit");
    // The website's own sheet: 15 frames of 256 by 128.
    expect(capeFrames(256, 1920, { frameWidth: 256, frameHeight: 128, frameCount: 15, frameTimeMs: 200 })).toMatchObject({ width: 256, height: 128, rows: 15 });
    // One that lost its description shows its first frame.
    expect(capeFrames(256, 1920)).toMatchObject({ width: 256, height: 128, rows: 15, steps: [{ frame: 0 }] });
  });

  it("play every frame for as long as the GIF did", () => {
    const frames = capeFrames(128, 256, { frameCount: 4, frameDelaysMs: [100, 300, 100, 100] });
    expect([0, 99, 100, 399, 400, 599, 600].map((ms) => frameAt(frames, ms).frame)).toEqual([0, 0, 1, 1, 2, 3, 0]);
    expect(frameAt(frames, 350).left).toBe(50);
    const once = capeFrames(128, 256, { frameCount: 4, frameTimeMs: 100, loop: false });
    expect(frameAt(once, 5000)).toEqual({ frame: 3, left: Infinity });
    const back = capeFrames(128, 256, { frameCount: 4, frameTimeMs: 100, playbackOrder: "ping_pong" });
    expect(back.steps.map((step) => step.frame)).toEqual([0, 1, 2, 3, 2, 1]);
  });

  it("show the frame that is due", () => {
    const texture = { ...readPng(fixture("cape-sheet.png")), image: null, blends: false } as unknown as Texture;
    const actor = cape({ texture, frames: capeFrames(128, 256, { frameCount: 4, frameTimeMs: 100 }) });
    // The yellow band moves down by a quarter of the cape with every frame.
    for (const [ms, y] of [[0, 22], [100, 18], [200, 14], [300, 10]]) {
      const picture = render(actor.at(ms) as never, back);
      expect(at(picture, 0, y)[0]).toBeGreaterThan(150);
      expect(at(picture, 0, y === 22 ? 10 : 22)[0]).toBeLessThan(80);
    }
    expect(actor.next(30)).toBe(70);
  });
});

describe("Blockbench models", () => {
  const actorOf = (name: string, kind: Parameters<typeof cosmetic>[1]) => {
    const read = model(name);
    const textures = read.textures.map((it) => ({ ...decode(it.source), image: null, blends: true }) as unknown as Texture);
    return cosmetic({ model: read, textures }, kind);
  };

  it("read cubes, several textures, turned pieces and groups", () => {
    const hat = model("hat.bbmodel");
    expect(hat.textures).toHaveLength(3);
    expect(new Set(hat.parts.map((part) => part.texture))).toEqual(new Set([0, 1, 2]));
    expect(hat.bones.map((bone) => bone.name)).toEqual(["", "head"]);
    const picture = render(actorOf("hat.bbmodel", "hats").at(0) as never, { ...FRONT, at: [0, 16, 0], height: 50 });
    const scale = SIZE / 50;
    const pixel = (x: number, y: number) => {
      const i = (Math.round(200 - (y - 16) * scale) * SIZE + Math.round(200 + x * scale)) * 4;
      return [...picture.data.slice(i, i + 4)];
    };
    const [crown, band, veil] = [pixel(0, 37), pixel(0, 33.6), pixel(0, 29.5)];
    expect(crown[2]).toBeGreaterThan(crown[1]);
    expect(band[0]).toBeGreaterThan(150);
    expect(veil[3]).toBeGreaterThan(60);
    expect(veil[3]).toBeLessThan(170);
    // The feather leans outwards, away from the head.
    const feather = boundsOf(hat.parts.filter((part) => part.texture === 1))!;
    expect(feather.max[0]).toBeGreaterThan(7);
  });

  it("read meshes and the outline of version 5", () => {
    const wings = model("wings.bbmodel");
    expect(wings.bones.map((bone) => bone.name)).toEqual(["", "right_wing", "left_wing"]);
    const bounds = boundsOf(wings.parts)!;
    expect([bounds.min[0], bounds.max[0], bounds.min[1], bounds.max[1]]).toEqual([-16.5, 16.5, 11, 29]);
    // A face with its corners listed crosswise is still one flat surface without a gap.
    const picture = render(actorOf("wings.bbmodel", "wings").at(0) as never, { ...FRONT, turn: 180 });
    for (const x of [4, 8, 12]) expect(at(picture, x, 18)[3]).toBe(255);
    expect(at(picture, 0, 18)).toEqual(CLEAR);
  });

  it("read the box layout of a skin", () => {
    const pack = actorOf("backpack.bbmodel", "back_items");
    const bounds = boundsOf(pack.at(0))!;
    expect(bounds.min[2]).toBeCloseTo(2.3);
    expect(bounds.max[0]).toBeCloseTo(4);
  });

  it("move a texture that has frames of its own", () => {
    const sign = actorOf("nametag.bbmodel", "nametags");
    const colour = (ms: number) => {
      const picture = render(sign.at(ms) as never, { ...FRONT, at: [0, 36.6, 0], height: 20 });
      return [...picture.data.slice((SIZE / 2) * SIZE * 4 + 800, (SIZE / 2) * SIZE * 4 + 803)];
    };
    expect(colour(0)[0]).toBeGreaterThan(colour(0)[2] + 100);
    expect(colour(1000)[2]).toBeGreaterThan(colour(1000)[0] + 100);
    expect(sign.next(100)).toBe(400);
  });

  it("say what is wrong with a file that isn't a model", () => {
    expect(() => readModel("<html>")).toThrow("not a Blockbench model");
    expect(() => readModel("{}")).toThrow("not a Blockbench model");
    expect(() => readModel('{"elements":[]}')).toThrow("shows nothing");
    expect(() => readModel(JSON.stringify({ elements: [{ type: "cube", from: ["x", null], to: [], faces: { north: { uv: [1] } } }] }))).toThrow("shows nothing");
    const loop: Record<string, unknown> = { name: "deep", children: [] };
    expect(() => readModel(JSON.stringify({ elements: [], outliner: Array(600).fill(loop) }))).toThrow("too many groups");
  });
});

describe("where cosmetics go", () => {
  it("leaves a model that was drawn on the player exactly where it is", () => {
    for (const [name, kind] of [["hat.bbmodel", "hats"], ["wings.bbmodel", "wings"], ["pet.bbmodel", "pets"]] as const) {
      expect(placement(kind, model(name).parts)).toEqual([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0]);
    }
  });

  it("seats a model that was drawn around the origin where its kind belongs", () => {
    const seated = (name: string, kind: Parameters<typeof placement>[0]) => {
      const { parts } = model(name);
      const matrix = placement(kind, parts);
      return boundsOf(parts.map((part) => movePiece({ texture: 0, corners: part.corners }, matrix)))!;
    };
    const hat = seated("hat-at-origin.bbmodel", "hats");
    expect(hat.min[1]).toBeCloseTo(32.1);
    // 30 wide without a brim, so all of it is what goes around the head.
    expect(hat.max[0] - hat.min[0]).toBeCloseTo(9.2);
    // Its proportions stay.
    expect((hat.max[1] - hat.min[1]) / (hat.max[0] - hat.min[0])).toBeCloseTo(18 / 30);
    const banner = seated("banner.bbmodel", "other");
    expect(banner.max[0]).toBeLessThan(-8);
    expect(banner.min[1]).toBeCloseTo(0);
    const sign = seated("nametag.bbmodel", "nametags");
    expect(sign.min[1]).toBeGreaterThan(33);
    const pet = seated("hat-at-origin.bbmodel", "pets");
    expect(pet.max[0]).toBeLessThan(-7);
    expect(pet.min[1]).toBeCloseTo(0);
  });

  const cube = (name: string, from: number[], to: number[], more = {}) => {
    const face = { uv: [0, 0, 8, 8], texture: 0 };
    return { uuid: `${name}${from}`, name, type: "cube", from, to, origin: [0, 0, 0], faces: { north: face, south: face, east: face, west: face, up: face, down: face }, ...more };
  };
  const project = (format: string, elements: unknown[]) =>
    readModel(JSON.stringify({ meta: { format_version: "5.0", model_format: format, box_uv: false }, resolution: { width: 64, height: 64 }, elements, textures: [{ source: "" }] }));
  const GREY_PLAYER = [
    cube("Head", [-4, 24, -4], [4, 32, 4]),
    cube("Body", [-4, 12, -2], [4, 24, 2]),
    cube("Right Arm", [4, 12, -2], [8, 24, 2]),
    cube("Left Arm", [-8, 12, -2], [-4, 24, 2]),
    cube("Right Leg", [-0.1, 0, -2], [3.9, 12, 2]),
    cube("Left Leg", [-3.9, 0, -2], [0.1, 12, 2]),
  ];

  it("leaves out the grey player that an artist fitted a hat on", () => {
    const hat = [cube("Hat", [-4, 28.4, -4], [4, 36.4, 4]), cube("Hat", [-7, 29.4, -7], [7, 32.4, 7])];
    const { parts } = project("free", [...GREY_PLAYER, ...hat]);
    expect(boundsOf(parts)!.min[1]).toBeCloseTo(28.4);
    expect(placement("hats", parts)).toEqual([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0]);
    // One box that happens to be as large as an arm belongs to the cosmetic, and so does a whole statue.
    expect(boundsOf(project("free", [GREY_PLAYER[2], ...hat]).parts)!.min[1]).toBeCloseTo(12);
    expect(boundsOf(project("free", GREY_PLAYER).parts)!.min[1]).toBeCloseTo(0);
  });

  const seatedHat = (read: ReturnType<typeof readModel>) =>
    boundsOf(read.parts.map((part) => movePiece({ texture: 0, corners: part.corners }, placement("hats", read.parts, read.worn))))!;
  const WITCH = [cube("brim", [1, 0, 1], [15, 1, 15]), cube("crown", [5, 1, 5], [11, 6, 11]), cube("tip", [6, 6, 6], [10, 10, 10])];

  it("sizes a hat by the crown that goes around the head, not by its brim", () => {
    // The brim is 14 wide, which looked right, but nobody's head fits into a crown of 6.
    const hat = seatedHat(project("java_block", WITCH));
    expect((hat.max[0] - hat.min[0]) / 14).toBeCloseTo(18 / 14, 1);
    // A crown that is wide enough leaves the hat as it was made, whatever the brim.
    const wide = seatedHat(project("free", [cube("brim", [-10, 0, -10], [10, 1, 10]), cube("crown", [-5, 1, -5], [5, 7, 5])]));
    expect(wide.max[0] - wide.min[0]).toBeCloseTo(20);
    // One that is a little too large is only brought down to the limit.
    const big = seatedHat(project("free", [cube("crown", [-7, 0, -7], [7, 9, 7])]));
    expect(big.max[0] - big.min[0]).toBeCloseTo(12);
  });

  it("puts on an item the way its own file says, unless that is not on the head at all", () => {
    const withDisplay = (head: unknown) =>
      readModel(JSON.stringify({ meta: { format_version: "5.0", model_format: "java_block" }, resolution: { width: 64, height: 64 }, elements: WITCH, textures: [{ source: "" }], display: { head } }));
    const hat = seatedHat(withDisplay({ scale: [1.6, 1.6, 1.6], translation: [0, 17.6, 0] }));
    // 1.6 undoes the five eighths of the game, so the brim keeps its 14 pixels.
    expect(hat.max[0] - hat.min[0]).toBeCloseTo(14);
    expect(hat.min[1]).toBeCloseTo(28 + 0.625 * 17.6 - 8);
    const lost = seatedHat(withDisplay({ translation: [0, 80, 0] }));
    expect(lost.min[1]).toBeCloseTo(32.1);
  });

  it("puts a hat drawn as a Minecraft item over the middle of the head, and the head into the hat", () => {
    // Its brim is at 2 and hangs down to 0 at the sides, and its tip leans back.
    const { parts } = project("java_block", [
      cube("brim", [4, 2, 4], [12, 2.5, 12]),
      cube("side", [12, 0, 4], [13, 2.5, 12]),
      cube("other side", [3, 0, 4], [4, 2.5, 12]),
      cube("tip", [7, 2.5, 7], [9, 8, 16]),
    ]);
    const seated = boundsOf(parts.map((part) => movePiece({ texture: 0, corners: part.corners }, placement("hats", parts))))!;
    expect([seated.min[0], seated.max[0], seated.min[2], seated.max[2]].map((value) => Math.round(value * 100) / 100)).toEqual([-5.14, 5.14, -4.11, 8.23]);
    expect(seated.min[1]).toBeCloseTo(30.04);
  });

  it("knows every kind of the website, and older names", () => {
    expect(KINDS.map((kind) => kindOf(kind))).toEqual([...KINDS]);
    expect(kindOf("Cape")).toBe("cloaks");
    expect(kindOf("back item")).toBe("back_items");
    expect(kindOf("something new")).toBe("other");
    for (const kind of KINDS) expect(KIND_RULES[kind].label).toBeTruthy();
  });
});

describe("pets", () => {
  const { bones, parts, clips, textures } = model("pet.bbmodel");
  const head = bones.findIndex((bone) => bone.name === "head_pet");

  it("play the animation for standing still", () => {
    expect(clips.map((clip) => clip.name)).toEqual(["walk", "idle"]);
    const clip = idleClip(clips)!;
    expect(clip.name).toBe("idle");
    const noseAt = (seconds: number) => {
      const matrix = pose(bones, clip, seconds)[head];
      return boundsOf(parts.filter((part) => part.bone === head), matrix)!;
    };
    // The nose goes to one side, back through the middle, then to the other.
    const middle = (seconds: number) => noseAt(seconds).min[0] + noseAt(seconds).max[0];
    expect(middle(0)).toBeCloseTo(-24);
    expect(Math.sign(middle(0.5) + 24)).toBe(-Math.sign(middle(1.5) + 24));
    expect(middle(2)).toBeCloseTo(-24);
  });

  it("move while everything else keeps still", () => {
    const ready = { model: model("pet.bbmodel"), textures: textures.map(() => ({ width: 16, height: 16, blends: false }) as Texture) };
    const [pet, statue] = [cosmetic(ready, "pets"), cosmetic(ready, "other")];
    expect(pet.next(0)).toBe(0);
    expect(boundsOf(pet.at(500))).not.toEqual(boundsOf(pet.at(0)));
    expect(statue.next(0)).toBe(Infinity);
    expect(statue.at(500)).toBe(statue.at(0));
    // Without an animation of its own a pet hovers, as in the game.
    const plain = cosmetic({ ...ready, model: { ...ready.model, clips: [] } }, "pets");
    const lift = boundsOf(plain.at(650))!.min[1] - boundsOf(plain.at(0))!.min[1];
    expect(lift).toBeGreaterThan(0.5);
    expect(lift).toBeLessThan(0.7);
  });

  it("read turns of older files the other way round", () => {
    const raw = [{ name: "a", loop: true, length: 1, animators: { b: { name: "b", keyframes: [{ channel: "rotation", time: 0, data_points: [{ x: 90, y: 0, z: 0 }] }] } } }];
    const bone = [{ parent: -1, id: "b", name: "b", origin: [0, 0, 0], rotation: [0, 0, 0] }] as never;
    const up = (old: boolean) => pose(bone, readClips(raw, old)[0], 0)[0][9];
    expect(up(false)).toBeCloseTo(1);
    expect(up(true)).toBeCloseTo(-1);
  });

  it("repeat, hold or start again", () => {
    const clip = { name: "", length: 2, tracks: new Map() };
    expect(clipTime({ ...clip, loop: "loop" }, 5)).toBe(1);
    expect(clipTime({ ...clip, loop: "hold" }, 5)).toBe(2);
    expect(clipTime({ ...clip, loop: "once" }, 3)).toBe(0);
  });

  it("understand numbers that are written as a sum", () => {
    expect(expression("math.sin(query.anim_time * 90) * 5 + 1")(1)).toBeCloseTo(6);
    expect(expression("-(2 - 5) / 2")(0)).toBe(1.5);
    expect(expression(" 3.5 ")(0)).toBe(3.5);
    for (const bad of ["alert(1)", "constructor", "math.sin(", "1 2", "", null, "((((" ]) expect(expression(bad)(0)).toBe(0);
  });
});

it("a view shows all of what it is asked to, from every side", () => {
  const bounds = { min: [-20, 0, -4], max: [8, 34, 6] } as never;
  const view = framing(bounds, 0, 7, 0.7, true, 1.04);
  const corners = new Float32Array([-20, 8].flatMap((x) => [0, 34].flatMap((y) => [-4, 6].flatMap((z) => [x, y, z, 0, 0, 0, 0, 1]))));
  for (let turn = 0; turn < 360; turn += 20) {
    const screen = project({ texture: 0, corners }, { ...view, turn }, 0.7);
    for (let i = 0; i < screen.length; i += 7) {
      expect(Math.abs(screen[i] / screen[i + 3])).toBeLessThan(1.02);
      expect(Math.abs(screen[i + 1] / screen[i + 3])).toBeLessThan(1.02);
    }
  }
});
