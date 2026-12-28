package dev.mapleclient.core.ui;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.text.TextMetrics;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.Appearance;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class WelcomePageTest {
    private static final TextMetrics FIXED = new TextMetrics() {
        @Override public int width(String text, TextStyle style) { return text.length() * 5; }
        @Override public int lineHeight(TextStyle style) { return 9; }
    };

    @Test void everythingFitsAtEverySize() {
        for (int[] size : new int[][] {{285, 160}, {320, 180}, {320, 240}, {213, 160}, {427, 240}, {640, 360}, {1920, 1080}}) {
            String at = size[0] + "x" + size[1];
            var page = new WelcomePage(size[0], size[1], "Press Right Shift while you play to arrange what is on your screen and to open the mods.", FIXED);
            Rect panel = page.panel;
            assertTrue(panel.x() >= 0 && panel.y() >= 0 && panel.right() <= size[0] && panel.bottom() <= size[1], at);
            for (int i = 0; i < WelcomePage.PARTS; i++) {
                Rect part = page.part(i);
                assertTrue(part.x() >= panel.x() && part.right() <= panel.right() && part.y() > page.leaf.bottom() && part.bottom() <= panel.bottom(), at);
                assertTrue(part.w() >= 60, at);
                for (int j = i + 1; j < WelcomePage.PARTS; j++) assertFalse(part.intersects(page.part(j)), at);
            }
        }
    }

    @Test void aLookIsAppliedAtOnceAndLeavingCountsOnce(@TempDir Path folder) {
        MapleConfig config = MapleConfig.get(folder);
        assertTrue(WelcomePage.wanted(config));
        assertTrue(WelcomePage.choose(config, WelcomePage.DARK));
        assertEquals("Dark", Appearance.distinctTheme(config));
        assertTrue(WelcomePage.choose(config, WelcomePage.LIGHT));
        assertEquals("Light", Appearance.distinctTheme(config));
        assertFalse(WelcomePage.choose(config, WelcomePage.MODS));
        assertFalse(WelcomePage.choose(config, WelcomePage.START));
        assertTrue(WelcomePage.wanted(config), "choosing a look does not leave the page");
        WelcomePage.done(config);
        assertFalse(WelcomePage.wanted(config));
    }
}
