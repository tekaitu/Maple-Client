package dev.mapleclient.client.mixin;

import dev.mapleclient.client.cosmetics.MapleAvatarRenderStateAccess;
import dev.mapleclient.client.cosmetics.MapleCosmeticManager;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Stores extracted player UUID and verified renderable cosmetics on {@link AvatarRenderState} for each frame. */
@Mixin(AvatarRenderState.class)
public abstract class AvatarRenderStateMixin implements MapleAvatarRenderStateAccess {
    @Unique
    private UUID maple$playerUuid;

    @Unique
    private List<MapleCosmeticManager.RenderableCosmetic> maple$cosmetics = Collections.emptyList();

    @Override
    public UUID maple$getPlayerUuid() {
        return maple$playerUuid;
    }

    @Override
    public void maple$setPlayerUuid(UUID uuid) {
        this.maple$playerUuid = uuid;
    }

    @Override
    public List<MapleCosmeticManager.RenderableCosmetic> maple$getCosmetics() {
        return maple$cosmetics;
    }

    @Override
    public void maple$setCosmetics(List<MapleCosmeticManager.RenderableCosmetic> cosmetics) {
        this.maple$cosmetics = cosmetics == null ? Collections.emptyList() : cosmetics;
    }
}
