package dev.cirrus.client;

import dev.cirrus.client.render.McCanvas;
import dev.cirrus.client.ui.*;
import dev.cirrus.core.module.PlannedCatalog;
import dev.cirrus.core.theme.CirrusTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Friends is a platform feature (accounts, presence and chat live on the Maple backend), so it has its own tab, apart from the
 * in-game modules. Until the platform is online this page says so plainly and lists what is planned; it shows no fake friends.
 */
public final class CirrusFriendsScreen extends CirrusScreen {
    private int px, py, pw, ph;

    public CirrusFriendsScreen(Screen parent) { super(Component.literal("Maple Friends"), parent); }

    @Override protected Tab activeTab() { return Tab.FRIENDS; }

    @Override protected void init() {
        buildHeader();
        px = contentX; py = contentY; pw = contentW; ph = contentBottom - contentY;
        int pad = compact() ? 8 : 14, bh = 22;
        addRenderableWidget(CirrusButton.primary(px + pad, py + ph - pad - bh, Math.min(160, pw - pad * 2), bh, Component.literal("Open mods"), b -> minecraft.setScreen(new CirrusMenuScreen(parent))));
    }

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, CirrusTheme t) {
        CirrusUi.panel(g, px, py, pw, ph, 14, t);
        int pad = compact() ? 8 : 14, x = px + pad, w = pw - pad * 2, y = py + pad;
        CirrusUi.headingText(g, font, "FRIENDS", x, y, t.cyan);
        McCanvas.of(g).fill(x, y + 14, x + w, y + 15, t.border);
        y += 22;
        CirrusUi.text(g, font, "Friends is not online yet", x, y, t.text, false);
        y += 14;
        for (String line : CirrusUi.wrapSmall(font, "Friends, chat and voice come from the Maple platform, not from an in-game module, so they live here and not in the mod list. Nothing below works yet, and no friends are shown until it does.", w, 3)) {
            CirrusUi.smallText(g, font, line, x, y, t.muted, false);
            y += 11;
        }
        y += 6;
        var canvas = McCanvas.of(g);
        for (PlannedCatalog.Entry e : PlannedCatalog.ENTRIES) {
            if (e.category() != dev.cirrus.core.module.ModCategory.SOCIAL) continue;
            if (y + 22 > py + ph - pad - 30) break;
            Gfx.fillRound(g, x, y, w, 20, 6, t.surface);
            canvas.icon(e.glyph(), x + 5, y + 4, 12, t.muted);
            CirrusUi.text(g, font, e.name(), x + 24, y + 5, t.text, false);
            CirrusUi.rightSmall(g, font, "Planned", x + w - 6, y + 6, t.muted);
            y += 24;
        }
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        if (minecraft.level != null) super.renderBackground(g, mx, my, delta);
        else CirrusUi.dashboardBackdrop(g, width, height, theme());
    }
}
