package dev.mapleclient.core.runtime;

import dev.mapleclient.compat.PlatformCapability;
import dev.mapleclient.compat.PlatformDescriptor;
import dev.mapleclient.compat.PlatformProvider;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;

/**
 * Loader-independent description of the runtime hosting Maple Core.
 *
 * <p>Core, UI, and services read version and host metadata exclusively through this contract instead of calling
 * {@code FabricLoader} directly. Each runtime bootstrap binds an implementation once at startup:
 * {@code FabricRuntimeEnv} under Fabric and {@code VanillaRuntimeEnv} under the standalone Vanilla agent.
 */
public final class RuntimeEnvironment {
    public interface Provider extends PlatformProvider {
        /** Short loader identifier (for example {@code "fabric"} or {@code "vanilla"}). */
        String loaderName();

        /** Semantic version of the running Maple Core build, or {@code "?"} when unknown. */
        String coreVersion();

        /** Target Minecraft version reported by the host, or {@code "?"} when unknown. */
        String minecraftVersion();

        /** Optional suffix appended to {@code ClientBrandRetriever} (for example {@code ",fabric"}). */
        String brandSuffix();

        /** Version of an installed mod/component by id, or {@code "?"} if absent or unsupported on this runtime. */
        String modVersion(String id);

        /** Number of user/platform mods present (0 on pure Vanilla). */
        int installedModCount();

        /** Folder of the running Minecraft instance. Launchers start the game inside it, so that is the default. */
        default Path gameDirectory() { return Paths.get("").toAbsolutePath(); }

        /** Default descriptor keeps existing adapters source-compatible while advertising no unverified features. */
        @Override
        default PlatformDescriptor platformDescriptor() {
            return new PlatformDescriptor(minecraftVersion(), loaderName(), javaMajorVersion(),
                Collections.<PlatformCapability>emptySet());
        }
    }

    private static final Provider UNKNOWN = new Provider() {
        @Override public String loaderName() { return "unknown"; }
        @Override public String coreVersion() { return "1.2.0"; }
        @Override public String minecraftVersion() { return "?"; }
        @Override public String brandSuffix() { return ""; }
        @Override public String modVersion(String id) { return "?"; }
        @Override public int installedModCount() { return 0; }
    };

    private static volatile Provider active = UNKNOWN;

    private RuntimeEnvironment() { }

    public static void bind(Provider provider) {
        active = provider == null ? UNKNOWN : provider;
    }

    public static Provider current() {
        return active;
    }

    public static String loaderName() { return active.loaderName(); }

    public static String coreVersion() {
        String v = active.coreVersion();
        if (v == null || v.trim().isEmpty() || "${version}".equals(v)) {
            return "1.2.0";
        }
        return v.trim();
    }

    public static String minecraftVersion() {
        String v = active.minecraftVersion();
        return (v == null || v.trim().isEmpty()) ? "?" : v.trim();
    }

    public static String brandSuffix() {
        String s = active.brandSuffix();
        return s == null ? "" : s;
    }

    public static String modVersion(String id) {
        if (id == null || id.trim().isEmpty()) return "?";
        String v = active.modVersion(id);
        return (v == null || v.trim().isEmpty()) ? "?" : v.trim();
    }

    public static int installedModCount() {
        return Math.max(0, active.installedModCount());
    }

    public static Path gameDirectory() { return active.gameDirectory(); }

    /** Returns the active adapter's immutable capability descriptor. */
    public static PlatformDescriptor platformDescriptor() {
        PlatformDescriptor descriptor = active.platformDescriptor();
        return descriptor == null
            ? new PlatformDescriptor(minecraftVersion(), loaderName(), javaMajorVersion(),
                Collections.<PlatformCapability>emptySet())
            : descriptor;
    }

    /** Parses the running JVM major version using a Java 8-compatible implementation. */
    public static int javaMajorVersion() {
        String value = System.getProperty("java.specification.version", "");
        if (value.startsWith("1.")) value = value.substring(2);
        int end = 0;
        while (end < value.length() && Character.isDigit(value.charAt(end))) end++;
        if (end == 0) return 0;
        try {
            return Integer.parseInt(value.substring(0, end));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    public static boolean isFabric() {
        return "fabric".equalsIgnoreCase(loaderName());
    }

    public static boolean isVanilla() {
        return "vanilla".equalsIgnoreCase(loaderName());
    }

    public static String clientBrand() {
        return "MapleClient:v" + coreVersion() + brandSuffix();
    }

    /** Restores the default unbound provider (for unit tests). */
    public static void resetForTest() {
        active = UNKNOWN;
    }
}
