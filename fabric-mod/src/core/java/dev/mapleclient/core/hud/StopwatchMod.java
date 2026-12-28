package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.Setting;

/** A timer the player runs with two keys. It keeps its time when the player changes worlds, and only listens while it is switched on. */
public final class StopwatchMod extends TextHudMod {
    private long before, startedAt, shownKey = -1;
    private boolean running;
    private String text;

    public StopwatchMod() {
        super("stopwatch", "Stopwatch", "A timer you run with keys: J starts and pauses it, K resets it, unless you change them in the game's Controls.", Icons.STOPWATCH, "Timer", "", "0:00.0", FormatTemplate.MAPLE, 248,
            Setting.toggle("tenths", "Tenths", "Show tenths of a second.", true).group("Text"),
            Setting.toggle("hideidle", "Hide when idle", "Show nothing until you start it.", false).group("Behaviour"));
    }

    /** The start and pause key. */
    public void toggle(MapleConfig config, long nanos) {
        if (!visible(config)) return;
        if (running) before = elapsed(nanos); else startedAt = nanos;
        running = !running;
    }

    /** The reset key: back to zero and stopped. */
    public void reset(MapleConfig config) {
        if (!visible(config)) return;
        running = false;
        before = 0;
    }

    public boolean running() { return running; }
    long elapsed(long nanos) { return running ? before + Math.max(0, nanos - startedAt) : before; }

    static String format(long tenths, boolean showTenths) {
        String s = InfoWidgets.duration(tenths / 10);
        return showTenths ? s + "." + tenths % 10 : s;
    }

    @Override protected String value(ModContext m, long now) { return at(m.config(), System.nanoTime()); }

    String at(MapleConfig c, long nanos) {
        long tenths = elapsed(nanos) / 100_000_000L;
        if (tenths == 0 && !running && on(c, "hideidle")) return null;
        boolean show = on(c, "tenths");
        long key = (show ? tenths : tenths / 10) * 2 + (show ? 1 : 0);
        if (key != shownKey || text == null) { text = format(tenths, show); shownKey = key; }
        return text;
    }

    @Override protected String sample(ModContext m) { return format(0, on(m.config(), "tenths")); }
}
