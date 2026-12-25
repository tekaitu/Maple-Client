package dev.mapleclient.client.ui;

import dev.mapleclient.core.layout.MenuLayout;
import dev.mapleclient.core.layout.SocialLayout;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;

/**
 * Floating anchored context menu with hover states, keyboard/click-outside close, and destructive styling.
 */
public final class MapleContextMenu {
    public record Item(String label, int glyph, boolean destructive, Runnable action) { }

    private static final int ROW_H = MapleComponentKit.MENU_ROW_HEIGHT;
    private MenuLayout.Rect bounds;
    private List<Item> items = List.of();
    private boolean open;
    private int selectedIndex = -1;

    public boolean isOpen() { return open; }
    public void close() { open = false; items = List.of(); bounds = null; selectedIndex = -1; }

    public void open(int anchorX, int anchorY, List<Item> menuItems, Font font, int screenW, int screenH) {
        if (menuItems == null || menuItems.isEmpty()) {
            close();
            return;
        }
        int widest = 84;
        for (Item item : menuItems) {
            widest = Math.max(widest, 28 + MapleUi.bodyWidth(font, item.label()));
        }
        int w = Math.min(180, widest + 10);
        int h = menuItems.size() * ROW_H + 8;
        this.items = List.copyOf(menuItems);
        this.bounds = SocialLayout.clampedPopover(anchorX, anchorY, w, h, screenW, screenH);
        this.selectedIndex = -1;
        this.open = true;
    }

    public void render(GuiGraphics g, Font font, int mx, int my, MapleTheme t) {
        if (!open || bounds == null) return;
        MaplePanel.popup(g, bounds.x(), bounds.y(), bounds.w(), bounds.h(), 6, t);
        int accentInk = t.light ? t.accent : t.accentLight;
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            int ry = bounds.y() + 4 + i * ROW_H;
            boolean hovered = mx >= bounds.x() + 3 && mx < bounds.right() - 3 && my >= ry && my < ry + ROW_H;
            boolean highlighted = hovered || selectedIndex == i;
            if (!item.destructive()) {
                MapleComponentKit.selectionRow(g, bounds.x() + 3, ry, bounds.w() - 6, ROW_H - 1, false, highlighted, selectedIndex == i, true, t);
            } else if (highlighted) {
                int hoverFill = Gfx.withAlpha(t.danger, t.light ? 0x22 : 0x36);
                Gfx.fillRound(g, bounds.x() + 3, ry, bounds.w() - 6, ROW_H - 1, 5, hoverFill);
            }
            int fg = item.destructive() ? t.danger : (highlighted ? t.text : Gfx.scaleAlpha(t.text, 0.9f));
            int iconX = bounds.x() + 9;
            int textX = item.glyph() >= 0 ? iconX + 16 : iconX;
            if (item.glyph() >= 0) {
                Glyphs.draw(g, item.glyph(), iconX, ry + 4, 11, item.destructive() ? t.danger : (highlighted ? accentInk : t.muted));
            }
            MapleUi.text(g, font, MapleUi.fitBody(font, item.label(), bounds.right() - textX - 8), textX, ry + (ROW_H - MapleUi.LINE) / 2, fg, false);
        }
    }

    /** Roving keyboard selection mirrors the reference list/menu behavior without taking focus from Minecraft widgets. */
    public boolean keyPressed(int key) {
        if (!open || items.isEmpty()) return false;
        if (key == Keys.DOWN || key == Keys.UP) {
            int step = key == Keys.DOWN ? 1 : -1;
            if (selectedIndex < 0) selectedIndex = key == Keys.DOWN ? 0 : items.size() - 1;
            else selectedIndex = Math.floorMod(selectedIndex + step, items.size());
            return true;
        }
        if (Keys.isConfirm(key) && selectedIndex >= 0 && selectedIndex < items.size()) {
            Runnable action = items.get(selectedIndex).action();
            close();
            if (action != null) action.run();
            return true;
        }
        return false;
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (!open || bounds == null) return false;
        if (bounds.contains(mx, my) && button == 0) {
            int idx = (int) ((my - bounds.y() - 4) / ROW_H);
            if (idx >= 0 && idx < items.size()) {
                selectedIndex = idx;
                Runnable action = items.get(idx).action();
                close();
                if (action != null) action.run();
                return true;
            }
        }
        close();
        return true;
    }
}
