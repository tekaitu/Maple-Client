package dev.mapleclient.client.ui;

import dev.mapleclient.core.layout.MenuLayout;
import dev.mapleclient.core.layout.SocialLayout;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;
import java.util.Objects;

/**
 * Unified themed tooltip system with a ~250ms hover delay, single-active target tracking,
 * immediate reset on hover exit or screen change, opaque popup surface, and viewport clamping.
 */
public final class MapleTooltip {
    public static final long HOVER_DELAY_NS = 250_000_000L;

    private static Object lastHost;
    private static Object activeTarget;
    private static long hoverStartNs;
    private static Object frameTarget;
    private static String frameText;
    private static int frameMx;
    private static int frameMy;

    private MapleTooltip() { }

    public static void beginFrame(Object host) {
        if (host != lastHost) {
            reset();
            lastHost = host;
        }
        frameTarget = null;
        frameText = null;
    }

    public static void reset() {
        activeTarget = null;
        hoverStartNs = 0L;
        frameTarget = null;
        frameText = null;
    }

    public static void track(Object target, String text, int mx, int my) {
        if (target == null || text == null || text.isBlank()) return;
        frameTarget = target;
        frameText = text;
        frameMx = mx;
        frameMy = my;
    }

    public static void renderTracked(GuiGraphics g, Font font, int screenW, int screenH, MapleTheme t) {
        if (frameTarget == null || frameText == null || frameText.isBlank()) {
            activeTarget = null;
            hoverStartNs = 0L;
            return;
        }
        long now = System.nanoTime();
        if (!Objects.equals(activeTarget, frameTarget)) {
            activeTarget = frameTarget;
            hoverStartNs = now;
            return;
        }
        if (now - hoverStartNs < HOVER_DELAY_NS) return;
        draw(g, font, frameText, frameMx, frameMy, screenW, screenH, t);
    }

    public static void draw(GuiGraphics g, Font font, String text, int mx, int my, int screenW, int screenH, MapleTheme t) {
        if (text == null || text.isBlank()) return;
        int maxW = Math.min(220, Math.max(100, screenW - 16));
        List<String> lines = MapleUi.wrapSmall(font, text, maxW - 14, 4);
        if (lines.isEmpty()) return;
        int widest = 0;
        for (String line : lines) widest = Math.max(widest, MapleUi.smallWidth(font, line));
        int w = widest + 14;
        int h = lines.size() * 11 + 8;
        MenuLayout.Rect box = SocialLayout.clampedPopover(mx + 10, my + 12, w, h, screenW, screenH);
        MaplePanel.popup(g, box.x(), box.y(), box.w(), box.h(), 6, t);
        int ly = box.y() + 5;
        for (String line : lines) {
            MapleUi.smallText(g, font, line, box.x() + 7, ly, t.text, false);
            ly += 11;
        }
    }
}
