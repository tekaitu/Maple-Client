package dev.mapleclient.client.asset;

import dev.mapleclient.client.MapleTitleScreen;
import dev.mapleclient.client.MapleWelcomeScreen;
import dev.mapleclient.client.ui.MapleScreen;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.ui.Gfx;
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
            client.setScreen(config().getBoolean("onboarding.complete", false) ? nextParent : new MapleWelcomeScreen(nextParent));
        }
    }

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        boolean roomy = height >= 200;
        int pw = Math.min(320, width - 16), ph = Math.min(height - 16, roomy ? 196 : 150);
        int px = (width - pw) / 2, py = (height - ph) / 2, cxm = width / 2;
        MapleUi.panel(g, px, py, pw, ph, 18, t);
        int mark = roomy ? 30 : 22;
        int y = py + 14;
        MapleUi.brand(g, (width - MapleUi.brandWidth(font, mark)) / 2, y, mark, t);
        y += mark + 10;
        MapleUi.loadingFrame(g, cxm - 10, y, 20, System.currentTimeMillis() / 80L);
        y += 26;
        AssetManager.Snapshot status = assets.snapshot();
        MapleUi.centeredHeading(g, font, "PREPARING YOUR CLIENT", cxm, y, t.text);
        y += 14;
        MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, status.message(), pw - 32), cxm, y, t.cyan);
        if (roomy) {
            y += 13;
            String count = status.totalRequired() == 0 ? "Checking available resources"
                : status.downloadedRequired() + " of " + status.totalRequired() + " required files verified";
            MapleUi.centeredSmall(g, font, count, cxm, y, t.muted);
        }
        int barW = pw - 64, barX = cxm - barW / 2, barY = py + ph - 18;
        Gfx.fillRound(g, barX, barY, barW, 6, 3, t.surface);
        float progress = status.totalRequired() == 0 ? 0f : Math.min(1f, (float) status.downloadedRequired() / status.totalRequired());
        int pwid = Math.max(status.state() == AssetManager.State.DOWNLOADING ? 6 : 0, Math.round(barW * progress));
        if (pwid > 0) Gfx.fillRound(g, barX, barY, pwid, 6, 3, t.accent);
    }

    @Override public boolean shouldCloseOnEsc() { return false; }
}
