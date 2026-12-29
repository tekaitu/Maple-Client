package dev.mapleclient.client.mod;

import dev.mapleclient.client.HudEditorScreen;
import dev.mapleclient.core.compose.GameArea;
import dev.mapleclient.core.compose.GameHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

/**
 * Tells Core where Minecraft draws its own HUD. The scoreboard, boss bars, effects, action bar and player list are reported by the mixins
 * with the rectangles the game draws; the hotbar and the chat, which are made of many small parts, are worked out here from the same numbers.
 */
public final class GameHudHook {
    private GameHudHook() { }

    private static Object level;

    public static void beginFrame(int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level) {
            level = mc.level;
            GameHud.LIVE.clear();
        }
        // The editor hides the game's HUD but still shows where it was.
        if (mc.screen instanceof HudEditorScreen) return;
        GameHud.LIVE.beginFrame(System.currentTimeMillis());
        if (mc.options.hideGui) return;
        if (mc.player != null && mc.gameMode != null && !mc.player.isSpectator()) hotbar(mc, mc.player, width, height);
        if (mc.screen instanceof ChatScreen) {
            double scale = mc.options.chatScale().get();
            int w = ChatComponent.getWidth(mc.options.chatWidth().get()), h = ChatComponent.getHeight(mc.options.chatHeightFocused().get());
            GameHud.LIVE.drawn(GameArea.CHAT, 0, height - 40 - Mth.ceil(h * scale), Mth.ceil(w * scale) + 12, height);
        }
    }

    private static void hotbar(Minecraft mc, Player player, int width, int height) {
        // Without hearts the hotbar still has the experience or locator bar above it.
        int top = height - 30, middle = width / 2, left = middle - 91, right = middle + 91;
        if (mc.gameMode.canHurtPlayer()) {
            float hearts = Math.max((float) player.getAttributeValue(Attributes.MAX_HEALTH), player.getHealth());
            int rows = Mth.ceil((hearts + Mth.ceil(player.getAbsorptionAmount())) / 2f / 10f);
            top = height - 39 - (rows - 1) * Math.max(10 - (rows - 2), 3) - (player.getArmorValue() > 0 ? 10 : 0);
            if (player.isUnderWater() || player.getAirSupply() < player.getMaxAirSupply()) top = Math.min(top, height - 49);
        }
        if (!player.getOffhandItem().isEmpty()) {
            if (player.getMainArm() == HumanoidArm.RIGHT) left -= 29; else right += 29;
        }
        GameHud.LIVE.drawn(GameArea.HOTBAR, left, top, right, height);
    }

    /** A line of text centred on the screen, as the action bar and the names of boss bars are. */
    public static void centred(GameArea area, int screenWidth, int width, int top, int bottom) {
        GameHud.LIVE.drawn(area, (screenWidth - width) / 2 - 1, top, (screenWidth + width) / 2 + 1, bottom);
    }
}
