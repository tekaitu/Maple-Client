package dev.mapleclient.client.ui;

import dev.mapleclient.client.HudEditorScreen;
import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.Brand;
import dev.mapleclient.core.theme.MapleDesignTokens;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * The bar above Minecraft's pause menu, at the place and in the look of the bar on Maple's own pages, so going from one to the other
 * moves nothing. Every page opened here leads back to the pause menu.
 */
public final class PauseBar {
    private PauseBar() { }

    /** Where the menu's name goes: between the bar and the first of Minecraft's buttons. */
    public static int nameTop(Screen host) {
        int bar = 40, buttons = host.height;
        for (var child : host.children()) {
            if (child instanceof Rail rail) bar = rail.getBottom();
            else if (child instanceof Button.Plain button) buttons = Math.min(buttons, button.getY());
        }
        return (bar + buttons - MapleUi.LINE) / 2;
    }

    public static void attach(Screen host, Consumer<AbstractWidget> add) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int sw = host.width;
        // Minecraft writes the menu's name 40 units from the top.
        boolean compact = sw < 360 || host.height < 270;
        int margin = compact ? MapleDesignTokens.PAGE_MARGIN_COMPACT : MapleDesignTokens.PAGE_MARGIN;
        int w = Math.min(MapleDesignTokens.CONTENT_MAX_WIDTH, sw - margin * 2), left = (sw - w) / 2;
        int top = compact ? 4 : 5, h = compact ? 26 : 34, tile = compact ? 20 : 22;

        MapleChrome.Section[] tabs = MapleChrome.PRIMARY_TABS;
        int[] widths = new int[tabs.length];
        int gap = compact ? 3 : 5, total = gap * (tabs.length - 1);
        for (int i = 0; i < tabs.length; i++) total += widths[i] = MapleUi.bodyWidth(font, tabs[i].title) + (compact ? 16 : 24);
        int right = left + w - tile - (h - tile) / 2;
        String brand = Brand.NAME.toUpperCase(java.util.Locale.ROOT);
        int leaf = left + 32, named = leaf + MapleUi.headingWidth(font, brand) + 14;
        boolean showName = total <= right - named - 6, labels = showName || total <= right - leaf - 6;
        int from = showName ? named : leaf;
        if (!labels) {
            java.util.Arrays.fill(widths, compact ? 26 : 30);
            total = gap * (tabs.length - 1) + widths[0] * tabs.length;
        }

        add.accept(new Rail(left, top, w, h, showName ? brand : ""));
        int x = from + Math.max(0, (right - from - total) / 2);
        for (int i = 0; i < tabs.length; i++) {
            MapleChrome.Section page = tabs[i];
            MapleChrome.TabTile tab = new MapleChrome.TabTile(x, top + 2, widths[i], h - 4, page, false, labels, () -> MapleChrome.open(page, host));
            tab.mapleTooltip = page == MapleChrome.Section.MODS ? "Mods and settings (Right Shift)" : labels ? null : page.title;
            tab.alert = page == MapleChrome.Section.SOCIAL && MapleNotificationIndicator.hasAlerts();
            add.accept(tab);
            x += widths[i] + gap;
        }
        add.accept(new MapleChrome.ActionTile(right, top + (h - tile) / 2, tile, Icons.HUD, "Edit HUD", false, () -> mc.setScreen(new HudEditorScreen(host))));
    }

    /** What is behind the tabs. It can't be pressed. */
    private static final class Rail extends Button {
        private final String brand;

        Rail(int x, int y, int w, int h, String brand) {
            super(x, y, w, h, Component.empty(), b -> { }, DEFAULT_NARRATION);
            this.brand = brand;
            active = false;
        }

        @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
            MapleTheme t = Look.CURRENT;
            int x = getX(), y = getY(), h = getHeight();
            Gfx.fillRound(g, x, y, getWidth(), h, 8, t.panel);
            Gfx.strokeRound(g, x, y, getWidth(), h, 8, 0.5f, t.border);
            MapleAssetTextures.drawMark(g, x + 8, y + (h - 18) / 2, 18, 18, t.accent);
            if (!brand.isEmpty()) MapleUi.headingText(g, Minecraft.getInstance().font, brand, x + 32, y + (h - MapleUi.LINE) / 2 + 2, t.text);
        }

        @Override public boolean isMouseOver(double x, double y) { return false; }
    }
}
