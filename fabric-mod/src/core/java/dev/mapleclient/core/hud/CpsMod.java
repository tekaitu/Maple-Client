package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.input.GameAction;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Your own clicks per second, left and optionally right, as plain text. It only counts the keys you press. */
public final class CpsMod extends HudMod {
    private static final List<Setting> OWN;
    static {
        List<Setting> l = new ArrayList<Setting>(TEXT);
        l.add(Setting.toggle("right", "Show right click", "Show the right button too, for example 8 | 3.", false).group("Text"));
        OWN = Collections.unmodifiableList(l);
    }

    @Override protected String formatSample() { return "8"; }

    private final FormatTemplate.Cache text = new FormatTemplate.Cache();
    private final ClickCounter left = new ClickCounter(), right = new ClickCounter();

    public String id() { return "cps"; }
    public String name() { return "CPS"; }
    public String description() { return "Shows how many times per second you click."; }
    public ModCategory category() { return ModCategory.HUD; }
    @Override public int icon() { return Icons.CURSOR; }
    @Override protected List<Setting> featureSettings() { return OWN; }
    @Override protected List<Setting> appearance() { return SIMPLE; }
    @Override protected int baseWidth(ModContext m) {
        String widest = on(m.config(), "right") ? "00 | 00" : "00";
        return m.text().width(FormatTemplate.apply(FormatTemplate.template(opt(m.config(), "format"), "CPS", ""), widest), TextStyle.HUD) + 10;
    }
    @Override protected int baseHeight(ModContext m) { return 16; }
    /** New players start with a clean HUD; these are switched on from the Click GUI or the widgets editor. */
    @Override public boolean defaultEnabled() { return false; }
    @Override public String defaultAnchor() { return "BOTTOM_CENTER"; }
    @Override public int defaultX() { return 8; }
    @Override public int defaultY(int screenHeight) { return Math.max(8, screenHeight - height() - 8); }

    /** The text for the current counts; separated so tests can check it without drawing. */
    String value(ModContext m, long now) {
        boolean both = on(m.config(), "right");
        if (m.inWorld()) {
            left.sample(m.isActionDown(GameAction.ATTACK), now);
            right.sample(m.isActionDown(GameAction.USE), now);
        } else { left.reset(); right.reset(); }
        int l = left.count(now), r = right.count(now);
        return both ? l + " | " + r : Integer.toString(l);
    }

    @Override protected void draw(Canvas canvas, int x, int y, float tick, ModContext m) {
        MapleConfig c = m.config();
        surface(canvas, x, y, baseWidth(m), 16, 6, c, MapleTheme.current(c));
        canvas.text(text.get(opt(c, "format"), "CPS", "", value(m, System.currentTimeMillis())), TextStyle.HUD, x + 5, y + 3, textColor(c), shadowOn(c));
    }
}
