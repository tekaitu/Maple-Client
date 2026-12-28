package dev.mapleclient.core.settings;

import dev.mapleclient.core.config.MapleConfig;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Reads and writes feature options in the Maple config as {@code mod.<modId>.<key>}, always normalized by their {@link Setting}. */
public final class ModSettings {
    private ModSettings() { }

    public static String configKey(String modId, String key) { return "mod." + modId + "." + key; }

    public static Setting find(List<Setting> all, String key) {
        for (Setting s : all) if (s.key().equals(key)) return s;
        throw new IllegalArgumentException("unknown setting: " + key);
    }

    public static String get(MapleConfig c, String modId, List<Setting> all, String key) {
        Values current = values;
        if (current == null || current.config != c || current.revision != c.revision()) values = current = new Values(c);
        Map<String, String> mod = current.byMod.get(modId);
        if (mod == null) current.byMod.put(modId, mod = new ConcurrentHashMap<String, String>());
        String value = mod.get(key);
        if (value == null) {
            Setting s = find(all, key);
            mod.put(key, value = s.normalize(c.getString(configKey(modId, key), s.defaultValue())));
        }
        return value;
    }

    /** Normalized values of one state of the settings; widgets read theirs many times per frame. */
    private static final class Values {
        final MapleConfig config;
        final int revision;
        final Map<String, Map<String, String>> byMod = new ConcurrentHashMap<String, Map<String, String>>();
        Values(MapleConfig config) { this.config = config; revision = config.revision(); }
    }
    private static volatile Values values;

    public static boolean bool(MapleConfig c, String modId, List<Setting> all, String key) { return get(c, modId, all, key).equals("true"); }

    public static int number(MapleConfig c, String modId, List<Setting> all, String key) { return Integer.parseInt(get(c, modId, all, key)); }

    /** Whether the option's dependency is met right now (an unmet option is shown disabled and treated as off). */
    public static boolean active(MapleConfig c, String modId, List<Setting> all, Setting s) {
        // An option is active when what it depends on holds and that option is itself active (Border colour needs Border, which needs Background).
        for (int depth = 0; depth < 8; depth++) {
            if (!s.active(k -> get(c, modId, all, k))) return false;
            if (s.requiresKey() == null) return true;
            Setting dep = find(all, s.requiresKey());
            if (dep == null) return true;
            s = dep;
        }
        return true;
    }

    public static void set(MapleConfig c, String modId, Setting s, String value) {
        String v = s.normalize(value);
        if (!v.equals(c.getString(configKey(modId, s.key()), s.defaultValue()))) c.put(configKey(modId, s.key()), v);
    }

    public static void reset(MapleConfig c, String modId, List<Setting> all) {
        for (Setting s : all) set(c, modId, s, s.defaultValue());
    }
}
