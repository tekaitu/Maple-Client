package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.hud.HudColors;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.text.TextStyle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Writes above lit TNT how long it takes to explode. Only for TNT the player can see: a label through a wall would give away what
 * the game hides.
 *
 * <p>Newer versions tell the client how long each fuse is. Minecraft 1.8.9 does not, so there the time is counted from when the TNT
 * appeared, with a fuse length the player can set. TNT lit by another explosion has a random short fuse; it shows "soon".
 */
public final class TntCountdownMod implements MapleMod {
    /** The normal game's fuse, in ticks. */
    public static final int NORMAL_FUSE = 80;
    private static final String BY_TIME = "By time left", OWN = "My colour";
    private static final int GREEN = 0xFF55FF55, YELLOW = 0xFFFFD84A, RED = 0xFFFF4B4B;
    /** TNT this close together, in blocks, shares one label. */
    private static final double TOGETHER = 0.7;
    /** How far away TNT is labelled, and how many labels there are at most, the nearest ones. */
    private static final double FARTHEST = 64;
    private static final int MOST = 24;
    /** How far an explosion lights other TNT, and how many ticks its end and the new TNT can be apart. */
    private static final double BLAST = 8;
    private static final int BLAST_TICKS = 2;

    private static final class Group {
        double x, y, z, distance;
        float left;
        int count;
        boolean soon;
    }
    private static final Comparator<Group> NEAREST_FIRST = new Comparator<Group>() {
        @Override public int compare(Group a, Group b) { return Double.compare(a.distance, b.distance); }
    };

    /** Lit TNT as it was in the last tick, only kept where the game does not tell the fuse. */
    private static final class Seen {
        double x, y, z;
        long since, last;
        boolean chained;
    }

    private final boolean fuseKnown;
    private final List<Setting> settings;
    private final List<Group> groups = new ArrayList<Group>(), spare = new ArrayList<Group>(), shown = new ArrayList<Group>();
    private final Map<Integer, Seen> seen = new HashMap<Integer, Seen>();
    private final List<Seen> blasts = new ArrayList<Seen>();
    private final float[] at = new float[2];
    private long now;
    private double eyeX, eyeY, eyeZ;

    /** @param fuseKnown whether this version tells how long a fuse is */
    public TntCountdownMod(boolean fuseKnown) {
        this.fuseKnown = fuseKnown;
        List<Setting> list = new ArrayList<Setting>(Arrays.asList(
            Setting.choice("colors", "Colour", "The colour of the time.", BY_TIME, BY_TIME, OWN),
            HudColors.setting("My colour", "The colour of the time.").requires("colors", OWN),
            Setting.toggle("background", "Background", "Draw a panel behind the time.", true),
            Setting.slider("size", "Size", "Size of the time.", 100, 50, 200, 10, "%")));
        if (!fuseKnown) list.add(Setting.slider("fuse", "Fuse length", "80 ticks are the normal 4 seconds. Some servers use less, and this version cannot tell.",
            NORMAL_FUSE, 10, 160, 2, " ticks"));
        settings = Collections.unmodifiableList(list);
    }

    public String id() { return "tnt_countdown"; }
    public String name() { return "TNT Countdown"; }
    public String description() { return "Shows how long lit TNT that you can see takes to explode."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.CLOCK; }
    @Override public List<Setting> settings() { return settings; }

    /** Once per tick in a world. Only needed where the fuse is not known. */
    public void tick(ModContext m) {
        if (fuseKnown) return;
        if (!enabled(m.config())) { seen.clear(); blasts.clear(); return; }
        now++;
        m.litTnt(new ModContext.TntVisitor() {
            @Override public void tnt(int id, double x, double y, double z, float ticksLeft) {
                Seen tnt = seen.get(id);
                if (tnt == null) { seen.put(id, tnt = new Seen()); tnt.since = now; }
                tnt.x = x; tnt.y = y; tnt.z = z; tnt.last = now;
            }
        });
        for (Iterator<Seen> all = blasts.iterator(); all.hasNext();) if (now - all.next().last > BLAST_TICKS + 1) all.remove();
        for (Iterator<Seen> all = seen.values().iterator(); all.hasNext();) {
            Seen tnt = all.next();
            if (tnt.last == now) continue;
            blasts.add(tnt);
            all.remove();
        }
        if (blasts.isEmpty()) return;
        for (Seen tnt : seen.values()) {
            if (tnt.chained || now - tnt.since > BLAST_TICKS) continue;
            for (Seen blast : blasts) if (distance(tnt.x - blast.x, tnt.y - blast.y, tnt.z - blast.z) <= BLAST) { tnt.chained = true; break; }
        }
    }

    /** Draws the times, the farthest first. Call before the HUD's widgets, so those stay readable. */
    public void draw(Canvas canvas, ModContext m) {
        MapleConfig c = m.config();
        if (!enabled(c)) return;
        eyeX = m.playerX(); eyeY = m.playerY(); eyeZ = m.playerZ();
        spare.addAll(groups);
        groups.clear();
        final int extra = fuseKnown ? 0 : ModSettings.number(c, id(), settings, "fuse") - NORMAL_FUSE;
        m.litTnt(new ModContext.TntVisitor() {
            @Override public void tnt(int id, double x, double y, double z, float ticksLeft) {
                Seen tnt = fuseKnown ? null : seen.get(id);
                // For a moment it is open what lit it.
                if (!fuseKnown && (tnt == null || !tnt.chained && now - tnt.since < BLAST_TICKS)) return;
                add(x, y, z, ticksLeft + extra, tnt != null && tnt.chained);
            }
        });
        if (groups.isEmpty()) return;
        Collections.sort(groups, NEAREST_FIRST);
        shown.clear();
        for (int i = 0; i < groups.size() && shown.size() < MOST; i++) {
            Group g = groups.get(i);
            if (m.project(g.x, g.y + 1.3, g.z, at) && m.canSee(g.x, g.y + 0.5, g.z)) shown.add(g);
        }
        boolean background = ModSettings.bool(c, id(), settings, "background"), own = ModSettings.get(c, id(), settings, "colors").equals(OWN);
        int color = HudColors.argb(ModSettings.get(c, id(), settings, "color"));
        float size = ModSettings.number(c, id(), settings, "size") / 100f;
        for (int i = shown.size() - 1; i >= 0; i--) {
            Group g = shown.get(i);
            m.project(g.x, g.y + 1.3, g.z, at);
            String label = label(g);
            int width = m.text().width(label, TextStyle.HUD);
            // Smaller from farther away, but still readable.
            canvas.pushTransform(at[0], at[1], size * (float) Math.max(0.6, Math.min(1.4, 8 / Math.max(1, g.distance))));
            if (background) canvas.fill(-width / 2 - 2, -10, width - width / 2 + 2, 1, 0x70000000);
            canvas.text(label, TextStyle.HUD, -width / 2, -8, own ? color : color(g), true);
            canvas.popTransform();
        }
    }

    private void add(double x, double y, double z, float left, boolean soon) {
        double distance = distance(x - eyeX, y - eyeY, z - eyeZ);
        if (distance > FARTHEST) return;
        for (int i = 0; i < groups.size(); i++) {
            Group g = groups.get(i);
            if (Math.abs(g.x - x) > TOGETHER || Math.abs(g.y - y) > TOGETHER || Math.abs(g.z - z) > TOGETHER) continue;
            g.count++;
            g.left = Math.min(g.left, left);
            g.soon |= soon;
            return;
        }
        Group g = spare.isEmpty() ? new Group() : spare.remove(spare.size() - 1);
        g.x = x; g.y = y; g.z = z; g.distance = distance; g.left = left; g.count = 1; g.soon = soon;
        groups.add(g);
    }

    private static String label(Group g) {
        int tenths = Math.max(0, (int) Math.ceil(g.left / 2));
        String time = g.soon ? "soon" : tenths / 10 + "." + tenths % 10 + " s";
        return g.count > 1 ? time + " x" + g.count : time;
    }

    private static int color(Group g) {
        float seconds = g.soon ? 0 : Math.max(0, g.left / 20);
        return seconds >= 1.5f ? Colors.mix(YELLOW, GREEN, Math.min(1, (seconds - 1.5f) / 1.5f)) : Colors.mix(RED, YELLOW, seconds / 1.5f);
    }

    private static double distance(double x, double y, double z) { return Math.sqrt(x * x + y * y + z * z); }
}
