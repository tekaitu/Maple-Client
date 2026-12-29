package dev.mapleclient.core.hud;

import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Base for modules that are both a library entry (toggle, favourite) and a movable HUD element. One switch controls both.
 * Every HUD feature gets the same appearance options (scale, background, opacity, border, text shadow) plus whatever it adds in
 * {@link #featureSettings()}. Subclasses draw at scale 1 in {@link #draw}; scaling and the settings list are handled here.
 */
public abstract class HudMod implements MapleMod, HudElement {
    public static final List<Setting> APPEARANCE = Collections.unmodifiableList(Arrays.asList(
        Setting.slider("scale", "Scale", "Size of this element on screen.", 100, 50, 200, 10, "%").group("Appearance"),
        Setting.toggle("background", "Background", "Draw a panel behind the element. Off shows plain text.", false).group("Appearance"),
        HudColors.backgroundSetting(),
        Setting.slider("opacity", "Background opacity", "How solid the background is.", 80, 10, 100, 5, "%").requires("background", "true").group("Appearance"),
        Setting.toggle("border", "Border", "Thin outline around the background.", true).requires("background", "true").group("Appearance"),
        Setting.toggle("shadow", "Text shadow", "Keeps text readable when the background is off.", true).group("Appearance")));

    /** The plainest look: just the text, with an optional background and a size. Used by simple counters such as FPS and Ping. */
    public static final List<Setting> SIMPLE = Collections.unmodifiableList(Arrays.asList(
        Setting.toggle("background", "Background", "Draw a panel behind the text.", false).group("Appearance"),
        HudColors.backgroundSetting(),
        Setting.slider("opacity", "Background opacity", "How solid the background is.", 80, 10, 100, 5, "%").requires("background", "true").group("Appearance"),
        Setting.slider("radius", "Corner radius", "How round the corners of the background are.", 6, 0, 14, 1, "px").requires("background", "true").group("Appearance"),
        Setting.toggle("border", "Border", "Thin outline around the background.", true).requires("background", "true").group("Appearance"),
        Setting.color("bordercolor", "Border colour", "Colour of the outline. The default follows the menu theme.", dev.mapleclient.core.settings.ColorValue.hex(0xFFFFFF)).requires("border", "true").group("Appearance"),
        Setting.slider("scale", "Scale", "Size of this element on screen.", 100, 50, 200, 10, "%").group("Appearance")));

    /** The colour of the word in front of a number ("FPS : 234"), the Maple orange unless changed. Only used by the Maple format. */
    public static Setting labelColor() {
        return Setting.color("labelcolor", "Label colour", "Colour of the word (FPS, Ping). Used by the \"Maple\" format.", dev.mapleclient.core.settings.ColorValue.hex(dev.mapleclient.core.theme.Brand.MAIN))
            .requires("format", FormatTemplate.MAPLE).group("Text");
    }

    /** Format and text colour for text counters such as FPS and Ping; shown under their own "Text" heading before the appearance options. */
    public static final List<Setting> TEXT = Collections.unmodifiableList(Arrays.asList(FormatTemplate.setting(), HudColors.setting()));

    private List<Setting> all;
    private Set<String> keys;
    private final FormatTemplate.Cache widest = new FormatTemplate.Cache();
    private final FormatTemplate.Parts parts = new FormatTemplate.Parts();
    /** The middle of the widget on the screen while it is drawn. */
    private int middle;

    @Override public boolean defaultEnabled() { return true; }
    @Override public boolean enabled(MapleConfig c) { return MapleMod.super.enabled(c); }
    @Override public void setEnabled(MapleConfig c, boolean value) {
        // Switching a widget on from the mod list or its key must show it, also when it was taken out of the layout.
        if (value) setRemoved(c, false);
        MapleMod.super.setEnabled(c, value);
    }
    @Override public String label() { return name(); }

    /** What follows the number in the text formats ("ms" for ping), or empty. */
    protected String formatUnit() { return ""; }
    /** The number shown in the Format dropdown so each style can be seen as it will look. */
    protected String formatSample() { return "144"; }

    @Override public dev.mapleclient.core.settings.SettingPreview preview(Setting setting, String choice) {
        if (!"format".equals(setting.key())) return null;
        return FormatTemplate.preview(choice, label(), formatUnit(), formatSample());
    }

    /** The shared appearance options; simple elements return {@link #SIMPLE} instead. */
    protected List<Setting> appearance() { return APPEARANCE; }

    /** Options specific to this feature, shown before the shared appearance options. */
    protected List<Setting> featureSettings() { return Collections.emptyList(); }

    @Override public final synchronized List<Setting> settings() {
        if (all == null) {
            List<Setting> list = new ArrayList<Setting>(featureSettings());
            list.addAll(appearance());
            keys = new HashSet<String>();
            for (Setting setting : list) keys.add(setting.key());
            all = Collections.unmodifiableList(list);
        }
        return all;
    }

    // ---- option access ----------------------------------------------------------------------------------------------

    protected final String opt(MapleConfig c, String key) { return ModSettings.get(c, id(), settings(), key); }
    protected final boolean on(MapleConfig c, String key) { return ModSettings.bool(c, id(), settings(), key); }
    protected final int num(MapleConfig c, String key) { return ModSettings.number(c, id(), settings(), key); }

    private boolean has(String key) { settings(); return keys.contains(key); }
    protected final boolean backgroundOn(MapleConfig c) { return on(c, "background"); }
    protected final boolean borderOn(MapleConfig c) { return on(c, "background") && (!has("border") || on(c, "border")); }
    /** Simple elements have no shadow option: text gets a shadow when there is no background behind it. */
    protected final boolean shadowOn(MapleConfig c) { return has("shadow") ? on(c, "shadow") : !on(c, "background"); }
    /** The chosen text colour, or white for widgets without the option. */
    /** The room a line with this value takes, with the space beside it. For the widest value a widget expects, which hardly changes. */
    protected final int lineWidth(ModContext m, String label, String unit, String value) {
        return m.text().width(widest.get(opt(m.config(), "format"), label, unit, value), TextStyle.HUD) + 10;
    }

    /**
     * Where a line of text starts in a box that keeps room for the widest one. With a panel the text is in its middle. Without one the
     * line keeps to the side of the screen the widget is on, so that it looks lined up with the edge and with its neighbours.
     */
    protected final int inset(ModContext m, int box, int text) {
        int free = Math.max(0, box - text);
        if (backgroundOn(m.config())) return free / 2;
        return middle * 3 < m.screenWidth() ? Math.min(5, free) : middle * 3 > m.screenWidth() * 2 ? Math.max(0, free - 5) : free / 2;
    }

    /**
     * Draws an informational line: the template's text in the text colour, the number in {@code valueColor}, and (Maple style) the
     * widget's name in its own colour ("Label colour"), e.g. an orange "FPS", then " : " and a white number.
     */
    protected final void drawInfo(Canvas canvas, int x, int y, int w, MapleConfig c, ModContext m, String label, String unit, String value, int valueColor) {
        String format = opt(c, "format");
        parts.update(format, label, unit);
        String pre = parts.before, post = parts.after;
        int base = textColor(c);
        int cx = x + inset(m, w, m.text().width(pre, TextStyle.HUD) + m.text().width(value, TextStyle.HUD) + m.text().width(post, TextStyle.HUD));
        boolean shadow = shadowOn(c);
        boolean named = FormatTemplate.MAPLE.equals(format) && !label.isEmpty() && pre.startsWith(label);
        if (named) {
            int accent = has("labelcolor") ? HudColors.argb(opt(c, "labelcolor")) : MapleTheme.current(c).accent;
            cx = seg(canvas, m, label, cx, y, accent, shadow);
            cx = seg(canvas, m, parts.afterLabel, cx, y, base, shadow);
        } else cx = seg(canvas, m, pre, cx, y, base, shadow);
        cx = seg(canvas, m, value, cx, y, valueColor, shadow);
        seg(canvas, m, post, cx, y, base, shadow);
    }

    private static int seg(Canvas canvas, ModContext m, String s, int x, int y, int color, boolean shadow) {
        if (s.isEmpty()) return x;
        canvas.text(s, TextStyle.HUD, x, y, color, shadow);
        return x + m.text().width(s, TextStyle.HUD);
    }

    protected final int textColor(MapleConfig c) { return has("color") ? HudColors.argb(opt(c, "color")) : 0xFFFFFFFF; }
    protected final float scale(MapleConfig c) { return num(c, "scale") / 100f; }

    /** Fill colour for a surface of this element: the theme's HUD panel at the chosen opacity, or fully clear when the background is off. */
    protected final int backgroundColor(MapleConfig c, MapleTheme t) {
        if (!backgroundOn(c)) return 0;
        int rgb = has("bgcolor") ? HudColors.background(opt(c, "bgcolor")) : Colors.mix(t.panel, 0xFF000000, 0.15f);
        return Colors.withAlpha(rgb, Math.round(255 * (has("opacity") ? num(c, "opacity") : 85) / 100f));
    }

    /** Standard element surface honouring the background and border options. */
    protected final void surface(Canvas canvas, int x, int y, int w, int h, int radius, MapleConfig c, MapleTheme t) {
        int rad = has("radius") ? num(c, "radius") : radius;
        if (backgroundOn(c)) Shapes.fillRound(canvas, x, y, w, h, rad, backgroundColor(c, t));
        if (borderOn(c)) Shapes.strokeRound(canvas, x, y, w, h, rad, 0.5f, borderColor(c, t));
    }

    /** The outline colour: the theme's own hairline unless the player picked a colour, which is then drawn clearly visible. */
    protected final int borderColor(MapleConfig c, MapleTheme t) {
        if (!has("bordercolor")) return t.border;
        String hex = opt(c, "bordercolor");
        return "#FFFFFF".equalsIgnoreCase(hex) ? t.border : Colors.withAlpha(HudColors.argb(hex), 0xC8);
    }

    // ---- size, scale and drawing --------------------------------------------------------------------------------------

    /** Unscaled size; may depend on the options (for example a layout choice). */
    protected abstract int baseWidth(ModContext context);
    protected abstract int baseHeight(ModContext context);
    /** Draw at scale 1 with the top-left corner at (x, y). */
    protected abstract void draw(Canvas canvas, int x, int y, float tick, ModContext context);

    @Override public final int width() { ModContext m = ModRegistry.context(); return Math.max(1, Math.round(baseWidth(m) * scale(m.config()))); }
    @Override public final int height() { ModContext m = ModRegistry.context(); return Math.max(1, Math.round(baseHeight(m) * scale(m.config()))); }

    @Override public final void render(Canvas canvas, int x, int y, float tick, ModContext context) {
        float s = scale(context.config());
        middle = x + Math.round(baseWidth(context) * s) / 2;
        if (s == 1f) { draw(canvas, x, y, tick, context); return; }
        canvas.pushTransform(x, y, s);
        draw(canvas, 0, 0, tick, context);
        canvas.popTransform();
    }
}
