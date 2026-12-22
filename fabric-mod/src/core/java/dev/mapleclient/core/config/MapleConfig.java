package dev.mapleclient.core.config;

import dev.mapleclient.core.log.CoreLog;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.*;
import java.util.Properties;

/** Versioned per-game-directory settings. Fabric instances have independent game directories. */
public final class MapleConfig {
    private static final int VERSION = 1;
    private static MapleConfig instance;
    private final Path file;
    private final Properties values = new Properties();

    private MapleConfig(Path gameDir) { file = DataDir.configDir(gameDir).resolve("settings.properties"); }

    public static synchronized MapleConfig get(Path gameDir) {
        if (instance == null || !instance.file.equals(DataDir.configDir(gameDir).resolve("settings.properties"))) {
            instance = new MapleConfig(gameDir); instance.load();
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
    public synchronized void put(String key, String value) { values.setProperty(key, value); save(); }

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
