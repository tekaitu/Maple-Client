package dev.mapleclient.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.Map;

/**
 * How large a dropped item is. The game knows that since 1.21.5; before, its model is "drawn" once into this ruler, which is exact
 * for every shape. The answer is kept for each item on the ground. Render thread only.
 */
public final class ItemBoxes {
    private static final int MOST = 512;
    private static final Map<Integer, AABB> KNOWN = new HashMap<>();
    private static Object world;

    private float left = Float.MAX_VALUE, bottom = Float.MAX_VALUE, back = Float.MAX_VALUE;
    private float right = -Float.MAX_VALUE, top = -Float.MAX_VALUE, front = -Float.MAX_VALUE;

    private ItemBoxes() { }

    public static AABB of(ItemEntityRenderState state) {
        var level = Minecraft.getInstance().level;
        if (world != level || KNOWN.size() > MOST) {
            KNOWN.clear();
            world = level;
        }
        int entity = state instanceof RestingItem item ? item.maple$entity() : 0;
        AABB box = KNOWN.get(entity);
        if (box == null) KNOWN.put(entity, box = measure(state));
        return box;
    }

    /** How many of them the game draws for a stack of this size. */
    public static int count(ItemEntityRenderState state) {
        int items = state.item.getCount();
        return items <= 1 ? 1 : items <= 16 ? 2 : items <= 32 ? 3 : items <= 48 ? 4 : 5;
    }

    private static AABB measure(ItemEntityRenderState state) {
        ItemBoxes ruler = new ItemBoxes();
        if (state.itemModel == null) return new AABB(0, 0, 0, 0, 0, 0);
        Minecraft.getInstance().getItemRenderer().render(state.item, ItemDisplayContext.GROUND, false, new PoseStack(), batch -> ruler.new Corners(), 0,
            OverlayTexture.NO_OVERLAY, state.itemModel);
        return ruler.right < ruler.left ? new AABB(0, 0, 0, 0, 0, 0) : new AABB(ruler.left, ruler.bottom, ruler.back, ruler.right, ruler.top, ruler.front);
    }

    /** The game wants a second, different one of these for the shine of an enchanted item. */
    private final class Corners implements VertexConsumer {
        @Override public VertexConsumer addVertex(float x, float y, float z) {
            left = Math.min(left, x); right = Math.max(right, x);
            bottom = Math.min(bottom, y); top = Math.max(top, y);
            back = Math.min(back, z); front = Math.max(front, z);
            return this;
        }

        @Override public VertexConsumer setColor(int red, int green, int blue, int alpha) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }
}
