package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Gives every widget the look of one: background, border, corners, text colours and shadow. Size, format and place stay as they are,
 * and a widget keeps what the other has no matching option for.
 */
public final class HudLook {
    /** On a widget each of these always means the same, whatever its label says. */
    private static final List<String> KEYS = Arrays.asList(
        "background", "bgcolor", "opacity", "radius", "border", "bordercolor", "color", "labelcolor", "shadow");

    private final Set<String> changed;
    private final Map<String, String> before;

    private HudLook(MapleConfig config, Set<String> keys) {
        changed = keys;
        before = config.snapshot(changed::contains);
    }

    /** Copies the look and returns what it replaced, or null when no other widget has any of these options. */
    public static HudLook apply(HudElement from, List<HudElement> all, MapleConfig config) {
        if (!(from instanceof MapleMod)) return null;
        List<Setting> source = ((MapleMod) from).settings();
        Set<String> keys = new HashSet<String>();
        for (HudElement e : all) for (Setting s : matching(e, from, source)) keys.add(ModSettings.configKey(e.id(), s.key()));
        if (keys.isEmpty()) return null;
        HudLook replaced = new HudLook(config, keys);
        for (HudElement e : all) {
            for (Setting s : matching(e, from, source)) ModSettings.set(config, e.id(), s, ModSettings.get(config, from.id(), source, s.key()));
        }
        return replaced;
    }

    public void restore(MapleConfig config) { config.replace(changed::contains, before); }

    private static List<Setting> matching(HudElement e, HudElement from, List<Setting> source) {
        List<Setting> out = new ArrayList<Setting>();
        if (e == from || !(e instanceof MapleMod)) return out;
        for (Setting s : ((MapleMod) e).settings()) {
            if (!KEYS.contains(s.key())) continue;
            for (Setting other : source) {
                if (other.key().equals(s.key()) && other.kind() == s.kind()) out.add(s);
            }
        }
        return out;
    }
}
