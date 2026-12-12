package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.module.ModStatus;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.social.SocialData;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Your equipped cosmetics as a small HUD widget. ON HOLD: drawing and options are built, but cosmetic ownership belongs to the Maple
 * backend, which is not online yet, so the module cannot be switched on, is not placed on the HUD and lists nothing
 * (see {@link SocialData}). To release it: return AVAILABLE from {@link #status()}, register it with the HUD, and install a
 * {@code SocialData.Cosmetics} source.
 */
public final class CosmeticsMod extends HudMod {
    private static final int ROW = 11, PAD = 5, MIN_WIDTH = 96;
    private static final List<Setting> OWN = Collections.unmodifiableList(Arrays.asList(
        Setting.slider("maxrows", "Cosmetics shown", "How many equipped cosmetics fit on the list before it stops.", 4, 1, 8, 1, "").group("List"),
        Setting.toggle("title", "Show title", "A small \"Cosmetics\" heading above the list.", true).group("List")));

    public String id() { return "cosmetics"; }
    public String name() { return "Cosmetics"; }
    public String description() { return "Lists the cosmetics you have equipped on your screen."; }
    public ModCategory category() { return ModCategory.PLAYER; }
    @Override public int icon() { return Icons.COSMETICS; }
    @Override public ModStatus status() { return ModStatus.ON_HOLD; }
    @Override public String note() { return "The HUD is built and waiting for the Maple platform. Cosmetics are owned and equipped there, so this stays off for now."; }
    @Override protected List<Setting> featureSettings() { return OWN; }
    @Override protected List<Setting> appearance() { return SIMPLE; }
    @Override public int defaultX() { return 8; }
    @Override public int defaultY(int screenHeight) { return Math.max(8, screenHeight - 70); }

    /** The names drawn now: the equipped cosmetics, at most "Cosmetics shown". */
    List<String> rows(MapleConfig c) {
        List<String> all = SocialData.equippedCosmetics();
        int max = num(c, "maxrows");
        return all.size() > max ? all.subList(0, max) : all;
    }

    @Override protected int baseWidth(ModContext m) {
        int w = m.text().width("Cosmetics", TextStyle.BODY);
        for (String s : rows(m.config())) w = Math.max(w, m.text().width(s, TextStyle.BODY));
        return Math.max(MIN_WIDTH, w + PAD * 2);
    }

    @Override protected int baseHeight(ModContext m) {
        MapleConfig c = m.config();
        return PAD * 2 + (on(c, "title") ? ROW + 3 : 0) + Math.max(1, rows(c).size()) * ROW;
    }

    @Override protected void draw(Canvas canvas, int x, int y, float tick, ModContext m) {
        MapleConfig c = m.config();
        MapleTheme t = MapleTheme.current(c);
        surface(canvas, x, y, baseWidth(m), baseHeight(m), 6, c, t);
        boolean shadow = shadowOn(c);
        int cy = y + PAD;
        if (on(c, "title")) { canvas.text("Cosmetics", TextStyle.BODY, x + PAD, cy, t.accent, shadow); cy += ROW + 3; }
        List<String> rows = rows(c);
        if (rows.isEmpty()) { canvas.text("Nothing equipped", TextStyle.SMALL, x + PAD, cy + 1, 0xFF8C8C8C, shadow); return; }
        for (String s : rows) { canvas.text(s, TextStyle.BODY, x + PAD, cy, textColor(c), shadow); cy += ROW; }
    }
}
