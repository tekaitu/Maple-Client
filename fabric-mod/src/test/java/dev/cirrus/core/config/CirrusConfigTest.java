package dev.cirrus.core.config;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CirrusConfigTest {
    @TempDir Path temp;

    @Test void persistsSettingsIndependentlyForEachInstance() throws Exception {
        Path first = temp.resolve("first");
        Path second = temp.resolve("second");
        CirrusConfig.get(first).put("enabled.local_status", "true");
        CirrusConfig.get(second).put("enabled.local_status", "false");
        assertTrue(CirrusConfig.get(first).getBoolean("enabled.local_status", false));
        assertFalse(CirrusConfig.get(second).getBoolean("enabled.local_status", true));
        assertNotEquals(first.resolve("config/maple-client/settings.properties"), second.resolve("config/maple-client/settings.properties"));
    }

    @Test void missingAndMalformedValuesFallBackSafely() throws Exception {
        Path game = temp.resolve("game");
        Path file = game.resolve("config/maple-client/settings.properties");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "schema=1\nhud.x.status=not-a-number\nenabled.status=maybe\n");
        CirrusConfig config = CirrusConfig.get(game);
        assertEquals(8, config.getInt("hud.x.status", 8));
        assertTrue(config.getBoolean("enabled.status", true));
        assertEquals("TOP_LEFT", config.getString("position.status", "TOP_LEFT"));
    }

    @Test void movesAnOldConfigFolderToTheMapleFolderWithoutLosingAnything() throws Exception {
        Path game = temp.resolve("older");
        Path old = game.resolve("config/cirrus-client");
        Files.createDirectories(old.resolve("profiles"));
        Files.writeString(old.resolve("settings.properties"), "schema=1\nenabled.fps=false\n");
        Files.writeString(old.resolve("profiles/mine.json"), "{}");
        CirrusConfig config = CirrusConfig.get(game);
        assertFalse(config.getBoolean("enabled.fps", true), "the old settings are still read");
        assertFalse(Files.exists(old), "the old folder name is gone");
        assertTrue(Files.isRegularFile(game.resolve("config/maple-client/profiles/mine.json")), "profiles came along");
        assertTrue(Files.isRegularFile(game.resolve("config/maple-client/settings.properties")));
    }

    @Test void neverOverwritesAnExistingMapleFolder() throws Exception {
        Path game = temp.resolve("both");
        Files.createDirectories(game.resolve("config/cirrus-client"));
        Files.writeString(game.resolve("config/cirrus-client/settings.properties"), "schema=1\nenabled.fps=false\n");
        Files.createDirectories(game.resolve("config/maple-client"));
        Files.writeString(game.resolve("config/maple-client/settings.properties"), "schema=1\nenabled.fps=true\n");
        assertTrue(CirrusConfig.get(game).getBoolean("enabled.fps", false), "the Maple folder wins");
        assertTrue(Files.exists(game.resolve("config/cirrus-client/settings.properties")), "the old file is left alone");
    }
}
