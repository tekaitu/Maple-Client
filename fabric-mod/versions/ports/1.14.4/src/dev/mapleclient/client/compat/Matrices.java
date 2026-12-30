package dev.mapleclient.client.compat;

import com.mojang.math.Vector3f;
import com.mojang.math.Vector4f;

/** What Maple asks of a matrix, here of its own one. */
public final class Matrices {
    private Matrices() { }

    /** How long one unit to the right is. */
    public static float scale(Matrix4f matrix) { return (float) Math.hypot(matrix.m00, matrix.m10); }

    /** How much a projection makes things taller, also when it is turned a little by a swaying view. */
    public static float tall(Matrix4f projection) { return (float) Math.sqrt(projection.m10 * projection.m10 + projection.m11 * projection.m11 + projection.m12 * projection.m12); }

    /** Moves the matrix to a whole pixel. */
    public static void snap(Matrix4f matrix, int guiScale) {
        matrix.m03 = Math.round(matrix.m03 * guiScale) / (float) guiScale;
        matrix.m13 = Math.round(matrix.m13 * guiScale) / (float) guiScale;
    }

    /** Puts a point through the matrix, into {@code out}. */
    public static Vector4f place(Matrix4f matrix, float x, float y, float z, Vector4f out) {
        out.set(matrix.m00 * x + matrix.m01 * y + matrix.m02 * z + matrix.m03, matrix.m10 * x + matrix.m11 * y + matrix.m12 * z + matrix.m13,
            matrix.m20 * x + matrix.m21 * y + matrix.m22 * z + matrix.m23, matrix.m30 * x + matrix.m31 * y + matrix.m32 * z + matrix.m33);
        return out;
    }

    /** Turns a direction with the matrix and makes it one unit long again. */
    public static void turn(Matrix4f matrix, Vector3f direction) {
        float x = direction.x(), y = direction.y(), z = direction.z();
        float nx = matrix.m00 * x + matrix.m01 * y + matrix.m02 * z, ny = matrix.m10 * x + matrix.m11 * y + matrix.m12 * z, nz = matrix.m20 * x + matrix.m21 * y + matrix.m22 * z;
        // The game's own normalize() divides by the squared length here.
        float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (length > 0) direction.set(nx / length, ny / length, nz / length);
    }
}
