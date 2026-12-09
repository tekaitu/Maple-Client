package dev.cirrus.client.ui;

import dev.cirrus.client.render.McCanvas;

import dev.cirrus.core.input.Keys;
import dev.cirrus.core.theme.CirrusTheme;
import dev.cirrus.core.config.CirrusConfig;
import dev.cirrus.core.module.CirrusMod;
import dev.cirrus.core.settings.ModSettings;
import dev.cirrus.core.settings.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;

/**
 * The scrollable list of one module's settings (toggles, choices, sliders), grouped under headers. It is a component, not a screen:
 * the Click GUI pane and the standalone settings screen both place it in a rectangle. In narrow rectangles each row stacks its
 * label above its control. Options whose dependency is not met are shown disabled.
 */
public final class SettingsPanel {
    private static final int HEADER_H = 16, ROW_WIDE = 24, ROW_STACKED = 34;

    private record Row(String header, Setting setting) { }

    private final String modId;
    private final List<Setting> settings;
    private final List<Row> rows = new ArrayList<>();
    private int x, y, w, h, scroll, selected = -1;
    private boolean stacked;
    private Setting dragging;

    public SettingsPanel(CirrusMod mod) { this(mod.id(), mod.settings()); }

    /** A settings list that is not a module (the Appearance page): {@code id} is the key prefix, as in {@code mod.<id>.<key>}. */
    public SettingsPanel(String id, List<Setting> settings) {
        this.modId = id;
        this.settings = settings;
        String group = null;
        for (Setting s : settings) {
            if (!s.group().equals(group)) { group = s.group(); rows.add(new Row(group, null)); }
            rows.add(new Row(null, s));
        }
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).setting() != null) { selected = i; break; }
    }

    public boolean isEmpty() { return settings.isEmpty(); }
    private static Font font() { return Minecraft.getInstance().font; }
    private static CirrusConfig config() { return CirrusConfig.get(Minecraft.getInstance().gameDirectory.toPath()); }

    public void layout(int x, int y, int w, int h, boolean stacked) {
        this.x = x; this.y = y; this.w = w; this.h = h; this.stacked = stacked;
        scroll = Math.max(0, Math.min(scroll, maxScroll()));
    }

    public boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    private int rowH() { return stacked ? ROW_STACKED : ROW_WIDE; }
    private int rowHeight(Row r) { return r.setting() == null ? HEADER_H : rowHeightOf(r.setting()); }
    /** Switches keep the label and the control on one line even in a narrow panel; the other controls get a second line there. */
    private boolean oneLine(Setting s) { return !stacked || s.kind() == Setting.Kind.TOGGLE; }
    private int rowHeightOf(Setting s) { return oneLine(s) ? ROW_WIDE : ROW_STACKED; }
    private int contentHeight() { int t = 0; for (Row r : rows) t += rowHeight(r); return t; }
    private int maxScroll() { return Math.max(0, contentHeight() - h); }
    private int rowTop(int index) { int top = y - scroll; for (int i = 0; i < index; i++) top += rowHeight(rows.get(i)); return top; }
    private int right() { return x + w - (maxScroll() > 0 ? 8 : 0); }

    private String value(Setting s) { return ModSettings.get(config(), modId, settings, s.key()); }
    private boolean active(Setting s) { return ModSettings.active(config(), modId, settings, s); }
    private void set(Setting s, String v) { ModSettings.set(config(), modId, s, v); }
    public void reset() { ModSettings.reset(config(), modId, settings); }

    // ---- slider geometry (shared by drawing and input) --------------------------------------------------------------

    private int trackX() { return stacked ? x : right() - 34 - 8 - 70; }
    private int trackW() { return stacked ? Math.max(20, right() - x - 40) : 70; }

    // ---- per-option reset and typed values ---------------------------------------------------------------------------

    private static final int RESET = 9;

    private int resetX(Font font, String fittedLabel) { return x + 4 + CirrusUi.bodyWidth(font, fittedLabel) + 6; }

    /** A modified option shows a small reset mark after its label when there is room for it. */
    private boolean resetVisible(Font font, Setting s, String value, String fittedLabel) {
        if (value.equals(s.defaultValue()) || !active(s)) return false;
        int limit = !stacked ? right() - 124 : (s.kind() == Setting.Kind.TOGGLE ? right() - 34 : right() - 6);
        return resetX(font, fittedLabel) + RESET <= limit;
    }

    private boolean overReset(Font font, Setting s, int rowIndex, double mx, double my) {
        String v = value(s);
        int rh = rowHeightOf(s), top = rowTop(rowIndex);
        String fitted = CirrusUi.fitBody(font, s.label(), labelMax(s));
        if (!resetVisible(font, s, v, fitted)) return false;
        int labelY = oneLine(s) ? top + (rh - CirrusUi.LINE) / 2 : top + 4;
        int rx = resetX(font, fitted), ry = labelY + (CirrusUi.LINE - RESET) / 2;
        return mx >= rx - 2 && mx < rx + RESET + 2 && my >= ry - 2 && my < ry + RESET + 2;
    }

    /** True when the pointer is on a slider's value text (its right edge), which opens the typed-value dialog. */
    private int labelMax(Setting s) {
        if (!stacked) return right() - x - 126;
        return s.kind() == Setting.Kind.TOGGLE ? right() - x - 40 : right() - x - 8;
    }

    private boolean overSliderValue(Setting s, int rowIndex, double mx, double my) {
        if (s.kind() != Setting.Kind.SLIDER) return false;
        int rh = rowHeightOf(s), top = rowTop(rowIndex), cy = oneLine(s) ? top + rh / 2 : top + rh - 10;
        return mx >= right() - 36 && mx < right() && my >= cy - 8 && my < cy + 8;
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    /** Eased 0..1 position of each toggle so switching slides instead of jumping. */
    private final java.util.Map<String, Float> toggleAnim = new java.util.HashMap<>();
    private long lastAnimNanos;

    private float toggleProgress(String key, boolean on) {
        float target = on ? 1f : 0f;
        Float cur = toggleAnim.get(key);
        if (cur == null) { toggleAnim.put(key, target); return target; }
        long now = System.nanoTime();
        float dt = lastAnimNanos == 0 ? 0f : Math.min(0.1f, (now - lastAnimNanos) / 1e9f);
        if (dt > 0f && cur != target) {
            float step = dt / 0.12f; // about 120 ms end to end
            cur = cur < target ? Math.min(target, cur + step) : Math.max(target, cur - step);
            toggleAnim.put(key, cur);
        }
        return cur * cur * (3f - 2f * cur); // smoothstep
    }

    public void render(GuiGraphics g, int mx, int my, CirrusTheme t, boolean focused) {
        Font font = font();
        McCanvas.of(g).pushClip(x - 2, y, (x + w + 2) - (x - 2), (y + h) - (y));
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            int top = rowTop(i);
            if (top + rowHeight(r) < y || top > y + h) continue;
            if (r.setting() == null) CirrusUi.smallText(g, font, r.header().toUpperCase(java.util.Locale.ROOT), x + 2, top + 5, t.muted, false);
            else drawRow(g, font, r.setting(), top, focused && i == selected, mx, my, t);
        }
        McCanvas.of(g).popClip();
        lastAnimNanos = System.nanoTime();
        if (maxScroll() > 0) CirrusUi.scrollbar(g, x + w - 3, y, h, scroll / (float) maxScroll(), h / (float) contentHeight(), t);
    }

    private void drawRow(GuiGraphics g, Font font, Setting s, int top, boolean sel, int mx, int my, CirrusTheme t) {
        boolean active = active(s);
        int rh = rowHeightOf(s), r = right();
        boolean hover = mx >= x && mx < r && my >= top && my < top + rh && my >= y && my < y + h;
        if (sel || hover) Gfx.fillRound(g, x, top + 1, r - x, rh - 2, 6, sel ? Look.SURFACE_HOVER : Look.SURFACE);
        int textColor = active ? t.text : Gfx.scaleAlpha(t.muted, 0.6f);
        String v = value(s);
        int cy = oneLine(s) ? top + rh / 2 : top + rh - 10;
        int labelY = oneLine(s) ? top + (rh - CirrusUi.LINE) / 2 : top + 4;
        String fittedLabel = CirrusUi.fitBody(font, s.label(), labelMax(s));
        CirrusUi.text(g, font, fittedLabel, x + 4, labelY, textColor, false);
        if (resetVisible(font, s, v, fittedLabel)) {
            int rx = resetX(font, fittedLabel), ry = labelY + (CirrusUi.LINE - RESET) / 2;
            boolean overReset = mx >= rx - 2 && mx < rx + RESET + 2 && my >= ry - 2 && my < ry + RESET + 2;
            Glyphs.draw(g, dev.cirrus.core.render.Icons.REFRESH, rx, ry, RESET, overReset ? t.accentLight : Gfx.scaleAlpha(t.muted, hover || sel ? 0.95f : 0.55f));
        }
        switch (s.kind()) {
            case TOGGLE -> {
                boolean on = v.equals("true");
                CirrusUi.toggle(g, r - 28, cy - 6, on, toggleProgress(s.key(), on), t);
                if (!active) Gfx.fillRound(g, r - 28, cy - 6, 24, 12, 6, Gfx.withAlpha(0xFF000000, 150));
            }
            case CHOICE -> {
                int pillW = stacked ? r - x - 8 : 92, px = r - pillW - 4;
                Gfx.fillRound(g, px, cy - 9, pillW, 18, 5, active ? t.surface : Gfx.scaleAlpha(t.surface, 0.5f));
                Gfx.strokeRound(g, px, cy - 9, pillW, 18, 5, 0.5f, t.border);
                CirrusUi.centered(g, font, CirrusUi.fitBody(font, s.display(v), pillW - 8), px + pillW / 2, cy - CirrusUi.LINE / 2, textColor);
            }
            case COLOR -> {
                int fw = stacked ? r - x - 8 : 92, fx = r - fw - 4;
                ColorField.draw(g, font, v, fx, cy, fw, mx >= fx && mx < fx + fw && my >= cy - 9 && my < cy + 9, t, active);
            }
            case SLIDER -> {
                int tx = trackX() + (stacked ? 4 : 0), tw = trackW();
                double f = s.fraction(v);
                Gfx.fillRound(g, tx, cy - 2, tw, 4, 2, active ? Gfx.scaleAlpha(t.border, 0.9f) : Gfx.scaleAlpha(t.border, 0.4f));
                Gfx.fillRound(g, tx, cy - 2, Math.max(3, (float) (tw * f)), 4, 2, active ? t.accent : Gfx.scaleAlpha(t.accent, 0.4f));
                boolean grab = dragging == s || (active && hover && mx >= tx - 6 && mx <= tx + tw + 6);
                float kr = grab ? 5.5f : 4.5f; // the knob swells a little under the pointer
                float kcx = tx + (float) (tw * f);
                if (active) Gfx.fillRound(g, kcx - kr - 1, cy - kr - 1, 2 * kr + 2, 2 * kr + 2, kr + 1, Gfx.withAlpha(t.accent, grab ? 120 : 70));
                Gfx.fillRound(g, kcx - kr, cy - kr, 2 * kr, 2 * kr, kr, active ? 0xFFFFFFFF : Gfx.scaleAlpha(0xFFFFFFFF, 0.4f));
                String shown = s.display(v);
                CirrusUi.smallText(g, font, shown, r - CirrusUi.smallWidth(font, shown) - 4, cy - 4, textColor, false);
            }
        }
    }

    // ---- input -------------------------------------------------------------------------------------------------------

    private int rowAt(double mx, double my) {
        if (mx < x || mx >= x + w || my < y || my >= y + h) return -1;
        for (int i = 0; i < rows.size(); i++) { int top = rowTop(i); if (my >= top && my < top + rowHeight(rows.get(i))) return i; }
        return -1;
    }

    /** The setting under the pointer, or null. */
    public Setting hovered(double mx, double my) { int i = rowAt(mx, my); return i < 0 ? null : rows.get(i).setting(); }
    /** The keyboard-selected setting, or null. */
    public Setting selectedSetting() { return selected >= 0 ? rows.get(selected).setting() : null; }

    public boolean mouseClicked(double mx, double my, int button) {
        int i = rowAt(mx, my);
        if (i < 0 || rows.get(i).setting() == null) return false;
        Setting s = rows.get(i).setting();
        selected = i;
        if (!active(s)) return true;
        if (button == 0 && overReset(font(), s, i, mx, my)) { set(s, s.defaultValue()); return true; }
        if (button == 0 && overSliderValue(s, i, mx, my)) {
            Minecraft mc = Minecraft.getInstance();
            mc.setScreen(new dev.cirrus.client.ValueEntryScreen(mc.screen, s.label(), value(s), s.defaultValue(), s.min(), s.max(), s.unit(), v -> set(s, v)));
            return true;
        }
        if (s.kind() == Setting.Kind.SLIDER) { dragging = s; slideTo(s, mx); }
        else if (s.kind() == Setting.Kind.COLOR) {
            Minecraft mc = Minecraft.getInstance();
            mc.setScreen(new dev.cirrus.client.ColorPickerScreen(mc.screen, s.label(), value(s), s.defaultValue(), hexValue -> set(s, hexValue)));
        }
        else set(s, s.step(value(s), button == 1 ? -1 : 1));
        return true;
    }

    private void slideTo(Setting s, double mouseX) { set(s, s.fromFraction((mouseX - (trackX() + (stacked ? 4 : 0))) / trackW())); }

    public boolean mouseDragged(double mx) { if (dragging == null) return false; slideTo(dragging, mx); return true; }
    public void mouseReleased() { dragging = null; }

    public boolean mouseScrolled(double mx, double my, double v) {
        if (!contains(mx, my) || maxScroll() == 0) return false;
        scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) (v * rowH())));
        return true;
    }

    public boolean keyPressed(int key) {
        if (key == Keys.UP || key == Keys.DOWN) { moveSelection(key == Keys.UP ? -1 : 1); return true; }
        Setting s = selectedSetting();
        if (s != null && active(s) && (key == Keys.LEFT || key == Keys.RIGHT || key == Keys.ENTER || key == Keys.SPACE)) {
            set(s, s.step(value(s), key == Keys.LEFT ? -1 : 1));
            return true;
        }
        return false;
    }

    private void moveSelection(int dir) {
        int i = selected;
        do { i += dir; } while (i >= 0 && i < rows.size() && rows.get(i).setting() == null);
        if (i < 0 || i >= rows.size()) return;
        selected = i;
        int top = rowTop(i);
        if (top < y) scroll = Math.max(0, scroll - (y - top));
        else if (top + rowHeight(rows.get(i)) > y + h) scroll = Math.min(maxScroll(), scroll + (top + rowHeight(rows.get(i)) - (y + h)));
    }
}
