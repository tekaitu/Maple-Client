package dev.mapleclient.client.ui;

import dev.mapleclient.client.HudEditorScreen;
import dev.mapleclient.client.MapleDashboardScreen;
import dev.mapleclient.client.MapleJoinMultiplayerScreen;
import dev.mapleclient.client.MapleMenuScreen;
import dev.mapleclient.client.SocialScreen;
import dev.mapleclient.client.WardrobeScreen;
import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.layout.MenuLayout;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.Brand;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerSkin;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Unified Maple screen chrome shared across all full Maple menus:
 * <ul>
 *   <li>Top bar: Maple mark + crisp uppercase section title on the left; player avatar chip, notification bell,
 *       Appearance shortcut, and HUD Editor shortcut on the right.</li>
 *   <li>Tab strip directly above the active container: expanded active ember tab + compact icon navigation tiles
 *       and a right-aligned subtle dark-red close button.</li>
 * </ul>
 */
public final class MapleChrome {
    public enum Section {
        MODS("MODS", Icons.GRID),
        APPEARANCE("APPEARANCE", Icons.DROPLET),
        PROFILES("PROFILES", Icons.LAYERS),
        WARDROBE("COSMETICS", Icons.COSMETICS),
        SOCIAL("FRIENDS", Icons.CHAT),
        HOME("HOME", Icons.BOX),
        MULTIPLAYER("SERVERS", Icons.MULTIPLAYER);

        public final String title;
        public final int icon;
        Section(String title, int icon) { this.title = title; this.icon = icon; }
    }

    private static final DateTimeFormatter CLOCK_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final Screen host;
    private final Section active;
    private final Screen rootParent;
    private final Runnable onClose;
    private final Consumer<Section> localSwitch;
    private final MapleNotificationTray notifications;

    private int stageLeft, stageW, headerY, tabY;
    private boolean compact;
    private MenuLayout.Rect bellRect;
    private final Supplier<PlayerSkin> skinLookup;
    private final String playerName;

    public MapleChrome(Screen host, Section active, Screen rootParent, Runnable onClose, Consumer<Section> localSwitch) {
        this.host = host;
        this.active = active;
        this.rootParent = rootParent;
        this.onClose = onClose;
        this.localSwitch = localSwitch;
        Minecraft mc = Minecraft.getInstance();
        this.playerName = mc.getUser() == null ? "Player" : mc.getUser().getName();
        this.skinLookup = mc.getSkinManager().createLookup(mc.getGameProfile(), false);
        this.notifications = new MapleNotificationTray(convId -> mc.setScreen(new SocialScreen(rootParent).withConversation(convId)));
    }

    public static int reserve(int sw, int sh) {
        return (sw < 360 || sh < 210) ? 34 : 74;
    }

    public int tabBottom() { return tabY + (compact ? 22 : 24); }

    public void attach(int alignedLeft, int alignedW, Consumer<AbstractWidget> add) {
        Minecraft mc = Minecraft.getInstance();
        int sw = host.width, sh = host.height;
        compact = sw < 360 || sh < 210;
        int margin = compact ? 6 : 12;
        stageW = alignedW > 0 ? Math.min(alignedW, sw - margin * 2) : Math.min(680, sw - margin * 2);
        stageLeft = alignedW > 0 ? Math.max(margin, alignedLeft) : (sw - stageW) / 2;
        headerY = compact ? 5 : 10;
        int topBtnSize = compact ? 20 : 24;
        tabY = compact ? headerY : (headerY + topBtnSize + 10);

        if (!compact) {
            int gap = 5;
            int right = sw - margin;
            add.accept(MapleIconButton.widget(right - topBtnSize, headerY, topBtnSize, Icons.HUD, "Edit HUD Layout",
                b -> mc.setScreen(rootParent instanceof HudEditorScreen ? rootParent : new HudEditorScreen(host))));
            right -= topBtnSize + gap;
            add.accept(MapleIconButton.widget(right - topBtnSize, headerY, topBtnSize, Icons.DROPLET, "Appearance & Themes",
                b -> openSection(Section.APPEARANCE)));
            right -= topBtnSize + gap;
            bellRect = new MenuLayout.Rect(right - topBtnSize, headerY, topBtnSize, topBtnSize);
            MapleButton bellBtn = MapleIconButton.widget(bellRect.x(), bellRect.y(), topBtnSize, Icons.BELL, "Notifications",
                b -> notifications.toggle(bellRect.right(), bellRect.bottom() + 6, sw, sh));
            bellBtn.withAlertDot(MapleNotificationIndicator.hasAlerts());
            add.accept(bellBtn);
        } else {
            bellRect = null;
        }

        // Tab strip row aligned cleanly to [stageLeft .. stageLeft + stageW]
        int tabH = compact ? 20 : 24;
        int closeW = compact ? 22 : 26;
        add.accept(new CloseTile(stageLeft + stageW - closeW, tabY, closeW, tabH, onClose));

        Section[] tabs = Section.values();
        int gap = compact ? 3 : 5;
        int availTabsW = stageW - closeW - 8;
        int iconTabW = compact ? 22 : 30;
        int activeExtra = compact ? 36 : Math.max(66, MapleUi.headingWidth(mc.font, active.title) + 28);
        int needed = activeExtra + (tabs.length - 1) * (iconTabW + gap);
        boolean showActiveLabel = needed <= availTabsW;
        if (!showActiveLabel) activeExtra = iconTabW;

        int x = stageLeft;
        boolean inWorld = mc.level != null;
        for (Section s : tabs) {
            int w = (s == active && showActiveLabel) ? Math.min(activeExtra, Math.max(iconTabW, availTabsW - (tabs.length - 1) * (iconTabW + gap))) : iconTabW;
            if (x + w > stageLeft + availTabsW) break;
            boolean disabled = s == Section.MULTIPLAYER && inWorld;
            TabTile tile = new TabTile(x, tabY, w, tabH, s, s == active, showActiveLabel && s == active, () -> openSection(s));
            if (disabled) {
                tile.active = false;
                tile.mapleTooltip = "Leave the world to browse servers";
            } else if (!(showActiveLabel && s == active)) {
                tile.mapleTooltip = s.title;
            }
            if (s == Section.SOCIAL && MapleNotificationIndicator.hasAlerts()) {
                tile.alert = true;
            }
            add.accept(tile);
            x += w + gap;
        }
    }

    private void openSection(Section s) {
        if (s == active && localSwitch == null) return;
        if (localSwitch != null && (s == Section.MODS || s == Section.APPEARANCE || s == Section.PROFILES)) {
            localSwitch.accept(s);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Screen back = rootParent;
        switch (s) {
            case MODS -> mc.setScreen(new MapleMenuScreen(back));
            case APPEARANCE -> mc.setScreen(new MapleMenuScreen(back).withAppearance());
            case PROFILES -> mc.setScreen(new MapleMenuScreen(back, true));
            case WARDROBE -> mc.setScreen(new WardrobeScreen(back));
            case SOCIAL -> mc.setScreen(new SocialScreen(back));
            case HOME -> mc.setScreen(new MapleDashboardScreen(back));
            case MULTIPLAYER -> { if (mc.level == null) mc.setScreen(new MapleJoinMultiplayerScreen(back)); }
        }
    }

    public void drawHeader(GuiGraphics g, MapleTheme t) {
        if (compact) return;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int margin = 12;
        int markSize = 20;
        int markX = Math.max(margin, stageLeft);
        int markY = headerY + (24 - markSize) / 2;
        MapleAssetTextures.drawMark(g, markX, markY, markSize, markSize, t.light ? t.accent : t.accentLight);

        String headerTitle = Brand.NAME.toUpperCase(java.util.Locale.ROOT);
        int titleX = markX + markSize + 9;
        int titleY = headerY + (24 - MapleUi.LINE) / 2;
        MapleUi.headingText(g, font, headerTitle, titleX, titleY, t.text);

        // Subtle live local time pill beside title when roomy
        int afterTitle = titleX + MapleUi.headingWidth(font, headerTitle) + 10;
        String timeStr = CLOCK_FMT.format(LocalTime.now());
        int timeW = MapleUi.smallWidth(font, timeStr) + 22;
        if (bellRect != null && afterTitle + timeW + 180 < bellRect.x()) {
            int chipY = headerY + 3;
            Gfx.fillRound(g, afterTitle, chipY, timeW, 18, 5, t.cardSurface);
            Gfx.strokeRound(g, afterTitle, chipY, timeW, 18, 5, 0.5f, t.border);
            Glyphs.draw(g, Icons.CLOCK, afterTitle + 5, chipY + 4, 10, t.muted);
            MapleUi.smallText(g, font, timeStr, afterTitle + 17, chipY + 5, t.muted, false);
        }

        // Right player identity chip left of notification bell
        if (bellRect != null) {
            MaplePlatformState.Snapshot snap = MaplePlatformState.current();
            boolean verifiedLeaf = snap.signedIn() && snap.verifiedPlayer();
            int nameW = MapleUi.bodyWidth(font, playerName);
            int chipW = 6 + 14 + 6 + (verifiedLeaf ? 16 : 0) + nameW + 10;
            int chipX = bellRect.x() - 6 - chipW;
            if (chipX > afterTitle + 8) {
                MenuLayout.Rect chipRect = new MenuLayout.Rect(chipX, headerY, chipW, 24);
                MapleNavigationBar.drawProfileChip(g, font, chipRect, skinLookup.get(), playerName, false, t);
            }
        }
    }

    public void drawOverlay(GuiGraphics g, int mx, int my, MapleTheme t) {
        if (notifications.isOpen()) {
            notifications.render(g, Minecraft.getInstance().font, mx, my, t);
        }
    }

    public boolean isNotificationsOpen() { return notifications.isOpen(); }

    public void openNotifications() {
        if (bellRect != null) notifications.open(bellRect.right(), bellRect.bottom() + 6, host.width, host.height);
        else notifications.open(host.width - 12, 34, host.width, host.height);
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (notifications.isOpen()) {
            if (notifications.mouseClicked(mx, my, button)) return true;
        }
        return false;
    }

    public boolean keyPressed(int key) {
        if (notifications.isOpen() && key == Keys.ESCAPE) {
            notifications.close();
            return true;
        }
        return false;
    }

    private static final class TabTile extends Button {
        private final Section section;
        private final boolean selected;
        private final boolean showLabel;
        boolean alert;
        String mapleTooltip;
        private float hover;
        private final dev.mapleclient.core.anim.Anim.Clock clock = new dev.mapleclient.core.anim.Anim.Clock();

        TabTile(int x, int y, int w, int h, Section section, boolean selected, boolean showLabel, Runnable action) {
            super(x, y, w, h, Component.literal(section.title), b -> action.run(), DEFAULT_NARRATION);
            this.section = section;
            this.selected = selected;
            this.showLabel = showLabel;
        }

        @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
            MapleTheme t = Look.CURRENT;
            float dt = clock.tick();
            hover = dev.mapleclient.core.anim.Anim.approach(hover, isHoveredOrFocused() && active ? 1f : 0f, dt, 18f);

            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            float r = 6f;
            int fill;
            int border;
            int ink;
            if (selected) {
                fill = Gfx.mix(t.accent, t.accentLight, hover * 0.25f);
                border = Gfx.withAlpha(0xFFFFFFFF, 0x38);
                ink = t.onAccent;
            } else {
                fill = !active ? Gfx.scaleAlpha(t.cardSurface, 0.55f) : Gfx.mix(t.cardSurface, t.cardHoverFill, hover);
                border = hover > 0.05f ? t.elevatedBorder : t.border;
                ink = !active ? Gfx.scaleAlpha(t.muted, 0.5f) : (hover > 0.1f ? t.text : t.muted);
            }

            Gfx.fillRound(g, x, y, w, h, r, fill);
            if (t.glass && active) MapleUi.glassSheen(g, x, y, w, h, r, selected ? 0x26 : 0x10);
            Gfx.strokeRound(g, x, y, w, h, r, 0.5f, border);

            int is = Math.min(13, h - 8);
            Font font = Minecraft.getInstance().font;
            if (showLabel) {
                int labelW = MapleUi.headingWidth(font, section.title);
                int totalW = is + 6 + labelW;
                int sx = x + Math.max(6, (w - totalW) / 2);
                Glyphs.draw(g, section.icon, sx, y + (h - is) / 2, is, ink);
                MapleUi.headingText(g, font, section.title, sx + is + 6, y + (h - MapleUi.LINE) / 2, ink);
            } else {
                Glyphs.draw(g, section.icon, x + (w - is) / 2, y + (h - is) / 2, is, ink);
            }

            if (alert && !selected) {
                MapleNotificationIndicator.drawDot(g, x + w - 7, y + 2, 5, t);
            }
            if (isHovered() && mapleTooltip != null && !mapleTooltip.isBlank()) {
                MapleTooltip.track(this, mapleTooltip, mx, my);
            }
        }
    }

    private static final class CloseTile extends Button {
        private float hover;
        private final dev.mapleclient.core.anim.Anim.Clock clock = new dev.mapleclient.core.anim.Anim.Clock();

        CloseTile(int x, int y, int w, int h, Runnable action) {
            super(x, y, w, h, Component.literal("Close"), b -> action.run(), DEFAULT_NARRATION);
        }

        @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
            MapleTheme t = Look.CURRENT;
            hover = dev.mapleclient.core.anim.Anim.approach(hover, isHoveredOrFocused() ? 1f : 0f, clock.tick(), 20f);
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            int fill = Gfx.mix(t.dangerBg, Gfx.withAlpha(t.danger, 0xCC), hover);
            int border = Gfx.mix(t.dangerBorder, t.danger, hover);
            int ink = Gfx.mix(t.dangerText, 0xFFFFFFFF, hover);
            Gfx.fillRound(g, x, y, w, h, 6f, fill);
            Gfx.strokeRound(g, x, y, w, h, 6f, 0.5f, border);
            int is = Math.min(11, h - 10);
            Glyphs.draw(g, Icons.CLOSE, x + (w - is) / 2, y + (h - is) / 2, is, ink);
            if (isHovered()) {
                MapleTooltip.track(this, "Close (Esc / Right Shift)", mx, my);
            }
        }
    }
}
