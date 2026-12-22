import type { MapleCosmeticAnimation } from "../api/types";

/** Unified max size for verified cosmetic PNG/sprite-sheet assets across TS, Rust, and Fabric. */
export const MAX_CAPE_FILE_BYTES = 8 * 1024 * 1024;
/** Maximum allowed width or height of an uploaded cape texture or sprite sheet. */
export const MAX_CAPE_DIMENSION = 8192;
/** Maximum total decoded pixel count (8 MP) to protect against decompression bombs. */
export const MAX_CAPE_PIXELS = 8_388_608;
/** Maximum number of frames permitted in an animated cape sprite sheet. */
export const MAX_CAPE_FRAMES = 128;
/** Maximum explicit frame sequence length. */
export const MAX_CAPE_SEQUENCE_LENGTH = 512;
/** Default playback speed for animated cape sprite sheets. */
export const DEFAULT_CAPE_FPS = 10;

export const ALLOWED_CAPE_FRAME_SIZES: ReadonlyArray<readonly [number, number]> = [
  [64, 32],
  [128, 64],
  [256, 128],
];

export type CapeLayout = "vertical" | "horizontal" | "grid";
export type CapePlaybackOrder = "forward" | "reverse" | "ping_pong";

export interface CapeSpriteSheetSpec {
  format?: string | null;
  layout?: CapeLayout | string | null;
  animated?: boolean | null;
  frameCount?: number | null;
  fps?: number | null;
  frameTimeMs?: number | null;
  frameWidth?: number | null;
  frameHeight?: number | null;
  columns?: number | null;
  rows?: number | null;
  playbackOrder?: CapePlaybackOrder | string | null;
  frames?: number[] | null;
  loop?: boolean | null;
}

export interface CapeTextureMetadata {
  width: number;
  height: number;
  frameWidth: number;
  frameHeight: number;
  layout: CapeLayout;
  animated: boolean;
  frameCount: number;
  fps: number;
  columns: number;
  rows: number;
  playbackOrder: CapePlaybackOrder;
  frames: number[] | null;
  loop: boolean;
  sequence: number[];
}

export interface CapeValidationResult {
  ok: boolean;
  error?: string;
  metadata?: CapeTextureMetadata;
}

export interface CapeFrameRenderInfo {
  frameIndex: number;
  col: number;
  row: number;
  uOffset: number;
  vOffset: number;
  uScale: number;
  vScale: number;
  bgSizeCss: string;
  bgPosXRatio: number;
  bgPosYRatio: number;
}

const PNG_SIG = [0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a];
const VALID_PNG_COLOR_TYPES = new Set([0, 2, 3, 4, 6]);
const VALID_PNG_BIT_DEPTHS = new Set([1, 2, 4, 8, 16]);

export function isAllowedCapeFrameSize(width: number, height: number): boolean {
  return ALLOWED_CAPE_FRAME_SIZES.some(([w, h]) => w === width && h === height);
}

export function isGifTextureReference(texture: string | null | undefined): boolean {
  if (!texture) return false;
  const trimmed = texture.trim().toLowerCase();
  if (trimmed.startsWith("data:image/gif")) return true;
  const withoutQuery = trimmed.split("?")[0].split("#")[0];
  return withoutQuery.endsWith(".gif");
}

function isGifMagic(bytes: Uint8Array): boolean {
  return (
    bytes.length >= 6 &&
    bytes[0] === 0x47 &&
    bytes[1] === 0x49 &&
    bytes[2] === 0x46 &&
    bytes[3] === 0x38 &&
    (bytes[4] === 0x37 || bytes[4] === 0x39) &&
    bytes[5] === 0x61
  );
}

function isWebpMagic(bytes: Uint8Array): boolean {
  return (
    bytes.length >= 12 &&
    bytes[0] === 0x52 &&
    bytes[1] === 0x49 &&
    bytes[2] === 0x46 &&
    bytes[3] === 0x46 &&
    bytes[8] === 0x57 &&
    bytes[9] === 0x45 &&
    bytes[10] === 0x42 &&
    bytes[11] === 0x50
  );
}

export function hasPngSignatureBytes(bytes: Uint8Array | null | undefined): boolean {
  if (!bytes || bytes.length < 8) return false;
  for (let i = 0; i < PNG_SIG.length; i++) {
    if (bytes[i] !== PNG_SIG[i]) return false;
  }
  return true;
}

/** Detects an APNG `acTL` chunk before the first `IDAT` chunk so animated PNG containers are rejected explicitly. */
function containsApngChunk(bytes: Uint8Array): boolean {
  let offset = 8;
  while (offset + 8 <= bytes.length) {
    const length =
      ((bytes[offset] << 24) |
        (bytes[offset + 1] << 16) |
        (bytes[offset + 2] << 8) |
        bytes[offset + 3]) >>>
      0;
    const type = String.fromCharCode(
      bytes[offset + 4],
      bytes[offset + 5],
      bytes[offset + 6],
      bytes[offset + 7],
    );
    if (type === "acTL") return true;
    if (type === "IDAT" || type === "IEND") return false;
    const next = offset + 12 + length;
    if (next <= offset || next > bytes.length) return false;
    offset = next;
  }
  return false;
}

export interface PngHeaderInfo {
  width: number;
  height: number;
  bitDepth: number;
  colorType: number;
}

export function readPngHeaderFromBytes(bytes: Uint8Array): { ok: true; info: PngHeaderInfo } | { ok: false; error: string } {
  if (isGifMagic(bytes)) {
    return { ok: false, error: "GIF files are not supported. Upload a static PNG or PNG sprite sheet." };
  }
  if (isWebpMagic(bytes)) {
    return { ok: false, error: "WebP files are not supported. Upload a static PNG or PNG sprite sheet." };
  }
  if (!hasPngSignatureBytes(bytes)) {
    return { ok: false, error: "Invalid PNG file signature." };
  }
  if (bytes.length < 29) {
    return { ok: false, error: "Truncated PNG header." };
  }
  const chunkLen =
    ((bytes[8] << 24) | (bytes[9] << 16) | (bytes[10] << 8) | bytes[11]) >>> 0;
  const chunkType = String.fromCharCode(bytes[12], bytes[13], bytes[14], bytes[15]);
  if (chunkType !== "IHDR" || chunkLen !== 13) {
    return { ok: false, error: "Malformed PNG IHDR chunk." };
  }
  const width =
    ((bytes[16] << 24) | (bytes[17] << 16) | (bytes[18] << 8) | bytes[19]) >>> 0;
  const height =
    ((bytes[20] << 24) | (bytes[21] << 16) | (bytes[22] << 8) | bytes[23]) >>> 0;
  const bitDepth = bytes[24];
  const colorType = bytes[25];

  if (width < 1 || height < 1 || width > MAX_CAPE_DIMENSION || height > MAX_CAPE_DIMENSION) {
    return { ok: false, error: `PNG dimensions ${width}×${height} exceed the ${MAX_CAPE_DIMENSION}px limit.` };
  }
  if (width * height > MAX_CAPE_PIXELS) {
    return { ok: false, error: "PNG pixel count exceeds the 8 MP safety limit." };
  }
  if (!VALID_PNG_BIT_DEPTHS.has(bitDepth) || !VALID_PNG_COLOR_TYPES.has(colorType)) {
    return { ok: false, error: "Unsupported PNG bit depth or color format." };
  }
  if (containsApngChunk(bytes)) {
    return { ok: false, error: "APNG files are not supported. Use a PNG sprite sheet with frame metadata." };
  }
  return { ok: true, info: { width, height, bitDepth, colorType } };
}

function decodeBase64Prefix(b64: string, maxChars: number): Uint8Array | null {
  if (typeof atob !== "function") return null;
  const clean = b64.replace(/\s+/g, "").slice(0, maxChars);
  const alignedLen = clean.length - (clean.length % 4);
  if (alignedLen < 32) return null;
  try {
    const bin = atob(clean.slice(0, alignedLen));
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) {
      out[i] = bin.charCodeAt(i);
    }
    return out;
  } catch {
    return null;
  }
}

function readPngDimensionsFromDataUrl(dataUrl: string): { width: number; height: number } | null {
  const prefix = "data:image/png;base64,";
  const trimmed = dataUrl.trim();
  if (!trimmed.toLowerCase().startsWith(prefix)) return null;
  const bytes = decodeBase64Prefix(trimmed.slice(prefix.length), 64);
  if (!bytes) return null;
  const parsed = readPngHeaderFromBytes(bytes);
  return parsed.ok ? { width: parsed.info.width, height: parsed.info.height } : null;
}

export function normalizeCapeLayout(raw: string | null | undefined): CapeLayout {
  const clean = (raw ?? "vertical").trim().toLowerCase();
  if (clean === "horizontal") return "horizontal";
  if (clean === "grid") return "grid";
  return "vertical";
}

export function normalizePlaybackOrder(raw: string | null | undefined): CapePlaybackOrder {
  const clean = (raw ?? "forward").trim().toLowerCase();
  if (clean === "reverse") return "reverse";
  if (clean === "ping_pong" || clean === "ping-pong" || clean === "pingpong") return "ping_pong";
  return "forward";
}

export function resolveCapeFps(spec?: CapeSpriteSheetSpec | MapleCosmeticAnimation | null): number {
  if (!spec) return DEFAULT_CAPE_FPS;
  const rawFps = Number(spec.fps);
  if (Number.isFinite(rawFps) && rawFps > 0) {
    return Math.max(1, Math.min(60, Math.round(rawFps)));
  }
  const rawMs = Number(spec.frameTimeMs);
  if (Number.isFinite(rawMs) && rawMs > 0) {
    return Math.max(1, Math.min(60, Math.round(1000 / rawMs)));
  }
  return DEFAULT_CAPE_FPS;
}

export function buildCapeSequence(
  frameCount: number,
  playbackOrder: CapePlaybackOrder,
  explicitFrames?: number[] | null,
): number[] {
  const n = Math.max(1, frameCount);
  if (explicitFrames && explicitFrames.length > 0) {
    return explicitFrames.slice(0, MAX_CAPE_SEQUENCE_LENGTH);
  }
  if (n === 1) return [0];
  if (playbackOrder === "reverse") {
    const seq: number[] = [];
    for (let i = n - 1; i >= 0; i--) seq.push(i);
    return seq;
  }
  if (playbackOrder === "ping_pong" && n > 2) {
    const seq: number[] = [];
    for (let i = 0; i < n; i++) seq.push(i);
    for (let i = n - 2; i >= 1; i--) seq.push(i);
    return seq;
  }
  const seq: number[] = [];
  for (let i = 0; i < n; i++) seq.push(i);
  return seq;
}

export function extractCapeAnimationSpec(
  item?: { animation?: MapleCosmeticAnimation | null; metadata?: { animation?: MapleCosmeticAnimation | null } | null } | null,
): CapeSpriteSheetSpec | null {
  if (!item) return null;
  return item.animation ?? item.metadata?.animation ?? null;
}

/**
 * Full strict validation for raw PNG bytes (static cape or animated sprite sheet).
 * Matches Rust `maple_auth.rs` and Java 8 `SpriteSheetSpec.java` rules bit-for-bit.
 */
export function validateCapePngBytes(
  bytes: Uint8Array,
  spec?: CapeSpriteSheetSpec | MapleCosmeticAnimation | null,
): CapeValidationResult {
  if (!bytes || bytes.length === 0) {
    return { ok: false, error: "Cape file is empty." };
  }
  if (bytes.length > MAX_CAPE_FILE_BYTES) {
    return { ok: false, error: "Cape file exceeds the 8 MiB size limit." };
  }
  const header = readPngHeaderFromBytes(bytes);
  if (!header.ok) {
    return { ok: false, error: header.error };
  }
  const { width, height } = header.info;

  const isSpriteSpec =
    Boolean(spec) &&
    ((spec?.format ?? "").toLowerCase() === "sprite_sheet" ||
      spec?.animated === true ||
      (spec?.frameCount ?? 0) > 1);

  if (!isSpriteSpec) {
    if (!isAllowedCapeFrameSize(width, height)) {
      return {
        ok: false,
        error: `Static cape must be 64×32, 128×64, or 256×128 PNG (got ${width}×${height}).`,
      };
    }
    return {
      ok: true,
      metadata: {
        width,
        height,
        frameWidth: width,
        frameHeight: height,
        layout: "vertical",
        animated: false,
        frameCount: 1,
        fps: 1,
        columns: 1,
        rows: 1,
        playbackOrder: "forward",
        frames: null,
        loop: true,
        sequence: [0],
      },
    };
  }

  const layout = normalizeCapeLayout(spec?.layout);
  const frameWidth = Math.round(Number(spec?.frameWidth ?? (layout === "vertical" ? width : 0)));
  const frameHeight = Math.round(Number(spec?.frameHeight ?? (layout === "horizontal" ? height : 0)));
  if (!isAllowedCapeFrameSize(frameWidth, frameHeight)) {
    return {
      ok: false,
      error: `Sprite sheet frame size must be 64×32, 128×64, or 256×128 (got ${frameWidth}×${frameHeight}).`,
    };
  }

  const frameCount = Math.round(Number(spec?.frameCount ?? 0));
  if (!Number.isInteger(frameCount) || frameCount < 1 || frameCount > MAX_CAPE_FRAMES) {
    return {
      ok: false,
      error: `Sprite sheet frameCount must be between 1 and ${MAX_CAPE_FRAMES}.`,
    };
  }

  let columns = 1;
  let rows = 1;
  if (layout === "vertical") {
    columns = 1;
    rows = frameCount;
    if (width !== frameWidth || height !== frameHeight * frameCount) {
      return {
        ok: false,
        error: `Vertical sprite sheet must be ${frameWidth}×${frameHeight * frameCount} (got ${width}×${height}).`,
      };
    }
  } else if (layout === "horizontal") {
    columns = frameCount;
    rows = 1;
    if (height !== frameHeight || width !== frameWidth * frameCount) {
      return {
        ok: false,
        error: `Horizontal sprite sheet must be ${frameWidth * frameCount}×${frameHeight} (got ${width}×${height}).`,
      };
    }
  } else {
    columns = Math.round(Number(spec?.columns ?? 0));
    rows = Math.round(Number(spec?.rows ?? 0));
    if (columns < 1 || rows < 1 || columns * rows < frameCount) {
      return { ok: false, error: "Grid sprite sheet columns × rows must be >= frameCount." };
    }
    if (width !== frameWidth * columns || height !== frameHeight * rows) {
      return {
        ok: false,
        error: `Grid sprite sheet must be ${frameWidth * columns}×${frameHeight * rows} (got ${width}×${height}).`,
      };
    }
  }

  const playbackOrder = normalizePlaybackOrder(spec?.playbackOrder);
  let validFrames: number[] | null = null;
  if (Array.isArray(spec?.frames) && spec.frames.length > 0) {
    if (spec.frames.length > MAX_CAPE_SEQUENCE_LENGTH) {
      return { ok: false, error: `Animation frames sequence exceeds ${MAX_CAPE_SEQUENCE_LENGTH} entries.` };
    }
    validFrames = [];
    for (const rawIdx of spec.frames) {
      const idx = Math.round(Number(rawIdx));
      if (!Number.isInteger(idx) || idx < 0 || idx >= frameCount) {
        return { ok: false, error: `Animation frame index ${String(rawIdx)} is out of bounds [0, ${frameCount - 1}].` };
      }
      validFrames.push(idx);
    }
  }

  const fps = resolveCapeFps(spec);
  const loop = spec?.loop !== false;
  const sequence = buildCapeSequence(frameCount, playbackOrder, validFrames);

  return {
    ok: true,
    metadata: {
      width,
      height,
      frameWidth,
      frameHeight,
      layout,
      animated: frameCount > 1 || sequence.length > 1,
      frameCount,
      fps,
      columns,
      rows,
      playbackOrder,
      frames: validFrames,
      loop,
      sequence,
    },
  };
}

/**
 * Inspects a cape data URL or remote URL together with optional animation metadata.
 * Remote HTTPS textures rely on metadata since image dimensions cannot be parsed synchronously without fetching.
 */
export function inspectCapeDataUrl(
  texture: string,
  spec?: CapeSpriteSheetSpec | MapleCosmeticAnimation | null,
): CapeTextureMetadata {
  const dims = readPngDimensionsFromDataUrl(texture);
  const width = Math.max(64, dims?.width ?? 64);
  const height = Math.max(32, dims?.height ?? 32);

  if (
    spec &&
    ((spec.format ?? "").toLowerCase() === "sprite_sheet" ||
      spec.animated === true ||
      (spec.frameCount ?? 0) > 1)
  ) {
    const layout = normalizeCapeLayout(spec.layout);
    const frameCount = Math.max(1, Math.min(MAX_CAPE_FRAMES, Math.round(spec.frameCount ?? 1)));
    let columns = 1;
    let rows = 1;
    if (layout === "horizontal") {
      columns = frameCount;
      rows = 1;
    } else if (layout === "grid") {
      columns = Math.max(1, Math.round(spec.columns ?? 1));
      rows = Math.max(1, Math.round(spec.rows ?? Math.ceil(frameCount / columns)));
    } else {
      columns = 1;
      rows = frameCount;
    }
    const frameWidth = Math.max(64, Math.round(spec.frameWidth ?? width / columns));
    const frameHeight = Math.max(32, Math.round(spec.frameHeight ?? height / rows));
    const fps = resolveCapeFps(spec);
    const playbackOrder = normalizePlaybackOrder(spec.playbackOrder);
    const validFrames = Array.isArray(spec.frames) && spec.frames.length > 0
      ? spec.frames
          .map((n) => Math.round(Number(n)))
          .filter((n) => Number.isInteger(n) && n >= 0 && n < frameCount)
          .slice(0, MAX_CAPE_SEQUENCE_LENGTH)
      : null;
    const frames = validFrames && validFrames.length > 0 ? validFrames : null;
    const loop = spec.loop !== false;
    const sequence = buildCapeSequence(frameCount, playbackOrder, frames);
    return {
      width,
      height,
      frameWidth,
      frameHeight,
      layout,
      animated: frameCount > 1 || sequence.length > 1,
      frameCount,
      fps,
      columns,
      rows,
      playbackOrder,
      frames,
      loop,
      sequence,
    };
  }

  // Auto-detect vertical sprite sheet strips from data URLs when no explicit spec is supplied.
  const expectedSingleFrameHeight = Math.max(1, Math.floor(width / 2));
  if (dims && height > expectedSingleFrameHeight && height % expectedSingleFrameHeight === 0) {
    const rows = Math.min(MAX_CAPE_FRAMES, Math.max(1, Math.floor(height / expectedSingleFrameHeight)));
    const fps = resolveCapeFps(spec);
    return {
      width,
      height,
      frameWidth: width,
      frameHeight: expectedSingleFrameHeight,
      layout: "vertical",
      animated: rows > 1,
      frameCount: rows,
      fps,
      columns: 1,
      rows,
      playbackOrder: "forward",
      frames: null,
      loop: true,
      sequence: buildCapeSequence(rows, "forward", null),
    };
  }

  return {
    width,
    height,
    frameWidth: width,
    frameHeight: height,
    layout: "vertical",
    animated: false,
    frameCount: 1,
    fps: 1,
    columns: 1,
    rows: 1,
    playbackOrder: "forward",
    frames: null,
    loop: true,
    sequence: [0],
  };
}

export function resolveCapeFrame(
  meta: CapeTextureMetadata | null | undefined,
  elapsedMs: number,
  noMotion: boolean,
  scale: number,
): CapeFrameRenderInfo {
  const s = Math.max(1, scale);
  if (!meta || !meta.animated || meta.frameCount <= 1 || noMotion) {
    const cols = Math.max(1, meta?.columns ?? 1);
    const rows = Math.max(1, meta?.rows ?? 1);
    return {
      frameIndex: 0,
      col: 0,
      row: 0,
      uOffset: 0,
      vOffset: 0,
      uScale: 1 / cols,
      vScale: 1 / rows,
      bgSizeCss: `${64 * s * cols}px ${32 * s * rows}px`,
      bgPosXRatio: 0,
      bgPosYRatio: 0,
    };
  }

  const fps = Math.max(1, meta.fps || DEFAULT_CAPE_FPS);
  const seq = meta.sequence && meta.sequence.length > 0
    ? meta.sequence
    : buildCapeSequence(meta.frameCount, meta.playbackOrder, meta.frames);
  const step = Math.floor((Math.max(0, elapsedMs) / 1000) * fps);
  const seqIdx = meta.loop === false ? Math.min(step, seq.length - 1) : step % seq.length;
  const frameIndex = Math.max(0, Math.min(meta.frameCount - 1, seq[seqIdx] ?? 0));
  const cols = Math.max(1, meta.columns || 1);
  const rows = Math.max(1, meta.rows || meta.frameCount);
  const col = frameIndex % cols;
  const row = Math.floor(frameIndex / cols);
  const uScale = 1 / cols;
  const vScale = 1 / rows;

  return {
    frameIndex,
    col,
    row,
    uOffset: col * uScale,
    vOffset: row * vScale,
    uScale,
    vScale,
    bgSizeCss: `${64 * s * cols}px ${32 * s * rows}px`,
    bgPosXRatio: col * 64 * s,
    bgPosYRatio: row * 32 * s,
  };
}
