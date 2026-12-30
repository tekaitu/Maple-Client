package dev.mapleclient.client.render;

import com.mojang.math.Quaternion;
import com.mojang.math.Vector4f;
import dev.mapleclient.client.compat.Matrices;
import dev.mapleclient.client.compat.Matrix4f;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * How large a dropped item is. The game knows that since 1.21.5; before, its model is measured once. The answer is kept for each item on the ground. Render thread only.
 */
public final class ItemBoxes {
    private static final int MOST = 512;
    private static final Map<Integer, AABB> KNOWN = new HashMap<>();
    private static Object world;

    private float left = Float.MAX_VALUE, bottom = Float.MAX_VALUE, back = Float.MAX_VALUE;
    private float right = -Float.MAX_VALUE, top = -Float.MAX_VALUE, front = -Float.MAX_VALUE;

    private final Vector4f at = new Vector4f();

    private ItemBoxes() { }

    public static AABB of(ItemEntityRenderState state) {
        var level = Minecraft.getInstance().level;
        if (world != level || KNOWN.size() > MOST) {
            KNOWN.clear();
            world = level;
        }
        int entity = state.maple$entity();
        AABB box = KNOWN.get(entity);
        if (box == null) KNOWN.put(entity, box = measure(state));
        return box;
    }

    /** How many of them the game draws for a stack of this size. */
    public static int count(ItemEntityRenderState state) {
        int items = state.item.getCount();
        return items <= 1 ? 1 : items <= 16 ? 2 : items <= 32 ? 3 : items <= 48 ? 4 : 5;
    }

    /** The sides of its model, moved and turned as an item on the ground is. A chest or a shield has none: it counts as a whole block. */
    private static AABB measure(ItemEntityRenderState state) {
        ItemBoxes ruler = new ItemBoxes();
        BakedModel model = state.itemModel();
        if (model == null) return new AABB(0, 0, 0, 0, 0, 0);
        ItemTransform place = model.getTransforms().getTransform(ItemTransforms.TransformType.GROUND);
        Matrix4f pose = new Matrix4f();
        pose.translate(place.translation.x(), place.translation.y(), place.translation.z());
        pose.multiply(new Quaternion(place.rotation.x(), place.rotation.y(), place.rotation.z(), true));
        pose.scale(place.scale.x(), place.scale.y(), place.scale.z());
        pose.translate(-0.5f, -0.5f, -0.5f);
        if (model.isCustomRenderer()) for (int corner = 0; corner < 8; corner++) ruler.add(pose, corner & 1, corner >> 1 & 1, corner >> 2);
        Random random = new Random();
        for (int side = 0; side <= Direction.values().length; side++) {
            random.setSeed(42);
            for (BakedQuad quad : model.getQuads(null, side == Direction.values().length ? null : Direction.values()[side], random)) {
                int[] numbers = quad.getVertices();
                int stride = numbers.length / 4;
                for (int i = 0; i < numbers.length; i += stride)
                    ruler.add(pose, Float.intBitsToFloat(numbers[i]), Float.intBitsToFloat(numbers[i + 1]), Float.intBitsToFloat(numbers[i + 2]));
            }
        }
        return ruler.right < ruler.left ? new AABB(0, 0, 0, 0, 0, 0) : new AABB(ruler.left, ruler.bottom, ruler.back, ruler.right, ruler.top, ruler.front);
    }

    private void add(Matrix4f pose, float x, float y, float z) {
        Matrices.place(pose, x, y, z, at);
        left = Math.min(left, at.x()); right = Math.max(right, at.x());
        bottom = Math.min(bottom, at.y()); top = Math.max(top, at.y());
        back = Math.min(back, at.z()); front = Math.max(front, at.z());
    }
}
