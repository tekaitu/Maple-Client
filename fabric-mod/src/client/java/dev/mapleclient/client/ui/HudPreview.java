package dev.mapleclient.client.ui;

import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.client.mod.ClientModContext;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.core.hud.HudElement;
import dev.mapleclient.core.render.Canvas;
import net.minecraft.client.gui.GuiGraphics;

/** A framed, centred preview of a HUD element on a checker backdrop (so a transparent background reads as transparent). */
public final class HudPreview {
    private HudPreview() { }

    public static void draw(GuiGraphics g, HudElement e, MapleConfig cfg, MapleTheme t, int x, int y, int w, int h) {
        Gfx.fillRound(g, x, y, w, h, 8, t.panel);
        McCanvas.of(g).pushClip(x + 1, y + 1, (x + w - 1) - (x + 1), (y + h - 1) - (y + 1));
        int alt = Gfx.mix(t.panel | 0xFF000000, 0xFF000000, 0.25f);
        for (int cy = 0; cy < h; cy += 10) for (int cx = 0; cx < w; cx += 10)
            if (((cx / 10) + (cy / 10)) % 2 == 0) McCanvas.of(g).fill(x + cx, y + cy, x + cx + 10, y + cy + 10, alt);
        // Shrink the preview (never the real element) when a large scale would not fit the frame.
        float fit = Math.min(1f, Math.min((w - 12f) / e.width(), (h - 12f) / e.height()));
        Canvas canvas = McCanvas.of(g);
        canvas.pushTransform(x + w / 2f, y + h / 2f, fit);
        e.render(canvas, -e.width() / 2, -e.height() / 2, 0, ClientModContext.INSTANCE);
        canvas.popTransform();
        McCanvas.of(g).popClip();
        Gfx.strokeRound(g, x, y, w, h, 8, 0.5f, t.border);
    }
}
