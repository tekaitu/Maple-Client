package dev.mapleclient.core.visual;

import dev.mapleclient.core.chat.ChatToolsMod;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.player.SteadyInventoryMod;
import dev.mapleclient.core.pvp.CrosshairMod;
import dev.mapleclient.core.settings.ModSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class LessClutterTest {
    @TempDir Path dir;

    private static void set(MapleConfig c, MapleMod mod, String key, String value) { ModSettings.set(c, mod.id(), ModSettings.find(mod.settings(), key), value); }

    @Test void hidesOnlyWhatWasChosen() {
        MapleConfig c = MapleConfig.get(dir);
        LessClutterMod mod = new LessClutterMod();
        mod.setEnabled(c, false);
        assertFalse(mod.hidesStuckArrows(c));
        mod.setEnabled(c, true);
        assertTrue(mod.hidesStuckArrows(c));
        assertFalse(mod.hidesLandedArrows(c) || mod.hidesHeads(c));
        set(c, mod, "heads", "true");
        set(c, mod, "stuck", "false");
        assertTrue(mod.hidesHeads(c));
        assertFalse(mod.hidesStuckArrows(c) || mod.hidesLandedArrows(c));
    }

    @Test void theInventoryStaysInTheMiddleWhereTheEffectsFit() {
        MapleConfig c = MapleConfig.get(dir);
        SteadyInventoryMod mod = new SteadyInventoryMod();
        mod.setEnabled(c, false);
        assertEquals(292, mod.left(c, 640, 176, 292));
        mod.setEnabled(c, true);
        assertEquals(232, mod.left(c, 640, 176, 292));
        assertEquals(124, mod.left(c, 424, 176, 184));
        assertEquals(132, mod.left(c, 320, 176, 132), "the effects would be cut off");
    }

    @Test void theChatStaysOpenOnlyWithChatTools() {
        MapleConfig c = MapleConfig.get(dir);
        ChatToolsMod mod = new ChatToolsMod();
        mod.setEnabled(c, false);
        assertFalse(mod.staysOpen(c));
        mod.setEnabled(c, true);
        assertTrue(mod.staysOpen(c));
        set(c, mod, "open", "false");
        assertFalse(mod.staysOpen(c));
    }

    @Test void theCrosshairInThirdPerson() {
        MapleConfig c = MapleConfig.get(dir);
        CrosshairMod mod = new CrosshairMod();
        assertTrue(CrosshairMod.inThirdPerson(c, true));
        assertFalse(CrosshairMod.inThirdPerson(c, false));
        set(c, mod, "third", "Show");
        assertTrue(CrosshairMod.inThirdPerson(c, false));
        set(c, mod, "third", "Hide");
        assertFalse(CrosshairMod.inThirdPerson(c, true));
    }
}
