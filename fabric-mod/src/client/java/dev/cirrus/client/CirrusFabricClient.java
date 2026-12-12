package dev.cirrus.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import dev.cirrus.client.ui.CirrusButton;
import net.minecraft.resources.Identifier;
import dev.cirrus.core.module.ModRegistry;
import dev.cirrus.core.config.CirrusConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import dev.cirrus.core.theme.CirrusTheme;
import dev.cirrus.client.ui.CirrusUi;
import dev.cirrus.client.asset.AssetManager;
import dev.cirrus.client.asset.CirrusInitializationScreen;

public final class CirrusFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        final org.slf4j.Logger coreLog = org.slf4j.LoggerFactory.getLogger("Maple Client");
        dev.cirrus.core.log.CoreLog.setSink((message, error) -> coreLog.warn(message, error));
        dev.cirrus.client.bridge.MapleBridgeClient.startFromEnv();
        dev.cirrus.client.cosmetics.MapleCosmeticManager.initialize(Minecraft.getInstance().gameDirectory.toPath());
        ModRegistry.bind(dev.cirrus.client.mod.ClientModContext.INSTANCE);
        ModRegistry.register(new dev.cirrus.core.hud.FpsMod());
        ModRegistry.register(new dev.cirrus.core.hud.PingMod());
        ModRegistry.register(new dev.cirrus.client.mod.ArmorStatusMod());
        ModRegistry.register(new dev.cirrus.core.hud.KeystrokesMod());
        ModRegistry.register(new dev.cirrus.core.hud.CpsMod());
        ModRegistry.register(new dev.cirrus.core.hud.CoordinatesMod());
        ModRegistry.register(new dev.cirrus.core.hud.PotionEffectsMod());
        for (var pvp : dev.cirrus.client.mod.PvpHooks.modules()) ModRegistry.register(pvp);
        // On hold: their HUD bases are built but wait for the Maple platform, so they are listed, cannot be switched on and are not on the HUD.
        ModRegistry.register(new dev.cirrus.core.hud.FriendsListMod());
        ModRegistry.register(new dev.cirrus.core.hud.CosmeticsMod());
        dev.cirrus.core.module.PlannedCatalog.registerAll();
        dev.cirrus.client.mod.ModKeys.registerAll();
        dev.cirrus.client.mod.PvpHooks.register();
        ModRegistry.initialize(CirrusConfig.get(Minecraft.getInstance().gameDirectory.toPath()));
        AssetManager assets = AssetManager.get(Minecraft.getInstance().gameDirectory.toPath());
        assets.initialize();
        CirrusKeyBindings.register();
        for (String id : new String[] {"fps", "ping", "armor_status", "keystrokes", "cps", "coordinates", "potion_effects"})
            dev.cirrus.core.hud.HudElementRegistry.register((dev.cirrus.core.hud.HudElement) ModRegistry.find(id).orElseThrow());
        HudElementRegistry.attachElementAfter(
            VanillaHudElements.MISC_OVERLAYS,
            Identifier.fromNamespaceAndPath("cirrus_fabric", "status"),
            (graphics, tickCounter) -> CirrusHudSettings.render(graphics));

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (assets.snapshot().finished()) dev.cirrus.client.asset.CirrusAssetTextures.load(assets);
            if (screen instanceof TitleScreen && !assets.snapshot().finished()) {
                client.setScreen(new CirrusInitializationScreen(screen, assets));
                return;
            }
            if (screen instanceof TitleScreen && !CirrusConfig.get(client.gameDirectory.toPath()).getBoolean("onboarding.complete", false)) {
                client.setScreen(new CirrusWelcomeScreen(screen));
                return;
            }
            if (screen.getClass() == TitleScreen.class) {
                client.setScreen(new CirrusTitleScreen());
                return;
            }
            if (!(screen instanceof PauseScreen)) {
                return;
            }

            int buttonWidth = Math.min(150,Math.max(112,screen.width/5));
            int x = Math.max(8, screen.width - buttonWidth - 8);
            int y = Math.max(8, screen.height - 30);
            Component label = Component.literal("Maple  ·  Right Shift");
            Screens.getButtons(screen).add(CirrusButton.of(x,y,buttonWidth,22,label,button -> client.setScreen(new CirrusMenuScreen(screen))));
            dev.cirrus.client.ui.TopNavBar.attach(screen, dev.cirrus.client.ui.TopNavBar.Tab.MENU, null, Screens.getButtons(screen)::add);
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
            dev.cirrus.client.bridge.MapleBridgeClient.reportServer(activeIp);
        });
    }
}

