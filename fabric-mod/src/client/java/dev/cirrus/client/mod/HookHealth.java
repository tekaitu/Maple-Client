package dev.cirrus.client.mod;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Notices when the mod's hooks into the game did not load. The hooks are mixins marked optional, so when the game's internal names do
 * not match what the mod was built against, they are skipped without any message and the modules that depend on them just do nothing.
 * Two hooks run every frame in a world (the field of view for Zoom, the crosshair); if one has still not run a while after the player
 * entered a world, it is written to the log and said once in the chat, so the cause is visible instead of silent.
 */
public final class HookHealth {
    private static final Logger LOG = LoggerFactory.getLogger("Maple Client");
    private static final Logger LOG = LoggerFactory.getLogger("Maple Client");
    private static final int WAIT_TICKS = 400;
    static volatile boolean zoomRan, crosshairRan;
    private static int worldTicks;
    private static boolean reported;

    private HookHealth() { }

    /** Called every client tick. */
    static void tick(Minecraft mc) {
        if (reported || mc.level == null || mc.player == null) return;
        if (++worldTicks < WAIT_TICKS) return;
        reported = true;
        List<String> missing = new ArrayList<>();
        if (!zoomRan) missing.add("field of view (Zoom)");
        if (!crosshairRan) missing.add("crosshair");
        if (missing.isEmpty()) { LOG.info("Hook check: the game hooks for the field of view and the crosshair are running."); return; }
        String list = String.join(", ", missing);
        LOG.warn("Hook check: these game hooks did not load and their modules will not work: " + list + ". The mod was built for a different set of game names than this game uses.");
        mc.gui.getChat().addMessage(Component.literal("[Maple] These game hooks did not load, so some modules will not work: " + list + ". Please send logs/latest.log."));
    }
}
