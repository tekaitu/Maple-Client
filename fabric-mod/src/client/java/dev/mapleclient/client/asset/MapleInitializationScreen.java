package dev.mapleclient.client.asset;

import dev.mapleclient.client.MapleTitleScreen;
import dev.mapleclient.client.MapleWelcomeScreen;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.MaplePanel;
import dev.mapleclient.client.ui.MapleScreen;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.core.theme.Brand;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

/** Responsive first-launch progress view; all network work is handled by AssetManager's worker. */
public final class MapleInitializationScreen extends MapleScreen {
    private final AssetManager assets;
    private boolean continued;

    public MapleInitializationScreen(Screen parent, AssetManager assets) {
        super(Component.literal("Initializing Maple"), parent);
        this.assets = assets;
        assets.initialize();
    }

    @Override public void tick() {
        if (!continued && assets.snapshot().finished()) {
            continued = true;
            MapleAssetTextures.load(assets);
            Minecraft client = Minecraft.getInstance();
            Screen nextParent = (parent == null || parent.getClass() == TitleScreen.class)
                ? new MapleTitleScreen()
                : parent;
            client.setScreen(dev.mapleclient.core.ui.WelcomePage.wanted(config()) ? new MapleWelcomeScreen(nextParent) : nextParent);
        }
    }

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        boolean roomy = height >= 200;
        int margin = roomy ? 16 : 12;
        int pw = Math.min(320, Math.max(180, width - margin));
        int ph = Math.min(height - margin, roomy ? 196 : 144);
        int px = (width - pw) / 2;
        int py = (height - ph) / 2;
        int cxm = width / 2;
        int accentInk = t.light ? t.accent : t.accentLight;

        MaplePanel.floating(g, px, py, pw, ph, roomy ? 16 : 12, t);

        int mark = roomy ? 28 : 20;
        int y = py + (roomy ? 14 : 10);
        if (MapleUi.brandWidth(font, mark) <= pw - 24) {
            MapleUi.brand(g, (width - MapleUi.brandWidth(font, mark)) / 2, y, mark, t);
        } else {
            MapleUi.mark(g, cxm - Brand.markWidth(mark) / 2, y, mark, t);
        }
        y += mark + (roomy ? 10 : 6);

        MapleUi.loadingFrame(g, cxm - 10, y, 20, System.currentTimeMillis() / 80L);
        y += roomy ? 26 : 24;

        AssetManager.Snapshot status = assets.snapshot();
        MapleUi.centeredHeading(g, font, MapleUi.fit(font, "PREPARING YOUR CLIENT", pw - 24, MapleUi::heading), cxm, y, t.text);
        y += 14;
        MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, status.message(), pw - 28), cxm, y, accentInk);
        if (roomy) {
            y += 13;
            String count = status.totalRequired() == 0
                ? "Checking available resources"
                : status.downloadedRequired() + " of " + status.totalRequired() + " required files verified";
            MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, count, pw - 28), cxm, y, t.muted);
        }

        int barW = Math.max(80, pw - 56);
        int barX = cxm - barW / 2;
        int barY = py + ph - (roomy ? 18 : 14);
        Gfx.fillRound(g, barX, barY, barW, 6, 3, t.controlTrack);
        float progress = status.totalRequired() == 0 ? 0f : Math.min(1f, (float) status.downloadedRequired() / status.totalRequired());
        int pwid = Math.max(status.state() == AssetManager.State.DOWNLOADING ? 6 : 0, Math.round(barW * progress));
        if (pwid > 0) Gfx.fillRound(g, barX, barY, pwid, 6, 3, t.accent);
    }

    @Override public boolean shouldCloseOnEsc() { return false; }
}
