package dev.mapleclient.legacy.ui;

import dev.mapleclient.client.nativeui.MapleUiNative;
import dev.mapleclient.compat.PlatformDescriptor;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.runtime.RuntimeEnvironment;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleDashboardDesign;
import dev.mapleclient.core.theme.MapleDesignTokens;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.legacy.hud.LegacyModContext;
import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;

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
    private static final int CLOSE = 20;

    private MapleDashboardDesign.Layout layout;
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
        layout = MapleDashboardDesign.layout(contentWidth, contentHeight, 0);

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
            enabledModules, moduleTotal, -1, Collections.<String>emptyList(), actions,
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
        int top = -headerRise, middle = top + headerHeight / 2;
        Shapes.fillRound(canvas, 0, top, contentWidth, headerHeight, MapleDashboardDesign.CARD_RADIUS, theme.panel);
        Shapes.strokeRound(canvas, 0, top, contentWidth, headerHeight, MapleDashboardDesign.CARD_RADIUS, 0.5F, theme.border);
        canvas.texture(LegacyCanvas.MARK_HANDLE, 8, middle - 9, 18, 18, 0xFFFFFFFF);
        canvas.text("MAPLE CLIENT", 32, middle - 3, theme.text, MapleDashboardDesign.TYPOGRAPHY.heading(), LegacyCanvas.WEIGHT_BOLD, LegacyCanvas.ALIGN_LEFT);
        int close = closeLeft();
        boolean hovered = onClose(mouseX, mouseY);
        if (hovered) Shapes.fillRound(canvas, close, middle - CLOSE / 2, CLOSE, CLOSE, MapleDesignTokens.RADIUS_CONTROL, theme.cardHoverFill);
        canvas.icon(Icons.CLOSE, close + (CLOSE - 10) / 2, middle - 5, 10, hovered ? theme.text : theme.muted);
    }

    private int closeLeft() { return contentWidth - CLOSE - 6; }

    /** In the session's coordinates. */
    private boolean onClose(int x, int y) {
        int top = -headerRise + headerHeight / 2 - CLOSE / 2;
        return x >= closeLeft() && x < closeLeft() + CLOSE && y >= top && y < top + CLOSE;
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        if (ui != null && button == 0 && onClose(mouseX - originX, mouseY - originY)) client.setScreen(parent);
        else super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    void drain() {
        MapleUiNative.Session source = ui;
        for (int action; source == ui && ui != null && (action = source.pollAction()) >= 0;) {
            if (action == 5 || action == 1 && client.world != null) client.setScreen(new MapleLegacyHudEditorScreen(this));
            else if (action == 2) client.setScreen(new MapleLegacyModsScreen(this));
            else if (action == MapleDashboardDesign.WAYPOINTS) client.setScreen(new MapleLegacyModsScreen(this, "waypoint_list"));
            else if (action == MapleDashboardDesign.PROFILES) client.setScreen(new MapleLegacyModsScreen(this, "profiles"));
            else if (action == 1 || action == 6 || action == 7) client.setScreen(new MultiplayerScreen(this));
        }
    }
}
