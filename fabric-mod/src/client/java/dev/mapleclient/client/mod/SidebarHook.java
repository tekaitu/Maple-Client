package dev.mapleclient.client.mod;

import dev.mapleclient.core.hud.HudElementRegistry;
import dev.mapleclient.core.module.ScoreboardInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Hands the sidebar from the game to the Scoreboard widget. The widget shows only what the game was stopped from drawing, so the
 * sidebar appears exactly once even if the hook cannot attach.
 */
public final class SidebarHook {
    private static final int ROWS = 15;
    private static final long KEEP_NANOS = 50_000_000L;
    private static final Comparator<PlayerScoreEntry> ORDER = Comparator.comparing(PlayerScoreEntry::value).reversed()
        .thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER);

    private static Objective taken, built;
    private static ScoreboardInfo info;
    private static long builtAt;

    private SidebarHook() { }

    public static void beginFrame() { taken = null; }

    /** The game is about to draw this sidebar. Returns true when the widget draws it instead; behind F3 the game keeps it. */
    public static boolean take(Objective objective) {
        if (Minecraft.getInstance().getDebugOverlay().showDebugScreen()) return false;
        var config = ClientModContext.INSTANCE.config();
        if (!HudElementRegistry.find("scoreboard").filter(widget -> widget.visible(config)).isPresent()) return false;
        taken = objective;
        return true;
    }

    /** The sidebar of this frame; its text is put together once per game tick, not per frame. */
    static ScoreboardInfo current() {
        if (taken == null) { built = null; info = null; return null; }
        long now = System.nanoTime();
        if (taken != built || now - builtAt >= KEEP_NANOS) {
            info = build(taken);
            built = taken;
            builtAt = now;
        }
        return info;
    }

    private static ScoreboardInfo build(Objective objective) {
        var scoreboard = objective.getScoreboard();
        var format = objective.numberFormatOrDefault(StyledFormat.SIDEBAR_DEFAULT);
        List<ScoreboardInfo.Row> rows = new ArrayList<>();
        scoreboard.listPlayerScores(objective).stream().filter(entry -> !entry.isHidden()).sorted(ORDER).limit(ROWS)
            .forEach(entry -> rows.add(new ScoreboardInfo.Row(
                line(PvpHooks.hideName(PlayerTeam.formatNameForTeam(scoreboard.getPlayersTeam(entry.owner()), entry.ownerName()))), line(entry.formatValue(format)))));
        return new ScoreboardInfo(line(objective.getDisplayName()), rows);
    }

    private static ScoreboardInfo.Line line(Component text) { return new ScoreboardInfo.Line(text, Minecraft.getInstance().font.width(text)); }
}
