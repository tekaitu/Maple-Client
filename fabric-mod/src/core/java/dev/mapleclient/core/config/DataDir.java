package dev.mapleclient.core.config;

import dev.mapleclient.core.log.CoreLog;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Resolves Maple Client's per-instance configuration directory (`config/maple-client`) and migrates any legacy
 * `config/cirrus-client` directory once without overwriting existing Maple settings.
 */
public final class DataDir {
    private DataDir() { }

    public static Path configDir(Path gameDir) {
        Path config = gameDir.resolve("config");
        Path maple = config.resolve("maple-client");
        Path legacy = config.resolve("cirrus-client");
        if (Files.isDirectory(legacy) && !Files.exists(maple)) {
            migrateLegacy(legacy, maple);
        }
        return maple;
    }

    private static void migrateLegacy(Path legacy, Path maple) {
        try {
            if (maple.getParent() != null) {
                Files.createDirectories(maple.getParent());
            }
            try {
                Files.move(legacy, maple, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                try {
                    Files.move(legacy, maple);
                } catch (IOException fallback) {
                    copyRecursively(legacy, maple);
                    deleteRecursively(legacy);
                }
            }
        } catch (IOException e) {
            CoreLog.warn("Could not migrate legacy configuration folder to Maple.", e);
        }
    }

    private static void copyRecursively(Path source, Path target) throws IOException {
        List<Path> entries;
        try (Stream<Path> walk = Files.walk(source)) {
            entries = walk.collect(Collectors.toList());
        }
        for (Path src : entries) {
            Path rel = source.relativize(src);
            Path dst = target.resolve(rel);
            if (Files.isDirectory(src)) {
                Files.createDirectories(dst);
            } else {
                if (dst.getParent() != null) {
                    Files.createDirectories(dst.getParent());
                }
                Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private static void deleteRecursively(Path dir) throws IOException {
        List<Path> entries;
        try (Stream<Path> walk = Files.walk(dir)) {
            entries = walk.sorted(Comparator.reverseOrder()).collect(Collectors.toList());
        }
        for (Path p : entries) {
            Files.deleteIfExists(p);
        }
    }
}
