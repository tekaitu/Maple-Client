package dev.mapleclient.compat;

/** Implemented by a Minecraft integration adapter; implementations must only advertise working capabilities. */
public interface PlatformProvider {
    PlatformDescriptor platformDescriptor();
}
