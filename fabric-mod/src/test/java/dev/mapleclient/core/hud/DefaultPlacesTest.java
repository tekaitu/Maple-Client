package dev.mapleclient.core.hud;

import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Widgets the player has never moved do not cover each other. */
class DefaultPlacesTest {
    private TestContext ctx;

    @BeforeEach void setUp() {
        ModRegistry.reset(); HudElementRegistry.reset();
        ctx = new TestContext();
        ModRegistry.bind(ctx);
        CoreWidgets.register();
        ctx.editing = true; // every widget at the size of its example
    }
    @AfterEach void tearDown() { ModRegistry.reset(); HudElementRegistry.reset(); }

    private void screen(int w, int h) { ctx.screenW = w; ctx.screenH = h; }

    private List<String> overlaps() {
        List<HudElement> shown = HudLayout.active(HudElementRegistry.all(), ctx.config);
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < shown.size(); i++) for (int j = 0; j < i; j++) {
            HudElement a = shown.get(i), b = shown.get(j);
            int ax = a.x(ctx.config, ctx.screenW), ay = a.y(ctx.config, ctx.screenH), bx = b.x(ctx.config, ctx.screenW), by = b.y(ctx.config, ctx.screenH);
            if (ax < bx + b.width() && bx < ax + a.width() && ay < by + b.height() && by < ay + a.height())
                out.add(b.id() + "@" + by + "+" + b.height() + " and " + a.id() + "@" + ay + "+" + a.height());
        }
        return out;
    }

    @Test void theDefaultPlacesAreApart() {
        for (HudElement e : HudElementRegistry.all()) e.setEnabled(ctx.config, true);
        screen(640, 360);
        assertEquals(new ArrayList<String>(), overlaps());
    }

    @Test void widgetsSwitchedOnOneByOneFindFreePlacesOnASmallScreen() {
        screen(427, 240);
        for (String id : new String[] {"potion_effects", "direction", "boss_bar", "coordinates", "clock", "speed", "scoreboard", "item_counter", "cps"})
            HudLayout.switchMod((MapleMod) HudElementRegistry.find(id).get(), true, ctx.config, ctx);
        assertEquals(new ArrayList<String>(), overlaps());
    }

    @Test void switchingOnAgainKeepsThePlaceThePlayerChose() {
        HudElement fps = HudElementRegistry.find("fps").get();
        fps.setPosition(ctx.config, 200, 100, ctx.screenW, ctx.screenH);
        HudLayout.remove(fps, ctx.config);
        HudLayout.switchMod((MapleMod) fps, true, ctx.config, ctx);
        assertEquals(200, fps.x(ctx.config, ctx.screenW));
        assertEquals(100, fps.y(ctx.config, ctx.screenH));
    }
}
