package dev.mapleclient.core.chat;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.settings.ModSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.*;

class AutoTextModTest {
    private static final long SECOND = 1_000_000_000L;
    private final AutoTextMod mod = new AutoTextMod();
    private MapleConfig c;

    @BeforeEach void setUp() throws Exception {
        c = MapleConfig.get(Files.createTempDirectory("maple-text"));
        mod.setEnabled(c, true);
    }

    private void save(int number, String text) { ModSettings.set(c, mod.id(), ModSettings.find(mod.settings(), "text" + number), text); }

    @Test void aKeySendsItsOwnMessage() {
        save(1, "gg");
        save(5, " /spawn ");
        assertEquals("gg", mod.pressed(c, 0, 0));
        assertEquals("/spawn", mod.pressed(c, 4, SECOND));
        assertNull(mod.pressed(c, 1, 5 * SECOND), "nothing saved");
        mod.setEnabled(c, false);
        assertNull(mod.pressed(c, 0, 9 * SECOND));
    }

    @Test void messagesInQuickSuccessionAreHeldBack() {
        save(1, "gg");
        save(2, "wp");
        assertEquals("gg", mod.pressed(c, 0, -SECOND * 7));
        assertNull(mod.pressed(c, 0, -SECOND * 7 + 10));
        assertNull(mod.pressed(c, 1, -SECOND * 6 - 1), "another key does not get around it");
        assertEquals("wp", mod.pressed(c, 1, -SECOND * 6));
    }

    @Test void nothingAServerRefusesIsSent() {
        save(1, "\u00A7ahello\tthere\u007F");
        assertEquals("ahello there", mod.pressed(c, 0, 0));
        save(1, "\u00A7");
        assertNull(mod.pressed(c, 0, 2 * SECOND));
        save(1, "/");
        assertNull(mod.pressed(c, 0, 4 * SECOND));
    }
}
