package dev.mapleclient.legacy.hud;

import dev.mapleclient.core.compose.GameArea;
import dev.mapleclient.core.compose.GameHud;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.util.Window;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.block.material.Material;
import net.minecraft.util.math.MathHelper;

/**
 * Tells Core where Minecraft 1.8.9 draws its own HUD. The scoreboard and the player list are reported by the mixins with the rectangles
 * the game draws; the others are worked out here from the numbers the game uses.
 */
public final class LegacyGameHud {
    private static Object world;
    private static int width, height;

    private LegacyGameHud() { }

    public static void beginFrame() {
        MinecraftClient game = MinecraftClient.getInstance();
        if (game.world != world) {
            world = game.world;
            GameHud.LIVE.clear();
        }
        GameHud.LIVE.beginFrame(System.currentTimeMillis());
        Window window = new Window(game);
        width = window.getWidth();
        height = window.getHeight();
        if (game.options.hudHidden || game.player == null) return;
        if (!game.interactionManager.isSpectator()) hotbar(game, game.player);
        if (game.currentScreen instanceof ChatScreen) {
            float scale = game.options.chatScale;
            int w = ChatHud.getWidth(game.options.chatWidth), h = ChatHud.getHeight(game.options.chatHeightFocused);
            GameHud.LIVE.drawn(GameArea.CHAT, 0, height - 28 - MathHelper.ceil(h * scale), MathHelper.ceil(w * scale) + 6, height);
        }
    }

    private static void hotbar(MinecraftClient game, PlayerEntity player) {
        int top = height - 22;
        if (game.interactionManager.hasStatusBars()) {
            float hearts = (float) player.initializeAttribute(EntityAttributes.GENERIC_MAX_HEALTH).getValue();
            int rows = MathHelper.ceil((hearts + player.getAbsorption()) / 2f / 10f);
            top = height - 39 - (rows - 1) * Math.max(10 - (rows - 2), 3) - (player.getArmorProtectionValue() > 0 ? 10 : 0);
            if (player.isSubmergedIn(Material.WATER)) top = Math.min(top, height - 49);
        }
        GameHud.LIVE.drawn(GameArea.HOTBAR, width / 2 - 91, top, width / 2 + 91, height);
    }

    /** The game is about to draw its boss bar, if it has one: the name at 2, the bar at 12. */
    public static void bossBar() {
        if (BossBar.name == null || BossBar.framesToLive <= 0) return;
        centred(GameArea.BOSS_BARS, Math.max(182, text(BossBar.name)), 2, 17);
    }

    /** The game shows this line above the hotbar. */
    public static void actionBar(String message) { if (message != null) centred(GameArea.ACTION_BAR, text(message), height - 72, height - 63); }

    private static int text(String text) { return MinecraftClient.getInstance().textRenderer.getStringWidth(text); }
    private static void centred(GameArea area, int w, int top, int bottom) { GameHud.LIVE.drawn(area, (width - w) / 2 - 1, top, (width + w) / 2 + 1, bottom); }
}
