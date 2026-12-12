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

/** Frames per second as plain text, with an optional background. */
public final class FpsMod extends HudMod {
    private final FormatTemplate.Cache text = new FormatTemplate.Cache();

    public String id() { return "fps"; }
    public String name() { return "FPS"; }
    public String description() { return "Shows your frames per second as plain text."; }
    public ModCategory category() { return ModCategory.HUD; }
    @Override public int icon() { return Icons.GAUGE; }
    private static final Setting LABEL_COLOR = HudMod.labelColor();
    private static final List<Setting> OWN = java.util.Collections.unmodifiableList(java.util.Arrays.asList(FormatTemplate.setting(FormatTemplate.MAPLE), LABEL_COLOR, HudColors.setting("Number colour", "Colour of the number and the rest of the text.").group("Text")));
    @Override protected List<Setting> featureSettings() { return OWN; }
    @Override protected List<Setting> appearance() { return SIMPLE; }
    @Override protected int baseWidth(ModContext m) { return m.text().width(FormatTemplate.apply(FormatTemplate.template(opt(m.config(), "format"), "FPS", ""), "000"), TextStyle.BODY) + 10; }
    @Override protected int baseHeight(ModContext m) { return 16; }
    @Override public int defaultX() { return 8; }
    @Override public int defaultY(int screenHeight) { return 8; }

    @Override protected void draw(Canvas canvas, int x, int y, float tick, ModContext m) {
        MapleConfig c = m.config();
        surface(canvas, x, y, baseWidth(m), 16, 6, c, MapleTheme.current(c));
        drawInfo(canvas, x + 5, y + 3, c, m, "FPS", "", Integer.toString(m.fps()), textColor(c));
    }
}
