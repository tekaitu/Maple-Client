package dev.mapleclient.client.compat;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.math.Quaternion;
import org.lwjgl.BufferUtils;

import java.nio.FloatBuffer;

/**
 * A matrix that Maple's own drawing works with. The game's own one can do little more than be sent to the graphics card before 1.15.
 * Numbers are named by row and column.
 */
public final class Matrix4f {
    /** Column by column, as the graphics card wants them. */
    private static final FloatBuffer CARD = BufferUtils.createFloatBuffer(16);
    /** Reused for turning, on the render thread. */
    private static final Matrix4f TURN = new Matrix4f();

    float m00 = 1, m01, m02, m03, m10, m11 = 1, m12, m13, m20, m21, m22 = 1, m23, m30, m31, m32, m33 = 1;

    public Matrix4f() { }

    public Matrix4f copy() { return new Matrix4f().set(this); }

    public Matrix4f set(Matrix4f from) {
        m00 = from.m00; m01 = from.m01; m02 = from.m02; m03 = from.m03;
        m10 = from.m10; m11 = from.m11; m12 = from.m12; m13 = from.m13;
        m20 = from.m20; m21 = from.m21; m22 = from.m22; m23 = from.m23;
        m30 = from.m30; m31 = from.m31; m32 = from.m32; m33 = from.m33;
        return this;
    }

    public static Matrix4f createScaleMatrix(float x, float y, float z) {
        Matrix4f scale = new Matrix4f();
        scale.scale(x, y, z);
        return scale;
    }

    public void translate(float x, float y, float z) {
        m03 += m00 * x + m01 * y + m02 * z;
        m13 += m10 * x + m11 * y + m12 * z;
        m23 += m20 * x + m21 * y + m22 * z;
        m33 += m30 * x + m31 * y + m32 * z;
    }

    public void scale(float x, float y, float z) {
        m00 *= x; m10 *= x; m20 *= x; m30 *= x;
        m01 *= y; m11 *= y; m21 *= y; m31 *= y;
        m02 *= z; m12 *= z; m22 *= z; m32 *= z;
    }

    public void multiply(Quaternion turn) {
        float x = turn.i(), y = turn.j(), z = turn.k(), w = turn.r();
        Matrix4f by = TURN;
        by.m00 = 1 - 2 * (y * y + z * z); by.m01 = 2 * (x * y - z * w); by.m02 = 2 * (x * z + y * w);
        by.m10 = 2 * (x * y + z * w); by.m11 = 1 - 2 * (x * x + z * z); by.m12 = 2 * (y * z - x * w);
        by.m20 = 2 * (x * z - y * w); by.m21 = 2 * (y * z + x * w); by.m22 = 1 - 2 * (x * x + y * y);
        multiply(by);
    }

    public void multiply(Matrix4f by) {
        float a = m00, b = m01, c = m02, d = m03;
        m00 = a * by.m00 + b * by.m10 + c * by.m20 + d * by.m30; m01 = a * by.m01 + b * by.m11 + c * by.m21 + d * by.m31;
        m02 = a * by.m02 + b * by.m12 + c * by.m22 + d * by.m32; m03 = a * by.m03 + b * by.m13 + c * by.m23 + d * by.m33;
        a = m10; b = m11; c = m12; d = m13;
        m10 = a * by.m00 + b * by.m10 + c * by.m20 + d * by.m30; m11 = a * by.m01 + b * by.m11 + c * by.m21 + d * by.m31;
        m12 = a * by.m02 + b * by.m12 + c * by.m22 + d * by.m32; m13 = a * by.m03 + b * by.m13 + c * by.m23 + d * by.m33;
        a = m20; b = m21; c = m22; d = m23;
        m20 = a * by.m00 + b * by.m10 + c * by.m20 + d * by.m30; m21 = a * by.m01 + b * by.m11 + c * by.m21 + d * by.m31;
        m22 = a * by.m02 + b * by.m12 + c * by.m22 + d * by.m32; m23 = a * by.m03 + b * by.m13 + c * by.m23 + d * by.m33;
        a = m30; b = m31; c = m32; d = m33;
        m30 = a * by.m00 + b * by.m10 + c * by.m20 + d * by.m30; m31 = a * by.m01 + b * by.m11 + c * by.m21 + d * by.m31;
        m32 = a * by.m02 + b * by.m12 + c * by.m22 + d * by.m32; m33 = a * by.m03 + b * by.m13 + c * by.m23 + d * by.m33;
    }

    /** What the graphics card uses now: its matrix of this kind, such as {@code GL_MODELVIEW_MATRIX}. Render thread only. */
    public static Matrix4f ofCard(int kind) {
        CARD.clear();
        GlStateManager.getMatrix(kind, CARD);
        Matrix4f m = new Matrix4f();
        m.m00 = CARD.get(0); m.m10 = CARD.get(1); m.m20 = CARD.get(2); m.m30 = CARD.get(3);
        m.m01 = CARD.get(4); m.m11 = CARD.get(5); m.m21 = CARD.get(6); m.m31 = CARD.get(7);
        m.m02 = CARD.get(8); m.m12 = CARD.get(9); m.m22 = CARD.get(10); m.m32 = CARD.get(11);
        m.m03 = CARD.get(12); m.m13 = CARD.get(13); m.m23 = CARD.get(14); m.m33 = CARD.get(15);
        return m;
    }

    /** Multiplies the graphics card's own matrix with this one. Render thread only. */
    public void apply() {
        CARD.clear();
        CARD.put(m00).put(m10).put(m20).put(m30).put(m01).put(m11).put(m21).put(m31)
            .put(m02).put(m12).put(m22).put(m32).put(m03).put(m13).put(m23).put(m33).flip();
        GlStateManager.multMatrix(CARD);
    }
}
