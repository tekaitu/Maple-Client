package dev.mapleclient.core.ui;

import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.render.ModIcons;
import dev.mapleclient.core.render.Shapes;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The single reader of Maple-UI's draw-command stream, shared by every Minecraft adapter.
 *
 * <p>A frame is decoded and validated completely before anything is drawn, so a malformed frame never leaves half a screen or an
 * unbalanced clip behind. The decoded commands are retained: when the next frame carries the same bytes, which is the normal case
 * for a menu nobody is touching, {@link #update} keeps the existing commands and allocates nothing.
 *
 * <p>Structural errors (unknown command, truncated payload, unbalanced clips) reject the frame. A command whose geometry is empty
 * or not finite is dropped on its own, because one collapsed element must not blank the whole screen.
 */
public final class UiFrame {
    /** Upper bound on commands per frame; larger counts mean a corrupt stream. */
    public static final int MAX_COMMANDS = 4096;
    /** Float noise below this does not push a clip to the next GUI unit. */
    private static final float SNAP = 0.01f;
    private static final float BORDER_WIDTH = 0.5f;

    private byte[] encoded;
    private List<Command> commands = Collections.emptyList();

    /** One decoded drawing step. */
    private interface Command { void draw(UiFrameHost host); }

    private static final class PushClip implements Command {
        private final int x, y, width, height;
        PushClip(float x, float y, float width, float height) {
            // Clips are whole GUI units: grow outward, or an outline on a fractional edge loses its last pixels.
            this.x = (int) Math.floor(x + SNAP);
            this.y = (int) Math.floor(y + SNAP);
            this.width = width > 0 ? Math.max(0, (int) Math.ceil(x + width - SNAP) - this.x) : 0;
            this.height = height > 0 ? Math.max(0, (int) Math.ceil(y + height - SNAP) - this.y) : 0;
        }
        @Override public void draw(UiFrameHost host) { host.canvas().pushClip(x, y, width, height); }
    }

    private static final Command POP_CLIP = new Command() {
        @Override public void draw(UiFrameHost host) { host.canvas().popClip(); }
    };

    /**
     * Replaces the retained commands with {@code frame}. Returns false when the bytes match the previous frame and nothing had to
     * be decoded.
     *
     * @throws IllegalArgumentException if the stream is malformed; the frame is then empty until the next valid update
     */
    public boolean update(byte[] frame) {
        if (frame != null && Arrays.equals(frame, encoded)) return false;
        encoded = null;
        commands = Collections.emptyList();
        if (frame == null) return true;
        try {
            commands = decode(ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN));
        } catch (BufferUnderflowException truncated) {
            throw new IllegalArgumentException("Truncated Maple UI frame", truncated);
        }
        encoded = frame;
        return true;
    }

    /** Draws the retained commands. Clips opened by the frame are always closed, even if the host throws part-way. */
    public void draw(UiFrameHost host) {
        int openClips = 0;
        try {
            for (int i = 0; i < commands.size(); i++) {
                Command command = commands.get(i);
                command.draw(host);
                if (command instanceof PushClip) openClips++;
                else if (command == POP_CLIP) openClips--;
            }
        } finally {
            while (openClips-- > 0) host.canvas().popClip();
        }
    }

    /** Number of drawing steps retained after dropping empty ones. */
    public int size() { return commands.size(); }

    private static List<Command> decode(ByteBuffer in) {
        int count = in.getInt();
        if (count < 0 || count > MAX_COMMANDS) throw new IllegalArgumentException("Invalid Maple UI command count " + count);
        List<Command> out = new ArrayList<Command>(count);
        int openClips = 0;
        for (int i = 0; i < count; i++) {
            int kind = in.get() & 0xFF;
            Command command;
            switch (kind) {
                case 1: command = surface(in); break;
                case 2: command = plainText(in); break;
                case 3:
                    command = new PushClip(in.getFloat(), in.getFloat(), in.getFloat(), in.getFloat());
                    openClips++;
                    break;
                case 4:
                    if (--openClips < 0) throw new IllegalArgumentException("Maple UI frame closes a clip it never opened");
                    command = POP_CLIP;
                    break;
                case 5: command = styledText(in); break;
                case 6: command = icon(in); break;
                case 7: command = shadow(in); break;
                case 8: command = gradient(in); break;
                case 9: command = blur(in); break;
                case 10: command = multiStopGradient(in); break;
                case 11: command = texture(in); break;
                case 12: command = hostWidget(in); break;
                default: throw new IllegalArgumentException("Unknown Maple UI draw command " + kind);
            }
            if (command != null) out.add(command);
        }
        if (openClips != 0) throw new IllegalArgumentException("Maple UI frame leaves " + openClips + " clips open");
        if (in.hasRemaining()) throw new IllegalArgumentException("Maple UI frame has " + in.remaining() + " trailing bytes");
        return out;
    }

    private static Command surface(ByteBuffer in) {
        final float x = in.getFloat(), y = in.getFloat(), w = in.getFloat(), h = in.getFloat(), radius = in.getFloat();
        final int fill = in.getInt(), border = in.getInt();
        if (!drawable(x, y, w, h) || !finite(radius)) return null;
        return new Command() {
            @Override public void draw(UiFrameHost host) {
                Shapes.fillRound(host.canvas(), x, y, w, h, radius, fill);
                if (border != 0) Shapes.strokeRound(host.canvas(), x, y, w, h, radius, BORDER_WIDTH, border);
            }
        };
    }

    private static Command shadow(ByteBuffer in) {
        final float x = in.getFloat(), y = in.getFloat(), w = in.getFloat(), h = in.getFloat();
        final float radius = in.getFloat(), spread = in.getFloat();
        final int color = in.getInt();
        if (!drawable(x, y, w, h) || !finite(radius) || !finite(spread) || radius < 0 || spread <= 0 || spread > 64) return null;
        return new Command() {
            @Override public void draw(UiFrameHost host) { Shapes.shadow(host.canvas(), x, y, w, h, radius, spread, color); }
        };
    }

    private static Command plainText(ByteBuffer in) {
        float x = in.getFloat(), y = in.getFloat();
        int color = in.getInt();
        int align = in.get() & 0xFF, size = in.get() & 0xFF;
        String value = string(in);
        if (size > 2) throw new IllegalArgumentException("Invalid Maple UI text size " + size);
        // The legacy command names a size class; these are the matching logical font sizes.
        return text(value, x, y, color, size == 0 ? 7f : size == 1 ? 9f : 12f, UiFrameHost.WEIGHT_MEDIUM, align);
    }

    private static Command styledText(ByteBuffer in) {
        float x = in.getFloat(), y = in.getFloat();
        int color = in.getInt();
        float fontSize = in.getFloat();
        in.getFloat(); // Line height only matters to layout, which has already happened.
        int align = in.get() & 0xFF, weight = in.get() & 0xFF;
        return text(string(in), x, y, color, fontSize, weight, align);
    }

    private static Command text(final String value, final float x, final float y, final int color, final float fontSize,
                                final int weight, final int align) {
        if (align > UiFrameHost.ALIGN_RIGHT || weight > UiFrameHost.WEIGHT_BOLD) {
            throw new IllegalArgumentException("Invalid Maple UI text style");
        }
        if (value.isEmpty() || !finite(x) || !finite(y) || !finite(fontSize) || fontSize < 4 || fontSize > 64) return null;
        return new Command() {
            @Override public void draw(UiFrameHost host) { host.text(value, x, y, color, fontSize, weight, align); }
        };
    }

    private static Command icon(ByteBuffer in) {
        final int glyph = in.getInt();
        float x = in.getFloat(), y = in.getFloat(), w = in.getFloat(), h = in.getFloat();
        final int color = in.getInt();
        if ((glyph < 0 || glyph >= Icons.COUNT) && !ModIcons.isLarge(glyph) || !drawable(x, y, w, h)) return null;
        final int left = Math.round(x), top = Math.round(y), size = Math.max(1, Math.round(Math.min(w, h)));
        return new Command() {
            @Override public void draw(UiFrameHost host) { host.canvas().icon(glyph, left, top, size, color); }
        };
    }

    private static Command gradient(ByteBuffer in) {
        final float x = in.getFloat(), y = in.getFloat(), w = in.getFloat(), h = in.getFloat();
        final int start = in.getInt(), end = in.getInt();
        final boolean horizontal = horizontal(in);
        if (!drawable(x, y, w, h)) return null;
        return new Command() {
            @Override public void draw(UiFrameHost host) { host.gradient(x, y, w, h, start, end, horizontal); }
        };
    }

    private static Command multiStopGradient(ByteBuffer in) {
        final float x = in.getFloat(), y = in.getFloat(), w = in.getFloat(), h = in.getFloat();
        final boolean horizontal = horizontal(in);
        final int stops = in.get() & 0xFF;
        if (stops < 2 || stops > 8) throw new IllegalArgumentException("Invalid Maple UI gradient stop count " + stops);
        final float[] at = new float[stops];
        final int[] colors = new int[stops];
        for (int i = 0; i < stops; i++) {
            at[i] = in.getFloat();
            colors[i] = in.getInt();
            if (!(at[i] >= (i == 0 ? 0f : at[i - 1]) && at[i] <= 1f)) {
                throw new IllegalArgumentException("Invalid Maple UI gradient stop position " + at[i]);
            }
        }
        if (!drawable(x, y, w, h)) return null;
        return new Command() {
            @Override public void draw(UiFrameHost host) {
                for (int i = 1; i < stops; i++) {
                    float span = at[i] - at[i - 1];
                    if (span <= 0) continue;
                    if (horizontal) host.gradient(x + w * at[i - 1], y, w * span, h, colors[i - 1], colors[i], true);
                    else host.gradient(x, y + h * at[i - 1], w, h * span, colors[i - 1], colors[i], false);
                }
            }
        };
    }

    private static Command blur(ByteBuffer in) {
        final float x = in.getFloat(), y = in.getFloat(), w = in.getFloat(), h = in.getFloat(), radius = in.getFloat(), corner = in.getFloat();
        if (!drawable(x, y, w, h) || !finite(radius) || radius < 0.5f || radius > 32f || !finite(corner)) return null;
        return new Command() {
            @Override public void draw(UiFrameHost host) { host.backdropBlur(x, y, w, h, radius, corner); }
        };
    }

    private static Command texture(ByteBuffer in) {
        final int handle = in.getInt();
        final float x = in.getFloat(), y = in.getFloat(), w = in.getFloat(), h = in.getFloat();
        final int tint = in.getInt();
        if (handle <= 0 || !drawable(x, y, w, h)) return null;
        return new Command() {
            @Override public void draw(UiFrameHost host) { host.texture(handle, x, y, w, h, tint); }
        };
    }

    private static Command hostWidget(ByteBuffer in) {
        final int id = in.getInt();
        final float x = in.getFloat(), y = in.getFloat(), w = in.getFloat(), h = in.getFloat();
        final int flags = in.getInt();
        if (id < 0 || !drawable(x, y, w, h)) return null;
        return new Command() {
            @Override public void draw(UiFrameHost host) { host.hostWidget(id, x, y, w, h, flags); }
        };
    }

    private static boolean horizontal(ByteBuffer in) {
        int axis = in.get() & 0xFF;
        if (axis > 1) throw new IllegalArgumentException("Invalid Maple UI gradient axis " + axis);
        return axis == 0;
    }

    private static String string(ByteBuffer in) {
        int length = in.getInt();
        if (length < 0 || length > in.remaining()) throw new IllegalArgumentException("Invalid Maple UI text length " + length);
        byte[] bytes = new byte[length];
        in.get(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static boolean drawable(float x, float y, float w, float h) {
        return finite(x) && finite(y) && finite(w) && finite(h) && w > 0 && h > 0;
    }

    private static boolean finite(float value) { return !Float.isNaN(value) && !Float.isInfinite(value); }
}
