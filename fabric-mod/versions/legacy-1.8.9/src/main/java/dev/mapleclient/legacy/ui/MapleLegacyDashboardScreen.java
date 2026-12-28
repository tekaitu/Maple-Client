package dev.mapleclient.legacy.ui;

import dev.mapleclient.client.nativeui.MapleUiNative;
import dev.mapleclient.compat.PlatformDescriptor;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.runtime.RuntimeEnvironment;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleDashboardDesign;
import dev.mapleclient.core.theme.MapleDesignTokens;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.ui.UiClock;
import dev.mapleclient.core.ui.UiFrame;
import dev.mapleclient.core.ui.UiType;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.util.Window;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.Display;

import java.util.Collections;
import java.util.List;

/**
 * Minecraft 1.8.9 host adapter for the production Maple-UI Dashboard tree.
 *
 * <p>This class owns only Minecraft lifecycle, host input translation, live data collection, and
 * navigation effects. Dashboard components, theme colors, action states, and Rust interaction
 * behavior are created by the same Maple-UI session used by the modern native path.</p>
 */
public final class MapleLegacyDashboardScreen extends Screen {
    private final Screen parent;
    /** Shared by every opening of the Dashboard so its glyphs are rasterized once; about 4 MB of texture memory. */
    private static LegacyCanvas canvas;
    private final UiFrame frame = new UiFrame();
    private final UiClock clock = new UiClock();
    private MapleUiNative.Session ui;
    private MapleDashboardDesign.Layout layout;
    private int contentX;
    private int contentY;
    private int contentWidth;
    private int contentHeight;
    private int laidOutScreenWidth;
    private int laidOutScreenHeight;

    public MapleLegacyDashboardScreen(Screen parent) {
        this.parent = parent;
    }

    @Override
    public void init() {
        closeUi();
        // Keep the Dashboard body inside a predictable safe area. All child geometry is produced
        // by the shared Core layout contract and consumed by Maple-UI's shared component tree.
        boolean compact = width < 360 || height < 210;
        int margin = compact ? MapleDesignTokens.PAGE_MARGIN_COMPACT : MapleDesignTokens.PAGE_MARGIN;
        int stageWidth = Math.min(width - margin * 2, MapleDesignTokens.CONTENT_MAX_WIDTH);
        contentX = (width - stageWidth) / 2;
        contentY = compact ? MapleDesignTokens.HEADER_HEIGHT_COMPACT + 7 : MapleDesignTokens.HEADER_HEIGHT + 15;
        contentWidth = Math.max(0, stageWidth);
        contentHeight = Math.max(0, height - margin - contentY);
        laidOutScreenWidth = width;
        laidOutScreenHeight = height;
        layout = MapleDashboardDesign.layout(contentWidth, contentHeight, 0);

        MapleConfig config = MapleConfig.get(client.runDirectory.toPath());
        MapleTheme theme = Appearance.theme(config);
        if (canvas == null) canvas = new LegacyCanvas(client.textRenderer);
        canvas.configure(new Window(client).getScaleFactor(), Appearance.minecraftFont(config));
        PlatformDescriptor platform = RuntimeEnvironment.platformDescriptor();
        List<MapleDashboardDesign.Action> actions = MapleDashboardDesign.quickActions(platform);
        MaplePlatformState.Snapshot account = MaplePlatformState.current();
        String accountName = account.signedIn()
            ? (account.username() == null ? "Connected" : account.username())
            : "Sign in via Launcher";
        int moduleTotal = ModRegistry.userVisible().size();
        int enabledModules = 0;
        for (dev.mapleclient.core.module.MapleMod module : ModRegistry.userVisible()) {
            if (module.enabled(config)) enabledModules++;
        }

        ui = MapleUiNative.createDashboard(contentWidth, contentHeight,
            guiScale(), false,
            MapleDashboardDesign.heroTitle(false), MapleDashboardDesign.heroDescription(false),
            MapleDashboardDesign.primaryAction(false), platform.dashboardLabel(), accountName,
            enabledModules, moduleTotal, -1, Collections.<String>emptyList(), actions,
            layout, theme,
            new MapleUiNative.HostTextMeasurer() {
                @Override
                public float[] measure(String value, float fontSize, int weight) {
                    return new float[] {canvas.width(value, UiType.of(fontSize, weight)), UiType.LINE_HEIGHT};
                }
            });
        clock.reset();
    }

    @Override
    public void render(int mouseX, int mouseY, float partialTicks) {
        if (width != laidOutScreenWidth || height != laidOutScreenHeight) init();
        renderBackground();
        if (ui == null) {
            drawUnavailable();
            super.render(mouseX, mouseY, partialTicks);
            return;
        }

        float scale = guiScale();
        int nextWidth = Math.max(1, contentWidth);
        int nextHeight = Math.max(1, height - contentY
            - ((width < 360 || height < 210) ? MapleDesignTokens.PAGE_MARGIN_COMPACT : MapleDesignTokens.PAGE_MARGIN));
        ui.resizeIfNeeded(nextWidth, nextHeight, scale);
        contentWidth = nextWidth;
        contentHeight = nextHeight;
        ui.pointerMoved(mouseX - contentX, mouseY - contentY);
        ui.frame(clock.step(System.nanoTime()));
        drawFrame(ui.render(mouseX - contentX, mouseY - contentY));
        drainActions();
        super.render(mouseX, mouseY, partialTicks);
    }

    private void drawFrame(byte[] encoded) {
        try {
            frame.update(encoded);
        } catch (IllegalArgumentException malformed) {
            System.err.println("[Maple UI] Rejected a malformed frame: " + malformed.getMessage());
            return;
        }
        canvas.begin(contentX, contentY);
        try {
            frame.draw(canvas);
        } finally {
            canvas.end();
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        if (ui != null && inContent(mouseX, mouseY)
            && ui.mouse(mouseX - contentX, mouseY - contentY, button, true)) {
            drainActions();
            return;
        }
        super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int button) {
        if (ui != null && ui.mouse(mouseX - contentX, mouseY - contentY, button, false)) {
            drainActions();
            return;
        }
        super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    protected void keyPressed(char typedChar, int keyCode) {
        if (ui != null) {
            int key = toUiKey(keyCode);
            if (key >= 0 && ui.key(key, true,
                Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT),
                Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL),
                Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU))) {
                drainActions();
                return;
            }
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            client.setScreen(parent);
            return;
        }
        super.keyPressed(typedChar, keyCode);
    }

    @Override
    public void removed() {
        closeUi();
        super.removed();
    }

    private boolean inContent(int mouseX, int mouseY) {
        return mouseX >= contentX && mouseX < contentX + contentWidth
            && mouseY >= contentY && mouseY < contentY + contentHeight;
    }

    private void drainActions() {
        MapleUiNative.Session source = ui;
        if (source == null) return;
        for (int action; (action = source.pollAction()) >= 0;) {
            if (action == 1 || action == 6 || action == 7) {
                client.setScreen(new MultiplayerScreen(this));
                return;
            }
        }
    }

    private void drawUnavailable() {
        String heading = "Maple UI runtime is unavailable";
        String detail = "Load a compatible Maple-UI native library to open this Dashboard.";
        int headingWidth = textRenderer.getStringWidth(heading);
        int detailWidth = textRenderer.getStringWidth(detail);
        textRenderer.draw(heading, (width - headingWidth) / 2, height / 2 - 8, 0xFFFFFFFF);
        textRenderer.draw(detail, (width - detailWidth) / 2, height / 2 + 6, 0xFFB9B9C5);
        String back = "Press Escape to return";
        textRenderer.draw(back, (width - textRenderer.getStringWidth(back)) / 2, height / 2 + 22, 0xFF90909A);
    }

    private void closeUi() {
        if (ui != null) {
            ui.close();
            ui = null;
        }
    }

    private float guiScale() {
        float scaleX = Display.getWidth() / (float) Math.max(1, width);
        float scaleY = Display.getHeight() / (float) Math.max(1, height);
        return Math.max(1.0F, Math.min(scaleX, scaleY));
    }

    /** Maps LWJGL 2 / Minecraft 1.8.9 scan codes to Maple-UI's GLFW-compatible key contract. */
    private static int toUiKey(int keyCode) {
        switch (keyCode) {
            case Keyboard.KEY_ESCAPE: return 256;
            case Keyboard.KEY_RETURN: return 257;
            case Keyboard.KEY_TAB: return 258;
            case Keyboard.KEY_SPACE: return 32;
            case Keyboard.KEY_BACK: return 259;
            case Keyboard.KEY_DELETE: return 261;
            case Keyboard.KEY_LEFT: return 263;
            case Keyboard.KEY_RIGHT: return 262;
            case Keyboard.KEY_UP: return 265;
            case Keyboard.KEY_DOWN: return 264;
            case Keyboard.KEY_HOME: return 268;
            case Keyboard.KEY_END: return 269;
            default: return keyCode >= 0 ? keyCode : -1;
        }
    }
}
