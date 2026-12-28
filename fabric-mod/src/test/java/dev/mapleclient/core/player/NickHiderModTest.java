package dev.mapleclient.core.player;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.settings.ModSettings;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.*;

class NickHiderModTest {
    private static String hide(String text) { return NickHiderMod.replace(text, "Alex", "You"); }

    @Test void onlyTheWholeNameIsReplaced() {
        assertEquals("<You> hi", hide("<Alex> hi"));
        assertEquals("You, you and You", hide("Alex, you and alex"));
        assertEquals("Alexander Alex_ xAlex 1Alex", hide("Alexander Alex_ xAlex 1Alex"));
        assertEquals("YouYou".length(), hide("Alex Alex").length() - 1);
        assertEquals("Ale", hide("Ale"));
    }

    @Test void formattingCodesAreNotPartOfTheName() {
        assertEquals("\u00A7aYou\u00A7r", hide("\u00A7aAlex\u00A7r"));
        assertEquals("[VIP]You", hide("[VIP]Alex"));
    }

    @Test void unchangedTextStaysTheSameObject() {
        String text = new String("nobody here");
        assertSame(text, hide(text));
        assertNull(hide(null));
        String named = new String("Alex");
        assertSame(named, NickHiderMod.replace(named, "Alex", "Alex"));
    }

    @Test void theShownNameFollowsTheOptions() throws Exception {
        MapleConfig c = MapleConfig.get(Files.createTempDirectory("maple-nick"));
        NickHiderMod mod = new NickHiderMod();
        assertEquals("Alex", mod.shown(c, "Alex"), "off");
        mod.setEnabled(c, true);
        assertEquals("You", mod.shown(c, "Alex"));
        ModSettings.set(c, mod.id(), ModSettings.find(mod.settings(), "name"), " Maple fan ");
        assertEquals("Maple fan", mod.shown(c, "Alex"));
        assertEquals("Maple fan", mod.shownInChat(c, "Alex"));
        ModSettings.set(c, mod.id(), ModSettings.find(mod.settings(), "chat"), "false");
        assertEquals("Alex", mod.shownInChat(c, "Alex"));
    }
}
