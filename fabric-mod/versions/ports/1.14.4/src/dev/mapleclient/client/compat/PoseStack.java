package dev.mapleclient.client.compat;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.math.Quaternion;
import net.minecraft.client.model.geom.ModelPart;

import java.util.ArrayList;
import java.util.List;

/**
 * Where Maple draws, relative to the graphics card's own matrix. The game has a stack like this since 1.15; before, everything moved
 * the card's matrix, so a new stack always starts "here". Keeps its steps, so that moving allocates nothing.
 */
public final class PoseStack {
    private final List<Pose> steps = new ArrayList<>();
    private int depth;

    public PoseStack() { steps.add(new Pose()); }

    public static final class Pose {
        private final Matrix4f pose = new Matrix4f();

        public Matrix4f pose() { return pose; }

        /** Directions turn like places do; whoever uses them makes them one unit long again. */
        public Matrix4f normal() { return pose; }
    }

    public Pose last() { return steps.get(depth); }

    public void pushPose() {
        Pose now = last();
        if (++depth == steps.size()) steps.add(new Pose());
        last().pose.set(now.pose);
    }

    public void popPose() { depth--; }

    public void translate(double x, double y, double z) { last().pose.translate((float) x, (float) y, (float) z); }
    public void scale(float x, float y, float z) { last().pose.scale(x, y, z); }
    public void mulPose(Quaternion turn) { last().pose.multiply(turn); }

    /** Moves the graphics card's matrix to this place, until {@link #leave}. */
    public void enter() {
        GlStateManager.pushMatrix();
        last().pose.apply();
    }

    public static void leave() { GlStateManager.popMatrix(); }

    /** Moves to a part of a body, turned as it is turned now. */
    public void to(ModelPart part) {
        translate(part.x / 16, part.y / 16, part.z / 16);
        if (part.zRot != 0) mulPose(Axis.ZP.rotation(part.zRot));
        if (part.yRot != 0) mulPose(Axis.YP.rotation(part.yRot));
        if (part.xRot != 0) mulPose(Axis.XP.rotation(part.xRot));
    }
}
