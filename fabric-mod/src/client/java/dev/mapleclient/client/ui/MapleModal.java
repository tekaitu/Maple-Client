package dev.mapleclient.client.ui;

import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.layout.MenuLayout;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;

/** Floating centered Maple modal container with dim scrim, elevated header, divider, and reusable confirmation dialog. */
public final class MapleModal {
    private MapleModal() { }

    public static MenuLayout.Rect centeredBounds(int screenW, int screenH, int desiredW, int desiredH) {
        int w = Math.min(desiredW, Math.max(180, screenW - 24));
        int h = Math.min(desiredH, Math.max(120, screenH - 24));
        return new MenuLayout.Rect((screenW - w) / 2, (screenH - h) / 2, w, h);
    }

    public static void drawFrame(GuiGraphics g, Font font, MenuLayout.Rect bounds, String title, int iconGlyph, MapleTheme t) {
        if (bounds == null) return;
        Gfx.fillRound(g, bounds.x(), bounds.y(), bounds.w(), bounds.h(), 12, t.panel);
        MaplePanel.floating(g, bounds.x(), bounds.y(), bounds.w(), bounds.h(), 12, t);
        int hdrH = 30;
        Gfx.fillRound(g, bounds.x() + 1, bounds.y() + 1, bounds.w() - 2, hdrH, 11, t.headerFill);
        MaplePanel.divider(g, bounds.x() + 1, bounds.y() + hdrH + 1, bounds.w() - 2, t);
        int accentInk = t.light ? t.accent : t.accentLight;
        int tx = bounds.x() + 12;
        if (iconGlyph >= 0) {
            Glyphs.draw(g, iconGlyph, tx, bounds.y() + 9, 13, accentInk);
            tx += 20;
        }
        MapleUi.headingText(g, font, MapleUi.fit(font, title, bounds.right() - tx - 16, MapleUi::heading), tx, bounds.y() + 10, t.text);
    }

    /** Clean, single-purpose confirmation dialog (used exclusively for explicit Reset actions). */
    public static final class ConfirmDialog {
        private boolean open;
        private String title = "";
        private String message = "";
        private String confirmLabel = "Reset";
        private String cancelLabel = "Cancel";
        private int iconGlyph = Icons.SETTINGS;
        private Runnable onConfirm;
        private MenuLayout.Rect bounds, cancelRect, confirmRect;

        public void open(String title, String message, String confirmLabel, String cancelLabel, int iconGlyph, Runnable onConfirm) {
            this.title = title == null ? "" : title;
            this.message = message == null ? "" : message;
            this.confirmLabel = confirmLabel == null ? "Confirm" : confirmLabel;
            this.cancelLabel = cancelLabel == null ? "Cancel" : cancelLabel;
            this.iconGlyph = iconGlyph;
            this.onConfirm = onConfirm;
            this.open = true;
            this.bounds = null;
            this.cancelRect = null;
            this.confirmRect = null;
        }

        public boolean isOpen() { return open; }

        public void close() {
            this.open = false;
            this.onConfirm = null;
            this.bounds = null;
            this.cancelRect = null;
            this.confirmRect = null;
        }

        public int[] confirmCentre() {
            return confirmRect == null ? null : new int[] { confirmRect.centerX(), confirmRect.centerY() };
        }

        public void render(GuiGraphics g, Font font, int screenW, int screenH, int mx, int my, MapleTheme t) {
            if (!open) return;
            McCanvas.of(g).fill(0, 0, screenW, screenH, t.light ? 0x6A000000 : 0x9E000000);
            int targetW = Math.min(296, Math.max(200, screenW - 32));
            List<String> lines = MapleUi.wrapBody(font, message, targetW - 28, 6);
            int bodyH = Math.max(18, lines.size() * (MapleUi.LINE + 2));
            int targetH = 32 + 12 + bodyH + 14 + 24 + 14;
            bounds = centeredBounds(screenW, screenH, targetW, targetH);
            drawFrame(g, font, bounds, title, iconGlyph, t);

            int ly = bounds.y() + 42;
            for (String line : lines) {
                MapleUi.text(g, font, line, bounds.x() + 14, ly, t.muted, false);
                ly += MapleUi.LINE + 2;
            }

            int btnH = 22;
            int btnY = bounds.bottom() - btnH - 12;
            int gap = 10;
            int confirmW = Math.max(72, MapleUi.headingWidth(font, confirmLabel) + 22);
            int cancelW = Math.max(66, MapleUi.bodyWidth(font, cancelLabel) + 20);
            int maxConfirm = (bounds.w() - 28 - gap) / 2;
            confirmW = Math.min(confirmW, Math.max(60, maxConfirm));
            cancelW = Math.min(cancelW, Math.max(60, bounds.w() - 28 - gap - confirmW));

            confirmRect = new MenuLayout.Rect(bounds.right() - 14 - confirmW, btnY, confirmW, btnH);
            cancelRect = new MenuLayout.Rect(confirmRect.x() - gap - cancelW, btnY, cancelW, btnH);

            boolean cancelHover = cancelRect.contains(mx, my);
            Gfx.fillRound(g, cancelRect.x(), cancelRect.y(), cancelRect.w(), cancelRect.h(), 6, cancelHover ? t.cardHoverFill : t.cardSurface);
            Gfx.strokeRound(g, cancelRect.x(), cancelRect.y(), cancelRect.w(), cancelRect.h(), 6, 0.5f, cancelHover ? t.elevatedBorder : t.border);
            MapleUi.centered(g, font, cancelLabel, cancelRect.centerX(), cancelRect.centerY() - 1, t.text);

            boolean confirmHover = confirmRect.contains(mx, my);
            int confirmFill = confirmHover ? t.danger : Gfx.mix(t.dangerBg, t.danger, 0.55f);
            int confirmText = confirmHover ? Colors.onColor(t.danger) : 0xFFFFFFFF;
            Gfx.fillRound(g, confirmRect.x(), confirmRect.y(), confirmRect.w(), confirmRect.h(), 6, confirmFill);
            Gfx.strokeRound(g, confirmRect.x(), confirmRect.y(), confirmRect.w(), confirmRect.h(), 6, 0.5f, confirmHover ? t.danger : t.dangerBorder);
            MapleUi.centeredHeading(g, font, confirmLabel, confirmRect.centerX(), confirmRect.centerY() - 1, confirmText);
        }

        public boolean mouseClicked(double mx, double my, int button) {
            if (!open) return false;
            if (button == 0) {
                int ix = (int) mx, iy = (int) my;
                if (cancelRect != null && cancelRect.contains(ix, iy)) {
                    close();
                    return true;
                }
                if (confirmRect != null && confirmRect.contains(ix, iy)) {
                    Runnable action = onConfirm;
                    close();
                    if (action != null) action.run();
                    return true;
                }
                if (bounds != null && !bounds.contains(ix, iy)) {
                    close();
                    return true;
                }
            }
            return true;
        }

        public boolean keyPressed(int key) {
            if (!open) return false;
            if (key == Keys.ESCAPE) {
                close();
                return true;
            }
            return true;
        }
    }
}
