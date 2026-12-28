package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * One line of information: a value written in the player's chosen format, with the shared text and appearance options. A subclass
 * supplies the value and an example for menus. These widgets start in the widget list instead of on the HUD.
 */
public abstract class TextHudMod extends HudMod {
    private final String id, name, description, label, unit, sample;
    private final int icon, defaultY;
    private final List<Setting> own;

    /**
     * @param label  names the value in formats that show a name ("Combo")
     * @param unit   follows the number ("blocks"), or empty
     * @param sample shown in menus, and the narrowest the widget gets, so it does not jitter as digits change
     */
    protected TextHudMod(String id, String name, String description, int icon, String label, String unit, String sample, String format, int defaultY, Setting... extra) {
        this.id = id; this.name = name; this.description = description; this.icon = icon;
        this.label = label; this.unit = unit; this.sample = sample; this.defaultY = defaultY;
        List<Setting> list = new ArrayList<Setting>(Arrays.asList(extra));
        list.add(FormatTemplate.setting(format));
        list.add(Setting.color("labelcolor", "Label colour", "Colour of the name in front of the value. Used by the \"Maple\" format.",
            dev.mapleclient.core.settings.ColorValue.hex(dev.mapleclient.core.theme.Brand.MAIN)).requires("format", FormatTemplate.MAPLE).group("Text"));
        list.add(HudColors.setting());
        own = Collections.unmodifiableList(list);
    }

    /** The live value, or null while there is nothing to show. Called every frame while in a world, so it should not allocate needlessly. */
    protected abstract String value(ModContext m, long now);

    /** The example shown in menus; defaults to the sample given to the constructor. */
    protected String sample(ModContext m) { return sample; }

    @Override public final String id() { return id; }
    @Override public final String name() { return name; }
    @Override public final String description() { return description; }
    @Override public final ModCategory category() { return ModCategory.HUD; }
    @Override public final int icon() { return icon; }
    @Override public final boolean defaultEnabled() { return false; }
    @Override public final boolean startsRemoved() { return true; }
    @Override public final int defaultX() { return 8; }
    @Override public final int defaultY(int screenHeight) { return Math.min(defaultY, Math.max(8, screenHeight - 24)); }
    @Override protected final String formatUnit() { return unit; }
    @Override protected final String formatSample() { return sample; }
    @Override protected final List<Setting> featureSettings() { return own; }
    @Override protected final List<Setting> appearance() { return SIMPLE; }
    @Override public final dev.mapleclient.core.settings.SettingPreview preview(Setting setting, String choice) {
        return "format".equals(setting.key()) ? FormatTemplate.preview(choice, label, unit, sample) : null;
    }

    private String shown(ModContext m) {
        String live = m.inWorld() ? value(m, System.currentTimeMillis()) : null;
        // While arranging the HUD a widget with nothing to show still has to be found and placed.
        return live != null || (m.inWorld() && !m.editing()) ? live : sample(m);
    }

    private int widthOf(ModContext m, String value) {
        String text = FormatTemplate.apply(FormatTemplate.template(opt(m.config(), "format"), label, unit), value);
        return m.text().width(text, TextStyle.HUD) + 10;
    }

    @Override protected final int baseWidth(ModContext m) {
        String value = shown(m);
        return Math.max(widthOf(m, sample(m)), value == null ? 0 : widthOf(m, value));
    }
    @Override protected final int baseHeight(ModContext m) { return 16; }

    @Override protected final void draw(Canvas canvas, int x, int y, float tick, ModContext m) {
        String value = shown(m);
        if (value == null) return;
        MapleConfig c = m.config();
        surface(canvas, x, y, baseWidth(m), 16, 6, c, MapleTheme.current(c));
        drawInfo(canvas, x + 5, y + 3, c, m, label, unit, value, textColor(c));
    }
}
