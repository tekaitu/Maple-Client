package dev.mapleclient.client.runtime;

import dev.mapleclient.client.asset.AssetManager;
import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.bridge.MapleBridgeClient;
import dev.mapleclient.client.cosmetics.MapleCosmeticManager;
import dev.mapleclient.client.cosmetics.OptifineCapes;
import dev.mapleclient.client.mod.ClientModContext;
import dev.mapleclient.client.mod.CombatHooks;
import dev.mapleclient.client.mod.ModKeys;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.hud.CoreWidgets;
import dev.mapleclient.core.hud.CosmeticsMod;
import dev.mapleclient.core.hud.FriendsListMod;
import dev.mapleclient.core.hud.HudElementRegistry;
import dev.mapleclient.core.log.CoreLog;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.module.PlannedCatalog;
import dev.mapleclient.core.runtime.HookId;
import dev.mapleclient.core.runtime.HookRegistry;
import dev.mapleclient.core.runtime.RuntimeEnvironment;
import dev.mapleclient.core.theme.Appearance;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Shared loader-independent client bootstrap for Maple Core.
 *
 * <p>Invoked identically by the thin Fabric compatibility shim ({@code MapleFabricClient}) and, in Phase 3,
 * by the standalone Vanilla Java Agent. Contains zero Fabric or Forge imports.
 */
public final class MapleClientBootstrap {
    private static final Logger LOG = LoggerFactory.getLogger("Maple Client");
    private static final AtomicBoolean STARTED = new AtomicBoolean(false);
    private static final List<Runnable> SHUTDOWN_LISTENERS = new ArrayList<>();
    private static volatile AssetManager assets;

    private MapleClientBootstrap() { }

    public static void start(RuntimeEnvironment.Provider env, Runnable registerMapleKeyBindings) {
        if (!STARTED.compareAndSet(false, true)) {
            return;
        }
        RuntimeEnvironment.bind(env);
        CoreLog.setSink((message, error) -> LOG.warn(message, error));

        MapleAssetTextures.registerLifecycle();
        onShutdown(() -> {
            MapleCosmeticManager.shutdown();
            OptifineCapes.reset();
            MapleAssetTextures.clear();
            AssetManager.shutdown();
        });

        MapleBridgeClient.startFromEnv();
        onShutdown(MapleBridgeClient::shutdownOnExit);

        Path gameDir = Minecraft.getInstance().gameDirectory.toPath();
        MapleCosmeticManager.initialize(gameDir);

        ModRegistry.bind(ClientModContext.INSTANCE);
        CoreWidgets.register();
        for (var pvp : PvpHooks.modules()) {
            if (pvp == PvpHooks.BORDERLESS && !dev.mapleclient.core.visual.BorderlessMod.supported()) continue;
            ModRegistry.register(pvp);
        }
        FriendsListMod friends = new FriendsListMod();
        ModRegistry.register(friends);
        HudElementRegistry.register(friends);
        // On hold: waiting for full in-world 3D cosmetics overlay HUD bindings.
        ModRegistry.register(new CosmeticsMod());
        PlannedCatalog.registerAll();

        ModKeys.registerAll();
        PvpHooks.register();
        CombatHooks.register();

        MapleConfig mapleConfig = MapleConfig.get(gameDir);
        Appearance.syncFromLauncher(
            mapleConfig,
            System.getenv("MAPLE_THEME"),
            System.getenv("MAPLE_ACCENT")
        );
        ModRegistry.initialize(mapleConfig);
        MapleBridgeClient.setRecognizable(() -> PvpHooks.NAMETAG.recognizable(mapleConfig));

        AssetManager manager = AssetManager.get(gameDir);
        manager.initialize();
        assets = manager;

        if (registerMapleKeyBindings != null) {
            registerMapleKeyBindings.run();
        }
        MapleKeyRegistry.attachIfNeeded(Minecraft.getInstance());


        // Report active server address to the launcher loopback bridge once per second (20 ticks).
        final int[] presenceTicks = { 0 };
        MapleKeyRegistry.onClientTick(client -> {
            if (++presenceTicks[0] < 20) return;
            presenceTicks[0] = 0;
            String activeIp = null;
            if (client.getConnection() != null && !client.hasSingleplayerServer()) {
                var serverData = client.getCurrentServer();
                if (serverData != null && serverData.ip != null && !serverData.ip.isBlank()) {
                    activeIp = serverData.ip;
                }
            }
            MapleBridgeClient.reportServer(activeIp);
        });

        LOG.info("Maple Core {} initialized on {} (Minecraft {}).",
            RuntimeEnvironment.coreVersion(),
            RuntimeEnvironment.loaderName(),
            RuntimeEnvironment.minecraftVersion());
    }

    public static void onShutdown(Runnable listener) {
        if (listener != null && !SHUTDOWN_LISTENERS.contains(listener)) {
            SHUTDOWN_LISTENERS.add(listener);
        }
    }

    static void runShutdownListeners() {
        for (int i = SHUTDOWN_LISTENERS.size() - 1; i >= 0; i--) {
            try {
                SHUTDOWN_LISTENERS.get(i).run();
            } catch (Throwable t) {
                if (HookRegistry.recordFailure(HookId.SHUTDOWN, t)) {
                    LOG.warn("Maple shutdown listener failed", t);
                }
            }
        }
    }

    public static AssetManager assets() {
        return assets;
    }

    public static boolean isStarted() {
        return STARTED.get();
    }
}
