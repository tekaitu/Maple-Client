package dev.mapleclient.core.config;

import dev.mapleclient.core.log.CoreLog;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.*;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Versioned per-game-directory settings. Fabric instances have independent game directories.
 *
 * <p>Changes apply at once and reach the disk shortly after, from a background thread: dragging a widget changes several settings on
 * every mouse move, and writing the file each time would stall the frame. {@link #flush()} writes immediately; it also runs when
 * another game directory is opened and when the game exits.
 */
public final class MapleConfig {
    private static final int VERSION = 1;
    private static volatile MapleConfig instance;
    private final Path gameDir, file;
    private final Properties values = new Properties();

    private static final long SAVE_DELAY_MS = 250;
    private static final ScheduledExecutorService WRITER = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "Maple settings writer");
        thread.setDaemon(true);
        return thread;
    });
    static {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            MapleConfig last;
            synchronized (MapleConfig.class) { last = instance; }
            if (last != null) last.flush();
        }, "Maple settings flush"));
    }
    private static final Map<String, Map<String, String>> KEYS = new ConcurrentHashMap<String, Map<String, String>>();
    private volatile int revision;
    /** True while a change has not reached the disk. */
    private boolean dirty;
    /** True while a write is scheduled, so a burst of changes becomes one write. */
    private boolean scheduled;

    private MapleConfig(Path gameDir) {
        this.gameDir = gameDir;
        file = DataDir.configDir(gameDir).resolve("settings.properties");
    }

    /** The folder for everything Maple keeps in this game directory. */
    public Path folder() { return file.getParent(); }

    /** Asked for many times per frame, nearly always for the same folder. */
    public static MapleConfig get(Path gameDir) {
        MapleConfig last = instance;
        return last != null && last.gameDir.equals(gameDir) ? last : open(gameDir);
    }

    private static synchronized MapleConfig open(Path gameDir) {
        if (instance == null || !instance.file.equals(DataDir.configDir(gameDir).resolve("settings.properties"))) {
            if (instance != null) instance.flush();
            MapleConfig next = new MapleConfig(gameDir);
            next.load();
            instance = next;
        }
        return instance;
    }

    public boolean getBoolean(String key, boolean fallback) {
        String value = values.getProperty(key);
        if (value == null) return fallback;
        if (value.equalsIgnoreCase("true")) return true;
        if (value.equalsIgnoreCase("false")) return false;
        return fallback;
    }
    public int getInt(String key, int fallback) {
        try { return Integer.parseInt(values.getProperty(key, Integer.toString(fallback))); }
        catch (NumberFormatException ignored) { return fallback; }
    }
    public String getString(String key, String fallback) { return values.getProperty(key, fallback); }
    public synchronized void put(String key, String value) {
        if (value.equals(values.setProperty(key, value))) return;
        revision++;
        save();
    }

    /** Changes whenever a setting does, so whoever derives something from the settings can keep it until then. */
    public int revision() { return revision; }

    /**
     * The key {@code prefix + id}, built once. Widgets ask for the same few keys on every frame.
     */
    public static String key(String prefix, String id) {
        Map<String, String> keys = KEYS.get(prefix);
        if (keys == null) KEYS.put(prefix, keys = new ConcurrentHashMap<String, String>());
        String key = keys.get(id);
        if (key == null) keys.put(id, key = prefix + id);
        return key;
    }

    /** Writes any pending change now. */
    public synchronized void flush() { if (dirty) write(); }

    /** A copy of every setting whose key passes the filter. */
    public synchronized java.util.Map<String, String> snapshot(java.util.function.Predicate<String> keys) {
        java.util.Map<String, String> out = new java.util.TreeMap<>();
        for (String k : values.stringPropertyNames()) if (keys.test(k)) out.put(k, values.getProperty(k));
        return out;
    }

    /** Replaces every setting matching the filter with the given values, saving once. Used to switch profiles. */
    public synchronized void replace(java.util.function.Predicate<String> keys, java.util.Map<String, String> newValues) {
        for (String k : new java.util.ArrayList<>(values.stringPropertyNames())) if (keys.test(k)) values.remove(k);
        for (java.util.Map.Entry<String, String> e : newValues.entrySet()) if (keys.test(e.getKey())) values.setProperty(e.getKey(), e.getValue());
        revision++;
        save();
    }
    private void load() {
        if (!Files.isRegularFile(file)) {
            Path legacy = file.getParent().getParent().resolve("cirrus-client.properties");
            if (Files.isRegularFile(legacy)) {
                try (InputStream in = Files.newInputStream(legacy)) {
                    Properties old = new Properties(); old.load(in);
                    values.setProperty("enabled.local_status", old.getProperty("enabled", "false"));
                    values.setProperty("hud.anchor.local_status", Boolean.parseBoolean(old.getProperty("rightAligned", "false")) ? "TOP_RIGHT" : "TOP_LEFT");
                    save();
                } catch (IOException e) { CoreLog.warn("Could not import existing Maple settings.", e); }
            }
            return;
        }
        try (InputStream in = Files.newInputStream(file)) {
            values.load(in);
            int version = Integer.parseInt(values.getProperty("schema", "0"));
            if (version > VERSION) { CoreLog.warn("Maple settings were created by a newer version; using safe defaults.", null); values.clear(); }
        } catch (IOException | NumberFormatException e) { CoreLog.warn("Could not load Maple settings; using defaults.", e); values.clear(); }
    }
    private synchronized void save() {
        dirty = true;
        if (scheduled) return;
        scheduled = true;
        WRITER.schedule(() -> {
            synchronized (this) { scheduled = false; }
            flush();
        }, SAVE_DELAY_MS, TimeUnit.MILLISECONDS);
    }

    private void write() {
        dirty = false;
        values.setProperty("schema", Integer.toString(VERSION));
        Path temp = file.resolveSibling("settings.properties.tmp");
        try {
            Files.createDirectories(file.getParent());
            try (OutputStream out = Files.newOutputStream(temp)) { values.store(out, "Maple Client settings"); }
            try { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException | AccessDeniedException e) {
                // Some Windows providers reject atomic replacement while the destination is briefly held by a scanner.
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) { CoreLog.warn("Could not save Maple settings.", e); }
    }
}
