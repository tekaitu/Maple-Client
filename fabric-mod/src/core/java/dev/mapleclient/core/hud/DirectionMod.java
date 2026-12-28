package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.Brand;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A compass strip: the directions around you slide past a marker in the middle and fade out towards the ends. */
public final class DirectionMod extends HudMod {
    private static final String[] NAMES = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
    /** Degrees visible from one end of the strip to the other. */
    private static final float SPAN = 180f;
    private static final int STEP = 15;

    private static final List<Setting> OWN;
    static {
        List<Setting> l = new ArrayList<Setting>();
        l.add(Setting.slider("width", "Width", "Length of the strip.", 160, 100, 300, 10, "px").group("Compass"));
        l.add(Setting.toggle("ticks", "Tick marks", "Small lines between the directions.", true).group("Compass"));
        l.add(Setting.toggle("degrees", "Degrees", "Show the exact angle under the marker (0 is north).", false).group("Compass"));
        l.add(Setting.color("marker", "Marker colour", "Colour of the marker and of north.", dev.mapleclient.core.settings.ColorValue.hex(Brand.MAIN)).group("Compass"));
        l.add(HudColors.setting());
        OWN = Collections.unmodifiableList(l);
    }

    @Override public String id() { return "direction"; }
    @Override public String name() { return "Direction"; }
    @Override public String description() { return "Shows the direction you are facing on a compass strip."; }
    @Override public ModCategory category() { return ModCategory.HUD; }
    @Override public int icon() { return Icons.COMPASS; }
    @Override public boolean defaultEnabled() { return false; }
    @Override public boolean startsRemoved() { return true; }
    @Override public String defaultAnchor() { return "TOP_CENTER"; }
    @Override public int defaultY(int screenHeight) { return 24; }
    @Override protected List<Setting> featureSettings() { return OWN; }
    @Override protected List<Setting> appearance() { return SIMPLE; }
    @Override protected int baseWidth(ModContext m) { return num(m.config(), "width"); }
    @Override protected int baseHeight(ModContext m) { return on(m.config(), "degrees") ? 30 : 20; }

    /** Signed difference {@code to - from} in degrees, from -180 (inclusive) to 180. */
    static float difference(float from, float to) {
        float d = (to - from) % 360f;
        return d < -180f ? d + 360f : d >= 180f ? d - 360f : d;
    }

    /** Compass bearing (0 north, 90 east) of a Minecraft yaw (0 south, 90 west). */
    static int bearing(float yaw) { return Math.floorMod(Math.round(yaw) + 180, 360); }

    @Override protected void draw(Canvas canvas, int x, int y, float tick, ModContext m) {
        MapleConfig c = m.config();
        int w = baseWidth(m), h = baseHeight(m), centre = x + w / 2;
        surface(canvas, x, y, w, h, 6, c, MapleTheme.current(c));
        float yaw = m.inWorld() ? m.playerYaw() : 180f;
        int text = textColor(c), marker = HudColors.argb(opt(c, "marker"));
        boolean shadow = shadowOn(c), ticks = on(c, "ticks");
        float perDegree = (w - 16) / SPAN;
        for (int angle = 0; angle < 360; angle += STEP) {
            float off = difference(yaw, angle);
            if (Math.abs(off) > SPAN / 2) continue;
            boolean named = angle % 45 == 0;
            if (!named && !ticks) continue;
            // Full strength in the middle, gone at the ends: nothing pops in or needs clipping.
            int alpha = Math.round(255 * Math.min(1f, (1f - Math.abs(off) / (SPAN / 2)) * 2.5f));
            if (alpha < 8) continue;
            int at = Math.round(centre + off * perDegree);
            if (!named) { canvas.fill(at, y + 8, at + 1, y + 12, Colors.withAlpha(text, alpha / 2)); continue; }
            String name = NAMES[angle / 45];
            canvas.text(name, TextStyle.HUD, at - m.text().width(name, TextStyle.HUD) / 2, y + 6, Colors.withAlpha(angle == 180 ? marker : text, alpha), shadow);
        }
        canvas.fill(centre - 1, y + 1, centre + 1, y + 4, marker);
        if (on(c, "degrees")) {
            String degrees = bearing(yaw) + "°";
            canvas.text(degrees, TextStyle.HUD, centre - m.text().width(degrees, TextStyle.HUD) / 2, y + 18, text, shadow);
        }
    }
}
