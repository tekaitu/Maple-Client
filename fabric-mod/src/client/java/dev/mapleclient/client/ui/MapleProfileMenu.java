package dev.mapleclient.client.ui;

import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.bridge.MapleSocialClient;
import dev.mapleclient.core.i18n.MapleLanguage;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.layout.SocialLayout;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.List;
import java.util.function.Supplier;

/**
 * The menu behind the player's name, in the top bar and on the title screen: online status and a few pages. The status can only be
 * chosen while the player is signed in, because it means nothing otherwise.
 */
public final class MapleProfileMenu {
    /** One line of the menu that opens a page. */
    public record Action(String label, int icon, Runnable open) { }

    private static final String[] STATUSES = {"online", "away", "idle", "dnd", "offline"};
    private static final int PAD = 10, HEADER = 40, CHIP_H = 15, CHIP_ROW = 18, ROW = 17;

    private final String playerName;
    private final Supplier<PlayerSkin> skin;
    private final List<Action> actions;
    private boolean open;
    private Rect bounds;

    public MapleProfileMenu(String playerName, Supplier<PlayerSkin> skin, List<Action> actions) {
        this.playerName = playerName;
        this.skin = skin;
        this.actions = actions;
    }

    public boolean isOpen() { return open; }
    public void close() { open = false; }
    public void toggle() { open = !open; }

    private static boolean signedIn() { return MaplePlatformState.current().signedIn(); }

    /** Where the pages start, below the status choices when there are any. */
    private static int actionsTop() { return HEADER + (signedIn() ? 3 * CHIP_ROW + 6 : 2); }

    private Rect chip(int index) {
        int w = (bounds.w() - PAD * 2 - 4) / 2;
        return new Rect(bounds.x() + PAD + index % 2 * (w + 4), bounds.y() + HEADER + 2 + index / 2 * CHIP_ROW, index == STATUSES.length - 1 ? bounds.w() - PAD * 2 : w, CHIP_H);
    }

    private Rect row(int index) { return new Rect(bounds.x() + 6, bounds.y() + actionsTop() + index * ROW, bounds.w() - 12, ROW - 1); }

    public void render(GuiGraphics g, Font font, Rect anchor, int mx, int my, int screenW, int screenH, MapleTheme t) {
        if (!open || anchor == null) return;
        boolean signedIn = signedIn();
        int w = Math.min(204, screenW - 16);
        bounds = place(anchor, w, actionsTop() + actions.size() * ROW + 6, screenW, screenH);
        int x = bounds.x(), y = bounds.y(), right = bounds.right() - PAD;
        MaplePanel.popup(g, x, y, bounds.w(), bounds.h(), 10, t);

        String status = MapleSocialClient.normalizeStatus(MapleSocialClient.selfStatus());
        int statusColor = signedIn ? MapleNavigationBar.statusColor(status, t) : t.muted;
        MapleAvatar.drawWithStatus(g, skin.get(), playerName, x + PAD, y + 9, 20, signedIn ? statusColor : 0, t);
        int tx = x + 36;
        if (signedIn && MaplePlatformState.current().verifiedPlayer()) {
            MapleAssetTextures.drawRankLeaf(g, MaplePlatformState.rankForLocal(), tx, y + 10, 11);
            tx += 14;
        }
        MapleUi.headingText(g, font, MapleUi.fit(font, playerName, right - tx, MapleUi::heading), tx, y + 10, t.text);
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, signedIn ? label(status) : "Sign in with Maple Launcher", right - x - 36), x + 36, y + 21, statusColor, false);
        MaplePanel.divider(g, x + 8, y + HEADER - 4, bounds.w() - 16, t);

        if (signedIn) {
            for (int i = 0; i < STATUSES.length; i++) {
                Rect chip = chip(i);
                boolean active = STATUSES[i].equals(status), hover = chip.contains(mx, my);
                int dot = MapleNavigationBar.statusColor(STATUSES[i], t);
                Gfx.fillRound(g, chip.x(), chip.y(), chip.w(), chip.h(), 4, active ? t.cardSelected : hover ? t.cardHoverFill : t.subtleSurface);
                Gfx.strokeRound(g, chip.x(), chip.y(), chip.w(), chip.h(), 4, 0.5f, active ? dot : hover ? t.elevatedBorder : t.border);
                Gfx.fillRound(g, chip.x() + 5, chip.y() + 5, 5, 5, 2.5f, dot);
                MapleUi.smallText(g, font, MapleUi.fitSmall(font, label(STATUSES[i]), chip.w() - 16), chip.x() + 13, chip.y() + 3, active || hover ? t.text : t.muted, false);
            }
            MaplePanel.divider(g, x + 8, y + actionsTop() - 4, bounds.w() - 16, t);
        }
        for (int i = 0; i < actions.size(); i++) {
            Rect row = row(i);
            boolean hover = row.contains(mx, my);
            if (hover) Gfx.fillRound(g, row.x(), row.y(), row.w(), row.h(), 5, t.cardHoverFill);
            Glyphs.draw(g, actions.get(i).icon(), row.x() + 6, row.y() + 3, 10, hover ? t.light ? t.accent : t.accentLight : t.muted);
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, actions.get(i).label(), row.w() - 26), row.x() + 21, row.y() + 4, hover ? t.text : t.muted, false);
        }
    }

    /** Below the button, above it, or else beside it, so the menu never covers the button that closes it again. */
    static Rect place(Rect anchor, int w, int h, int screenW, int screenH) {
        boolean below = anchor.bottom() + 5 + h <= screenH - 6, above = anchor.y() - 5 - h >= 6;
        int x = below || above ? anchor.right() - w : anchor.x() - 5 - w;
        return SocialLayout.clampedPopover(x, below ? anchor.bottom() + 5 : above ? anchor.y() - 5 - h : anchor.bottom() - h, w, h, screenW, screenH);
    }

    /** Uses the click, unless it is outside the menu and its button: then the menu only closes. */
    public boolean mouseClicked(double mx, double my, int button, Rect anchor) {
        if (!open) return false;
        if (bounds == null || !bounds.contains(mx, my)) {
            open = false;
            return anchor != null && anchor.contains(mx, my);
        }
        if (button != 0) return true;
        for (int i = 0; signedIn() && i < STATUSES.length; i++) if (chip(i).contains(mx, my)) MapleSocialClient.setSelfStatusAsync(STATUSES[i]);
        for (int i = 0; i < actions.size(); i++) {
            if (!row(i).contains(mx, my)) continue;
            open = false;
            actions.get(i).open().run();
            return true;
        }
        return true;
    }

    private static String label(String status) { return MapleLanguage.tr("social.status." + status); }
}
