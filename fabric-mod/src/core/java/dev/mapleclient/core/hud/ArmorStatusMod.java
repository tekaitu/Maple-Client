package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.ItemInfo;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Worn armor with remaining durability. The settings page and HUD editor show sample armor when you are not in a world. */
public final class ArmorStatusMod extends HudMod {
    private static final int ROW = 20, CELL = 32;
    private static final List<Setting> OWN = Collections.unmodifiableList(Arrays.asList(
        Setting.choice("display", "Durability display", "Show remaining durability as a number, a percentage, both, or hide the text.", "Both", "Number", "Percentage", "Both", "None"),
        Setting.toggle("bar", "Durability bar", "A small bar that shrinks as the item wears down.", true),
        Setting.choice("layout", "Layout", "Stack pieces top to bottom or lay them out side by side.", "Vertical", "Vertical", "Horizontal"),
        Setting.toggle("empty", "Show empty slots", "Keep a placeholder for armor slots you are not wearing.", true),
        Setting.toggle("colorize", "Colour by durability", "Green, amber and red as the item wears down.", true)));

    @Override public String id() { return "armor_status"; }
    public String name() { return "Armor Status"; }
    public String description() { return "Shows worn armor with its remaining durability."; }
    public ModCategory category() { return ModCategory.HUD; }
    @Override public int icon() { return Icons.SHIELD; }
    @Override protected List<Setting> featureSettings() { return OWN; }
    @Override public String defaultAnchor() { return "TOP_RIGHT"; }
    @Override public int defaultX() { return 8; }
    @Override public int defaultY(int screenHeight) { return 32; }

    private boolean horizontal(MapleConfig c) { return opt(c, "layout").equals("Horizontal"); }
    private boolean text(MapleConfig c) { return !opt(c, "display").equals("None"); }

    /** Armor pieces to show right now; null stands for an empty slot. */
    private List<ItemInfo> pieces(ModContext m) {
        boolean empty = on(m.config(), "empty");
        List<ItemInfo> list = new ArrayList<ItemInfo>(4);
        for (ItemInfo piece : m.armor()) if (piece != null || empty) list.add(piece);
        return list;
    }

    /** Four empty slots say nothing; with at least one piece on, the others show what is missing. */
    @Override public boolean hasContent(ModContext m) {
        for (ItemInfo piece : m.armor()) if (piece != null) return true;
        return m.editing() || !m.inWorld();
    }
    @Override protected int baseWidth(ModContext m) {
        MapleConfig c = m.config();
        int n = Math.max(1, pieces(m).size());
        if (horizontal(c)) return n * CELL + 8;
        return 6 + 16 + 6 + (text(c) ? 34 : 0) + (on(c, "bar") ? 26 : 0) + 2;
    }

    @Override protected int baseHeight(ModContext m) {
        MapleConfig c = m.config();
        int n = Math.max(1, pieces(m).size());
        if (!horizontal(c)) return 8 + ROW * n;
        int textH = !text(c) ? 0 : opt(c, "display").equals("Both") ? 21 : 11;
        return 6 + 16 + 2 + textH + (on(c, "bar") ? 6 : 0) + 4;
    }

    @Override protected void draw(Canvas canvas, int x, int y, float tick, ModContext m) {
        MapleConfig c = m.config();
        MapleTheme t = MapleTheme.current(c);
        int w = baseWidth(m);
        surface(canvas, x, y, w, baseHeight(m), 8, c, t);
        List<ItemInfo> pieces = pieces(m);
        boolean horiz = horizontal(c);
        for (int i = 0; i < pieces.size(); i++) {
            if (horiz) cell(canvas, m, pieces.get(i), x + 4 + i * CELL, y + 6, c, t);
            else row(canvas, pieces.get(i), x, y + 4 + i * ROW, w, c, t);
        }
    }

    private static void emptySlot(Canvas canvas, int x, int y, MapleTheme t) {
        Shapes.fillRound(canvas, x, y, 16, 16, 4, Colors.scaleAlpha(t.border, 0.5f));
    }

    private void row(Canvas canvas, ItemInfo item, int x, int ry, int w, MapleConfig c, MapleTheme t) {
        boolean sh = shadowOn(c);
        if (item == null) { emptySlot(canvas, x + 6, ry + 2, t); return; }
        canvas.item(item.stack(), x + 6, ry + 2);
        int tx = x + 28;
        if (!item.wears()) {
            if (text(c)) canvas.text("—", TextStyle.HUD, tx, ry + 6, Colors.scaleAlpha(textColor(c), 0.7f), sh);
            return;
        }
        String left = Integer.toString(item.durability()), percent = Math.round(item.condition() * 100) + "%";
        int color = on(c, "colorize") ? wear(item.condition()) : textColor(c);
        String display = opt(c, "display");
        if (display.equals("Both")) {
            canvas.text(left, TextStyle.HUD, tx, ry + 3, color, sh);
            canvas.text(percent, TextStyle.HUD, tx, ry + 12, Colors.scaleAlpha(textColor(c), 0.7f), sh);
        } else if (!display.equals("None")) {
            canvas.text(display.equals("Number") ? left : percent, TextStyle.HUD, tx, ry + 5, color, sh);
        }
        if (on(c, "bar")) bar(canvas, text(c) ? x + w - 26 : tx, ry + 8, 20, item.condition(), color, t);
    }

    private void cell(Canvas canvas, ModContext m, ItemInfo item, int cx, int cy, MapleConfig c, MapleTheme t) {
        boolean sh = shadowOn(c);
        int mid = cx + CELL / 2 - 2;
        if (item == null) { emptySlot(canvas, mid - 8, cy, t); return; }
        canvas.item(item.stack(), mid - 8, cy);
        if (!item.wears()) return;
        String left = Integer.toString(item.durability()), percent = Math.round(item.condition() * 100) + "%";
        int color = on(c, "colorize") ? wear(item.condition()) : textColor(c), ty = cy + 18;
        String display = opt(c, "display");
        if (display.equals("Both")) {
            centred(canvas, m, left, mid, ty, color, sh);
            centred(canvas, m, percent, mid, ty + 10, Colors.scaleAlpha(textColor(c), 0.7f), sh);
            ty += 21;
        } else if (!display.equals("None")) {
            centred(canvas, m, display.equals("Number") ? left : percent, mid, ty, color, sh);
            ty += 11;
        }
        if (on(c, "bar")) bar(canvas, mid - 12, ty + 1, 24, item.condition(), color, t);
    }

    private static void centred(Canvas canvas, ModContext m, String text, int mid, int y, int color, boolean shadow) {
        canvas.text(text, TextStyle.HUD, mid - m.text().width(text, TextStyle.HUD) / 2, y, color, shadow);
    }

    private static void bar(Canvas canvas, int x, int y, int w, float fraction, int color, MapleTheme t) {
        Shapes.fillRound(canvas, x, y, w, 4, 2, Colors.scaleAlpha(t.border, 0.7f));
        Shapes.fillRound(canvas, x, y, Math.max(2, Math.round(w * fraction)), 4, 2, color);
    }

    private static int wear(float fraction) { return fraction > 0.5f ? 0xFF5BE37D : fraction > 0.2f ? 0xFFF5B942 : 0xFFF0605D; }
}
