package dev.mapleclient.legacy.ui;

import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.theme.MapleDashboardDesign;
import dev.mapleclient.core.theme.MapleDesignTokens;
import dev.mapleclient.core.theme.MapleTheme;

/** The bar at the top of Maple's pages: whose page it is, and the button that closes it. */
final class LegacyHeader {
    private static final int CLOSE = 20;

    private LegacyHeader() { }

    static void draw(LegacyCanvas canvas, Rect bar, boolean closeHovered, MapleTheme theme) {
        int x = bar.x(), middle = bar.y() + bar.h() / 2;
        Shapes.fillRound(canvas, x, bar.y(), bar.w(), bar.h(), MapleDashboardDesign.CARD_RADIUS, theme.panel);
        Shapes.strokeRound(canvas, x, bar.y(), bar.w(), bar.h(), MapleDashboardDesign.CARD_RADIUS, 0.5F, theme.border);
        canvas.texture(LegacyCanvas.MARK_HANDLE, x + 8, middle - 9, 18, 18, 0xFFFFFFFF);
        canvas.text("MAPLE CLIENT", x + 32, middle - 3, theme.text, MapleDashboardDesign.TYPOGRAPHY.heading(), LegacyCanvas.WEIGHT_BOLD, LegacyCanvas.ALIGN_LEFT);
        Rect close = close(bar);
        if (closeHovered) Shapes.fillRound(canvas, close.x(), close.y(), CLOSE, CLOSE, MapleDesignTokens.RADIUS_CONTROL, theme.cardHoverFill);
        canvas.icon(Icons.CLOSE, close.x() + (CLOSE - 10) / 2, close.y() + (CLOSE - 10) / 2, 10, closeHovered ? theme.text : theme.muted);
    }

    static Rect close(Rect bar) { return new Rect(bar.right() - CLOSE - 6, bar.y() + bar.h() / 2 - CLOSE / 2, CLOSE, CLOSE); }
}
