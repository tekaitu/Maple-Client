package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.EffectInfo;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Active potion effects with the time left (this is the one feature behind both "Potion Effects" and "Potion Timer"). Detailed
 * shows name, level and time; Compact shows only a short name and the time.
 */
public final class PotionEffectsMod extends HudMod {
    private static final int MAX_ROWS = 8;
    private static final List<Setting> OWN = Collections.unmodifiableList(Arrays.asList(
        Setting.choice("style", "Style", "Detailed shows name, level and time; Compact is shorter.", "Detailed", "Detailed", "Compact").group("Text"),
        Setting.toggle("warn", "Warn when running out", "Colour an effect when under 10 seconds are left.", true).group("Text"),
        HudColors.setting()));
    private static final List<EffectInfo> SAMPLE = Collections.unmodifiableList(Arrays.asList(
        new EffectInfo("Speed", 1, 20 * 83, true, "speed"), new EffectInfo("Strength", 0, 20 * 7, true, "strength"),
        new EffectInfo("Poison", 0, 20 * 25, false, "poison")));
    private static final int ROW = 14, ICON = 12, TEXT_X = 19;
    private static final int WARN = 0xFFFFB347, BAD = 0xFFFF6B6B;

    public String id() { return "potion_effects"; }
    public String name() { return "Potion Effects"; }
    public String description() { return "Shows your active potion effects with the time left."; }
    public ModCategory category() { return ModCategory.HUD; }
    @Override public int icon() { return Icons.FLASK; }
    @Override protected List<Setting> featureSettings() { return OWN; }
    @Override protected List<Setting> appearance() { return SIMPLE; }
    /** New players start with a clean HUD; these are switched on from the Click GUI or the widgets editor. */
    @Override public boolean defaultEnabled() { return false; }
    @Override public String defaultAnchor() { return "TOP_CENTER"; }
    /** Below the boss bar and the compass, with nothing under it, so it can grow with every effect. */
    @Override public int defaultY(int screenHeight) { return 56; }

    List<EffectInfo> shown(ModContext m) {
        List<EffectInfo> real = m.inWorld() ? m.effects() : Collections.<EffectInfo>emptyList();
        // With nothing active the live HUD shows nothing; while arranging or previewing, examples show where the widget will be.
        List<EffectInfo> src = real.isEmpty() && (m.editing() || !m.inWorld()) ? SAMPLE : real;
        if (src.size() <= MAX_ROWS) return src;
        return new ArrayList<EffectInfo>(src.subList(0, MAX_ROWS));
    }

    String row(EffectInfo e, boolean compact) {
        String time = EffectTime.format(e.ticksLeft());
        return compact ? e.name() + " " + time : e.name() + " " + EffectTime.level(e.amplifier()) + "  " + time;
    }

    @Override public boolean hasContent(ModContext m) { return !shown(m).isEmpty(); }
    @Override protected int baseWidth(ModContext m) {
        boolean compact = "Compact".equals(opt(m.config(), "style"));
        int w = 70;
        for (EffectInfo e : shown(m)) w = Math.max(w, m.text().width(row(e, compact), TextStyle.HUD) + TEXT_X + 6);
        return w;
    }
    @Override protected int baseHeight(ModContext m) { return Math.max(1, shown(m).size()) * ROW + 4; }

    @Override protected void draw(Canvas canvas, int x, int y, float tick, ModContext m) {
        MapleConfig c = m.config();
        if (shown(m).isEmpty()) return;
        surface(canvas, x, y, baseWidth(m), baseHeight(m), 6, c, MapleTheme.current(c));
        boolean compact = "Compact".equals(opt(c, "style")), warn = on(c, "warn");
        int line = y + 2;
        for (EffectInfo e : shown(m)) {
            int color = textColor(c);
            if (!e.beneficial()) color = BAD;
            else if (warn && !e.infinite() && e.ticksLeft() < 200) color = WARN;
            canvas.effectIcon(e.sprite(), x + 4, line + (ROW - ICON) / 2, ICON);
            canvas.text(row(e, compact), TextStyle.HUD, x + TEXT_X, line + 3, color, shadowOn(c));
            line += ROW;
        }
    }
}
