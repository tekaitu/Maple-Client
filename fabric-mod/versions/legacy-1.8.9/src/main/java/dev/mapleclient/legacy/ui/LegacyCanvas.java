package dev.mapleclient.legacy.ui;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.client.nativeui.MapleUiNative;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.CornerMask;
import dev.mapleclient.core.render.IconSheet;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.render.ModIcons;
import dev.mapleclient.core.render.ImageScaler;
import dev.mapleclient.core.server.Country;
import dev.mapleclient.core.text.TextMetrics;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.ui.UiFrameHost;
import dev.mapleclient.core.ui.UiType;
import dev.mapleclient.legacy.hud.LegacyModContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.Window;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import org.lwjgl.opengl.GL11;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Minecraft 1.8.9 implementation of Maple's {@link Canvas} and frame host.
 *
 * <p>Everything is an axis-aligned quad cut from {@link LegacyAtlas}. Clips are applied to the quads on the CPU rather than with
 * the scissor test, so nothing interrupts the batch and a menu is normally one draw call. All GL state goes through
 * {@code GlStateManager}: 1.8.9 caches state there, and changing it behind its back makes later vanilla drawing pick up stale
 * colours and textures. Render thread only.
 */
public final class LegacyCanvas implements Canvas, UiFrameHost, TextMetrics, MapleUiNative.HostTextMeasurer {
    private static final String ICON_SHEET = "/assets/maple_core/" + IconSheet.PATH;

    private static final String MARK = "/assets/maple_core/textures/gui/maple-mark.png";
    /** The handle Maple-UI uses for the Maple mark. */
    static final int MARK_HANDLE = 1;
    /** Minecraft's font sheet: 16 by 16 cells of 8 units, with ASCII characters at their own code. Also its atlas key. */
    private static final Identifier FONT = new Identifier("textures/font/ascii.png");
    private static final Identifier INVENTORY = new Identifier("textures/gui/container/inventory.png");

    /** Draws content the host owns, such as a live HUD widget, inside a Maple-UI frame. */
    interface HostWidgets { void draw(LegacyCanvas canvas, int id, float x, float y, float width, float height, int flags); }

    private static LegacyCanvas shared;
    /** Set when resource packs were reloaded, which can replace the Minecraft font. */
    private static boolean fontChanged;
    private HostWidgets hostWidgets;
    private BufferedImage mark;
    /** Texels per font unit in {@link #FONT}; 0 until it is read, negative when Minecraft has to draw the text itself. */
    private double fontTexels;

    /** The canvas every Maple surface draws with, set up for the current GUI scale and font choice. About 4 MB of texture memory. */
    public static LegacyCanvas shared() {
        MinecraftClient game = MinecraftClient.getInstance();
        if (shared == null) shared = new LegacyCanvas(game.textRenderer);
        shared.configure(new Window(game).getScaleFactor(), Appearance.minecraftFont(LegacyModContext.INSTANCE.config()));
        return shared;
    }

    private final LegacyAtlas atlas = new LegacyAtlas();
    private final TextRenderer vanillaFont;
    private final Deque<double[]> clips = new ArrayDeque<double[]>();
    private final Deque<double[]> transforms = new ArrayDeque<double[]>();
    private LegacyFont inter;
    /** Larger or smaller faces for headings, by their zoom. */
    private final Map<Double, LegacyFont> zoomed = new HashMap<Double, LegacyFont>();
    private boolean interUnavailable;
    private boolean vanillaText;
    private IconSheet icons;
    private final ModIcons modIcons = new ModIcons();
    private int scale = 1;
    private boolean pixelSpace;
    private boolean batching;
    private double originX, originY, zoom = 1;
    private int drawCalls;

    private LegacyCanvas(TextRenderer vanillaFont) { this.vanillaFont = vanillaFont; }

    // ---- frame ----------------------------------------------------------------------------------------------------

    /** Prepares measuring and drawing for a GUI scale and the player's font preference. */
    private void configure(int guiScale, boolean useMinecraftFont) {
        vanillaText = useMinecraftFont;
        if (guiScale != scale || fontChanged) {
            fontChanged = false;
            fontTexels = 0;
            // Everything in the atlas was rasterized for the previous pixel size.
            scale = guiScale;
            atlas.close();
            zoomed.clear();
        }
        if (inter == null && !interUnavailable) {
            try {
                inter = LegacyFont.load(scale);
            } catch (IOException | LinkageError error) {
                interUnavailable = true;
                System.err.println("[Maple UI] Inter is unavailable, using the Minecraft font: " + error);
            }
        }
        if (inter != null) inter = inter.withScale(scale);
    }

    /** Starts a frame whose logical origin is at the given GUI position. */
    public void begin(int x, int y, HostWidgets widgets) {
        hostWidgets = widgets;
        originX = x;
        originY = y;
        zoom = 1;
        pixelSpace = false;
        clips.clear();
        transforms.clear();
        drawCalls = 0;
        atlas.texture();
        state();
    }

    /** Resource packs were reloaded. */
    public static void fontChanged() { fontChanged = true; }

    private static void state() {
        GlStateManager.enableTexture();
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        // Vanilla discards fragments below 10% alpha, which would eat shadows and the edges of text.
        GlStateManager.disableAlphaTest();
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        // Items in the hotbar have written depth that would cut holes into widgets drawn over them.
        GlStateManager.disableDepthTest();
    }

    public void end() {
        flush();
        hostWidgets = null;
        GlStateManager.enableDepthTest();
        GlStateManager.shadeModel(GL11.GL_FLAT);
        GlStateManager.enableAlphaTest();
        GlStateManager.disableBlend();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    /** Draw calls issued since {@link #begin}. */
    int drawCalls() { return drawCalls; }

    private void flush() {
        if (!batching) return;
        batching = false;
        GlStateManager.bindTexture(atlas.texture());
        Tessellator.getInstance().draw();
        drawCalls++;
    }

    // ---- quads ----------------------------------------------------------------------------------------------------

    /** Queues a quad given in absolute GUI units, clipping geometry, texture coordinates and gradient together. */
    private void quad(double x0, double y0, double x1, double y1, double u0, double v0, double u1, double v1,
                      int start, int end, boolean horizontal) {
        if (x1 <= x0 || y1 <= y0) return;
        double left = 0, top = 0, right = 1, bottom = 1;
        double[] clip = clips.peek();
        if (clip != null) {
            left = Math.max(0, (clip[0] - x0) / (x1 - x0));
            top = Math.max(0, (clip[1] - y0) / (y1 - y0));
            right = Math.min(1, (clip[2] - x0) / (x1 - x0));
            bottom = Math.min(1, (clip[3] - y0) / (y1 - y0));
            if (right <= left || bottom <= top) return;
        }
        BufferBuilder buffer = Tessellator.getInstance().getBuffer();
        if (!batching) {
            buffer.begin(GL11.GL_QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
            batching = true;
        }
        vertex(buffer, x0, y0, x1, y1, u0, v0, u1, v1, left, top, start, end, horizontal);
        vertex(buffer, x0, y0, x1, y1, u0, v0, u1, v1, left, bottom, start, end, horizontal);
        vertex(buffer, x0, y0, x1, y1, u0, v0, u1, v1, right, bottom, start, end, horizontal);
        vertex(buffer, x0, y0, x1, y1, u0, v0, u1, v1, right, top, start, end, horizontal);
    }

    private void vertex(BufferBuilder buffer, double x0, double y0, double x1, double y1, double u0, double v0,
                               double u1, double v1, double tx, double ty, int start, int end, boolean horizontal) {
        double blend = horizontal ? tx : ty;
        buffer.vertex(x0 + (x1 - x0) * tx, y0 + (y1 - y0) * ty, 0)
            .texture((u0 + (u1 - u0) * tx) / atlas.size(), (v0 + (v1 - v0) * ty) / atlas.size())
            .color(channel(start, end, 16, blend), channel(start, end, 8, blend), channel(start, end, 0, blend),
                channel(start, end, 24, blend))
            .next();
    }

    private static int channel(int start, int end, int shift, double blend) {
        int a = start >>> shift & 0xFF, b = end >>> shift & 0xFF;
        return a == b ? a : (int) Math.round(a + (b - a) * blend);
    }

    private double absoluteX(double x) { return originX + x * zoom; }
    private double absoluteY(double y) { return originY + y * zoom; }
    /** GUI units covered by one unit of the current space. */
    private double unit() { return pixelSpace ? 1.0 / scale : 1.0; }

    private void solid(double x0, double y0, double x1, double y1, int start, int end, boolean horizontal) {
        LegacyAtlas.Region white = atlas.white();
        // Sampling the texel centre keeps every fragment inside the single white texel.
        double u = white.x + 0.5, v = white.y + 0.5;
        quad(absoluteX(x0), absoluteY(y0), absoluteX(x1), absoluteY(y1), u, v, u, v, start, end, horizontal);
    }

    /** Draws an atlas image with its origin at a whole screen pixel, one texel per pixel. */
    private void image(LegacyAtlas.Region region, long pixelX, long pixelY, int argb) {
        double x = (pixelX + region.offsetX) / (double) scale, y = (pixelY + region.offsetY) / (double) scale;
        quad(x, y, x + region.width / (double) scale, y + region.height / (double) scale, region.x, region.y,
            region.x + region.width, region.y + region.height, argb, argb, false);
    }

    private LegacyAtlas.Region store(Object key, LegacyAtlas.Image image) {
        LegacyAtlas.Region region = atlas.put(key, image);
        if (region != null) return region;
        flush();
        atlas.makeRoom();
        return atlas.put(key, image);
    }

    // ---- Canvas ---------------------------------------------------------------------------------------------------

    @Override public int scale() { return scale; }
    @Override public void beginPixels() { pixelSpace = true; }
    @Override public void endPixels() { pixelSpace = false; }

    @Override public void fill(int x0, int y0, int x1, int y1, int argb) {
        double unit = unit();
        solid(x0 * unit, y0 * unit, x1 * unit, y1 * unit, argb, argb, false);
    }

    @Override public void cornerMask(int r, int t, int qx, int qy, int x, int y, int argb) {
        int radius = Math.max(1, Math.min(64, r)), thickness = Math.max(0, Math.min(radius, t));
        Integer key = radius * 1024 + thickness;
        LegacyAtlas.Region region = atlas.get(key);
        if (region == null) region = store(key, mask(radius, thickness));
        double unit = unit(), left = absoluteX(x * unit), top = absoluteY(y * unit), size = radius * unit * zoom;
        double u = region.x + qx * radius, v = region.y + qy * radius;
        quad(left, top, left + size, top + size, u, v, u + radius, v + radius, argb, argb, false);
    }

    private static LegacyAtlas.Image mask(int radius, int thickness) {
        int[] argb = CornerMask.alpha(radius, thickness);
        for (int i = 0; i < argb.length; i++) argb[i] = argb[i] << 24 | 0xFFFFFF;
        return new LegacyAtlas.Image(radius * 2, radius * 2, 0, 0, argb);
    }

    @Override public void icon(int index, int x, int y, int size, int argb) {
        int pixels = Math.min(LegacyAtlas.SIZE, Math.max(1, (int) Math.round(size * zoom * scale)));
        String key = "icon/" + index + "/" + pixels;
        LegacyAtlas.Region region = atlas.get(key);
        if (region == null) {
            LegacyAtlas.Image image = iconImage(index, pixels);
            if (image == null) return;
            region = store(key, image);
        }
        image(region, Math.round(absoluteX(x) * scale), Math.round(absoluteY(y) * scale), argb);
    }

    /** @return its width in GUI units, rounded up */
    int flag(Country country, int x, int y, int height) {
        int h = Math.max(1, (int) Math.round(height * zoom * scale)), w = Math.max(1, h * country.flagWidth / country.flagHeight);
        String key = "flag/" + country.code + "/" + h;
        LegacyAtlas.Region region = atlas.get(key);
        if (region == null) region = store(key, new LegacyAtlas.Image(w, h, 0, 0, ImageScaler.resize(country.flag, country.flagWidth, country.flagHeight, w, h)));
        image(region, Math.round(absoluteX(x) * scale), Math.round(absoluteY(y) * scale), 0xFFFFFFFF);
        return (w + scale - 1) / scale;
    }

    /** The icon at its exact on-screen size, which keeps thin strokes even; null while a large one is being read. */
    private LegacyAtlas.Image iconImage(int index, int pixels) {
        if (icons == null) {
            BufferedImage sheet = read(ICON_SHEET, Icons.COLUMNS, Icons.ROWS);
            icons = new IconSheet(pixels(sheet), sheet.getWidth(), sheet.getHeight());
        }
        int[] argb;
        if (ModIcons.isLarge(index)) {
            argb = modIcons.image(index, pixels);
            if (argb == null) return null;
            if (argb.length == 0) argb = icons.image(index < ModIcons.DETAILS ? ModIcons.icon(index) : -1, pixels);
        } else argb = icons.image(index, pixels);
        return new LegacyAtlas.Image(pixels, pixels, 0, 0, argb);
    }

    private static int[] pixels(BufferedImage image) {
        return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
    }

    /** Read from the jar: without Fabric API, 1.8.9 does not expose mod assets through the resource manager. */
    private static BufferedImage read(String asset, int emptyWidth, int emptyHeight) {
        try (InputStream in = LegacyCanvas.class.getResourceAsStream(asset)) {
            BufferedImage image = in == null ? null : ImageIO.read(in);
            if (image != null) return image;
        } catch (IOException unreadable) {
            System.err.println("[Maple UI] Could not read " + asset + ": " + unreadable);
        }
        return new BufferedImage(emptyWidth, emptyHeight, BufferedImage.TYPE_INT_ARGB);
    }

    /** The potion icons of 1.8.9 are 18 pixel cells of the inventory texture; {@code sprite} is the cell number. */
    /** Real effects bring their cell of the sheet as a number; the examples in menus bring newer Minecraft's names. */
    private static int effectCell(String sprite) {
        if (sprite.equals("speed")) return 0;
        if (sprite.equals("strength")) return 4;
        if (sprite.equals("poison")) return 6;
        try { return Integer.parseInt(sprite); } catch (NumberFormatException none) { return -1; }
    }

    @Override public boolean effectIcon(String sprite, int x, int y, int size) {
        int cell = effectCell(sprite);
        if (cell < 0) return false;
        flush();
        MinecraftClient.getInstance().getTextureManager().bindTexture(INVENTORY);
        double u = cell % 8 * 18 / 256.0, v = (198 + cell / 8 * 18) / 256.0, part = 18 / 256.0;
        double x0 = absoluteX(x), y0 = absoluteY(y), x1 = absoluteX(x + size), y1 = absoluteY(y + size);
        GlStateManager.color(1f, 1f, 1f, 1f);
        BufferBuilder buffer = Tessellator.getInstance().getBuffer();
        buffer.begin(GL11.GL_QUADS, VertexFormats.POSITION_TEXTURE);
        buffer.vertex(x0, y1, 0).texture(u, v + part).next();
        buffer.vertex(x1, y1, 0).texture(u + part, v + part).next();
        buffer.vertex(x1, y0, 0).texture(u + part, v).next();
        buffer.vertex(x0, y0, 0).texture(u, v).next();
        Tessellator.getInstance().draw();
        drawCalls++;
        return true;
    }

    @Override public void item(Object stack, int x, int y) {
        flush();
        GlStateManager.pushMatrix();
        GlStateManager.translate(absoluteX(x), absoluteY(y), 0.0);
        GlStateManager.scale(zoom, zoom, 1.0);
        GlStateManager.enableDepthTest();
        GlStateManager.enableRescaleNormal();
        DiffuseLighting.enable();
        MinecraftClient.getInstance().getItemRenderer().renderInGuiWithOverrides((ItemStack) stack, 0, 0);
        DiffuseLighting.disable();
        GlStateManager.disableRescaleNormal();
        GlStateManager.popMatrix();
        state();
        drawCalls++;
    }

    @Override public void text(String text, TextStyle style, int x, int y, int argb, boolean shadow) {
        if (style == TextStyle.HUD) {
            vanilla(text, absoluteX(x), absoluteY(y), zoom, argb, shadow);
            return;
        }
        text(text, type(style), x, y + type(style).nudge, argb);
    }

    @Override public void pushTransform(float x, float y, float factor) {
        transforms.push(new double[] {originX, originY, zoom});
        originX = absoluteX(x * unit());
        originY = absoluteY(y * unit());
        zoom *= factor;
    }

    @Override public void popTransform() {
        double[] previous = transforms.pop();
        originX = previous[0];
        originY = previous[1];
        zoom = previous[2];
    }

    @Override public void pushClip(int x, int y, int w, int h) {
        double x0 = absoluteX(x), y0 = absoluteY(y), x1 = absoluteX(x + w), y1 = absoluteY(y + h);
        double[] outer = clips.peek();
        clips.push(outer == null ? new double[] {x0, y0, x1, y1}
            : new double[] {Math.max(x0, outer[0]), Math.max(y0, outer[1]), Math.min(x1, outer[2]), Math.min(y1, outer[3])});
    }

    @Override public void popClip() { clips.pop(); }

    // ---- frame host -----------------------------------------------------------------------------------------------

    @Override public Canvas canvas() { return this; }

    private boolean useInter() { return inter != null && !vanillaText; }

    /** Advance in GUI units, rounded up to whole units exactly as modern Minecraft reports it. */
    int width(String value, UiType type) {
        return useInter() ? (int) Math.ceil(inter.width(value, type)) : vanillaFont.getStringWidth(value);
    }

    @Override public void text(String value, float x, float y, int argb, float fontSize, int weight, int align) {
        UiType type = UiType.of(fontSize, weight);
        float left = align == ALIGN_LEFT ? x : x - width(value, type) * (align == ALIGN_CENTER ? 0.5f : 1f);
        text(value, type, Math.round(left), Math.round(y) + type.nudge, argb);
    }

    private void text(String value, UiType type, int x, int y, int argb) {
        if ((argb >>> 24) == 0) return;
        if (!useInter()) {
            vanilla(value, absoluteX(x), absoluteY(y), zoom, argb, false);
            return;
        }
        LegacyFont font = zoom == 1 ? inter : zoomed.computeIfAbsent(zoom, factor -> inter.withScale(scale * factor));
        double pen = absoluteX(x) * scale;
        long baseline = Math.round(absoluteY(y + UiType.BASELINE) * scale);
        if (LegacyFont.isComplex(value)) {
            String key = "run/" + zoom + "/" + type + "/" + value;
            LegacyAtlas.Region region = atlas.get(key);
            if (region == null) region = store(key, font.run(type, value));
            image(region, Math.round(pen), baseline, argb);
            return;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            // Snap to the nearest quarter pixel, then split into a whole pixel and the glyph variant for the remainder.
            long quarters = Math.round(pen * LegacyFont.PHASES);
            int phase = (int) Math.floorMod(quarters, (long) LegacyFont.PHASES);
            // The top bit keeps glyph keys apart from the small integers used for corner masks.
            Object key = 1 << 30 | type.ordinal() << 20 | phase << 16 | c;
            if (zoom != 1) key = zoom + "/" + key;
            LegacyAtlas.Region region = atlas.get(key);
            if (region == null) region = store(key, font.glyph(type, c, phase));
            image(region, (quarters - phase) / LegacyFont.PHASES, baseline, argb);
            pen += font.advance(type, c);
        }
    }

    /** Minecraft's own bitmap font: HUD text, and menus when the player prefers it. */
    private void vanilla(String value, double x, double y, double factor, int argb, boolean shadow) {
        // The vanilla renderer cannot clip, so skip lines that lie entirely outside.
        double[] clip = clips.peek();
        if (clip != null && (y >= clip[3] || y + UiType.LINE_HEIGHT * factor <= clip[1] || x >= clip[2])) return;
        if (sheetText(value, x, y, factor, argb, shadow)) return;
        flush();
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0.0);
        GlStateManager.scale(factor, factor, 1.0);
        vanillaFont.draw(value, 0f, 0f, argb, shadow);
        GlStateManager.popMatrix();
        GlStateManager.enableBlend();
        GlStateManager.disableAlphaTest();
    }

    /**
     * Draws plain ASCII from a copy of Minecraft's font sheet in the atlas, so it joins the batch; Minecraft itself issues a draw per
     * character. Returns false for anything else (formatting codes, other scripts, the unicode font), which Minecraft must draw.
     */
    private boolean sheetText(String value, double x, double y, double factor, int argb, boolean shadow) {
        if (fontTexels < 0 || vanillaFont.isUnicode()) return false;
        for (int i = 0; i < value.length(); i++) if (value.charAt(i) < ' ' || value.charAt(i) > '~') return false;
        LegacyAtlas.Region sheet = atlas.get(FONT);
        if (sheet == null) {
            LegacyAtlas.Image image = fontSheet();
            if (image == null) {
                fontTexels = -1;
                return false;
            }
            fontTexels = image.width / 128.0;
            sheet = store(FONT, image);
        }
        // Like Minecraft, which treats an almost transparent colour as one without an alpha value.
        int color = (argb & 0xFC000000) == 0 ? argb | 0xFF000000 : argb;
        if (shadow) sheetRun(sheet, value, x + factor, y + factor, factor, (color & 0xFCFCFC) >> 2 | color & 0xFF000000);
        sheetRun(sheet, value, x, y, factor, color);
        return true;
    }

    private void sheetRun(LegacyAtlas.Region sheet, String value, double pen, double y, double factor, int argb) {
        // Stopping just short of the next cell keeps its pixels out when the text is not aligned to whole pixels.
        double height = 7.99;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            int advance = vanillaFont.getCharWidth(c);
            if (c != ' ') {
                double width = advance - 1.01, u = sheet.x + c % 16 * 8 * fontTexels, v = sheet.y + c / 16 * 8 * fontTexels;
                quad(pen, y, pen + width * factor, y + height * factor, u, v, u + width * fontTexels, v + height * fontTexels, argb, argb, false);
            }
            pen += advance * factor;
        }
    }

    /** The font sheet of the active resource packs, or null when it is missing, oddly shaped or too large to share the atlas. */
    private static LegacyAtlas.Image fontSheet() {
        try (InputStream in = MinecraftClient.getInstance().getResourceManager().getResource(FONT).getInputStream()) {
            BufferedImage image = ImageIO.read(in);
            int size = image == null ? 0 : image.getWidth();
            if (size < 128 || size > LegacyAtlas.SIZE / 2 || size % 128 != 0 || image.getHeight() != size) return null;
            return new LegacyAtlas.Image(size, size, 0, 0, image.getRGB(0, 0, size, size, null, 0, size));
        } catch (IOException unreadable) {
            return null;
        }
    }

    @Override public void gradient(float x, float y, float width, float height, int startArgb, int endArgb, boolean horizontal) {
        solid(x, y, x + width, y + height, startArgb, endArgb, horizontal);
    }

    /** 1.8.9 has no region blur; surfaces keep their tint and border. */
    @Override public void backdropBlur(float x, float y, float width, float height, float radius, float corner) { }

    /** Only the Maple logo: always square and in its own colors, so only the opacity of the tint counts. */
    @Override public void texture(int handle, float x, float y, float width, float height, int tintArgb) {
        if (handle != MARK_HANDLE) return;
        int pixels = Math.min(512, Math.max(1, (int) Math.round(Math.min(width, height) * zoom * scale)));
        String key = "mark/" + pixels;
        LegacyAtlas.Region region = atlas.get(key);
        if (region == null) {
            if (mark == null) mark = read(MARK, 1, 1);
            region = store(key, new LegacyAtlas.Image(pixels, pixels, 0, 0,
                ImageScaler.resize(pixels(mark), mark.getWidth(), mark.getHeight(), pixels, pixels)));
        }
        image(region, Math.round(absoluteX(x) * scale), Math.round(absoluteY(y) * scale), tintArgb | 0xFFFFFF);
    }

    @Override public void hostWidget(int id, float x, float y, float width, float height, int flags) {
        if (hostWidgets != null) hostWidgets.draw(this, id, x, y, width, height, flags);
    }

    // ---- measuring ------------------------------------------------------------------------------------------------

    @Override public int width(String text, TextStyle style) {
        return style == TextStyle.HUD ? vanillaFont.getStringWidth(text) : width(text, type(style));
    }

    @Override public int lineHeight(TextStyle style) { return UiType.LINE_HEIGHT; }

    @Override public float[] measure(String text, float fontSize, int weight) {
        return new float[] {width(text, UiType.of(fontSize, weight)), UiType.LINE_HEIGHT};
    }

    private static UiType type(TextStyle style) {
        return style == TextStyle.HEADING ? UiType.HEADING : style == TextStyle.SMALL ? UiType.SMALL : UiType.BODY;
    }
}
