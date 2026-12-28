package dev.mapleclient.core.player;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Leaving through the pause menu takes a second click, so that a slip of the mouse doesn't end a match. */
public final class LeaveGuardMod implements MapleMod {
    /** What the button says while it waits for the second click. */
    public static final String LABEL = "Click again to leave";
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        Setting.slider("seconds", "Time for the second click", "After this the button is back to normal.", 3, 1, 10, 1, " s"),
        Setting.toggle("singleplayer", "In your own worlds too", "Also ask before \"Save and Quit\". Your own worlds are saved anyway.", false)));

    private long until;

    public String id() { return "leave_guard"; }
    public String name() { return "Leave Guard"; }
    public String description() { return "Asks for a second click before you leave a server, so you don't leave by accident."; }
    public ModCategory category() { return ModCategory.PLAYER; }
    @Override public int icon() { return Icons.LEAVE_GUARD; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** The leave button was clicked. Returns whether the player may leave; if not, the button says {@link #LABEL} while {@link #asking}. */
    public boolean clicked(MapleConfig c, boolean ownWorld, long millis) {
        if (!enabled(c) || ownWorld && !ModSettings.bool(c, id(), SETTINGS, "singleplayer") || asking(millis)) {
            until = 0;
            return true;
        }
        until = millis + ModSettings.number(c, id(), SETTINGS, "seconds") * 1000L;
        return false;
    }

    public boolean asking(long millis) { return millis < until; }

    /** The pause menu opened anew: an earlier click no longer counts. */
    public void reset() { until = 0; }
}
