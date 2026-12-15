package dev.mapleclient.client;

import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.core.i18n.MapleLanguage;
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
        addRenderableWidget(MapleButton.primary(bx, by, bw, bh, Component.literal(MapleLanguage.tr("overview.openMods")), b -> minecraft.setScreen(new MapleMenuScreen(parent))));
        bx += bw + gap;
        MapleButton friendsBtn = MapleButton.of(bx, by, bw, bh, Component.literal(MapleLanguage.tr("overview.friends")), b -> minecraft.setScreen(new SocialScreen(parent)));
        boolean hasAlert = dev.mapleclient.client.bridge.MapleSocialClient.totalUnreadMessages() > 0
            || !dev.mapleclient.client.bridge.MapleSocialClient.requests().incoming().isEmpty();
        friendsBtn.withAlertDot(hasAlert);
        addRenderableWidget(friendsBtn);
        bx += bw + gap;
        addRenderableWidget(MapleButton.of(bx, by, bw, bh, Component.literal(MapleLanguage.tr("overview.wardrobe")), b -> minecraft.setScreen(new WardrobeScreen(parent))));
        bx += bw + gap;
        addRenderableWidget(MapleButton.of(bx, by, bw, bh, Component.literal(MapleLanguage.tr("overview.editHud")), b -> minecraft.setScreen(new HudEditorScreen(this))));
        if (roomy) {
            bx += bw + gap;
            addRenderableWidget(MapleButton.of(bx, by, bw, bh, Component.literal(MapleLanguage.tr("overview.appearance")), b -> minecraft.setScreen(new MapleMenuScreen(parent).withAppearance())));
        }
    }

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        MaplePanel.floating(g, px, py, pw, ph, 14, t);
        int pad = compact() ? 8 : 14, x = px + pad, w = pw - pad * 2, y = py + pad;
        int accentInk = t.light ? t.accent : t.accentLight;
        MapleUi.headingText(g, font, MapleLanguage.tr("overview.heading"), x, y, accentInk);
        String activeTheme = dev.mapleclient.core.settings.ModSettings.get(config(), dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.theme.Appearance.settings(), "theme");
        int chipW = MapleUi.smallWidth(font, activeTheme) + 20;
        int chipX = x + w - chipW;
        MaplePanel.card(g, chipX, y - 2, chipW, 13, 6.5f, t.cardFill, t.elevatedBorder, 0);
        Gfx.fillRound(g, chipX + 5, y + 1, 7, 7, 3.5f, t.accent);
        MapleUi.smallText(g, font, activeTheme, chipX + 15, y, t.text, false);
        MaplePanel.divider(g, x, y + 15, w, t);
        y += 22;

        var visibleMods = ModRegistry.userVisible();
        long on = visibleMods.stream().filter(m -> m.enabled(config())).count();
        int cardH = ph >= 210 ? 66 : (ph >= 180 ? 52 : 42);
        MaplePanel.card(g, x, y, w, cardH, 8, t.cardFill, t.elevatedBorder, t.accent);
        row(g, x + 10, y + 8, w - 18, MapleLanguage.tr("overview.minecraft"), "1.21.11  ·  " + Minecraft.getInstance().getLaunchedVersion(), t);
        row(g, x + 10, y + 22, w - 18, MapleLanguage.tr("overview.modules"), MapleLanguage.fmt("overview.modulesEnabled", on, visibleMods.size()), t);
        if (cardH >= 50) row(g, x + 10, y + 36, w - 18, MapleLanguage.tr("overview.instance"), Minecraft.getInstance().gameDirectory.toPath().toString(), t);
        if (cardH >= 64) row(g, x + 10, y + 50, w - 18, MapleLanguage.tr("overview.playtime"), MapleLanguage.tr("overview.playtimeNote"), t);
        y += cardH + 8;

        if (y + 44 <= py + ph - pad - 28) {
            int acctH = Math.min(54, py + ph - pad - 28 - y);
            var maple = dev.mapleclient.core.identity.MaplePlatformState.current();
            MaplePanel.card(g, x, y, w, acctH, 8, t.cardFill, maple.signedIn() ? Gfx.withAlpha(t.accent, 0x70) : t.elevatedBorder, maple.signedIn() ? accentInk : 0);
            int innerX = x + 10;
            int innerW = w - 18;
            if (maple.signedIn()) {
                String playerName = maple.username() != null ? maple.username() : MapleLanguage.tr("overview.connected");
                MapleUi.smallText(g, font, MapleLanguage.tr("overview.maple"), innerX, y + 9, t.muted, false);
                int idX = innerX + 56;
                boolean verifiedLeaf = maple.verifiedPlayer();
                if (verifiedLeaf) {
                    dev.mapleclient.client.asset.MapleAssetTextures.drawRankLeaf(
                        g, dev.mapleclient.core.identity.MaplePlatformState.rankForLocal(), idX, y + 7, 12);
                }
                int nameX = idX + (verifiedLeaf ? 15 : 0);
                var equipped = maple.equippedBadge();
                boolean showBadge = equipped != null && !equipped.isRankOnly() && equipped.label() != null && !equipped.label().isEmpty();
                int badgeReserve = showBadge ? 52 : 0;
                String suffix = maple.isMaplePlusActiveNow() ? "  ·  Maple+" : "";
                int availTextW = Math.max(24, innerW - (nameX - innerX) - badgeReserve);
                String fittedText = MapleUi.fitSmall(font, playerName + suffix, availTextW);
                MapleUi.smallText(g, font, fittedText, nameX, y + 9, t.text, false);
                if (showBadge) {
                    int bx = nameX + MapleUi.smallWidth(font, fittedText) + 5;
                    MapleBadgePill.drawTag(g, font, equipped.label(), equipped.color().argb(), bx, y + 7, 11, Math.max(0, innerX + innerW - bx));
                }
                if (acctH >= 38) {
                    int onlineFriends = 0;
                    for (var f : dev.mapleclient.client.bridge.MapleSocialClient.friends()) {
                        var p = f.presence();
                        if (p != null && !p.hidden() && !"offline".equalsIgnoreCase(p.status())) onlineFriends++;
                    }
                    int unread = dev.mapleclient.client.bridge.MapleSocialClient.totalUnreadMessages();
                    String unreadPart = unread > 0
                        ? "  ·  " + MapleLanguage.fmt(unread == 1 ? "overview.unreadDmSingular" : "overview.unreadDmPlural", unread)
                        : "";
                    String socialSummary = MapleLanguage.fmt("overview.socialOnline", onlineFriends) + unreadPart;
                    rowColored(g, innerX, y + 24, innerW, MapleLanguage.tr("overview.social"), socialSummary, unread > 0 ? accentInk : t.text, t);
                }
            } else {
                row(g, innerX, y + 10, innerW, MapleLanguage.tr("overview.maple"), MapleLanguage.tr("overview.signInLauncher"), t);
                if (acctH >= 38) row(g, innerX, y + 25, innerW, MapleLanguage.tr("overview.social"), MapleLanguage.tr("overview.connectLauncherSocial"), t);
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
