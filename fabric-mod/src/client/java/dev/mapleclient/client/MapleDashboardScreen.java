package dev.mapleclient.client;

import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.client.ui.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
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
        boolean roomy = pw >= 420;
        int count = roomy ? 5 : 4;
        int bw = (pw - pad * 2 - gap * (count - 1)) / count;
        int bx = px + pad;
        addRenderableWidget(MapleButton.primary(bx, by, bw, bh, Component.literal("Open mods"), b -> minecraft.setScreen(new MapleMenuScreen(parent))));
        bx += bw + gap;
        MapleButton friendsBtn = MapleButton.of(bx, by, bw, bh, Component.literal("Friends"), b -> minecraft.setScreen(new SocialScreen(parent)));
        boolean hasAlert = dev.mapleclient.client.bridge.MapleSocialClient.totalUnreadMessages() > 0
            || !dev.mapleclient.client.bridge.MapleSocialClient.requests().incoming().isEmpty();
        friendsBtn.withAlertDot(hasAlert);
        addRenderableWidget(friendsBtn);
        bx += bw + gap;
        addRenderableWidget(MapleButton.of(bx, by, bw, bh, Component.literal("Wardrobe"), b -> minecraft.setScreen(new WardrobeScreen(parent))));
        bx += bw + gap;
        addRenderableWidget(MapleButton.of(bx, by, bw, bh, Component.literal("Edit HUD"), b -> minecraft.setScreen(new HudEditorScreen(this))));
        if (roomy) {
            bx += bw + gap;
            addRenderableWidget(MapleButton.of(bx, by, bw, bh, Component.literal("Appearance"), b -> minecraft.setScreen(new MapleMenuScreen(parent).withAppearance())));
        }
    }

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        MapleUi.panel(g, px, py, pw, ph, 14, t);
        int pad = compact() ? 8 : 14, x = px + pad, w = pw - pad * 2, y = py + pad;
        int accentInk = t.light ? t.accent : t.accentLight;
        MapleUi.headingText(g, font, "MAPLE CLIENT OVERVIEW", x, y, accentInk);
        String activeTheme = dev.mapleclient.core.settings.ModSettings.get(config(), dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.theme.Appearance.settings(), "theme");
        int chipW = MapleUi.smallWidth(font, activeTheme) + 20;
        int chipX = x + w - chipW;
        Gfx.fillRound(g, chipX, y - 2, chipW, 13, 6.5f, t.cardFill);
        Gfx.strokeRound(g, chipX, y - 2, chipW, 13, 6.5f, 0.5f, t.border);
        Gfx.fillRound(g, chipX + 5, y + 1, 7, 7, 3.5f, t.accent);
        MapleUi.smallText(g, font, activeTheme, chipX + 15, y, t.text, false);
        McCanvas.of(g).fill(x, y + 15, x + w, y + 16, t.border);
        y += 22;

        var visibleMods = ModRegistry.userVisible();
        long on = visibleMods.stream().filter(m -> m.enabled(config())).count();
        int cardH = ph >= 180 ? 52 : 42;
        MapleUi.elevatedCard(g, x, y, w, cardH, 8, t.cardFill, t.border, t.accent);
        row(g, x + 10, y + 8, w - 18, "Minecraft", "1.21.11  ·  " + Minecraft.getInstance().getLaunchedVersion(), t);
        row(g, x + 10, y + 22, w - 18, "Modules", on + " of " + visibleMods.size() + " enabled", t);
        if (cardH >= 50) row(g, x + 10, y + 36, w - 18, "Instance", Minecraft.getInstance().gameDirectory.toPath().toString(), t);
        y += cardH + 8;

        if (y + 44 <= py + ph - pad - 28) {
            int acctH = Math.min(54, py + ph - pad - 28 - y);
            var maple = dev.mapleclient.core.identity.MaplePlatformState.current();
            MapleUi.elevatedCard(g, x, y, w, acctH, 8, t.cardFill, maple.signedIn() ? Gfx.withAlpha(t.accent, 0x60) : t.border, maple.signedIn() ? accentInk : 0);
            int innerX = x + 10;
            int innerW = w - 18;
            if (maple.signedIn()) {
                String playerName = maple.username() != null ? maple.username() : "Connected";
                MapleUi.smallText(g, font, "Maple", innerX, y + 9, t.muted, false);
                int idX = innerX + 56;
                boolean verifiedLeaf = maple.verifiedPlayer();
                if (verifiedLeaf) {
                    dev.mapleclient.client.asset.MapleAssetTextures.drawRankLeaf(
                        g, dev.mapleclient.core.identity.MaplePlatformState.rankForLocal(), idX, y + 7, 12);
                }
                int nameX = idX + (verifiedLeaf ? 15 : 0);
                var equipped = maple.equippedBadge();
                int badgeReserve = equipped != null && equipped.label() != null && !equipped.label().isEmpty() ? 52 : 0;
                String suffix = maple.isMaplePlusActiveNow() ? "  ·  Maple+" : "";
                int availTextW = Math.max(24, innerW - (nameX - innerX) - badgeReserve);
                String fittedText = MapleUi.fitSmall(font, playerName + suffix, availTextW);
                MapleUi.smallText(g, font, fittedText, nameX, y + 9, t.text, false);
                if (equipped != null && equipped.label() != null && !equipped.label().isEmpty()) {
                    int bx = nameX + MapleUi.smallWidth(font, fittedText) + 5;
                    int bw = Math.min(48, Math.max(18, innerX + innerW - bx));
                    if (bw >= 18) {
                        int bColor = equipped.color().argb();
                        Gfx.fillRound(g, bx, y + 7, bw, 11, 3, Gfx.withAlpha(bColor, 0x2E));
                        Gfx.strokeRound(g, bx, y + 7, bw, 11, 3, 0.5f, Gfx.withAlpha(bColor, 0x88));
                        MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, equipped.label(), bw - 6), bx + bw / 2, y + 9, bColor);
                    }
                }
                if (acctH >= 38) {
                    int onlineFriends = 0;
                    for (var f : dev.mapleclient.client.bridge.MapleSocialClient.friends()) {
                        var p = f.presence();
                        if (p != null && !p.hidden() && !"offline".equalsIgnoreCase(p.status())) onlineFriends++;
                    }
                    int unread = dev.mapleclient.client.bridge.MapleSocialClient.totalUnreadMessages();
                    String socialSummary = onlineFriends + " online" + (unread > 0 ? "  ·  " + unread + " unread DM" + (unread == 1 ? "" : "s") : "");
                    rowColored(g, innerX, y + 24, innerW, "Social", socialSummary, unread > 0 ? accentInk : t.text, t);
                }
            } else {
                row(g, innerX, y + 10, innerW, "Maple", "Sign in with Microsoft in Launcher", t);
                if (acctH >= 38) row(g, innerX, y + 25, innerW, "Social", "Connect in Launcher to unlock Friends & Badges", t);
            }
        }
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
