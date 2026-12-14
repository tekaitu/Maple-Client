package dev.mapleclient.client.ui;

import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.core.theme.Brand;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.render.McTextMetrics;
import dev.mapleclient.core.text.TextFit;
import dev.mapleclient.core.text.TextStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/** Shared Maple surfaces, typography and brand drawing. Everything is drawn once, back to front, by the owning screen. */
public final class MapleUi {
    private static final Identifier UI_FONT = Identifier.fromNamespaceAndPath("maple_core", "ui");
    private static final Identifier UI_SMALL = Identifier.fromNamespaceAndPath("maple_core", "ui_small");
    private static final Identifier UI_DISPLAY = Identifier.fromNamespaceAndPath("maple_core", "ui_display");
    private static final FontDescription UI_FONT_DESC = new FontDescription.Resource(UI_FONT);
    private static final FontDescription UI_SMALL_DESC = new FontDescription.Resource(UI_SMALL);
    private static final FontDescription UI_DISPLAY_DESC = new FontDescription.Resource(UI_DISPLAY);
    public static final int ICON_DASHBOARD = 0, ICON_LIBRARY = 1, ICON_MODS = 2, ICON_THEMES = 3, ICON_SEARCH = 4, ICON_FAVORITE = 5,
        ICON_HUD = 6, ICON_PVP = 7, ICON_VISUALS = 8, ICON_PERFORMANCE = 9, ICON_UTILITY = 10, ICON_SETTINGS = 11,
        ICON_SINGLEPLAYER = 12, ICON_MULTIPLAYER = 13, ICON_BACK = 14, ICON_CLOSE = 15;
    /** Nominal line box of the UI fonts in GUI units. */
    public static final int LINE = dev.mapleclient.core.text.TextFit.LINE;
    /** The Inter glyphs sit about one GUI pixel high in the 9px line box; body and small text are nudged down to centre optically. */
    public static final int NUDGE = 1;
    private MapleUi() { }

    // ---- surfaces -------------------------------------------------------------------------------------------------

    public static void backdrop(GuiGraphics g, int width, int height, MapleTheme t) {
        McCanvas.of(g).fill(0, 0, width, height, t.overlay);
    }

    public static void dashboardBackdrop(GuiGraphics g, int width, int height, MapleTheme t) {
        backdrop(g, width, height, t);
    }

    /** Elevated Maple window panel: subtle drop halo, body fill, top highlight line, optional glass sheen, and crisp hairline border. */
    public static void panel(GuiGraphics g, int x, int y, int w, int h, int radius, MapleTheme t) {
        if (w <= 0 || h <= 0) return;
        Gfx.fillRound(g, x - 1, y - 1, w + 2, h + 3, radius + 1, t.light ? 0x18000000 : 0x26000000);
        Gfx.fillRound(g, x, y, w, h, radius, t.panel);
        if (t.glass) glassSheen(g, x, y, w, h, radius, 0x16);
        else if (w > radius * 2 + 4) {
            int inset = Math.max(4, radius);
            McCanvas.of(g).fill(x + inset, y + 1, x + w - inset, y + 2, t.light ? 0x80FFFFFF : 0x14FFFFFF);
        }
        Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, t.border);
    }

    /**
     * The Glass look on a surface: light falling on glass, as a band across the top that fades out smoothly (a few thin strips with
     * falling alpha, so there is no hard edge), plus a thin bright line along the top edge. Only translucent fills and one line, so it
     * stays cheap. {@code strength} is the brightest strip's alpha (0 to 255).
     */
    public static void glassSheen(GuiGraphics g, int x, int y, int w, int h, float radius, int strength) {
        if (w < 8 || h < 8) return;
        int inset = Math.max(3, Math.round(radius));
        int reach = Math.min(Math.round(h * 0.4f), 56);
        int strips = Math.max(2, Math.min(10, reach / 3));
        int step = Math.max(1, reach / strips);
        var c = McCanvas.of(g);
        for (int i = 0; i < strips; i++) {
            float fade = 1f - (float) i / strips;
            int a = Math.round(strength * fade * fade);
            if (a <= 0) break;
            int ins = inset + i * step;
            if (x + ins >= x + w - ins) break;
            c.fill(x + ins, y + 1 + i * step, x + w - ins, y + 1 + (i + 1) * step, Gfx.withAlpha(0xFFFFFFFF, a));
        }
        c.fill(x + inset, y + 1, x + w - inset, y + 2, Gfx.withAlpha(0xFFFFFFFF, Math.min(255, strength * 3)));
    }

    /** Floating surface (context menu, popover, tooltip): elevated shadow halo + near-opaque body + top edge highlight. */
    public static void popup(GuiGraphics g, int x, int y, int w, int h, int radius, MapleTheme t) {
        if (w <= 0 || h <= 0) return;
        Gfx.fillRound(g, x - 1, y - 1, w + 2, h + 3, radius + 1, t.light ? 0x22000000 : 0x30000000);
        Gfx.fillRound(g, x, y, w, h, radius, t.popup);
        if (t.glass) glassSheen(g, x, y, w, h, radius, 0x10);
        else if (w > radius * 2 + 4) {
            int inset = Math.max(4, radius);
            McCanvas.of(g).fill(x + inset, y + 1, x + w - inset, y + 2, t.light ? 0x99FFFFFF : 0x18FFFFFF);
        }
        Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, t.border);
    }

    /** Light-weight surface for always-on HUD elements: no shadow stack, so it stays cheap every frame. */
    public static void hudPanel(GuiGraphics g, int x, int y, int w, int h, int radius, MapleTheme t) {
        Gfx.fillRound(g, x, y, w, h, radius, t.light ? t.panel : Gfx.mix(t.panel, 0xFF000000, 0.15f));
    }

    /** A flatter inset surface used inside panels (cards, fields, chips). */
    public static void card(GuiGraphics g, float x, float y, float w, float h, float radius, int fill, int border) {
        Gfx.fillRound(g, x, y, w, h, radius, fill);
        if (border != 0) Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, border);
    }

    /** Elevated Maple card with optional top rim highlight and subtle left accent bar for active states. */
    public static void elevatedCard(GuiGraphics g, int x, int y, int w, int h, float radius, int fill, int border, int accentBar) {
        Gfx.fillRound(g, x, y, w, h, radius, fill);
        if (border != 0) Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, border);
        if (accentBar != 0 && h > 10) {
            Gfx.fillRound(g, x + 2, y + 5, 2, h - 10, 1, accentBar);
        }
    }

    public static void section(GuiGraphics g, int x, int y, int w, String label, MapleTheme t) {
        headingText(g, Minecraft.getInstance().font, label, x, y, t.text);
        McCanvas.of(g).fill(x, y + 13, x + w, y + 14, t.border);
    }

    /** Toggle switch with crisp outer track border, animated ember fill, and lifted knob. */
    public static void toggle(GuiGraphics g, int x, int y, boolean on, float progress, MapleTheme t) {
        int w = 24, h = 12;
        int track = Gfx.mix(t.controlTrack, t.accent, progress);
        Gfx.fillRound(g, x, y, w, h, h / 2f, track);
        int edgeOn = Gfx.withAlpha(t.light ? t.accent : t.accentLight, 0x90);
        Gfx.strokeRound(g, x, y, w, h, h / 2f, 0.5f, Gfx.mix(t.border, edgeOn, progress));
        float kx = x + 2 + (w - h) * progress;
        Gfx.fillRound(g, kx, y + 2.6f, h - 4, h - 4, (h - 4) / 2f, t.light ? 0x26000000 : 0x42000000);
        int knobOff = t.light ? 0xFFFFFFFF : 0xFFD5D8DD;
        Gfx.fillRound(g, kx, y + 2, h - 4, h - 4, (h - 4) / 2f, Gfx.mix(knobOff, 0xFFFFFFFF, progress));
    }

    public static void scrollbar(GuiGraphics g, int x, int y, int h, float offset, float visible, MapleTheme t) {
        if (visible >= 1f) return;
        Gfx.fillRound(g, x, y, 3, h, 1.5f, Gfx.scaleAlpha(t.border, 0.6f));
        float thumb = Math.max(14f, h * visible);
        Gfx.fillRound(g, x, y + (h - thumb) * offset, 3, thumb, 1.5f, t.accent);
    }

    /** "Tune" glyph (three sliders) used for settings buttons; the icon sheet has no cog. */
    public static void sliders(GuiGraphics g, int x, int y, int size, int color) {
        float lineH = Math.max(1f, size / 10f), knob = Math.max(3f, size / 4f);
        float[] ys = {size * 0.18f, size * 0.5f, size * 0.82f};
        float[] ks = {0.65f, 0.3f, 0.55f};
        for (int i = 0; i < 3; i++) {
            Gfx.fillRound(g, x, y + ys[i] - lineH / 2, size, lineH, lineH / 2, Gfx.scaleAlpha(color, 0.75f));
            Gfx.fillRound(g, x + (size - knob) * ks[i], y + ys[i] - knob / 2, knob, knob, knob / 2, color);
        }
    }

    // ---- typography -----------------------------------------------------------------------------------------------

    public static Component body(String value) { return Look.MINECRAFT_FONT ? Component.literal(value) : Component.literal(value).withStyle(s -> s.withFont(UI_FONT_DESC)); }
    public static Component small(String value) { return Look.MINECRAFT_FONT ? Component.literal(value) : Component.literal(value).withStyle(s -> s.withFont(UI_SMALL_DESC)); }
    public static Component heading(String value) { return Look.MINECRAFT_FONT ? Component.literal(value) : Component.literal(value).withStyle(s -> s.withFont(UI_DISPLAY_DESC)); }
    public static FormattedCharSequence formatSearch(String value) { return Language.getInstance().getVisualOrder(body(value)); }

    public static int bodyWidth(Font f, String v) { return f.width(body(v)); }
    public static int smallWidth(Font f, String v) { return f.width(small(v)); }
    public static int headingWidth(Font f, String v) { return f.width(heading(v)); }

    public static String fit(Font f, String value, int maxWidth, java.util.function.Function<String, Component> style) {
        if (maxWidth <= 0) return "";
        if (f.width(style.apply(value)) <= maxWidth) return value;
        String s = value;
        while (s.length() > 1 && f.width(style.apply(s + "…")) > maxWidth) s = s.substring(0, s.length() - 1);
        return s + "…";
    }
    public static java.util.List<String> wrapSmall(Font f, String value, int maxWidth, int maxLines) {
        return TextFit.wrap(McTextMetrics.INSTANCE, value, maxWidth, maxLines, TextStyle.SMALL);
    }
    public static String fitBody(Font f, String v, int w) { return TextFit.fit(McTextMetrics.INSTANCE, v, w, TextStyle.BODY); }
    public static String fitSmall(Font f, String v, int w) { return TextFit.fit(McTextMetrics.INSTANCE, v, w, TextStyle.SMALL); }

    public static void text(GuiGraphics g, Font f, String value, int x, int y, int color, boolean shadow) { McCanvas.of(g).text(value, TextStyle.BODY, x, y, color, shadow); }
    public static void smallText(GuiGraphics g, Font f, String value, int x, int y, int color, boolean shadow) { McCanvas.of(g).text(value, TextStyle.SMALL, x, y, color, shadow); }
    public static void headingText(GuiGraphics g, Font f, String value, int x, int y, int color) { McCanvas.of(g).text(value, TextStyle.HEADING, x, y, color, false); }
    public static void centered(GuiGraphics g, Font f, String value, int x, int y, int color) { McCanvas.of(g).text(value, TextStyle.BODY, x - bodyWidth(f, value) / 2, y, color, false); }
    public static void centeredSmall(GuiGraphics g, Font f, String value, int x, int y, int color) { McCanvas.of(g).text(value, TextStyle.SMALL, x - smallWidth(f, value) / 2, y, color, false); }
    public static void centeredHeading(GuiGraphics g, Font f, String value, int x, int y, int color) { McCanvas.of(g).text(value, TextStyle.HEADING, x - headingWidth(f, value) / 2, y, color, false); }
    public static void centeredFit(GuiGraphics g, Font f, String value, int cx, int cy, int maxW, int color) {
        if (headingWidth(f, value) <= maxW) centeredHeading(g, f, value, cx, cy - LINE / 2, color);
        else if (bodyWidth(f, value) <= maxW) centered(g, f, value, cx, cy - LINE / 2, color);
        else centeredSmall(g, f, value, cx, cy - LINE / 2, color);
    }
    public static void rightSmall(GuiGraphics g, Font f, String value, int right, int y, int color) { McCanvas.of(g).text(value, TextStyle.SMALL, right - smallWidth(f, value), y, color, false); }

    // ---- icons and brand ------------------------------------------------------------------------------------------

    public static void icon(GuiGraphics g, int x, int y, int size, int kind, int color) { MapleAssetTextures.drawIcon(g, x, y, Math.max(8, size), kind, color); }
    public static void emptyLibrary(GuiGraphics g, int x, int y, int width, int height) { MapleAssetTextures.drawEmptyLibrary(g, x, y, width, height); }
    public static void loadingFrame(GuiGraphics g, int x, int y, int size, long frame) { MapleAssetTextures.drawLoadingFrame(g, x, y, size, frame); }

    /** Width of the brand lockup (mark plus wordmark). */
    public static int brandWidth(Font f, int markSize) {
        int markWidth = Brand.markWidth(markSize);
        return markWidth + 8 + headingWidth(f, Brand.NAME);
    }

    /** Just the leaf mark, for narrow rails. */
    public static void mark(GuiGraphics g, int x, int y, int size, MapleTheme t) {
        MapleAssetTextures.drawMark(g, x, y, Brand.markWidth(size), size, t.light ? t.accent : t.text);
    }

    public static void brand(GuiGraphics g, int x, int y, int markSize, MapleTheme t) {
        int markWidth = Brand.markWidth(markSize);
        Font font = Minecraft.getInstance().font;
        int accentTint = t.light ? t.accent : t.accentLight;
        MapleAssetTextures.drawMark(g, x, y, markWidth, markSize, accentTint);
        int textX = x + markWidth + 8;
        int textY = y + (markSize - LINE) / 2;
        headingText(g, font, Brand.SHORT, textX, textY, t.text);
        int shortW = headingWidth(font, Brand.SHORT + " ");
        headingText(g, font, "Client", textX + shortW, textY, accentTint);
    }

    // ---- compatibility wrappers (older call sites) ----------------------------------------------------------------

    public static void rounded(GuiGraphics g, int x, int y, int w, int h, int radius, int color) { Gfx.fillRound(g, x, y, w, h, radius, color); }
    public static void outline(GuiGraphics g, int x, int y, int w, int h, int radius, int color) { Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, color); }
}
