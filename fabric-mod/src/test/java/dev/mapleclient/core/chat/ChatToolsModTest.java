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

    @Test void hiddenWordsMatchAnywhereInAnyCase() throws Exception {
        MapleConfig c = MapleConfig.get(Files.createTempDirectory("maple-chat"));
        assertFalse(mod.hides(c, "anything"));
        set(c, "hide", " Buy Gems , ,gg,");
        assertTrue(mod.hides(c, "<Shop> BUY GEMS now"));
        assertTrue(mod.hides(c, "GG all"));
        assertFalse(mod.hides(c, "buy more gems"));
        assertFalse(mod.hides(c, ""), "nothing between two commas hides nothing");
        set(c, "hide", "");
        assertFalse(mod.hides(c, "gg"));
    }

    @Test void repeatsStackWhileTheLastOneIsNewest() throws Exception {
        MapleConfig c = MapleConfig.get(Files.createTempDirectory("maple-chat"));
        assertEquals(1, mod.times(c, "hi", true));
        assertEquals(2, mod.times(c, "hi", true));
        assertEquals(3, mod.times(c, "hi", true));
        assertEquals(1, mod.times(c, "hi", false), "something else came in between");
        assertEquals(1, mod.times(c, "ho", true));
        assertEquals(1, mod.times(c, " ", true));
        assertEquals(1, mod.times(c, " ", true), "empty lines are spacing");
        set(c, "stack", "false");
        mod.times(c, "hi", true);
        assertEquals(1, mod.times(c, "hi", true));
        assertEquals("", ChatToolsMod.count(1));
        assertEquals(" (x12)", ChatToolsMod.count(12));
    }

    @Test void textOptionsKeepWhatIsTyped() {
        dev.mapleclient.core.settings.Setting hide = ModSettings.find(mod.settings(), "hide");
        assertEquals("one, ", hide.normalize("one, "));
        assertEquals("a b", hide.normalize("a\tb"));
        assertEquals(200, hide.normalize(new String(new char[300]).replace('\0', 'x')).length());
        assertEquals("word, another phrase", hide.display(" "));
    }

    @Test void historyIsNeverShorterThanTheGamesOwn() throws Exception {
        MapleConfig c = MapleConfig.get(Files.createTempDirectory("maple-chat"));
        assertEquals(500, mod.history(c));
        set(c, "history", "5");
        assertEquals(ChatToolsMod.VANILLA_HISTORY, mod.history(c));
    }

    @Test void theChatMovesUpWhenAMessageArrives() throws Exception {
        MapleConfig c = MapleConfig.get(Files.createTempDirectory("maple-chat"));
        ChatToolsMod mod = new ChatToolsMod();
        mod.setEnabled(c, true);
        mod.arrived(1, 0);
        assertEquals(0, mod.slide(c, 0), "off by default");
        ModSettings.set(c, mod.id(), ModSettings.find(mod.settings(), "slide"), "true");
        mod.arrived(2, 1_000_000_000L);
        assertEquals(18, mod.slide(c, 1_000_000_000L));
        float later = mod.slide(c, 1_060_000_000L);
        assertTrue(later > 0 && later < 18);
        mod.arrived(1, 1_060_000_000L);
        assertEquals(later + 9, mod.slide(c, 1_060_000_000L), 0.01f);
        mod.arrived(50, 1_060_000_000L);
        assertEquals(36, mod.slide(c, 1_060_000_000L), "a flood of messages doesn't push the chat off the screen");
        assertEquals(0, mod.slide(c, 2_000_000_000L));
    }
}
