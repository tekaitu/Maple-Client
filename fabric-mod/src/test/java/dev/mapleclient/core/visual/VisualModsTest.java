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
}
