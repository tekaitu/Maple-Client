package dev.mapleclient.legacy.hud;

import dev.mapleclient.core.hud.HudElement;
import dev.mapleclient.core.hud.HudElementRegistry;
import dev.mapleclient.core.module.BossBarInfo;
import dev.mapleclient.core.module.ScoreboardInfo;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.boss.BossBar;

import java.util.Collections;
import java.util.List;

/** Hands the boss bar from the game to the Boss Bar widget, which shows only what the game was stopped from drawing. */
public final class LegacyBossBar {
    /** This version knows one bar, always in this colour of its texture. */
    private static final int COLOR = 0xFFEC00B8;
    private static List<BossBarInfo> bars = Collections.emptyList(), last;
    private static ScoreboardInfo.Line name;
    private static float percent;

    private LegacyBossBar() { }

    public static void beginFrame() { bars = Collections.emptyList(); }

    /** The game is about to draw its boss bar, if it has one. Returns true when the widget draws it instead; behind F3 the game keeps it. */
    public static boolean take() {
        if (BossBar.name == null || BossBar.framesToLive <= 0 || MinecraftClient.getInstance().options.debugEnabled) return false;
        HudElement widget = HudElementRegistry.find("boss_bar").orElse(null);
        if (widget == null || !widget.visible(LegacyModContext.INSTANCE.config())) return false;
        BossBar.framesToLive--; // The game counts down here; without it a bar would never leave.
        boolean renamed = name == null || !name.text().equals(BossBar.name);
        if (renamed) name = new ScoreboardInfo.Line(BossBar.name, MinecraftClient.getInstance().textRenderer.getStringWidth(BossBar.name));
        if (renamed || last == null || percent != BossBar.percent) {
            percent = BossBar.percent;
            last = Collections.singletonList(new BossBarInfo(name, percent, COLOR, 0));
        }
        bars = last;
        return true;
    }

    static List<BossBarInfo> current() { return bars; }
}
