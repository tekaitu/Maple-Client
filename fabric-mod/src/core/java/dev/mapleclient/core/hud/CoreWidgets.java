package dev.mapleclient.core.hud;

import dev.mapleclient.core.module.ModRegistry;

import java.util.ArrayList;
import java.util.List;

/** The widgets every Minecraft version gets. An adapter calls {@link #register} once. */
public final class CoreWidgets {
    private static StopwatchMod stopwatch;
    private static CooldownsMod cooldowns;
    private static ItemTrackerMod itemTracker;

    private CoreWidgets() { }

    /** The registered stopwatch, for the adapter's keys. */
    public static StopwatchMod stopwatch() { return stopwatch; }

    /** The registered cooldowns widget, for its options. */
    public static CooldownsMod cooldowns() { return cooldowns; }

    /** The registered item tracker, which the adapter tells what the player carries. */
    public static ItemTrackerMod itemTracker() { return itemTracker; }

    public static void register() { register(true); }

    /**
     * Registers the shared widgets as modules and as HUD elements.
     *
     * @param itemCooldowns whether this game version has item cooldowns
     */
    public static void register(boolean itemCooldowns) {
        List<HudMod> widgets = new ArrayList<HudMod>();
        widgets.add(new FpsMod());
        widgets.add(new PingMod());
        widgets.add(new ArmorStatusMod());
        widgets.add(new KeystrokesMod());
        widgets.add(new CpsMod());
        widgets.add(new CoordinatesMod());
        widgets.add(new PotionEffectsMod());
        widgets.add(new DirectionMod());
        widgets.addAll(InfoWidgets.create());
        widgets.add(new ItemCounterMod());
        widgets.add(itemTracker = new ItemTrackerMod());
        widgets.add(new BlockInfoMod());
        widgets.add(new ScoreboardMod());
        widgets.add(new BossBarMod());
        widgets.add(stopwatch = new StopwatchMod());
        widgets.add(cooldowns = new CooldownsMod(itemCooldowns));
        for (HudMod widget : widgets) {
            ModRegistry.register(widget);
            HudElementRegistry.register(widget);
        }
    }
}
