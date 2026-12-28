package dev.mapleclient.client;

import dev.mapleclient.core.runtime.RuntimeEnvironment;
import dev.mapleclient.compat.PlatformCapability;
import dev.mapleclient.compat.PlatformDescriptor;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.Path;
import java.util.EnumSet;

/**
 * Fabric Loader implementation of {@link RuntimeEnvironment.Provider}.
 *
 * <p>This is the only production class (outside {@link MapleFabricClient}) permitted to import
 * {@code net.fabricmc.loader.*}, keeping Fabric completely isolated from Maple Core, UI, services, and screens.
 */
final class FabricRuntimeEnv implements RuntimeEnvironment.Provider {
    static final FabricRuntimeEnv INSTANCE = new FabricRuntimeEnv();

    private FabricRuntimeEnv() { }

    @Override
    public String loaderName() {
        return "fabric";
    }

    @Override
    public String coreVersion() {
        String v = modVersion("maple_core");
        if ("?".equals(v)) v = modVersion("cirrus_fabric");
        return v;
    }

    @Override
    public String minecraftVersion() {
        return modVersion("minecraft");
    }

    @Override
    public String brandSuffix() {
        return ",fabric";
    }

    @Override
    public String modVersion(String id) {
        if (id == null || id.isBlank()) return "?";
        return FabricLoader.getInstance()
            .getModContainer(id)
            .map(c -> c.getMetadata().getVersion().getFriendlyString())
            .orElse("?");
    }

    @Override
    public int installedModCount() {
        return FabricLoader.getInstance().getAllMods().size();
    }

    @Override
    public Path gameDirectory() {
        return FabricLoader.getInstance().getGameDir();
    }

    @Override
    public PlatformDescriptor platformDescriptor() {
        EnumSet<PlatformCapability> capabilities = EnumSet.of(
            PlatformCapability.SCREEN_LIFECYCLE,
            PlatformCapability.GUI_RENDERING,
            PlatformCapability.TEXT_MEASUREMENT,
            PlatformCapability.KEYBOARD_INPUT,
            PlatformCapability.POINTER_INPUT,
            PlatformCapability.TEXT_INPUT,
            PlatformCapability.CLIPBOARD,
            PlatformCapability.RESOURCE_RELOAD,
            PlatformCapability.PLAYER_PREVIEW,
            PlatformCapability.HUD_RENDERING,
            PlatformCapability.WORLD_LIFECYCLE,
            PlatformCapability.SERVER_LIFECYCLE,
            PlatformCapability.MAPLE_MODULE_SETTINGS,
            PlatformCapability.MAPLE_COSMETICS,
            PlatformCapability.MAPLE_SOCIAL,
            PlatformCapability.MAPLE_HUD_EDITOR
        );
        return new PlatformDescriptor(minecraftVersion(), loaderName(), Runtime.version().feature(), capabilities);
    }
}
