package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.settings.ModSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class BiggerItemsTest {
    @TempDir Path dir;

    private static void set(MapleConfig c, MapleMod mod, String key, String value) { ModSettings.set(c, mod.id(), ModSettings.find(mod.settings(), key), value); }

    @Test void enlargesOnlyTheChosenItems() {
        MapleConfig c = MapleConfig.get(dir);
        BiggerItemsMod mod = new BiggerItemsMod();
        mod.setEnabled(c, false);
        assertEquals(1, mod.scale(c, "golden_apple"));
        mod.setEnabled(c, true);
        for (String name : new String[] {"golden_apple", "enchanted_golden_apple", "gold_ingot", "gold_nugget", "gold_ore", "deepslate_gold_ore", "raw_gold", "skull", "player_head", "wither_skeleton_skull"})
            assertEquals(2, mod.scale(c, name), name);
        for (String name : new String[] {"golden_carrot", "golden_sword", "apple", "stone", "skull_banner_pattern", "diamond", "ender_pearl", "potion"})
            assertEquals(1, mod.scale(c, name), name);
        set(c, mod, "size", "300");
        set(c, mod, "gold", "false");
        for (String key : new String[] {"diamonds", "pearls", "potions", "gear"}) set(c, mod, key, "true");
        assertEquals(1, mod.scale(c, "gold_ingot"));
        for (String name : new String[] {"diamond", "ender_pearl", "splash_potion", "potion", "iron_sword", "netherite_boots", "bow", "golden_axe"}) assertEquals(3, mod.scale(c, name), name);
        assertEquals(1, mod.scale(c, "iron_pickaxe"));
        set(c, mod, "also", "Pickaxe, end crystal");
        assertEquals(3, mod.scale(c, "iron_pickaxe"));
        assertEquals(3, mod.scale(c, "end_crystal"));
        assertEquals(1, mod.scale(c, "stone"));
    }

    @Test void fewerFramesOnlyInTheBackground() {
        MapleConfig c = MapleConfig.get(dir);
        BackgroundFpsMod mod = new BackgroundFpsMod();
        mod.setEnabled(c, false);
        assertEquals(260, mod.limit(c, false, 260));
        mod.setEnabled(c, true);
        assertEquals(260, mod.limit(c, true, 260));
        assertEquals(15, mod.limit(c, false, 260));
        assertEquals(10, mod.limit(c, false, 10), "the game's own limit is lower");
    }

    @Test void theWorldStandsStillWhileTheHandSways() {
        MapleConfig c = MapleConfig.get(dir);
        ViewBobbingMod mod = new ViewBobbingMod();
        mod.setEnabled(c, false);
        assertTrue(mod.worldSways(c) && mod.handSways(c));
        mod.setEnabled(c, true);
        assertFalse(mod.worldSways(c));
        assertTrue(mod.handSways(c));
        set(c, mod, "hand", "false");
        assertFalse(mod.handSways(c));
    }
}
