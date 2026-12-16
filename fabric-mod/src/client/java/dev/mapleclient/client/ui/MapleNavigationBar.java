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
 * matching Feather's right-cluster identity polish across the Main Menu and Social headers.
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

    public static void drawProfileChip(GuiGraphics g, Font font, MenuLayout.Rect rect, PlayerSkin skin, String username,
                                       boolean hovered, MapleTheme t) {
        if (rect == null) return;
        float radius = Math.min(rect.h() * 0.28f, 8f);
        int fill = t.light
            ? (hovered ? t.popup : Gfx.withAlpha(t.panel, 0xEA))
            : (hovered ? Gfx.mix(t.railBg, t.accentGlow, 0.32f) : t.railBg);
        int accentInk = t.light ? t.accent : t.accentLight;
        Gfx.fillRound(g, rect.x(), rect.y(), rect.w(), rect.h(), radius, fill);
        if (t.glass) MapleUi.glassSheen(g, rect.x(), rect.y(), rect.w(), rect.h(), radius, 0x14);
        Gfx.strokeRound(g, rect.x(), rect.y(), rect.w(), rect.h(), radius, 0.5f, hovered ? Gfx.withAlpha(accentInk, 0xCC) : t.elevatedBorder);

        int pad = Math.max(4, rect.h() / 5);
        int face = Math.max(10, rect.h() - 8);
        MaplePlatformState.Snapshot snap = MaplePlatformState.current();
        int statusDot = snap.signedIn() ? statusColor(MapleSocialClient.selfStatus(), t) : 0;
        MapleAvatar.drawWithStatus(g, skin, username, rect.x() + pad - 1, rect.y() + (rect.h() - face) / 2, face, statusDot, t);

        int tx = rect.x() + pad - 1 + face + pad;
        if (snap.signedIn() && snap.verifiedPlayer()) {
            int leaf = 12;
            MapleAssetTextures.drawRankLeaf(g, MaplePlatformState.rankForLocal(), tx, rect.y() + (rect.h() - leaf) / 2, leaf);
            tx += 16;
        }
        String fitted = MapleUi.fitBody(font, username == null ? "Player" : username, Math.max(16, rect.right() - pad - tx));
        MapleUi.text(g, font, fitted, tx, rect.y() + (rect.h() - MapleUi.LINE) / 2, t.text, false);
    }
}
