package dev.mapleclient.compat;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** Immutable, version-neutral description of a host adapter and its implemented features. */
public final class PlatformDescriptor {
    private final String minecraftVersion;
    private final String loaderId;
    private final int javaMajorVersion;
    private final Set<PlatformCapability> capabilities;

    public PlatformDescriptor(String minecraftVersion, String loaderId, int javaMajorVersion,
                              Set<PlatformCapability> capabilities) {
        this.minecraftVersion = clean(minecraftVersion, "?");
        this.loaderId = clean(loaderId, "unknown");
        this.javaMajorVersion = Math.max(0, javaMajorVersion);
        EnumSet<PlatformCapability> copy = EnumSet.noneOf(PlatformCapability.class);
        if (capabilities != null) copy.addAll(capabilities);
        this.capabilities = Collections.unmodifiableSet(copy);
    }

    private static String clean(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }

    public String minecraftVersion() { return minecraftVersion; }
    public String loaderId() { return loaderId; }
    public int javaMajorVersion() { return javaMajorVersion; }
    public Set<PlatformCapability> capabilities() { return capabilities; }
    /** Compact runtime identity for shared UI; adapters supply facts, Core supplies the presentation. */
    public String dashboardLabel() { return minecraftVersion + " · " + readableLoaderName(loaderId); }

    private static String readableLoaderName(String value) {
        StringBuilder result = new StringBuilder(value.length());
        boolean capitalize = true;
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            if (character == '-' || character == '_') {
                result.append(' ');
                capitalize = true;
            } else {
                result.append(capitalize ? Character.toUpperCase(character) : character);
                capitalize = false;
            }
        }
        return result.toString();
    }
    public boolean supports(PlatformCapability capability) {
        return capability != null && capabilities.contains(capability);
    }
}
