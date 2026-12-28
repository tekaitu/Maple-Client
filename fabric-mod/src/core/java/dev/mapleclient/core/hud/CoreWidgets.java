package dev.mapleclient.core.hud;

import dev.mapleclient.core.module.ModRegistry;

import java.util.ArrayList;
import java.util.List;

/** The widgets every Minecraft version gets. An adapter calls {@link #register} once. */
public final class CoreWidgets {
    private CoreWidgets() { }

    /** Registers the shared widgets as modules and as HUD elements. */
    public static void register() {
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
        widgets.add(new ScoreboardMod());
        for (HudMod widget : widgets) {
            ModRegistry.register(widget);
            HudElementRegistry.register(widget);
        }
    }
}
