package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.List;

/** Latency to the current server as plain text, as the game reports it for you. */
public final class PingMod extends HudMod {
    /** Shown in menus and the HUD editor, where there is no world to measure. */
    static final int SAMPLE = 42;
    @Override protected String formatUnit() { return "ms"; }
    @Override protected String formatSample() { return "32"; }
    private final FormatTemplate.Cache text = new FormatTemplate.Cache();

    public String id() { return "ping"; }
    public String name() { return "Ping"; }
    public String description() { return "Shows your latency to the server as plain text."; }
    public ModCategory category() { return ModCategory.HUD; }
    @Override public int icon() { return Icons.SIGNAL; }
    private static final Setting LABEL_COLOR = HudMod.labelColor();
    private static final List<Setting> OWN = java.util.Collections.unmodifiableList(java.util.Arrays.asList(FormatTemplate.setting(FormatTemplate.MAPLE), LABEL_COLOR, HudColors.setting("Number colour", "Colour of the number and the rest of the text.").group("Text"),
        Setting.toggle("latencycolor", "Colour by latency", "Green when low, yellow, orange, red when high.", true).group("Text")));
    @Override protected List<Setting> featureSettings() { return OWN; }

    /** Green under 60 ms, yellow under 120, orange under 200, red above. An unknown ping is shown in the normal text colour. */
    public static int latencyColor(int ms) {
        if (ms < 0) return 0;
        if (ms < 60) return 0xFF5BE37D;
        if (ms < 120) return 0xFFFFE45C;
        if (ms < 200) return 0xFFFF9A3C;
        return 0xFFFF5C5C;
    }
    @Override protected List<Setting> appearance() { return SIMPLE; }
    @Override protected int baseWidth(ModContext m) { return m.text().width(FormatTemplate.apply(FormatTemplate.template(opt(m.config(), "format"), "Ping", "ms"), "000"), TextStyle.HUD) + 10; }
    @Override protected int baseHeight(ModContext m) { return 16; }
    @Override public String defaultAnchor() { return "TOP_RIGHT"; }
    @Override public int defaultX() { return 84; }
    @Override public int defaultY(int screenHeight) { return 8; }

    @Override protected void draw(Canvas canvas, int x, int y, float tick, ModContext m) {
        MapleConfig c = m.config();
        int ping = m.inWorld() ? m.pingMillis() : SAMPLE;
        surface(canvas, x, y, baseWidth(m), 16, 6, c, MapleTheme.current(c));
        int vc = on(c, "latencycolor") && ping >= 0 ? latencyColor(ping) : textColor(c);
        drawInfo(canvas, x + 5, y + 3, c, m, "Ping", "ms", ping < 0 ? "--" : Integer.toString(ping), vc);
    }
}
