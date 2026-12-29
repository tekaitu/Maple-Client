package dev.mapleclient.core.dashboard;

import dev.mapleclient.core.config.DataDir;
import dev.mapleclient.core.log.CoreLog;
import dev.mapleclient.core.runtime.Download;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** The last good dashboard document, kept in {@code config/maple-client/dashboard-cache.json} so it is there at the next start. */
final class DashboardRepository {
    private final Path file;
    private final Download download;
    private volatile DashboardConfig current;

    DashboardRepository(Path gameDir, Download download) {
        file = DataDir.configDir(gameDir).resolve("dashboard-cache.json");
        this.download = download;
    }

    /** Never null. */
    synchronized DashboardConfig get() {
        if (current == null) current = read();
        return current;
    }

    private DashboardConfig read() {
        try {
            if (Files.isRegularFile(file) && Files.size(file) <= DashboardParser.MAX_BYTES) return DashboardParser.parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        } catch (IOException | IllegalArgumentException unusable) {
            CoreLog.warn("The saved dashboard can't be used: " + unusable.getMessage(), null);
        }
        return DashboardConfig.EMPTY;
    }

    /** Asks {@code url} and waits for the answer, so not on the game's thread. After a failure everything stays as it was. */
    boolean refresh(String url) {
        String checked = DashboardParser.https(url);
        if (checked.isEmpty()) return false;
        try {
            byte[] document = download.get(checked, DashboardParser.MAX_BYTES);
            DashboardConfig parsed = DashboardParser.parse(new String(document, StandardCharsets.UTF_8));
            synchronized (this) { current = parsed; }
            save(document);
            return true;
        } catch (IOException | IllegalArgumentException | LinkageError failed) {
            CoreLog.warn("The dashboard could not be loaded, so the last one stays: " + failed, null);
            return false;
        }
    }

    private void save(byte[] document) throws IOException {
        Files.createDirectories(file.getParent());
        Path part = file.resolveSibling("dashboard-cache.json.tmp");
        Files.write(part, document);
        Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
