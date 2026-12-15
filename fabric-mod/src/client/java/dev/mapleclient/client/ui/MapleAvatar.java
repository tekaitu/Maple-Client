package dev.mapleclient.client.ui;

import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.Locale;

/**
 * Unified Maple player avatar: draws authentic Minecraft head skin when available, or a deterministic
 * high-contrast monogram tile, plus an optional live presence dot ring in the bottom-right corner.
 */
public final class MapleAvatar {
    private static final int[] PALETTE = {
        0xFFE25303, 0xFF2563EB, 0xFF0D9488, 0xFF9333EA, 0xFFDB2777, 0xFFD97706, 0xFF16A34A
    };

    private MapleAvatar() { }

    public static void draw(GuiGraphics g, PlayerSkin skin, String username, int x, int y, int size, MapleTheme t) {
        if (skin != null) {
            Gfx.fillRound(g, x - 1, y - 1, size + 2, size + 2, 3.5f, t.divider);
            PlayerFaceRenderer.draw(g, skin, x, y, size);
            return;
        }
        String safe = (username == null || username.isBlank()) ? "M" : username.trim();
        int color = PALETTE[Math.floorMod(safe.toLowerCase(Locale.ROOT).hashCode(), PALETTE.length)];
        float r = Math.min(4.5f, size * 0.25f);
        Gfx.fillRound(g, x, y, size, size, r, color);
        Gfx.strokeRound(g, x, y, size, size, r, 0.5f, Gfx.withAlpha(0xFFFFFFFF, 0x45));
        String ch = safe.substring(0, 1).toUpperCase(Locale.ROOT);
        MapleUi.centeredSmall(g, net.minecraft.client.Minecraft.getInstance().font, ch, x + size / 2, y + (size - 7) / 2, 0xFFFFFFFF);
    }

    public static void drawWithStatus(GuiGraphics g, PlayerSkin skin, String username, int x, int y, int size, int statusColor, MapleTheme t) {
        draw(g, skin, username, x, y, size, t);
        if (statusColor != 0) {
            int dot = Math.max(5, Math.round(size * 0.34f));
            int dx = x + size - dot + 1;
            int dy = y + size - dot + 1;
            int cutout = 0xFF000000 | (t.panel & 0xFFFFFF);
            Gfx.fillRound(g, dx - 1, dy - 1, dot + 2, dot + 2, (dot + 2) / 2f, cutout);
            Gfx.fillRound(g, dx, dy, dot, dot, dot / 2f, statusColor);
        }
    }
}
