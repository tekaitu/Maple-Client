package dev.mapleclient.client.runtime;

import dev.mapleclient.client.MapleDashboardScreen;
import dev.mapleclient.client.MapleHudSettings;
import dev.mapleclient.client.MapleMenus;
import dev.mapleclient.client.MapleTitleScreen;
import dev.mapleclient.client.MapleWelcomeScreen;
import dev.mapleclient.client.asset.AssetManager;
import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.asset.MapleInitializationScreen;
import dev.mapleclient.client.ui.MapleButton;
import dev.mapleclient.client.ui.MapleTooltip;
import dev.mapleclient.client.ui.TopNavBar;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.runtime.HookId;
import dev.mapleclient.core.runtime.HookRegistry;
import dev.mapleclient.core.runtime.RuntimeEnvironment;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.Brand;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Single runtime hook dispatcher invoked by Fabric Mixins (and later by the Vanilla ASM agent).
 *
 * <p>Every non-fatal callback is wrapped with {@link HookRegistry} so unexpected exceptions trip that hook's
 * circuit breaker once, log once, and keep Minecraft running normally.
 */
public final class MapleHooks {
    private static final Logger LOG = LoggerFactory.getLogger("Maple Client");

    private MapleHooks() { }

    public static void onClientTick(Minecraft client) {
        if (!HookRegistry.isAvailable(HookId.TICK) || !MapleClientBootstrap.isStarted()) return;
        try {
            HookRegistry.recordRan(HookId.TICK);
            MapleKeyRegistry.tickAll(client);
        } catch (Throwable t) {
            if (HookRegistry.recordFailure(HookId.TICK, t)) {
                LOG.warn("Maple tick hook tripped and was disabled for safety", t);
            }
        }
    }

    private static final AtomicBoolean STOPPED = new AtomicBoolean(false);

    public static void onClientStopping(Minecraft client) {
        if (!HookRegistry.isAvailable(HookId.SHUTDOWN) || !MapleClientBootstrap.isStarted()) return;
        if (!STOPPED.compareAndSet(false, true)) return;
        try {
            HookRegistry.recordRan(HookId.SHUTDOWN);
            MapleClientBootstrap.runShutdownListeners();
        } catch (Throwable t) {
            if (HookRegistry.recordFailure(HookId.SHUTDOWN, t)) {
                LOG.warn("Maple shutdown hook encountered an error", t);
            }
        }
    }

    public static void onHudRender(GuiGraphics graphics) {
        if (!HookRegistry.isAvailable(HookId.HUD_RENDER) || !MapleClientBootstrap.isStarted()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || (mc.options != null && mc.options.hideGui)) return;
        try {
            HookRegistry.recordRan(HookId.HUD_RENDER);
            MapleHudSettings.render(graphics);
        } catch (Throwable t) {
            if (HookRegistry.recordFailure(HookId.HUD_RENDER, t)) {
                LOG.warn("Maple HUD overlay hook tripped and was disabled for safety", t);
            }
        }
    }

    /**
     * Redirects vanilla {@link TitleScreen} instances to Maple's initialization, onboarding, or main title screen
     * while leaving third-party title screens untouched. A player who switched Maple's title screen off gets Minecraft's.
     */
    public static Screen replaceTitleScreenIfNeeded(Screen incoming) {
        if (incoming == null || !MapleClientBootstrap.isStarted()) return incoming;
        if (!HookRegistry.isAvailable(HookId.SCREEN_INIT)) return incoming;
        boolean maple = incoming instanceof MapleTitleScreen;
        if (!maple && incoming.getClass() != TitleScreen.class) return incoming;
        try {
            HookRegistry.recordRan(HookId.SCREEN_INIT);
            Minecraft mc = Minecraft.getInstance();
            MapleConfig config = MapleConfig.get(mc.gameDirectory.toPath());
            if (maple) return Appearance.titleScreen(config) ? incoming : new TitleScreen();
            AssetManager assets = MapleClientBootstrap.assets();
            if (assets != null && assets.snapshot().finished()) {
                MapleAssetTextures.load(assets);
            }
            if (assets != null && !assets.snapshot().finished()) {
                return new MapleInitializationScreen(incoming, assets);
            }
            if (!config.getBoolean("onboarding.complete", false)) {
                return new MapleWelcomeScreen(incoming);
            }
            return Appearance.titleScreen(config) ? new MapleTitleScreen() : incoming;
        } catch (Throwable t) {
            if (HookRegistry.recordFailure(HookId.SCREEN_INIT, t)) {
                LOG.warn("Maple title screen redirect failed; falling back to vanilla TitleScreen", t);
            }
            return incoming;
        }
    }

    /** Attaches Maple's menu button and top navigation bar onto Minecraft's {@link PauseScreen}, and a button onto its title screen. */
    public static void onScreenInit(Screen screen, Consumer<AbstractWidget> addWidget) {
        if (screen == null || addWidget == null || !MapleClientBootstrap.isStarted()) return;
        if (!HookRegistry.isAvailable(HookId.SCREEN_INIT)) return;
        try {
            AssetManager assets = MapleClientBootstrap.assets();
            if (assets != null && assets.snapshot().finished()) {
                MapleAssetTextures.load(assets);
            }
            if (screen.getClass() == TitleScreen.class) {
                // The corner that Minecraft leaves empty at every window size.
                addWidget.accept(MapleButton.of(screen.width - 106, 6, 100, 20, Component.literal(Brand.NAME),
                    button -> Minecraft.getInstance().setScreen(new MapleDashboardScreen(screen))));
                return;
            }
            if (!(screen instanceof PauseScreen)) {
                return;
            }
            HookRegistry.recordRan(HookId.SCREEN_INIT);
            Minecraft mc = Minecraft.getInstance();
            int buttonWidth = Math.min(150, Math.max(112, screen.width / 5));
            int x = Math.max(8, screen.width - buttonWidth - 8);
            int y = Math.max(8, screen.height - 30);
            Component label = Component.literal("Maple  ·  Right Shift");
            addWidget.accept(MapleButton.of(x, y, buttonWidth, 22, label,
                button -> mc.setScreen(MapleMenus.mods(screen))));
            TopNavBar.attach(screen, TopNavBar.Tab.MENU, null, addWidget);
        } catch (Throwable t) {
            if (HookRegistry.recordFailure(HookId.SCREEN_INIT, t)) {
                LOG.warn("Maple PauseScreen init hook tripped and was disabled for safety", t);
            }
        }
    }

    public static void onScreenBeforeRender(Screen screen) {
        if (!(screen instanceof PauseScreen) || !MapleClientBootstrap.isStarted()) return;
        if (!HookRegistry.isAvailable(HookId.SCREEN_RENDER)) return;
        try {
            MapleTooltip.beginFrame(screen);
        } catch (Throwable t) {
            if (HookRegistry.recordFailure(HookId.SCREEN_RENDER, t)) {
                LOG.warn("Maple screen before-render tooltip hook tripped", t);
            }
        }
    }

    public static void onScreenAfterRender(Screen screen, GuiGraphics graphics) {
        if (!(screen instanceof PauseScreen) || !MapleClientBootstrap.isStarted()) return;
        if (!HookRegistry.isAvailable(HookId.SCREEN_RENDER)) return;
        try {
            HookRegistry.recordRan(HookId.SCREEN_RENDER);
            Minecraft mc = Minecraft.getInstance();
            MapleTooltip.renderTracked(
                graphics,
                mc.font,
                screen.width,
                screen.height,
                MapleTheme.current(MapleConfig.get(mc.gameDirectory.toPath()))
            );
        } catch (Throwable t) {
            if (HookRegistry.recordFailure(HookId.SCREEN_RENDER, t)) {
                LOG.warn("Maple screen tooltip overlay hook tripped", t);
            }
        }
    }

    public static KeyMapping[] appendKeyMappings(KeyMapping[] existing) {
        try {
            KeyMapping[] merged = MapleKeyRegistry.appendTo(existing);
            HookRegistry.recordRan(HookId.KEY_REGISTRY);
            return merged;
        } catch (Throwable t) {
            if (HookRegistry.recordFailure(HookId.KEY_REGISTRY, t)) {
                LOG.warn("Maple key mapping registration hook failed; leaving vanilla key mappings intact", t);
            }
            return existing;
        }
    }

    public static String clientBrand() {
        if (!HookRegistry.isAvailable(HookId.CLIENT_BRAND)) return "vanilla";
        try {
            HookRegistry.recordRan(HookId.CLIENT_BRAND);
            return RuntimeEnvironment.clientBrand();
        } catch (Throwable t) {
            if (HookRegistry.recordFailure(HookId.CLIENT_BRAND, t)) {
                LOG.warn("Maple client brand hook failed; falling back to vanilla", t);
            }
            return "vanilla";
        }
    }
}
