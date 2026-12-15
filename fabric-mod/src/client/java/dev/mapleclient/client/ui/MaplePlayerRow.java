package dev.mapleclient.client.ui;

import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.core.identity.MapleBadge;
import dev.mapleclient.core.identity.MapleRank;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * Feather-inspired player list row: avatar + live status dot, pre-name Maple Role Leaf,
 * IGN, optional single separate role badge pill, presence detail line, and unread counter.
 */
public final class MaplePlayerRow {
    private MaplePlayerRow() { }

    public static void draw(GuiGraphics g, Font font, int x, int y, int w, int h,
                            PlayerSkin skin, String username, int statusColor,
                            boolean verifiedLeaf, MapleRank rank, MapleBadge badge,
                            String subtext, int unreadCount, boolean selected, boolean hovered,
                            int rightControlsReserve, MapleTheme t) {
        int accentInk = t.light ? t.accent : t.accentLight;
        int fill = selected ? t.cardSelected : (hovered ? t.cardHover : t.cardFill);
        int border = selected ? t.accent : (hovered ? t.elevatedBorder : t.border);
        MaplePanel.card(g, x, y, w, h, 7, fill, border, selected ? accentInk : 0);

        int avatarSize = Math.min(18, Math.max(14, h - 14));
        int ax = x + 7;
        int ay = y + (h - avatarSize) / 2;
        MapleAvatar.drawWithStatus(g, skin, username, ax, ay, avatarSize, statusColor, t);

        int textStart = ax + avatarSize + 7;
        int unreadReserve = unreadCount > 0 ? 22 : 4;
        int rightLimit = x + w - rightControlsReserve - unreadReserve;

        int nameX = textStart;
        if (verifiedLeaf) {
            MapleAssetTextures.drawRankLeaf(g, rank, textStart, y + 5, 11);
            nameX += 14;
        }

        boolean showBadge = badge != null && !badge.isRankOnly() && badge.label() != null && !badge.label().isEmpty();
        int badgeReserve = showBadge ? 44 : 0;
        String safeName = (username == null || username.isBlank()) ? "Maple Player" : username;
        String fittedName = MapleUi.fitBody(font, safeName, Math.max(28, rightLimit - nameX - badgeReserve));
        MapleUi.text(g, font, fittedName, nameX, y + 6, t.text, false);

        if (showBadge) {
            int bx = nameX + MapleUi.bodyWidth(font, fittedName) + 4;
            MapleBadgePill.drawTag(g, font, badge.label(), badge.color().argb(), bx, y + 5, 11, Math.max(0, rightLimit - bx));
        }

        if (subtext != null && !subtext.isBlank()) {
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, subtext, Math.max(24, rightLimit - textStart)),
                textStart, y + h - 12, t.muted, false);
        }

        if (unreadCount > 0) {
            MapleBadgePill.drawUnreadCount(g, font, unreadCount, rightLimit + 8, y + (h - 13) / 2, t);
        }
    }
}
