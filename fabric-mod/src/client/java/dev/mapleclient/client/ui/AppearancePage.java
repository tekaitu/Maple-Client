package dev.mapleclient.client.ui;

import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.layout.ClickGuiLayout;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;

/**
 * The Themes &amp; Appearance page of the Click GUI: visual wireframe theme preview cards following Maple's design tokens,
 * live preview strip, Accent Color &amp; Animations controls, Typography/Opacity/Blur settings, and guarded Reset confirmation.
 */
public final class AppearancePage {
    private static final List<Setting> ALL_SETTINGS = Appearance.settings();
    private static final List<Setting> NON_THEME_SETTINGS = filterOutTheme(ALL_SETTINGS);

    private final SettingsPanel settingsNoTheme = new SettingsPanel(Appearance.ID, NON_THEME_SETTINGS);
    private final SettingsPanel settingsFull = new SettingsPanel(Appearance.ID, ALL_SETTINGS);
    private final MapleModal.ConfirmDialog resetModal = new MapleModal.ConfirmDialog();
    private final List<ClickGuiLayout.Rect> themeCards = new ArrayList<>();

    private int x, y, w, h;
    private boolean showThemeGrid, preferencesMode;
    private ClickGuiLayout.Rect galleryRect, settingsRect, resetBtn;
    private String hoveredTipKey;
    private String hoveredTipText;

    private static List<Setting> filterOutTheme(List<Setting> all) {
        List<Setting> out = new ArrayList<>(all.size());
        for (Setting s : all) if (!"theme".equals(s.key())) out.add(s);
        return List.copyOf(out);
    }

    public void setPreferencesMode(boolean preferencesOnly) {
        this.preferencesMode = preferencesOnly;
        if (w > 0 && h > 0) layout(Minecraft.getInstance().font, x, y, w, h);
    }

    public void layout(Font font, int x, int y, int w, int h) {
        this.x = x; this.y = y; this.w = w; this.h = h;
        int pad = 8;
        int hdrH = 30;
        int cy = y + pad + hdrH;
        galleryRect = null;
        showThemeGrid = !preferencesMode && h >= 210 && w >= 240;
        if (showThemeGrid) {
            int gh = h >= 285 ? 116 : 62;
            galleryRect = new ClickGuiLayout.Rect(x + pad, cy, w - pad * 2, gh);
            cy += gh + 6;
        }
        int by = y + h - pad - 20;
        resetBtn = new ClickGuiLayout.Rect(x + pad, by, w - pad * 2, 20);
        settingsRect = new ClickGuiLayout.Rect(x + pad, cy, w - pad * 2, Math.max(0, by - 6 - cy));
        activePanel().layout(settingsRect.x(), settingsRect.y(), settingsRect.w(), settingsRect.h(), settingsRect.w() < 230);
    }

    private SettingsPanel activePanel() { return showThemeGrid ? settingsNoTheme : settingsFull; }

    public boolean isModalOpen() { return resetModal.isOpen(); }
    public boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    public void render(GuiGraphics g, int mx, int my, MapleTheme t) {
        Font font = Minecraft.getInstance().font;
        hoveredTipKey = null;
        hoveredTipText = null;
        themeCards.clear();

        MaplePanel.card(g, x, y, w, h, 8, t.cardSurface, t.border, 0);
        int pad = 8;
        Gfx.fillRound(g, x + 1, y + 1, w - 2, 30, 7, t.headerFill);
        MaplePanel.divider(g, x + 1, y + 31, w - 2, t);
        int accentInk = t.light ? t.accent : t.accentLight;
        Glyphs.draw(g, preferencesMode ? Icons.SETTINGS : Icons.DROPLET, x + pad + 2, y + pad + 2, 14, accentInk);
        String title = preferencesMode ? "Preferences" : "Themes & Appearance";
        String sub = preferencesMode
            ? "Customise font, text contrast, menu opacity, and background blur."
            : "Select a visual theme, accent colour, animations, and typography.";
        MapleUi.text(g, font, title, x + pad + 24, y + pad, t.text, false);
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, sub, w - pad * 2 - 24), x + pad + 24, y + pad + 11, t.muted, false);

        if (showThemeGrid && galleryRect != null) {
            drawThemeGallery(g, font, mx, my, t);
        }
        activePanel().render(g, mx, my, t, true);

        boolean hover = !resetModal.isOpen() && resetBtn.contains(mx, my);
        Gfx.fillRound(g, resetBtn.x(), resetBtn.y(), resetBtn.w(), resetBtn.h(), 6, hover ? t.cardHoverFill : t.subtleSurface);
        Gfx.strokeRound(g, resetBtn.x(), resetBtn.y(), resetBtn.w(), resetBtn.h(), 6, 0.5f, hover ? t.elevatedBorder : t.border);
        MapleUi.centered(g, font, "Reset appearance", resetBtn.x() + resetBtn.w() / 2, resetBtn.y() + (resetBtn.h() - MapleUi.LINE) / 2, t.text);
        if (hover) {
            hoveredTipKey = "appearance:reset";
            hoveredTipText = "Put every appearance option back to the Maple defaults.";
        }
    }

    public void renderModal(GuiGraphics g, int screenW, int screenH, int mx, int my, MapleTheme t) {
        if (resetModal.isOpen()) {
            resetModal.render(g, Minecraft.getInstance().font, screenW, screenH, mx, my, t);
        }
    }

    private void drawThemeGallery(GuiGraphics g, Font font, int mx, int my, MapleTheme t) {
        MapleConfig cfg = MapleConfig.get(Minecraft.getInstance().gameDirectory.toPath());
        String currentTheme = ModSettings.get(cfg, Appearance.ID, ALL_SETTINGS, "theme");
        int gap = 6;
        int cols = galleryRect.h() >= 96 ? 4 : Appearance.THEMES.length;
        int rows = (Appearance.THEMES.length + cols - 1) / cols;
        int cardW = (galleryRect.w() - gap * (cols - 1)) / cols;
        int cardH = (galleryRect.h() - gap * (rows - 1)) / rows;
        int accentInk = t.light ? t.accent : t.accentLight;

        for (int i = 0; i < Appearance.THEMES.length; i++) {
            int col = i % cols;
            int row = i / cols;
            int cx = galleryRect.x() + col * (cardW + gap);
            int cy = galleryRect.y() + row * (cardH + gap);
            ClickGuiLayout.Rect card = new ClickGuiLayout.Rect(cx, cy, cardW, cardH);
            themeCards.add(card);

            String themeName = Appearance.THEMES[i];
            boolean active = themeName.equalsIgnoreCase(currentTheme);
            boolean hover = !resetModal.isOpen() && card.contains(mx, my);
            int[] pv = Appearance.previewColors(i); // [bg, sidebar, accent, text]

            Gfx.fillRound(g, cx, cy, cardW, cardH, 6, active ? t.cardSelected : (hover ? t.cardHoverFill : t.subtleSurface));
            Gfx.strokeRound(g, cx, cy, cardW, cardH, 6, active ? 1.2f : 0.5f, active ? accentInk : (hover ? t.elevatedBorder : t.border));

            int labelH = 12;
            int mx0 = cx + 4, my0 = cy + 4, mw = cardW - 8, mh = Math.max(18, cardH - labelH - 6);
            // Miniature preview of Maple's menu surfaces and accent treatment.
            Gfx.fillRound(g, mx0, my0, mw, mh, 4, pv[0]);
            int sideW = Math.max(12, mw * 24 / 100);
            Gfx.fillRound(g, mx0, my0, sideW, mh, 4, pv[1]);
            McCanvas.of(g).fill(mx0 + sideW - 2, my0, mx0 + sideW, my0 + mh, pv[1]);
            // Mini sidebar lines
            for (int l = 0; l < 4; l++) {
                int ly = my0 + 5 + l * 5;
                if (ly + 2 >= my0 + mh - 2) break;
                Gfx.fillRound(g, mx0 + 3, ly, sideW - 6, 2, 1, l == 1 ? pv[2] : Gfx.withAlpha(pv[3], 0x55));
            }
            // Mini top header bar + 3x2 wireframe mod cards
            int rx0 = mx0 + sideW + 3;
            int rw = mw - sideW - 6;
            Gfx.fillRound(g, rx0, my0 + 3, Math.max(8, rw / 2), 3, 1, Gfx.withAlpha(pv[3], 0x70));
            int cg = 2;
            int mcCols = 3;
            int mcW = Math.max(4, (rw - cg * (mcCols - 1)) / mcCols);
            int mcH = Math.max(5, (mh - 12) / 2);
            for (int r = 0; r < 2; r++) {
                for (int c = 0; c < mcCols; c++) {
                    int bx = rx0 + c * (mcW + cg);
                    int by = my0 + 9 + r * (mcH + cg);
                    if (by + mcH > my0 + mh - 2) break;
                    Gfx.fillRound(g, bx, by, mcW, mcH, 2, Gfx.withAlpha(pv[3], 0x1E));
                    int barH = Math.max(2, mcH / 3);
                    Gfx.fillRound(g, bx, by + mcH - barH, mcW, barH, 1.5f, (r == 0 || c != 1) ? pv[2] : Gfx.withAlpha(pv[3], 0x35));
                }
            }
            if ("Glass".equals(themeName) || "Liquid Glass".equalsIgnoreCase(themeName)) {
                MapleUi.glassSheen(g, mx0, my0, mw, mh, 4, 0x26);
            }
            Gfx.strokeRound(g, mx0, my0, mw, mh, 4, 0.5f, Gfx.withAlpha(pv[3], 0x35));

            MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, themeName, cardW - 6), cx + cardW / 2, cy + cardH - 10, active ? accentInk : t.text);
            if (hover) {
                hoveredTipKey = "theme:" + themeName;
                hoveredTipText = "Switch client theme to " + themeName;
            }
        }
    }

    public String tooltip(double mx, double my) {
        if (resetModal.isOpen()) return null;
        if (hoveredTipText != null) return hoveredTipText;
        Setting s = activePanel().hovered(mx, my);
        return s == null ? null : s.hint();
    }

    public Object tooltipKey(double mx, double my) {
        if (resetModal.isOpen()) return null;
        if (hoveredTipKey != null) return hoveredTipKey;
        Setting s = activePanel().hovered(mx, my);
        return s == null ? null : ("app:" + s.key());
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (resetModal.isOpen()) return resetModal.mouseClicked(mx, my, button);
        if (!contains(mx, my)) return false;
        if (button == 0 && showThemeGrid && galleryRect != null && galleryRect.contains(mx, my)) {
            for (int i = 0; i < themeCards.size() && i < Appearance.THEMES.length; i++) {
                if (themeCards.get(i).contains(mx, my)) {
                    Setting themeSetting = ModSettings.find(ALL_SETTINGS, "theme");
                    MapleConfig cfg = MapleConfig.get(Minecraft.getInstance().gameDirectory.toPath());
                    ModSettings.set(cfg, Appearance.ID, themeSetting, Appearance.THEMES[i]);
                    return true;
                }
            }
        }
        if (button == 0 && resetBtn.contains(mx, my)) {
            resetModal.open(
                "Reset Appearance",
                "Restore theme, accent colour, font, opacity, and blur options to Maple defaults?",
                "Reset",
                "Cancel",
                Icons.DROPLET,
                settingsFull::reset
            );
            return true;
        }
        if (activePanel().dropdownOpen() || settingsRect.contains(mx, my)) activePanel().mouseClicked(mx, my, button);
        return true;
    }

    public boolean mouseDragged(double mx) { return !resetModal.isOpen() && activePanel().mouseDragged(mx); }
    public void mouseReleased() { activePanel().mouseReleased(); }
    public boolean mouseScrolled(double mx, double my, double v) { return !resetModal.isOpen() && activePanel().mouseScrolled(mx, my, v); }
    public boolean keyPressed(int key) {
        if (resetModal.isOpen()) return resetModal.keyPressed(key);
        return activePanel().keyPressed(key);
    }
}
