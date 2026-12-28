package dev.mapleclient.core.ui;

import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.text.TextFit;
import dev.mapleclient.core.text.TextMetrics;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleDesignTokens;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.List;

/**
 * A panel in the middle of the screen with a title, and below it lines of text, fields with a label, and buttons. Where its parts are and
 * how they look, on every version; the version's own screen keeps its widgets, which it puts where this says.
 */
public final class Dialog {
    public static final int LINE = 11;
    private static final int PAD = 14, TITLE = 32, TITLE_LINE = 12, LABEL = 12, FIELD = 22, GAP = 8, BUTTON = 20, ROW = BUTTON + 4, BOTTOM = 12, MARGIN = 8;

    /** What a button is for. MAIN is what the player came to do, DANGER the same where something is lost. */
    public enum Role { MAIN, DANGER, OTHER }

    public final Rect panel;
    private final List<String> title;
    private final String[] labels;
    private final int buttons, lines, top;

    /** @param labels one for each field */
    public Dialog(int width, int height, String title, int lines, String[] labels, int buttons, TextMetrics m) {
        int least = height(lines, labels.length, buttons);
        this.title = TextFit.wrap(m, title, textWidth(width), least + TITLE_LINE <= height ? 2 : 1, TextStyle.HEADING);
        top = TITLE + Math.max(0, this.title.size() - 1) * TITLE_LINE;
        this.labels = labels;
        this.lines = lines;
        this.buttons = buttons;
        int w = panelWidth(width), h = least + top - TITLE;
        panel = new Rect((width - w) / 2, Math.max(2, (height - h) / 2), w, h);
    }

    /** The room for a line of text on a screen this wide. */
    public static int textWidth(int width) { return panelWidth(width) - 2 * PAD; }

    /** How many lines of text fit on a screen this high. */
    public static int maxLines(int height, int fields, int buttons) { return Math.max(1, (height - 2 * MARGIN - height(0, fields, buttons) - GAP) / LINE); }

    private static int panelWidth(int width) { return Math.min(300, width - 2 * MARGIN); }
    private static int height(int lines, int fields, int buttons) { return TITLE + textHeight(lines) + fields * (LABEL + FIELD + GAP) + rows(buttons) * ROW - 4 + BOTTOM; }
    private static int textHeight(int lines) { return lines == 0 ? 0 : lines * LINE + GAP; }
    /** The last two buttons share a row. */
    private static int rows(int buttons) { return Math.max(1, buttons - 1); }

    public int textX() { return panel.x() + PAD; }
    public int textY(int line) { return panel.y() + top + line * LINE; }

    public Rect field(int index) {
        return new Rect(textX(), panel.y() + top + textHeight(lines) + index * (LABEL + FIELD + GAP) + LABEL, panel.w() - 2 * PAD, FIELD);
    }

    /** From the top. Of the last two, the last one is at the right. */
    public Rect button(int index) {
        int row = Math.min(index, rows(buttons) - 1), w = panel.w() - 2 * PAD, x = textX();
        int y = panel.bottom() - BOTTOM + 4 - (rows(buttons) - row) * ROW;
        if (buttons < 2 || index < buttons - 2) return new Rect(x, y, w, BUTTON);
        int half = (w - 6) / 2;
        return new Rect(index == buttons - 1 ? x + w - half : x, y, half, BUTTON);
    }

    /** Everything but the lines of text, what is in the fields, and the buttons. {@code focused} is the field that is being typed in, or -1. */
    public void draw(Canvas c, TextMetrics m, int focused, MapleTheme t) {
        int x = panel.x(), y = panel.y(), w = panel.w(), h = panel.h(), r = MapleDesignTokens.RADIUS_DIALOG;
        Shapes.fillRound(c, x, y + 1, w, h, r, t.light ? 0x18000000 : 0x28000000);
        Shapes.fillRound(c, x, y, w, h, r, t.popup);
        if (t.glass) Buttons.sheen(c, x, y, w, h, r, 0x10);
        Shapes.strokeRound(c, x, y, w, h, r, 0.5f, t.elevatedBorder);
        for (int i = 0; i < title.size(); i++) c.text(title.get(i), TextStyle.HEADING, textX(), y + 13 + i * TITLE_LINE, t.text, false);
        int ink = t.light ? t.accent : t.accentLight;
        for (int i = 0; i < labels.length; i++) {
            Rect f = field(i);
            boolean on = i == focused;
            c.text(labels[i], TextStyle.SMALL, f.x(), f.y() - LABEL, t.muted, false);
            Shapes.fillRound(c, f.x(), f.y(), f.w(), f.h(), 6, on ? t.fieldHover : t.field);
            Shapes.strokeRound(c, f.x(), f.y(), f.w(), f.h(), 6, on ? 0.8f : 0.5f, on ? Colors.withAlpha(ink, 0xCC) : t.border);
        }
    }

    public static void button(Canvas c, TextMetrics m, int x, int y, int w, int h, String label, Role role, Buttons.State state, MapleTheme t) {
        Buttons.Ink ink = Buttons.paint(c, x, y, w, h, Math.min(MapleDesignTokens.RADIUS_CONTROL, h * 0.34f),
            role == Role.MAIN ? Buttons.Variant.PRIMARY : role == Role.DANGER ? Buttons.Variant.DANGER : Buttons.Variant.SECONDARY, state, t);
        Buttons.label(c, m, x, y, w, h, label, -1, false, ink);
    }
}
