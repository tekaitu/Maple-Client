package dev.mapleclient.client.nativeui;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Loads a Maple-UI library and calls it, without Minecraft: {@code java NativeSmokeTest.java <library>}. JNI resolves functions by
 * class name, so this stands in for the real {@code MapleUiNative}. CI runs it on real Macs because their libraries are
 * cross-compiled.
 */
class MapleUiNative {
    private static native int nativeApiVersion();

    public static void main(String[] args) throws Exception {
        System.load(Path.of(args[0]).toAbsolutePath().toString());
        int version = nativeApiVersion();
        String host = Files.readString(Path.of("fabric-mod/src/client/java/dev/mapleclient/client/nativeui/MapleUiNative.java"));
        if (!host.contains("NATIVE_API_VERSION = " + version + ";")) {
            throw new AssertionError("The library reports API version " + version + ", which the mod does not expect");
        }
        System.out.println("Loaded " + args[0] + " on " + System.getProperty("os.arch") + ", API version " + version);
    }
}
