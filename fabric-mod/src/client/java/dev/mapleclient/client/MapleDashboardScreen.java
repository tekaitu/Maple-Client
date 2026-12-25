package dev.mapleclient.client;

import dev.mapleclient.client.bridge.MapleSocialClient;
import dev.mapleclient.client.dashboard.DashboardConfig;
import dev.mapleclient.client.dashboard.MapleDashboard;
import dev.mapleclient.client.ui.*;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Home combines a primary destination, quick actions and live session information. */
public final class MapleDashboardScreen extends MapleScreen {
    private int x, y, w, h, mainW, sideX, sideW, actionsY, cardW, cardH, serverY;
    private java.util.List<DashboardConfig.Partner> featured = java.util.List.of();
    private boolean split;

    public MapleDashboardScreen(Screen parent) { super(Component.literal("Maple Home"), parent); }
    @Override protected Tab activeTab() { return Tab.HOME; }

    @Override protected void init() {
        buildHeader();
        x = contentX; y = contentY; w = contentW; h = contentBottom - contentY;
        split = w >= 440 && h >= 155;
        int gap = 8;
        sideW = split ? Math.min(190, Math.max(138, w / 4)) : 0;
        mainW = w - (split ? sideW + gap : 0);
        sideX = x + mainW + gap;
        int heroH = h >= 205 ? 66 : 52;
        int buttonW = Math.min(92, mainW / 3);
        int by = y + (heroH - 22) / 2;
        boolean world = minecraft.level != null;
        addRenderableWidget(MapleButton.primary(x + mainW - buttonW - 10, by, buttonW, 22,
            Component.literal(world ? "Edit HUD" : "Browse servers"), b -> {
                if (world) minecraft.setScreen(new HudEditorScreen(this));
                else minecraft.setScreen(new MapleJoinMultiplayerScreen(this));
            }));
        actionsY = y + heroH + 23;
        int cols = mainW >= 290 ? 2 : 1;
        cardW = (mainW - (cols - 1) * 6) / cols;
        int available = contentBottom - actionsY - (split ? 0 : 0);
        cardH = Math.max(26, Math.min(64, (available - (4 / cols - 1) * 6) / (4 / cols)));
        String[] titles = {"Settings", "Wardrobe", "Friends", "Edit HUD"};
        String[] desc = {"Configure modules and keybinds", "Manage your cosmetics", "Friends and conversations", "Arrange your widgets"};
        int[] icons = {Icons.SETTINGS, Icons.COSMETICS, Icons.MULTIPLAYER, Icons.HUD};
        for (int i = 0; i < titles.length; i++) {
            int col = i % cols, row = i / cols;
            int bx = x + col * (cardW + 6), by2 = actionsY + row * (cardH + 6);
            final int action = i;
            addRenderableWidget(new MapleActionCard(bx, by2, cardW, cardH, icons[i], titles[i], desc[i], false, b -> {
                switch (action) {
                    case 0 -> minecraft.setScreen(new MapleMenuScreen(this));
                    case 1 -> minecraft.setScreen(new WardrobeScreen(this));
                    case 2 -> minecraft.setScreen(new SocialScreen(this));
                    case 3 -> minecraft.setScreen(new HudEditorScreen(this));
                }
            }));
        }
        featured = minecraft.level == null ? MapleDashboard.get().partners().stream().limit(2).toList() : java.util.List.of();
        int rows = (4 + cols - 1) / cols;
        int sectionY = actionsY + rows * (cardH + 6) - 7;
        int room = contentBottom - sectionY;
        if (!featured.isEmpty() && room >= 48) {
            serverY = sectionY;
            int serverH = Math.min(30, (room - 16 - (featured.size() - 1) * 4) / featured.size());
            for (int i = 0; i < featured.size(); i++) {
                var server = featured.get(i);
                addRenderableWidget(new MapleActionCard(x, serverY + 14 + i * (serverH + 4), mainW, serverH,
                    Icons.SERVER, server.name(), server.tagline() == null || server.tagline().isBlank() ? server.address() : server.tagline(),
                    false, b -> minecraft.setScreen(new MapleJoinMultiplayerScreen(this))));
            }
        } else serverY = 0;    }

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        int heroH = h >= 205 ? 66 : 52;
        MaplePage.surface(g, x, y, mainW, heroH, t);
        Gfx.fillRound(g, x + 1, y + 10, 3, heroH - 20, 1.5f, t.accent);
        int titleY = y + (heroH - 26) / 2;
        int avail = mainW - Math.min(92, mainW / 3) - 32;
        MapleUi.headingText(g, font, minecraft.level == null ? "Multiplayer" : "HUD editor", x + 13, titleY, t.text);
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, minecraft.level == null ? "Explore your saved and featured servers." : "Arrange your on-screen widgets.", avail),
            x + 13, titleY + 13, t.muted, false);
        MaplePage.section(g, font, x + 2, actionsY - 15, "Quick access", t);
        if (serverY > 0) MaplePage.section(g, font, x + 2, serverY, "Featured servers", t);
        if (!split) return;
        MaplePage.surface(g, sideX, y, sideW, h, t);
        MaplePage.section(g, font, sideX + 12, y + 12, "Session", t);
        MaplePanel.divider(g, sideX + 12, y + 27, sideW - 24, t);
        var snap = MaplePlatformState.current();
        int sy = y + 36;
        sessionRow(g, sy, "Minecraft", "1.21.11 · Fabric", t); sy += 34;
        long enabled = ModRegistry.userVisible().stream().filter(m -> m.enabled(config())).count();
        sessionRow(g, sy, "Modules", enabled + " of " + ModRegistry.userVisible().size() + " enabled", t); sy += 34;
        MaplePanel.divider(g, sideX + 12, sy + 2, sideW - 24, t); sy += 12;
        sessionRow(g, sy, "Maple account", snap.signedIn() ? (snap.username() == null ? "Connected" : snap.username()) : "Sign in via Launcher", t);
        if (snap.signedIn() && sy + 54 < y + h)
            sessionRow(g, sy + 34, "Conversations", MapleSocialClient.totalUnreadMessages() + " unread", t);
    }

    private void sessionRow(GuiGraphics g, int y, String label, String value, MapleTheme t) {
        MapleUi.smallText(g, font, label, sideX + 12, y, t.muted, false);
        MapleUi.text(g, font, MapleUi.fitBody(font, value, sideW - 24), sideX + 12, y + 12, t.text, false);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        if (minecraft.level != null) super.renderBackground(g, mx, my, delta);
        else MapleUi.dashboardBackdrop(g, width, height, theme());
    }
}