package dev.mapleclient.core.hud;

import dev.mapleclient.core.module.BlockInfo;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.settings.ModSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class BlockInfoModTest {
    private final BlockInfoMod mod = new BlockInfoMod();
    private TestContext ctx;

    @BeforeEach void setUp() {
        ModRegistry.reset();
        ModRegistry.bind(ctx = new TestContext());
    }
    @AfterEach void tearDown() { ModRegistry.reset(); }

    private void set(String key, String value) { ModSettings.set(ctx.config, mod.id(), ModSettings.find(mod.settings(), key), value); }

    private TestContext.Rec draw() {
        TestContext.Rec rec = new TestContext.Rec();
        mod.render(rec, 0, 0, 0, ctx);
        return rec;
    }

    @Test void namesTheBlockAndNothingElseUnlessAsked() {
        ctx.block = new BlockInfo(null, "Stone", "minecraft:stone", 1, -2, 3);
        assertEquals(Collections.singletonList("Stone"), draw().texts);
        int height = mod.height();
        set("blockid", "true");
        set("position", "true");
        assertEquals(Arrays.asList("Stone", "minecraft:stone", "1 -2 3"), draw().texts);
        assertTrue(mod.height() > height);
        assertEquals("minecraft:stone".length() * 5 + 8, mod.width());
    }

    @Test void isEmptyWithoutABlockExceptWhileArranging() {
        assertTrue(draw().texts.isEmpty());
        assertEquals(1, mod.width());
        ctx.editing = true;
        assertEquals(Collections.singletonList("Grass Block"), draw().texts);
        ctx.editing = false;
        ctx.inWorld = false;
        assertEquals(Collections.singletonList("Grass Block"), draw().texts);
    }

    @Test void thePictureMakesRoomOnlyWhenThereIsOne() {
        ctx.block = new BlockInfo(null, "Fire", "minecraft:fire", 0, 0, 0);
        int without = mod.width();
        ctx.block = new BlockInfo(new Object(), "Fire", "minecraft:fire", 0, 0, 0);
        assertEquals(without + 21, mod.width());
        set("icon", "false");
        assertEquals(without, mod.width());
    }
}
