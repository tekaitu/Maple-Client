package dev.mapleclient.client;

import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.client.ui.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

/** First-run choices are persisted per game directory; skipping completes onboarding with defaults. */
public final class MapleWelcomeScreen extends MapleScreen {
    private int px, py, pw, ph, brandSize;
    private boolean roomy;

    public MapleWelcomeScreen(Screen parent) { super(Component.literal("Welcome to Maple"), parent); }

    @Override protected void init() {
        pw = Math.min(300, width - 16);
        roomy = height >= 230;
        brandSize = roomy ? 32 : 22;
        ph = Math.min(height - 16, roomy ? 170 : 120);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        int bw = pw - 48, x = px + 24, rowH = 22;
        int y = py + ph - 14 - rowH;
        int half = (bw - 6) / 2;
        addRenderableWidget(MapleButton.primary(x, y, half, rowH, Component.literal("Continue"), b -> finish()));
        addRenderableWidget(MapleButton.of(x + half + 6, y, half, rowH, Component.literal("Skip"), b -> finish()));
    }

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        MaplePanel.floating(g, px, py, pw, ph, 16, t);
        int y = py + 14;
        MapleUi.brand(g, (width - MapleUi.brandWidth(font, brandSize)) / 2, y, brandSize, t);
        y += brandSize + 8;
        MaplePanel.divider(g, px + 18, y - 3, pw - 36, t);
        MapleUi.centeredHeading(g, font, "WELCOME TO MAPLE", width / 2, y + 4, t.text);
        y += 18;
        MapleUi.centered(g, font, "Press Right Shift in game to open the menu.", width / 2, y, t.text);
        if (roomy) {
            y += 16;
            MapleUi.centeredSmall(g, font, "Turn features on, move them, and tune each one in its settings.", width / 2, y, t.muted);
        }
    }

    private void finish() {
        config().put("onboarding.complete", "true");
        Screen target = (parent == null || parent.getClass() == TitleScreen.class) ? new MapleTitleScreen() : parent;
        minecraft.setScreen(target);
    }
    @Override public void onClose() { finish(); }
}
