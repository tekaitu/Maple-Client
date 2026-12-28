package dev.mapleclient.client.mixin;

import dev.mapleclient.client.render.RestingItem;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Item Physics: which item this is, and whether it lies still. Bigger Items: how large it is drawn. */
@Mixin(ItemEntityRenderState.class)
public abstract class ItemEntityRenderStateMixin implements RestingItem {
    @Unique private int maple$entity;
    @Unique private boolean maple$resting;
    @Unique private float maple$scale = 1;

    @Override public int maple$entity() { return maple$entity; }
    @Override public boolean maple$resting() { return maple$resting; }
    @Override public void maple$rest(int entity, boolean resting) { maple$entity = entity; maple$resting = resting; }
    @Override public float maple$scale() { return maple$scale; }
    @Override public void maple$scale(float scale) { maple$scale = scale; }
}
