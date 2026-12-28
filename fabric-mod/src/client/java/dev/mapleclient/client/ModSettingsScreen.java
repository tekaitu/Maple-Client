package dev.mapleclient.client;

import dev.mapleclient.client.render.McCanvas;

import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.hud.HudElement;
import dev.mapleclient.client.ui.ColorField;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.client.ui.MapleButton;
import dev.mapleclient.client.ui.MapleModal;
import dev.mapleclient.client.ui.MapleScreen;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.ui.Gfx;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The settings page of one feature: its own options (toggles, choices, sliders), a live preview for HUD elements, and
 * Edit position / Reset. Options whose dependency is not met are shown disabled. Fully usable with the keyboard
 * (Up/Down select, Left/Right or Enter change).
 */
public final class ModSettingsScreen extends MapleScreen {
    private static final int HEADER_H = 16, ROW_H = 24, PREVIEW_W = 150;

    private record Row(String header, Setting setting) { }

    private final MapleMod mod;
    private final List<Setting> settings;
    private final List<Row> rows = new ArrayList<>();
    private int px, py, pw, ph, listX, listTop, listBottom, listRight, previewX, previewY, previewH;
    private boolean wide;
    private int scroll, selected = -1;
    private Setting dragging;
    private final MapleModal.ConfirmDialog resetModal = new MapleModal.ConfirmDialog();

    public ModSettingsScreen(Screen parent, MapleMod mod) {
        super(Component.literal(mod.name() + " settings"), parent);
        this.mod = mod;
        this.settings = mod.settings();
        String group = null;
        for (Setting s : settings) {
            if (!s.group().equals(group)) { group = s.group(); rows.add(new Row(group, null)); }
            rows.add(new Row(null, s));
        }
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).setting() != null) { selected = i; break; }
    }

    @Override protected void init() {
        pw = Math.min(width - 16, 500);
        ph = Math.min(height - 16, 320);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        listX = px + 18;
        previewX = px + pw - 18 - PREVIEW_W;
        previewY = py + 56;
        int buttonsTop = py + ph - 18 - 20 * 3 - 8;
        previewH = Math.min(120, buttonsTop - 16 - previewY);
        wide = pw >= 400 && (mod instanceof HudElement || mod instanceof dev.mapleclient.core.pvp.CrosshairMod) && previewH >= 40;
        listRight = wide ? previewX - 14 : px + pw - 18;
        listTop = py + 56;
        int btnH = 20;
        if (wide) {
            int bx = previewX;
            int y = py + ph - 18 - btnH;
            addRenderableWidget(MapleButton.primary(bx, y, PREVIEW_W, btnH, Component.literal("Back"), b -> onClose()));
            addRenderableWidget(MapleButton.of(bx, y - btnH - 4, PREVIEW_W, btnH, Component.literal("Reset to defaults"), b -> promptReset()));
            if (mod instanceof HudElement) addRenderableWidget(MapleButton.of(bx, y - (btnH + 4) * 2, PREVIEW_W, btnH, Component.literal("Edit position"), b -> minecraft.setScreen(new HudEditorScreen(this, mod.id()))));
            listBottom = py + ph - 18;
        } else {
            int y = py + ph - 14 - btnH;
            boolean hud = mod instanceof HudElement;
            int n = hud ? 3 : 2, gap = 4, w = (pw - 36 - gap * (n - 1)) / n, x = px + 18;
            if (hud) { addRenderableWidget(MapleButton.of(x, y, w, btnH, Component.literal("Position"), b -> minecraft.setScreen(new HudEditorScreen(this, mod.id())))); x += w + gap; }
            addRenderableWidget(MapleButton.of(x, y, w, btnH, Component.literal("Reset"), b -> promptReset())); x += w + gap;
            addRenderableWidget(MapleButton.primary(x, y, w, btnH, Component.literal("Back"), b -> onClose()));
            listBottom = y - 8;
        }
        scroll = Math.max(0, Math.min(scroll, maxScroll()));
    }

    private void promptReset() {
        resetModal.open(
            "Reset " + mod.name(),
            "Restore all settings for " + mod.name() + " to their defaults?",
            "Reset",
            "Cancel",
            Icons.SETTINGS,
            this::reset
        );
    }

    private void reset() { ModSettings.reset(config(), mod.id(), settings); }

    private int rowHeight(Row r) { return r.setting() == null ? HEADER_H : ROW_H; }
    private int contentHeight() { int h = 0; for (Row r : rows) h += rowHeight(r); return h; }
    private int maxScroll() { return Math.max(0, contentHeight() - (listBottom - 14 - listTop)); }
    private int rowTop(int index) { int y = listTop - scroll; for (int i = 0; i < index; i++) y += rowHeight(rows.get(i)); return y; }
    private int viewBottom() { return listBottom - 14; }

    private String value(Setting s) { return ModSettings.get(config(), mod.id(), settings, s.key()); }
    private boolean active(Setting s) { return ModSettings.active(config(), mod.id(), settings, s); }
    private void set(Setting s, String v) { ModSettings.set(config(), mod.id(), s, v); }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        dev.mapleclient.client.ui.MaplePanel.floating(g, px, py, pw, ph, 16, t);
        int accentInk = t.light ? t.accent : t.accentLight;
        Gfx.fillRound(g, px + 1, py + 1, pw - 2, 46, 15, t.headerFill);
        MapleUi.headingText(g, font, mod.name().toUpperCase(java.util.Locale.ROOT), px + 18, py + 15, accentInk);
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, mod.description(), pw - 36), px + 18, py + 31, t.muted, false);
        dev.mapleclient.client.ui.MaplePanel.divider(g, px + 18, py + 46, pw - 36, t);

        McCanvas.of(g).pushClip(listX - 4, listTop, (listRight + 4) - (listX - 4), (viewBottom()) - (listTop));
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            int y = rowTop(i);
            if (y + rowHeight(r) < listTop || y > viewBottom()) continue;
            if (r.setting() == null) {
                Gfx.fillRound(g, listX - 2, y + 4, 2, 8, 1, t.accent);
                MapleUi.smallText(g, font, r.header().toUpperCase(java.util.Locale.ROOT), listX + 4, y + 5, accentInk, false);
            } else {
                drawRow(g, r.setting(), y, i == selected, mx, my, t);
            }
        }
        McCanvas.of(g).popClip();
        if (maxScroll() > 0) MapleUi.scrollbar(g, listRight + 6, listTop, viewBottom() - listTop, scroll / (float) maxScroll(), (viewBottom() - listTop) / (float) contentHeight(), t);

        Setting hintFor = hoveredSetting(mx, my);
        if (hintFor == null && selected >= 0) hintFor = rows.get(selected).setting();
        if (hintFor != null) MapleUi.smallText(g, font, MapleUi.fitSmall(font, hintFor.hint(), listRight - listX), listX, listBottom - 10, t.muted, false);
        if (wide) drawPreview(g, t);
    }

    @Override protected void drawOverlay(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        if (resetModal.isOpen()) {
            resetModal.render(g, font, width, height, mx, my, t);
        }
    }

    private void drawRow(GuiGraphics g, Setting s, int y, boolean sel, int mx, int my, MapleTheme t) {
        boolean active = active(s);
        boolean hover = mx >= listX - 4 && mx < listRight + 4 && my >= y && my < y + ROW_H && my >= listTop && my < viewBottom();
        int w = listRight - listX + 8;
        int accentInk = t.light ? t.accent : t.accentLight;
        dev.mapleclient.client.ui.MaplePanel.card(g, listX - 4, y + 1, w, ROW_H - 2, 6,
            sel ? t.cardSelected : (hover ? t.cardHover : t.cardFill),
            sel ? accentInk : (hover ? t.elevatedBorder : t.border),
            sel ? accentInk : 0);
        int textColor = active ? t.text : Gfx.scaleAlpha(t.muted, 0.6f);
        MapleUi.text(g, font, MapleUi.fitBody(font, s.label(), listRight - listX - 110), listX + 4, y + (ROW_H - MapleUi.LINE) / 2, textColor, false);
        String v = value(s);
        int cy = y + ROW_H / 2;
        switch (s.kind()) {
            case TOGGLE -> {
                boolean on = v.equals("true");
                dev.mapleclient.client.ui.MapleToggle.draw(g, listRight - dev.mapleclient.client.ui.MapleComponentKit.SWITCH_WIDTH - 4,
                    cy - dev.mapleclient.client.ui.MapleComponentKit.SWITCH_HEIGHT / 2, on, on ? 1f : 0f, active, t);
            }
            case CHOICE, TEXT -> {
                int pillW = 92, x = listRight - pillW - 2;
                boolean pillHover = active && mx >= x && mx < x + pillW && my >= cy - 9 && my < cy + 9;
                dev.mapleclient.client.ui.MapleDropdown.drawTrigger(g, font, x, cy, pillW, s.display(v), false, pillHover, active, t);
            }
            case COLOR -> {
                int fw = 92, fx = listRight - fw - 2;
                ColorField.draw(g, font, v, fx, cy, fw, mx >= fx && mx < fx + fw && my >= cy - 9 && my < cy + 9, t, active);
            }
            case SLIDER -> {
                int track = 70, label = 34, x = listRight - label - track - 8;
                boolean grab = dragging == s || (active && hover && mx >= x - 6 && mx <= x + track + 6);
                dev.mapleclient.client.ui.MapleSlider.draw(g, font, x, cy, track, s.fraction(v), s.display(v), listRight - 2, active, grab, false, textColor, t);
            }
        }
    }

    private void drawPreview(GuiGraphics g, MapleTheme t) {
        Gfx.fillRound(g, previewX, previewY, PREVIEW_W, previewH, 8, t.panel);
        McCanvas.of(g).pushClip(previewX + 1, previewY + 1, (previewX + PREVIEW_W - 1) - (previewX + 1), (previewY + previewH - 1) - (previewY + 1));
        if (mod instanceof dev.mapleclient.core.pvp.CrosshairMod) { McCanvas.of(g).popClip(); drawCrosshairPreview(g, t); return; }
        // A checker backdrop so a transparent or low-opacity background is visible as such.
        int alt = t.light ? 0xFFE6DFD2 : 0xFF141414;
        for (int cy = 0; cy < previewH; cy += 10) for (int cx = 0; cx < PREVIEW_W; cx += 10) {
            if (((cx / 10) + (cy / 10)) % 2 == 0) McCanvas.of(g).fill(previewX + cx, previewY + cy, previewX + cx + 10, previewY + cy + 10, alt);
        }
        HudElement e = (HudElement) mod;
        // Shrink the preview (never the real element) when a large scale would not fit the card.
        float fit = Math.min(1f, Math.min((PREVIEW_W - 12f) / e.width(), (previewH - 12f) / e.height()));
        float cx = previewX + PREVIEW_W / 2f, cy = previewY + previewH / 2f;
        dev.mapleclient.core.render.Canvas canvas = dev.mapleclient.client.render.McCanvas.of(g);
        canvas.pushTransform(cx, cy, fit);
        e.render(canvas, -e.width() / 2, -e.height() / 2, 0, dev.mapleclient.client.mod.ClientModContext.INSTANCE);
        canvas.popTransform();
        McCanvas.of(g).popClip();
        Gfx.strokeRound(g, previewX, previewY, PREVIEW_W, previewH, 8, 0.5f, t.border);
        MapleUi.centeredSmall(g, font, "Preview", previewX + PREVIEW_W / 2, previewY + previewH + 4, t.muted);
    }

    /** The crosshair at its real size over a light and a dark half, so its colour, outline and opacity can be judged as in a game. */
    private void drawCrosshairPreview(GuiGraphics g, MapleTheme t) {
        var canvas = McCanvas.of(g);
        int half = PREVIEW_W / 2;
        canvas.fill(previewX + 1, previewY + 1, previewX + half, previewY + previewH - 1, 0xFF9CC4E4);
        canvas.fill(previewX + half, previewY + 1, previewX + PREVIEW_W - 1, previewY + previewH - 1, 0xFF3F6B2E);
        var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
        for (int cx : new int[] {previewX + half / 2, previewX + half + half / 2}) {
            if (dev.mapleclient.core.pvp.CrosshairMod.isNative(cfg)) dev.mapleclient.client.mod.PvpHooks.drawNativePreview(g, cx, previewY + previewH / 2);
            else dev.mapleclient.core.pvp.CrosshairMod.draw(canvas, cx, previewY + previewH / 2, cfg);
        }
        Gfx.strokeRound(g, previewX, previewY, PREVIEW_W, previewH, 8, 0.5f, t.border);
        MapleUi.centeredSmall(g, font, "Preview", previewX + PREVIEW_W / 2, previewY + previewH + 4, t.muted);
    }

    // ---- input -------------------------------------------------------------------------------------------------------

    private int rowAt(double mx, double my) {
        if (mx < listX - 4 || mx >= listRight + 4 || my < listTop || my >= viewBottom()) return -1;
        for (int i = 0; i < rows.size(); i++) { int y = rowTop(i); if (my >= y && my < y + rowHeight(rows.get(i))) return i; }
        return -1;
    }

    private Setting hoveredSetting(int mx, int my) { int i = rowAt(mx, my); return i < 0 ? null : rows.get(i).setting(); }

    @Override protected boolean onMouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (resetModal.isOpen()) return resetModal.mouseClicked(event.x(), event.y(), event.button());
        if (super.onMouseClicked(event, doubleClick)) return true;
        int i = rowAt(event.x(), event.y());
        if (i < 0 || rows.get(i).setting() == null) return false;
        Setting s = rows.get(i).setting();
        selected = i;
        if (!active(s)) return true;
        if (s.kind() == Setting.Kind.SLIDER) {
            dragging = s;
            slideTo(s, event.x());
        } else if (s.kind() == Setting.Kind.COLOR) {
            minecraft.setScreen(new ColorPickerScreen(this, s.label(), value(s), s.defaultValue(), hexValue -> set(s, hexValue)));
        } else if (s.kind() == Setting.Kind.TEXT) {
            minecraft.setScreen(ValueEntryScreen.text(this, s, value(s), v -> set(s, v)));
        } else {
            set(s, s.step(value(s), event.button() == 1 ? -1 : 1));
        }
        return true;
    }

    private void slideTo(Setting s, double mouseX) {
        int track = 70, label = 34, x = listRight - label - track - 8;
        set(s, s.fromFraction((mouseX - x) / track));
    }

    @Override protected boolean onMouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (resetModal.isOpen()) return true;
        if (dragging != null) { slideTo(dragging, event.x()); return true; }
        return super.onMouseDragged(event, dx, dy);
    }

    @Override protected boolean onMouseReleased(MouseButtonEvent event) { dragging = null; return super.onMouseReleased(event); }

    @Override protected boolean onMouseScrolled(double x, double y, double h, double v) {
        if (resetModal.isOpen()) return true;
        if (x < listRight + 8) { scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) (v * ROW_H))); return true; }
        return super.onMouseScrolled(x, y, h, v);
    }

    @Override protected boolean onKeyPressed(KeyEvent event) {
        if (resetModal.isOpen()) return resetModal.keyPressed(event.key());
        int key = event.key();
        if (key == Keys.UP || key == Keys.DOWN) { moveSelection(key == Keys.UP ? -1 : 1); return true; }
        if (selected >= 0 && rows.get(selected).setting() != null) {
            Setting s = rows.get(selected).setting();
            if (active(s) && (key == Keys.LEFT || key == Keys.RIGHT || key == Keys.ENTER || key == Keys.SPACE)) {
                set(s, s.step(value(s), key == Keys.LEFT ? -1 : 1));
                return true;
            }
        }
        return super.onKeyPressed(event);
    }

    private void moveSelection(int dir) {
        int i = selected;
        do { i += dir; } while (i >= 0 && i < rows.size() && rows.get(i).setting() == null);
        if (i < 0 || i >= rows.size()) return;
        selected = i;
        int top = rowTop(i);
        if (top < listTop) scroll = Math.max(0, scroll - (listTop - top));
        else if (top + ROW_H > viewBottom()) scroll = Math.min(maxScroll(), scroll + (top + ROW_H - viewBottom()));
    }
}
