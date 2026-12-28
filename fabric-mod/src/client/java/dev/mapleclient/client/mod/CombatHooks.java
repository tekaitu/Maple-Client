package dev.mapleclient.client.mod;

import dev.mapleclient.client.runtime.MapleKeyRegistry;
import dev.mapleclient.core.combat.CombatTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Feeds the shared {@link CombatTracker} from Minecraft 1.21.11. It only reads what the client already knows. */
public final class CombatHooks {
    static final CombatTracker TRACKER = new CombatTracker();
    private static Object level;

    private CombatHooks() { }

    public static void register() { MapleKeyRegistry.onClientTick(CombatHooks::tick); }

    /** The local player is attacking {@code target}. */
    public static void attacked(Entity target) {
        PvpHooks.attacked(target);
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        var eye = player.getEyePosition();
        var box = target.getBoundingBox();
        TRACKER.attacked(target, CombatTracker.distanceToBox(eye.x, eye.y, eye.z, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ),
            System.currentTimeMillis());
    }

    private static void tick(Minecraft client) {
        if (client.level != level) {
            level = client.level;
            TRACKER.reset();
        }
        if (client.player == null) return;
        PvpHooks.DAMAGE.tick(ClientModContext.INSTANCE, System.currentTimeMillis());
        TRACKER.tick(TRACKER.target() instanceof LivingEntity target && target.hurtTime > 0, client.player.hurtTime > 0, System.currentTimeMillis());
    }
}
