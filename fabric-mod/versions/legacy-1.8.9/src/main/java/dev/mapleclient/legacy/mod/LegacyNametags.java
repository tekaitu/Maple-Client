package dev.mapleclient.legacy.mod;

import dev.mapleclient.core.player.NametagMod;
import dev.mapleclient.core.player.ServerNames;
import dev.mapleclient.legacy.hud.LegacyModContext;
import dev.mapleclient.legacy.ui.LegacyLeaf;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.scoreboard.AbstractTeam;

import java.util.UUID;

/**
 * Nametags on servers that draw their own with armor stands ({@link ServerNames}): tells Core who and what is there, and puts Maple's
 * marks on the names that belong to Maple players. Render thread only.
 */
public final class LegacyNametags {
    private static final int EVERY_TICKS = 4;
    private static final double RANGE = 64;
    private static final ServerNames NAMES = new ServerNames();
    private static int ticks;

    private LegacyNametags() { }

    static void tick(MinecraftClient game, NametagMod mod) {
        if (++ticks % EVERY_TICKS != 0) return;
        NAMES.begin();
        boolean marks = mod.marksServerNames(LegacyModContext.INSTANCE.config()), any = false;
        for (PlayerEntity player : game.world.playerEntities) {
            if (player == game.player ? game.options.perspective == 0 : !marks || player.squaredDistanceTo(game.player) > RANGE * RANGE || !LegacyLeaf.isMarked(player.getUuid())) continue;
            NAMES.player(player.getUuid(), player.getEntityId(), player.getGameProfile().getName(), player.x, player.y, player.z, Math.hypot(player.x - player.prevX, player.z - player.prevZ));
            any = true;
        }
        if (!any) return;
        for (Entity entity : game.world.loadedEntities)
            if (entity instanceof ArmorStandEntity && entity.isCustomNameVisible() && NAMES.near(entity.x, entity.y, entity.z))
                NAMES.text(entity.getEntityId(), entity.getCustomName(), entity.x, entity.y, entity.z, entity.y + entity.height + 0.5);
    }

    /** Whether your own nametag is shown in third person: as others see it, and never beside one that the server draws. */
    static boolean showsOwn(LivingEntity player, NametagMod mod) {
        AbstractTeam team = player.getScoreboardTeam();
        boolean hidden = player.rider != null || player.isInvisible() || team != null && team.getNameTagVisibilityRule() == AbstractTeam.VisibilityRule.NEVER;
        return mod.showOwn(LegacyModContext.INSTANCE.config(), hidden, NAMES.named(player.getEntityId()));
    }

    /** How far your own nametag rises to be above the server's when both are shown. */
    public static double lift(LivingEntity entity) {
        return entity == MinecraftClient.getInstance().player ? NAMES.lift(entity.getEntityId(), entity.height + 0.25) : 0;
    }

    /** The name above an entity, with the mark of the Maple player it belongs to. */
    public static String decorate(String name, LivingEntity entity) {
        if (entity instanceof PlayerEntity) return LegacyLeaf.decorate(name, entity.getUuid());
        UUID owner = entity instanceof ArmorStandEntity ? NAMES.owner(entity.getEntityId()) : null;
        return owner == null || !LegacyMods.marksServerNames() ? name : LegacyLeaf.decorate(name, owner);
    }
}
