package dev.mapleclient.v1194;

import dev.mapleclient.compat.PlatformCapability;
import dev.mapleclient.compat.PlatformDescriptor;
import dev.mapleclient.core.runtime.RuntimeEnvironment;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;

import java.util.EnumSet;

/** Thin Fabric bootstrap for the PoseStack-era adapter; shared product behavior remains in Maple Core. */
public final class Maple1194Entrypoint implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        RuntimeEnvironment.bind(new RuntimeEnvironment.Provider() {
            private final PlatformDescriptor descriptor = new PlatformDescriptor(
                "1.19.4", "fabric", RuntimeEnvironment.javaMajorVersion(),
                EnumSet.of(PlatformCapability.SCREEN_LIFECYCLE, PlatformCapability.GUI_RENDERING,
                    PlatformCapability.TEXT_MEASUREMENT, PlatformCapability.KEYBOARD_INPUT,
                    PlatformCapability.POINTER_INPUT));

            @Override public PlatformDescriptor platformDescriptor() { return descriptor; }
            @Override public String loaderName() { return "fabric"; }
            @Override public String coreVersion() { return "0.1.0"; }
            @Override public String minecraftVersion() { return "1.19.4"; }
            @Override public String brandSuffix() { return ",fabric"; }
            @Override public String modVersion(String id) {
                if (id == null || id.trim().isEmpty()) return "?";
                return FabricLoader.getInstance().getModContainer(id)
                    .map(container -> container.getMetadata().getVersion().getFriendlyString()).orElse("?");
            }
            @Override public int installedModCount() { return FabricLoader.getInstance().getAllMods().size(); }
        });
    }
}
