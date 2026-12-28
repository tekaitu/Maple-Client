package dev.mapleclient.core.screenshot;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.screenshot.ScreenshotToolsMod.Action;
import dev.mapleclient.core.settings.ModSettings;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class ScreenshotToolsModTest {
    @Test void buttonsFollowTheOptions() throws Exception {
        MapleConfig c = MapleConfig.get(Files.createTempDirectory("maple-shots"));
        ScreenshotToolsMod m = new ScreenshotToolsMod(true);
        assertEquals(Arrays.asList(Action.COPY, Action.FOLDER, Action.ASK), m.buttons(c));
        assertFalse(m.copiesAtOnce(c));
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), "folder"), "false");
        ModSettings.set(c, m.id(), ModSettings.find(m.settings(), "auto"), "true");
        assertEquals(Arrays.asList(Action.COPY, Action.ASK), m.buttons(c));
        assertTrue(m.copiesAtOnce(c));
    }

    @Test void nothingOffersToCopyWhereTheGameCannot() throws Exception {
        MapleConfig c = MapleConfig.get(Files.createTempDirectory("maple-shots"));
        ScreenshotToolsMod m = new ScreenshotToolsMod(false);
        assertEquals(Arrays.asList(Action.FOLDER, Action.ASK), m.buttons(c));
        assertFalse(m.copiesAtOnce(c));
        assertEquals(2, m.settings().size());
    }

    @Test void onlyPicturesAreDeleted() throws Exception {
        Path folder = Files.createTempDirectory("maple-shots");
        File picture = Files.createFile(folder.resolve("a.png")).toFile(), other = Files.createFile(folder.resolve("options.txt")).toFile();
        assertEquals("Deleted a.png.", ScreenshotToolsMod.delete(picture));
        assertFalse(picture.exists());
        assertEquals("a.png is already gone.", ScreenshotToolsMod.delete(picture));
        assertEquals("options.txt could not be deleted.", ScreenshotToolsMod.delete(other));
        assertTrue(other.exists());
        assertTrue(folder.toFile().isDirectory() && ScreenshotToolsMod.delete(folder.toFile()).endsWith("already gone."));
    }
}
