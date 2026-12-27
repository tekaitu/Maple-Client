package dev.mapleclient.legacy.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.util.Identifier;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;

/** Minecraft 1.8.9 backend for Maple-UI's versioned draw-command buffer. */
final class MapleLegacyUiRenderer {
    private static final Identifier GLYPHS = new Identifier("maple_client_legacy", "textures/gui/glyphs.png");
    private final MinecraftClient client;
    private final TextRenderer font;
    private final Deque<Clip> clips = new ArrayDeque<Clip>();
    private int offsetX;
    private int offsetY;
    private int viewportWidth;
    private int viewportHeight;

    MapleLegacyUiRenderer(MinecraftClient client, TextRenderer font) {
        this.client = client;
        this.font = font;
    }

    void draw(byte[] frame, int offsetX, int offsetY, int viewportWidth, int viewportHeight) {
        if (frame == null || frame.length < 4) return;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
        this.viewportWidth = viewportWidth;
        this.viewportHeight = viewportHeight;
        clips.clear();

        boolean textureWasEnabled = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        boolean blendWasEnabled = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean scissorWasEnabled = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        ByteBuffer buffer = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
        int count = buffer.getInt();
        if (count < 0 || count > 4096) return;
        boolean cullWasEnabled = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        // Screen entry may inherit culling from a world/model pass. Maple's 2D triangle fans
        // must render regardless of that prior pass, then restore its state before returning.
        GL11.glDisable(GL11.GL_CULL_FACE);
        try {
            for (int index = 0; index < count; index++) {
                if (!buffer.hasRemaining()) throw new IllegalArgumentException("Truncated Maple-UI frame");
                int kind = buffer.get() & 0xFF;
                switch (kind) {
                    case 1:
                        drawRounded(buffer.getFloat(), buffer.getFloat(), buffer.getFloat(), buffer.getFloat(),
                            buffer.getFloat(), buffer.getInt(), buffer.getInt());
                        break;
                    case 2:
                        drawText(buffer, false);
                        break;
                    case 3:
                        pushClip(buffer.getFloat(), buffer.getFloat(), buffer.getFloat(), buffer.getFloat());
                        break;
                    case 4:
                        popClip();
                        break;
                    case 5:
                        drawStyledText(buffer);
                        break;
                    case 6:
                        drawGlyph(buffer.getInt(), buffer.getFloat(), buffer.getFloat(), buffer.getFloat(),
                            buffer.getFloat(), buffer.getInt());
                        break;
                    case 7:
                        drawShadow(buffer.getFloat(), buffer.getFloat(), buffer.getFloat(), buffer.getFloat(),
                            buffer.getFloat(), buffer.getFloat(), buffer.getInt());
                        break;
                    case 8:
                        drawGradient(buffer.getFloat(), buffer.getFloat(), buffer.getFloat(), buffer.getFloat(),
                            buffer.getInt(), buffer.getInt(), buffer.get() & 0xFF);
                        break;
                    case 9:
                        buffer.position(buffer.position() + 20); // Backdrop blur is not available in the 1.8.9 fixed-function pipeline.
                        break;
                    case 10:
                        drawMultiGradient(buffer);
                        break;
                    case 11:
                        skipTexture(buffer);
                        break;
                    case 12:
                        skipHostWidget(buffer);
                        break;
                    default:
                        throw new IllegalArgumentException("Unknown Maple-UI draw command " + kind);
                }
            }
        } catch (RuntimeException malformedFrame) {
            System.err.println("[Maple UI] Rejected malformed legacy draw frame: " + malformedFrame);
        } finally {
            clips.clear();
            if (scissorWasEnabled) GL11.glEnable(GL11.GL_SCISSOR_TEST); else GL11.glDisable(GL11.GL_SCISSOR_TEST);
            if (textureWasEnabled) GL11.glEnable(GL11.GL_TEXTURE_2D); else GL11.glDisable(GL11.GL_TEXTURE_2D);
            if (blendWasEnabled) GL11.glEnable(GL11.GL_BLEND); else GL11.glDisable(GL11.GL_BLEND);
            if (cullWasEnabled) GL11.glEnable(GL11.GL_CULL_FACE); else GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    private void drawText(ByteBuffer buffer, boolean styled) {
        float x = buffer.getFloat();
        float y = buffer.getFloat();
        int color = buffer.getInt();
        int alignment = buffer.get() & 0xFF;
        int size = buffer.get() & 0xFF;
        int length = buffer.getInt();
        String value = readString(buffer, length);
        float scale = size == 0 ? 0.82F : size == 2 ? 1.25F : 1.0F;
        drawTextValue(value, x, y, color, alignment, scale, false);
    }

    private void drawStyledText(ByteBuffer buffer) {
        float x = buffer.getFloat();
        float y = buffer.getFloat();
        int color = buffer.getInt();
        float fontSize = buffer.getFloat();
        buffer.getFloat(); // Shared line-height is used for layout; Minecraft's font renderer owns its glyph metrics.
        int alignment = buffer.get() & 0xFF;
        int weight = buffer.get() & 0xFF;
        int length = buffer.getInt();
        String value = readString(buffer, length);
        float scale = clamp(fontSize / 9.0F, 0.65F, 1.6F);
        drawTextValue(value, x, y, color, alignment, scale, weight == 1);
    }

    private void drawTextValue(String value, float x, float y, int color, int alignment, float scale, boolean medium) {
        int measured = font.getStringWidth(value);
        float drawX = x;
        if (alignment == 1) drawX -= measured * scale * 0.5F;
        else if (alignment == 2) drawX -= measured * scale;
        GL11.glPushMatrix();
        GL11.glTranslatef(offsetX + drawX, offsetY + y, 0.0F);
        GL11.glScalef(scale, scale, 1.0F);
        font.draw(value, 0, 0, color);
        if (medium) font.draw(value, 1, 0, color);
        GL11.glPopMatrix();
    }

    private void drawRounded(float x, float y, float width, float height, float radius, int fill, int border) {
        if (width <= 0.0F || height <= 0.0F) return;
        float px = offsetX + x;
        float py = offsetY + y;
        if ((border >>> 24) != 0) {
            roundedShape(px, py, width, height, radius, border);
            roundedShape(px + 1.0F, py + 1.0F, width - 2.0F, height - 2.0F, Math.max(0.0F, radius - 1.0F), fill);
        } else {
            roundedShape(px, py, width, height, radius, fill);
        }
    }

    private void roundedShape(float x, float y, float width, float height, float radius, int color) {
        if (width <= 0.0F || height <= 0.0F || (color >>> 24) == 0) return;
        float r = Math.min(Math.max(0.0F, radius), Math.min(width, height) * 0.5F);
        if (r < 0.5F) {
            quad(x, y, width, height, color, color, color, color);
            return;
        }
        beginSolid();
        setColor(color);
        GL11.glBegin(GL11.GL_TRIANGLE_FAN);
        GL11.glVertex2f(x + width * 0.5F, y + height * 0.5F);
        corner(x + r, y + r, r, 180.0, 270.0);
        corner(x + width - r, y + r, r, 270.0, 360.0);
        corner(x + width - r, y + height - r, r, 0.0, 90.0);
        corner(x + r, y + height - r, r, 90.0, 180.0);
        // A triangle fan does not close its final edge implicitly. Repeat the first perimeter
        // point so the left edge is filled instead of leaving a diagonal wedge through the shape.
        GL11.glVertex2f(x, y + r);
        GL11.glEnd();
        endSolid();
    }

    private static void corner(float cx, float cy, float radius, double from, double to) {
        for (int step = 0; step <= 6; step++) {
            double angle = Math.toRadians(from + (to - from) * step / 6.0);
            GL11.glVertex2f(cx + (float) Math.cos(angle) * radius, cy + (float) Math.sin(angle) * radius);
        }
    }

    private void drawShadow(float x, float y, float width, float height, float radius, float spread, int color) {
        if (spread <= 0.0F || (color >>> 24) == 0) return;
        int alpha = (color >>> 24) & 0xFF;
        int rgb = color & 0x00FFFFFF;
        for (int layer = 4; layer >= 1; layer--) {
            float inset = spread * layer / 4.0F;
            int layerAlpha = (int) (alpha * (5 - layer) / 24.0F);
            roundedShape(offsetX + x - inset, offsetY + y - inset, width + inset * 2.0F,
                height + inset * 2.0F, radius + inset, (layerAlpha << 24) | rgb);
        }
    }

    private void drawGradient(float x, float y, float width, float height, int start, int end, int axis) {
        if (width <= 0.0F || height <= 0.0F) return;
        if (axis == 0) quad(offsetX + x, offsetY + y, width, height, start, end, end, start);
        else quad(offsetX + x, offsetY + y, width, height, start, start, end, end);
    }

    private void drawMultiGradient(ByteBuffer buffer) {
        float x = buffer.getFloat();
        float y = buffer.getFloat();
        float width = buffer.getFloat();
        float height = buffer.getFloat();
        int axis = buffer.get() & 0xFF;
        int stops = buffer.get() & 0xFF;
        if (stops < 2 || stops > 8 || buffer.remaining() < stops * 8) throw new IllegalArgumentException("Invalid gradient stops");
        float previous = -1.0F;
        float[] positions = new float[stops];
        int[] colors = new int[stops];
        for (int i = 0; i < stops; i++) {
            positions[i] = buffer.getFloat();
            colors[i] = buffer.getInt();
            if (positions[i] < previous || positions[i] < 0.0F || positions[i] > 1.0F) throw new IllegalArgumentException("Invalid gradient stop position");
            previous = positions[i];
        }
        for (int i = 0; i < stops - 1; i++) {
            float from = positions[i];
            float to = positions[i + 1];
            if (to <= from) continue;
            if (axis == 0) drawGradient(x + width * from, y, width * (to - from), height, colors[i], colors[i + 1], 0);
            else drawGradient(x, y + height * from, width, height * (to - from), colors[i], colors[i + 1], 1);
        }
    }

    private void drawGlyph(int glyph, float x, float y, float width, float height, int tint) {
        int index = Math.floorMod(glyph, 64);
        client.getTextureManager().bindTexture(GLYPHS);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        setColor(tint);
        float u0 = (index % 8) / 8.0F;
        float v0 = (index / 8) / 8.0F;
        float u1 = u0 + 0.125F;
        float v1 = v0 + 0.125F;
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(u0, v0); GL11.glVertex2f(offsetX + x, offsetY + y);
        GL11.glTexCoord2f(u0, v1); GL11.glVertex2f(offsetX + x, offsetY + y + height);
        GL11.glTexCoord2f(u1, v1); GL11.glVertex2f(offsetX + x + width, offsetY + y + height);
        GL11.glTexCoord2f(u1, v0); GL11.glVertex2f(offsetX + x + width, offsetY + y);
        GL11.glEnd();
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private void pushClip(float x, float y, float width, float height) {
        Clip next = new Clip(x + offsetX, y + offsetY, width, height);
        if (!clips.isEmpty()) next = next.intersect(clips.peek());
        clips.push(next);
        applyClip(next);
    }

    private void popClip() {
        if (!clips.isEmpty()) clips.pop();
        if (clips.isEmpty()) GL11.glDisable(GL11.GL_SCISSOR_TEST);
        else applyClip(clips.peek());
    }

    private void applyClip(Clip clip) {
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        float framebufferScaleX = Display.getWidth() / (float) Math.max(1, viewportWidth);
        float framebufferScaleY = Display.getHeight() / (float) Math.max(1, viewportHeight);
        int left = (int) Math.floor(clip.x * framebufferScaleX);
        int bottom = (int) Math.floor(Display.getHeight() - (clip.y + clip.height) * framebufferScaleY);
        int width = Math.max(0, (int) Math.ceil(clip.width * framebufferScaleX));
        int height = Math.max(0, (int) Math.ceil(clip.height * framebufferScaleY));
        GL11.glScissor(left, bottom, width, height);
    }

    private void quad(float x, float y, float width, float height, int topLeft, int topRight, int bottomRight, int bottomLeft) {
        beginSolid();
        GL11.glBegin(GL11.GL_QUADS);
        setColor(topLeft); GL11.glVertex2f(x, y);
        setColor(bottomLeft); GL11.glVertex2f(x, y + height);
        setColor(bottomRight); GL11.glVertex2f(x + width, y + height);
        setColor(topRight); GL11.glVertex2f(x + width, y);
        GL11.glEnd();
        endSolid();
    }

    private static void beginSolid() {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
    }

    private static void endSolid() {
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }

    private static void setColor(int argb) {
        GL11.glColor4f(((argb >> 16) & 0xFF) / 255.0F, ((argb >> 8) & 0xFF) / 255.0F,
            (argb & 0xFF) / 255.0F, ((argb >>> 24) & 0xFF) / 255.0F);
    }

    private static String readString(ByteBuffer buffer, int length) {
        if (length < 0 || length > buffer.remaining()) throw new IllegalArgumentException("Invalid text length");
        byte[] bytes = new byte[length];
        buffer.get(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static void skipTexture(ByteBuffer buffer) {
        if (buffer.remaining() < 24) throw new IllegalArgumentException("Truncated texture command");
        buffer.position(buffer.position() + 24);
    }

    private static void skipHostWidget(ByteBuffer buffer) {
        if (buffer.remaining() < 20) throw new IllegalArgumentException("Truncated host widget command");
        buffer.position(buffer.position() + 20);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static final class Clip {
        private final float x;
        private final float y;
        private final float width;
        private final float height;

        private Clip(float x, float y, float width, float height) {
            this.x = x;
            this.y = y;
            this.width = Math.max(0.0F, width);
            this.height = Math.max(0.0F, height);
        }

        private Clip intersect(Clip other) {
            float left = Math.max(x, other.x);
            float top = Math.max(y, other.y);
            float right = Math.min(x + width, other.x + other.width);
            float bottom = Math.min(y + height, other.y + other.height);
            return new Clip(left, top, Math.max(0.0F, right - left), Math.max(0.0F, bottom - top));
        }
    }
}
