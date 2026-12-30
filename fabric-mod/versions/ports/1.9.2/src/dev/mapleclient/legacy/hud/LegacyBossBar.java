package dev.mapleclient.legacy.hud;

import dev.mapleclient.core.compose.GameArea;
import dev.mapleclient.core.hud.HudElement;
import dev.mapleclient.core.hud.HudElementRegistry;
import dev.mapleclient.core.module.BossBarInfo;
import dev.mapleclient.core.module.ScoreboardInfo;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.entity.boss.BossBar;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/** Hands the boss bars from the game to the Boss Bar widget, which shows only what the game was stopped from drawing. */
public final class LegacyBossBar {
    private static List<BossBarInfo> bars = Collections.emptyList();

    private LegacyBossBar() { }

    public static void beginFrame() { bars = Collections.emptyList(); }

    /** The game is about to draw these bars. Returns true when the widget draws them instead; behind F3 the game keeps them. */
    public static boolean take(Collection<? extends BossBar> all) {
        if (all.isEmpty() || MinecraftClient.getInstance().options.debugEnabled) return false;
        HudElement widget = HudElementRegistry.find("boss_bar").orElse(null);
        if (widget == null || !widget.visible(LegacyModContext.INSTANCE.config())) return false;
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        List<BossBarInfo> taken = new ArrayList<BossBarInfo>(all.size());
        for (BossBar bar : all) {
            String name = bar.method_5414().asFormattedString();
            taken.add(new BossBarInfo(new ScoreboardInfo.Line(name, font.getStringWidth(name)), bar.getPercent(), color(bar.method_5420()), notches(bar.method_5415())));
        }
        bars = taken;
        return true;
    }

    /** The game draws them itself: each name 9 above its bar, the bars 19 apart, down to a third of the screen. */
    public static void drawn(Collection<? extends BossBar> all, int height) {
        if (all.isEmpty()) return;
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        int wide = 182, bottom = 0;
        for (BossBar bar : all) {
            int top = bottom == 0 ? 12 : bottom + 14;
            wide = Math.max(wide, font.getStringWidth(bar.method_5414().asFormattedString()));
            bottom = top + 5;
            if (top + 19 >= height / 3) break;
        }
        LegacyGameHud.centred(GameArea.BOSS_BARS, wide, 2, bottom);
    }

    static List<BossBarInfo> current() { return bars; }

    private static int color(BossBar.Color color) {
        switch (color) {
            case BLUE: return 0xFF00B7EC;
            case RED: return 0xFFEC3500;
            case GREEN: return 0xFF1DEC00;
            case YELLOW: return 0xFFE9EC00;
            case PURPLE: return 0xFF7B00EC;
            case WHITE: return 0xFFECECEC;
            default: return 0xFFEC00B8;
        }
    }

    private static int notches(BossBar.Style style) {
        switch (style) {
            case NOTCHED_6: return 6;
            case NOTCHED_10: return 10;
            case NOTCHED_12: return 12;
            case NOTCHED_20: return 20;
            default: return 0;
        }
    }
}
