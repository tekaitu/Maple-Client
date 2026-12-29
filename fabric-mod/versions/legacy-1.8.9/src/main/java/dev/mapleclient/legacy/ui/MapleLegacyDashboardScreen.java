package dev.mapleclient.legacy.ui;

import dev.mapleclient.client.nativeui.MapleUiNative;
import dev.mapleclient.compat.PlatformDescriptor;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.dashboard.DashboardConfig;
import dev.mapleclient.core.dashboard.MapleDashboard;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.runtime.RuntimeEnvironment;
import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleDashboardDesign;
import dev.mapleclient.core.theme.MapleDesignTokens;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.legacy.hud.LegacyModContext;
import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.gui.screen.ConnectScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.network.ServerInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Minecraft 1.8.9 host adapter for the production Maple-UI Dashboard tree.
 *
 * <p>This class owns only Minecraft lifecycle, host input translation, live data collection, and
 * navigation effects. Dashboard components, theme colors, action states, and Rust interaction
 * behavior are created by the same Maple-UI session used by the modern native path.</p>
 */
public final class MapleLegacyDashboardScreen extends MapleLegacyScreen {
    private MapleDashboardDesign.Layout layout;
    private List<DashboardConfig.Partner> featured = Collections.emptyList();
    private int contentWidth;
    private int contentHeight;
    private int laidOutScreenWidth;
    private int laidOutScreenHeight;
    /** The bar above the session: its height, and how far its top is above the session. */
    private int headerHeight, headerRise;

    public MapleLegacyDashboardScreen(Screen parent) {
        super(parent);
    }

    @Override
    void open() {
        boolean inWorld = client.world != null;
        // Keep the Dashboard body inside a predictable safe area. All child geometry is produced
        // by the shared Core layout contract and consumed by Maple-UI's shared component tree.
        boolean compact = width < 360 || height < 210;
        int margin = compact ? MapleDesignTokens.PAGE_MARGIN_COMPACT : MapleDesignTokens.PAGE_MARGIN;
        int stageWidth = Math.min(width - margin * 2, MapleDesignTokens.CONTENT_MAX_WIDTH);
        originX = (width - stageWidth) / 2;
        originY = compact ? MapleDesignTokens.HEADER_HEIGHT_COMPACT + 7 : MapleDesignTokens.HEADER_HEIGHT + 15;
        headerHeight = MapleDesignTokens.HEADER_HEIGHT_COMPACT;
        headerRise = originY - 3;
        if (!compact) {
            headerHeight = MapleDesignTokens.HEADER_HEIGHT + 2;
            headerRise = originY - 5;
        }
        contentWidth = Math.max(0, stageWidth);
        contentHeight = Math.max(0, height - margin - originY);
        laidOutScreenWidth = width;
        laidOutScreenHeight = height;
        List<String> partners = new ArrayList<String>();
        List<DashboardConfig.Partner> listed = MapleDashboard.get().partners();
        featured = inWorld ? Collections.<DashboardConfig.Partner>emptyList() : listed.subList(0, Math.min(2, listed.size()));
        for (DashboardConfig.Partner partner : featured) {
            partners.add(partner.name());
            partners.add(partner.description());
        }
        layout = MapleDashboardDesign.layout(contentWidth, contentHeight, featured.size());

        MapleConfig config = LegacyModContext.INSTANCE.config();
        MapleTheme theme = Appearance.theme(config);
        PlatformDescriptor platform = RuntimeEnvironment.platformDescriptor();
        List<MapleDashboardDesign.Action> actions = MapleDashboardDesign.quickActions(platform);
        MaplePlatformState.Snapshot account = MaplePlatformState.current();
        String accountName = account.signedIn()
            ? (account.username() == null ? "Connected" : LegacyMods.hideName(account.username()))
            : "Sign in via Launcher";
        int moduleTotal = ModRegistry.userVisible().size();
        int enabledModules = 0;
        for (dev.mapleclient.core.module.MapleMod module : ModRegistry.userVisible()) {
            if (module.enabled(config)) enabledModules++;
        }

        ui = MapleUiNative.createDashboard(contentWidth, contentHeight,
            guiScale(), inWorld,
            MapleDashboardDesign.heroTitle(inWorld), MapleDashboardDesign.heroDescription(inWorld),
            MapleDashboardDesign.primaryAction(inWorld), platform.dashboardLabel(), accountName,
            enabledModules, moduleTotal, -1, partners, actions,
            layout, theme,
            LegacyCanvas.shared());
    }

    @Override
    public void render(int mouseX, int mouseY, float partialTicks) {
        if (width != laidOutScreenWidth || height != laidOutScreenHeight) init();
        if (client.world == null) LegacyBackdrop.draw(width, height);
        else renderBackground();
        if (ui == null) {
            drawUnavailable("The Maple Dashboard is unavailable");
            return;
        }

        float scale = guiScale();
        int nextWidth = Math.max(1, contentWidth);
        int nextHeight = Math.max(1, height - originY
            - ((width < 360 || height < 210) ? MapleDesignTokens.PAGE_MARGIN_COMPACT : MapleDesignTokens.PAGE_MARGIN));
        ui.resizeIfNeeded(nextWidth, nextHeight, scale);
        contentWidth = nextWidth;
        contentHeight = nextHeight;
        drawUi(mouseX, mouseY);
    }

    @Override
    void drawAround(LegacyCanvas canvas, int mouseX, int mouseY) {
        MapleTheme theme = Appearance.theme(LegacyModContext.INSTANCE.config());
        LegacyHeader.draw(canvas, header(), onClose(mouseX, mouseY), theme);
    }

    /** In the session's coordinates, as is the pointer in {@link #onClose}. */
    private Rect header() { return new Rect(0, -headerRise, contentWidth, headerHeight); }
    private boolean onClose(int x, int y) { return LegacyHeader.close(header()).contains(x, y); }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        if (ui != null && button == 0 && onClose(mouseX - originX, mouseY - originY)) client.setScreen(parent);
        else super.mouseClicked(mouseX, mouseY, button);
    }

    /** Minecraft's own way to a server, with its own page while connecting and, after a refusal, a button to the server list. */
    private void join(DashboardConfig.Partner server) {
        client.setScreen(new ConnectScreen(new MultiplayerScreen(this), client, new ServerInfo(server.name(), server.address(), false)));
    }

    @Override
    void drain() {
        MapleUiNative.Session source = ui;
        for (int action; source == ui && ui != null && (action = source.pollAction()) >= 0;) {
            if (action == 5 || action == 1 && client.world != null) client.setScreen(new MapleLegacyHudEditorScreen(this));
            else if (action == 2) client.setScreen(new MapleLegacyModsScreen(this));
            else if (action == MapleDashboardDesign.WAYPOINTS) client.setScreen(new MapleLegacyModsScreen(this, "waypoint_list"));
            else if (action == MapleDashboardDesign.PROFILES) client.setScreen(new MapleLegacyModsScreen(this, "profiles"));
            else if (action == 1) client.setScreen(new MultiplayerScreen(this));
            else if ((action == 6 || action == 7) && action - 6 < featured.size()) join(featured.get(action - 6));
        }
    }
}
