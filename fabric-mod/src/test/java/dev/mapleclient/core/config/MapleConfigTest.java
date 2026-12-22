package dev.mapleclient.core.config;

import static org.junit.jupiter.api.Assertions.*;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MapleConfigTest {
    @TempDir Path temp;

    @Test void persistsSettingsIndependentlyForEachInstance() throws Exception {
        Path first = temp.resolve("first");
        Path second = temp.resolve("second");
        MapleConfig.get(first).put("enabled.local_status", "true");
        MapleConfig.get(second).put("enabled.local_status", "false");
        assertTrue(MapleConfig.get(first).getBoolean("enabled.local_status", false));
        assertFalse(MapleConfig.get(second).getBoolean("enabled.local_status", true));
        assertNotEquals(first.resolve("config/maple-client/settings.properties"), second.resolve("config/maple-client/settings.properties"));
    }

    @Test void missingAndMalformedValuesFallBackSafely() throws Exception {
        Path game = temp.resolve("game");
        Path file = game.resolve("config/maple-client/settings.properties");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "schema=1\nhud.x.status=not-a-number\nenabled.status=maybe\n");
        MapleConfig config = MapleConfig.get(game);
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
        MapleConfig config = MapleConfig.get(game);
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
        assertTrue(MapleConfig.get(game).getBoolean("enabled.fps", false), "the Maple folder wins");
        assertTrue(Files.exists(game.resolve("config/cirrus-client/settings.properties")), "the old file is left alone");
    }

    @Test void concurrentSettingsWritesKeepTheAtomicConfigFileValid() throws Exception {
        Path game = temp.resolve("concurrent");
        MapleConfig config = MapleConfig.get(game);
        int workers = 8;
        int writesPerWorker = 4;
        CountDownLatch ready = new CountDownLatch(workers);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(workers);
        List<Future<?>> writes = new ArrayList<>();
        try {
            for (int worker = 0; worker < workers; worker++) {
                int id = worker;
                writes.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    for (int index = 0; index < writesPerWorker; index++) {
                        config.put("test." + id + "." + index, "value-" + id + "-" + index);
                    }
                    return null;
                }));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS), "all concurrent writers started");
            start.countDown();
            for (Future<?> write : writes) write.get(10, TimeUnit.SECONDS);
        } finally {
            start.countDown();
            executor.shutdownNow();
        }

        Path file = game.resolve("config/maple-client/settings.properties");
        Properties persisted = new Properties();
        try (InputStream in = Files.newInputStream(file)) { persisted.load(in); }
        for (int worker = 0; worker < workers; worker++) {
            for (int index = 0; index < writesPerWorker; index++) {
                String key = "test." + worker + "." + index;
                assertEquals("value-" + worker + "-" + index, persisted.getProperty(key), key);
            }
        }
    }
}
