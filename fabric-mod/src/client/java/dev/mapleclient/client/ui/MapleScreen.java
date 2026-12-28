package dev.mapleclient.client.ui;

import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.render.McInput;
import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleDesignTokens;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Base for every Maple screen. Fixes render order cleanly (scenery -> chrome -> surfaces -> widgets -> overlays)
 * and delegates the shared header, tab strip and notifications to {@link MapleChrome} when a screen declares an active tab.
 */
public abstract class MapleScreen extends Screen {
    protected final Screen parent;
    private final long openedAt = Anim.now();
    private MapleChrome chrome;

    protected MapleScreen(Component title, Screen parent) {
        super(title);
        this.parent = parent;
    }

    protected final MapleConfig config() { return MapleConfig.get(Minecraft.getInstance().gameDirectory.toPath()); }
    protected final MapleTheme theme() { return MapleTheme.current(config()); }
    /** True when there is not much room; layouts drop optional elements instead of overlapping. */
    protected final boolean compact() { return width < 360 || height < 210; }

    /** Main navigation tabs. Screens that return a tab get the shared Maple {@link MapleChrome}. */
    public enum Tab { MODS, WARDROBE, HUD, HOME, FRIENDS }
    protected Tab activeTab() { return null; }

    /** Content area below the header, filled in by buildHeader(). */
    protected int margin, contentX, contentY, contentW, contentBottom, headerBottom;

    protected final void buildHeader() {
        Tab active = activeTab();
        boolean small = compact();
        margin = small ? MapleDesignTokens.PAGE_MARGIN_COMPACT : MapleDesignTokens.PAGE_MARGIN;
        int stageW = Math.min(width - margin * 2, MapleDesignTokens.CONTENT_MAX_WIDTH);
        int stageX = (width - stageW) / 2;
        contentX = stageX;
        contentW = stageW;
        contentBottom = height - margin;

        MapleChrome.Section section = switch (active) {
            case MODS -> MapleChrome.Section.MODS;
            case WARDROBE -> MapleChrome.Section.WARDROBE;
            case HOME -> MapleChrome.Section.HOME;
            case FRIENDS -> MapleChrome.Section.SOCIAL;
            case HUD -> MapleChrome.Section.MODS;
            case null -> MapleChrome.Section.HOME;
        };
        chrome = new MapleChrome(this, section, parent, this::closeAll, null);
        chrome.attach(stageX, stageW, this::addRenderableWidget);
        headerBottom = chrome.tabBottom();
        contentY = headerBottom + (small ? 5 : 8);
    }

    protected final MapleChrome chrome() { return chrome; }

    /** Leaves the whole Maple flow: back to the game or to whichever vanilla screen opened it. */
    protected final void closeAll() {
        Screen root = this;
        while (root instanceof MapleScreen cs && cs.parent != null) root = cs.parent;
        minecraft.setScreen(root instanceof MapleScreen ? null : root);
    }

    protected final void drawHeader(GuiGraphics g, MapleTheme t) {
        if (chrome != null) chrome.drawHeader(g, t);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        drawScenery(g, delta, Appearance.blurMenus(config()));
    }

    /** The shared Maple artwork out of a world, otherwise the live game with the themed dim. */
    protected final void drawScenery(GuiGraphics g, float delta, boolean blur) {
        if (minecraft.level == null) {
            MapleAssetTextures.drawBackdrop(g, width, height);
            MapleUi.backdrop(g, width, height, theme());
            return;
        }
        if (blur) blurBehind(g);
        MapleUi.backdrop(g, width, height, theme());
    }

    private static boolean blurBroken;

    private void blurBehind(GuiGraphics g) {
        if (blurBroken) return;
        try { renderBlurredBackground(g); }
        catch (RuntimeException e) { blurBroken = true; dev.mapleclient.core.log.CoreLog.warn("Background blur is not available; menus are drawn without it", e); }
    }

    @Override public final void render(GuiGraphics g, int mx, int my, float delta) {
        dev.mapleclient.core.perf.PerfMeter.MENU.begin();
        Look.refresh(config());
        MapleTheme t = theme();
        MapleTooltip.beginFrame(this);
        if (activeTab() != null) drawHeader(g, t);
        drawSurfaces(g, mx, my, delta, t);
        super.render(g, mx, my, delta);
        drawOverlay(g, mx, my, delta, t);
        if (chrome != null) chrome.drawOverlay(g, mx, my, t);
        if (chrome == null || !chrome.isNotificationsOpen()) {
            MapleTooltip.renderTracked(g, font, width, height, t);
        }
        float open = Motion.off() ? 1f : Anim.easeOut((Anim.now() - openedAt) / 180f);
        if (open < 1f) McCanvas.of(g).fill(0, 0, width, height, Gfx.withAlpha(0xFF000000, Math.round((1f - open) * 90)));
        dev.mapleclient.core.perf.PerfMeter.MENU.end();
        dev.mapleclient.core.perf.PerfOverlay.draw(dev.mapleclient.client.render.McCanvas.of(g), height);
        McInput.INSTANCE.endFrame();
    }

    /** Panels, cards and static text. Widgets are drawn after this. */
    protected abstract void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t);
    /** Anything that must sit above the widgets. */
    protected void drawOverlay(GuiGraphics g, int mx, int my, float delta, MapleTheme t) { }

    @Override public final void mouseMoved(double x, double y) { McInput.INSTANCE.mouseMoved(x, y); super.mouseMoved(x, y); }

    @Override public final boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        McInput.INSTANCE.mousePressed(event);
        if (chrome != null && chrome.mouseClicked(event.x(), event.y(), event.button())) return true;
        if (SettingsPanel.routeClick(event.x(), event.y(), event.button())) return true;
        return onMouseClicked(event, doubleClick);
    }

    @Override public final boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        McInput.INSTANCE.mouseReleased(event);
        return onMouseReleased(event);
    }

    @Override public final boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        McInput.INSTANCE.mouseMoved(event.x(), event.y());
        return onMouseDragged(event, dx, dy);
    }

    @Override public final boolean mouseScrolled(double x, double y, double h, double v) {
        McInput.INSTANCE.mouseScrolled(x, y, h, v);
        if (SettingsPanel.routeScroll(x, y, v)) return true;
        return onMouseScrolled(x, y, h, v);
    }

    @Override public final boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        McInput.INSTANCE.keyPressed(event);
        if (chrome != null && chrome.keyPressed(event.key())) return true;
        if (SettingsPanel.routeKey(event.key())) return true;
        return onKeyPressed(event);
    }

    @Override public final boolean keyReleased(net.minecraft.client.input.KeyEvent event) {
        McInput.INSTANCE.keyReleased(event);
        return onKeyReleased(event);
    }

    protected boolean onMouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) { return super.mouseClicked(event, doubleClick); }
    protected boolean onMouseReleased(net.minecraft.client.input.MouseButtonEvent event) { return super.mouseReleased(event); }
    protected boolean onMouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) { return super.mouseDragged(event, dx, dy); }
    protected boolean onMouseScrolled(double x, double y, double h, double v) { return super.mouseScrolled(x, y, h, v); }
    protected boolean onKeyReleased(net.minecraft.client.input.KeyEvent event) { return super.keyReleased(event); }

    protected boolean onKeyPressed(net.minecraft.client.input.KeyEvent event) {
        if (event.key() == Keys.RIGHT_SHIFT && !(getFocused() instanceof net.minecraft.client.gui.components.EditBox box && box.isFocused())) {
            closeAll();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override public void removed() { MapleTooltip.reset(); super.removed(); }

    @Override public void onClose() { MapleTooltip.reset(); SettingsPanel.closeOpenDropdown(); McInput.INSTANCE.reset(); minecraft.setScreen(parent); }
}
