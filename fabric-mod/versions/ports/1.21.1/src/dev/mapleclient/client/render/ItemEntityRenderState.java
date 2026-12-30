package dev.mapleclient.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/** What Maple needs to know about the dropped item that the game is drawing. The game has such a state itself since 1.21.2. Render thread only. */
public final class ItemEntityRenderState implements RestingItem {
    private static final ItemEntityRenderState NOW = new ItemEntityRenderState();

    public ItemStack item = ItemStack.EMPTY;
    public float bobOffset;
    private ItemEntity of;
    private int entity;
    private boolean resting;
    private float scale = 1;

    private ItemEntityRenderState() { }

    public static ItemEntityRenderState now() { return NOW; }

    public static ItemEntityRenderState fill(ItemEntity item) {
        ItemEntityRenderState state = NOW;
        state.of = item;
        state.item = item.getItem();
        state.bobOffset = item.bobOffs;
        return state;
    }

    /** Asked for once for each item on the ground, see {@link ItemBoxes}. */
    public BakedModel itemModel() { return of == null ? null : Minecraft.getInstance().getItemRenderer().getModel(item, of.level(), null, of.getId()); }

    @Override public int maple$entity() { return entity; }
    @Override public boolean maple$resting() { return resting; }
    @Override public void maple$rest(int entity, boolean resting) { this.entity = entity; this.resting = resting; }
    @Override public float maple$scale() { return scale; }
    @Override public void maple$scale(float scale) { this.scale = scale; }
}
