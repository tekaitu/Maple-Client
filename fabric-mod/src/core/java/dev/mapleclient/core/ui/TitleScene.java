package dev.mapleclient.core.ui;

import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.render.ImageScaler;
import dev.mapleclient.core.runtime.Background;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * Maple's own background for the title screen: a landscape in three layers, with leaves and lights. The pictures come from
 * {@code tools/Scenery.java}. Maple-UI moves them; without it, or with animations off, the layers are drawn at rest.
 *
 * <p>Pictures are read on {@link Background} and handed to the graphics card one per frame. Until the last one is there,
 * {@link #opacity} is below 1 and Minecraft's own background belongs behind. If one can't be read, it stays at 0.
 *
 * @param <T> a picture as the Minecraft version uploads it. Render thread only, except {@link #prepare}.
 */
public abstract class TitleScene<T> {
    public static final int FAR = 0, MIDDLE = 1, NEAR = 2, SPRITES = 3, IMAGES = 4;
    /** Numbers per quad: image, opacity, x and y of the corners (top left, bottom left, bottom right, top right), then u0, v0, u1, v1. Maple-UI's {@code QUAD}. */
    public static final int QUAD = 14;
    /** At least Maple-UI's {@code MAX_QUADS}, and room for what the layers are cut into. */
    private static final int MAX_QUADS = 64, MAX_PARTS = 256;
    /** The grid that says where a layer is empty or hidden. A cell is larger than the layers ever move against each other. */
    static final int COLUMNS = 32, ROWS = 18;
    static final byte EMPTY = 0, MIXED = 1, SOLID = 2;
    private static final String FOLDER = "/assets/maple_core/textures/gui/scenery/";
    private static final String[] FILES = {"far", "middle", "near"};
    private static final float FADE_SECONDS = 0.35f;

    /** The pictures as they arrive, and what each cell of the layers holds. */
    private static final class Reading {
        final AtomicReferenceArray<Object> pictures = new AtomicReferenceArray<Object>(IMAGES);
        final byte[][] cells = new byte[SPRITES][];
    }

    /** The quads of this frame, back to front, as many as {@link #next} says. */
    public final float[] quads = new float[QUAD * (MAX_QUADS + MAX_PARTS)];
    /** What {@link #animate} fills: like {@link #quads}, but each layer is one quad. */
    protected final float[] frame = new float[QUAD * MAX_QUADS];
    /** The parts of each layer that can be seen, as u0, v0, u1, v1 one after the other. */
    private final float[][] parts = new float[SPRITES][];
    private final Anim.Clock clock = new Anim.Clock();
    private volatile Reading reading;
    private int uploaded;
    private boolean half, failed;
    private float opacity;

    /** Fills {@link #frame} with the next frame and returns their number, or 0 without Maple-UI. */
    protected abstract int animate(float width, float height, float seconds, float pointerX, float pointerY);

    /** Makes a picture ready to upload, on another thread. */
    protected abstract T prepare(int width, int height, int[] argb);

    /** Stores a picture as image {@code index} and lets go of it. */
    protected abstract void upload(int index, T picture);

    /** Lets go of a picture that is no longer wanted. */
    protected void discard(T picture) { }

    /** Deletes the images. */
    protected abstract void delete();

    /** How much of the scene shows over what is behind it. */
    public final float opacity() { return opacity; }

    /**
     * Prepares the next frame.
     *
     * @param pixels width of the window in pixels
     * @return how many of {@link #quads} to draw; none while the pictures are being read
     */
    public final int next(float width, float height, int pixels, float pointerX, float pointerY, boolean animated) {
        float seconds = clock.tick();
        if (failed || !ready(pixels)) return 0;
        opacity = Math.min(1f, opacity + seconds / FADE_SECONDS);
        int count = animated ? animate(width, height, seconds, pointerX, pointerY) : 0;
        return cut(count > 0 ? count : rest(width, height));
    }

    /** Copies the frame to {@link #quads} and leaves out what is empty or behind something solid, because covering the screen three times over is what costs most. */
    private int cut(int count) {
        int out = 0;
        for (int i = 0; i < count * QUAD; i += QUAD) {
            int image = (int) frame[i];
            if (image >= SPRITES) {
                System.arraycopy(frame, i, quads, QUAD * out++, QUAD);
                continue;
            }
            float left = frame[i + 2], top = frame[i + 3], right = frame[i + 6], bottom = frame[i + 7];
            float u0 = frame[i + 10], v0 = frame[i + 11], u1 = frame[i + 12], v1 = frame[i + 13];
            for (int part = 0; part < parts[image].length; part += 4) {
                float a = Math.max(u0, parts[image][part]), b = Math.max(v0, parts[image][part + 1]);
                float c = Math.min(u1, parts[image][part + 2]), d = Math.min(v1, parts[image][part + 3]);
                if (a >= c || b >= d) continue;
                float x0 = left + (a - u0) / (u1 - u0) * (right - left), x1 = left + (c - u0) / (u1 - u0) * (right - left);
                float y0 = top + (b - v0) / (v1 - v0) * (bottom - top), y1 = top + (d - v0) / (v1 - v0) * (bottom - top);
                put(quads, QUAD * out++, image, frame[i + 1], x0, y0, x1, y1, a, b, c, d);
            }
        }
        return out;
    }

    private static void put(float[] to, int at, int image, float opacity, float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1) {
        to[at] = image; to[at + 1] = opacity;
        to[at + 2] = x0; to[at + 3] = y0; to[at + 4] = x0; to[at + 5] = y1; to[at + 6] = x1; to[at + 7] = y1; to[at + 8] = x1; to[at + 9] = y0;
        to[at + 10] = u0; to[at + 11] = v0; to[at + 12] = u1; to[at + 13] = v1;
    }

    /** What each cell of a layer holds, with the pixels next to it that smoothing mixes in. */
    static byte[] cells(int width, int height, int[] argb) {
        byte[] cells = new byte[COLUMNS * ROWS];
        for (int row = 0; row < ROWS; row++) for (int column = 0; column < COLUMNS; column++) {
            int x0 = Math.max(0, column * width / COLUMNS - 2), x1 = Math.min(width, (column + 1) * width / COLUMNS + 3);
            int y0 = Math.max(0, row * height / ROWS - 2), y1 = Math.min(height, (row + 1) * height / ROWS + 3);
            boolean clear = false, solid = false;
            for (int y = y0; y < y1 && !(clear && solid); y++) for (int x = x0; x < x1; x++) {
                int alpha = argb[y * width + x] >>> 24;
                if (alpha < 255) clear = true;
                if (alpha > 0) solid = true;
            }
            cells[row * COLUMNS + column] = !solid ? EMPTY : clear ? MIXED : SOLID;
        }
        return cells;
    }

    /** The cells of a layer worth drawing, joined to rectangles. {@code front} are the layers before it. */
    static float[] parts(byte[] layer, byte[]... front) {
        boolean[] wanted = new boolean[COLUMNS * ROWS];
        for (int i = 0; i < wanted.length; i++) {
            wanted[i] = layer[i] != EMPTY;
            for (byte[] cover : front) wanted[i] &= !covered(cover, i % COLUMNS, i / COLUMNS);
        }
        float[] parts = new float[wanted.length * 4];
        int count = 0;
        for (int row = 0; row < ROWS; row++) for (int column = 0; column < COLUMNS; column++) {
            if (!wanted[row * COLUMNS + column]) continue;
            int right = column, bottom = row + 1;
            while (right < COLUMNS && wanted[row * COLUMNS + right]) wanted[row * COLUMNS + right++] = false;
            for (; bottom < ROWS && all(wanted, bottom, column, right); bottom++) Arrays.fill(wanted, bottom * COLUMNS + column, bottom * COLUMNS + right, false);
            parts[count++] = column / (float) COLUMNS; parts[count++] = row / (float) ROWS;
            parts[count++] = right / (float) COLUMNS; parts[count++] = bottom / (float) ROWS;
        }
        return Arrays.copyOf(parts, count);
    }

    private static boolean all(boolean[] wanted, int row, int from, int to) {
        for (int i = from; i < to; i++) if (!wanted[row * COLUMNS + i]) return false;
        return true;
    }

    /** True when the cell stays hidden however the layers move: the ones around it are solid too. */
    private static boolean covered(byte[] cover, int column, int row) {
        for (int y = Math.max(0, row - 1); y <= Math.min(ROWS - 1, row + 1); y++)
            for (int x = Math.max(0, column - 1); x <= Math.min(COLUMNS - 1, column + 1); x++)
                if (cover[y * COLUMNS + x] != SOLID) return false;
        return true;
    }

    /** The three layers without movement, as large as the screen needs. */
    private int rest(float width, float height) {
        float scale = Math.max(width / 16f, height / 9f), u = width / (scale * 16f) / 2f, v = height / (scale * 9f) / 2f;
        for (int layer = FAR; layer <= NEAR; layer++) {
            put(frame, layer * QUAD, layer, 1, 0, 0, width, height, 0.5f - u, 0.5f - v, 0.5f + u, 0.5f + v);
        }
        return 3;
    }

    private boolean ready(int pixels) {
        // A small window gets half the size. If it grows, everything is read once more, now in full.
        if (reading == null) read(pixels <= 960);
        else if (half && pixels > 960) {
            release();
            read(false);
        }
        if (uploaded == IMAGES) return true;
        Object picture = reading.pictures.get(uploaded);
        if (picture instanceof Throwable) {
            System.err.println("[Maple UI] The title background can't be shown: " + picture);
            release();
            failed = true;
            return false;
        }
        if (picture == null) return false;
        reading.pictures.set(uploaded, null);
        @SuppressWarnings("unchecked") T ready = (T) picture;
        upload(uploaded++, ready);
        if (uploaded < IMAGES) return false;
        byte[][] cells = reading.cells;
        parts[FAR] = parts(cells[FAR], cells[MIDDLE], cells[NEAR]);
        parts[MIDDLE] = parts(cells[MIDDLE], cells[NEAR]);
        parts[NEAR] = parts(cells[NEAR]);
        if (parts[FAR].length + parts[MIDDLE].length + parts[NEAR].length > MAX_PARTS * 4) throw new IllegalStateException("The layers have too many parts");
        return true;
    }

    private void read(final boolean small) {
        half = small;
        final Reading results = reading = new Reading();
        for (int i = 0; i < IMAGES; i++) {
            final int index = i;
            Background.THREADS.execute(new Runnable() {
                @Override public void run() {
                    if (reading != results) return;
                    Object result;
                    try {
                        result = picture(index, small, results.cells);
                    } catch (IOException | RuntimeException | LinkageError | OutOfMemoryError unreadable) {
                        result = unreadable;
                    }
                    results.pictures.set(index, result);
                    // Released in the meantime, so nobody else will.
                    if (reading != results) discard(results);
                }
            });
        }
    }

    private T picture(int index, boolean small, byte[][] cells) throws IOException {
        if (index == SPRITES) {
            BufferedImage sprites = image("sprites.png");
            return prepare(sprites.getWidth(), sprites.getHeight(), pixels(sprites));
        }
        BufferedImage colors = image(FILES[index] + ".jpg");
        int width = colors.getWidth(), height = colors.getHeight();
        int[] argb = pixels(colors), clear = null;
        if (index != FAR) {
            int[] mask = image(FILES[index] + "-mask.png").getRaster().getSamples(0, 0, width, height, 0, (int[]) null);
            clear = new int[argb.length];
            for (int i = 0; i < argb.length; i++) clear[i] = mask[i] << 24;
        }
        if (small) {
            // Apart from each other, because the colours have to go on where the layer is clear: smoothing mixes them in at its edges.
            argb = ImageScaler.resize(argb, width, height, width / 2, height / 2);
            if (clear != null) clear = ImageScaler.resize(clear, width, height, width / 2, height / 2);
            width /= 2;
            height /= 2;
        }
        if (clear != null) for (int i = 0; i < argb.length; i++) argb[i] = argb[i] & 0xFFFFFF | clear[i] & 0xFF000000;
        cells[index] = cells(width, height, argb);
        return prepare(width, height, argb);
    }

    private static int[] pixels(BufferedImage image) {
        return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
    }

    private static BufferedImage image(String file) throws IOException {
        try (InputStream in = TitleScene.class.getResourceAsStream(FOLDER + file)) {
            BufferedImage image = in == null ? null : ImageIO.read(in);
            if (image == null) throw new FileNotFoundException(FOLDER + file);
            return image;
        }
    }

    @SuppressWarnings("unchecked")
    private void discard(Reading results) {
        for (int i = 0; i < IMAGES; i++) {
            Object picture = results.pictures.getAndSet(i, null);
            if (picture != null && !(picture instanceof Throwable)) discard((T) picture);
        }
    }

    /** Frees the memory. The next frame starts from the files again. */
    public final void release() {
        if (reading == null) return;
        Reading results = reading;
        reading = null;
        discard(results);
        if (uploaded > 0) delete();
        uploaded = 0;
        opacity = 0;
        failed = false;
    }
}
