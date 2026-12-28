package dev.mapleclient.core.chat;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.settings.ModSettings;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

class ChatToolsModTest {
    private final ChatToolsMod mod = new ChatToolsMod();

    private void set(MapleConfig c, String key, String value) { ModSettings.set(c, mod.id(), ModSettings.find(mod.settings(), key), value); }

    @Test void stampsFollowTheChosenClock() throws Exception {
        MapleConfig c = MapleConfig.get(Files.createTempDirectory("maple-chat"));
        assertEquals("[09:05]", mod.stamp(c, LocalTime.of(9, 5)));
        assertEquals("[18:30]", mod.stamp(c, LocalTime.of(18, 30)));
        set(c, "time", "12-hour");
        assertEquals("[12:05 AM]", mod.stamp(c, LocalTime.of(0, 5)));
        assertEquals("[12:00 PM]", mod.stamp(c, LocalTime.of(12, 0)));
        assertEquals("[6:30 PM]", mod.stamp(c, LocalTime.of(18, 30)));
        set(c, "time", "Off");
        assertEquals("", mod.stamp(c, LocalTime.of(18, 30)));
    }

    @Test void historyIsNeverShorterThanTheGamesOwn() throws Exception {
        MapleConfig c = MapleConfig.get(Files.createTempDirectory("maple-chat"));
        assertEquals(500, mod.history(c));
        set(c, "history", "5");
        assertEquals(ChatToolsMod.VANILLA_HISTORY, mod.history(c));
    }
}
