package dev.mapleclient.client;

import dev.mapleclient.client.dashboard.DashboardConfig;
import dev.mapleclient.client.dashboard.MapleDashboard;
import dev.mapleclient.client.dashboard.ServerStatus;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.Look;
import dev.mapleclient.client.ui.MapleNavigationBar;
import dev.mapleclient.client.ui.MapleNotificationIndicator;
import dev.mapleclient.client.ui.MapleNotificationTray;
import dev.mapleclient.client.ui.MapleProfileMenu;
import dev.mapleclient.client.ui.MapleTooltip;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.ui.MenuButton;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.layout.MenuLayout;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.Brand;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.runtime.RuntimeEnvironment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Panorama-backed title screen with play actions, quick access and player preview. */
public final class MapleTitleScreen extends TitleScreen {
    private final List<AbstractWidget> widgets = new ArrayList<>();
    private final MapleNotificationTray notificationTray = new MapleNotificationTray(
        convId -> minecraft.setScreen(new SocialScreen(this).withConversation(convId))
    );

    private SceneMenuLayout layout;
    private DashboardConfig dashboard;
    private Supplier<PlayerSkin> skin;
    private String playerName = "";
    private String versionLine = "";
    private MenuButton socialIconBtn;
    private MenuButton bellButton;
    private MapleProfileMenu profileMenu;

    public MapleTitleScreen() { super(false); }

    @Override protected void init() {
        widgets.clear();
        MapleDashboard.refreshOnce();
        dashboard = MapleDashboard.get();
        Minecraft mc = minecraft;
        if (skin == null) skin = mc.getSkinManager().createLookup(mc.getGameProfile(), false);
        playerName = dev.mapleclient.client.mod.PvpHooks.ownName();
        profileMenu = new MapleProfileMenu(playerName, skin, List.of(
            new MapleProfileMenu.Action("Maple Home", Icons.HOME, () -> minecraft.setScreen(new MapleDashboardScreen(this))),
            new MapleProfileMenu.Action("Friends & Chat", Icons.CHAT, () -> minecraft.setScreen(new SocialScreen(this))),
            new MapleProfileMenu.Action("Themes & Appearance", Icons.DROPLET, () -> minecraft.setScreen(MapleMenus.appearance(this)))));
        String coreVer = modVersion("maple_core");
        if ("?".equals(coreVer) || "${version}".equals(coreVer)) coreVer = modVersion("cirrus_fabric");
        if ("?".equals(coreVer) || "${version}".equals(coreVer)) coreVer = RuntimeEnvironment.coreVersion();
        versionLine = Brand.SHORT + " " + coreVer + "  ·  Minecraft " + RuntimeEnvironment.minecraftVersion();

        var snap = MaplePlatformState.current();
        boolean verifiedLeaf = snap.signedIn() && snap.verifiedPlayer();
        int nameWidth = MapleUi.bodyWidth(font, playerName) + (verifiedLeaf ? 16 : 0);
        layout = new SceneMenuLayout(width, height, nameWidth);

        MenuLayout.Rect[] b = layout.buttons;
        boolean oneColumn = layout.leftPanel == null;
        DashboardConfig.Store store = dashboard.store();

        add(SceneTitleButton.list(b[0].x(), b[0].y(), b[0].w(), b[0].h(), "Singleplayer", Icons.SINGLEPLAYER,
            x -> minecraft.setScreen(new SelectWorldScreen(this))).centered(true));
        add(SceneTitleButton.list(b[1].x(), b[1].y(), b[1].w(), b[1].h(), "Multiplayer", Icons.MULTIPLAYER,
            x -> minecraft.setScreen(new MapleJoinMultiplayerScreen(this))).centered(true));
        add(SceneTitleButton.list(b[2].x(), b[2].y(), b[2].w(), b[2].h(), "Cosmetics", Icons.COSMETICS,
            x -> minecraft.setScreen(new WardrobeScreen(this))).centered(oneColumn));
        add(SceneTitleButton.list(b[3].x(), b[3].y(), b[3].w(), b[3].h(), "Screenshots", Icons.SCREENSHOTS,
            x -> PlatformOpen.folder(PlatformOpen.screenshots())).centered(oneColumn));

        String primaryLabel = store.label() == null || store.label().isBlank() || store.label().equals("STORE") ? "Store" : store.label();
        SceneTitleButton storeButton = SceneTitleButton.list(b[4].x(), b[4].y(), b[4].w(), b[4].h(), primaryLabel, Icons.STORE,
            x -> {
                if (store.enabled()) PlatformOpen.link(this, store.url());
                else minecraft.setScreen(MapleMenus.mods(this));
            });
        storeButton.centered(oneColumn);
        if (!store.enabled()) {
            storeButton.mapleTooltip("Open Mod Menu & Maple Hub");
        } else if (!dashboard.storePromos().isEmpty()) {
            storeButton.mapleTooltip(dashboard.storePromos().get(0).text());
        }
        add(storeButton);
        if (layout.settings != null) {
            var s = layout.settings;
            var m = layout.mods;
            add(SceneTitleButton.list(s.x(), s.y(), s.w(), s.h(), "Settings", Icons.SETTINGS,
                x -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))).centered(true));
            add(SceneTitleButton.list(m.x(), m.y(), m.w(), m.h(), "Mods", Icons.GRID,
                x -> minecraft.setScreen(MapleMenus.mods(this))).centered(true));
        }
        if (layout.preview != null) {
            var p = layout.preview;
            var model = new PlayerSkinWidget(p.w(), p.h(), mc.getEntityModels(), skin);
            model.setPosition(p.x(), p.y());
            add(model);
        }

        MenuLayout.Rect q = layout.quit;
        add(MenuButton.quit(q.x(), q.y(), q.w(), q.h(), "Quit", Icons.CLOSE, x -> minecraft.stop())
            .mapleTooltip("Quit Game"));

        MenuLayout.Rect[] i = layout.icons;
        int offset = 0;
        if (layout.settings == null) {
            add(MenuButton.square(i[0].x(), i[0].y(), i[0].w(), Icons.GRID, "Mod Menu  (Right Shift)",
                x -> minecraft.setScreen(MapleMenus.mods(this))));
            offset = 1;
        }
        socialIconBtn = MenuButton.square(i[offset].x(), i[offset].y(), i[offset].w(), Icons.CHAT, "Friends & Chat",
            x -> minecraft.setScreen(new SocialScreen(this)));
        add(socialIconBtn);
        add(MenuButton.square(i[offset + 1].x(), i[offset + 1].y(), i[offset + 1].w(), Icons.DROPLET, "Appearance & Themes",
            x -> minecraft.setScreen(MapleMenus.appearance(this))));
        add(MenuButton.square(i[offset + 2].x(), i[offset + 2].y(), i[offset + 2].w(), Icons.HOME, "Maple Home",
            x -> minecraft.setScreen(new MapleDashboardScreen(this))));
        if (layout.settings == null) {
            add(MenuButton.square(i[4].x(), i[4].y(), i[4].w(), Icons.SETTINGS, "Minecraft Options",
                x -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))));
        }

        if (layout.bell != null) {
            bellButton = MenuButton.square(layout.bell.x(), layout.bell.y(), layout.bell.w(), Icons.BELL, "Notifications",
                x -> {
                    profileMenu.close();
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

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        renderPanorama(g, delta);
        if (layout == null) return;
        MapleTheme t = theme();
        var start = layout.leftPanel == null ? layout.profile : layout.bell;
        int x = start.x() - 3, y = start.y() - 3;
        int last = layout.settings == null ? 4 : 2;
        int w = layout.icons[last].right() - x + 3, h = layout.bell.h() + 6;
        Gfx.fillRound(g, x, y, w, h, 9, t.light ? t.cardSurface : 0xB51D1B18);
        Gfx.strokeRound(g, x, y, w, h, 9, 0.5f, t.light ? t.border : 0x99776551);
    }
    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        Look.refresh(MapleConfig.get(minecraft.gameDirectory.toPath()));
        MapleTheme t = theme();
        MapleTooltip.beginFrame(this);

        boolean hasAlerts = MapleNotificationIndicator.hasAlerts();
        if (socialIconBtn != null) socialIconBtn.withAlertDot(hasAlerts);
        if (bellButton != null) bellButton.withAlertDot(hasAlerts);

        drawSceneHeader(g, t);
        for (AbstractWidget w : widgets) w.render(g, mx, my, delta);

        int footerRight = width - (width < 400 ? 5 : 14);
        int maxVersionW = Math.max(40, footerRight - layout.quit.right() - 8);
        MapleUi.rightSmall(g, font, MapleUi.fitSmall(font, versionLine, maxVersionW), footerRight, layout.versionY,
            t.light ? 0xFFEAE5DC : Gfx.scaleAlpha(t.muted, 0.90f));

        boolean hoveredProfile = layout.profile != null && layout.profile.contains(mx, my);
        MapleNavigationBar.drawProfileChip(g, font, layout.profile, skin.get(), playerName, hoveredProfile || profileMenu.isOpen(), t);
        if (hoveredProfile && !profileMenu.isOpen() && !notificationTray.isOpen()) {
            MapleTooltip.track(layout.profile, "Account & Status", mx, my);
        }

        if (profileMenu.isOpen()) {
            profileMenu.render(g, font, layout.profile, mx, my, width, height, t);
        } else if (notificationTray.isOpen()) {
            notificationTray.render(g, font, mx, my, t);
        } else {
            MapleTooltip.renderTracked(g, font, width, height, t);
        }
    }

    private void drawSceneHeader(GuiGraphics g, MapleTheme t) {
        var m = layout.logoMark;
        float leaf = m.w() * 0.55f;
        dev.mapleclient.client.render.SharpImages.logo(g, m.x() + (m.w() - leaf) / 2, m.y() + (m.h() - leaf) / 2, leaf, 0xFFFFFFFF);
        if (layout.leftPanel != null) {
            g.pose().pushMatrix();
            g.pose().translate(width / 2f, layout.titleY);
            float scale = width >= 850 && height >= 500 ? 2.2f : 1.8f;
            g.pose().scale(scale, scale);
            MapleUi.centeredHeading(g, font, "MAPLE CLIENT", 0, 0, 0xFFFFE6C4);
            g.pose().popMatrix();
        } else {
            MapleUi.centeredSmall(g, font, "MAPLE CLIENT", width / 2, layout.titleY, 0xFFFFE6C4);
        }
        if (layout.leftPanel != null) {
            var left = layout.leftPanel;
            g.pose().pushMatrix();
            g.pose().translate(left.x() + 9, left.y() + 7);
            float scale = width >= 850 && height >= 500 ? 1.35f : 1f;
            g.pose().scale(scale, scale);
            MapleUi.smallText(g, font, "QUICK ACCESS", 0, 0, 0xFFFFD6A9, true);
            g.pose().popMatrix();
        }
    }
    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (profileMenu.isOpen() && profileMenu.mouseClicked(mx, my, event.button(), layout.profile)) return true;
        if (notificationTray.isOpen()) {
            if (notificationTray.mouseClicked(mx, my, event.button())) return true;
            if (layout != null && layout.bell != null && layout.bell.contains(mx, my)) return true;
        }
        if (super.mouseClicked(event, doubleClick)) return true;
        if (layout != null && layout.profile != null && layout.profile.contains(mx, my)) {
            notificationTray.close();
            profileMenu.toggle();
            return true;
        }
        return false;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (event.key() == Keys.ESCAPE) {
            if (profileMenu.isOpen()) {
                profileMenu.close();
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
        profileMenu.close();
        notificationTray.open(layout.bell.right(), layout.bell.bottom() + 4, width, height);
        return notificationTray.isOpen();
    }

    private MapleTheme theme() { return Look.CURRENT; }
}
