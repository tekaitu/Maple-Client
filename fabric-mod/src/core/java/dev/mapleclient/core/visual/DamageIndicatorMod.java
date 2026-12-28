package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.hud.HudColors;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.text.TextStyle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Shows how much health something lost when the player hit it, as a number that floats up beside it. It compares the health the
 * server sends before and after the hit, so a server that hides health shows no numbers.
 */
public final class DamageIndicatorMod implements MapleMod {
    private static final String HEARTS = "Hearts", POINTS = "Health points", BY_STRENGTH = "By strength", OWN = "My colour";
    private static final int WEAK = 0xFFFFE27A, STRONG = 0xFFFF4B4B;
    /** Health points of a hit drawn in the strongest colour. */
    private static final float HEAVY = 10;
    /** How long a hit may take to come back from the server as lost health. */
    private static final long REPORT_MILLIS = 1000;
    /** How far a number floats, in blocks, and how many there are at most. */
    private static final double RISE = 0.7;
    private static final int MOST = 16;
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        Setting.choice("unit", "Unit", "One heart is two health points.", HEARTS, HEARTS, POINTS),
        Setting.choice("colors", "Colour", "By strength goes from yellow for weak hits to red for strong ones.", BY_STRENGTH, BY_STRENGTH, OWN),
        HudColors.setting("My colour", "The colour of the numbers.").requires("colors", OWN),
        Setting.slider("size", "Size", "Size of the numbers.", 100, 50, 200, 10, "%"),
        Setting.slider("time", "Time on screen", "How long a number stays.", 1000, 500, 3000, 250, " ms")));

    private static final class Hit {
        int entity;
        float health;
        long at;
    }
    private static final class Number {
        double x, y, z;
        float lost;
        long since;
        int side;
    }

    private final List<Hit> hits = new ArrayList<Hit>();
    private final List<Number> numbers = new ArrayList<Number>();
    private final double[] living = new double[4];
    private final float[] at = new float[2];
    private int count;

    public String id() { return "damage_indicator"; }
    public String name() { return "Damage Indicator"; }
    public String description() { return "Shows how much damage each of your melee hits deals."; }
    public ModCategory category() { return ModCategory.COMBAT; }
    @Override public int icon() { return Icons.HEART_BROKEN; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** The player is hitting this entity; it has not lost health yet. */
    public void attacked(ModContext m, int entity, long millis) {
        if (!enabled(m.config()) || !m.living(entity, living)) return;
        Hit hit = null;
        for (int i = 0; i < hits.size(); i++) if (hits.get(i).entity == entity) hit = hits.get(i);
        if (hit == null) {
            hits.add(hit = new Hit());
            hit.entity = entity;
            hit.health = (float) living[3];
        }
        hit.at = millis;
    }

    /** Once per tick in a world. */
    public void tick(ModContext m, long millis) {
        if (hits.isEmpty()) return;
        boolean on = enabled(m.config());
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (!on || millis - hit.at > REPORT_MILLIS || !m.living(hit.entity, living)) { hits.remove(i); continue; }
            float health = (float) living[3], lost = hit.health - health;
            hit.health = health;
            if (lost < 0.01f) continue;
            hits.remove(i);
            if (numbers.size() == MOST) numbers.remove(0);
            Number number = new Number();
            number.x = living[0]; number.y = living[1]; number.z = living[2];
            number.lost = lost;
            number.since = millis;
            // Left and right in turn, so the numbers of quick hits do not cover each other or the name.
            number.side = count++ % 2 == 0 ? 1 : -1;
            numbers.add(number);
        }
    }

    /** Draws the numbers. Call before the HUD's widgets, so those stay readable. */
    public void draw(Canvas canvas, ModContext m, long millis) {
        if (numbers.isEmpty()) return;
        MapleConfig c = m.config();
        if (!enabled(c)) { numbers.clear(); return; }
        float life = ModSettings.number(c, id(), SETTINGS, "time"), size = ModSettings.number(c, id(), SETTINGS, "size") / 100f;
        boolean points = ModSettings.get(c, id(), SETTINGS, "unit").equals(POINTS), own = ModSettings.get(c, id(), SETTINGS, "colors").equals(OWN);
        int color = HudColors.argb(ModSettings.get(c, id(), SETTINGS, "color"));
        for (int i = 0; i < numbers.size(); i++) {
            Number n = numbers.get(i);
            float age = (millis - n.since) / life;
            if (age >= 1 || age < 0) { numbers.remove(i--); continue; }
            // Quick at first, then slower.
            double y = n.y + RISE * (1 - (1 - age) * (1 - age));
            if (!m.project(n.x, y, n.z, at) || !m.canSee(n.x, n.y, n.z)) continue;
            String label = label(points ? n.lost : n.lost / 2);
            double dx = n.x - m.playerX(), dy = n.y - m.playerY(), dz = n.z - m.playerZ();
            int argb = own ? color : Colors.mix(WEAK, STRONG, Math.min(1, n.lost / HEAVY)), alpha = age < 0.6f ? 255 : Math.max(16, (int) (255 * (1 - age) / 0.4f));
            // Smaller from farther away, but still readable.
            canvas.pushTransform(at[0], at[1], size * 2 * (float) Math.max(0.5, Math.min(1, 4 / Math.max(1, Math.sqrt(dx * dx + dy * dy + dz * dz)))));
            canvas.text(label, TextStyle.HUD, n.side * 18 - m.text().width(label, TextStyle.HUD) / 2, -4, alpha << 24 | argb & 0xFFFFFF, true);
            canvas.popTransform();
        }
    }

    private static String label(float amount) {
        int tenths = Math.max(1, Math.round(amount * 10));
        return tenths % 10 == 0 ? String.valueOf(tenths / 10) : tenths / 10 + "." + tenths % 10;
    }
}
