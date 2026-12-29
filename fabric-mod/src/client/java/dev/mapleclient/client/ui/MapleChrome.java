package dev.mapleclient.client.ui;

import dev.mapleclient.client.HudEditorScreen;
import dev.mapleclient.client.MapleDashboardScreen;
import dev.mapleclient.client.MapleMenus;
import dev.mapleclient.client.PlatformOpen;
import dev.mapleclient.client.SocialScreen;
import dev.mapleclient.client.WardrobeScreen;
import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.bridge.MapleSocialClient;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.layout.MenuLayout;
import dev.mapleclient.core.layout.SocialLayout;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.Brand;
import dev.mapleclient.core.theme.MapleDesignTokens;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.runtime.RuntimeEnvironment;
import dev.mapleclient.core.ui.Buttons;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Unified Maple top header shared across all full Maple menus:
 * <ul>
 *   <li>Left: Maple leaf emblem, brand wordmark, and clickable client version badge.</li>
 *   <li>Center: Sleek segmented navigation bar (Home, Wardrobe, Friends, Settings) with active accent glow &amp; underline.</li>
 *   <li>Right: Interactive player status dropdown pill, Discord link, Website link, Notification bell, utility menu, and Close button.</li>
 * </ul>
 */
public final class MapleChrome {
    public enum Section {
        MODS("Settings", Icons.SETTINGS),
        APPEARANCE("Appearance", Icons.DROPLET),
        PROFILES("Profiles", Icons.LAYERS),
        WARDROBE("Wardrobe", Icons.COSMETICS),
        SOCIAL("Friends", Icons.CHAT),
        HOME("Home", Icons.HOME),
        MULTIPLAYER("Servers", Icons.SERVER);

        public final String title;
        public final int icon;
        Section(String title, int icon) { this.title = title; this.icon = icon; }
    }

    public static final String DISCORD_URL = "https://discord.gg/tWmvXNP7Af";
    public static final String WEBSITE_URL = "https://mapleclient.net";

    static final Section[] PRIMARY_TABS = { Section.HOME, Section.MULTIPLAYER, Section.WARDROBE, Section.SOCIAL, Section.MODS };

    private final Screen host;
    private final Section active;
    private final Screen rootParent;
    private final Runnable onClose;
    private final Consumer<Section> localSwitch;
    private final MapleNotificationTray notifications;

    private int stageLeft, stageW, headerY, barH;
    private boolean compact;
    private MenuLayout.Rect barRect;
    private MenuLayout.Rect versionRect;
    private MenuLayout.Rect navContainerRect;
    private MenuLayout.Rect profileRect;
    private MenuLayout.Rect bellRect;
    private MenuLayout.Rect menuRect;
    private String modVersion = "1.2.0";
    private String brandText = "MAPLE CLIENT";

    private final MapleProfileMenu profileMenu;
    private boolean utilityMenuOpen;
    private MenuLayout.Rect utilityPopoverRect;
    private final MenuLayout.Rect[] utilityActionRects = new MenuLayout.Rect[6];

    private final Supplier<PlayerSkin> skinLookup;
    private final String playerName;

    public MapleChrome(Screen host, Section active, Screen rootParent, Runnable onClose, Consumer<Section> localSwitch) {
        this.host = host;
        this.active = active;
        this.rootParent = rootParent;
        this.onClose = onClose;
        this.localSwitch = localSwitch;
        Minecraft mc = Minecraft.getInstance();
        this.playerName = dev.mapleclient.client.mod.PvpHooks.ownName();
        this.skinLookup = mc.getSkinManager().createLookup(mc.getGameProfile(), false);
        this.profileMenu = new MapleProfileMenu(playerName, skinLookup, java.util.List.of(
            new MapleProfileMenu.Action("Maple Home", Icons.HOME, () -> openSection(Section.HOME)),
            new MapleProfileMenu.Action("Friends & Chat", Icons.CHAT, () -> openSection(Section.SOCIAL)),
            new MapleProfileMenu.Action("Themes & Appearance", Icons.DROPLET, () -> openSection(Section.APPEARANCE))));
        this.notifications = new MapleNotificationTray(convId -> mc.setScreen(new SocialScreen(rootParent).withConversation(convId)));
        this.modVersion = RuntimeEnvironment.coreVersion();
    }

    public static int reserve(int sw, int sh) {
        return (sw < 360 || sh < 210) ? 30 : 44;
    }

    public int tabBottom() {
        return headerY + barH;
    }

    public void attach(int alignedLeft, int alignedW, Consumer<AbstractWidget> add) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int sw = host.width, sh = host.height;
        compact = sw < 360 || sh < 210;
        int margin = compact ? MapleDesignTokens.PAGE_MARGIN_COMPACT : MapleDesignTokens.PAGE_MARGIN;
        stageW = alignedW > 0 ? Math.min(alignedW, sw - margin * 2) : Math.min(MapleDesignTokens.CONTENT_MAX_WIDTH, sw - margin * 2);
        stageLeft = alignedW > 0 ? Math.max(margin, alignedLeft) : (sw - stageW) / 2;
        headerY = compact ? 4 : 5;
        barH = compact ? 26 : 34;
        barRect = new MenuLayout.Rect(stageLeft, headerY, stageW, barH);
        profileMenu.close();
        utilityMenuOpen = false;
        versionRect = navContainerRect = profileRect = bellRect = menuRect = null;
        brandText = stageW >= 490 ? "MAPLE CLIENT" : "MAPLE";
        if (compact) { attachCompact(mc, add); return; }

        int size = 22, gap = 4, by = headerY + (barH - size) / 2;
        int right = stageLeft + stageW - 2;
        add.accept(new CloseTile(right - size, by, size, size, onClose));
        right -= size + gap;
        menuRect = new MenuLayout.Rect(right - size, by, size, size);
        add.accept(new ActionTile(menuRect.x(), by, size, Icons.LIST, "More Maple actions", false, () -> {
            profileMenu.close(); notifications.close(); utilityMenuOpen = !utilityMenuOpen;
        }));
        right -= size + gap;
        bellRect = new MenuLayout.Rect(right - size, by, size, size);
        MapleButton bell = MapleIconButton.widget(bellRect.x(), by, size, Icons.BELL, "Notifications", b -> {
            profileMenu.close();
            utilityMenuOpen = false;
            notifications.toggle(bellRect.right(), bellRect.bottom() + 6, sw, sh);
        });
        bell.withAlertDot(MapleNotificationIndicator.hasAlerts()); add.accept(bell);
        right -= size + gap;
        int chipW = stageW >= 700 ? Math.min(136, MapleNavigationBar.profileChipWidth(font, size, playerName, true)) : 30;
        profileRect = new MenuLayout.Rect(right - chipW, by, chipW, size);
        add.accept(new InvisibleButton(profileRect.x(), by, chipW, size, "Account & Online Status", () -> {
            utilityMenuOpen = false; notifications.close(); profileMenu.toggle();
        }));
        right -= chipW + 10;
        int brandW = 18 + 6 + MapleUi.headingWidth(font, brandText);
        int left = stageLeft + brandW + 14;
        int available = right - left;
        Section selected = resolvePrimaryActive();
        int[] widths = new int[PRIMARY_TABS.length];
        int total = 0;
        for (int i = 0; i < widths.length; i++) {
            widths[i] = MapleUi.bodyWidth(font, PRIMARY_TABS[i].title) + 24;
            total += widths[i];
        }
        int navGaps = (widths.length - 1) * 5;
        total += navGaps;
        boolean labels = total <= available;
        if (!labels) {
            int each = Math.max(20, Math.min(28, available / widths.length));
            java.util.Arrays.fill(widths, each);
            total = each * widths.length + navGaps;
        }
        int x = left + Math.max(0, (available - total) / 2);
        for (int i = 0; i < widths.length; i++) {
            Section section = PRIMARY_TABS[i];
            TabTile tile = new TabTile(x, headerY + 2, widths[i], barH - 4, section, section == selected, labels, () -> openSection(section));
            if (!labels) tile.mapleTooltip = section.title;
            if (section == Section.SOCIAL && MapleNotificationIndicator.hasAlerts()) tile.alert = true;
            add.accept(tile); x += widths[i] + 5;
        }
    }
    private void attachCompact(Minecraft mc, Consumer<AbstractWidget> add) {
        int tabH = 20;
        int closeW = 22;
        add.accept(new CloseTile(stageLeft + stageW - closeW, headerY + 1, closeW, tabH, onClose));
        int bellSize = 20;
        bellRect = new MenuLayout.Rect(stageLeft + stageW - closeW - 4 - bellSize, headerY + 1, bellSize, tabH);
        MapleButton bellBtn = MapleIconButton.widget(bellRect.x(), bellRect.y(), bellSize, Icons.BELL, "Notifications",
            b -> notifications.toggle(bellRect.right(), bellRect.bottom() + 4, host.width, host.height));
        bellBtn.withAlertDot(MapleNotificationIndicator.hasAlerts());
        add.accept(bellBtn);

        Section resolvedActive = resolvePrimaryActive();
        int gap = 3;
        int availTabsW = stageLeft + stageW - closeW - bellSize - 12 - stageLeft;
        int iconTabW = 22;
        int activeExtra = Math.max(44, MapleUi.bodyWidth(mc.font, resolvedActive.title) + 22);
        int needed = activeExtra + (PRIMARY_TABS.length - 1) * (iconTabW + gap);
        boolean showActiveLabel = needed <= availTabsW;
        if (!showActiveLabel) activeExtra = iconTabW;

        int x = stageLeft;
        for (Section s : PRIMARY_TABS) {
            boolean selected = s == resolvedActive;
            int w = (selected && showActiveLabel) ? activeExtra : iconTabW;
            if (x + w > stageLeft + availTabsW) break;
            TabTile tile = new TabTile(x, headerY + 1, w, tabH, s, selected, showActiveLabel && selected, () -> openSection(s));
            if (!(showActiveLabel && selected)) tile.mapleTooltip = s.title;
            if (s == Section.SOCIAL && MapleNotificationIndicator.hasAlerts()) tile.alert = true;
            add.accept(tile);
            x += w + gap;
        }
    }

    private Section resolvePrimaryActive() {
        if (active == Section.APPEARANCE || active == Section.PROFILES) {
            return Section.MODS;
        }
        return active;
    }

    private void openSection(Section s) {
        profileMenu.close();
        utilityMenuOpen = false;
        notifications.close();
        if (s == active && localSwitch == null) return;
        if (localSwitch != null && (s == Section.MODS || s == Section.APPEARANCE || s == Section.PROFILES)) {
            localSwitch.accept(s);
            return;
        }
        open(s, rootParent);
    }

    /** @param back where the page's close button leads */
    static void open(Section s, Screen back) {
        Minecraft mc = Minecraft.getInstance();
        switch (s) {
            case MODS -> mc.setScreen(MapleMenus.mods(back));
            case APPEARANCE -> mc.setScreen(MapleMenus.appearance(back));
            case PROFILES -> mc.setScreen(MapleMenus.profiles(back));
            case WARDROBE -> mc.setScreen(new WardrobeScreen(back));
            case SOCIAL -> mc.setScreen(new SocialScreen(back));
            case HOME -> mc.setScreen(new MapleDashboardScreen(back));
            case MULTIPLAYER -> mc.setScreen(new JoinMultiplayerScreen(back));
        }
    }

    public void drawHeader(GuiGraphics g, MapleTheme t) {
        if (barRect == null) return;
        if (compact) {
            Gfx.fillRound(g, barRect.x() - 3, barRect.y() - 1, barRect.w() + 6, 24, 8, t.panel);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int ink = t.light ? t.accent : t.accentLight;
        int x = barRect.x(), y = barRect.y(), w = barRect.w(), h = barRect.h();
        // A single navigation rail leaves the panorama and each page's composition visible.
        Gfx.fillRound(g, x, y, w, h, 8, t.panel);
        MapleAssetTextures.drawMark(g, x + 8, y + (h - 18) / 2, 18, 18, ink);
        MapleUi.headingText(g, font, brandText, x + 32, y + (h - MapleUi.LINE) / 2 + 2, t.text);
        Gfx.fillRound(g, x + 5, y + h - 1, w - 10, 1, 0.5f, t.border);
        if (profileRect != null) {
            double mx = mc.mouseHandler.xpos() * host.width / Math.max(1, mc.getWindow().getScreenWidth());
            double my = mc.mouseHandler.ypos() * host.height / Math.max(1, mc.getWindow().getScreenHeight());
            if (profileRect.w() < 52) {
                boolean hover = profileMenu.isOpen() || profileRect.contains(mx, my);
                Gfx.fillRound(g, profileRect.x(), profileRect.y(), profileRect.w(), profileRect.h(), 7, hover ? t.cardHoverFill : t.cardSurface);
                Gfx.strokeRound(g, profileRect.x(), profileRect.y(), profileRect.w(), profileRect.h(), 7, 0.5f, hover ? t.accent : t.border);
                MapleAvatar.drawWithStatus(g, skinLookup.get(), playerName, profileRect.x() + (profileRect.w() - profileRect.h() + 6) / 2, profileRect.y() + 3, profileRect.h() - 6,
                    MaplePlatformState.current().signedIn() ? MapleNavigationBar.statusColor(MapleSocialClient.selfStatus(), t) : 0, t);
            } else {
                MapleNavigationBar.drawProfileChip(g, font, profileRect, skinLookup.get(), playerName, profileMenu.isOpen() || profileRect.contains(mx, my), true, t);
            }
        }
    }
    public void drawOverlay(GuiGraphics g, int mx, int my, MapleTheme t) {
        if (profileMenu.isOpen()) {
            profileMenu.render(g, Minecraft.getInstance().font, profileRect, mx, my, host.width, host.height, t);
        } else if (utilityMenuOpen) {
            drawUtilityPopover(g, mx, my, t);
        } else if (notifications.isOpen()) {
            notifications.render(g, Minecraft.getInstance().font, mx, my, t);
        }
    }

    private void drawUtilityPopover(GuiGraphics g, int mx, int my, MapleTheme t) {
        if (menuRect == null) return;
        Font font = Minecraft.getInstance().font;
        Minecraft mc = Minecraft.getInstance();
        int popW = 166;
        int popH = 126;
        MenuLayout.Rect r = SocialLayout.clampedPopover(menuRect.right() - popW, menuRect.bottom() + 6, popW, popH, host.width, host.height);
        utilityPopoverRect = r;
        MaplePanel.popup(g, r.x(), r.y(), r.w(), r.h(), 10, t);

        int accentInk = t.light ? t.accent : t.accentLight;
        String[] labels = {
            "Edit HUD Layout",
            "Themes & Appearance",
            "Profiles",
            "Multiplayer Servers",
            "Maple Discord",
            "mapleclient.net"
        };
        int[] icons = { Icons.HUD, Icons.DROPLET, Icons.LAYERS, Icons.SERVER, Icons.CHAT, Icons.EXTERNAL };
        int ay = r.y() + 6;
        for (int i = 0; i < labels.length; i++) {
            if (i == 4) {
                MaplePanel.divider(g, r.x() + 8, ay + 1, r.w() - 16, t);
                ay += 5;
            }
            MenuLayout.Rect row = new MenuLayout.Rect(r.x() + 6, ay, r.w() - 12, 17);
            utilityActionRects[i] = row;
            boolean hover = row.contains(mx, my);
            if (hover) Gfx.fillRound(g, row.x(), row.y(), row.w(), row.h(), 5, t.cardHoverFill);
            int iconCol = hover ? accentInk : t.muted;
            int textCol = hover ? t.text : t.muted;
            Glyphs.draw(g, icons[i], row.x() + 6, row.y() + 3, 10, iconCol);
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, labels[i], Math.max(20, row.w() - 26)), row.x() + 21, row.y() + 4, textCol, false);
            ay += 18;
        }
    }

    public boolean isNotificationsOpen() {
        return notifications.isOpen();
    }

    public void openNotifications() {
        profileMenu.close();
        utilityMenuOpen = false;
        if (bellRect != null) notifications.open(bellRect.right(), bellRect.bottom() + 6, host.width, host.height);
        else notifications.open(host.width - 12, 34, host.width, host.height);
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (profileMenu.isOpen() && profileMenu.mouseClicked(mx, my, button, profileRect)) return true;
        if (utilityMenuOpen) {
            if (button == 0 && utilityPopoverRect != null && utilityPopoverRect.contains(mx, my)) {
                Minecraft mc = Minecraft.getInstance();
                for (int i = 0; i < utilityActionRects.length; i++) {
                    if (utilityActionRects[i] != null && utilityActionRects[i].contains(mx, my)) {
                        utilityMenuOpen = false;
                        switch (i) {
                            case 0 -> mc.setScreen(rootParent instanceof HudEditorScreen ? rootParent : new HudEditorScreen(host));
                            case 1 -> openSection(Section.APPEARANCE);
                            case 2 -> openSection(Section.PROFILES);
                            case 3 -> openSection(Section.MULTIPLAYER);
                            case 4 -> PlatformOpen.link(host, DISCORD_URL);
                            case 5 -> PlatformOpen.link(host, WEBSITE_URL);
                        }
                        return true;
                    }
                }
                return true;
            }
            utilityMenuOpen = false;
            if (menuRect != null && menuRect.contains(mx, my)) return true;
        }
        if (notifications.isOpen()) {
            if (notifications.mouseClicked(mx, my, button)) return true;
            if (bellRect != null && bellRect.contains(mx, my)) return true;
        }
        return false;
    }

    public boolean keyPressed(int key) {
        if (key == Keys.ESCAPE) {
            if (profileMenu.isOpen()) { profileMenu.close(); return true; }
            if (utilityMenuOpen) { utilityMenuOpen = false; return true; }
            if (notifications.isOpen()) { notifications.close(); return true; }
        }
        return false;
    }

    static final class TabTile extends Button {
        private final Section section;
        private final boolean selected;
        private final boolean showLabel;
        boolean alert;
        String mapleTooltip;
        private float hover, selectedBlend;
        private final Anim.Clock clock = new Anim.Clock();

        TabTile(int x, int y, int w, int h, Section section, boolean selected, boolean showLabel, Runnable action) {
            super(x, y, w, h, Component.literal(section.title), b -> action.run(), DEFAULT_NARRATION);
            this.section = section;
            this.selected = selected;
            this.showLabel = showLabel;
            this.selectedBlend = selected ? 1f : 0f;
        }

        @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
            MapleTheme t = Look.CURRENT;
            float dt = clock.tick();
            hover = Motion.approach(hover, isHoveredOrFocused() && active ? 1f : 0f, dt, 18f);
            selectedBlend = Motion.approach(selectedBlend, selected ? 1f : 0f, dt, 18f);

            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            Buttons.Ink ink = MapleComponentKit.button(g, x + 1, y + 1, w - 2, h - 3, MapleDesignTokens.RADIUS_CONTROL,
                Buttons.Variant.NAV, new MapleComponentKit.State(active, isHovered(), isFocused(), false, selected),
                hover, 0f, selectedBlend, t);
            Font font = Minecraft.getInstance().font;
            if (showLabel) {
                String label = section.title;
                MapleUi.text(g, font, label, x + (w - MapleUi.bodyWidth(font, label)) / 2, y + (h - MapleUi.LINE) / 2, ink.text(), false);
            } else {
                Glyphs.draw(g, section.icon, x + (w - 12) / 2, y + (h - 12) / 2, 12, ink.icon());
            }            if (alert && !selected) {
                MapleNotificationIndicator.drawDot(g, x + w - 7, y + 2, 5, t);
            }
            if (isHovered() && mapleTooltip != null && !mapleTooltip.isBlank()) {
                MapleTooltip.track(this, mapleTooltip, mx, my);
            }
        }
    }

    static final class ActionTile extends Button {
        private final int glyph;
        private final String tip;
        private final boolean alert;
        private float hover;
        private final Anim.Clock clock = new Anim.Clock();

        ActionTile(int x, int y, int size, int glyph, String tip, boolean alert, Runnable action) {
            super(x, y, size, size, Component.empty(), b -> action.run(), DEFAULT_NARRATION);
            this.glyph = glyph;
            this.tip = tip;
            this.alert = alert;
        }

        @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
            MapleTheme t = Look.CURRENT;
            hover = Motion.approach(hover, isHoveredOrFocused() ? 1f : 0f, clock.tick(), 20f);
            int x = getX(), y = getY(), size = getWidth();
            Buttons.Ink ink = MapleComponentKit.button(g, x, y, size, size, MapleDesignTokens.RADIUS_CONTROL, Buttons.Variant.ICON,
                new MapleComponentKit.State(active, isHovered(), isFocused(), false, false), hover, 0f, 0f, t);
            int is = Math.max(9, Math.round(size * 0.55f));
            Glyphs.draw(g, glyph, x + (size - is) / 2, y + (size - is) / 2, is, ink.icon());
            if (alert) MapleNotificationIndicator.drawDot(g, x + size - 7, y + 2, 5, t);
            if (isHovered() && tip != null) MapleTooltip.track(this, tip, mx, my);
        }
    }

    /** Clean Discord controller badge rendered directly with crisp Maple geometry. */
    private static final class DiscordTile extends Button {
        private final String tip;
        private float hover;
        private final Anim.Clock clock = new Anim.Clock();

        DiscordTile(int x, int y, int size, String tip, Runnable action) {
            super(x, y, size, size, Component.empty(), b -> action.run(), DEFAULT_NARRATION);
            this.tip = tip;
        }

        @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
            MapleTheme t = Look.CURRENT;
            hover = Motion.approach(hover, isHoveredOrFocused() ? 1f : 0f, clock.tick(), 20f);
            int x = getX(), y = getY(), size = getWidth();
            Buttons.Ink ink = MapleComponentKit.button(g, x, y, size, size, MapleDesignTokens.RADIUS_CONTROL, Buttons.Variant.ICON,
                new MapleComponentKit.State(active, isHovered(), isFocused(), false, false), hover, 0f, 0f, t);
            int discordInk = hover > 0.1f ? 0xFF818CF8 : ink.icon();
            int bx = x + (size - 12) / 2;
            int by = y + (size - 9) / 2;
            Gfx.fillRound(g, bx, by, 12, 9, 3f, discordInk);
            int eyeColor = Gfx.withAlpha(t.panel | 0xFF000000, 0xFF);
            Gfx.fillRound(g, bx + 3, by + 3, 2, 3, 1f, eyeColor);
            Gfx.fillRound(g, bx + 7, by + 3, 2, 3, 1f, eyeColor);
            if (isHovered() && tip != null) MapleTooltip.track(this, tip, mx, my);
        }
    }

    private static final class InvisibleButton extends Button {
        private final String tip;
        InvisibleButton(int x, int y, int w, int h, String tip, Runnable action) {
            super(x, y, w, h, Component.empty(), b -> action.run(), DEFAULT_NARRATION);
            this.tip = tip;
        }
        @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
            if (isHovered() && tip != null) MapleTooltip.track(this, tip, mx, my);
        }
    }

    private static final class CloseTile extends Button {
        private float hover;
        private final Anim.Clock clock = new Anim.Clock();

        CloseTile(int x, int y, int w, int h, Runnable action) {
            super(x, y, w, h, Component.literal("Close"), b -> action.run(), DEFAULT_NARRATION);
        }

        @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
            MapleTheme t = Look.CURRENT;
            hover = Motion.approach(hover, isHoveredOrFocused() ? 1f : 0f, clock.tick(), 20f);
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            Buttons.Ink buttonInk = MapleComponentKit.button(g, x, y, w, h, MapleDesignTokens.RADIUS_CONTROL, Buttons.Variant.DANGER,
                new MapleComponentKit.State(active, isHovered(), isFocused(), false, false), hover, 0f, 0f, t);
            int is = Math.min(10, h - 8);
            Glyphs.draw(g, Icons.CLOSE, x + (w - is) / 2, y + (h - is) / 2, is, buttonInk.icon());
            if (isHovered()) {
                MapleTooltip.track(this, "Close (Esc / Right Shift)", mx, my);
            }
        }
    }
}
