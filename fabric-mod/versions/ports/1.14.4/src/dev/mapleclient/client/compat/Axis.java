package dev.mapleclient.client.compat;

import com.mojang.math.Quaternion;

/** The directions to turn around; the game names them itself since 1.15. */
public enum Axis {
    XP(1, 0, 0), YP(0, 1, 0), ZP(0, 0, 1);

    private final float x, y, z;

    Axis(float x, float y, float z) { this.x = x; this.y = y; this.z = z; }

    public Quaternion rotationDegrees(float degrees) { return rotation(degrees * (float) (Math.PI / 180)); }

    public Quaternion rotation(float angle) {
        float sin = (float) Math.sin(angle / 2);
        return new Quaternion(x * sin, y * sin, z * sin, (float) Math.cos(angle / 2));
    }
}
