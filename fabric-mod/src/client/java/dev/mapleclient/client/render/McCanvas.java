package dev.mapleclient.client.render;

import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.core.perf.PerfCounters;
import dev.mapleclient.core.render.Canvas;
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
    private final Quads quads = new Quads();
    private GuiGraphics g;
    private boolean inPixels;
    /** The texture of the shape being drawn; null while it has no corners. */
    private CornerTextures.Page page;

    private McCanvas() { }

    public static McCanvas of(GuiGraphics graphics) {
        INSTANCE.g = graphics;
        return INSTANCE;
    }

    @Override public int scale() { return Math.max(1, Minecraft.getInstance().getWindow().getGuiScale()); }

    /** Everything drawn until {@link #endPixels()} becomes one GUI element, which keeps large pages fast. */
    @Override public void beginPixels() {
        int s = scale();
        g.pose().pushMatrix();
        g.pose().scale(1f / s, 1f / s);
        inPixels = true;
        page = null;
    }

    @Override public void endPixels() {
        flush();
        inPixels = false;
        g.pose().popMatrix();
    }

    private void flush() {
        if (!quads.isEmpty()) quads.submit(g, (page == null ? CornerTextures.white() : page).setup());
        page = null;
    }

    @Override public void fill(int x0, int y0, int x1, int y1, int argb) {
        PerfCounters.fills++;
        if (inPixels) quads.add(x0, y0, x1, y1, CornerTextures.WHITE, CornerTextures.WHITE, CornerTextures.WHITE, CornerTextures.WHITE, argb, argb);
        else g.fill(x0, y0, x1, y1, argb);
    }

    @Override public void cornerMask(int r, int t, int qx, int qy, int x, int y, int argb) {
        if (!inPixels) throw new IllegalStateException("Corners are drawn in screen pixels");
        PerfCounters.masks++;
        CornerTextures.Mask mask = CornerTextures.get(r, t);
        if (page != mask.page()) {
            if (page != null) flush();
            page = mask.page();
        }
        // The texture holds the top left corner; the others are the same picture mirrored.
        quads.add(x, y, x + r, y + r, qx == 0 ? mask.u0() : mask.u1(), qy == 0 ? mask.v0() : mask.v1(),
            qx == 0 ? mask.u1() : mask.u0(), qy == 0 ? mask.v1() : mask.v0(), argb, argb);
    }

    /** Fills a rectangle, given in GUI units, from one colour at the left to another at the right. */
    public void horizontalGradient(int x0, int y0, int x1, int y1, int left, int right) {
        int s = scale();
        beginPixels();
        PerfCounters.fills++;
        quads.add(x0 * s, y0 * s, x1 * s, y1 * s, CornerTextures.WHITE, CornerTextures.WHITE, CornerTextures.WHITE, CornerTextures.WHITE, left, right);
        endPixels();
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
            case HUD -> g.drawString(font, MapleUi.GAME.get(text), x, y, argb, shadow);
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
