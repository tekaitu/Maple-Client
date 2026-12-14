package dev.mapleclient.client.ui;

import dev.mapleclient.client.render.McCanvas;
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
        McCanvas.of(g).fill(x + 1, y + 31, x + w - 1, y + 32, t.border);
        int accentInk = t.light ? t.accent : t.accentLight;
        Glyphs.draw(g, dev.mapleclient.core.render.Icons.SETTINGS, x + pad + 2, y + pad + 2, 14, accentInk);
        MapleUi.text(g, font, "Appearance", x + pad + 24, y + pad, t.text, false);
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, "How the menus and widgets look. Changes apply right away.", w - pad * 2 - 24), x + pad + 24, y + pad + 11, t.muted, false);
        if (previewRect != null) drawPreview(g, font, t);
        settings.render(g, mx, my, t, true);
        boolean hover = resetBtn.contains(mx, my);
        Gfx.fillRound(g, resetBtn.x(), resetBtn.y(), resetBtn.w(), resetBtn.h(), 6, hover ? t.cardHover : t.cardFill);
        Gfx.strokeRound(g, resetBtn.x(), resetBtn.y(), resetBtn.w(), resetBtn.h(), 6, 0.5f, hover ? Gfx.withAlpha(t.accent, 0x80) : t.border);
        MapleUi.centered(g, font, "Reset appearance", resetBtn.x() + resetBtn.w() / 2, resetBtn.y() + (resetBtn.h() - MapleUi.LINE) / 2, t.text);
    }

    /** A miniature of what the settings change: a panel with a row, a switch, a button, an identity tag and a HUD widget. */
    private void drawPreview(GuiGraphics g, Font font, MapleTheme t) {
        var r = previewRect;
        Gfx.fillRound(g, r.x(), r.y(), r.w(), r.h(), 8, 0xFF3A5168);       // stands in for the game behind the menu
        Gfx.fillRound(g, r.x(), r.y(), r.w(), r.h(), 8, t.overlay);
        Gfx.strokeRound(g, r.x(), r.y(), r.w(), r.h(), 8, 0.5f, t.border);
        int px = r.x() + 6, py = r.y() + 6, pw = Math.min(182, r.w() * 58 / 100), ph = r.h() - 12;
        Gfx.fillRound(g, px, py, pw, ph, 6, t.panel);
        Gfx.strokeRound(g, px, py, pw, ph, 6, 0.5f, t.border);
        Gfx.fillRound(g, px + 5, py + 5, pw - 10, 16, 5, t.cardFill);
        MapleUi.smallText(g, font, "Fly speed", px + 10, py + 9, t.text, false);
        MapleUi.toggle(g, px + pw - 31, py + 7, true, 1f, t);
        Gfx.fillRound(g, px + 5, py + ph - 20, 52, 15, 5, t.accent);
        MapleUi.centeredSmall(g, font, "Apply", px + 31, py + ph - 17, dev.mapleclient.core.render.Colors.onColor(t.accent));
        Gfx.fillRound(g, px + 62, py + ph - 20, pw - 67, 15, 5, t.cardHover);
        MapleUi.smallText(g, font, "Cancel", px + 68, py + ph - 17, t.muted, false);
        int wx = px + pw + 10, maxW = r.right() - wx - 6;
        if (maxW < 40) return;
        // Compact FPS widget + live Maple Rank Leaf identity tag preview
        String word = "FPS", num = " : 144";
        int ww = Math.min(maxW, MapleUi.bodyWidth(font, word + num) + 14);
        Gfx.fillRound(g, wx, r.y() + 7, ww, 18, 5, t.light ? t.popup : Gfx.withAlpha(0xFF000000, 0xB8));
        Gfx.strokeRound(g, wx, r.y() + 7, ww, 18, 5, 0.5f, t.border);
        MapleUi.text(g, font, word, wx + 7, r.y() + 11, t.light ? t.accent : t.accentLight, !t.light);
        MapleUi.text(g, font, num, wx + 7 + MapleUi.bodyWidth(font, word), r.y() + 11, t.text, !t.light);

        String ign = Minecraft.getInstance().getUser() != null ? Minecraft.getInstance().getUser().getName() : "Player";
        var snap = dev.mapleclient.core.identity.MaplePlatformState.current();
        boolean verifiedLeaf = snap.signedIn() && snap.verifiedPlayer();
        String fittedIgn = MapleUi.fitSmall(font, ign, Math.max(24, maxW - (verifiedLeaf ? 24 : 10)));
        int idW = Math.min(maxW, (verifiedLeaf ? 19 : 7) + MapleUi.smallWidth(font, fittedIgn) + 8);
        int iy = r.y() + 30;
        Gfx.fillRound(g, wx, iy, idW, 16, 5, t.popup);
        Gfx.strokeRound(g, wx, iy, idW, 16, 5, 0.5f, Gfx.withAlpha(t.accent, 0x60));
        if (verifiedLeaf) {
            dev.mapleclient.client.asset.MapleAssetTextures.drawRankLeaf(g, dev.mapleclient.core.identity.MaplePlatformState.rankForLocal(), wx + 4, iy + 2, 12);
        }
        MapleUi.smallText(g, font, fittedIgn, wx + (verifiedLeaf ? 19 : 7), iy + 4, t.text, false);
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
