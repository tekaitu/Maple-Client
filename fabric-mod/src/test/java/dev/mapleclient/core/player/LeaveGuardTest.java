package dev.mapleclient.core.player;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.settings.ModSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class LeaveGuardTest {
    @TempDir Path dir;

    @Test void leavingAServerTakesTwoClicksInTime() {
        MapleConfig c = MapleConfig.get(dir);
        LeaveGuardMod mod = new LeaveGuardMod();
        mod.setEnabled(c, false);
        assertTrue(mod.clicked(c, false, 1000), "off");
        mod.setEnabled(c, true);
        assertFalse(mod.clicked(c, false, 1000));
        assertTrue(mod.asking(3999));
        assertFalse(mod.asking(4000));
        assertFalse(mod.clicked(c, false, 5000), "too late, so it asks again");
        assertTrue(mod.clicked(c, false, 6000));
        assertFalse(mod.asking(6000), "the next menu starts afresh");
        assertFalse(mod.clicked(c, false, 7000));
        mod.reset();
        assertFalse(mod.clicked(c, false, 7100), "the menu was closed in between");
    }

    @Test void ownWorldsAskOnlyIfTold() {
        MapleConfig c = MapleConfig.get(dir);
        LeaveGuardMod mod = new LeaveGuardMod();
        mod.setEnabled(c, true);
        assertTrue(mod.clicked(c, true, 1000));
        ModSettings.set(c, mod.id(), ModSettings.find(mod.settings(), "singleplayer"), "true");
        assertFalse(mod.clicked(c, true, 1000));
        assertTrue(mod.clicked(c, true, 1500));
    }
}
