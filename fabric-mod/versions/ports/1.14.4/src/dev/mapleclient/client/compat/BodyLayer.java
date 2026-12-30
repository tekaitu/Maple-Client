package dev.mapleclient.client.compat;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

/** Something Maple draws on a player: it gets a stack of its own that starts at the body, and is drawn before the game moves on. */
public abstract class BodyLayer<M extends EntityModel<AbstractClientPlayer>> extends RenderLayer<AbstractClientPlayer, M> {
    protected BodyLayer(RenderLayerParent<AbstractClientPlayer, M> parent) { super(parent); }

    public abstract void render(PoseStack pose, MultiBufferSource collector, int light, AbstractClientPlayer player, float walk, float speed, float partial, float age, float yaw, float pitch);

    @Override public final void render(AbstractClientPlayer player, float walk, float speed, float partial, float age, float yaw, float pitch, float scale) {
        PoseStack pose = new PoseStack();
        // The game lowers the body of somebody who sneaks.
        if (player.isVisuallySneaking()) pose.translate(0, 0.2f, 0);
        render(pose, MultiBufferSource.shared(), 0, player, walk, speed, partial, age, yaw, pitch);
        MultiBufferSource.shared().endBatch();
    }

    /** Flashes with a hit, like the body. */
    @Override public final boolean colorsOnDamage() { return true; }
}
