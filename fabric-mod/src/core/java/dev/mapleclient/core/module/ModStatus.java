package dev.mapleclient.core.module;

/**
 * AVAILABLE modules work in game. PLANNED modules are listed in the menu so the roadmap is visible, but have no switch and no settings.
 * ON_HOLD modules have their in-game base built (options and HUD drawing) but wait for something outside this mod, for example the Maple
 * platform; they are listed, cannot be switched on yet, and show nothing in game.
 */
public enum ModStatus {
    AVAILABLE(""), PLANNED("Planned"), ON_HOLD("On hold");

    /** The word shown next to a module that is not available; empty for AVAILABLE. */
    public final String label;
    ModStatus(String label) { this.label = label; }
}
