package dev.mapleclient.client.ui;

import dev.mapleclient.client.bridge.MapleSocialClient;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Real-data notification indicator (live unread DMs + pending incoming friend requests from {@link MapleSocialClient}).
 * Never displays fabricated numbers or telemetry counts.
 */
public final class MapleNotificationIndicator {
    private MapleNotificationIndicator() { }

    public static int totalAlertCount() {
        if (!MapleSocialClient.isSignedIn()) return 0;
        return Math.max(0, MapleSocialClient.totalUnreadMessages())
            + Math.max(0, MapleSocialClient.requests().incoming().size());
    }

    public static boolean hasAlerts() { return totalAlertCount() > 0; }

    public static void drawDot(GuiGraphics g, int x, int y, int size, MapleTheme t) {
        int bg = 0xFFEF4444;
        int rim = 0xFF000000 | (t.panel & 0xFFFFFF);
        Gfx.fillRound(g, x - 1, y - 1, size + 2, size + 2, (size + 2) / 2f, rim);
        Gfx.fillRound(g, x, y, size, size, size / 2f, bg);
    }

    public static void drawBadge(GuiGraphics g, Font font, int rightX, int topY, int count, MapleTheme t) {
        if (count <= 0) return;
        String txt = count > 9 ? "9+" : String.valueOf(count);
        int w = Math.max(11, MapleUi.smallWidth(font, txt) + 5);
        int x = rightX - w;
        Gfx.fillRound(g, x - 0.5f, topY - 0.5f, w + 1, 11, 5.5f, 0xFF000000 | (t.panel & 0xFFFFFF));
        Gfx.fillRound(g, x, topY, w, 10, 5f, 0xFFEF4444);
        MapleUi.centeredSmall(g, font, txt, x + w / 2, topY + 1, 0xFFFFFFFF);
    }
}
