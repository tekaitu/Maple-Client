package dev.cirrus.core.settings;

/** How one choice of an option will look, shown in the choice's dropdown instead of just its name. {@code accent} is the part of the text that is drawn in the accent colour ("FPS" in "FPS : 144"), or empty. */
public final class SettingPreview {
    public final String text, accent;

    public SettingPreview(String text, String accent) {
        this.text = text == null ? "" : text;
        this.accent = accent == null ? "" : accent;
    }

    public static SettingPreview of(String text) { return new SettingPreview(text, ""); }
}
