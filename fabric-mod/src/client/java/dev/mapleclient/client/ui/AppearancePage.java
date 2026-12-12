package dev.mapleclient.client.ui;

import dev.mapleclient.core.layout.ClickGuiLayout;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * The Appearance page of the Click GUI: how the menus and widgets look (theme, accent, text colour, font, transparency, blur). Every
 * option is a setting of {@link Appearance}, so changes apply to the whole client the moment they are made, and a small live
 * preview shows the result without leaving the page.
 */
public final class AppearancePage {
    private final SettingsPanel settings = new SettingsPanel(Appearance.ID, Appearance.settings());
    private int x, y, w, h;
    private ClickGuiLayout.Rect previewRect, settingsRect, resetBtn;

    public void layout(Font font, int x, int y, int w, int h) {
        this.x = x; this.y = y; this.w = w; this.h = h;
        int pad = 8, cy = y + pad + 30;
        previewRect = null;
        boolean room = h >= 230 && w >= 240;
        if (room) { previewRect = new ClickGuiLayout.Rect(x + pad, cy, w - pad * 2, 56); cy += 62; }
        int by = y + h - pad - 20;
        resetBtn = new ClickGuiLayout.Rect(x + pad, by, w - pad * 2, 20);
        settingsRect = new ClickGuiLayout.Rect(x + pad, cy, w - pad * 2, Math.max(0, by - 6 - cy));
        settings.layout(settingsRect.x(), settingsRect.y(), settingsRect.w(), settingsRect.h(), settingsRect.w() < 230);
    }

    public boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    public void render(GuiGraphics g, int mx, int my, MapleTheme t) {
        Font font = Minecraft.getInstance().font;
        MapleUi.card(g, x, y, w, h, 10, Look.FIELD, t.border);
        int pad = 8;
        Gfx.fillRound(g, x + 1, y + 1, w - 2, 30, 9, t.headerFill);
        Glyphs.draw(g, dev.mapleclient.core.render.Icons.SETTINGS, x + pad + 2, y + pad + 2, 14, t.accentLight);
        MapleUi.text(g, font, "Appearance", x + pad + 24, y + pad, 0xFFFFFFFF, false);
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, "How the menus and widgets look. Changes apply right away.", w - pad * 2 - 24), x + pad + 24, y + pad + 11, t.muted, false);
        if (previewRect != null) drawPreview(g, font, t);
        settings.render(g, mx, my, t, true);
        boolean hover = resetBtn.contains(mx, my);
        Gfx.fillRound(g, resetBtn.x(), resetBtn.y(), resetBtn.w(), resetBtn.h(), 6, hover ? t.cardHover : t.cardFill);
        Gfx.strokeRound(g, resetBtn.x(), resetBtn.y(), resetBtn.w(), resetBtn.h(), 6, 0.5f, hover ? Gfx.withAlpha(t.accent, 0x80) : t.border);
        MapleUi.centered(g, font, "Reset appearance", resetBtn.x() + resetBtn.w() / 2, resetBtn.y() + (resetBtn.h() - MapleUi.LINE) / 2, 0xFFFFFFFF);
    }

    /** A miniature of what the settings change: a panel with a row, a switch, a button, an accent bar and a widget. */
    private void drawPreview(GuiGraphics g, Font font, MapleTheme t) {
        var r = previewRect;
        Gfx.fillRound(g, r.x(), r.y(), r.w(), r.h(), 8, 0xFF3A5168);       // stands in for the game behind the menu
        Gfx.fillRound(g, r.x(), r.y(), r.w(), r.h(), 8, t.overlay);
        Gfx.strokeRound(g, r.x(), r.y(), r.w(), r.h(), 8, 0.5f, t.border);
        int px = r.x() + 6, py = r.y() + 6, pw = Math.min(190, r.w() * 60 / 100), ph = r.h() - 12;
        Gfx.fillRound(g, px, py, pw, ph, 6, t.panel);
        Gfx.strokeRound(g, px, py, pw, ph, 6, 0.5f, t.border);
        Gfx.fillRound(g, px + 5, py + 5, pw - 10, 16, 5, t.cardFill);
        MapleUi.smallText(g, font, "Fly speed", px + 10, py + 9, t.text, false);
        MapleUi.toggle(g, px + pw - 31, py + 7, true, 1f, t);
        Gfx.fillRound(g, px + 5, py + ph - 20, 52, 15, 5, t.accent);
        MapleUi.centeredSmall(g, font, "Apply", px + 31, py + ph - 17, dev.mapleclient.core.render.Colors.onColor(t.accent));
        Gfx.fillRound(g, px + 62, py + ph - 20, pw - 67, 15, 5, t.cardHover);
        MapleUi.smallText(g, font, "Cancel", px + 68, py + ph - 17, t.muted, false);
        int wx = px + pw + 12, wy = r.y() + (r.h() - 18) / 2;
        // the default FPS widget: only the word carries its own colour, the number follows the text colour
        String word = "FPS", num = " : 144";
        int ww = MapleUi.bodyWidth(font, word + num) + 14;
        Gfx.fillRound(g, wx, wy, ww, 18, 5, Gfx.withAlpha(0xFF000000, 0xB8));
        Gfx.strokeRound(g, wx, wy, ww, 18, 5, 0.5f, t.border);
        MapleUi.text(g, font, word, wx + 7, wy + 4, t.accentLight, true);
        MapleUi.text(g, font, num, wx + 7 + MapleUi.bodyWidth(font, word), wy + 4, t.text, true);
    }

    public String tooltip(double mx, double my) {
        if (resetBtn != null && resetBtn.contains(mx, my)) return "Put every appearance option back to the Maple defaults.";
        Setting s = settings.hovered(mx, my);
        return s == null ? null : s.hint();
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (!contains(mx, my)) return false;
        if (resetBtn.contains(mx, my)) { settings.reset(); return true; }
        if (settings.dropdownOpen() || settingsRect.contains(mx, my)) settings.mouseClicked(mx, my, button);
        return true;
    }

    public boolean mouseDragged(double mx) { return settings.mouseDragged(mx); }
    public void mouseReleased() { settings.mouseReleased(); }
    public boolean mouseScrolled(double mx, double my, double v) { return settings.mouseScrolled(mx, my, v); }
    public boolean keyPressed(int key) { return settings.keyPressed(key); }
}
