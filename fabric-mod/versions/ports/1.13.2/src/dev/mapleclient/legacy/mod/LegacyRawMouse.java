package dev.mapleclient.legacy.mod;

/** This Minecraft version ships a window library that cannot read the mouse without the system's acceleration, and no JInput. */
final class LegacyRawMouse {
    private LegacyRawMouse() { }

    static boolean supported() { return false; }
}
