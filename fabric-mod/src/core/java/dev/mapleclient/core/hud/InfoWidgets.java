package dev.mapleclient.core.hud;

import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.Setting;

import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Maple's one-line information widgets. Each works on every Minecraft version whose adapter supplies the value in {@link ModContext}. */
public final class InfoWidgets {
    private InfoWidgets() { }

    /** New instances, in the order they are listed. */
    public static List<HudMod> create() {
        return Arrays.<HudMod>asList(new Clock(), new Playtime(), new Combo(), new Reach(), new Speed(), new Day(), new Server(), new Memory(), new Pack(), new Saturation());
    }

    static String twoDigits(long n) { return n < 10 ? "0" + n : Long.toString(n); }

    /** {@code 1:05} below an hour, {@code 2:01:05} above. */
    static String duration(long seconds) {
        long h = seconds / 3600, m = seconds / 60 % 60, s = seconds % 60;
        return h > 0 ? h + ":" + twoDigits(m) + ":" + twoDigits(s) : m + ":" + twoDigits(s);
    }

    /** One value that is recomputed only after some time has passed, for numbers that would otherwise flicker or cost a string per frame. */
    private abstract static class Slow {
        private final long every;
        private long at;
        private String value;
        Slow(long everyMs) { every = everyMs; }
        abstract String compute(ModContext m);
        String get(ModContext m, long now) {
            if (value == null || now - at >= every || now < at) { value = compute(m); at = now; }
            return value;
        }
    }

    static final class Clock extends TextHudMod {
        Clock() {
            super("clock", "Clock", "Shows the time on your computer.", Icons.CLOCK, "Time", "", "12:34", FormatTemplate.PLAIN, 48,
                Setting.choice("hours", "Hours", "24-hour time (18:30) or 12-hour time (6:30 PM).", "24-hour", "24-hour", "12-hour").group("Text"),
                Setting.toggle("seconds", "Seconds", "Show seconds too.", false).group("Text"));
        }
        static String format(int h, int m, int s, boolean twelve, boolean seconds) {
            String tail = ":" + twoDigits(m) + (seconds ? ":" + twoDigits(s) : "");
            return twelve ? (h % 12 == 0 ? 12 : h % 12) + tail + (h < 12 ? " AM" : " PM") : twoDigits(h) + tail;
        }
        private String text;
        private int key = -1;
        @Override protected String value(ModContext m, long now) {
            LocalTime t = LocalTime.now();
            boolean twelve = "12-hour".equals(opt(m.config(), "hours")), seconds = on(m.config(), "seconds");
            int k = (t.toSecondOfDay() / (seconds ? 1 : 60)) * 4 + (twelve ? 2 : 0) + (seconds ? 1 : 0);
            if (k != key || text == null) { text = format(t.getHour(), t.getMinute(), t.getSecond(), twelve, seconds); key = k; }
            return text;
        }
        @Override protected String sample(ModContext m) { return format(12, 34, 56, "12-hour".equals(opt(m.config(), "hours")), on(m.config(), "seconds")); }
    }

    static final class Playtime extends TextHudMod {
        /** Close enough to the start of the game: modules are created while it loads. */
        private final long startedAt = System.nanoTime();
        private final Slow text = new Slow(500) {
            @Override String compute(ModContext m) { return duration((System.nanoTime() - startedAt) / 1_000_000_000L); }
        };
        Playtime() { super("playtime", "Playtime", "Shows how long you have been playing since the game started.", Icons.HOURGLASS, "Playtime", "", "42:10", FormatTemplate.MAPLE, 68); }
        @Override protected String value(ModContext m, long now) { return text.get(m, now); }
    }

    private static Setting idle(String hint) { return Setting.toggle("hideidle", "Hide when idle", hint, false).group("Behaviour"); }

    static final class Combo extends TextHudMod {
        Combo() {
            super("combo", "Combo Counter", "Counts the hits you land in a row without being hit.", Icons.BOLT, "Combo", "", "3", FormatTemplate.MAPLE, 88,
                Setting.slider("reset", "Reset after", "Seconds without a hit before the count starts again.", 3, 1, 10, 1, "s").group("Behaviour"),
                idle("Show nothing while the count is 0."));
        }
        @Override protected String value(ModContext m, long now) {
            int n = m.combat().combo(now, num(m.config(), "reset") * 1000L);
            return n == 0 && on(m.config(), "hideidle") ? null : Integer.toString(n);
        }
    }

    static final class Reach extends TextHudMod {
        Reach() {
            super("reach", "Reach Display", "Shows how far away your last hit was. It does not change your reach.", Icons.RULER, "Reach", "blocks", "2.85", FormatTemplate.SUFFIX, 108,
                Setting.slider("keep", "Show for", "Seconds the distance stays after a hit.", 3, 1, 10, 1, "s").group("Behaviour"),
                idle("Show nothing when you have not hit anything recently."));
        }
        private double last = Double.NaN;
        private String text;
        @Override protected String value(ModContext m, long now) {
            double r = m.combat().reach(now, num(m.config(), "keep") * 1000L);
            if (r < 0) return on(m.config(), "hideidle") ? null : "0.00";
            if (r != last) { last = r; text = String.format(Locale.ROOT, "%.2f", r); }
            return text;
        }
    }

    static final class Speed extends TextHudMod {
        private final Slow text = new Slow(100) {
            @Override String compute(ModContext m) {
                return String.format(Locale.ROOT, "%.1f", m.playerSpeed());
            }
        };
        Speed() { super("speed", "Speed", "Shows how fast you are moving, in blocks per second.", Icons.BOOT, "Speed", "b/s", "5.6", FormatTemplate.SUFFIX, 128); }
        @Override protected String value(ModContext m, long now) { return text.get(m, now); }
    }

    static final class Day extends TextHudMod {
        Day() { super("day", "Day Counter", "Shows which in-game day it is.", Icons.CALENDAR, "Day", "", "12", FormatTemplate.MAPLE, 148); }
        @Override protected String value(ModContext m, long now) { long t = m.worldTime(); return t < 0 ? null : Long.toString(t / 24000L); }
    }

    static final class Server extends TextHudMod {
        Server() { super("server", "Server Address", "Shows the server you are playing on.", Icons.SERVER, "Server", "", "play.example.net", FormatTemplate.PLAIN, 168); }
        @Override protected String value(ModContext m, long now) { String a = m.serverAddress(); return a.isEmpty() ? "Singleplayer" : a; }
    }

    static final class Memory extends TextHudMod {
        Memory() {
            super("memory", "Memory Usage", "Shows how much of its memory the game is using.", Icons.CHIP, "Memory", "", "42%", FormatTemplate.MAPLE, 188,
                Setting.choice("show", "Show", "A percentage, or used and available memory.", "Percentage", "Percentage", "Megabytes").group("Text"));
        }
        private final Slow text = new Slow(500) {
            @Override String compute(ModContext m) {
                Runtime r = Runtime.getRuntime();
                return format(r.totalMemory() - r.freeMemory(), r.maxMemory(), "Megabytes".equals(opt(m.config(), "show")));
            }
        };
        static String format(long used, long max, boolean megabytes) {
            return megabytes ? (used >> 20) + " / " + (max >> 20) + " MB" : Math.round(used * 100.0 / Math.max(1, max)) + "%";
        }
        @Override protected String value(ModContext m, long now) { return text.get(m, now); }
        @Override protected String sample(ModContext m) { return format(860L << 20, 2048L << 20, "Megabytes".equals(opt(m.config(), "show"))); }
    }

    static final class Saturation extends TextHudMod {
        Saturation() {
            super("saturation", "Saturation", "Shows the hidden food reserve that is used up before your hunger bar.", Icons.FOOD, "Saturation", "", "12.8", FormatTemplate.MAPLE, 228,
                Setting.toggle("hunger", "Hunger too", "Show the hunger bar as a number in front, such as 18 / 5.2.", false).group("Text"));
        }
        static String format(int hunger, float saturation, boolean both) {
            String s = String.format(Locale.ROOT, "%.1f", saturation);
            return both ? hunger + " / " + s : s;
        }
        private final Slow text = new Slow(100) {
            @Override String compute(ModContext m) { return format(m.hunger(), m.saturation(), on(m.config(), "hunger")); }
        };
        @Override protected String value(ModContext m, long now) { return text.get(m, now); }
        @Override protected String sample(ModContext m) { return format(18, 12.8f, on(m.config(), "hunger")); }
    }

    static final class Pack extends TextHudMod {
        Pack() { super("pack", "Pack Display", "Shows the name of your resource pack.", Icons.PACK, "Pack", "", "My Pack", FormatTemplate.PLAIN, 208); }
        private final Slow text = new Slow(1000) {
            @Override String compute(ModContext m) { List<String> packs = m.resourcePacks(); return packs.isEmpty() ? "Default" : clean(packs.get(0)); }
        };
        /** Drops the file ending and formatting codes, and keeps a long name to one readable line. */
        static String clean(String name) {
            String s = name.replaceAll("\u00a7.", "").replaceAll("(?i)\\.zip$", "").trim();
            return s.length() > 28 ? s.substring(0, 27).trim() + "…" : s;
        }
        @Override protected String value(ModContext m, long now) { return text.get(m, now); }
    }
}
