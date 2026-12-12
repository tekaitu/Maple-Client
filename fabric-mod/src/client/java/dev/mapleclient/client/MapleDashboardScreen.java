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
        int bw = (pw - pad * 2 - gap * 2) / 3;
        addRenderableWidget(MapleButton.primary(px + pad, by, bw, bh, Component.literal("Open mods"), b -> minecraft.setScreen(new MapleMenuScreen(parent))));
        addRenderableWidget(MapleButton.of(px + pad + bw + gap, by, bw, bh, Component.literal("Edit HUD"), b -> minecraft.setScreen(new HudEditorScreen(this))));
        addRenderableWidget(MapleButton.of(px + pad + (bw + gap) * 2, by, bw, bh, Component.literal("Minecraft settings"), b -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))));
    }

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        MapleUi.panel(g, px, py, pw, ph, 14, t);
        int pad = compact() ? 8 : 14, x = px + pad, w = pw - pad * 2, y = py + pad;
        MapleUi.headingText(g, font, "YOUR SESSION", x, y, t.cyan);
        McCanvas.of(g).fill(x, y + 14, x + w, y + 15, t.border);
        y += 22;
        long on = ModRegistry.all().stream().filter(m -> m.enabled(config())).count();
        row(g, x, y, w, "Minecraft", "1.21.11  ·  " + Minecraft.getInstance().getLaunchedVersion(), t); y += 14;
        row(g, x, y, w, "Mods", on + " of " + ModRegistry.all().size() + " enabled", t); y += 14;
        var maple = dev.mapleclient.core.identity.MaplePlatformState.current();
        if (maple.signedIn()) {
            String acctText = (maple.username() != null ? maple.username() : "Connected")
                + (maple.isMaplePlusActiveNow() ? "  ·  Maple+" : "")
                + (maple.verifiedPlayer() ? "  ·  Verified" : "");
            row(g, x, y, w, "Maple", acctText, t); y += 14;
            var primary = maple.primaryBadge();
            if (primary != null && ph >= 140) {
                rowColored(g, x, y, w, "Badge", primary.label(), primary.color().argb(), t); y += 14;
            }
        } else {
            row(g, x, y, w, "Maple", "Not linked", t); y += 14;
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
