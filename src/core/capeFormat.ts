export interface CapeSpriteSheetSpec {
  animated?: boolean;
  frameCount?: number;
  fps?: number;
  frameWidth?: number;
  frameHeight?: number;
  columns?: number;
  rows?: number;
}

export interface CapeTextureMetadata {
  width: number;
  height: number;
  animated: boolean;
  frameCount: number;
  fps: number;
  columns: number;
  rows: number;
}

export interface CapeFrameRenderInfo {
  frameIndex: number;
  bgSizeCss: string;
  bgPosXRatio: number;
  bgPosYRatio: number;
}

function readPngDimensionsFromDataUrl(dataUrl: string): { width: number; height: number } | null {
  const prefix = "data:image/png;base64,";
  const trimmed = dataUrl.trim();
  if (!trimmed.startsWith(prefix)) return null;
  const b64 = trimmed.slice(prefix.length);
  if (b64.length < 32 || typeof atob !== "function") return null;
  try {
    const bin = atob(b64.slice(0, 48));
    if (bin.length < 24) return null;
    // Check PNG signature 89 50 4E 47
    if (
      bin.charCodeAt(0) !== 0x89 ||
      bin.charCodeAt(1) !== 0x50 ||
      bin.charCodeAt(2) !== 0x4e ||
      bin.charCodeAt(3) !== 0x47
    ) {
      return null;
    }
    const width =
      ((bin.charCodeAt(16) << 24) |
        (bin.charCodeAt(17) << 16) |
        (bin.charCodeAt(18) << 8) |
        bin.charCodeAt(19)) >>>
      0;
    const height =
      ((bin.charCodeAt(20) << 24) |
        (bin.charCodeAt(21) << 16) |
        (bin.charCodeAt(22) << 8) |
        bin.charCodeAt(23)) >>>
      0;
    if (width < 1 || height < 1) return null;
    return { width, height };
  } catch {
    return null;
  }
}

export function inspectCapeDataUrl(
  texture: string,
  spec?: CapeSpriteSheetSpec | null,
): CapeTextureMetadata {
  const dims = readPngDimensionsFromDataUrl(texture);
  const width = Math.max(64, dims?.width ?? 64);
  const height = Math.max(32, dims?.height ?? 32);

  if (spec && spec.animated && (spec.frameCount ?? 0) > 1) {
    const columns = Math.max(1, Math.round(spec.columns ?? 1));
    const frameCount = Math.max(1, Math.round(spec.frameCount ?? 1));
    const rows = Math.max(1, Math.round(spec.rows ?? Math.ceil(frameCount / columns)));
    const fps = Math.max(1, Math.min(60, Number(spec.fps ?? 8) || 8));
    return {
      width,
      height,
      animated: true,
      frameCount,
      fps,
      columns,
      rows,
    };
  }

  // Auto-detect vertical sprite sheet strips (standard cape aspect is 2:1, e.g. 64x32 or 128x64)
  const expectedSingleFrameHeight = Math.max(1, Math.floor(width / 2));
  if (dims && height > expectedSingleFrameHeight && height % expectedSingleFrameHeight === 0) {
    const rows = Math.max(1, Math.floor(height / expectedSingleFrameHeight));
    return {
      width,
      height,
      animated: rows > 1,
      frameCount: rows,
      fps: Math.max(1, Math.min(60, Number(spec?.fps ?? 8) || 8)),
      columns: 1,
      rows,
    };
  }

  return {
    width,
    height,
    animated: false,
    frameCount: 1,
    fps: 1,
    columns: 1,
    rows: 1,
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
    return {
      frameIndex: 0,
      bgSizeCss: `${64 * s}px ${32 * s}px`,
      bgPosXRatio: 0,
      bgPosYRatio: 0,
    };
  }

  const fps = Math.max(1, meta.fps || 8);
  const frameIndex = Math.floor((Math.max(0, elapsedMs) / 1000) * fps) % meta.frameCount;
  const cols = Math.max(1, meta.columns || 1);
  const rows = Math.max(1, meta.rows || meta.frameCount);
  const col = frameIndex % cols;
  const row = Math.floor(frameIndex / cols);

  return {
    frameIndex,
    bgSizeCss: `${64 * s * cols}px ${32 * s * rows}px`,
    bgPosXRatio: col * 64 * s,
    bgPosYRatio: row * 32 * s,
  };
}
