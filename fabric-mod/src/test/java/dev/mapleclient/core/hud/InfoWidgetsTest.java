package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.ModRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InfoWidgetsTest {
    private TestContext ctx;

    @BeforeEach void setUp() {
        ModRegistry.reset(); HudElementRegistry.reset();
        ctx = new TestContext();
        ModRegistry.bind(ctx);
        CoreWidgets.register();
    }
    @AfterEach void tearDown() { ModRegistry.reset(); HudElementRegistry.reset(); }

    private static HudElement widget(String id) { return HudElementRegistry.find(id).get(); }
    private String drawn(String id) {
        TestContext.Rec rec = new TestContext.Rec();
        widget(id).render(rec, 0, 0, 0, ctx);
        return rec.line();
    }
    private void option(String id, String key, String value) {
        dev.mapleclient.core.settings.ModSettings.set(ctx.config, id, ((HudMod) widget(id)).settings().stream().filter(s -> s.key().equals(key)).findFirst().get(), value);
    }

    @Test void newWidgetsWaitInTheListAndTheOldOnesStayOnTheHud() {
        for (String id : new String[] {"direction", "clock", "playtime", "combo", "reach", "speed", "day", "server", "memory", "pack"}) {
            assertTrue(widget(id).removed(ctx.config), id);
            assertFalse(widget(id).visible(ctx.config), id);
            assertTrue(widget(id).width() > 0, id);
        }
        assertFalse(widget("fps").removed(ctx.config));
    }

    @Test void switchingAWidgetOnShowsItEvenAfterItWasRemoved() {
        MapleConfig c = ctx.config;
        HudElement clock = widget("clock");
        clock.setEnabled(c, true);
        assertTrue(clock.visible(c));
        HudLayout.remove(clock, c);
        assertFalse(clock.visible(c));
        clock.setEnabled(c, true);
        assertTrue(clock.visible(c));
        clock.setEnabled(c, false);
        assertFalse(clock.removed(c), "switched off by its key it keeps its place");
    }

    @Test void valuesAreFormatted() {
        assertEquals("0:05", InfoWidgets.duration(5));
        assertEquals("1:02:03", InfoWidgets.duration(3723));
        assertEquals("00:07", InfoWidgets.Clock.format(0, 7, 9, false, false));
        assertEquals("12:07:09 AM", InfoWidgets.Clock.format(0, 7, 9, true, true));
        assertEquals("1:00 PM", InfoWidgets.Clock.format(13, 0, 0, true, false));
        assertEquals("50%", InfoWidgets.Memory.format(512L << 20, 1024L << 20, false));
        assertEquals("512 / 1024 MB", InfoWidgets.Memory.format(512L << 20, 1024L << 20, true));
        assertEquals("Faithful 32x", InfoWidgets.Pack.clean("\u00a7bFaithful 32x.zip"));
        assertEquals(28, InfoWidgets.Pack.clean("A resource pack with a very long name").length() + 1, 1);
    }

    @Test void widgetsShowWhatTheGameReports() {
        ctx.worldTime = 24000L * 7 + 300;
        assertTrue(drawn("day").contains("7"));
        assertTrue(drawn("server").contains("Singleplayer"));
        ctx.server = "mc.example.org";
        assertTrue(drawn("server").contains("mc.example.org"));
        assertTrue(drawn("pack").contains("Default"));
        ctx.speed = 5.612;
        assertTrue(drawn("speed").contains("5.6"));
    }

    @Test void idleCombatWidgetsCanHideExceptWhileArranging() {
        assertTrue(drawn("combo").contains("0"));
        option("combo", "hideidle", "true");
        option("reach", "hideidle", "true");
        assertEquals("", drawn("combo"));
        assertEquals("", drawn("reach"));
        ctx.editing = true;
        assertTrue(drawn("combo").contains("3"));
        ctx.editing = false;
        long now = System.currentTimeMillis();
        ctx.combat.attacked("target", 2.849, now);
        ctx.combat.tick(true, false, now);
        assertTrue(drawn("combo").contains("1"));
        assertTrue(drawn("reach").contains("2.85"));
    }

    @Test void theCompassMeasuresAnglesBothWaysAround() {
        assertEquals(20f, DirectionMod.difference(350, 10));
        assertEquals(-20f, DirectionMod.difference(10, 350));
        assertEquals(-90f, DirectionMod.difference(-3600, 270));
        assertEquals(0, DirectionMod.bearing(180));
        assertEquals(90, DirectionMod.bearing(-90));
        assertEquals(180, DirectionMod.bearing(720));
    }

    @Test void theCompassShowsNamesAroundWhereThePlayerLooks() {
        ctx.yaw = 180;
        TestContext.Rec rec = new TestContext.Rec();
        widget("direction").render(rec, 0, 0, 0, ctx);
        assertTrue(rec.texts.contains("N"));
        assertFalse(rec.texts.contains("S"));
    }

    @Test void armorShowsWornPiecesAndTheirCondition() {
        ctx.armor.add(new dev.mapleclient.core.module.ItemInfo("helmet", 100, 25));
        ctx.armor.add(null);
        ctx.armor.add(new dev.mapleclient.core.module.ItemInfo("pumpkin", 0, 0));
        assertTrue(drawn("armor_status").contains("2525%"));
        int withEmpty = widget("armor_status").height();
        option("armor_status", "empty", "false");
        assertTrue(widget("armor_status").height() < withEmpty);
        option("armor_status", "layout", "Horizontal");
        option("armor_status", "display", "Percentage");
        assertEquals("25%", drawn("armor_status"));
    }

    /** The panels are dark in every theme, so the text on them must not take the text colour of a light menu. */
    @Test void textIsBrightInTheLightThemeToo() {
        ctx.armor.add(new dev.mapleclient.core.module.ItemInfo("helmet", 100, 90));
        ctx.armor.add(new dev.mapleclient.core.module.ItemInfo("pumpkin", 0, 0));
        for (String colorize : new String[] {"true", "false"}) for (String theme : new String[] {"Light", "Dark"}) {
            option("armor_status", "colorize", colorize);
            dev.mapleclient.core.theme.Appearance.setTheme(ctx.config, theme);
            for (HudElement shown : new HudElement[] {new FriendsListMod(), widget("armor_status")}) {
                String id = shown.id();
                TestContext.Rec rec = new TestContext.Rec();
                shown.render(rec, 0, 0, 0, ctx);
                assertFalse(rec.textColors.isEmpty(), id);
                for (int color : rec.textColors) {
                    int brightest = Math.max(color >> 16 & 255, Math.max(color >> 8 & 255, color & 255));
                    assertTrue(brightest >= 150, id + " draws dark text in " + theme + ": " + Integer.toHexString(color));
                }
            }
        }
    }
}
