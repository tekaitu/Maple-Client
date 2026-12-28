package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Chooses the time of day and the weather the player sees. The server and everyone else keep their own. */
public final class TimeWeatherMod implements MapleMod {
    public static final String UNCHANGED = "Unchanged", CLEAR = "Clear", RAIN = "Rain", THUNDER = "Thunder";
    private static final int DAY = 24000;
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        Setting.toggle("time", "Change time", "Show a fixed time of day.", true).group("Time"),
        Setting.slider("hour", "Time of day", "The hour the sky shows. 12 is noon and 0 is midnight.", 12, 0, 23, 1, "h").requires("time", "true").group("Time"),
        Setting.choice("weather", "Weather", "The weather you see. Unchanged follows the world.", CLEAR, UNCHANGED, CLEAR, RAIN, THUNDER).group("Weather")));

    public String id() { return "time_weather"; }
    public String name() { return "Time & Weather Changer"; }
    public String description() { return "Client-side time of day and weather. The server is not changed."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.WEATHER; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** World time in ticks as it should look. The day itself stays, so the moon keeps its phase. */
    public long time(MapleConfig c, long real) {
        if (!ModSettings.bool(c, id(), SETTINGS, "time")) return real;
        // A Minecraft day starts at 6 in the morning.
        int ticks = Math.floorMod(ModSettings.number(c, id(), SETTINGS, "hour") - 6, 24) * 1000;
        return real - Math.floorMod(real, (long) DAY) + ticks;
    }

    /** Strength of the rain as it should look, 0 to 1. */
    public float rain(MapleConfig c, float real) {
        String weather = ModSettings.get(c, id(), SETTINGS, "weather");
        return UNCHANGED.equals(weather) ? real : CLEAR.equals(weather) ? 0f : 1f;
    }

    /** Strength of the thunderstorm as it should look, 0 to 1. */
    public float thunder(MapleConfig c, float real) {
        String weather = ModSettings.get(c, id(), SETTINGS, "weather");
        return UNCHANGED.equals(weather) ? real : THUNDER.equals(weather) ? 1f : 0f;
    }
}
