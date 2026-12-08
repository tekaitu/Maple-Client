package dev.cirrus.core.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Where Maple keeps its files inside a game directory: {@code config/maple-client}. Earlier builds used another folder name, so the first
 * time the new folder is needed and only the old one exists, the old folder is moved over whole (settings, profiles, the dashboard
 * cache). Nothing is ever deleted or overwritten: if the move fails the old folder is simply kept in use.
 */
public final class DataDir {
    private DataDir() { }

    public static final String NAME = "maple-client";
    static final String OLD_NAME = "cirrus-client";

    private static Path lastGame, lastDir;

    /** The folder for this game directory, migrating an old one first. Cheap after the first call for a game directory. */
    public static synchronized Path configDir(Path gameDir) {
        if (gameDir.equals(lastGame) && lastDir != null) return lastDir;
        Path config = gameDir.resolve("config");
        Path now = config.resolve(NAME), old = config.resolve(OLD_NAME);
        Path use = now;
        if (!Files.exists(now) && Files.isDirectory(old)) {
            try { Files.move(old, now); } catch (IOException | RuntimeException e) { use = old; }
        }
        lastGame = gameDir; lastDir = use;
        return use;
    }

    /** Forgets the remembered folder; for tests that use several game directories. */
    static synchronized void forget() { lastGame = null; lastDir = null; }
}
