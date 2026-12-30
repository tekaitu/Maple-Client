import { inflateSync } from "node:zlib";
import type { Pixels } from "../../src/cosmetics/rasterizer";

/** Reads a PNG without a browser. Enough for the pictures the tests use: 8 bits, colour or palette. */
export function readPng(file: Buffer): Pixels {
  const width = file.readUInt32BE(16);
  const height = file.readUInt32BE(20);
  const type = file[25];
  if (file[24] !== 8) throw new Error("Only 8 bits per channel");
  const parts: Buffer[] = [];
  let palette = Buffer.alloc(0);
  let clear = Buffer.alloc(0);
  for (let at = 8; at < file.length; ) {
    const length = file.readUInt32BE(at);
    const name = file.toString("latin1", at + 4, at + 8);
    const data = file.subarray(at + 8, at + 8 + length);
    if (name === "IDAT") parts.push(data);
    if (name === "PLTE") palette = Buffer.from(data);
    if (name === "tRNS") clear = Buffer.from(data);
    at += length + 12;
  }
  const by = { 2: 3, 3: 1, 6: 4 }[type as 2 | 3 | 6];
  const raw = inflateSync(Buffer.concat(parts));
  const row = width * by;
  const out = Buffer.alloc(row * height);
  for (let y = 0; y < height; y += 1) {
    const filter = raw[y * (row + 1)];
    for (let x = 0; x < row; x += 1) {
      const to = y * row + x;
      const a = x >= by ? out[to - by] : 0;
      const b = y > 0 ? out[to - row] : 0;
      const c = x >= by && y > 0 ? out[to - row - by] : 0;
      const p = a + b - c;
      const [pa, pb, pc] = [Math.abs(p - a), Math.abs(p - b), Math.abs(p - c)];
      const paeth = pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
      out[to] = raw[y * (row + 1) + 1 + x] + [0, a, b, (a + b) >> 1, paeth][filter];
    }
  }
  const data = new Uint8ClampedArray(width * height * 4);
  for (let i = 0; i < width * height; i += 1) {
    if (type === 3) data.set([...palette.subarray(out[i] * 3, out[i] * 3 + 3), clear[out[i]] ?? 255], i * 4);
    else data.set([...out.subarray(i * by, i * by + 3), by === 4 ? out[i * by + 3] : 255], i * 4);
  }
  return { width, height, data };
}
