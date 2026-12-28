package dev.mapleclient.client.render;

import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.core.perf.PerfCounters;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.PixelBounds;
import dev.mapleclient.core.text.TextStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * The Minecraft 1.21.11 implementation of {@link Canvas}: every call is forwarded to {@link GuiGraphics}, i.e. Minecraft's own
 * GUI pipeline. Maple owns no renderer, so a change of graphics backend underneath (OpenGL to Vulkan) is Mojang's to absorb.
 *
 * <p>A single instance is reused (no allocation per draw call); it is bound to the frame's {@code GuiGraphics} by {@link #of}.
 * Render thread only.
 */
public final class McCanvas implements Canvas {
    private static final McCanvas INSTANCE = new McCanvas();
    private GuiGraphics g;

    private McCanvas() { }

    public static McCanvas of(GuiGraphics graphics) {
        INSTANCE.g = graphics;
        return INSTANCE;
    }

    @Override public int scale() { return Math.max(1, Minecraft.getInstance().getWindow().getGuiScale()); }

    @Override public void beginPixels() {
        int s = scale();
        g.pose().pushMatrix();
        g.pose().scale(1f / s, 1f / s);
    }

    @Override public void endPixels() { g.pose().popMatrix(); }

    /**
     * Minecraft orders GUI elements by their bounds in whole GUI units and rounds the size, not the far edge. A rectangle between
     * two units can therefore end past its bounds, and a thin outline drawn there later lands underneath it. Such a rectangle is
     * cut at its last whole unit, which gives both parts exact bounds.
     */
    @Override public void fill(int x0, int y0, int x1, int y1, int argb) {
        int s = scale();
        int cutX = PixelBounds.cut(x0, x1, s), cutY = PixelBounds.cut(y0, y1, s);
        quad(x0, y0, cutX, cutY, argb);
        if (cutX < x1) quad(cutX, y0, x1, cutY, argb);
        if (cutY < y1) quad(x0, cutY, cutX, y1, argb);
        if (cutX < x1 && cutY < y1) quad(cutX, cutY, x1, y1, argb);
    }

    private void quad(int x0, int y0, int x1, int y1, int argb) {
        PerfCounters.fills++;
        g.fill(x0, y0, x1, y1, argb);
    }

    @Override public void cornerMask(int r, int t, int qx, int qy, int x, int y, int argb) {
        PerfCounters.masks++;
        r = Math.max(1, Math.min(64, r));
        t = Math.max(0, Math.min(r, t));
        Identifier tex = CornerTextures.get(r, t);
        int size = r * 2;
        g.blit(RenderPipelines.GUI_TEXTURED, tex, x, y, (float) (qx * r), (float) (qy * r), r, r, r, r, size, size, argb);
    }

    @Override public void icon(int index, int x, int y, int size, int argb) {
        PerfCounters.icons++;
        MapleAssetTextures.drawGlyph(g, index, x, y, size, argb);
    }


    @Override public boolean effectIcon(String sprite, int x, int y, int size) {
        if (sprite == null || sprite.isEmpty()) return false;
        PerfCounters.icons++;
        g.blitSprite(RenderPipelines.GUI_TEXTURED, Identifier.fromNamespaceAndPath("minecraft", "mob_effect/" + sprite), x, y, size, size);
        return true;
    }

    @Override public void item(Object stack, int x, int y) { g.renderItem((net.minecraft.world.item.ItemStack) stack, x, y); }

    @Override public void text(String text, TextStyle style, int x, int y, int argb, boolean shadow) {
        PerfCounters.texts++;
        var font = Minecraft.getInstance().font;
        switch (style) {
            case BODY -> g.drawString(font, MapleUi.body(text), x, y + MapleUi.NUDGE, argb, shadow);
            case SMALL -> g.drawString(font, MapleUi.small(text), x, y + MapleUi.NUDGE, argb, shadow);
            case HEADING -> g.drawString(font, MapleUi.heading(text), x, y, argb, false);
            case HUD -> g.drawString(font, text, x, y, argb, shadow);
        }
    }

    @Override public void gameText(Object text, int x, int y, boolean shadow) {
        PerfCounters.texts++;
        var font = Minecraft.getInstance().font;
        if (text instanceof net.minecraft.network.chat.Component component) g.drawString(font, component, x, y, 0xFFFFFFFF, shadow);
        else g.drawString(font, String.valueOf(text), x, y, 0xFFFFFFFF, shadow);
    }

    @Override public void pushTransform(float x, float y, float scale) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
    }

    @Override public void popTransform() { g.pose().popMatrix(); }

    /** The underlying graphics context, for client-only drawing (item stacks and similar) that Core cannot express. */
    public GuiGraphics graphics() { return g; }

    @Override public void pushClip(int x, int y, int w, int h) {
        PerfCounters.clips++;
        g.enableScissor(x, y, x + w, y + h);
    }

    @Override public void popClip() { g.disableScissor(); }
}
