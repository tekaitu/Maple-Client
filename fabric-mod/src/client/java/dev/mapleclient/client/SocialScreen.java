package dev.mapleclient.client;

import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.ui.*;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.PlannedCatalog;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Social: friends, chat and voice are platform features (accounts, presence and messages live on the Maple backend), so they have their
 * own page, apart from the in-game modules. Until the platform is online this page says so plainly and lists what is planned; it shows
 * no friends, no counts and no online status that it does not have.
 */
public final class SocialScreen extends MapleScreen {
    private int px, py, pw, ph;

    public SocialScreen(Screen parent) { super(Component.literal("Maple Social"), parent); }

    @Override protected void init() {
        int m = compact() ? 8 : 12;
        pw = Math.min(width - m * 2, 720); px = (width - pw) / 2;
        py = TopNavBar.reserve(height) + m;
        ph = height - py - m;
        TopNavBar.attach(this, TopNavBar.Tab.SOCIAL, parent, this::addRenderableWidget);
    }

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        MapleUi.panel(g, px, py, pw, ph, 14, t);
        int pad = compact() ? 8 : 14, x = px + pad, w = pw - pad * 2, y = py + pad;
        var canvas = McCanvas.of(g);
        MapleUi.headingText(g, font, "SOCIAL", x, y, t.cyan);
        canvas.fill(x, y + 14, x + w, y + 15, t.border);
        y += 22;
        var friends = dev.mapleclient.core.social.SocialData.friends();
        if (!friends.isEmpty()) {
            // a real source has been installed by the launcher / platform: show exactly what it provides
            for (dev.mapleclient.core.social.FriendEntry f : friends) {
                if (y + 26 > py + ph - pad) break;
                Gfx.fillRound(g, x, y, w, 24, 6, t.surface);
                int dot = switch (f.presence()) { case ONLINE, IN_GAME -> t.good; case AWAY -> 0xFFE0B000; case OFFLINE -> t.muted; };
                Gfx.fillRound(g, x + 9, y + 9, 6, 6, 3, dot);
                MapleUi.text(g, font, f.name(), x + 24, y + 8, t.text, false);
                if (!f.detail().isEmpty()) MapleUi.rightSmall(g, font, f.detail(), x + w - 8, y + 9, t.muted);
                y += 28;
            }
            return;
        }
        // status card
        int cardH = 14 + 11 * 3 + 10;
        Gfx.fillRound(g, x, y, w, cardH, 8, t.surface);
        Gfx.fillRound(g, x + 10, y + 12, 8, 8, 4, t.muted);
        MapleUi.text(g, font, "The Maple platform is not online yet", x + 26, y + 10, t.text, false);
        int ty = y + 26;
        for (String line : MapleUi.wrapSmall(font, "Friends, messages and voice come from the Maple platform, not from an in-game module. Nothing below works yet, and no friends or online status are shown until it does.", w - 20, 3)) {
            MapleUi.smallText(g, font, line, x + 10, ty, t.muted, false);
            ty += 11;
        }
        y += cardH + 12;
        MapleUi.text(g, font, "Planned", x, y, t.text, false);
        y += 16;
        for (PlannedCatalog.Entry e : PlannedCatalog.ENTRIES) {
            if (e.category() != ModCategory.SOCIAL) continue;
            if (y + 30 > py + ph - pad) break;
            Gfx.fillRound(g, x, y, w, 28, 6, t.surface);
            canvas.icon(e.glyph(), x + 8, y + 8, 12, t.muted);
            MapleUi.text(g, font, e.name(), x + 28, y + 4, t.text, false);
            MapleUi.smallText(g, font, e.description(), x + 28, y + 16, t.muted, false);
            MapleUi.rightSmall(g, font, "Planned", x + w - 8, y + 10, t.muted);
            y += 32;
        }
    }
}
