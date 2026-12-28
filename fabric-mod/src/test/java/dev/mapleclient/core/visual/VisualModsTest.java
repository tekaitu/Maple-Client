package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.settings.ModSettings;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.*;

class VisualModsTest {
    private static MapleConfig config() throws java.io.IOException { return MapleConfig.get(Files.createTempDirectory("maple-visual")); }

    private static void set(MapleConfig c, TimeWeatherMod m, String key, String value) {
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), key), value);
    }

    @Test void fullbrightGoesPastTheGamesOwnLimit() throws Exception {
        MapleConfig c = config();
        FullbrightMod m = new FullbrightMod();
        assertFalse(m.enabled(c), "off until the player asks");
        assertEquals(15f, m.brightness(c));
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), "level"), "10");
        assertEquals(2.4f, m.brightness(c), 0.001f);
    }

    @Test void fogStartsLaterTheLessOfItIsLeft() throws Exception {
        MapleConfig c = config();
        FogMod m = new FogMod();
        assertTrue(m.start(c, 96, 128) > 100000 && m.end(c, 128) > m.start(c, 96, 128), "none at all by default");
        dev.mapleclient.core.settings.Setting amount = ModSettings.find(m.settings(), "amount");
        ModSettings.set(c, m.id(), amount, "50");
        assertEquals(112, m.start(c, 96, 128));
        assertEquals(128, m.end(c, 128), "the world still ends in fog");
        ModSettings.set(c, m.id(), amount, "100");
        assertEquals(96, m.start(c, 96, 128), "all of it is the game's own");
        assertFalse(m.thick(c), "the Nether keeps its fog until the player asks");
    }

    @Test void blockOutlineStartsLikeTheGamesOwn() throws Exception {
        MapleConfig c = config();
        BlockOutlineMod m = new BlockOutlineMod();
        assertEquals(0x66000000, m.argb(c));
        assertEquals(2, m.width(c));
        assertTrue(m.shows(c));
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), "color"), "#E25303");
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), "opacity"), "100");
        assertEquals(0xFFE25303, m.argb(c));
    }

    @Test void hurtCameraIsStillByDefault() throws Exception {
        MapleConfig c = config();
        HurtCameraMod m = new HurtCameraMod();
        assertEquals(0f, m.strength(c));
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), "strength"), "50");
        assertEquals(0.5f, m.strength(c));
    }

    @Test void theChosenHourReplacesTheTimeButNotTheDay() throws Exception {
        MapleConfig c = config();
        TimeWeatherMod m = new TimeWeatherMod();
        assertEquals(3 * 24000 + 6000, m.time(c, 3 * 24000 + 18000), "noon on the same day");
        set(c, m, "hour", "0");
        assertEquals(18000, m.time(c, 5), "midnight");
        set(c, m, "hour", "6");
        assertEquals(24000, m.time(c, 47999), "a day starts at 6");
        set(c, m, "time", "false");
        assertEquals(47999, m.time(c, 47999));
    }

    @Test void weatherFollowsTheChoice() throws Exception {
        MapleConfig c = config();
        TimeWeatherMod m = new TimeWeatherMod();
        assertEquals(0f, m.rain(c, 1f), "clear");
        assertEquals(0f, m.thunder(c, 1f));
        set(c, m, "weather", TimeWeatherMod.RAIN);
        assertEquals(1f, m.rain(c, 0f));
        assertEquals(0f, m.thunder(c, 1f));
        set(c, m, "weather", TimeWeatherMod.THUNDER);
        assertEquals(1f, m.rain(c, 0f));
        assertEquals(1f, m.thunder(c, 0f));
        set(c, m, "weather", TimeWeatherMod.UNCHANGED);
        assertEquals(0.4f, m.rain(c, 0.4f));
        assertEquals(0.7f, m.thunder(c, 0.7f));
    }

    @Test void lookingAroundStartsWhereThePlayerLooksAndLeavesThemAlone() {
        FreeLook look = new FreeLook();
        assertFalse(look.update(true, false, false, 10, 20));
        assertTrue(look.update(true, true, false, 10, 20), "starts with the key");
        assertEquals(10f, look.yaw());
        look.turn(90, 200);
        assertEquals(100f, look.yaw());
        assertEquals(90f, look.pitch(), "cannot tip over");
        assertFalse(look.update(true, true, false, 11, 21), "the player's own view does not pull it back");
        assertEquals(100f, look.yaw());
        assertTrue(look.update(true, false, false, 10, 20), "ends with the key");
        assertFalse(look.active());
    }

    @Test void tappingKeepsLookingAroundUntilTheNextTap() {
        FreeLook look = new FreeLook();
        assertTrue(look.update(true, true, true, 0, 0));
        assertFalse(look.update(true, true, true, 0, 0), "holding is one tap");
        assertFalse(look.update(true, false, true, 0, 0));
        assertTrue(look.active());
        assertTrue(look.update(true, true, true, 0, 0));
        assertFalse(look.active());
        look.update(true, false, true, 0, 0);
        look.update(true, true, true, 0, 0);
        assertTrue(look.update(false, false, true, 0, 0), "a screen or switching the module off ends it");
        assertFalse(look.active());
    }
}
