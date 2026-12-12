package dev.mapleclient.core.settings;

/**
 * Preview text for a choice option, optionally highlighting the accent segment (such as a widget label).
 */
public final class SettingPreview {
    public final String text;
    public final String accent;

    public SettingPreview(String text, String accent) {
        this.text = text == null ? "" : text;
        this.accent = accent == null ? "" : accent;
    }

    public static SettingPreview of(String text) {
        return new SettingPreview(text, "");
    }
}
