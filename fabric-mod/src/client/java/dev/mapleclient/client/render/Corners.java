package dev.mapleclient.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.mapleclient.core.visual.SkinShape;
import org.joml.Vector3f;

/** Draws prepared four-cornered sides: x, y, z, u, v and the direction the side faces, for each corner. */
public final class Corners {
    private static final int STRIDE = SkinShape.STRIDE;
    private static final float[] WHOLE_PICTURE = {0, 0, 1, 1};

    private Corners() { }

    public static void draw(PoseStack.Pose pose, VertexConsumer out, float[] corners, int light, int overlay) {
        draw(pose, out, corners, WHOLE_PICTURE, light, overlay);
    }

    /** @param area the part of the picture to use: where it starts and its size, from 0 to 1 */
    public static void draw(PoseStack.Pose pose, VertexConsumer out, float[] c, float[] area, int light, int overlay) {
        Vector3f place = new Vector3f(), direction = new Vector3f();
        for (int i = 0; i < c.length; i += STRIDE) {
            if (i % (4 * STRIDE) == 0) pose.transformNormal(c[i + 5], c[i + 6], c[i + 7], direction);
            pose.pose().transformPosition(c[i], c[i + 1], c[i + 2], place);
            out.addVertex(place.x, place.y, place.z, -1, area[0] + c[i + 3] * area[2], area[1] + c[i + 4] * area[3], overlay, light,
                direction.x, direction.y, direction.z);
        }
    }
}
