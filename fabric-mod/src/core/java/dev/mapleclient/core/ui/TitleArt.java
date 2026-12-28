package dev.mapleclient.core.ui;

import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.layout.TitleLayout;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.text.TextFit;
import dev.mapleclient.core.text.TextMetrics;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.Brand;
import dev.mapleclient.core.theme.MapleDesignTokens;
import dev.mapleclient.core.theme.MapleTheme;

/** What the title screen looks like over Minecraft's moving background, on every version. Where things go is {@link TitleLayout}'s. */
public final class TitleArt {
    private static final int CREAM = 0xFFFFE6C4, AMBER = 0xFFFFD6A9, PALE = 0xFFEAE5DC;
    /** The lower edge of the screen gets this much darker, over {@link #shadeHeight}, so the version stays readable on snow and sand. */
    public static final int SHADE = 0x73000000;

    private TitleArt() { }

    /** The panel behind the small buttons at the upper right. */
    public static void bar(Canvas c, TitleLayout l, MapleTheme t) {
        Rect start = l.leftPanel == null ? l.profile : l.bell;
        int x = start.x() - 3, y = start.y() - 3;
        int w = l.icons[l.settings == null ? 4 : 2].right() - x + 3, h = l.bell.h() + 6;
        Shapes.fillRound(c, x, y, w, h, 9, t.light ? t.cardSurface : 0xB51D1B18);
        Shapes.strokeRound(c, x, y, w, h, 9, 0.5f, t.light ? t.border : 0x99776551);
    }

    public static int shadeHeight(TitleLayout l) { return Math.max(40, l.height / 5); }

    /** Side of the leaf, which is in the middle of {@link TitleLayout#logoMark}. */
    public static float leaf(TitleLayout l) { return l.logoMark.w() * (l.leftPanel == null ? 0.8f : 0.55f); }

    public static void headings(Canvas c, TextMetrics m, TitleLayout l) {
        String name = Brand.NAME.toUpperCase(java.util.Locale.ROOT);
        if (l.leftPanel == null) {
            shaded(c, name, TextStyle.SMALL, l.width / 2 - m.width(name, TextStyle.SMALL) / 2, l.titleY, CREAM);
            return;
        }
        c.pushTransform(l.width / 2f, l.titleY, l.spacious ? 2.2f : 1.8f);
        shaded(c, name, TextStyle.HEADING, -m.width(name, TextStyle.HEADING) / 2, 0, CREAM);
        c.popTransform();
        c.pushTransform(l.leftPanel.x() + 9, l.leftPanel.y() + 7, l.spacious ? 1.35f : 1f);
        shaded(c, "QUICK ACCESS", TextStyle.SMALL, 0, 0, AMBER);
        c.popTransform();
    }

    /** Of the text in a button this high. */
    public static float textScale(int height) { return height >= 38 ? 1.35f : 1f; }

    /** One of the large buttons. {@code centered} is for the column in the middle; the sides start at the left. */
    public static void button(Canvas c, TextMetrics m, int x, int y, int w, int h, String label, int icon,
                              boolean primary, boolean centered, Buttons.State state, MapleTheme t) {
        Buttons.Ink ink = Buttons.paint(c, x, y, w, h, Math.min(MapleDesignTokens.RADIUS_CONTROL, h * 0.34f),
            primary ? Buttons.Variant.PRIMARY : Buttons.Variant.SECONDARY, state, t);
        float scale = textScale(h);
        int size = Math.max(9, Math.min(scale > 1f ? 17 : 13, h - 5));
        String fitted = TextFit.fit(m, label, Math.max(12, (int) ((w - size - 20) / scale)), TextStyle.BODY);
        int width = Math.round(m.width(fitted, TextStyle.BODY) * scale);
        int left = centered ? x + (w - size - 6 - width) / 2 : x + 7;
        c.icon(icon, left, y + (h - size) / 2, size, ink.icon());
        c.pushTransform(left + size + 6, y + (h - TextFit.LINE * scale) / 2f, scale);
        c.text(fitted, TextStyle.BODY, 0, 0, ink.text(), false);
        c.popTransform();
    }

    /** The versions of Maple and Minecraft, at the lower right. */
    public static void version(Canvas c, TextMetrics m, TitleLayout l, String line) {
        int right = l.width - (l.width < 400 ? 5 : 14);
        String fitted = TextFit.fit(m, line, Math.max(40, right - l.quit.right() - 8), TextStyle.SMALL);
        shaded(c, fitted, TextStyle.SMALL, right - m.width(fitted, TextStyle.SMALL), l.versionY, PALE);
    }

    /** Text straight on the background, which can be bright or dark behind it. */
    private static void shaded(Canvas c, String text, TextStyle style, int x, int y, int color) {
        c.pushTransform(0.3f, 0.6f, 1f);
        c.text(text, style, x, y, 0x8C000000, false);
        c.popTransform();
        c.text(text, style, x, y, color, false);
    }

    public static String versionLine(String maple, String minecraft) { return Brand.SHORT + " " + maple + "  ·  Minecraft " + minecraft; }
}
