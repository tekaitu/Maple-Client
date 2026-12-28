package dev.mapleclient.client.ui;

import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.bridge.MapleSocialClient;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.layout.MenuLayout;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.Locale;

/**
 * Shared top-right Profile chip (Minecraft head avatar, Maple Role Leaf, username, presence dot)
 * with a consistent right-side action cluster across the Main Menu and Social headers.
 */
public final class MapleNavigationBar {
    private MapleNavigationBar() { }

    public static int statusColor(String status, MapleTheme t) {
        if (status == null) return t.statusOnline;
        return switch (status.trim().toLowerCase(Locale.ROOT)) {
            case "away" -> t.statusAway;
            case "idle" -> t.statusIdle;
            case "dnd", "do_not_disturb" -> t.statusDnd;
            case "offline" -> t.statusOffline;
            default -> t.statusOnline;
        };
    }

    /** Width at which {@link #drawProfileChip} shows the whole name. */
    public static int profileChipWidth(Font font, int height, String username, boolean showChevron) {
        MaplePlatformState.Snapshot snap = MaplePlatformState.current();
        int pad = Math.max(4, height / 5), face = Math.max(10, height - 7);
        return pad - 1 + face + pad + (snap.signedIn() && snap.verifiedPlayer() ? 14 : 0) + MapleUi.bodyWidth(font, username)
            + (showChevron ? 12 : 0) + pad;
    }

    public static void drawProfileChip(GuiGraphics g, Font font, MenuLayout.Rect rect, PlayerSkin skin, String username,
                                       boolean hovered, MapleTheme t) {
        drawProfileChip(g, font, rect, skin, username, hovered, false, t);
    }

    public static void drawProfileChip(GuiGraphics g, Font font, MenuLayout.Rect rect, PlayerSkin skin, String username,
                                       boolean hovered, boolean showChevron, MapleTheme t) {
        if (rect == null) return;
        float radius = Math.min(rect.h() * 0.34f, 8f);
        int fill = t.light
            ? (hovered ? t.popup : t.cardSurface)
            : (hovered ? Gfx.mix(t.cardSurface, t.cardHoverFill, 0.7f) : t.cardSurface);
        int accentInk = t.light ? t.accent : t.accentLight;
        Gfx.fillRound(g, rect.x(), rect.y(), rect.w(), rect.h(), radius, fill);
        if (t.glass) MapleUi.glassSheen(g, rect.x(), rect.y(), rect.w(), rect.h(), radius, 0x16);
        Gfx.strokeRound(g, rect.x(), rect.y(), rect.w(), rect.h(), radius, 0.5f, hovered ? Gfx.withAlpha(accentInk, 0xD0) : t.elevatedBorder);

        int pad = Math.max(4, rect.h() / 5);
        int face = Math.max(10, rect.h() - 7);
        MaplePlatformState.Snapshot snap = MaplePlatformState.current();
        int statusDot = snap.signedIn() ? statusColor(MapleSocialClient.selfStatus(), t) : 0;
        MapleAvatar.drawWithStatus(g, skin, username, rect.x() + pad - 1, rect.y() + (rect.h() - face) / 2, face, statusDot, t);

        int tx = rect.x() + pad - 1 + face + pad;
        if (snap.signedIn() && snap.verifiedPlayer()) {
            int leaf = 11;
            MapleAssetTextures.drawRankLeaf(g, MaplePlatformState.rankForLocal(), tx, rect.y() + (rect.h() - leaf) / 2, leaf);
            tx += 14;
        }
        int chevronReserve = showChevron ? 12 : 0;
        String fitted = MapleUi.fitBody(font, username == null ? "Player" : username, Math.max(16, rect.right() - pad - chevronReserve - tx));
        MapleUi.text(g, font, fitted, tx, rect.y() + (rect.h() - MapleUi.LINE) / 2, t.text, false);
        if (showChevron) {
            int cx = rect.right() - pad - 5;
            int cy = rect.y() + rect.h() / 2 - 1;
            int ink = hovered ? t.text : t.muted;
            dev.mapleclient.client.render.McCanvas c = dev.mapleclient.client.render.McCanvas.of(g);
            c.fill(cx, cy, cx + 5, cy + 1, ink);
            c.fill(cx + 1, cy + 1, cx + 4, cy + 2, ink);
            c.fill(cx + 2, cy + 2, cx + 3, cy + 3, ink);
        }
    }
}
