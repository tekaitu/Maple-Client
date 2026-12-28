package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Dropped items lie on the ground instead of floating and turning. Only their picture changes, not where they are or how they are picked up. */
public final class ItemPhysicsMod implements MapleMod {
    /** Degrees per second in the air, and while settling on the ground. */
    private static final float TUMBLE = 300, SETTLE = 720;
    private static final long FORGET = 1_000_000_000L;
    /** How far the copies in a drawn stack of blocks can be from its middle, in blocks. */
    private static final float SPREAD = 0.15f;
    private static final List<Setting> SETTINGS = Collections.singletonList(
        Setting.toggle("tumble", "Tumble", "Items turn over while they fall and settle when they land.", true));

    /** The game's random numbers from 0 to 1, which differ between versions. */
    public interface Numbers { float next(); }

    private static final class Fall {
        float angle;
        long at;
    }

    private final Map<Integer, Fall> falls = new HashMap<Integer, Fall>();
    private long cleaned;

    public String id() { return "item_physics"; }
    public String name() { return "Item Physics"; }
    public String description() { return "Dropped items lie on the ground instead of floating above it."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.FALL; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /**
     * How far an item is tipped over, in degrees around its horizontal axis. 0 is upright, 90 is lying on its back.
     *
     * @param resting whether it is on the ground or floats on water
     * @param flat    whether it is a flat picture, which rests on its back or face; a block rests on its bottom
     */
    public float angle(MapleConfig c, int entity, boolean resting, boolean flat, long nanos) {
        float base = flat ? 90 : 0;
        if (!ModSettings.bool(c, id(), SETTINGS, "tumble")) return base;
        if (nanos - cleaned > FORGET) {
            cleaned = nanos;
            for (Iterator<Fall> all = falls.values().iterator(); all.hasNext();) if (nanos - all.next().at > FORGET) all.remove();
        }
        Fall fall = falls.get(entity);
        if (fall == null) {
            falls.put(entity, fall = new Fall());
            fall.at = nanos;
        }
        float seconds = Math.max(0, Math.min(0.1f, (nanos - fall.at) / 1e9f));
        fall.at = nanos;
        if (!resting) fall.angle = (fall.angle + TUMBLE * seconds) % 360;
        else if (fall.angle != 0) {
            // On to the next side it can rest on.
            float side = flat ? 180 : 360, end = (float) Math.ceil(fall.angle / side) * side;
            fall.angle = Math.min(end, fall.angle + SETTLE * seconds) % 360;
        }
        return base + fall.angle;
    }

    /** How high the middle of an item has to be so that its lowest edge touches the ground, for half its height and half its depth. */
    public static float lift(float angle, float halfHeight, float halfDepth) {
        double radians = Math.toRadians(angle);
        return (float) (Math.abs(Math.cos(radians)) * halfHeight + Math.abs(Math.sin(radians)) * halfDepth);
    }

    /** A little different for each item, so that items on the same spot do not flicker through each other. */
    public static float layer(int entity) { return 0.002f + (entity & 7) * 0.0015f; }

    /** How far the lowest of {@code count} blocks in a drawn stack is below the first one. The game places the others by these numbers. */
    public static float lowest(Numbers numbers, int count) {
        float lowest = 0;
        for (int i = 1; i < count; i++) {
            numbers.next();
            lowest = Math.max(lowest, -(numbers.next() * 2 - 1) * SPREAD);
            numbers.next();
        }
        return lowest;
    }
}
