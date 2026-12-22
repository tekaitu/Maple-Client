package dev.mapleclient.client.ui;

import dev.mapleclient.client.HudEditorScreen;
import dev.mapleclient.client.MapleDashboardScreen;
import dev.mapleclient.client.MapleJoinMultiplayerScreen;
import dev.mapleclient.client.MapleMenuScreen;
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
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.Locale;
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
        SOCIAL("Friends", Icons.MULTIPLAYER),
        HOME("Home", Icons.BOX),
        MULTIPLAYER("Servers", Icons.SERVER);

        public final String title;
        public final int icon;
        Section(String title, int icon) { this.title = title; this.icon = icon; }
    }

    public static final String DISCORD_URL = "https://discord.gg/tWmvXNP7Af";
    public static final String WEBSITE_URL = "https://mapleclient.net";

    private static final String[] STATUS_KEYS = { "online", "away", "idle", "dnd", "offline" };
    private static final String[] STATUS_LABELS = { "Online", "Away", "Idle", "Do Not Disturb", "Offline" };
    private static final Section[] PRIMARY_TABS = { Section.HOME, Section.WARDROBE, Section.SOCIAL, Section.MODS };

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

    private boolean profileMenuOpen;
    private boolean utilityMenuOpen;
    private MenuLayout.Rect profilePopoverRect;
    private MenuLayout.Rect utilityPopoverRect;
    private final MenuLayout.Rect[] statusChipRects = new MenuLayout.Rect[STATUS_KEYS.length];
    private final MenuLayout.Rect[] profileActionRects = new MenuLayout.Rect[3];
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
        this.playerName = mc.getUser() == null ? "Player" : mc.getUser().getName();
        this.skinLookup = mc.getSkinManager().createLookup(mc.getGameProfile(), false);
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
        headerY = compact ? 5 : 8;
        barH = compact ? MapleDesignTokens.HEADER_HEIGHT_COMPACT : MapleDesignTokens.HEADER_HEIGHT;
        barRect = new MenuLayout.Rect(stageLeft, headerY, stageW, barH);
        profileMenuOpen = false;
        utilityMenuOpen = false;
        versionRect = null;
        navContainerRect = null;
        profileRect = null;
        bellRect = null;
        menuRect = null;

        if (compact) {
            attachCompact(mc, add);
            return;
        }

        int innerPad = 8;
        int btnSize = 20;
        int btnGap = 4;
        int btnY = headerY + (barH - btnSize) / 2;

        // Right cluster from right edge inward
        int rightCursor = stageLeft + stageW - innerPad;

        // Close tile
        int closeW = 20;
        add.accept(new CloseTile(rightCursor - closeW, btnY, closeW, btnSize, onClose));
        rightCursor -= closeW + btnGap;

        // Utilities menu (HUD, Appearance, Profiles, Multiplayer, Links)
        menuRect = new MenuLayout.Rect(rightCursor - btnSize, btnY, btnSize, btnSize);
        add.accept(new ActionTile(menuRect.x(), menuRect.y(), btnSize, Icons.LIST, "Menu & Quick Actions", false, () -> {
            profileMenuOpen = false;
            notifications.close();
            utilityMenuOpen = !utilityMenuOpen;
        }));
        rightCursor -= btnSize + btnGap;

        // Bell
        bellRect = new MenuLayout.Rect(rightCursor - btnSize, btnY, btnSize, btnSize);
        MapleButton bellBtn = MapleIconButton.widget(bellRect.x(), bellRect.y(), btnSize, Icons.BELL, "Notifications",
            b -> {
                profileMenuOpen = false;
                utilityMenuOpen = false;
                notifications.toggle(bellRect.right(), bellRect.bottom() + 6, sw, sh);
            });
        bellBtn.withAlertDot(MapleNotificationIndicator.hasAlerts());
        add.accept(bellBtn);
        rightCursor -= btnSize + btnGap;

        boolean roomyLinks = stageW >= 560;
        if (roomyLinks) {
            // Website link
            add.accept(new ActionTile(rightCursor - btnSize, btnY, btnSize, Icons.EXTERNAL, "Open mapleclient.net", false,
                () -> PlatformOpen.link(host, WEBSITE_URL)));
            rightCursor -= btnSize + btnGap;

            // Discord link
            add.accept(new DiscordTile(rightCursor - btnSize, btnY, btnSize, "Join Maple Discord",
                () -> PlatformOpen.link(host, DISCORD_URL)));
            rightCursor -= btnSize + btnGap;
        }

        // Interactive profile chip
        MaplePlatformState.Snapshot snap = MaplePlatformState.current();
        boolean verifiedLeaf = snap.signedIn() && snap.verifiedPlayer();
        int nameW = Math.min(82, MapleUi.bodyWidth(font, playerName));
        int chipW = Math.min(stageW >= 540 ? 128 : 96, 6 + 13 + 5 + (verifiedLeaf ? 14 : 0) + nameW + 14);
        int chipH = 22;
        int chipY = headerY + (barH - chipH) / 2;
        profileRect = new MenuLayout.Rect(rightCursor - chipW, chipY, chipW, chipH);
        add.accept(new InvisibleButton(profileRect.x(), profileRect.y(), profileRect.w(), profileRect.h(), "Account & Online Status", () -> {
            utilityMenuOpen = false;
            notifications.close();
            profileMenuOpen = !profileMenuOpen;
        }));
        rightCursor -= chipW + 8;

        // Left cluster: Logo mark + wordmark + clickable version badge
        int markSize = 18;
        int leftCursor = stageLeft + innerPad + markSize + 7;
        boolean fullWordmark = stageW >= 580;
        brandText = fullWordmark ? "MAPLE CLIENT" : "MAPLE";
        leftCursor += MapleUi.headingWidth(font, brandText) + 7;

        String verLabel = "v" + modVersion;
        int verW = 14 + MapleUi.smallWidth(font, verLabel) + 8;
        if (stageW >= 560 && leftCursor + verW + 160 < rightCursor) {
            versionRect = new MenuLayout.Rect(leftCursor, headerY + (barH - 18) / 2, verW, 18);
            add.accept(new InvisibleButton(versionRect.x(), versionRect.y(), versionRect.w(), versionRect.h(),
                Brand.NAME + " " + verLabel + " (Open Home)", () -> openSection(Section.HOME)));
            leftCursor += verW + 8;
        }

        // Center pill navigation strip (Home, Wardrobe, Friends, Settings)
        int availNavW = Math.max(88, rightCursor - leftCursor - 4);
        Section resolvedActive = resolvePrimaryActive();

        int tabGap = 2;
        int[] widths = new int[PRIMARY_TABS.length];
        int totalTabsW = 0;
        for (int i = 0; i < PRIMARY_TABS.length; i++) {
            int labelW = MapleUi.bodyWidth(font, PRIMARY_TABS[i].title);
            widths[i] = 10 + 11 + 5 + labelW + 8;
            totalTabsW += widths[i];
        }
        totalTabsW += tabGap * (PRIMARY_TABS.length - 1);

        boolean showLabels = totalTabsW + 8 <= availNavW;
        if (!showLabels) {
            int iconTileW = Math.min(34, Math.max(22, (availNavW - 6 - tabGap * (PRIMARY_TABS.length - 1)) / PRIMARY_TABS.length));
            totalTabsW = iconTileW * PRIMARY_TABS.length + tabGap * (PRIMARY_TABS.length - 1);
            for (int i = 0; i < PRIMARY_TABS.length; i++) widths[i] = iconTileW;
        }

        int pillW = totalTabsW + 6;
        int idealCenterX = stageLeft + (stageW - pillW) / 2;
        int navX = Math.max(leftCursor, Math.min(rightCursor - pillW, idealCenterX));
        int navH = 24;
        int navY = headerY + (barH - navH) / 2;
        navContainerRect = new MenuLayout.Rect(navX, navY, pillW, navH);

        int tx = navX + 3;
        boolean hasSocialAlerts = MapleNotificationIndicator.hasAlerts();
        for (int i = 0; i < PRIMARY_TABS.length; i++) {
            Section s = PRIMARY_TABS[i];
            int w = widths[i];
            boolean selected = s == resolvedActive;
            TabTile tile = new TabTile(tx, navY + 2, w, navH - 4, s, selected, showLabels, () -> openSection(s));
            if (!showLabels) tile.mapleTooltip = s.title;
            if (s == Section.SOCIAL && hasSocialAlerts) tile.alert = true;
            add.accept(tile);
            tx += w + tabGap;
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
        if (active == Section.APPEARANCE || active == Section.PROFILES || active == Section.MULTIPLAYER) {
            return Section.MODS;
        }
        return active;
    }

    private void openSection(Section s) {
        profileMenuOpen = false;
        utilityMenuOpen = false;
        notifications.close();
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
        if (compact || barRect == null) return;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int accentInk = t.light ? t.accent : t.accentLight;

        // Top bar backdrop pill
        MaplePanel.translucentCard(g, barRect.x(), barRect.y(), barRect.w(), barRect.h(), 10, t);

        // Left Maple mark + brand wordmark
        int markSize = 18;
        int markX = barRect.x() + 8;
        int markY = barRect.y() + (barRect.h() - markSize) / 2;
        MapleAssetTextures.drawMark(g, markX, markY, markSize, markSize, accentInk);

        int titleX = markX + markSize + 7;
        int titleY = barRect.y() + (barRect.h() - MapleUi.LINE) / 2;
        MapleUi.headingText(g, font, brandText, titleX, titleY, t.text);

        // Clickable version pill
        if (versionRect != null) {
            Gfx.fillRound(g, versionRect.x(), versionRect.y(), versionRect.w(), versionRect.h(), 6f, t.subtleSurface);
            Gfx.strokeRound(g, versionRect.x(), versionRect.y(), versionRect.w(), versionRect.h(), 6f, 0.5f, t.border);
            Glyphs.draw(g, Icons.BOX, versionRect.x() + 4, versionRect.y() + 4, 9, accentInk);
            MapleUi.smallText(g, font, "v" + modVersion, versionRect.x() + 15, versionRect.y() + 5, t.muted, false);
        }

        // Center segmented pill container
        if (navContainerRect != null) {
            int pillBg = t.light ? Gfx.withAlpha(0xFF000000, 0x0A) : Gfx.withAlpha(0xFF000000, 0x36);
            Gfx.fillRound(g, navContainerRect.x(), navContainerRect.y(), navContainerRect.w(), navContainerRect.h(), 8f, pillBg);
            Gfx.strokeRound(g, navContainerRect.x(), navContainerRect.y(), navContainerRect.w(), navContainerRect.h(), 8f, 0.5f, t.border);
        }

        // Interactive Profile chip
        if (profileRect != null) {
            double rawMx = mc.mouseHandler.xpos() * host.width / Math.max(1, mc.getWindow().getScreenWidth());
            double rawMy = mc.mouseHandler.ypos() * host.height / Math.max(1, mc.getWindow().getScreenHeight());
            boolean hovered = profileMenuOpen || profileRect.contains(rawMx, rawMy);
            MapleNavigationBar.drawProfileChip(g, font, profileRect, skinLookup.get(), playerName, hovered, true, t);
        }
    }

    public void drawOverlay(GuiGraphics g, int mx, int my, MapleTheme t) {
        if (profileMenuOpen) {
            drawProfilePopover(g, mx, my, t);
        } else if (utilityMenuOpen) {
            drawUtilityPopover(g, mx, my, t);
        } else if (notifications.isOpen()) {
            notifications.render(g, Minecraft.getInstance().font, mx, my, t);
        }
    }

    private void drawProfilePopover(GuiGraphics g, int mx, int my, MapleTheme t) {
        if (profileRect == null) return;
        Font font = Minecraft.getInstance().font;
        int popW = Math.min(204, Math.max(166, host.width - 16));
        int popH = 172;
        MenuLayout.Rect r = SocialLayout.clampedPopover(profileRect.right() - popW, profileRect.bottom() + 6, popW, popH, host.width, host.height);
        profilePopoverRect = r;
        MaplePanel.popup(g, r.x(), r.y(), r.w(), r.h(), 10, t);

        int accentInk = t.light ? t.accent : t.accentLight;
        int headerY = r.y() + 10;
        MaplePlatformState.Snapshot snap = MaplePlatformState.current();
        String currentStatus = normalizeStatus(MapleSocialClient.selfStatus());
        int selfDot = snap.signedIn() ? MapleNavigationBar.statusColor(currentStatus, t) : t.muted;
        MapleAvatar.drawWithStatus(g, skinLookup.get(), playerName, r.x() + 10, headerY, 20, snap.signedIn() ? selfDot : 0, t);

        int tx = r.x() + 36;
        if (snap.signedIn() && snap.verifiedPlayer()) {
            MapleAssetTextures.drawRankLeaf(g, MaplePlatformState.rankForLocal(), tx, headerY + 1, 11);
            tx += 14;
        }
        MapleUi.headingText(g, font, MapleUi.fit(font, playerName, Math.max(24, r.right() - 10 - tx), MapleUi::heading), tx, headerY + 1, t.text);
        String subText = snap.signedIn() ? statusDisplayName(currentStatus) : "Sign in via Maple Launcher";
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, subText, Math.max(24, r.right() - 10 - (r.x() + 36))), r.x() + 36, headerY + 12, selfDot, false);

        MaplePanel.divider(g, r.x() + 8, r.y() + 36, r.w() - 16, t);
        MapleUi.smallText(g, font, "STATUS", r.x() + 10, r.y() + 42, t.muted, false);

        int chipGap = 4;
        int colW = (r.w() - 20 - chipGap) / 2;
        int sx = r.x() + 10;
        int sy = r.y() + 53;
        String[] shortNames = { "Online", "Away", "Idle", "DND", "Offline" };
        for (int i = 0; i < STATUS_KEYS.length; i++) {
            int col = i % 2;
            int row = i / 2;
            int cx = sx + col * (colW + chipGap);
            int cy = sy + row * 18;
            int cw = (i == STATUS_KEYS.length - 1) ? (r.w() - 20) : colW;
            MenuLayout.Rect chip = new MenuLayout.Rect(cx, cy, cw, 15);
            statusChipRects[i] = chip;
            boolean active = snap.signedIn() && STATUS_KEYS[i].equals(currentStatus);
            boolean hover = snap.signedIn() && chip.contains(mx, my);
            int dot = MapleNavigationBar.statusColor(STATUS_KEYS[i], t);
            Gfx.fillRound(g, chip.x(), chip.y(), chip.w(), chip.h(), 4, active ? t.cardSelected : (hover ? t.cardHoverFill : t.subtleSurface));
            Gfx.strokeRound(g, chip.x(), chip.y(), chip.w(), chip.h(), 4, 0.5f, active ? dot : (hover ? t.elevatedBorder : t.border));
            Gfx.fillRound(g, chip.x() + 5, chip.y() + 5, 5, 5, 2.5f, dot);
            int fg = !snap.signedIn() ? Gfx.scaleAlpha(t.muted, 0.55f) : (active || hover ? t.text : t.muted);
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, shortNames[i], Math.max(12, chip.w() - 16)), chip.x() + 13, chip.y() + 3, fg, false);
        }

        int div2Y = sy + 3 * 18 + 3;
        MaplePanel.divider(g, r.x() + 8, div2Y, r.w() - 16, t);

        String[] actionLabels = { "Maple Home", "Friends & Chat", "Themes & Appearance" };
        int[] actionIcons = { Icons.BOX, Icons.CHAT, Icons.DROPLET };
        int ay = div2Y + 5;
        for (int i = 0; i < actionLabels.length; i++) {
            MenuLayout.Rect row = new MenuLayout.Rect(r.x() + 6, ay, r.w() - 12, 16);
            profileActionRects[i] = row;
            boolean hover = row.contains(mx, my);
            if (hover) Gfx.fillRound(g, row.x(), row.y(), row.w(), row.h(), 5, t.cardHoverFill);
            Glyphs.draw(g, actionIcons[i], row.x() + 6, row.y() + 3, 10, hover ? accentInk : t.muted);
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, actionLabels[i], Math.max(20, row.w() - 26)), row.x() + 21, row.y() + 4, hover ? t.text : t.muted, false);
            ay += 17;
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
        boolean inWorld = mc.level != null;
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
            boolean disabled = (i == 3 && inWorld);
            boolean hover = !disabled && row.contains(mx, my);
            if (hover) Gfx.fillRound(g, row.x(), row.y(), row.w(), row.h(), 5, t.cardHoverFill);
            int iconCol = disabled ? Gfx.scaleAlpha(t.muted, 0.45f) : (hover ? accentInk : t.muted);
            int textCol = disabled ? Gfx.scaleAlpha(t.muted, 0.45f) : (hover ? t.text : t.muted);
            Glyphs.draw(g, icons[i], row.x() + 6, row.y() + 3, 10, iconCol);
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, labels[i], Math.max(20, row.w() - 26)), row.x() + 21, row.y() + 4, textCol, false);
            ay += 18;
        }
    }

    private static String normalizeStatus(String status) {
        if (status == null) return "online";
        String clean = status.trim().toLowerCase(Locale.ROOT);
        if ("do_not_disturb".equals(clean)) return "dnd";
        return switch (clean) {
            case "away", "idle", "dnd", "offline" -> clean;
            default -> "online";
        };
    }

    private static String statusDisplayName(String status) {
        return switch (status) {
            case "away" -> "Away";
            case "idle" -> "Idle";
            case "dnd" -> "Do Not Disturb";
            case "offline" -> "Offline";
            default -> "Online";
        };
    }

    public boolean isNotificationsOpen() {
        return notifications.isOpen();
    }

    public void openNotifications() {
        profileMenuOpen = false;
        utilityMenuOpen = false;
        if (bellRect != null) notifications.open(bellRect.right(), bellRect.bottom() + 6, host.width, host.height);
        else notifications.open(host.width - 12, 34, host.width, host.height);
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (profileMenuOpen) {
            if (button == 0 && profilePopoverRect != null && profilePopoverRect.contains(mx, my)) {
                boolean signedIn = MaplePlatformState.current().signedIn();
                if (signedIn) {
                    for (int i = 0; i < statusChipRects.length; i++) {
                        if (statusChipRects[i] != null && statusChipRects[i].contains(mx, my)) {
                            MapleSocialClient.setSelfStatusAsync(STATUS_KEYS[i]);
                            return true;
                        }
                    }
                }
                for (int i = 0; i < profileActionRects.length; i++) {
                    if (profileActionRects[i] != null && profileActionRects[i].contains(mx, my)) {
                        profileMenuOpen = false;
                        switch (i) {
                            case 0 -> openSection(Section.HOME);
                            case 1 -> openSection(Section.SOCIAL);
                            case 2 -> openSection(Section.APPEARANCE);
                        }
                        return true;
                    }
                }
                return true;
            }
            profileMenuOpen = false;
            if (profileRect != null && profileRect.contains(mx, my)) return true;
        }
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
        }
        return false;
    }

    public boolean keyPressed(int key) {
        if (key == Keys.ESCAPE) {
            if (profileMenuOpen) { profileMenuOpen = false; return true; }
            if (utilityMenuOpen) { utilityMenuOpen = false; return true; }
            if (notifications.isOpen()) { notifications.close(); return true; }
        }
        return false;
    }

    private static final class TabTile extends Button {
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
            hover = Anim.approach(hover, isHoveredOrFocused() && active ? 1f : 0f, dt, 18f);
            selectedBlend = Anim.approach(selectedBlend, selected ? 1f : 0f, dt, 18f);

            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            float r = 6f;
            int accentInk = t.light ? t.accent : t.accentLight;
            int baseActiveFill = t.glass ? Gfx.withAlpha(0xFFFFFFFF, 0x24) : t.cardHoverFill;
            int fill;
            if (selected) {
                fill = Gfx.mix(baseActiveFill, t.cardSelected, 0.45f + hover * 0.25f);
            } else {
                fill = hover > 0.02f ? Gfx.scaleAlpha(t.cardHoverFill, hover * 0.72f) : 0x00000000;
            }
            if ((fill >>> 24) > 0) {
                Gfx.fillRound(g, x, y, w, h, r, fill);
            }
            if (selected) {
                Gfx.strokeRound(g, x, y, w, h, r, 0.5f, t.glass ? Gfx.withAlpha(0xFFFFFFFF, 0x38) : t.elevatedBorder);
                int barW = Math.max(10, w - 12);
                Gfx.fillRound(g, x + (w - barW) / 2f, y + h - 2f, barW, 2f, 1f, t.accent);
            } else if (hover > 0.08f) {
                Gfx.strokeRound(g, x, y, w, h, r, 0.5f, Gfx.scaleAlpha(t.border, hover));
            }

            int ink = selected ? t.text : (hover > 0.1f ? t.text : t.muted);
            int iconInk = selected ? accentInk : ink;
            int is = Math.min(11, h - 7);
            Font font = Minecraft.getInstance().font;
            if (showLabel) {
                int labelW = MapleUi.bodyWidth(font, section.title);
                int totalW = is + 5 + labelW;
                int sx = x + Math.max(4, (w - totalW) / 2);
                Glyphs.draw(g, section.icon, sx, y + (h - is) / 2, is, iconInk);
                MapleUi.text(g, font, section.title, sx + is + 5, y + (h - MapleUi.LINE) / 2, ink, false);
            } else {
                Glyphs.draw(g, section.icon, x + (w - is) / 2, y + (h - is) / 2, is, iconInk);
            }

            if (alert && !selected) {
                MapleNotificationIndicator.drawDot(g, x + w - 7, y + 2, 5, t);
            }
            if (isHovered() && mapleTooltip != null && !mapleTooltip.isBlank()) {
                MapleTooltip.track(this, mapleTooltip, mx, my);
            }
        }
    }

    private static final class ActionTile extends Button {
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
            hover = Anim.approach(hover, isHoveredOrFocused() ? 1f : 0f, clock.tick(), 20f);
            int x = getX(), y = getY(), size = getWidth();
            Gfx.fillRound(g, x, y, size, size, 6f, Gfx.mix(t.cardSurface, t.cardHoverFill, hover));
            if (t.glass) MapleUi.glassSheen(g, x, y, size, size, 6f, 0x10);
            Gfx.strokeRound(g, x, y, size, size, 6f, 0.5f, hover > 0.08f ? t.elevatedBorder : t.border);
            int is = Math.max(9, Math.round(size * 0.55f));
            Glyphs.draw(g, glyph, x + (size - is) / 2, y + (size - is) / 2, is, hover > 0.1f ? t.text : t.muted);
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
            hover = Anim.approach(hover, isHoveredOrFocused() ? 1f : 0f, clock.tick(), 20f);
            int x = getX(), y = getY(), size = getWidth();
            Gfx.fillRound(g, x, y, size, size, 6f, Gfx.mix(t.cardSurface, t.cardHoverFill, hover));
            if (t.glass) MapleUi.glassSheen(g, x, y, size, size, 6f, 0x10);
            Gfx.strokeRound(g, x, y, size, size, 6f, 0.5f, hover > 0.08f ? t.elevatedBorder : t.border);
            int ink = hover > 0.1f ? 0xFF818CF8 : t.muted;
            int bx = x + (size - 12) / 2;
            int by = y + (size - 9) / 2;
            Gfx.fillRound(g, bx, by, 12, 9, 3f, ink);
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
            hover = Anim.approach(hover, isHoveredOrFocused() ? 1f : 0f, clock.tick(), 20f);
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            int fill = Gfx.mix(t.dangerBg, Gfx.withAlpha(t.danger, 0xCC), hover);
            int border = Gfx.mix(t.dangerBorder, t.danger, hover);
            int ink = Gfx.mix(t.dangerText, 0xFFFFFFFF, hover);
            Gfx.fillRound(g, x, y, w, h, 6f, fill);
            Gfx.strokeRound(g, x, y, w, h, 6f, 0.5f, border);
            int is = Math.min(10, h - 8);
            Glyphs.draw(g, Icons.CLOSE, x + (w - is) / 2, y + (h - is) / 2, is, ink);
            if (isHovered()) {
                MapleTooltip.track(this, "Close (Esc / Right Shift)", mx, my);
            }
        }
    }
}
