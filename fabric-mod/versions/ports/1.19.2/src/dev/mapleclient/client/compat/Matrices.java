package dev.mapleclient.client.compat;

import com.mojang.math.Matrix4f;
import com.mojang.math.Vector4f;
import dev.mapleclient.client.mixin.MatrixAccessor;

/** What Maple asks of a matrix. Up to 1.19.2 the game has matrices of its own that keep their numbers to themselves. */
public final class Matrices {
    private Matrices() { }

    private static MatrixAccessor numbers(Matrix4f matrix) { return (MatrixAccessor) (Object) matrix; }

    /** How long one unit to the right is. */
    public static float scale(Matrix4f matrix) { return (float) Math.hypot(numbers(matrix).maple$m00(), numbers(matrix).maple$m10()); }

    /** How much a projection makes things taller. */
    public static float tall(Matrix4f projection) { return numbers(projection).maple$m11(); }

    /** Moves the matrix to a whole pixel. */
    public static void snap(Matrix4f matrix, int guiScale) {
        MatrixAccessor at = numbers(matrix);
        at.maple$x(Math.round(at.maple$x() * guiScale) / (float) guiScale);
        at.maple$y(Math.round(at.maple$y() * guiScale) / (float) guiScale);
    }

    /** Puts a point through the matrix, into {@code out}. */
    public static Vector4f place(Matrix4f matrix, float x, float y, float z, Vector4f out) {
        out.set(x, y, z, 1);
        out.transform(matrix);
        return out;
    }
}
