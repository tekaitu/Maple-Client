package dev.mapleclient.client;

import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.dashboard.DashboardConfig;
import dev.mapleclient.client.dashboard.MapleDashboard;
import dev.mapleclient.client.dashboard.ServerStatus;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.Look;
import dev.mapleclient.client.ui.MapleContentCard;
import dev.mapleclient.client.ui.MapleNavigationBar;
import dev.mapleclient.client.ui.MapleNotificationIndicator;
import dev.mapleclient.client.ui.MapleNotificationTray;
import dev.mapleclient.client.ui.MaplePanel;
import dev.mapleclient.client.ui.MapleServerRail;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.ui.MenuButton;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.layout.MenuLayout;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.Brand;
import dev.mapleclient.core.theme.MapleTheme;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Feather-inspired Maple main menu with an original Maple ember aesthetic:
 * centered translucent backdrop card with Maple leaf lockup + 5 primary buttons + quiet Quit,
 * persistent left vertical Server Rail backed by real {@code servers.dat} &amp; dashboard partners,
 * top-right Profile chip + Bell Notification Tray + quick-action icon cluster, and bottom-right spotlight card.
 */
public final class MapleTitleScreen extends TitleScreen {
    private final List<AbstractWidget> widgets = new ArrayList<>();
    private final MapleServerRail serverRail = new MapleServerRail();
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

    public MapleTitleScreen() { super(false); }

    @Override protected void init() {
        widgets.clear();
        MapleDashboard.refreshOnce();
        dashboard = MapleDashboard.get();
        Minecraft mc = minecraft;
        if (skin == null) skin = mc.getSkinManager().createLookup(mc.getGameProfile(), false);
        playerName = mc.getUser().getName();
        String coreVer = modVersion("maple_core");
        if ("?".equals(coreVer)) coreVer = modVersion("cirrus_fabric");
        versionLine = Brand.SHORT + " " + coreVer + "  ·  Minecraft " + modVersion("minecraft");

        serverRail.reload(mc, dashboard);

        var snap = MaplePlatformState.current();
        boolean verifiedLeaf = snap.signedIn() && snap.verifiedPlayer();
        int nameWidth = MapleUi.bodyWidth(font, playerName) + (verifiedLeaf ? 16 : 0);
        layout = new MenuLayout(
            width,
            height,
            serverRail.count(),
            MapleUi.headingWidth(font, Brand.NAME.toUpperCase(Locale.ROOT)),
            nameWidth,
            true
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

        MenuButton storeButton = MenuButton.primary(b[4].x(), b[4].y(), b[4].w(), b[4].h(), store.label(), Icons.STORE,
            x -> PlatformOpen.link(this, store.url()));
        if (!store.enabled()) {
            storeButton.setTooltip(Tooltip.create(Component.literal("The Maple store is not connected yet. It is configured from the Maple dashboard.")));
        } else if (!dashboard.storePromos().isEmpty()) {
            storeButton.setTooltip(Tooltip.create(Component.literal(dashboard.storePromos().get(0).text())));
        }
        add(storeButton);

        MenuLayout.Rect q = layout.quit;
        add(MenuButton.quit(q.x(), q.y(), q.w(), q.h(), "QUIT GAME", x -> minecraft.stop()));

        MenuLayout.Rect[] i = layout.icons;
        add(MenuButton.square(i[0].x(), i[0].y(), i[0].w(), Icons.GLOBE, "Maple home",
            x -> minecraft.setScreen(new MapleDashboardScreen(this))));
        socialIconBtn = MenuButton.square(i[1].x(), i[1].y(), i[1].w(), Icons.CHAT, "Friends & Chat",
            x -> minecraft.setScreen(new SocialScreen(this)));
        add(socialIconBtn);
        add(MenuButton.square(i[2].x(), i[2].y(), i[2].w(), Icons.GRID, "Mods  (Right Shift)",
            x -> minecraft.setScreen(new MapleMenuScreen(this))));
        add(MenuButton.square(i[3].x(), i[3].y(), i[3].w(), Icons.SPARKLES, "Appearance & themes",
            x -> minecraft.setScreen(new MapleMenuScreen(this).withAppearance())));
        add(MenuButton.square(i[4].x(), i[4].y(), i[4].w(), Icons.SETTINGS, "Minecraft options",
            x -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))));

        if (layout.bell != null) {
            bellButton = MenuButton.square(layout.bell.x(), layout.bell.y(), layout.bell.w(), Icons.BELL, "Notifications",
                x -> notificationTray.toggle(layout.bell.right(), layout.bell.bottom() + 4, width, height));
            add(bellButton);
        } else {
            bellButton = null;
        }

        serverRail.attachWidgets(layout, this::add);
    }

    private static String modVersion(String id) {
        return FabricLoader.getInstance().getModContainer(id).map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
    }

    private void add(AbstractWidget widget) {
        widgets.add(widget);
        addRenderableWidget(widget);
    }

    /** Minecraft panorama under a theme-tinted atmospheric scrim so all 7 Maple themes stay crisp. */
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        Look.refresh(MapleConfig.get(minecraft.gameDirectory.toPath()));
        renderPanorama(g, delta);
        MapleTheme t = theme();
        int tintBase = 0xFF000000 | (t.panel & 0xFFFFFF);
        var canvas = McCanvas.of(g);
        canvas.fill(0, 0, width, height, Gfx.withAlpha(tintBase, t.light ? 0x22 : (t.glass ? 0x16 : 0x3A)));
        int bandH = Math.max(12, height / 14);
        for (int i = 0; i < 5; i++) {
            int a = (5 - i) * (t.light ? 7 : 12);
            canvas.fill(0, i * bandH, width, (i + 1) * bandH, Gfx.withAlpha(tintBase, a));
            int by = height - (i + 1) * bandH;
            canvas.fill(0, by, width, by + bandH, Gfx.withAlpha(tintBase, a));
        }
    }

    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        Look.refresh(MapleConfig.get(minecraft.gameDirectory.toPath()));
        MapleTheme t = theme();

        boolean hasAlerts = MapleNotificationIndicator.hasAlerts();
        if (socialIconBtn != null) socialIconBtn.withAlertDot(hasAlerts);
        if (bellButton != null) bellButton.withAlertDot(hasAlerts);

        if (layout != null && layout.menuCard != null) {
            MaplePanel.translucentCard(g, layout.menuCard.x(), layout.menuCard.y(), layout.menuCard.w(), layout.menuCard.h(), 12, t);
        }
        drawLogo(g, t);
        for (AbstractWidget w : widgets) w.render(g, mx, my, delta);

        MapleUi.centeredSmall(g, font, versionLine, width / 2, layout.versionY,
            t.light ? 0xFF2D2822 : Gfx.scaleAlpha(t.muted, 0.92f));

        boolean hoveredProfile = layout.profile != null && layout.profile.contains(mx, my);
        MapleNavigationBar.drawProfileChip(g, font, layout.profile, skin.get(), playerName, hoveredProfile, t);
        MapleContentCard.draw(g, font, layout.banner, dashboard, mx, my, t);
        serverRail.renderRailAndDetail(g, font, layout, width, height, mx, my, t, this);

        if (notificationTray.isOpen()) {
            notificationTray.render(g, font, mx, my, t);
        }
    }

    private void drawLogo(GuiGraphics g, MapleTheme t) {
        MenuLayout.Rect m = layout.logoMark;
        int accentInk = t.light ? t.accent : t.accentLight;
        MapleAssetTextures.drawMark(g, m.x(), m.y(), m.w(), m.h(), accentInk);
        if (layout.logoText) {
            String first = Brand.SHORT.toUpperCase(Locale.ROOT);
            String second = " CLIENT";
            MapleUi.headingText(g, font, first, layout.logoTextX, layout.logoTextY, t.light ? t.text : 0xFFFFFFFF);
            int firstW = MapleUi.headingWidth(font, first);
            MapleUi.headingText(g, font, second, layout.logoTextX + firstW, layout.logoTextY, accentInk);
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (notificationTray.isOpen()) {
            if (notificationTray.mouseClicked(mx, my, event.button())) return true;
            if (layout != null && layout.bell != null && layout.bell.contains(mx, my)) return true;
        }
        if (serverRail.mouseClicked(mx, my, event.button())) return true;
        if (super.mouseClicked(event, doubleClick)) return true;
        if (layout != null && layout.profile != null && layout.profile.contains(mx, my)) {
            minecraft.setScreen(new MapleDashboardScreen(this));
            return true;
        }
        if (layout != null && MapleContentCard.handleClick(this, layout.banner, dashboard, mx, my)) {
            return true;
        }
        return false;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (event.key() == Keys.ESCAPE) {
            if (notificationTray.isOpen()) {
                notificationTray.close();
                return true;
            }
            if (serverRail.dismissPopup()) {
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override public void tick() {
        ServerStatus.tick();
        serverRail.tick();
    }

    @Override public void added() { }
    @Override public void removed() { }

    /** Test hooks used by MapleScreenshotTest to verify persistent rail and notification tray behavior. */
    public boolean hasServerRailForTest() { return layout != null && layout.rail != null; }
    public int serverRailCountForTest() { return serverRail.count(); }
    public boolean openNotificationsForTest() {
        if (layout == null || layout.bell == null) return false;
        notificationTray.open(layout.bell.right(), layout.bell.bottom() + 4, width, height);
        return notificationTray.isOpen();
    }

    private MapleTheme theme() { return Look.CURRENT; }
}
