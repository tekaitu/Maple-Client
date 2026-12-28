package dev.mapleclient.core.settings;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * One user-facing option of a feature: a toggle, a choice from a fixed list, a bounded number or a free colour. Values are stored as strings
 * (see {@link ModSettings}); every read goes through {@link #normalize}, so a hand-edited or outdated config can never produce a
 * value the feature does not understand. An option can depend on another one ({@link #requires}); while that is not met the UI
 * shows it disabled and the feature behaves as if it were off.
 */
public final class Setting {
    public enum Kind { TOGGLE, CHOICE, SLIDER, COLOR, TEXT }

    private final String key, label, hint, group, def;
    private final Kind kind;
    private final List<String> choices;
    private final java.util.Map<String, String> aliases;
    private final int min, max, step;
    private final String unit;
    private final String requiresKey, requiresValue;

    private Setting(String key, String label, String hint, String group, Kind kind, String def, List<String> choices, java.util.Map<String, String> aliases, int min, int max, int step, String unit, String requiresKey, String requiresValue) {
        this.key = key; this.label = label; this.hint = hint; this.group = group; this.kind = kind; this.def = def;
        this.choices = choices; this.aliases = aliases; this.min = min; this.max = max; this.step = step; this.unit = unit;
        this.requiresKey = requiresKey; this.requiresValue = requiresValue;
    }

    public static Setting toggle(String key, String label, String hint, boolean def) {
        return new Setting(key, label, hint, "Options", Kind.TOGGLE, Boolean.toString(def), Collections.unmodifiableList(Arrays.asList("false", "true")), Collections.<String, String>emptyMap(), 0, 1, 1, "", null, null);
    }

    public static Setting choice(String key, String label, String hint, String def, String... choices) {
        List<String> list = Collections.unmodifiableList(Arrays.asList(choices.clone()));
        if (!list.contains(def)) throw new IllegalArgumentException("default '" + def + "' is not one of " + list);
        return new Setting(key, label, hint, "Options", Kind.CHOICE, def, list, Collections.<String, String>emptyMap(), 0, list.size() - 1, 1, "", null, null);
    }

    /** A free colour, stored as {@code #RRGGBB}. {@code def} must be such a value. */
    public static Setting color(String key, String label, String hint, String def) {
        if (ColorValue.parse(def) < 0 || def.charAt(0) != '#') throw new IllegalArgumentException("default '" + def + "' is not a #RRGGBB colour");
        return new Setting(key, label, hint, "Options", Kind.COLOR, def.toUpperCase(java.util.Locale.ROOT), Collections.<String>emptyList(), Collections.<String, String>emptyMap(), 0, 0, 1, "", null, null);
    }

    public static Setting slider(String key, String label, String hint, int def, int min, int max, int step, String unit) {
        if (min >= max || step <= 0 || def < min || def > max) throw new IllegalArgumentException("bad slider range for " + key);
        return new Setting(key, label, hint, "Options", Kind.SLIDER, Integer.toString(def), Collections.<String>emptyList(), Collections.<String, String>emptyMap(), min, max, step, unit, null, null);
    }

    /** Free text of at most {@code maxLength} characters, empty by default. {@code placeholder} is shown while it is empty. */
    public static Setting text(String key, String label, String hint, int maxLength, String placeholder) {
        if (maxLength <= 0) throw new IllegalArgumentException("bad length for " + key);
        return new Setting(key, label, hint, "Options", Kind.TEXT, "", Collections.<String>emptyList(), Collections.<String, String>emptyMap(), 0, maxLength, 1, placeholder, null, null);
    }

    public Setting group(String name) { return new Setting(key, label, hint, name, kind, def, choices, aliases, min, max, step, unit, requiresKey, requiresValue); }

    /** Registers legacy choice names (old -> current) so renamed presets keep loading cleanly. Pure Java 8 compatible. */
    public Setting withAliases(String... oldToNewPairs) {
        if (oldToNewPairs == null || oldToNewPairs.length == 0) return this;
        java.util.Map<String, String> map = new java.util.HashMap<String, String>(aliases);
        for (int i = 0; i + 1 < oldToNewPairs.length; i += 2) {
            if (oldToNewPairs[i] != null && oldToNewPairs[i + 1] != null && choices.contains(oldToNewPairs[i + 1])) {
                map.put(oldToNewPairs[i].toLowerCase(java.util.Locale.ROOT), oldToNewPairs[i + 1]);
            }
        }
        return new Setting(key, label, hint, group, kind, def, choices, Collections.unmodifiableMap(map), min, max, step, unit, requiresKey, requiresValue);
    }

    /** Enabled only while the option {@code otherKey} (same feature) has {@code value}; a value starting with "!" means "has any other value". */
    public Setting requires(String otherKey, String value) { return new Setting(key, label, hint, group, kind, def, choices, aliases, min, max, step, unit, otherKey, value); }

    public String key() { return key; }
    /** The unit shown after a slider value ("%", "px", ""), or what an empty text shows; never null. */
    public String unit() { return unit == null ? "" : unit; }
    public String label() { return label; }
    public String hint() { return hint; }
    public String group() { return group; }
    public Kind kind() { return kind; }
    public String defaultValue() { return def; }
    public List<String> choices() { return choices; }
    public int min() { return min; }
    public int max() { return max; }
    public int step() { return step; }
    public String requiresKey() { return requiresKey; }
    public String requiresValue() { return requiresValue; }

    /** A valid value for this option: the given one when it is valid (sliders are clamped and snapped), otherwise the default. */
    public String normalize(String raw) {
        if (raw == null) return def;
        switch (kind) {
            case TOGGLE: return raw.equalsIgnoreCase("true") ? "true" : raw.equalsIgnoreCase("false") ? "false" : def;
            case CHOICE: {
                if (choices.contains(raw)) return raw;
                String aliased = aliases.get(raw.trim().toLowerCase(java.util.Locale.ROOT));
                if (aliased != null && choices.contains(aliased)) return aliased;
                return def;
            }
            case COLOR: { int rgb = ColorValue.parse(raw, key.equals("bgcolor")); return rgb < 0 ? def : ColorValue.hex(rgb); }
            case TEXT: {
                // Spaces at the ends stay, or they would vanish while someone is still typing.
                String line = raw.replaceAll("\\p{Cntrl}", " ");
                return line.length() <= max ? line : line.substring(0, Character.isHighSurrogate(line.charAt(max - 1)) ? max - 1 : max);
            }
            default:
                try {
                    int v = Integer.parseInt(raw.trim());
                    v = Math.max(min, Math.min(max, v));
                    v = min + Math.round((float) (v - min) / step) * step;
                    return Integer.toString(Math.min(max, v));
                } catch (NumberFormatException e) { return def; }
        }
    }

    /** True when the dependency (if any) holds; {@code read} returns the normalized current value of another option by key. */
    public boolean active(UnaryOperator<String> read) {
        if (requiresKey == null) return true;
        String now = read.apply(requiresKey);
        return requiresValue.startsWith("!") ? !requiresValue.substring(1).equals(now) : requiresValue.equals(now);
    }

    /** The value after one step in {@code direction} (+1 / -1). Toggles flip, choices wrap around, sliders stop at their ends. */
    public String step(String current, int direction) {
        String cur = normalize(current);
        switch (kind) {
            case TOGGLE: return cur.equals("true") ? "false" : "true";
            case CHOICE: return choices.get(Math.floorMod(choices.indexOf(cur) + direction, choices.size()));
            case COLOR: case TEXT: return cur;
            default: return normalize(Integer.toString(Integer.parseInt(cur) + direction * step));
        }
    }

    /** Slider value for a position 0..1 along its track. */
    public String fromFraction(double fraction) {
        double f = Math.max(0, Math.min(1, fraction));
        return normalize(Integer.toString((int) Math.round(min + f * (max - min))));
    }

    public double fraction(String value) {
        return kind != Kind.SLIDER ? 0 : (Integer.parseInt(normalize(value)) - min) / (double) (max - min);
    }

    /** Text shown for a value ("80%", "Both", "On"). */
    public String display(String value) {
        String v = normalize(value);
        switch (kind) {
            case TOGGLE: return v.equals("true") ? "On" : "Off";
            case CHOICE: case COLOR: return v;
            case TEXT: return v.trim().isEmpty() ? unit() : v;
            default: return v + unit;
        }
    }
}
