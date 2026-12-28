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
        assertEquals(0, m.fill(c), "no filled sides until the player asks");
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), "fill"), "true");
        assertEquals(0x33E25303, m.fill(c));
    }

    @Test void hurtCameraIsStillByDefault() throws Exception {
        MapleConfig c = config();
        HurtCameraMod m = new HurtCameraMod();
        assertEquals(0f, m.strength(c));
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), "strength"), "50");
        assertEquals(0.5f, m.strength(c));
    }

    @Test void everySideOfABoxFacesOutward() {
        java.util.List<double[]> corners = new java.util.ArrayList<>();
        BoxSides.add(-1, -1, -1, 1, 1, 1, (x, y, z) -> corners.add(new double[] {x, y, z}));
        assertEquals(24, corners.size());
        java.util.Set<String> normals = new java.util.HashSet<>();
        for (int i = 0; i < 24; i += 4) {
            double[] a = corners.get(i), b = corners.get(i + 1), d = corners.get(i + 2), e = corners.get(i + 3);
            double[] u = {b[0] - a[0], b[1] - a[1], b[2] - a[2]}, v = {d[0] - b[0], d[1] - b[1], d[2] - b[2]};
            double[] n = {u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]};
            assertEquals(4, n[0] * a[0] + n[1] * a[1] + n[2] * a[2], "counterclockwise seen from outside");
            for (int k = 0; k < 3; k++) assertEquals(a[k] + d[k], b[k] + e[k], "four corners of one square");
            normals.add(java.util.Arrays.toString(n));
        }
        assertEquals(6, normals.size());
    }

    @Test void fieldOfViewKeepsTheBowButNotTheSprint() throws Exception {
        MapleConfig c = config();
        FieldOfViewMod m = new FieldOfViewMod();
        assertEquals(1f, m.factor(c, 1.15f, 1f), 0.0001f, "sprinting changes nothing");
        assertEquals(0.85f, m.factor(c, 1.15f * 0.85f, 0.85f), 0.0001f, "the bow still zooms");
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), "movement"), "100");
        assertEquals(1.15f * 0.85f, m.factor(c, 1.15f * 0.85f, 0.85f), 0.0001f, "all of it is the game's own");
        assertTrue(m.water(c));
    }

    @Test void longTitlesShrinkToTheScreen() throws Exception {
        MapleConfig c = config();
        TitlesMod m = new TitlesMod();
        assertEquals(0.6f, m.scale(c, 200, 427), 0.0001f);
        assertEquals(411f, 1000 * m.scale(c, 1000, 427), 0.01f, "as wide as the screen with a margin");
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), "fit"), "false");
        assertEquals(0.6f, m.scale(c, 1000, 427), 0.0001f);
    }

    @Test void tabListShowsPingAsANumber() throws Exception {
        MapleConfig c = config();
        TabListMod m = new TabListMod();
        assertEquals("48", m.text(c, 48));
        assertEquals("9999", m.text(c, 123456));
        assertEquals("?", m.text(c, -1));
        assertEquals(28, m.room(c, 13));
        assertNotEquals(m.color(c, 20), m.color(c, 400));
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), "ping"), "Bars");
        assertTrue(m.bars(c));
        assertEquals(13, m.room(c, 13));
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), "ping"), "Hidden");
        assertEquals("", m.text(c, 48));
    }

    @Test void onlyTallTooltipsScroll() throws Exception {
        MapleConfig c = config();
        TooltipScrollMod m = new TooltipScrollMod();
        assertEquals(40, m.top(c, 40, 100, 240, 1, 0), "one that fits stays where the game put it");
        m.scrolled(-1, 10);
        assertEquals(6, m.top(c, -66, 300, 240, 1, 20), "a tall one starts at its first line, whatever was scrolled before");
        m.scrolled(-1, 30);
        assertEquals(-14, m.top(c, -66, 300, 240, 1, 40));
        m.scrolled(-50, 50);
        assertEquals(240 - 6, m.top(c, -66, 300, 240, 1, 60) + 300, "it stops at the last line");
        m.scrolled(50, 70);
        assertEquals(6, m.top(c, -66, 300, 240, 1, 80), "and at the first");
        m.scrolled(-1, 90);
        assertEquals(6, m.top(c, -66, 300, 240, 2, 100), "another item starts again");
        m.scrolled(-1, 110);
        assertEquals(6, m.top(c, -66, 300, 240, 2, 900), "so does one that is opened again");
    }

    @Test void menuBlurGrowsWhenAMenuOpensAndFollowsTheWindow() throws Exception {
        MapleConfig c = config();
        MenuBlurMod m = new MenuBlurMod();
        long ms = 1_000_000L, start = -5_000 * ms;
        assertEquals(0, m.radius(c, 1080, start));
        assertEquals(4, m.radius(c, 1080, start + 75 * ms));
        assertEquals(8, m.radius(c, 1080, start + 150 * ms));
        assertEquals(16, m.radius(c, 2160, start + 200 * ms));
        assertEquals(0, m.radius(c, 1080, start + 500 * ms), "another menu, later");
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), "fade"), "false");
        assertEquals(8, m.radius(c, 1080, start + 2000 * ms));
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), "strength"), "0");
        assertEquals(0, m.radius(c, 1080, start + 2100 * ms));
    }

    @Test void menuBlurOnlyChangesHowStrongTheShadeIs() throws Exception {
        MapleConfig c = config();
        MenuBlurMod m = new MenuBlurMod();
        assertEquals(0x73101010, m.shade(c, 0xC0101010));
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), "darkness"), "100");
        assertEquals(0xD0101010, m.shade(c, 0xD0101010));
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), "darkness"), "0");
        assertEquals(0x00101010, m.shade(c, 0xD0101010));
    }

    @Test void chunkBordersDrawEveryLineOnce() throws Exception {
        MapleConfig c = config();
        ChunkBordersMod m = new ChunkBordersMod();
        java.util.Set<String> lines = new java.util.HashSet<>();
        int[] count = {0};
        m.draw(c, 256, (x0, y0, z0, x1, y1, z1) -> {
            count[0]++;
            lines.add(x0 + " " + z0 + " " + y0 + " " + x1 + " " + z1 + " " + y1);
            assertTrue((x0 == x1 && (x0 == 0 || x0 == 16)) || (z0 == z1 && (z0 == 0 || z0 == 16)), "on a side of the chunk");
        });
        assertEquals(32 + 129 * 4, count[0]);
        assertEquals(count[0], lines.size());
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), "grid"), "false");
        count[0] = 0;
        m.draw(c, 256, (x0, y0, z0, x1, y1, z1) -> count[0]++);
        assertEquals(4, count[0]);
    }

    @Test void theClassicLookOnlyHasWhatTheVersionNeeds() throws Exception {
        MapleConfig c = config();
        ClassicPvpMod now = new ClassicPvpMod(true), old = new ClassicPvpMod(false);
        assertFalse(now.steady(c) || now.swings(c) || now.swordBlocks(c), "off by default");
        now.setEnabled(c, true);
        assertTrue(now.steady(c) && now.swings(c) && now.swordBlocks(c));
        assertTrue(old.steady(c) && old.swings(c));
        assertFalse(old.swordBlocks(c), "no shields in 1.8.9");
        ModSettings.set(c, now.id(), ModSettings.find(now.settings(), "sword"), "false");
        assertFalse(now.swordBlocks(c));
    }

    @Test void motionBlurLastsAsLongAtAnyFrameRate() throws Exception {
        MapleConfig c = config();
        MotionBlurMod m = new MotionBlurMod();
        long start = 5_000_000_000L, second = 1_000_000_000L;
        assertEquals(0, m.keep(c, start), "nothing to keep yet");
        assertEquals(0.5, m.keep(c, start + second / 60), 0.001);
        assertEquals(0.25, m.keep(c, start + second / 60 + second / 30), 0.001);
        double kept = 1;
        for (int i = 0; i < 4; i++) kept *= m.keep(c, start + second / 60 + second / 30 + (i + 1) * second / 240);
        assertEquals(0.5, kept, 0.001, "four fast frames are one slow one");
        assertEquals(0, m.keep(c, start + 2 * second), "a loading screen ends the trail");
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), "strength"), "90");
        assertEquals(0.9, m.keep(c, start + 2 * second + second / 60), 0.001);
    }

    @Test void everySaturationStepHasItsEffect() throws Exception {
        for (int p = 0; p <= 200; p += 25)
            assertEquals(p != 100, getClass().getResource("/assets/maple_core/post_effect/saturation_" + p + ".json") != null, p + "%");
        var step = ModSettings.find(new SaturationMod().settings(), "amount");
        assertEquals(25, step.step());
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
