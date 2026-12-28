package dev.mapleclient.client;

import dev.mapleclient.client.mod.ClientModContext;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.hud.HudElement;
import dev.mapleclient.core.hud.HudElementRegistry;
import dev.mapleclient.core.hud.HudPlaces;
import dev.mapleclient.core.perf.PerfMeter;
import dev.mapleclient.core.render.Canvas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;

/** Draws every widget that is on the HUD each frame. Allocation-free: registry snapshot, cached config, shared canvas. */
public final class MapleHudSettings {
    private static final HudPlaces PLACES = new HudPlaces();
    private MapleHudSettings() {}

    public static void render(GuiGraphics g) {
        // The HUD editor draws the widgets itself (with selection frames); drawing them here too would double every one.
        if (Minecraft.getInstance().screen instanceof HudEditorScreen) return;
        // The F3 screen fills the same corners with text.
        if (Minecraft.getInstance().getDebugOverlay().showDebugScreen()) return;
        ClientModContext ctx = ClientModContext.INSTANCE;
        MapleConfig cfg = ctx.config();
        int w = ctx.screenWidth(), h = ctx.screenHeight();
        dev.mapleclient.client.ui.Look.refresh(cfg);
        Canvas canvas = McCanvas.of(g);
        PerfMeter.HUD.begin();
        dev.mapleclient.client.mod.PvpHooks.WAYPOINTS.draw(canvas, ctx);
        dev.mapleclient.client.mod.PvpHooks.TNT.draw(canvas, ctx);
        dev.mapleclient.client.mod.PvpHooks.DAMAGE.draw(canvas, ctx, System.currentTimeMillis());
        List<HudElement> all = HudElementRegistry.all();
        PLACES.update(all, cfg, w, h);
        for (int i = 0; i < all.size(); i++) {
            HudElement e = all.get(i);
            if (e.visible(cfg)) e.render(canvas, PLACES.x(i), PLACES.y(i), 0, ctx);
        }
        PerfMeter.HUD.end();
    }
}
