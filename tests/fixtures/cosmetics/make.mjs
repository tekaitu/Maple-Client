// Writes the test cosmetics in this folder: node tests/fixtures/cosmetics/make.mjs
// They use what real Blockbench files use, one thing or more per kind, and nobody's artwork.
import { deflateSync, crc32 } from "node:zlib";
import { writeFileSync } from "node:fs";

const here = new URL(".", import.meta.url).pathname;

export function png(width, height, colour) {
  const rows = [];
  for (let y = 0; y < height; y += 1) {
    rows.push(0);
    for (let x = 0; x < width; x += 1) rows.push(...colour(x, y));
  }
  const chunk = (type, data) => {
    const body = Buffer.concat([Buffer.from(type), data]);
    const out = Buffer.alloc(body.length + 8);
    out.writeUInt32BE(data.length);
    body.copy(out, 4);
    out.writeUInt32BE(crc32(body), body.length + 4);
    return out;
  };
  const head = Buffer.alloc(13);
  head.writeUInt32BE(width);
  head.writeUInt32BE(height, 4);
  head.set([8, 6, 0, 0, 0], 8);
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk("IHDR", head),
    chunk("IDAT", deflateSync(Buffer.from(rows))),
    chunk("IEND", Buffer.alloc(0)),
  ]);
}
const address = (data) => `data:image/png;base64,${data.toString("base64")}`;
const hex = (value, alpha = 255) => [parseInt(value.slice(1, 3), 16), parseInt(value.slice(3, 5), 16), parseInt(value.slice(5, 7), 16), alpha];
/** A plain colour with a little grain, so that turned or stretched pixels can be seen. */
const grain = (value) => (x, y) => hex(value).map((v, i) => (i < 3 ? Math.max(0, Math.min(255, v + (((x * 7 + y * 13) % 5) - 2) * 5)) : v));

let next = 0;
const id = () => `00000000-0000-4000-8000-${String((next += 1)).padStart(12, "0")}`;
const texture = (name, data, more = {}) => ({ uuid: id(), id: name, name: `${name}.png`, source: address(data), ...more });
const cube = (name, from, to, texture = 0, more = {}) => {
  const [w, h, d] = [0, 1, 2].map((i) => to[i] - from[i]);
  const face = (a, b) => ({ uv: [0, 0, Math.min(16, a), Math.min(16, b)], texture });
  return {
    name, type: "cube", uuid: id(), from, to, origin: [0, 0, 0],
    faces: { north: face(w, h), east: face(d, h), south: face(w, h), west: face(d, h), up: face(w, d), down: face(w, d) },
    ...more,
  };
};
const group = (name, origin, children, more = {}) => ({ name, uuid: id(), origin, rotation: [0, 0, 0], children: children.map((c) => c.from || c.vertices ? c.uuid : c), ...more });
const save = (file, model) => writeFileSync(`${here}${file}`, JSON.stringify(model));
const base = (name, version = "4.10") => ({ meta: { format_version: version, model_format: "free", box_uv: false }, name, resolution: { width: 16, height: 16 } });

// A hat made on the head: several pieces, two textures, a turned feather and a flat, see-through veil.
{
  const brim = cube("brim", [-6, 31.6, -6], [6, 32.6, 6]);
  const crown = cube("crown", [-4, 32.6, -4], [4, 38.6, 4]);
  const band = cube("band", [-4, 32.6, -4], [4, 34.6, 4], 1, { inflate: 0.2 });
  const feather = cube("feather", [4.2, 33, -1], [5.2, 41, 1], 1, { origin: [4.2, 33, 0], rotation: [0, 0, -22.5] });
  const veil = cube("veil", [-5, 25.6, -5.6], [5, 31.6, -5.6], 2);
  save("hat.bbmodel", {
    ...base("hat"),
    textures: [texture("felt", png(16, 16, grain("#3B2A5A"))), texture("band", png(16, 16, grain("#E25303"))), texture("veil", png(16, 16, (x, y) => (y < 6 ? hex("#FFFFFF", 90) : [0, 0, 0, 0])))],
    elements: [brim, crown, band, feather, veil],
    outliner: [group("head", [0, 24, 0], [brim, crown, band, feather, veil])],
  });
}
// The same hat drawn around the origin and three times too large, as many artists start.
{
  const block = cube("block", [-15, 0, -15], [15, 18, 15]);
  save("hat-at-origin.bbmodel", { ...base("hat"), textures: [texture("felt", png(16, 16, grain("#3B2A5A")))], elements: [block], outliner: [block.uuid] });
}
// Wings made of meshes, in version 5, where the outline only refers to the groups.
{
  const side = (name, sign) => ({
    name, type: "mesh", uuid: id(), origin: [sign * 1.5, 20, 2.2], rotation: [0, 0, 0],
    vertices: { a: [0, 4, 0], b: [sign * 13, 9, 5], c: [sign * 15, -6, 6], d: [sign * 6, -9, 3], e: [0, -5, 0] },
    faces: {
      upper: { vertices: ["a", "c", "b", "e"], uv: { a: [0, 0], b: [16, 0], c: [16, 10], e: [0, 10] }, texture: 0 },
      lower: { vertices: ["e", "c", "d"], uv: { e: [0, 6], c: [16, 6], d: [8, 16] }, texture: 0 },
    },
  });
  const [right, left] = [side("right", 1), side("left", -1)];
  const [g1, g2] = [group("right_wing", [1.5, 20, 2], [right]), group("left_wing", [-1.5, 20, 2], [left])];
  const bare = ({ uuid, children }) => ({ uuid, children, isOpen: true });
  const { children: _a, ...one } = g1;
  const { children: _b, ...two } = g2;
  save("wings.bbmodel", {
    ...base("wings", "5.0"),
    textures: [texture("wing", png(16, 16, (x, y) => (x % 5 === 4 ? hex("#B7D9FF") : y > 13 && x % 3 === 0 ? [0, 0, 0, 0] : hex("#5B8DEF"))))],
    elements: [right, left], groups: [one, two], outliner: [bare(g1), bare(g2)],
  });
}
// A backpack with the box layout of a skin, drawn around the origin.
{
  const colour = (x, y) => (y < 4 ? hex("#8C5A2B") : x < 4 ? hex("#6B4320") : x < 12 ? hex("#A86B34") : x < 16 ? hex("#6B4320") : hex(y > 8 && y < 12 && x > 17 && x < 22 ? "#F2C14E" : "#935C2C"));
  const pack = { name: "pack", type: "cube", uuid: id(), from: [-4, 0, -2], to: [4, 9, 2], origin: [0, 0, 0], uv_offset: [0, 0], box_uv: true, faces: Object.fromEntries(["north", "east", "south", "west", "up", "down"].map((s) => [s, { uv: [0, 0, 0, 0], texture: 0 }])) };
  save("backpack.bbmodel", { ...base("backpack"), meta: { format_version: "4.5", model_format: "modded_entity", box_uv: true }, resolution: { width: 32, height: 16 }, textures: [texture("leather", png(32, 16, colour))], elements: [pack], outliner: [pack.uuid] });
}
// A sign above the name whose texture itself has four frames.
{
  const sign = cube("sign", [-8, 0, -0.5], [8, 4, 0.5]);
  const colours = ["#E25303", "#22A06B", "#3B82F6", "#A855F7"];
  save("nametag.bbmodel", {
    ...base("nametag"),
    textures: [texture("sign", png(16, 64, (x, y) => (y % 16 === 0 || y % 16 === 3 ? hex("#FFFFFF") : hex(colours[Math.floor(y / 16)]))), { uv_width: 16, uv_height: 16, frame_time: 10 })],
    elements: [sign], outliner: [sign.uuid],
  });
}
// A pet with animations from version 4: it breathes, turns its head and wags its tail.
{
  const body = cube("body", [-14.5, 0, -4], [-9.5, 5, 4], 0);
  const legs = [[-14, -3.5], [-11, -3.5], [-14, 1.5], [-11, 1.5]].map(([x, z], i) => cube(`leg${i}`, [x, -3, z], [x + 1, 0, z + 1], 1));
  const head = cube("head", [-14.5, 4, -8], [-9.5, 9, -4], 0);
  const nose = cube("nose", [-13, 4.2, -10], [-11, 5.8, -8], 1);
  const ears = [cube("ear0", [-14.5, 9, -6], [-13, 11, -5], 1), cube("ear1", [-11, 9, -6], [-9.5, 11, -5], 1)];
  const eyes = [cube("eye0", [-13.8, 6.2, -8.05], [-12.8, 7.4, -8], 2), cube("eye1", [-11.2, 6.2, -8.05], [-10.2, 7.4, -8], 2)];
  const tail = cube("tail", [-13, 3, 4], [-11, 5, 10], 1);
  const gHead = group("head_pet", [-12, 5, -4], [head, nose, ...ears, ...eyes]);
  const gTail = group("tail", [-12, 4, 4], [tail]);
  const root = group("pet", [-12, 0, 0], [body, ...legs, gHead, gTail]);
  const key = (channel, time, [x, y, z], more = {}) => ({ channel, time, data_points: [{ x: String(x), y: String(y), z: String(z) }], uuid: id(), interpolation: "linear", ...more });
  save("pet.bbmodel", {
    ...base("pet"),
    textures: [texture("fur", png(16, 16, grain("#E8833A"))), texture("white", png(16, 16, grain("#FFF4E6"))), texture("eye", png(16, 16, () => hex("#1B1310")))],
    elements: [body, ...legs, head, nose, ...ears, ...eyes, tail],
    outliner: [root],
    animations: [
      { name: "walk", loop: "loop", length: 1, animators: { [root.uuid]: { name: "pet", type: "bone", keyframes: [key("position", 0, [0, 0, 0]), key("position", 0.5, [0, 3, 0]), key("position", 1, [0, 0, 0])] } } },
      {
        name: "idle", loop: "loop", length: 2,
        animators: {
          [gHead.uuid]: { name: "head_pet", type: "bone", keyframes: [key("rotation", 0, [0, 0, 0]), key("rotation", 0.5, [0, 35, 0], { interpolation: "catmullrom" }), key("rotation", 1.5, [0, -35, 0], { interpolation: "catmullrom" }), key("rotation", 2, [0, 0, 0])] },
          [gTail.uuid]: { name: "tail", type: "bone", keyframes: [key("rotation", 0, [0, "math.sin(query.anim_time * 360) * 40", 0])] },
          [root.uuid]: { name: "pet", type: "bone", keyframes: [key("scale", 0, [1, 1, 1]), key("scale", 1, [1, 1.06, 1]), key("scale", 2, [1, 1, 1])] },
        },
      },
    ],
  });
}
// Something beside the player that is not a pet, without a texture for its hidden side.
{
  const pole = cube("pole", [-0.5, 0, -0.5], [0.5, 16, 0.5]);
  const flag = cube("flag", [0.5, 8, 0], [10.5, 15, 0], 1);
  flag.faces.down.texture = null;
  save("banner.bbmodel", { ...base("banner"), textures: [texture("wood", png(16, 16, grain("#8C5A2B"))), texture("cloth", png(16, 16, (x, y) => (x > 13 && y % 2 ? [0, 0, 0, 0] : hex(y < 4 ? "#E25303" : "#FFF3EC"))))], elements: [pole, flag], outliner: [pole.uuid, flag.uuid] });
}
// Capes: one picture, a sheet of four frames, and one with see-through holes and glass.
const capePixel = (x, y, by, colour) => {
  const [u, v] = [Math.floor(x / by), Math.floor(y / by)];
  if (u > 21 || v > 16 || (v === 0 && (u === 0 || u > 20))) return [0, 0, 0, 0];
  if (v === 0 || u === 0 || u === 11) return hex("#5A2A0C");
  if (u > 11) return hex("#2B1A12");
  return colour(u - 1, v - 1);
};
writeFileSync(`${here}cape.png`, png(64, 32, (x, y) => capePixel(x, y, 1, (u, v) => hex(v < 2 ? "#FFF3EC" : (u + v) % 4 === 0 ? "#F09A5A" : "#E25303"))));
writeFileSync(`${here}cape-sheet.png`, png(128, 256, (x, y) => capePixel(x, y % 64, 2, (u, v) => hex(Math.floor(v / 4) === Math.floor(y / 64) ? "#FFD166" : "#1D3557"))));
writeFileSync(`${here}cape-glass.png`, png(64, 32, (x, y) => capePixel(x, y, 1, (u, v) => (u > 2 && u < 7 && v > 3 && v < 8 ? [0, 0, 0, 0] : hex("#38BDF8", v > 9 ? 128 : 255)))));
