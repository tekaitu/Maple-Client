import { describe, expect, it } from "vitest";
import {
  MAX_CAPE_FILE_BYTES,
  buildCapeSequence,
  inspectCapeDataUrl,
  isGifTextureReference,
  resolveCapeFrame,
  validateCapePngBytes,
} from "../src/core/capeFormat";

function makePngBytes(width: number, height: number, extraChunk?: { type: string; data: number[] }): Uint8Array {
  const base: number[] = [
    0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a,
    0x00, 0x00, 0x00, 0x0d,
    0x49, 0x48, 0x44, 0x52, // IHDR
    (width >>> 24) & 0xff, (width >>> 16) & 0xff, (width >>> 8) & 0xff, width & 0xff,
    (height >>> 24) & 0xff, (height >>> 16) & 0xff, (height >>> 8) & 0xff, height & 0xff,
    8, 6, 0, 0, 0, // 8-bit RGBA
    0, 0, 0, 0, // CRC placeholder
  ];
  if (extraChunk) {
    const len = extraChunk.data.length;
    base.push((len >>> 24) & 0xff, (len >>> 16) & 0xff, (len >>> 8) & 0xff, len & 0xff);
    for (let i = 0; i < 4; i++) base.push(extraChunk.type.charCodeAt(i));
    base.push(...extraChunk.data);
    base.push(0, 0, 0, 0);
  }
  base.push(0, 0, 0, 0, 0x49, 0x45, 0x4e, 0x44, 0xae, 0x42, 0x60, 0x82);
  return new Uint8Array(base);
}

function toDataUrl(bytes: Uint8Array): string {
  let bin = "";
  for (const b of bytes) bin += String.fromCharCode(b);
  return `data:image/png;base64,${btoa(bin)}`;
}

describe("capeFormat canonical validation", () => {
  it("accepts standard and HD static RGBA PNG capes", () => {
    for (const [w, h] of [[64, 32], [128, 64], [256, 128]] as const) {
      const res = validateCapePngBytes(makePngBytes(w, h), null);
      expect(res.ok).toBe(true);
      expect(res.metadata?.animated).toBe(false);
      expect(res.metadata?.width).toBe(w);
      expect(res.metadata?.height).toBe(h);
    }
  });

  it("rejects non-conforming static sizes, GIF, WebP, APNG, and oversized files", () => {
    expect(validateCapePngBytes(makePngBytes(46, 22), null).ok).toBe(false);
    expect(validateCapePngBytes(makePngBytes(64, 64), null).ok).toBe(false);

    const gif89 = new TextEncoder().encode("GIF89a......");
    expect(validateCapePngBytes(gif89, null).error).toMatch(/GIF/i);

    const webp = new Uint8Array([0x52, 0x49, 0x46, 0x46, 0, 0, 0, 0, 0x57, 0x45, 0x42, 0x50]);
    expect(validateCapePngBytes(webp, null).error).toMatch(/WebP/i);

    const apng = makePngBytes(64, 32, { type: "acTL", data: [0, 0, 0, 2, 0, 0, 0, 0] });
    expect(validateCapePngBytes(apng, null).error).toMatch(/APNG/i);

    const oversized = new Uint8Array(MAX_CAPE_FILE_BYTES + 1);
    expect(validateCapePngBytes(oversized, null).ok).toBe(false);

    expect(isGifTextureReference("https://cdn.mapleclient.net/capes/fire.gif?v=1")).toBe(true);
    expect(isGifTextureReference("data:image/gif;base64,R0lGODlh")).toBe(true);
    expect(isGifTextureReference("https://cdn.mapleclient.net/capes/fire.png")).toBe(false);
  });

  it("validates vertical, horizontal, and grid animated sprite sheets strictly", () => {
    const vertOk = validateCapePngBytes(makePngBytes(64, 128), {
      format: "sprite_sheet",
      layout: "vertical",
      frameWidth: 64,
      frameHeight: 32,
      frameCount: 4,
      fps: 10,
      playbackOrder: "ping_pong",
      loop: true,
    });
    expect(vertOk.ok).toBe(true);
    expect(vertOk.metadata?.columns).toBe(1);
    expect(vertOk.metadata?.rows).toBe(4);
    expect(vertOk.metadata?.sequence).toEqual([0, 1, 2, 3, 2, 1]);

    // Wrong total height rejected
    expect(
      validateCapePngBytes(makePngBytes(64, 96), {
        format: "sprite_sheet",
        layout: "vertical",
        frameWidth: 64,
        frameHeight: 32,
        frameCount: 4,
      }).ok,
    ).toBe(false);

    const horizOk = validateCapePngBytes(makePngBytes(256, 32), {
      format: "sprite_sheet",
      layout: "horizontal",
      frameWidth: 64,
      frameHeight: 32,
      frameCount: 4,
      fps: 8,
      playbackOrder: "reverse",
    });
    expect(horizOk.ok).toBe(true);
    expect(horizOk.metadata?.columns).toBe(4);
    expect(horizOk.metadata?.rows).toBe(1);
    expect(horizOk.metadata?.sequence).toEqual([3, 2, 1, 0]);

    const gridOk = validateCapePngBytes(makePngBytes(128, 64), {
      format: "sprite_sheet",
      layout: "grid",
      frameWidth: 64,
      frameHeight: 32,
      frameCount: 3,
      columns: 2,
      rows: 2,
      frames: [0, 2, 1, 2],
      loop: false,
    });
    expect(gridOk.ok).toBe(true);
    expect(gridOk.metadata?.sequence).toEqual([0, 2, 1, 2]);
  });

  it("computes deterministic frame indices and UV windows matching Java SpriteSheetSpec", () => {
    expect(buildCapeSequence(4, "forward")).toEqual([0, 1, 2, 3]);
    expect(buildCapeSequence(4, "reverse")).toEqual([3, 2, 1, 0]);
    expect(buildCapeSequence(4, "ping_pong")).toEqual([0, 1, 2, 3, 2, 1]);

    const vertMeta = inspectCapeDataUrl(toDataUrl(makePngBytes(64, 128)), {
      format: "sprite_sheet",
      layout: "vertical",
      frameWidth: 64,
      frameHeight: 32,
      frameCount: 4,
      fps: 10,
      playbackOrder: "ping_pong",
      loop: true,
    });
    expect(resolveCapeFrame(vertMeta, 0, false, 2)).toMatchObject({
      frameIndex: 0,
      uOffset: 0,
      vOffset: 0,
      uScale: 1,
      vScale: 0.25,
      bgSizeCss: "128px 256px",
    });
    expect(resolveCapeFrame(vertMeta, 300, false, 2)).toMatchObject({
      frameIndex: 3,
      vOffset: 0.75,
      bgPosYRatio: 192,
    });
    expect(resolveCapeFrame(vertMeta, 400, false, 2)).toMatchObject({
      frameIndex: 2,
      vOffset: 0.5,
      bgPosYRatio: 128,
    });
    // reducedMotion locks to frame 0 while preserving un-squashed sprite sheet size
    expect(resolveCapeFrame(vertMeta, 300, true, 2)).toMatchObject({
      frameIndex: 0,
      bgSizeCss: "128px 256px",
      bgPosYRatio: 0,
    });

    // loop: false holds final frame
    const onceMeta = inspectCapeDataUrl(toDataUrl(makePngBytes(64, 128)), {
      format: "sprite_sheet",
      layout: "vertical",
      frameWidth: 64,
      frameHeight: 32,
      frameCount: 4,
      fps: 10,
      loop: false,
    });
    expect(resolveCapeFrame(onceMeta, 9999, false, 1).frameIndex).toBe(3);

    // Auto-detects vertical strip when no explicit metadata is given
    const autoMeta = inspectCapeDataUrl(toDataUrl(makePngBytes(64, 128)), null);
    expect(autoMeta.animated).toBe(true);
    expect(autoMeta.frameCount).toBe(4);
    expect(autoMeta.rows).toBe(4);
  });
});
