package dev.mapleclient.client.ui;

import dev.mapleclient.client.render.McCanvas;


import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.layout.ClickGuiLayout;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.hud.HudElement;
import dev.mapleclient.client.mod.ModKeys;
import dev.mapleclient.core.settings.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;

/**
 * The settings pane of the Click GUI for one module: header and description, live preview (HUD elements), the enable switch,
 * the optional toggle key and the module's own settings. Everything for one module lives in this one pane.
 */
public final class ModPane {
    private static final int ROW = 22;
    private final MapleMod mod;
    private final Runnable editPosition, back;
    private final SettingsPanel settings;
    private int x, y, w, h;
    private boolean showBack, listening, focused;
    private List<String> descLines = List.of(), noteLines = List.of();
    private ClickGuiLayout.Rect backBtn, previewRect, enabledRow, keyRow, keyBtn, resetBtn, editBtn, settingsRect;
    private float progress = -1f;
    private boolean twoCol;
    private int dividerX;

    private final MapleModal.ConfirmDialog resetModal = new MapleModal.ConfirmDialog();

    public ModPane(MapleMod mod, Runnable editPosition, Runnable back) {
        this.mod = mod; this.editPosition = editPosition; this.back = back;
        this.settings = new SettingsPanel(mod);
    }

    public boolean isModalOpen() { return resetModal.isOpen(); }

    public MapleMod mod() { return mod; }
    public boolean isListening() { return listening; }
    /** See {@link SettingsPanel#openChoiceForTest}. */
    public boolean openChoiceForTest(String key) { return settings.openChoiceForTest(key); }
    public boolean focused() { return focused; }
    public void setFocused(boolean f) { focused = f; }
    public boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    private boolean hud() { return mod instanceof HudElement && mod.available(); }

    public void layout(Font font, int x, int y, int w, int h, boolean showBack) {
        this.x = x; this.y = y; this.w = w; this.h = h; this.showBack = showBack;
        int pad = 8, iw = w - pad * 2, cy = y + pad;
        // Wide panes put the settings list in its own column on the right; narrow ones stack everything.
        twoCol = iw >= 320 && mod.available() && !mod.settings().isEmpty();
        int lw = twoCol ? Math.min(190, iw * 42 / 100) : iw;
        int rx = x + pad + lw + 12, rw = iw - lw - 12;
        dividerX = rx - 6;
        backBtn = null; previewRect = null; enabledRow = null; keyRow = null; keyBtn = null; resetBtn = null; editBtn = null; settingsRect = null;
        if (showBack) { backBtn = new ClickGuiLayout.Rect(x + pad, cy, 52, 16); cy += 22; }
        cy += 28; // header: icon tile and title
        descLines = MapleUi.wrapSmall(font, mod.description(), lw, 3);
        cy += descLines.size() * 10 + 4;
        noteLines = mod.note().isEmpty() ? List.of() : MapleUi.wrapSmall(font, mod.note(), lw, 3);
        cy += noteLines.size() * 10 + (noteLines.isEmpty() ? 0 : 2);
        if (!mod.available()) return;
        boolean hasFooter = !settings.isEmpty() || hud();
        int footerH = hasFooter ? 28 : 0;
        int rowsH = (ROW + 2) * (ModKeys.supported(mod.id()) ? 2 : 1);
        if (hud() && (y + h - pad) - cy - footerH - rowsH >= 58) { previewRect = new ClickGuiLayout.Rect(x + pad, cy, lw, 52); cy += 58; }
        enabledRow = new ClickGuiLayout.Rect(x + pad, cy, lw, ROW); cy += ROW + 2;
        if (ModKeys.supported(mod.id())) {
            keyRow = new ClickGuiLayout.Rect(x + pad, cy, lw, ROW);
            int bw = Math.min(84, lw / 2);
            keyBtn = new ClickGuiLayout.Rect(x + pad + lw - bw - 4, cy + 2, bw, ROW - 4);
            cy += ROW + 2;
        }
        int by = y + h - pad - 20;
        if (hasFooter) {
            boolean both = hud() && !settings.isEmpty();
            int bw = both ? (lw - 4) / 2 : lw;
            int bx = x + pad;
            if (!settings.isEmpty()) { resetBtn = new ClickGuiLayout.Rect(bx, by, bw, 20); bx += bw + 4; }
            if (hud()) editBtn = new ClickGuiLayout.Rect(bx, by, bw, 20);
        }
        if (!settings.isEmpty()) {
            if (twoCol) settingsRect = new ClickGuiLayout.Rect(rx, y + pad, rw, h - pad * 2);
            else { int top = cy + 4, bottom = by - 6; settingsRect = new ClickGuiLayout.Rect(x + pad, top, iw, Math.max(0, bottom - top)); }
            settings.layout(settingsRect.x(), settingsRect.y(), settingsRect.w(), settingsRect.h(), settingsRect.w() < 230);
        }
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    public void render(GuiGraphics g, int mx, int my, float dt, MapleTheme t) {
        Font font = Minecraft.getInstance().font;
        MapleConfig cfg = MapleConfig.get(Minecraft.getInstance().gameDirectory.toPath());
        MapleUi.card(g, x, y, w, h, 8, t.cardSurface, t.border);
        boolean on = mod.enabled(cfg);
        if (progress < 0) progress = on ? 1f : 0f;
        progress = WalksyMotion.approach(progress, on ? 1f : 0f, 14f, dt, false);
        int pad = 8, cy = y + pad;
        if (backBtn != null) {
            boolean hover = backBtn.contains(mx, my);
            Gfx.fillRound(g, backBtn.x(), backBtn.y(), backBtn.w(), backBtn.h(), 5, hover ? t.cardHoverFill : t.subtleSurface);
            Gfx.strokeRound(g, backBtn.x(), backBtn.y(), backBtn.w(), backBtn.h(), 5, 0.5f, hover ? t.elevatedBorder : t.border);
            Glyphs.draw(g, Icons.BACK, backBtn.x() + 5, backBtn.y() + 2, 12, hover ? t.text : t.muted);
            MapleUi.smallText(g, font, "Back", backBtn.x() + 20, backBtn.y() + 4, hover ? t.text : t.muted, false);
            cy += 22;
        }
        int accentInk = t.light ? t.accent : t.accentLight;
        // header
        Gfx.fillRound(g, x + pad - 2, cy - 2, (twoCol ? dividerX - x - pad - 4 : w - pad * 2 + 4), 28, 7, t.headerFill);
        ModTile.draw(g, mod, on, x + pad, cy, 24);
        MapleUi.text(g, font, MapleUi.fitBody(font, mod.name(), w - pad * 2 - 34), x + pad + 30, cy + 2, t.text, false);
        int dotCol = mod.available() ? (on ? t.good : t.muted) : t.muted;
        Gfx.fillRound(g, x + pad + 30, cy + 16, 4, 4, 2, dotCol);
        String sub = mod.category().label + (mod.isCoreProtected() ? " · Always active" : (mod.available() ? (on ? " · Enabled" : " · Disabled") : " · " + mod.statusLabel()));
        int subColor = mod.available() && on ? accentInk : t.muted;
        int hdrRight = twoCol ? dividerX - x - pad - 4 : w - pad * 2;
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, sub, Math.max(24, hdrRight - 36)), x + pad + 37, cy + 14, subColor, false);
        cy += 30;
        for (String line : descLines) { MapleUi.smallText(g, font, line, x + pad, cy, t.muted, false); cy += 10; }
        for (String line : noteLines) { MapleUi.smallText(g, font, line, x + pad, cy + 2, t.muted, false); cy += 10; }
        if (!mod.available()) {
            String unavail = mod.status() == dev.mapleclient.core.module.ModStatus.ON_HOLD ? "Requires Maple sign-in to activate." : "Not available yet.";
            int lw = twoCol ? Math.min(190, (w - pad * 2) * 42 / 100) : (w - pad * 2);
            List<String> uLines = MapleUi.wrapSmall(font, unavail, Math.max(40, lw), 2);
            int uy = Math.max(cy + 6, y + h - pad - uLines.size() * 10);
            for (String line : uLines) {
                MapleUi.smallText(g, font, line, x + pad, uy, t.muted, false);
                uy += 10;
            }
            return;
        }
        if (previewRect != null) HudPreview.draw(g, (HudElement) mod, cfg, t, previewRect.x(), previewRect.y(), previewRect.w(), previewRect.h());
        if (enabledRow != null) {
            boolean coreProtected = mod.isCoreProtected();
            boolean rowHover = !coreProtected && enabledRow.contains(mx, my);
            MapleUi.elevatedCard(g, enabledRow.x(), enabledRow.y(), enabledRow.w(), enabledRow.h(), 6,
                rowHover ? t.cardHoverFill : t.subtleSurface,
                on ? Gfx.withAlpha(t.accent, 0x70) : t.border,
                0);
            MapleUi.text(g, font, coreProtected ? "Protection" : "Enabled", enabledRow.x() + 8, enabledRow.y() + (ROW - MapleUi.LINE) / 2, t.text, false);
            if (coreProtected) {
                String badge = "Required";
                int bw = MapleUi.smallWidth(font, badge) + 12;
                int bx = enabledRow.right() - bw - 6;
                int by = enabledRow.y() + (ROW - 13) / 2;
                Gfx.fillRound(g, bx, by, bw, 13, 5, t.accentMuted);
                Gfx.strokeRound(g, bx, by, bw, 13, 5, 0.5f, Gfx.withAlpha(t.accent, 0x80));
                MapleUi.centeredSmall(g, font, badge, bx + bw / 2, by + 2, accentInk);
            } else {
                MapleUi.toggle(g, enabledRow.right() - 30, enabledRow.y() + (ROW - 12) / 2, on, progress, t);
            }
        }
        if (keyRow != null) {
            Gfx.fillRound(g, keyRow.x(), keyRow.y(), keyRow.w(), keyRow.h(), 6, t.cardFill);
            Gfx.strokeRound(g, keyRow.x(), keyRow.y(), keyRow.w(), keyRow.h(), 6, 0.5f, listening ? accentInk : t.border);
            MapleUi.text(g, font, "Toggle key", keyRow.x() + 8, keyRow.y() + (ROW - MapleUi.LINE) / 2, t.text, false);
            boolean hover = keyBtn.contains(mx, my);
            Gfx.fillRound(g, keyBtn.x(), keyBtn.y(), keyBtn.w(), keyBtn.h(), 5, listening ? t.accent : (hover ? t.cardHover : Look.FIELD));
            Gfx.strokeRound(g, keyBtn.x(), keyBtn.y(), keyBtn.w(), keyBtn.h(), 5, 0.5f, listening ? accentInk : t.border);
            String label = listening ? "Press a key" : ModKeys.label(mod.id());
            MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, label, keyBtn.w() - 8), keyBtn.x() + keyBtn.w() / 2, keyBtn.y() + (keyBtn.h() - MapleUi.LINE) / 2, listening ? t.onAccent : t.text);
        }
        if (settingsRect != null) {
            if (twoCol) McCanvas.of(g).fill(dividerX, y + pad, dividerX + 1, y + h - pad, t.border);
            settings.render(g, mx, my, t, focused);
        }
        if (resetBtn != null) button(g, font, resetBtn, "Reset settings", mx, my, t, false);
        if (editBtn != null) button(g, font, editBtn, "Edit position", mx, my, t, true);
    }

    private static void button(GuiGraphics g, Font font, ClickGuiLayout.Rect r, String label, int mx, int my, MapleTheme t, boolean highlight) {
        boolean hover = r.contains(mx, my);
        int fill = highlight ? (hover ? t.accentLight : t.accent) : (hover ? t.cardHover : t.cardFill);
        Gfx.fillRound(g, r.x(), r.y(), r.w(), r.h(), 6, fill);
        Gfx.strokeRound(g, r.x(), r.y(), r.w(), r.h(), 6, 0.5f, highlight ? Gfx.withAlpha(t.accentLight, 0xA0) : t.border);
        int fg = highlight ? dev.mapleclient.core.render.Colors.onColor(t.accent) : t.text;
        MapleUi.centered(g, font, MapleUi.fitBody(font, label, r.w() - 8), r.x() + r.w() / 2, r.y() + (r.h() - MapleUi.LINE) / 2, fg);
    }

    /** Help text for whatever is under the pointer, or null. */
    public String tooltip(double mx, double my) {
        if (resetModal.isOpen() || !mod.available()) return null;
        if (keyBtn != null && keyBtn.contains(mx, my)) return "Click, then press the key that switches this module on or off in game. Backspace clears it.";
        if (enabledRow != null && enabledRow.contains(mx, my)) {
            return mod.isCoreProtected() ? "Core Maple identity module — required and always active." : "Turn this module on or off.";
        }
        if (editBtn != null && editBtn.contains(mx, my)) return "Open the HUD editor with this element selected.";
        if (resetBtn != null && resetBtn.contains(mx, my)) return "Put every setting of this module back to its default.";
        Setting s = settings.hovered(mx, my);
        return s == null ? null : s.hint();
    }

    public void renderModal(GuiGraphics g, int screenW, int screenH, int mx, int my, MapleTheme t) {
        if (resetModal.isOpen()) {
            resetModal.render(g, Minecraft.getInstance().font, screenW, screenH, mx, my, t);
        }
    }

    // ---- input -------------------------------------------------------------------------------------------------------

    public boolean mouseClicked(double mx, double my, int button) {
        if (resetModal.isOpen()) return resetModal.mouseClicked(mx, my, button);
        if (!contains(mx, my)) return false;
        focused = true;
        if (listening) { listening = false; return true; }
        MapleConfig cfg = MapleConfig.get(Minecraft.getInstance().gameDirectory.toPath());
        if (backBtn != null && backBtn.contains(mx, my)) { back.run(); return true; }
        if (!mod.available()) return true;
        if (enabledRow != null && enabledRow.contains(mx, my)) {
            if (!mod.isCoreProtected()) dev.mapleclient.core.hud.HudLayout.switchMod(mod, !mod.enabled(cfg), cfg, dev.mapleclient.client.mod.ClientModContext.INSTANCE);
            return true;
        }
        if (keyBtn != null && keyBtn.contains(mx, my)) { listening = true; return true; }
        if (resetBtn != null && resetBtn.contains(mx, my)) {
            resetModal.open(
                "Reset " + mod.name(),
                "Restore all settings for " + mod.name() + " to their defaults?",
                "Reset",
                "Cancel",
                Icons.SETTINGS,
                settings::reset
            );
            return true;
        }
        if (editBtn != null && editBtn.contains(mx, my)) { editPosition.run(); return true; }
        if (settings.dropdownOpen() || (settingsRect != null && settingsRect.contains(mx, my))) settings.mouseClicked(mx, my, button);
        return true;
    }

    public boolean mouseDragged(double mx) { return !resetModal.isOpen() && settings.mouseDragged(mx); }
    public void mouseReleased() { settings.mouseReleased(); }
    public boolean mouseScrolled(double mx, double my, double v) { return !resetModal.isOpen() && settings.mouseScrolled(mx, my, v); }

    /** Handles a key while the pane has focus or is waiting for a key to bind. Returns true if the key was used. */
    public boolean keyPressed(int key) {
        if (resetModal.isOpen()) return resetModal.keyPressed(key);
        if (listening) {
            if (key == Keys.ESCAPE) listening = false;
            else {
                ModKeys.bind(mod.id(), key == Keys.BACKSPACE || key == Keys.DELETE ? -1 : key);
                listening = false;
            }
            return true;
        }
        return focused && mod.available() && settings.keyPressed(key);
    }
}
