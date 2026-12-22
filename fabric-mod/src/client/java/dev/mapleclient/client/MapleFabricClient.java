package dev.mapleclient.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import dev.mapleclient.client.ui.MapleButton;
import net.minecraft.resources.Identifier;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.config.MapleConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.asset.AssetManager;
import dev.mapleclient.client.asset.MapleInitializationScreen;

public final class MapleFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        final org.slf4j.Logger coreLog = org.slf4j.LoggerFactory.getLogger("Maple Client");
        dev.mapleclient.core.log.CoreLog.setSink((message, error) -> coreLog.warn(message, error));
        dev.mapleclient.client.bridge.MapleBridgeClient.startFromEnv();
        dev.mapleclient.client.asset.MapleAssetTextures.registerLifecycle();
        dev.mapleclient.client.render.CornerTextures.registerLifecycle();
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING
            .register(client -> {
                dev.mapleclient.client.cosmetics.MapleCosmeticManager.shutdown();
                dev.mapleclient.client.cosmetics.OptifineCapes.reset();
                dev.mapleclient.client.asset.MapleAssetTextures.clear();
                dev.mapleclient.client.asset.AssetManager.shutdown();
                dev.mapleclient.client.bridge.MapleBridgeClient.shutdownOnExit();
            });
        dev.mapleclient.client.cosmetics.MapleCosmeticManager.initialize(Minecraft.getInstance().gameDirectory.toPath());
        ModRegistry.bind(dev.mapleclient.client.mod.ClientModContext.INSTANCE);
        ModRegistry.register(new dev.mapleclient.core.hud.FpsMod());
        ModRegistry.register(new dev.mapleclient.core.hud.PingMod());
        ModRegistry.register(new dev.mapleclient.client.mod.ArmorStatusMod());
        ModRegistry.register(new dev.mapleclient.core.hud.KeystrokesMod());
        ModRegistry.register(new dev.mapleclient.core.hud.CpsMod());
        ModRegistry.register(new dev.mapleclient.core.hud.CoordinatesMod());
        ModRegistry.register(new dev.mapleclient.core.hud.PotionEffectsMod());
        for (var pvp : dev.mapleclient.client.mod.PvpHooks.modules()) ModRegistry.register(pvp);
        // The social feed is bridged by the launcher; Friends has its own compact, opt-in HUD element.
        ModRegistry.register(new dev.mapleclient.core.hud.FriendsListMod());
        ModRegistry.register(new dev.mapleclient.core.hud.CosmeticsMod());
        dev.mapleclient.core.module.PlannedCatalog.registerAll();
        dev.mapleclient.client.mod.ModKeys.registerAll();
        dev.mapleclient.client.mod.PvpHooks.register();
        MapleConfig mapleConfig = MapleConfig.get(Minecraft.getInstance().gameDirectory.toPath());
        dev.mapleclient.core.theme.Appearance.syncFromLauncher(
            mapleConfig,
            System.getenv("MAPLE_THEME"),
            System.getenv("MAPLE_ACCENT"));
        ModRegistry.initialize(mapleConfig);
        AssetManager assets = AssetManager.get(Minecraft.getInstance().gameDirectory.toPath());
        assets.initialize();
        MapleKeyBindings.register();
        for (String id : new String[] {"fps", "ping", "armor_status", "keystrokes", "cps", "coordinates", "potion_effects", "friends"})
            dev.mapleclient.core.hud.HudElementRegistry.register((dev.mapleclient.core.hud.HudElement) ModRegistry.find(id).orElseThrow());
        HudElementRegistry.attachElementAfter(
            VanillaHudElements.MISC_OVERLAYS,
            Identifier.fromNamespaceAndPath("maple_core", "status"),
            (graphics, tickCounter) -> MapleHudSettings.render(graphics));

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (assets.snapshot().finished()) dev.mapleclient.client.asset.MapleAssetTextures.load(assets);
            if (screen instanceof TitleScreen && !assets.snapshot().finished()) {
                client.setScreen(new MapleInitializationScreen(screen, assets));
                return;
            }
            if (screen instanceof TitleScreen && !MapleConfig.get(client.gameDirectory.toPath()).getBoolean("onboarding.complete", false)) {
                client.setScreen(new MapleWelcomeScreen(screen));
                return;
            }
            if (screen.getClass() == TitleScreen.class) {
                client.setScreen(new MapleTitleScreen());
                return;
            }
            if (!(screen instanceof PauseScreen)) {
                return;
            }

            int buttonWidth = Math.min(150,Math.max(112,screen.width/5));
            int x = Math.max(8, screen.width - buttonWidth - 8);
            int y = Math.max(8, screen.height - 30);
            Component label = Component.literal("Maple  ·  Right Shift");
            Screens.getButtons(screen).add(MapleButton.of(x,y,buttonWidth,22,label,button -> client.setScreen(new MapleMenuScreen(screen))));
            dev.mapleclient.client.ui.TopNavBar.attach(screen, dev.mapleclient.client.ui.TopNavBar.Tab.MENU, null, Screens.getButtons(screen)::add);
            ScreenEvents.beforeRender(screen).register((s, graphics, mouseX, mouseY, tickDelta) ->
                dev.mapleclient.client.ui.MapleTooltip.beginFrame(s));
            ScreenEvents.afterRender(screen).register((s, graphics, mouseX, mouseY, tickDelta) ->
                dev.mapleclient.client.ui.MapleTooltip.renderTracked(
                    graphics, client.font, s.width, s.height,
                    MapleTheme.current(MapleConfig.get(client.gameDirectory.toPath()))));
        });

        final int[] presenceTicks = {0};
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (++presenceTicks[0] < 20) return;
            presenceTicks[0] = 0;
            String activeIp = null;
            if (client.getConnection() != null && !client.hasSingleplayerServer()) {
                var serverData = client.getCurrentServer();
                if (serverData != null && serverData.ip != null && !serverData.ip.isBlank()) {
                    activeIp = serverData.ip;
                }
            }
            dev.mapleclient.client.bridge.MapleBridgeClient.reportServer(activeIp);
        });
    }
}

