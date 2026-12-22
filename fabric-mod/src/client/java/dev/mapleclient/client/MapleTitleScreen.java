package dev.mapleclient.client;

import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.bridge.MapleSocialClient;
import dev.mapleclient.client.dashboard.DashboardConfig;
import dev.mapleclient.client.dashboard.MapleDashboard;
import dev.mapleclient.client.dashboard.ServerStatus;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.Glyphs;
import dev.mapleclient.client.ui.Look;
import dev.mapleclient.client.ui.MapleAvatar;
import dev.mapleclient.client.ui.MapleNavigationBar;
import dev.mapleclient.client.ui.MapleNotificationIndicator;
import dev.mapleclient.client.ui.MapleNotificationTray;
import dev.mapleclient.client.ui.MaplePanel;
import dev.mapleclient.client.ui.MapleTooltip;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.ui.MenuButton;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.layout.MenuLayout;
import dev.mapleclient.core.layout.SocialLayout;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.Brand;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.runtime.RuntimeEnvironment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Redesigned Maple Client main menu: original ambient art with a soft vignette, centered Maple mark + wordmark,
 * unboxed matte 5-button action stack, unobtrusive corner Quit button, anchored player Profile Popover
 * (with direct 5-status switcher), and top-right utility bar + notification tray.
 */
public final class MapleTitleScreen extends TitleScreen {
    private static final String[] STATUS_KEYS = { "online", "away", "idle", "dnd", "offline" };
    private static final String[] STATUS_SHORT = { "Online", "Away", "Idle", "DND", "Offline" };

    private final List<AbstractWidget> widgets = new ArrayList<>();
    private final MapleNotificationTray notificationTray = new MapleNotificationTray(
        convId -> minecraft.setScreen(new SocialScreen(this).withConversation(convId))
    );

    private MenuLayout layout;
    private DashboardConfig dashboard;
    private Supplier<PlayerSkin> skin;
    private String playerName = "";
    private String versionLine = "";
    private MenuButton socialIconBtn;
    private MenuButton bellButton;
    private boolean profileMenuOpen;
    private MenuLayout.Rect profilePopoverRect;
    private final MenuLayout.Rect[] statusChipRects = new MenuLayout.Rect[STATUS_KEYS.length];
    private final MenuLayout.Rect[] profileActionRects = new MenuLayout.Rect[4];

    public MapleTitleScreen() { super(false); }

    @Override protected void init() {
        widgets.clear();
        profileMenuOpen = false;
        MapleDashboard.refreshOnce();
        dashboard = MapleDashboard.get();
        Minecraft mc = minecraft;
        if (skin == null) skin = mc.getSkinManager().createLookup(mc.getGameProfile(), false);
        playerName = mc.getUser().getName();
        String coreVer = modVersion("maple_core");
        if ("?".equals(coreVer) || "${version}".equals(coreVer)) coreVer = modVersion("cirrus_fabric");
        if ("?".equals(coreVer) || "${version}".equals(coreVer)) coreVer = RuntimeEnvironment.coreVersion();
        versionLine = Brand.SHORT + " " + coreVer + "  ·  Minecraft " + RuntimeEnvironment.minecraftVersion();

        var snap = MaplePlatformState.current();
        boolean verifiedLeaf = snap.signedIn() && snap.verifiedPlayer();
        int nameWidth = MapleUi.bodyWidth(font, playerName) + (verifiedLeaf ? 16 : 0);
        layout = new MenuLayout(
            width,
            height,
            0,
            MapleUi.headingWidth(font, Brand.NAME.toUpperCase(Locale.ROOT)),
            nameWidth
        );

        MenuLayout.Rect[] b = layout.buttons;
        DashboardConfig.Store store = dashboard.store();

        add(MenuButton.list(b[0].x(), b[0].y(), b[0].w(), b[0].h(), "Singleplayer", Icons.SINGLEPLAYER,
            x -> minecraft.setScreen(new SelectWorldScreen(this))));
        add(MenuButton.list(b[1].x(), b[1].y(), b[1].w(), b[1].h(), "Multiplayer", Icons.MULTIPLAYER,
            x -> minecraft.setScreen(new MapleJoinMultiplayerScreen(this))));
        add(MenuButton.list(b[2].x(), b[2].y(), b[2].w(), b[2].h(), "Cosmetics", Icons.COSMETICS,
            x -> minecraft.setScreen(new WardrobeScreen(this))));
        add(MenuButton.list(b[3].x(), b[3].y(), b[3].w(), b[3].h(), "Screenshots", Icons.SCREENSHOTS,
            x -> PlatformOpen.folder(PlatformOpen.screenshots())));

        String primaryLabel = store.label() != null && !store.label().isBlank() ? store.label() : "STORE";
        MenuButton storeButton = MenuButton.primary(b[4].x(), b[4].y(), b[4].w(), b[4].h(), primaryLabel.toUpperCase(Locale.ROOT), Icons.STORE,
            x -> {
                if (store.enabled()) PlatformOpen.link(this, store.url());
                else minecraft.setScreen(new MapleMenuScreen(this));
            });
        if (!store.enabled()) {
            storeButton.mapleTooltip("Open Mod Menu & Maple Hub");
        } else if (!dashboard.storePromos().isEmpty()) {
            storeButton.mapleTooltip(dashboard.storePromos().get(0).text());
        }
        add(storeButton);

        MenuLayout.Rect q = layout.quit;
        add(MenuButton.quit(q.x(), q.y(), q.w(), q.h(), "Quit", Icons.CLOSE, x -> minecraft.stop())
            .mapleTooltip("Quit Game"));

        MenuLayout.Rect[] i = layout.icons;
        add(MenuButton.square(i[0].x(), i[0].y(), i[0].w(), Icons.GRID, "Mod Menu  (Right Shift)",
            x -> minecraft.setScreen(new MapleMenuScreen(this))));
        socialIconBtn = MenuButton.square(i[1].x(), i[1].y(), i[1].w(), Icons.CHAT, "Friends & Chat",
            x -> minecraft.setScreen(new SocialScreen(this)));
        add(socialIconBtn);
        add(MenuButton.square(i[2].x(), i[2].y(), i[2].w(), Icons.DROPLET, "Appearance & Themes",
            x -> minecraft.setScreen(new MapleMenuScreen(this).withAppearance())));
        add(MenuButton.square(i[3].x(), i[3].y(), i[3].w(), Icons.GLOBE, "Maple Home",
            x -> minecraft.setScreen(new MapleDashboardScreen(this))));
        add(MenuButton.square(i[4].x(), i[4].y(), i[4].w(), Icons.SETTINGS, "Minecraft Options",
            x -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))));

        if (layout.bell != null) {
            bellButton = MenuButton.square(layout.bell.x(), layout.bell.y(), layout.bell.w(), Icons.BELL, "Notifications",
                x -> {
                    profileMenuOpen = false;
                    notificationTray.toggle(layout.bell.right(), layout.bell.bottom() + 4, width, height);
                });
            add(bellButton);
        } else {
            bellButton = null;
        }
    }

    private static String modVersion(String id) {
        return RuntimeEnvironment.modVersion(id);
    }

    private void add(AbstractWidget widget) {
        widgets.add(widget);
        addRenderableWidget(widget);
    }

    /** Maple's original ambient artwork behind a cinematic scrim and soft vignette. */
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        Look.refresh(MapleConfig.get(minecraft.gameDirectory.toPath()));
        MapleAssetTextures.drawBackdrop(g, width, height);
        MapleTheme t = theme();
        int tintBase = t.light ? 0xFF1C1814 : 0xFF0A0B0E;
        var canvas = McCanvas.of(g);
        canvas.fill(0, 0, width, height, Gfx.withAlpha(tintBase, t.light ? 0x38 : (t.glass ? 0x48 : 0x62)));
        int bandH = Math.max(14, height / 11);
        for (int i = 0; i < 5; i++) {
            int a = (5 - i) * (t.light ? 8 : 14);
            canvas.fill(0, i * bandH, width, (i + 1) * bandH, Gfx.withAlpha(tintBase, a));
            int by = height - (i + 1) * bandH;
            canvas.fill(0, by, width, by + bandH, Gfx.withAlpha(tintBase, a));
        }
    }

    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        Look.refresh(MapleConfig.get(minecraft.gameDirectory.toPath()));
        MapleTheme t = theme();
        MapleTooltip.beginFrame(this);

        boolean hasAlerts = MapleNotificationIndicator.hasAlerts();
        if (socialIconBtn != null) socialIconBtn.withAlertDot(hasAlerts);
        if (bellButton != null) bellButton.withAlertDot(hasAlerts);

        drawLogo(g, t);
        for (AbstractWidget w : widgets) w.render(g, mx, my, delta);

        int maxVersionW = Math.max(40, width - 16);
        if (layout.quit != null && layout.versionY + 9 > layout.quit.y() - 2) {
            int safeHalf = Math.max(24, width / 2 - layout.quit.right() - 8);
            maxVersionW = Math.min(maxVersionW, safeHalf * 2);
        }
        MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, versionLine, maxVersionW), width / 2, layout.versionY,
            t.light ? 0xFFEAE5DC : Gfx.scaleAlpha(t.muted, 0.90f));

        boolean hoveredProfile = layout.profile != null && layout.profile.contains(mx, my);
        MapleNavigationBar.drawProfileChip(g, font, layout.profile, skin.get(), playerName, hoveredProfile || profileMenuOpen, t);
        if (hoveredProfile && !profileMenuOpen && !notificationTray.isOpen()) {
            MapleTooltip.track(layout.profile, "Account & Status", mx, my);
        }

        if (profileMenuOpen) {
            drawProfilePopover(g, mx, my, t);
        } else if (notificationTray.isOpen()) {
            notificationTray.render(g, font, mx, my, t);
        } else {
            MapleTooltip.renderTracked(g, font, width, height, t);
        }
    }

    private void drawProfilePopover(GuiGraphics g, int mx, int my, MapleTheme t) {
        if (layout == null || layout.profile == null) return;
        int popW = Math.min(208, Math.max(168, width - 16));
        int popH = 190;
        MenuLayout.Rect r = SocialLayout.clampedPopover(layout.profile.right() - popW, layout.profile.bottom() + 4, popW, popH, width, height);
        profilePopoverRect = r;
        MaplePanel.popup(g, r.x(), r.y(), r.w(), r.h(), 10, t);

        int accentInk = t.light ? t.accent : t.accentLight;
        int headerY = r.y() + 10;
        String currentStatus = normalizeStatus(MapleSocialClient.selfStatus());
        int selfDot = MapleNavigationBar.statusColor(currentStatus, t);
        MapleAvatar.drawWithStatus(g, skin.get(), playerName, r.x() + 10, headerY, 20, selfDot, t);

        int tx = r.x() + 36;
        MaplePlatformState.Snapshot snap = MaplePlatformState.current();
        if (snap.signedIn() && snap.verifiedPlayer()) {
            MapleAssetTextures.drawRankLeaf(g, MaplePlatformState.rankForLocal(), tx, headerY + 1, 11);
            tx += 14;
        }
        MapleUi.headingText(g, font, MapleUi.fit(font, playerName, Math.max(24, r.right() - 10 - tx), MapleUi::heading), tx, headerY + 1, t.text);
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, statusDisplayName(currentStatus), Math.max(24, r.right() - 10 - (r.x() + 36))), r.x() + 36, headerY + 12, selfDot, false);

        MaplePanel.divider(g, r.x() + 8, r.y() + 36, r.w() - 16, t);

        MapleUi.smallText(g, font, "STATUS", r.x() + 10, r.y() + 42, t.muted, false);
        int chipGap = 4;
        int colW = (r.w() - 20 - chipGap) / 2;
        int sx = r.x() + 10;
        int sy = r.y() + 53;
        for (int i = 0; i < STATUS_KEYS.length; i++) {
            int col = i % 2;
            int row = i / 2;
            int cx = sx + col * (colW + chipGap);
            int cy = sy + row * 18;
            int cw = (i == STATUS_KEYS.length - 1) ? (r.w() - 20) : colW;
            MenuLayout.Rect chip = new MenuLayout.Rect(cx, cy, cw, 15);
            statusChipRects[i] = chip;
            boolean active = STATUS_KEYS[i].equals(currentStatus);
            boolean hover = chip.contains(mx, my);
            int dot = MapleNavigationBar.statusColor(STATUS_KEYS[i], t);
            Gfx.fillRound(g, chip.x(), chip.y(), chip.w(), chip.h(), 4, active ? t.cardSelected : (hover ? t.cardHoverFill : t.subtleSurface));
            Gfx.strokeRound(g, chip.x(), chip.y(), chip.w(), chip.h(), 4, 0.5f, active ? dot : (hover ? t.elevatedBorder : t.border));
            Gfx.fillRound(g, chip.x() + 5, chip.y() + 5, 5, 5, 2.5f, dot);
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, STATUS_SHORT[i], Math.max(12, chip.w() - 16)), chip.x() + 13, chip.y() + 3, active ? t.text : (hover ? t.text : t.muted), false);
        }

        int div2Y = sy + 3 * 18 + 3;
        MaplePanel.divider(g, r.x() + 8, div2Y, r.w() - 16, t);

        String[] actionLabels = { "View Profile", "Friends & Chat", "Conversations", "Settings & Appearance" };
        int[] actionIcons = { Icons.GLOBE, Icons.CHAT, Icons.CHAT, Icons.DROPLET };
        int ay = div2Y + 5;
        for (int i = 0; i < actionLabels.length; i++) {
            if (ay + 16 > r.bottom() - 4) {
                profileActionRects[i] = null;
                continue;
            }
            MenuLayout.Rect row = new MenuLayout.Rect(r.x() + 6, ay, r.w() - 12, 16);
            profileActionRects[i] = row;
            boolean hover = row.contains(mx, my);
            if (hover) Gfx.fillRound(g, row.x(), row.y(), row.w(), row.h(), 5, t.cardHoverFill);
            Glyphs.draw(g, actionIcons[i], row.x() + 6, row.y() + 3, 10, hover ? accentInk : t.muted);
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, actionLabels[i], Math.max(20, row.w() - 26)), row.x() + 21, row.y() + 4, hover ? t.text : t.muted, false);
            ay += 17;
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

    private void drawLogo(GuiGraphics g, MapleTheme t) {
        MenuLayout.Rect m = layout.logoMark;
        int accentInk = t.light ? t.accent : t.accentLight;
        MapleAssetTextures.drawMark(g, m.x(), m.y(), m.w(), m.h(), accentInk);
        if (layout.logoText) {
            String first = Brand.SHORT.toUpperCase(Locale.ROOT);
            String second = " CLIENT";
            MapleUi.headingText(g, font, first, layout.logoTextX, layout.logoTextY, 0xFFFFFFFF);
            int firstW = MapleUi.headingWidth(font, first);
            MapleUi.headingText(g, font, second, layout.logoTextX + firstW, layout.logoTextY, accentInk);
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (profileMenuOpen) {
            if (event.button() == 0 && profilePopoverRect != null && profilePopoverRect.contains(mx, my)) {
                for (int i = 0; i < statusChipRects.length; i++) {
                    if (statusChipRects[i] != null && statusChipRects[i].contains(mx, my)) {
                        MapleSocialClient.setSelfStatusAsync(STATUS_KEYS[i]);
                        return true;
                    }
                }
                for (int i = 0; i < profileActionRects.length; i++) {
                    if (profileActionRects[i] != null && profileActionRects[i].contains(mx, my)) {
                        profileMenuOpen = false;
                        switch (i) {
                            case 0 -> minecraft.setScreen(new MapleDashboardScreen(this));
                            case 1 -> minecraft.setScreen(new SocialScreen(this));
                            case 2 -> minecraft.setScreen(new SocialScreen(this).withChatsTab());
                            case 3 -> minecraft.setScreen(new MapleMenuScreen(this).withAppearance());
                        }
                        return true;
                    }
                }
                return true;
            }
            profileMenuOpen = false;
            if (layout != null && layout.profile != null && layout.profile.contains(mx, my)) {
                return true;
            }
        }
        if (notificationTray.isOpen()) {
            if (notificationTray.mouseClicked(mx, my, event.button())) return true;
            if (layout != null && layout.bell != null && layout.bell.contains(mx, my)) return true;
        }
        if (super.mouseClicked(event, doubleClick)) return true;
        if (layout != null && layout.profile != null && layout.profile.contains(mx, my)) {
            notificationTray.close();
            profileMenuOpen = !profileMenuOpen;
            return true;
        }
        return false;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (event.key() == Keys.ESCAPE) {
            if (profileMenuOpen) {
                profileMenuOpen = false;
                return true;
            }
            if (notificationTray.isOpen()) {
                notificationTray.close();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override public void tick() {
        ServerStatus.tick();
    }

    @Override public void added() { }
    @Override public void removed() { MapleTooltip.reset(); }

    /** Opens the notification drawer cleanly (verified by MapleScreenshotTest). */
    public boolean openNotificationsForTest() {
        if (layout == null || layout.bell == null) return false;
        profileMenuOpen = false;
        notificationTray.open(layout.bell.right(), layout.bell.bottom() + 4, width, height);
        return notificationTray.isOpen();
    }

    private MapleTheme theme() { return Look.CURRENT; }
}
