package dev.mapleclient.client.ui;

import dev.mapleclient.client.render.McCanvas;

import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;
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
    private final MapleMod mod;
    private final List<Setting> settings;
    private final List<Row> rows = new ArrayList<>();
    private int x, y, w, h, scroll, selected = -1;
    private boolean stacked;
    private Setting dragging;

    public SettingsPanel(MapleMod mod) { this(mod, mod.id(), mod.settings()); }

    /** A settings list that is not a module (the Appearance page): {@code id} is the key prefix, as in {@code mod.<id>.<key>}. */
    public SettingsPanel(String id, List<Setting> settings) { this(null, id, settings); }

    private SettingsPanel(MapleMod mod, String id, List<Setting> settings) {
        this.mod = mod;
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
    private static MapleConfig config() { return MapleConfig.get(Minecraft.getInstance().gameDirectory.toPath()); }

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

    private int resetX(Font font, String fittedLabel) { return x + 4 + MapleUi.bodyWidth(font, fittedLabel) + 6; }

    /** A modified option shows a small reset mark after its label when there is room for it. */
    private boolean resetVisible(Font font, Setting s, String value, String fittedLabel) {
        if (value.equals(s.defaultValue()) || !active(s)) return false;
        int limit = !stacked ? right() - 124 : (s.kind() == Setting.Kind.TOGGLE ? right() - 34 : right() - 6);
        return resetX(font, fittedLabel) + RESET <= limit;
    }

    private boolean overReset(Font font, Setting s, int rowIndex, double mx, double my) {
        String v = value(s);
        int rh = rowHeightOf(s), top = rowTop(rowIndex);
        String fitted = MapleUi.fitBody(font, s.label(), labelMax(s));
        if (!resetVisible(font, s, v, fitted)) return false;
        int labelY = oneLine(s) ? top + (rh - MapleUi.LINE) / 2 : top + 4;
        int rx = resetX(font, fitted), ry = labelY + (MapleUi.LINE - RESET) / 2;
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

    public void render(GuiGraphics g, int mx, int my, MapleTheme t, boolean focused) {
        Font font = font();
        McCanvas.of(g).pushClip(x - 2, y, (x + w + 2) - (x - 2), (y + h) - (y));
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            int top = rowTop(i);
            if (top + rowHeight(r) < y || top > y + h) continue;
            if (r.setting() == null) {
                Gfx.fillRound(g, x + 1, top + 4, 2, 8, 1, t.accent);
                MapleUi.smallText(g, font, r.header().toUpperCase(java.util.Locale.ROOT), x + 7, top + 5, t.light ? t.accent : t.accentLight, false);
            } else {
                drawRow(g, font, r.setting(), top, focused && i == selected, mx, my, t);
            }
        }
        McCanvas.of(g).popClip();
        if (dd != null) drawDropdown(g, font, mx, my, t);
        lastAnimNanos = System.nanoTime();
        if (maxScroll() > 0) MapleUi.scrollbar(g, x + w - 3, y, h, scroll / (float) maxScroll(), h / (float) contentHeight(), t);
    }

    private void drawRow(GuiGraphics g, Font font, Setting s, int top, boolean sel, int mx, int my, MapleTheme t) {
        boolean active = active(s);
        int rh = rowHeightOf(s), r = right();
        boolean hover = mx >= x && mx < r && my >= top && my < top + rh && my >= y && my < y + h;
        Gfx.fillRound(g, x, top + 1, r - x, rh - 2, 6, sel || hover ? t.cardHover : t.cardFill);
        if (sel) Gfx.strokeRound(g, x, top + 1, r - x, rh - 2, 6, 0.5f, Gfx.withAlpha(t.accent, 0x90));
        else if (hover) Gfx.strokeRound(g, x, top + 1, r - x, rh - 2, 6, 0.5f, t.border);
        int textColor = active ? t.text : Gfx.scaleAlpha(t.muted, 0.6f);
        String v = value(s);
        int cy = oneLine(s) ? top + rh / 2 : top + rh - 10;
        int labelY = oneLine(s) ? top + (rh - MapleUi.LINE) / 2 : top + 4;
        String fittedLabel = MapleUi.fitBody(font, s.label(), labelMax(s));
        MapleUi.text(g, font, fittedLabel, x + 6, labelY, textColor, false);
        if (resetVisible(font, s, v, fittedLabel)) {
            int rx = resetX(font, fittedLabel) + 2, ry = labelY + (MapleUi.LINE - RESET) / 2;
            boolean overReset = mx >= rx - 2 && mx < rx + RESET + 2 && my >= ry - 2 && my < ry + RESET + 2;
            Glyphs.draw(g, dev.mapleclient.core.render.Icons.REFRESH, rx, ry, RESET, overReset ? t.accentLight : Gfx.scaleAlpha(t.muted, hover || sel ? 0.95f : 0.55f));
        }
        switch (s.kind()) {
            case TOGGLE -> {
                boolean on = v.equals("true");
                MapleUi.toggle(g, r - 28, cy - 6, on, toggleProgress(s.key(), on), t);
                if (!active) Gfx.fillRound(g, r - 28, cy - 6, 24, 12, 6, Gfx.withAlpha(t.panel | 0xFF000000, 150));
            }
            case CHOICE -> {
                int pillW = stacked ? r - x - 8 : 92, px = r - pillW - 4;
                boolean isOpen = dd == s;
                Gfx.fillRound(g, px, cy - 9, pillW, 18, 5, active ? Look.FIELD : Gfx.scaleAlpha(t.surface, 0.5f));
                Gfx.strokeRound(g, px, cy - 9, pillW, 18, 5, 0.5f, isOpen ? (t.light ? t.accent : t.accentLight) : t.border);
                String shown = MapleUi.fitBody(font, previewText(s, v), pillW - 24);
                MapleUi.text(g, font, shown, px + 7, cy - MapleUi.LINE / 2, textColor, false);
                // A small arrow says the pill opens a list.
                var pose = g.pose();
                pose.pushMatrix();
                pose.translate(px + pillW - 10, cy);
                pose.rotate((float) (isOpen ? -Math.PI / 2 : Math.PI / 2));
                Glyphs.draw(g, dev.mapleclient.core.render.Icons.CHEVRON, -4, -4, 8, isOpen ? (t.light ? t.accent : t.accentLight) : (active ? t.muted : Gfx.scaleAlpha(t.muted, 0.5f)));
                pose.popMatrix();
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
                if (t.light && active) Gfx.strokeRound(g, kcx - kr, cy - kr, 2 * kr, 2 * kr, kr, 0.6f, t.accent);
                String shown = s.display(v);
                int vw = MapleUi.smallWidth(font, shown);
                boolean overVal = active && mx >= r - 36 && mx < r && my >= cy - 8 && my < cy + 8;
                Gfx.fillRound(g, r - vw - 9, cy - 6, vw + 7, 12, 4, overVal ? t.surfaceHover : Look.FIELD);
                if (overVal) Gfx.strokeRound(g, r - vw - 9, cy - 6, vw + 7, 12, 4, 0.5f, t.light ? t.accent : t.accentLight);
                MapleUi.smallText(g, font, shown, r - vw - 5, cy - 4, textColor, false);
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
        if (dd != null) return clickDropdown(mx, my, button);
        int i = rowAt(mx, my);
        if (i < 0 || rows.get(i).setting() == null) return false;
        Setting s = rows.get(i).setting();
        selected = i;
        if (!active(s)) return true;
        if (button == 0 && overReset(font(), s, i, mx, my)) { set(s, s.defaultValue()); return true; }
        if (button == 0 && overSliderValue(s, i, mx, my)) {
            Minecraft mc = Minecraft.getInstance();
            mc.setScreen(new dev.mapleclient.client.ValueEntryScreen(mc.screen, s.label(), value(s), s.defaultValue(), s.min(), s.max(), s.unit(), v -> set(s, v)));
            return true;
        }
        if (s.kind() == Setting.Kind.SLIDER) { dragging = s; slideTo(s, mx); }
        else if (s.kind() == Setting.Kind.COLOR) {
            Minecraft mc = Minecraft.getInstance();
            mc.setScreen(new dev.mapleclient.client.ColorPickerScreen(mc.screen, s.label(), value(s), s.defaultValue(), hexValue -> set(s, hexValue)));
        }
        else openDropdown(s, i);
        return true;
    }

    private void slideTo(Setting s, double mouseX) { set(s, s.fromFraction((mouseX - (trackX() + (stacked ? 4 : 0))) / trackW())); }

    public boolean mouseDragged(double mx) { if (dragging == null) return false; slideTo(dragging, mx); return true; }
    public void mouseReleased() { dragging = null; }

    public boolean mouseScrolled(double mx, double my, double v) {
        if (dd != null) {
            int n = dd.choices().size();
            if (n > DD_MAX) ddScroll = Math.max(0, Math.min(n - DD_MAX, ddScroll - (int) Math.signum(v)));
            return true;
        }
        if (!contains(mx, my) || maxScroll() == 0) return false;
        scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) (v * rowH())));
        return true;
    }

    public boolean keyPressed(int key) {
        if (dd != null) {
            int n = dd.choices().size();
            if (key == Keys.UP || key == Keys.DOWN) { ddCursor = Math.floorMod(ddCursor + (key == Keys.UP ? -1 : 1), n); keepCursorVisible(); }
            else if (key == Keys.ENTER || key == Keys.SPACE) { set(dd, dd.choices().get(ddCursor)); closeDropdown(); }
            return true;
        }
        if (key == Keys.UP || key == Keys.DOWN) { moveSelection(key == Keys.UP ? -1 : 1); return true; }
        Setting s = selectedSetting();
        if (s != null && active(s) && s.kind() == Setting.Kind.CHOICE && (key == Keys.ENTER || key == Keys.SPACE)) { openDropdown(s, selected); return true; }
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

    // ---- the dropdown of a choice option: every choice shown as it will look ------------------------------------------------

    private static final int DD_ROW = 20, DD_MAX = 8, DD_MS = 130;
    private static SettingsPanel openOwner;
    private Setting dd;
    private int ddRow, ddScroll, ddCursor;
    private long ddOpenedAt;

    public boolean dropdownOpen() { return dd != null; }

    /** Closes whichever dropdown is open (Esc). True when one was. */
    public static boolean closeOpenDropdown() {
        if (openOwner == null) return false;
        openOwner.dd = null;
        openOwner = null;
        return true;
    }

    /** Screens send input here first: while a dropdown is open it takes every click, scroll and key. */
    public static boolean routeClick(double mx, double my, int button) { return openOwner != null && openOwner.clickDropdown(mx, my, button); }
    public static boolean routeScroll(double mx, double my, double v) { return openOwner != null && openOwner.mouseScrolled(mx, my, v); }
    public static boolean routeKey(int key) {
        if (openOwner == null) return false;
        if (key == 256) { closeOpenDropdown(); return true; }
        return openOwner.keyPressed(key);
    }

    /** Opens the dropdown of the named choice setting without a click (used by the in-game screenshot test). False when there is no such row. */
    public boolean openChoiceForTest(String key) {
        for (int i = 0; i < rows.size(); i++) {
            Setting s = rows.get(i).setting();
            if (s != null && s.key().equals(key) && s.kind() == Setting.Kind.CHOICE) { openDropdown(s, i); return true; }
        }
        return false;
    }

    private void closeDropdown() { dd = null; if (openOwner == this) openOwner = null; }

    private void openDropdown(Setting s, int rowIndex) {
        closeOpenDropdown();
        dd = s; ddRow = rowIndex; ddOpenedAt = System.nanoTime(); openOwner = this;
        ddCursor = Math.max(0, s.choices().indexOf(value(s)));
        ddScroll = 0;
        keepCursorVisible();
    }

    private void keepCursorVisible() {
        if (ddCursor < ddScroll) ddScroll = ddCursor;
        else if (ddCursor >= ddScroll + DD_MAX) ddScroll = ddCursor - DD_MAX + 1;
    }

    /** What a choice looks like in the list: its preview when the feature has one, otherwise its name. */
    private dev.mapleclient.core.settings.SettingPreview previewOf(Setting s, String choice) {
        dev.mapleclient.core.settings.SettingPreview p = mod == null ? null : mod.preview(s, choice);
        return p != null ? p : dev.mapleclient.core.settings.SettingPreview.of(s.display(choice));
    }

    private String previewText(Setting s, String choice) { return previewOf(s, choice).text; }

    private int[] pillRect(Setting s, int rowIndex) {
        int rh = rowHeightOf(s), top = rowTop(rowIndex), r = right();
        int cy = oneLine(s) ? top + rh / 2 : top + rh - 10;
        int pillW = stacked ? r - x - 8 : 92;
        return new int[] { r - pillW - 4, cy - 9, pillW, 18 };
    }

    /** The open list: x, y, width, height (full size, before it finishes unfolding). */
    private int[] ddRect() {
        Font font = font();
        int[] pill = pillRect(dd, ddRow);
        int widest = 0;
        for (String c : dd.choices()) widest = Math.max(widest, MapleUi.bodyWidth(font, previewText(dd, c)));
        int n = Math.min(dd.choices().size(), DD_MAX);
        int screenW = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        int screenH = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        int w = Math.min(Math.max(pill[2], widest + 30), Math.max(80, screenW - 8));
        int h = Math.min(n * DD_ROW + 8, Math.max(40, screenH - 8));
        int px = pill[0] + pill[2] - w, py = pill[1] + pill[3] + 2;
        if (py + h > screenH - 4 && pill[1] - h - 2 >= 4) py = pill[1] - h - 2;
        px = Math.max(4, Math.min(px, Math.max(4, screenW - w - 4)));
        py = Math.max(4, Math.min(py, Math.max(4, screenH - h - 4)));
        return new int[] { px, py, w, h };
    }

    private boolean clickDropdown(double mx, double my, int button) {
        int[] r = ddRect();
        if (button == 0 && mx >= r[0] && mx < r[0] + r[2] && my >= r[1] + 4 && my < r[1] + r[3] - 4) {
            int idx = ddScroll + (int) ((my - r[1] - 4) / DD_ROW);
            if (idx >= 0 && idx < dd.choices().size()) set(dd, dd.choices().get(idx));
        }
        closeDropdown();
        return true;
    }

    private void drawDropdown(GuiGraphics g, Font font, int mx, int my, MapleTheme t) {
        int[] r = ddRect();
        float p = Math.min(1f, (System.nanoTime() - ddOpenedAt) / (DD_MS * 1e6f));
        float e = 1f - (1f - p) * (1f - p) * (1f - p);            // ease out: opens quickly, settles softly
        int shownH = Math.max(1, Math.round(r[3] * (0.55f + 0.45f * e)));
        McCanvas.of(g).pushClip(r[0] - 2, r[1], r[2] + 4, shownH);
        MapleUi.popup(g, r[0], r[1], r[2], r[3], 7, t);
        String current = value(dd);
        int n = Math.min(dd.choices().size(), DD_MAX);
        for (int i = 0; i < n; i++) {
            int idx = ddScroll + i;
            String choice = dd.choices().get(idx);
            int ry = r[1] + 4 + i * DD_ROW;
            boolean hover = mx >= r[0] && mx < r[0] + r[2] && my >= ry && my < ry + DD_ROW;
            if (hover) ddCursor = idx;
            boolean cur = choice.equals(current);
            if (idx == ddCursor || cur) {
                int rowFill = cur ? Gfx.mix(t.cardHover, t.accentGlow, 0.4f) : t.cardHover;
                Gfx.fillRound(g, r[0] + 3, ry, r[2] - 6, DD_ROW - 2, 5, rowFill);
            }
            int accentTint = t.light ? t.accent : t.accentLight;
            if (cur) Gfx.fillRound(g, r[0] + 4, ry + 4, 2, DD_ROW - 10, 1, accentTint);
            drawPreview(g, font, previewOf(dd, choice), r[0] + 12, ry + (DD_ROW - 2 - MapleUi.LINE) / 2, cur ? t.text : Gfx.scaleAlpha(t.text, 0.85f), accentTint);
        }
        if (dd.choices().size() > DD_MAX) MapleUi.scrollbar(g, r[0] + r[2] - 4, r[1] + 4, n * DD_ROW, ddScroll / (float) (dd.choices().size() - DD_MAX), n / (float) dd.choices().size(), t);
        McCanvas.of(g).popClip();
    }

    /** The preview text with its accent part (the widget's name in the Maple style) in the accent colour. */
    private static void drawPreview(GuiGraphics g, Font font, dev.mapleclient.core.settings.SettingPreview pv, int px, int py, int color, int accent) {
        int at = pv.accent.isEmpty() ? -1 : pv.text.indexOf(pv.accent);
        if (at < 0) { MapleUi.text(g, font, pv.text, px, py, color, false); return; }
        String a = pv.text.substring(0, at), b = pv.text.substring(at + pv.accent.length());
        int cx = px;
        if (!a.isEmpty()) { MapleUi.text(g, font, a, cx, py, color, false); cx += MapleUi.bodyWidth(font, a); }
        MapleUi.text(g, font, pv.accent, cx, py, accent, false); cx += MapleUi.bodyWidth(font, pv.accent);
        if (!b.isEmpty()) MapleUi.text(g, font, b, cx, py, color, false);
    }
}
