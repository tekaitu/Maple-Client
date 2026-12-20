package dev.mapleclient.core.cosmetics;

import java.util.Arrays;
import java.util.Locale;

/**
 * Pure Java 8 canonical specification and validator for Maple static PNG capes and animated PNG sprite sheets.
 *
 * <p>Validation limits and frame-stepping math mirror {@code src/core/capeFormat.ts} and
 * {@code src-tauri/src/maple_auth.rs} bit-for-bit. GIF, WebP, and APNG containers are rejected explicitly.
 */
public final class SpriteSheetSpec {
    public static final int MAX_ASSET_BYTES = 8 * 1024 * 1024;
    public static final int MAX_DIMENSION = 8192;
    public static final long MAX_PIXELS = 8_388_608L;
    public static final int MAX_FRAMES = 128;
    public static final int MAX_SEQUENCE_LENGTH = 512;
    public static final int DEFAULT_FPS = 10;

    private static final byte[] PNG_SIG = new byte[] {
        (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };

    public enum Layout {
        VERTICAL,
        HORIZONTAL,
        GRID;

        public static Layout parse(String raw) {
            if (raw == null) return VERTICAL;
            String clean = raw.trim().toLowerCase(Locale.ROOT);
            if ("horizontal".equals(clean)) return HORIZONTAL;
            if ("grid".equals(clean)) return GRID;
            return VERTICAL;
        }
    }

    public enum PlaybackOrder {
        FORWARD,
        REVERSE,
        PING_PONG;

        public static PlaybackOrder parse(String raw) {
            if (raw == null) return FORWARD;
            String clean = raw.trim().toLowerCase(Locale.ROOT);
            if ("reverse".equals(clean)) return REVERSE;
            if ("ping_pong".equals(clean) || "ping-pong".equals(clean) || "pingpong".equals(clean)) {
                return PING_PONG;
            }
            return FORWARD;
        }
    }

    public static final class PngHeader {
        private final int width;
        private final int height;
        private final int bitDepth;
        private final int colorType;

        public PngHeader(int width, int height, int bitDepth, int colorType) {
            this.width = width;
            this.height = height;
            this.bitDepth = bitDepth;
            this.colorType = colorType;
        }

        public int width() { return width; }
        public int height() { return height; }
        public int bitDepth() { return bitDepth; }
        public int colorType() { return colorType; }
    }

    private final Layout layout;
    private final int frameWidth;
    private final int frameHeight;
    private final int frameCount;
    private final int columns;
    private final int rows;
    private final int fps;
    private final PlaybackOrder playbackOrder;
    private final int[] explicitFrames;
    private final boolean loop;
    private final int[] sequence;

    public SpriteSheetSpec(
        Layout layout,
        int frameWidth,
        int frameHeight,
        int frameCount,
        int columns,
        int rows,
        int fps,
        PlaybackOrder playbackOrder,
        int[] explicitFrames,
        boolean loop
    ) {
        if (frameCount < 1 || frameCount > MAX_FRAMES) {
            throw new IllegalArgumentException("frameCount must be between 1 and " + MAX_FRAMES);
        }
        this.layout = layout == null ? Layout.VERTICAL : layout;
        this.frameWidth = frameWidth;
        this.frameHeight = frameHeight;
        this.frameCount = frameCount;
        if (this.layout == Layout.HORIZONTAL) {
            this.columns = frameCount;
            this.rows = 1;
        } else if (this.layout == Layout.GRID) {
            if (columns < 1 || rows < 1 || columns * rows < frameCount) {
                throw new IllegalArgumentException("Grid columns * rows must cover frameCount");
            }
            this.columns = columns;
            this.rows = rows;
        } else {
            this.columns = 1;
            this.rows = frameCount;
        }
        this.fps = Math.max(1, Math.min(60, fps <= 0 ? DEFAULT_FPS : fps));
        this.playbackOrder = playbackOrder == null ? PlaybackOrder.FORWARD : playbackOrder;
        if (explicitFrames != null && explicitFrames.length > 0) {
            if (explicitFrames.length > MAX_SEQUENCE_LENGTH) {
                throw new IllegalArgumentException("Animation sequence exceeds " + MAX_SEQUENCE_LENGTH + " entries");
            }
            int[] copy = new int[explicitFrames.length];
            for (int i = 0; i < explicitFrames.length; i++) {
                int idx = explicitFrames[i];
                if (idx < 0 || idx >= frameCount) {
                    throw new IllegalArgumentException("Animation frame index out of bounds: " + idx);
                }
                copy[i] = idx;
            }
            this.explicitFrames = copy;
        } else {
            this.explicitFrames = null;
        }
        this.loop = loop;
        this.sequence = buildSequence(this.frameCount, this.playbackOrder, this.explicitFrames);
    }

    /**
     * Parses a nullable animation specification from wire fields.
     * Returns {@code null} when the descriptor represents a static asset or is invalid.
     */
    public static SpriteSheetSpec fromFields(
        String format,
        String layoutRaw,
        boolean animatedFlag,
        int frameWidth,
        int frameHeight,
        int frameCount,
        int columns,
        int rows,
        double fpsRaw,
        double frameTimeMsRaw,
        String playbackOrderRaw,
        int[] explicitFrames,
        Boolean loopRaw
    ) {
        boolean isSprite = (format != null && "sprite_sheet".equalsIgnoreCase(format.trim()))
            || animatedFlag
            || frameCount > 1;
        if (!isSprite) {
            return null;
        }
        if (frameCount < 1 || frameCount > MAX_FRAMES) {
            return null;
        }
        if (frameWidth > 0 || frameHeight > 0) {
            if (!isAllowedCapeFrameSize(frameWidth, frameHeight)) {
                return null;
            }
        }
        int resolvedFps = DEFAULT_FPS;
        if (fpsRaw > 0 && !Double.isNaN(fpsRaw) && !Double.isInfinite(fpsRaw)) {
            resolvedFps = Math.max(1, Math.min(60, (int) Math.round(fpsRaw)));
        } else if (frameTimeMsRaw > 0 && !Double.isNaN(frameTimeMsRaw) && !Double.isInfinite(frameTimeMsRaw)) {
            resolvedFps = Math.max(1, Math.min(60, (int) Math.round(1000.0 / frameTimeMsRaw)));
        }
        Layout parsedLayout = Layout.parse(layoutRaw);
        PlaybackOrder parsedOrder = PlaybackOrder.parse(playbackOrderRaw);
        boolean parsedLoop = loopRaw == null ? true : loopRaw.booleanValue();
        try {
            return new SpriteSheetSpec(
                parsedLayout,
                frameWidth,
                frameHeight,
                frameCount,
                columns,
                rows,
                resolvedFps,
                parsedOrder,
                explicitFrames,
                parsedLoop
            );
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public Layout layout() { return layout; }
    public int frameWidth() { return frameWidth; }
    public int frameHeight() { return frameHeight; }
    public int frameCount() { return frameCount; }
    public int columns() { return columns; }
    public int rows() { return rows; }
    public int fps() { return fps; }
    public PlaybackOrder playbackOrder() { return playbackOrder; }
    public boolean loop() { return loop; }
    public boolean isAnimated() { return frameCount > 1 || sequence.length > 1; }

    public int[] explicitFrames() {
        return explicitFrames == null ? null : explicitFrames.clone();
    }

    public int[] sequence() {
        return sequence.clone();
    }

    public int frameIndexAt(long elapsedMs) {
        if (sequence.length <= 1 || frameCount <= 1) {
            return 0;
        }
        long clamped = elapsedMs < 0L ? 0L : elapsedMs;
        long step = (long) Math.floor((clamped / 1000.0) * fps);
        int seqIdx;
        if (!loop) {
            seqIdx = step >= sequence.length ? sequence.length - 1 : (int) step;
        } else {
            seqIdx = (int) (step % sequence.length);
        }
        int frame = sequence[seqIdx];
        if (frame < 0) return 0;
        if (frame >= frameCount) return frameCount - 1;
        return frame;
    }

    /** Returns {@code [uOffset, vOffset, uScale, vScale]} for the active frame at {@code elapsedMs}. */
    public float[] uvWindowAt(long elapsedMs) {
        int frameIdx = frameIndexAt(elapsedMs);
        int col = frameIdx % columns;
        int row = frameIdx / columns;
        float uScale = 1.0f / columns;
        float vScale = 1.0f / rows;
        return new float[] { col * uScale, row * vScale, uScale, vScale };
    }

    /** Returns {@code [uOffset, vOffset, uScale, vScale]} for a specific frame index (e.g. frame 0 thumbnail). */
    public float[] uvWindowForFrame(int frameIdx) {
        int clamped = Math.max(0, Math.min(frameCount - 1, frameIdx));
        int col = clamped % columns;
        int row = clamped / columns;
        float uScale = 1.0f / columns;
        float vScale = 1.0f / rows;
        return new float[] { col * uScale, row * vScale, uScale, vScale };
    }

    public static boolean isAllowedCapeFrameSize(int width, int height) {
        return (width == 64 && height == 32)
            || (width == 128 && height == 64)
            || (width == 256 && height == 128);
    }

    public static boolean isGifUrl(String raw) {
        if (raw == null) return false;
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        if (lower.startsWith("data:image/gif")) {
            return true;
        }
        int qIdx = lower.indexOf('?');
        if (qIdx >= 0) lower = lower.substring(0, qIdx);
        int hIdx = lower.indexOf('#');
        if (hIdx >= 0) lower = lower.substring(0, hIdx);
        return lower.endsWith(".gif");
    }

    public static PngHeader validatePngHeader(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("PNG file is empty");
        }
        if (bytes.length > MAX_ASSET_BYTES) {
            throw new IllegalArgumentException("PNG exceeds 8 MiB limit");
        }
        if (bytes.length >= 6
            && bytes[0] == 'G' && bytes[1] == 'I' && bytes[2] == 'F'
            && bytes[3] == '8' && (bytes[4] == '7' || bytes[4] == '9') && bytes[5] == 'a') {
            throw new IllegalArgumentException("GIF files are not supported; use PNG or PNG sprite sheet");
        }
        if (bytes.length >= 12
            && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
            && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            throw new IllegalArgumentException("WebP files are not supported; use PNG or PNG sprite sheet");
        }
        if (bytes.length < 29) {
            throw new IllegalArgumentException("Truncated PNG header");
        }
        for (int i = 0; i < PNG_SIG.length; i++) {
            if (bytes[i] != PNG_SIG[i]) {
                throw new IllegalArgumentException("Invalid PNG signature");
            }
        }
        int ihdrLen = readU32Be(bytes, 8);
        if (ihdrLen != 13
            || bytes[12] != 'I' || bytes[13] != 'H' || bytes[14] != 'D' || bytes[15] != 'R') {
            throw new IllegalArgumentException("Malformed PNG IHDR chunk");
        }
        int width = readU32Be(bytes, 16);
        int height = readU32Be(bytes, 20);
        int bitDepth = bytes[24] & 0xFF;
        int colorType = bytes[25] & 0xFF;

        if (width < 1 || height < 1 || width > MAX_DIMENSION || height > MAX_DIMENSION) {
            throw new IllegalArgumentException("PNG dimensions exceed 8192px limit: " + width + "x" + height);
        }
        if (((long) width) * ((long) height) > MAX_PIXELS) {
            throw new IllegalArgumentException("PNG pixel count exceeds 8 MP limit");
        }
        if (!(bitDepth == 1 || bitDepth == 2 || bitDepth == 4 || bitDepth == 8 || bitDepth == 16)) {
            throw new IllegalArgumentException("Unsupported PNG bit depth: " + bitDepth);
        }
        if (!(colorType == 0 || colorType == 2 || colorType == 3 || colorType == 4 || colorType == 6)) {
            throw new IllegalArgumentException("Unsupported PNG color type: " + colorType);
        }
        if (containsApngActl(bytes)) {
            throw new IllegalArgumentException("APNG files are not supported; use a PNG sprite sheet");
        }
        return new PngHeader(width, height, bitDepth, colorType);
    }

    public static PngHeader validateCapePng(byte[] bytes, SpriteSheetSpec spec) {
        PngHeader header = validatePngHeader(bytes);
        int width = header.width();
        int height = header.height();

        if (spec == null) {
            if (!isAllowedCapeFrameSize(width, height)) {
                throw new IllegalArgumentException(
                    "Static cape PNG must be 64x32, 128x64, or 256x128 (got " + width + "x" + height + ")"
                );
            }
            return header;
        }

        int fw = spec.frameWidth > 0 ? spec.frameWidth : (spec.layout == Layout.VERTICAL ? width : 0);
        int fh = spec.frameHeight > 0 ? spec.frameHeight : (spec.layout == Layout.HORIZONTAL ? height : 0);
        if (!isAllowedCapeFrameSize(fw, fh)) {
            throw new IllegalArgumentException(
                "Sprite sheet frame size must be 64x32, 128x64, or 256x128 (got " + fw + "x" + fh + ")"
            );
        }

        if (spec.layout == Layout.VERTICAL) {
            if (width != fw || height != fh * spec.frameCount) {
                throw new IllegalArgumentException(
                    "Vertical sprite sheet must be " + fw + "x" + (fh * spec.frameCount)
                        + " (got " + width + "x" + height + ")"
                );
            }
        } else if (spec.layout == Layout.HORIZONTAL) {
            if (height != fh || width != fw * spec.frameCount) {
                throw new IllegalArgumentException(
                    "Horizontal sprite sheet must be " + (fw * spec.frameCount) + "x" + fh
                        + " (got " + width + "x" + height + ")"
                );
            }
        } else {
            if (width != fw * spec.columns || height != fh * spec.rows) {
                throw new IllegalArgumentException(
                    "Grid sprite sheet must be " + (fw * spec.columns) + "x" + (fh * spec.rows)
                        + " (got " + width + "x" + height + ")"
                );
            }
        }
        return header;
    }

    private static int[] buildSequence(int frameCount, PlaybackOrder order, int[] explicitFrames) {
        if (explicitFrames != null && explicitFrames.length > 0) {
            return explicitFrames.clone();
        }
        if (frameCount <= 1) {
            return new int[] { 0 };
        }
        if (order == PlaybackOrder.REVERSE) {
            int[] seq = new int[frameCount];
            for (int i = 0; i < frameCount; i++) {
                seq[i] = frameCount - 1 - i;
            }
            return seq;
        }
        if (order == PlaybackOrder.PING_PONG && frameCount > 2) {
            int[] seq = new int[frameCount * 2 - 2];
            int k = 0;
            for (int i = 0; i < frameCount; i++) {
                seq[k++] = i;
            }
            for (int i = frameCount - 2; i >= 1; i--) {
                seq[k++] = i;
            }
            return seq;
        }
        int[] seq = new int[frameCount];
        for (int i = 0; i < frameCount; i++) {
            seq[i] = i;
        }
        return seq;
    }

    private static boolean containsApngActl(byte[] bytes) {
        int offset = 8;
        while (offset + 8 <= bytes.length) {
            long len = readU32Be(bytes, offset) & 0xFFFFFFFFL;
            byte a = bytes[offset + 4];
            byte b = bytes[offset + 5];
            byte c = bytes[offset + 6];
            byte d = bytes[offset + 7];
            if (a == 'a' && b == 'c' && c == 'T' && d == 'L') {
                return true;
            }
            if ((a == 'I' && b == 'D' && c == 'A' && d == 'T')
                || (a == 'I' && b == 'E' && c == 'N' && d == 'D')) {
                return false;
            }
            long next = offset + 12L + len;
            if (next <= offset || next > bytes.length) {
                return false;
            }
            offset = (int) next;
        }
        return false;
    }

    private static int readU32Be(byte[] bytes, int off) {
        return ((bytes[off] & 0xFF) << 24)
            | ((bytes[off + 1] & 0xFF) << 16)
            | ((bytes[off + 2] & 0xFF) << 8)
            | (bytes[off + 3] & 0xFF);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (!(obj instanceof SpriteSheetSpec)) return false;
        SpriteSheetSpec other = (SpriteSheetSpec) obj;
        return frameWidth == other.frameWidth
            && frameHeight == other.frameHeight
            && frameCount == other.frameCount
            && columns == other.columns
            && rows == other.rows
            && fps == other.fps
            && loop == other.loop
            && layout == other.layout
            && playbackOrder == other.playbackOrder
            && Arrays.equals(explicitFrames, other.explicitFrames);
    }

    @Override
    public int hashCode() {
        int result = layout.hashCode();
        result = 31 * result + frameWidth;
        result = 31 * result + frameHeight;
        result = 31 * result + frameCount;
        result = 31 * result + columns;
        result = 31 * result + rows;
        result = 31 * result + fps;
        result = 31 * result + playbackOrder.hashCode();
        result = 31 * result + Arrays.hashCode(explicitFrames);
        result = 31 * result + (loop ? 1 : 0);
        return result;
    }
}
