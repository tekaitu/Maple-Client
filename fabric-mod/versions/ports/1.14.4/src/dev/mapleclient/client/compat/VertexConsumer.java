package dev.mapleclient.client.compat;

/** Takes the corners that Maple draws. The game has one like this since 1.15; before, everything wrote to one buffer. */
public interface VertexConsumer {
    VertexConsumer vertex(double x, double y, double z);
    VertexConsumer uv(float u, float v);
    VertexConsumer color(int red, int green, int blue, int alpha);
    VertexConsumer normal(float x, float y, float z);
    void endVertex();

    default VertexConsumer vertex(Matrix4f pose, float x, float y, float z) {
        return vertex(pose.m00 * x + pose.m01 * y + pose.m02 * z + pose.m03, pose.m10 * x + pose.m11 * y + pose.m12 * z + pose.m13,
            pose.m20 * x + pose.m21 * y + pose.m22 * z + pose.m23);
    }

    /** A corner of something on a body. The colour, the light and the flash of a hit are already set in the graphics card here. */
    default void vertex(float x, float y, float z, float red, float green, float blue, float alpha, float u, float v, int overlay, int light, float nx, float ny, float nz) {
        vertex(x, y, z).uv(u, v).normal(nx, ny, nz).endVertex();
    }
}
