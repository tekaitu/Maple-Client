package dev.mapleclient.client;

import dev.mapleclient.client.render.McCanvas;

import dev.mapleclient.core.render.Icons;
import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.dashboard.MapleDashboard;
import dev.mapleclient.client.dashboard.DashboardConfig;
import dev.mapleclient.client.dashboard.ServerStatus;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.ui.Glyphs;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.Look;
import dev.mapleclient.client.ui.MenuButton;
import dev.mapleclient.core.layout.MenuLayout;
import dev.mapleclient.client.ui.PartnerTile;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Maple main menu, laid out like the Feather client's: centred logo and button column, profile chip with six icon buttons
 * top right, a vertical partner strip on the left and a promotion banner bottom right. All dynamic content (partners,
 * banners, store link) comes from {@link MapleDashboard}. It extends the vanilla TitleScreen so other mods and the game still
 * see a title screen, but it owns its layout and draws every element exactly once, back to front.
 */
public final class MapleTitleScreen extends TitleScreen {
    private final List<AbstractWidget> widgets = new ArrayList<>();
    private final List<PartnerTile> tiles = new ArrayList<>();
    private MenuLayout layout;
    private DashboardConfig dashboard;
    private Supplier<PlayerSkin> skin;
    private String playerName = "";
    private String versionLine = "";
    private long openedAt;

    public MapleTitleScreen() { super(false); }

    @Override protected void init() {
        widgets.clear();
        tiles.clear();
        MapleDashboard.refreshOnce();
        dashboard = MapleDashboard.get();
        Minecraft mc = minecraft;
        if (skin == null) skin = mc.getSkinManager().createLookup(mc.getGameProfile(), false);
        playerName = mc.getUser().getName();
        String coreVer = modVersion("maple_core");
        if ("?".equals(coreVer)) coreVer = modVersion("cirrus_fabric");
        versionLine = dev.mapleclient.core.theme.Brand.SHORT + " " + coreVer + "  ·  Minecraft " + modVersion("minecraft");
        if (openedAt == 0) openedAt = System.currentTimeMillis();

        var snap = MaplePlatformState.current();
        boolean verifiedLeaf = snap.signedIn() && snap.verifiedPlayer();
        int nameWidth = MapleUi.bodyWidth(font, playerName) + (verifiedLeaf ? leafSlot() : 0);
        layout = new MenuLayout(width, height, dashboard.partners().size(), MapleUi.headingWidth(font, dev.mapleclient.core.theme.Brand.NAME.toUpperCase(java.util.Locale.ROOT)), nameWidth);
        MenuLayout.Rect[] b = layout.buttons;
        DashboardConfig.Store store = dashboard.store();

        add(MenuButton.list(b[0].x(), b[0].y(), b[0].w(), b[0].h(), "Singleplayer", Icons.SINGLEPLAYER, x -> minecraft.setScreen(new SelectWorldScreen(this))));
        add(MenuButton.list(b[1].x(), b[1].y(), b[1].w(), b[1].h(), "Multiplayer", Icons.MULTIPLAYER, x -> minecraft.setScreen(new MapleJoinMultiplayerScreen(this))));
        add(MenuButton.list(b[2].x(), b[2].y(), b[2].w(), b[2].h(), "Cosmetics", Icons.COSMETICS, x -> minecraft.setScreen(new WardrobeScreen(this))));
        add(MenuButton.list(b[3].x(), b[3].y(), b[3].w(), b[3].h(), "Screenshots", Icons.SCREENSHOTS, x -> PlatformOpen.folder(PlatformOpen.screenshots())));
        MenuButton storeButton = MenuButton.primary(b[4].x(), b[4].y(), b[4].w(), b[4].h(), store.label(), Icons.STORE, x -> PlatformOpen.link(this, store.url()));
        if (!store.enabled()) storeButton.setTooltip(Tooltip.create(Component.literal("The Maple store is not connected yet. It is configured from the Maple dashboard.")));
        else if (!dashboard.storePromos().isEmpty()) storeButton.setTooltip(Tooltip.create(Component.literal(dashboard.storePromos().get(0).text())));
        add(storeButton);
        MenuLayout.Rect q = layout.quit;
        add(MenuButton.quit(q.x(), q.y(), q.w(), q.h(), "QUIT GAME", x -> minecraft.stop()));

        MenuLayout.Rect[] i = layout.icons;
        add(MenuButton.square(i[0].x(), i[0].y(), i[0].w(), Icons.GRID, "Mod menu  (Right Shift)", x -> minecraft.setScreen(new MapleMenuScreen(this))));
        add(MenuButton.square(i[1].x(), i[1].y(), i[1].w(), Icons.SPARKLES, "Appearance & themes", x -> minecraft.setScreen(new MapleMenuScreen(this).withAppearance())));
        add(MenuButton.square(i[2].x(), i[2].y(), i[2].w(), Icons.SETTINGS, "Game options", x -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))));
        add(MenuButton.square(i[3].x(), i[3].y(), i[3].w(), Icons.BOX, "Maple home", x -> minecraft.setScreen(new MapleDashboardScreen(this))));
        add(MenuButton.square(i[4].x(), i[4].y(), i[4].w(), Icons.LIST, "HUD editor", x -> minecraft.setScreen(new HudEditorScreen(this))));

        for (int n = 0; n < layout.partnerTiles.length; n++) {
            DashboardConfig.Partner p = dashboard.partners().get(n);
            MenuLayout.Rect r = layout.partnerTiles[n];
            PartnerTile tile = new PartnerTile(r.x(), r.y(), r.w(), p, x -> join(p));
            tiles.add(tile);
            add(tile);
            ServerStatus.ensurePinged(p.name(), p.address());
        }
    }

    private void join(DashboardConfig.Partner p) {
        ConnectScreen.startConnecting(this, minecraft, ServerAddress.parseString(p.address()), ServerStatus.data(p.name(), p.address()), false, null);
    }

    private static String modVersion(String id) {
        return FabricLoader.getInstance().getModContainer(id).map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
    }

    private void add(AbstractWidget widget) { widgets.add(widget); addRenderableWidget(widget); }

    /** Minecraft's panorama under a subtle theme-reactive atmospheric vignette so Maple themes and foreground cards stay distinct. */
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        Look.refresh(dev.mapleclient.core.config.MapleConfig.get(minecraft.gameDirectory.toPath()));
        renderPanorama(g, delta);
        MapleTheme t = theme();
        int tintBase = 0xFF000000 | (t.panel & 0xFFFFFF);
        var canvas = McCanvas.of(g);
        canvas.fill(0, 0, width, height, Gfx.withAlpha(tintBase, t.light ? 0x26 : (t.glass ? 0x1A : 0x38)));
        int bandH = Math.max(12, height / 14);
        for (int i = 0; i < 5; i++) {
            int a = (5 - i) * (t.light ? 7 : 12);
            canvas.fill(0, i * bandH, width, (i + 1) * bandH, Gfx.withAlpha(tintBase, a));
            int by = height - (i + 1) * bandH;
            canvas.fill(0, by, width, by + bandH, Gfx.withAlpha(tintBase, a));
        }
    }

    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        Look.refresh(dev.mapleclient.core.config.MapleConfig.get(minecraft.gameDirectory.toPath()));
        MapleTheme t = theme();
        drawColumnCard(g, t);
        drawLogo(g, t);
        drawStrip(g, t);
        for (AbstractWidget w : widgets) w.render(g, mx, my, delta);
        MapleUi.centeredSmall(g, font, versionLine, width / 2, layout.versionY, t.light ? 0xFF2D2822 : Gfx.scaleAlpha(t.muted, 0.9f));
        drawProfile(g, mx, my, t);
        drawBanner(g, t);
    }

    private void drawColumnCard(GuiGraphics g, MapleTheme t) {
        if (layout == null || layout.buttons[0] == null || layout.quit == null) return;
        int padX = Math.max(5, Math.round(layout.scale * 7));
        int padTop = Math.max(5, Math.round(layout.scale * 7));
        int padBot = Math.max(5, Math.round(layout.scale * 6));
        int cx = layout.buttons[0].x() - padX;
        int cy = layout.buttons[0].y() - padTop;
        int cw = layout.buttons[0].w() + padX * 2;
        int ch = layout.quit.bottom() - cy + padBot;
        if (layout.banner != null && cx + cw > layout.banner.x() - 2) return;
        int fill = t.light ? Gfx.withAlpha(t.panel, 0xCC) : Gfx.withAlpha(t.panel | 0xFF000000, t.glass ? 0x5A : 0x7E);
        Gfx.fillRound(g, cx, cy, cw, ch, 10, fill);
        if (Look.GLASS) MapleUi.glassSheen(g, cx, cy, cw, ch, 10, 0x10);
        else if (cw > 24) Gfx.hairline(g, cx + 10, cy + 1, cw - 20, t.light ? 0x80FFFFFF : 0x1CFFFFFF);
        Gfx.strokeRound(g, cx, cy, cw, ch, 10, 0.5f, t.border);
    }

    private void drawLogo(GuiGraphics g, MapleTheme t) {
        MenuLayout.Rect m = layout.logoMark;
        int accentInk = t.light ? t.accent : t.accentLight;
        MapleAssetTextures.drawMark(g, m.x(), m.y(), m.w(), m.h(), accentInk);
        if (layout.logoText) {
            String first = dev.mapleclient.core.theme.Brand.SHORT.toUpperCase(java.util.Locale.ROOT);
            String second = " CLIENT";
            MapleUi.headingText(g, font, first, layout.logoTextX, layout.logoTextY, t.light ? t.text : 0xFFFFFFFF);
            int firstW = MapleUi.headingWidth(font, first);
            MapleUi.headingText(g, font, second, layout.logoTextX + firstW, layout.logoTextY, accentInk);
        }
    }

    private static int cardShade(MapleTheme t) {
        return t.light ? Gfx.withAlpha(t.panel, 0xE6) : Gfx.withAlpha(t.panel | 0xFF000000, t.glass ? 0x8A : 0xBA);
    }

    private void drawStrip(GuiGraphics g, MapleTheme t) {
        MenuLayout.Rect s = layout.sidebar;
        if (s == null) return;
        Gfx.fillRound(g, s.x(), s.y(), s.w(), s.h(), 7, cardShade(t));
        if (Look.GLASS) MapleUi.glassSheen(g, s.x(), s.y(), s.w(), s.h(), 7, 0x10);
        Gfx.strokeRound(g, s.x(), s.y(), s.w(), s.h(), 7, 0.5f, t.border);
    }

    private void drawProfile(GuiGraphics g, int mx, int my, MapleTheme t) {
        MenuLayout.Rect p = layout.profile;
        if (p == null) return;
        boolean hover = mx >= p.x() && mx < p.right() && my >= p.y() && my < p.bottom();
        float radius = Math.min(p.h() * 0.24f, 8f);
        int accentInk = t.light ? t.accent : t.accentLight;
        Gfx.fillRound(g, p.x(), p.y(), p.w(), p.h(), radius, hover ? Gfx.mix(cardShade(t), t.accentGlow, 0.35f) : cardShade(t));
        if (Look.GLASS) MapleUi.glassSheen(g, p.x(), p.y(), p.w(), p.h(), radius, 0x12);
        Gfx.strokeRound(g, p.x(), p.y(), p.w(), p.h(), radius, 0.5f, hover ? Gfx.withAlpha(accentInk, 0xC0) : t.border);
        int face = Math.max(10, p.h() - 8), pad = Math.max(4, Math.round(layout.scale * 6));
        PlayerFaceRenderer.draw(g, skin.get(), p.x() + pad - 1, p.y() + (p.h() - face) / 2, face);
        int tx = p.x() + pad - 1 + face + pad;
        var snap = MaplePlatformState.current();
        if (snap.signedIn() && snap.verifiedPlayer()) {
            int leaf = 12;
            MapleAssetTextures.drawRankLeaf(g, MaplePlatformState.rankForLocal(), tx, p.y() + (p.h() - leaf) / 2, leaf);
            tx += leafSlot();
        }
        MapleUi.text(g, font, MapleUi.fitBody(font, playerName, p.right() - pad - tx), tx, p.y() + (p.h() - MapleUi.LINE) / 2, t.text, false);
    }

    /** Width reserved for the leaf in front of the username: the leaf (12 px) and a gap. */
    private static int leafSlot() { return 16; }

    private void drawBanner(GuiGraphics g, MapleTheme t) {
        MenuLayout.Rect r = layout.banner;
        if (r == null || dashboard.banners().isEmpty()) return;
        List<DashboardConfig.Banner> banners = dashboard.banners();
        int index = (int) ((System.currentTimeMillis() / 9000L) % banners.size());
        DashboardConfig.Banner b = banners.get(index);
        float radius = Math.min(8f, r.h() * 0.1f);
        Gfx.fillRound(g, r.x(), r.y(), r.w(), r.h(), radius, cardShade(t));
        if (Look.GLASS) MapleUi.glassSheen(g, r.x(), r.y(), r.w(), r.h(), radius, 0x12);
        Gfx.strokeRound(g, r.x(), r.y(), r.w(), r.h(), radius, 0.5f, t.border);
        int pad = Math.max(6, Math.round(layout.scale * 8)), tw = r.w() - pad * 2;
        int y = r.y() + pad;
        MapleUi.headingText(g, font, MapleUi.fit(font, b.title(), tw, MapleUi::heading), r.x() + pad, y, t.text);
        y += MapleUi.LINE + 4;
        for (var line : font.split(MapleUi.small(b.subtitle()), tw)) {
            if (y + 8 > r.bottom() - pad - (b.cta().isEmpty() ? 0 : 12)) break;
            MapleUi.smallText(g, font, line.toString(), r.x() + pad, y + 1, t.muted, false);
            y += 10;
        }
        if (!b.cta().isEmpty()) {
            int cw = MapleUi.bodyWidth(font, b.cta()) + 14, ch = 13, cy = r.bottom() - pad - ch + 3;
            Gfx.fillRound(g, r.x() + pad, cy, cw, ch, ch / 2f, t.accent);
            MapleUi.text(g, font, b.cta(), r.x() + pad + 7, cy + 2, t.onAccent, false);
        }
        if (banners.size() > 1) {
            int dotActive = t.light ? t.accent : 0xFFFFFFFF;
            int dotIdle = t.light ? Gfx.withAlpha(t.muted, 0x66) : 0x66FFFFFF;
            for (int i = 0; i < banners.size(); i++) Gfx.fillRound(g, r.right() - pad - (banners.size() - i) * 6, r.bottom() - 8, 3, 3, 1.5f, i == index ? dotActive : dotIdle);
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        MenuLayout.Rect p = layout == null ? null : layout.profile;
        if (p != null && event.x() >= p.x() && event.x() < p.right() && event.y() >= p.y() && event.y() < p.bottom()) {
            minecraft.setScreen(new MapleDashboardScreen(this));
            return true;
        }
        MenuLayout.Rect r = layout == null ? null : layout.banner;
        if (r != null && !dashboard.banners().isEmpty() && event.x() >= r.x() && event.x() < r.right() && event.y() >= r.y() && event.y() < r.bottom()) {
            DashboardConfig.Banner b = dashboard.banners().get((int) ((System.currentTimeMillis() / 9000L) % dashboard.banners().size()));
            return PlatformOpen.link(this, b.url());
        }
        return false;
    }

    @Override public void tick() {
        ServerStatus.tick();
        for (PartnerTile tile : tiles) tile.refreshTooltip();
    }
    @Override public void added() { }
    @Override public void removed() { }

    /** The chosen theme: the menu's accent, borders and text follow Appearance (button surfaces stay dark over the bright panorama). */
    private MapleTheme theme() { return Look.CURRENT; }
}
