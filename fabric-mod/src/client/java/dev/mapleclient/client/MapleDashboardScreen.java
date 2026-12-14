package dev.mapleclient.client;

import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.client.ui.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.Component;

/** Home: a short summary of this session and quick actions. */
public final class MapleDashboardScreen extends MapleScreen {
    private int px, py, pw, ph;

    public MapleDashboardScreen(Screen parent) { super(Component.literal("Maple Home"), parent); }

    @Override protected Tab activeTab() { return Tab.HOME; }

    @Override protected void init() {
        buildHeader();
        px = contentX; py = contentY; pw = contentW; ph = contentBottom - contentY;
        int pad = compact() ? 8 : 14, bh = 22, gap = 6;
        int by = py + ph - pad - bh;
        int bw = (pw - pad * 2 - gap * 3) / 4;
        addRenderableWidget(MapleButton.primary(px + pad, by, bw, bh, Component.literal("Open mods"), b -> minecraft.setScreen(new MapleMenuScreen(parent))));
        MapleButton friendsBtn = MapleButton.of(px + pad + bw + gap, by, bw, bh, Component.literal("Friends"), b -> minecraft.setScreen(new SocialScreen(parent)));
        boolean hasAlert = dev.mapleclient.client.bridge.MapleSocialClient.totalUnreadMessages() > 0
            || !dev.mapleclient.client.bridge.MapleSocialClient.requests().incoming().isEmpty();
        friendsBtn.withAlertDot(hasAlert);
        addRenderableWidget(friendsBtn);
        addRenderableWidget(MapleButton.of(px + pad + (bw + gap) * 2, by, bw, bh, Component.literal("Edit HUD"), b -> minecraft.setScreen(new HudEditorScreen(this))));
        addRenderableWidget(MapleButton.of(px + pad + (bw + gap) * 3, by, bw, bh, Component.literal("Settings"), b -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))));
    }

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        MapleUi.panel(g, px, py, pw, ph, 14, t);
        int pad = compact() ? 8 : 14, x = px + pad, w = pw - pad * 2, y = py + pad;
        int accentInk = t.light ? t.accent : t.accentLight;
        MapleUi.headingText(g, font, "YOUR SESSION", x, y, accentInk);
        McCanvas.of(g).fill(x, y + 14, x + w, y + 15, t.border);
        y += 22;
        var visibleMods = ModRegistry.userVisible();
        long on = visibleMods.stream().filter(m -> m.enabled(config())).count();
        row(g, x, y, w, "Minecraft", "1.21.11  ·  " + Minecraft.getInstance().getLaunchedVersion(), t); y += 14;
        row(g, x, y, w, "Mods", on + " of " + visibleMods.size() + " enabled", t); y += 14;
        var maple = dev.mapleclient.core.identity.MaplePlatformState.current();
        if (maple.signedIn()) {
            String playerName = maple.username() != null ? maple.username() : "Connected";
            MapleUi.smallText(g, font, "Maple", x, y, t.muted, false);
            int idX = x + 56;
            boolean verifiedLeaf = maple.verifiedPlayer();
            if (verifiedLeaf) {
                dev.mapleclient.client.asset.MapleAssetTextures.drawRankLeaf(
                    g, dev.mapleclient.core.identity.MaplePlatformState.rankForLocal(), idX, y - 2, 12);
            }
            int nameX = idX + (verifiedLeaf ? 15 : 0);
            var equipped = maple.equippedBadge();
            int badgeReserve = equipped != null && equipped.label() != null && !equipped.label().isEmpty() ? 52 : 0;
            String suffix = maple.isMaplePlusActiveNow() ? "  ·  Maple+" : "";
            int availTextW = Math.max(24, w - (nameX - x) - badgeReserve);
            String fittedText = MapleUi.fitSmall(font, playerName + suffix, availTextW);
            MapleUi.smallText(g, font, fittedText, nameX, y, t.text, false);
            if (equipped != null && equipped.label() != null && !equipped.label().isEmpty()) {
                int bx = nameX + MapleUi.smallWidth(font, fittedText) + 5;
                int bw = Math.min(48, Math.max(18, x + w - bx));
                if (bw >= 18) {
                    int bColor = equipped.color().argb();
                    Gfx.fillRound(g, bx, y - 2, bw, 11, 3, Gfx.withAlpha(bColor, 0x2E));
                    Gfx.strokeRound(g, bx, y - 2, bw, 11, 3, 0.5f, Gfx.withAlpha(bColor, 0x88));
                    MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, equipped.label(), bw - 6), bx + bw / 2, y, bColor);
                }
            }
            y += 14;
            int onlineFriends = 0;
            for (var f : dev.mapleclient.client.bridge.MapleSocialClient.friends()) {
                var p = f.presence();
                if (p != null && !p.hidden() && !"offline".equalsIgnoreCase(p.status())) onlineFriends++;
            }
            int unread = dev.mapleclient.client.bridge.MapleSocialClient.totalUnreadMessages();
            String socialSummary = onlineFriends + " online" + (unread > 0 ? "  ·  " + unread + " unread DM" + (unread == 1 ? "" : "s") : "");
            rowColored(g, x, y, w, "Social", socialSummary, unread > 0 ? accentInk : t.text, t);
            y += 14;
        } else {
            row(g, x, y, w, "Maple", "Sign in with Microsoft in Launcher", t); y += 14;
        }
        if (ph >= 150) row(g, x, y, w, "Instance", Minecraft.getInstance().gameDirectory.toPath().toString(), t);
    }

    private void row(GuiGraphics g, int x, int y, int w, String label, String value, MapleTheme t) {
        rowColored(g, x, y, w, label, value, t.text, t);
    }

    private void rowColored(GuiGraphics g, int x, int y, int w, String label, String value, int valueColor, MapleTheme t) {
        MapleUi.smallText(g, font, label, x, y, t.muted, false);
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, value, w - 56), x + 56, y, valueColor, false);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        if (minecraft.level != null) super.renderBackground(g, mx, my, delta);
        else MapleUi.dashboardBackdrop(g, width, height, theme());
    }
}
