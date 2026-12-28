package dev.mapleclient.core.combat;

import java.util.List;

/**
 * What the player's own recent hits looked like: how many landed in a row and how far away the last one was. The version adapter
 * reports attacks and, once per tick, who is hurt. It only reads what the client already knows and never changes an attack.
 */
public final class CombatTracker {
    /** How long after an attack the target may take to show as hurt (a slow connection) for the hit to count. */
    static final long CONFIRM_MS = 1000;

    private Object target;
    private long attackAt;
    private boolean pending, targetWasHurt, selfWasHurt;
    private int combo;
    private long lastHitAt = Long.MIN_VALUE;
    private double pendingReach, reach;

    /** The player attacked {@code entity} from {@code distance} blocks away. */
    public void attacked(Object entity, double distance, long now) {
        if (entity != target) {
            target = entity;
            combo = 0;
            targetWasHurt = false;
        }
        pending = true;
        attackAt = now;
        pendingReach = distance;
    }

    /**
     * One attack went through several entities. The one the player is already fighting counts if it is among them, so stabbing a
     * bystander does not end the combo, and otherwise the nearest one.
     */
    public void attackedThrough(List<?> entities, double[] distances, long now) {
        int best = target == null ? -1 : entities.indexOf(target);
        if (best < 0) for (int i = 0; i < distances.length; i++) if (best < 0 || distances[i] < distances[best]) best = i;
        if (best >= 0) attacked(entities.get(best), distances[best], now);
    }

    /** The entity attacked last, for the adapter to check whether it is hurt; null when there is none. */
    public Object target() { return target; }

    /** Called once per client tick. */
    public void tick(boolean targetHurt, boolean selfHurt, long now) {
        if (selfHurt && !selfWasHurt) combo = 0;
        selfWasHurt = selfHurt;
        if (targetHurt && !targetWasHurt && pending && now - attackAt <= CONFIRM_MS) {
            combo++;
            reach = pendingReach;
            lastHitAt = now;
            pending = false;
        }
        targetWasHurt = targetHurt;
    }

    /** Hits landed in a row on one target without being hit, or 0 once {@code resetAfterMs} passes without another hit. */
    public int combo(long now, long resetAfterMs) { return recent(now, resetAfterMs) ? combo : 0; }

    /** Distance of the last hit that landed, or -1 when it is older than {@code keepMs}. */
    public double reach(long now, long keepMs) { return recent(now, keepMs) ? reach : -1; }

    private boolean recent(long now, long within) { return lastHitAt != Long.MIN_VALUE && now - lastHitAt <= within; }

    /** Forgets everything, for example when the world changes. */
    public void reset() {
        target = null;
        pending = targetWasHurt = selfWasHurt = false;
        combo = 0;
        lastHitAt = Long.MIN_VALUE;
    }

    /** Distance from a point to the nearest point of a box: the reach a hit on that box needed. */
    public static double distanceToBox(double x, double y, double z, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        double dx = Math.max(0, Math.max(minX - x, x - maxX)), dy = Math.max(0, Math.max(minY - y, y - maxY)), dz = Math.max(0, Math.max(minZ - z, z - maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
