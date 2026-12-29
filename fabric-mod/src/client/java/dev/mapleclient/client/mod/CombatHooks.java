package dev.mapleclient.client.mod;

import dev.mapleclient.client.runtime.MapleKeyRegistry;
import dev.mapleclient.core.combat.CombatTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;

import java.util.List;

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
        if (player != null) TRACKER.attacked(target, distance(player, target), System.currentTimeMillis());
    }

    /**
     * The local player stabs with a spear. The game only tells the server that it happened, and the server finds everything along
     * the line of sight; this asks the game's own search the same question.
     */
    public static void stabbed() {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        List<Entity> hit = ProjectileUtil.getHitEntitiesAlong(player, player.entityAttackRange(), e -> PiercingWeapon.canHitEntity(player, e), ClipContext.Block.COLLIDER)
            .map(wall -> List.of(), hits -> hits.stream().map(EntityHitResult::getEntity).toList());
        for (Entity entity : hit) PvpHooks.attacked(entity);
        TRACKER.attackedThrough(hit, hit.stream().mapToDouble(e -> distance(player, e)).toArray(), System.currentTimeMillis());
    }

    private static double distance(Entity player, Entity target) {
        var eye = player.getEyePosition();
        var box = target.getBoundingBox();
        return CombatTracker.distanceToBox(eye.x, eye.y, eye.z, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
    }

    private static void tick(Minecraft client) {
        if (client.level != level) {
            level = client.level;
            TRACKER.reset();
        }
        dev.mapleclient.client.glyph.Nametags.tick(client);
        if (client.player == null) return;
        PvpHooks.DAMAGE.tick(ClientModContext.INSTANCE, System.currentTimeMillis());
        TRACKER.tick(TRACKER.target() instanceof LivingEntity target && target.hurtTime > 0, client.player.hurtTime > 0, System.currentTimeMillis());
    }
}
