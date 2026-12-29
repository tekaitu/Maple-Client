package dev.mapleclient.client.mixin;

import dev.mapleclient.client.cosmetics.MapleAvatarRenderStateAccess;
import dev.mapleclient.client.cosmetics.MapleCosmeticManager;
import dev.mapleclient.client.render.RaisedSkin;
import dev.mapleclient.core.visual.SkinShape;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Stores the extracted player UUID, verified renderable cosmetics and the raised skin layer on {@link AvatarRenderState} for each frame. */
@Mixin(AvatarRenderState.class)
public abstract class AvatarRenderStateMixin implements MapleAvatarRenderStateAccess, RaisedSkin {
    @Unique
    private SkinShape maple$shape;

    @Unique
    private int maple$pieces;

    @Unique
    private UUID maple$playerUuid;

    @Unique
    private List<MapleCosmeticManager.RenderableCosmetic> maple$cosmetics = Collections.emptyList();

    @Unique
    private boolean maple$capeShown;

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

    @Override
    public boolean maple$capeShown() {
        return maple$capeShown;
    }

    @Override
    public void maple$setCapeShown(boolean shown) {
        this.maple$capeShown = shown;
    }

    @Override
    public SkinShape maple$shape() {
        return maple$shape;
    }

    @Override
    public boolean maple$raised(SkinShape.Part part) {
        return (maple$pieces & 1 << part.ordinal()) != 0;
    }

    @Override
    public void maple$raise(SkinShape shape, int pieces) {
        this.maple$shape = shape;
        this.maple$pieces = pieces;
    }
}
