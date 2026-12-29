package dev.mapleclient.core.compose;

import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.text.TextStyle;

/**
 * Faint outlines of the game's own elements behind the widgets in the HUD editor, so that the player sees what to leave free. An element
 * that is on the screen right now is outlined where it is; the others where they usually are.
 */
public final class GameGuides {
    private static final int LINE = 0x30FFFFFF, FILL = 0x0CFFFFFF, INK = 0x66FFFFFF;

    private GameGuides() { }

    public static void draw(Canvas canvas, ModContext context, GameHud game, int width, int height) {
        int middle = width / 2;
        area(canvas, context, game, GameArea.BOSS_BARS, middle - 91, 3, middle + 91, 17);
        area(canvas, context, game, GameArea.SIDEBAR, width - 91, height / 2 - 48, width - 1, height / 2 + 24);
        area(canvas, context, game, GameArea.HOTBAR, middle - 91, height - 49, middle + 91, height);
        area(canvas, context, game, GameArea.ACTION_BAR, middle - 60, height - 72, middle + 60, height - 63);
        // The chat covers this much when it is open; closed, its lines come up from the lower edge.
        int chat = Math.min(height - 48, 100);
        box(canvas, context, GameArea.CHAT, 2, height - 40 - chat, Math.min(332, middle - 96), height - 40);
    }

    private static void area(Canvas canvas, ModContext context, GameHud game, GameArea area, int left, int top, int right, int bottom) {
        if (game.there(area)) box(canvas, context, area, game.left(area), game.top(area), game.right(area), game.bottom(area));
        else box(canvas, context, area, left, top, right, bottom);
    }

    private static void box(Canvas canvas, ModContext context, GameArea area, int left, int top, int right, int bottom) {
        int w = right - left, h = bottom - top, text = context.text().width(area.label(), TextStyle.SMALL);
        Shapes.fillRound(canvas, left, top, w, h, 3, FILL);
        Shapes.strokeRound(canvas, left, top, w, h, 3, 0.5f, LINE);
        if (text + 4 <= w) canvas.text(area.label(), TextStyle.SMALL, left + (w - text) / 2, top + (h - 8) / 2, INK, false);
    }
}
