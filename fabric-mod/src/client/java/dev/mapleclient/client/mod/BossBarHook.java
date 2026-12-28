package dev.mapleclient.client.mod;

import dev.mapleclient.core.hud.HudElementRegistry;
import dev.mapleclient.core.module.BossBarInfo;
import dev.mapleclient.core.module.ScoreboardInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.world.BossEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Hands the boss bars from the game to the Boss Bar widget, which shows only what the game was stopped from drawing. */
public final class BossBarHook {
    private static List<BossBarInfo> bars = List.of();

    private BossBarHook() { }

    public static void beginFrame() { bars = List.of(); }

    /** The game is about to draw these bars. Returns true when the widget draws them instead; behind F3 the game keeps them. */
    public static boolean take(Collection<? extends BossEvent> events) {
        Minecraft mc = Minecraft.getInstance();
        if (events.isEmpty() || mc.getDebugOverlay().showDebugScreen()) return false;
        var config = ClientModContext.INSTANCE.config();
        if (HudElementRegistry.find("boss_bar").filter(widget -> widget.visible(config)).isEmpty()) return false;
        List<BossBarInfo> taken = new ArrayList<>(events.size());
        for (BossEvent event : events) taken.add(new BossBarInfo(new ScoreboardInfo.Line(event.getName(), mc.font.width(event.getName())),
            event.getProgress(), color(event.getColor()), notches(event.getOverlay())));
        bars = taken;
        return true;
    }

    static List<BossBarInfo> current() { return bars; }

    private static int color(BossEvent.BossBarColor color) {
        return switch (color) {
            case PINK -> 0xFFEC00B8;
            case BLUE -> 0xFF00B7EC;
            case RED -> 0xFFEC3500;
            case GREEN -> 0xFF1DEC00;
            case YELLOW -> 0xFFE9EC00;
            case PURPLE -> 0xFF7B00EC;
            case WHITE -> 0xFFECECEC;
        };
    }

    private static int notches(BossEvent.BossBarOverlay overlay) {
        return switch (overlay) {
            case PROGRESS -> 0;
            case NOTCHED_6 -> 6;
            case NOTCHED_10 -> 10;
            case NOTCHED_12 -> 12;
            case NOTCHED_20 -> 20;
        };
    }
}
