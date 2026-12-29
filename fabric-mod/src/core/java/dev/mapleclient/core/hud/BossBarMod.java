package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.BossBarInfo;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.module.ScoreboardInfo;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.Brand;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Boss bars as a widget: movable, resizable, slimmer than the game's. While it is on, the version adapter keeps the game from drawing
 * its own; while it is off, the game's are untouched.
 */
public final class BossBarMod extends HudMod {
    private static final int WIDTH = 182, BAR = 5, NAME = 11, GAP = 4;
    private static final int TRACK = 0xA0101010;
    private static final String SERVER = "From the server", OWN = "My colour";
    private static final List<Setting> FEATURES = Collections.unmodifiableList(Arrays.asList(
        Setting.toggle("bar", "Bar", "Show the bar itself. Off leaves only the text.", true).group("Boss bar"),
        Setting.toggle("name", "Name", "Show the boss's name above the bar.", true).group("Boss bar"),
        Setting.toggle("percent", "Percentage", "Show how much is left as a number.", false).group("Boss bar"),
        Setting.slider("most", "Most bars", "How many bars are shown when there are several.", 3, 1, 6, 1, "").group("Boss bar"),
        Setting.toggle("hidden", "Hide boss bars", "Show no boss bars at all while you play.", false).group("Boss bar"),
        Setting.choice("colors", "Bar colour", "The colour the server chose, or one of your own.", SERVER, SERVER, OWN).requires("bar", "true").group("Appearance"),
        Setting.color("barcolor", "My colour", "Colour of the bar.", dev.mapleclient.core.settings.ColorValue.hex(Brand.MAIN)).requires("colors", OWN).group("Appearance")));
    private static final List<Setting> LOOK = Collections.unmodifiableList(Arrays.asList(
        Setting.toggle("shadow", "Text shadow", "Keeps the name readable on bright backgrounds.", true).group("Appearance"),
        Setting.slider("scale", "Scale", "Size of this element on screen.", 100, 50, 200, 10, "%").group("Appearance")));

    private int percentKey = -1;
    private String percentText = "";

    @Override public String id() { return "boss_bar"; }
    @Override public String name() { return "Boss Bar"; }
    @Override public String description() { return "Move, resize and recolour boss bars, or hide them."; }
    @Override public ModCategory category() { return ModCategory.HUD; }
    @Override public int icon() { return Icons.CROWN; }
    @Override protected List<Setting> featureSettings() { return FEATURES; }
    @Override protected List<Setting> appearance() { return LOOK; }
    @Override public boolean defaultEnabled() { return false; }
    @Override public boolean startsRemoved() { return true; }
    @Override public String defaultAnchor() { return "TOP_CENTER"; }
    @Override public int defaultY(int screenHeight) { return 4; }

    /** The bars to show now, at most {@code most}. An example stands in while arranging and in menus. */
    private List<BossBarInfo> shown(ModContext m) {
        boolean arranging = m.editing() || !m.inWorld();
        if (!arranging && on(m.config(), "hidden")) return Collections.emptyList();
        List<BossBarInfo> live = m.inWorld() ? m.bossBars() : Collections.<BossBarInfo>emptyList();
        if (live.isEmpty() && arranging) {
            String name = "Ender Dragon";
            return Collections.singletonList(new BossBarInfo(new ScoreboardInfo.Line(name, m.text().width(name, TextStyle.HUD)), 0.7f, 0xFFEC00B8, 0));
        }
        int most = num(m.config(), "most");
        return live.size() > most ? live.subList(0, most) : live;
    }

    private boolean textLine(MapleConfig c) { return on(c, "name") || on(c, "percent"); }

    private int rowHeight(MapleConfig c) { return Math.max(BAR, (textLine(c) ? NAME : 0) + (on(c, "bar") ? BAR : 0)); }

    @Override public boolean hasContent(ModContext m) { return !shown(m).isEmpty(); }
    @Override protected int baseWidth(ModContext m) {
        int w = WIDTH;
        if (on(m.config(), "name")) {
            // Room for "100%" on both sides keeps the name in the middle.
            int beside = on(m.config(), "percent") ? 2 * (m.text().width("100%", TextStyle.HUD) + GAP) : 0;
            for (BossBarInfo bar : shown(m)) w = Math.max(w, bar.name().width() + beside);
        }
        return w;
    }

    @Override protected int baseHeight(ModContext m) {
        int rows = shown(m).size();
        return rows == 0 ? 1 : rows * (rowHeight(m.config()) + GAP) - GAP;
    }

    @Override protected void draw(Canvas canvas, int x, int y, float tick, ModContext m) {
        List<BossBarInfo> bars = shown(m);
        if (bars.isEmpty()) return;
        MapleConfig c = m.config();
        boolean bar = on(c, "bar"), name = on(c, "name"), percent = on(c, "percent"), shadow = on(c, "shadow");
        int own = OWN.equals(opt(c, "colors")) ? HudColors.argb(opt(c, "barcolor")) : 0;
        int w = baseWidth(m), step = rowHeight(c) + GAP, left = x + (w - WIDTH) / 2, at = y;
        for (BossBarInfo info : bars) {
            if (name) canvas.gameText(info.name().text(), x + (w - info.name().width()) / 2, at, shadow);
            if (percent) {
                String text = percent(info.progress());
                int tw = m.text().width(text, TextStyle.HUD);
                canvas.text(text, TextStyle.HUD, name ? x + w - tw : x + (w - tw) / 2, at, 0xFFFFFFFF, shadow);
            }
            if (bar) drawBar(canvas, left, at + (textLine(c) ? NAME : 0), info, own != 0 ? own : info.color());
            at += step;
        }
    }

    private static void drawBar(Canvas canvas, int x, int y, BossBarInfo info, int color) {
        Shapes.fillRound(canvas, x, y, WIDTH, BAR, BAR / 2f, TRACK);
        float filled = WIDTH * info.progress();
        if (filled > 0) Shapes.fillRound(canvas, x, y, Math.max(1f, filled), BAR, BAR / 2f, color);
        for (int i = 1; i < info.notches(); i++)
            Shapes.fillRound(canvas, x + WIDTH * (float) i / info.notches(), y, 1, BAR, 0, Colors.withAlpha(0xFF000000, 0x70));
    }

    /** Never "0%" while something is left. One text is kept, because usually there is one bar and it changes slowly. */
    private String percent(float progress) {
        int n = progress <= 0 ? 0 : Math.max(1, Math.round(progress * 100));
        if (n != percentKey) { percentKey = n; percentText = n + "%"; }
        return percentText;
    }
}
