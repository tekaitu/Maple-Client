package dev.mapleclient.core.ui;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.text.TextFit;
import dev.mapleclient.core.text.TextMetrics;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.Brand;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.Collections;
import java.util.List;

/**
 * The page a player sees once, before the first title screen: Light or Dark, and where to go from there. Where its parts are and how
 * they look, on every version; the version's own screen handles the input.
 */
public final class WelcomePage {
    /** The parts that can be pressed. */
    public static final int LIGHT = 0, DARK = 1, MODS = 2, START = 3, PARTS = 4;
    private static final String[] LABELS = {"Light", "Dark", "Choose mods", "Start playing"};
    private static final String TITLE = "Welcome to " + Brand.NAME, INTRO = "Pick a look. You can change it later.";
    private static final String DONE = "onboarding.complete";

    public final Rect panel, leaf;
    private final Rect[] parts = new Rect[PARTS];
    private final int titleY, introY, hintY;
    private final List<String> hint;

    /** @param hint one sentence about the key that opens Maple while playing */
    public WelcomePage(int width, int height, String hint, TextMetrics m) {
        boolean small = width < 320 || height < 250;
        int margin = small ? 6 : 12, inset = small ? 12 : 18, gap = small ? 6 : 10;
        int w = Math.min(320, width - margin * 2), inner = w - inset * 2;
        List<String> lines = TextFit.wrap(m, hint, inner, 2, TextStyle.SMALL);
        int mark = small ? 24 : 34, card = small ? 46 : 70, button = small ? 20 : 24;
        int h = inset + mark + gap / 2 + 14 + 11 + gap + card + gap + lines.size() * 10 + gap + button + inset;
        if (h > height - margin * 2 && !lines.isEmpty()) {
            h -= lines.size() * 10 + gap;
            lines = Collections.emptyList();
        }
        this.hint = lines;
        int x = (width - w) / 2, y = Math.max(0, (height - h) / 2);
        panel = new Rect(x, y, w, h);
        y += inset;
        leaf = new Rect((width - mark) / 2, y, mark, mark);
        titleY = leaf.bottom() + gap / 2 + 1;
        introY = titleY + 14;
        y = introY + 11 + gap;
        int half = (inner - gap) / 2;
        x += inset;
        parts[LIGHT] = new Rect(x, y, half, card);
        parts[DARK] = new Rect(x + inner - half, y, half, card);
        hintY = y + card + gap;
        y = panel.bottom() - inset - button;
        parts[MODS] = new Rect(x, y, half, button);
        parts[START] = new Rect(x + inner - half, y, half, button);
    }

    public Rect part(int index) { return parts[index]; }
    public static String label(int index) { return LABELS[index]; }

    public static boolean wanted(MapleConfig config) { return !config.getBoolean(DONE, false); }
    public static void done(MapleConfig config) { config.put(DONE, "true"); }

    /** Applies a press on one of the looks; false when the part is not a look. */
    public static boolean choose(MapleConfig config, int part) {
        if (part != LIGHT && part != DARK) return false;
        Appearance.setTheme(config, LABELS[part]);
        return true;
    }

    /** Everything but the leaf, whose picture belongs to the version. */
    public void draw(Canvas c, TextMetrics m, MapleConfig config, Buttons.State[] states) {
        MapleTheme t = Appearance.theme(config);
        Shapes.fillRound(c, panel.x(), panel.y(), panel.w(), panel.h(), 12, 0xFF000000 | t.panel);
        Shapes.strokeRound(c, panel.x(), panel.y(), panel.w(), panel.h(), 12, 0.5f, t.border);
        centred(c, m, TITLE, TextStyle.HEADING, titleY, t.text);
        centred(c, m, INTRO, TextStyle.SMALL, introY, t.muted);
        String chosen = Appearance.distinctTheme(config);
        List<String> themes = Appearance.distinctThemes();
        int[] colours = Appearance.themeColours(config);
        for (int i = LIGHT; i <= DARK; i++) look(c, m, i, colours, themes.indexOf(LABELS[i]) * 4, chosen.equals(LABELS[i]), states[i], t);
        for (int i = 0; i < hint.size(); i++) centred(c, m, hint.get(i), TextStyle.SMALL, hintY + i * 10, t.muted);
        for (int i = MODS; i <= START; i++) {
            Rect r = parts[i];
            Buttons.Ink ink = Buttons.paint(c, r.x(), r.y(), r.w(), r.h(), 7, i == START ? Buttons.Variant.PRIMARY : Buttons.Variant.SECONDARY, states[i], t);
            Buttons.label(c, m, r.x(), r.y(), r.w(), r.h(), LABELS[i], -1, false, ink);
        }
    }

    /** A small page in the colours of the look. */
    private void look(Canvas c, TextMetrics m, int index, int[] colours, int first, boolean chosen, Buttons.State state, MapleTheme t) {
        Rect r = parts[index];
        int background = colours[first], surface = colours[first + 1], text = colours[first + 2], accent = colours[first + 3];
        Shapes.fillRound(c, r.x(), r.y(), r.w(), r.h(), 8, background);
        int x = r.x() + 9, y = r.y() + 8, w = r.w() - 18, foot = r.bottom() - 18;
        Shapes.fillRound(c, x, y, w * 0.45f, 4, 2, text);
        Shapes.fillRound(c, x, y + 8, w * 0.62f, 3, 1.5f, Colors.withAlpha(text, 0x66));
        if (foot - y > 34) {
            Shapes.fillRound(c, x, y + 16, (w - 6) / 2f, foot - y - 20, 4, surface);
            Shapes.strokeRound(c, x, y + 16, (w - 6) / 2f, foot - y - 20, 4, 0.5f, Colors.withAlpha(text, 0x22));
            Shapes.fillRound(c, x + (w + 6) / 2f, y + 16, (w - 6) / 2f, foot - y - 20, 4, accent);
        }
        c.text(LABELS[index], TextStyle.BODY, x, foot + 3, text, false);
        float ring = chosen ? 1.5f : 0.5f;
        Shapes.strokeRound(c, r.x(), r.y(), r.w(), r.h(), 8, ring, chosen ? t.accent : Colors.mix(t.elevatedBorder, t.accent, state.hover));
        if (state.focused) Shapes.strokeRound(c, r.x() - 2, r.y() - 2, r.w() + 4, r.h() + 4, 10, 0.5f, t.light ? t.accentDark : t.accentLight);
        if (chosen) {
            Shapes.fillRound(c, r.right() - 20, foot + 1, 12, 12, 6, t.accent);
            c.icon(Icons.CHECK, r.right() - 18, foot + 3, 8, t.onAccent);
        }
    }

    private void centred(Canvas c, TextMetrics m, String text, TextStyle style, int y, int color) {
        c.text(text, style, panel.x() + (panel.w() - m.width(text, style)) / 2, y, color, false);
    }
}
