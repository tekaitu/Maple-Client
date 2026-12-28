package dev.mapleclient.core.settings;

import dev.mapleclient.core.config.MapleConfig;

import java.util.Arrays;
import java.util.List;

/** The options of one feature and their current values, flattened the way Maple-UI reads them. */
public final class SettingRows {
    /** Strings per option and numbers per option; must match {@code HudSetting::parse} in Maple-UI. */
    public static final int STRINGS = 12, NUMBERS = 3, THEME_COLOURS = 4;
    private static final String CHOICE_SEPARATOR = "\u001f";

    public final String[] strings;
    public final int[] numbers;

    public SettingRows(MapleConfig config, String id, List<Setting> settings) {
        strings = new String[settings.size() * STRINGS];
        numbers = new int[settings.size() * NUMBERS];
        for (int i = 0; i < settings.size(); i++) {
            Setting s = settings.get(i);
            int at = i * STRINGS;
            strings[at] = s.key();
            strings[at + 1] = s.label();
            strings[at + 2] = s.kind().name();
            strings[at + 3] = ModSettings.get(config, id, settings, s.key());
            strings[at + 4] = s.defaultValue();
            strings[at + 5] = s.hint();
            strings[at + 6] = s.unit();
            strings[at + 7] = s.requiresKey() == null ? "" : s.requiresKey();
            strings[at + 8] = s.requiresValue() == null ? "" : s.requiresValue();
            strings[at + 9] = String.join(CHOICE_SEPARATOR, s.choices());
            strings[at + 10] = Boolean.toString(ModSettings.active(config, id, settings, s));
            strings[at + 11] = s.group();
            numbers[i * NUMBERS] = s.min();
            numbers[i * NUMBERS + 1] = s.max();
            numbers[i * NUMBERS + 2] = s.step();
        }
    }

    /**
     * Shows a choice as pictures of themes, with {@code names} as the choices and {@code value} chosen. {@code colours} has
     * {@link #THEME_COLOURS} per name: background, surface, text and accent. They travel where other options have their unit.
     */
    public void showAsThemes(int setting, List<String> names, String value, int[] colours) {
        StringBuilder all = new StringBuilder(colours.length * 9);
        for (int i = 0; i < colours.length; i++) {
            if (i > 0 && i % THEME_COLOURS == 0) all.append(CHOICE_SEPARATOR);
            all.append(String.format("%08X", 0xFF000000 | colours[i]));
        }
        strings[setting * STRINGS + 2] = "THEME";
        strings[setting * STRINGS + 3] = value;
        strings[setting * STRINGS + 9] = String.join(CHOICE_SEPARATOR, names);
        strings[setting * STRINGS + 6] = all.toString();
    }

    public boolean sameAs(SettingRows other) {
        return other != null && Arrays.equals(strings, other.strings) && Arrays.equals(numbers, other.numbers);
    }
}
