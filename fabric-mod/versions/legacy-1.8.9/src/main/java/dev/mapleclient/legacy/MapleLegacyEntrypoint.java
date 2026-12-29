package dev.mapleclient.legacy;

import dev.mapleclient.compat.PlatformCapability;
import dev.mapleclient.compat.PlatformDescriptor;
import dev.mapleclient.core.runtime.RuntimeEnvironment;
import dev.mapleclient.legacy.hud.LegacyHud;
import dev.mapleclient.legacy.ui.LegacyPictures;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;
import java.util.EnumSet;

/** Thin Legacy Fabric bootstrap; shared feature decisions remain in the Java 8 Maple Core. */
public final class MapleLegacyEntrypoint implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        RuntimeEnvironment.bind(new LegacyRuntimeEnvironment());
        LegacyPictures.prepare();
        LegacyHud.register();
    }

    private static final class LegacyRuntimeEnvironment implements RuntimeEnvironment.Provider {
        private final PlatformDescriptor descriptor = new PlatformDescriptor(
            "1.8.9", "legacy-fabric", RuntimeEnvironment.javaMajorVersion(),
            EnumSet.of(PlatformCapability.SCREEN_LIFECYCLE, PlatformCapability.GUI_RENDERING,
                PlatformCapability.TEXT_MEASUREMENT, PlatformCapability.KEYBOARD_INPUT,
                PlatformCapability.POINTER_INPUT, PlatformCapability.TEXT_INPUT, PlatformCapability.CLIPBOARD,
                PlatformCapability.HUD_RENDERING, PlatformCapability.MAPLE_HUD_EDITOR,
                PlatformCapability.MAPLE_MODULE_SETTINGS));

        @Override public PlatformDescriptor platformDescriptor() { return descriptor; }
        @Override public String loaderName() { return "legacy-fabric"; }
        @Override public String coreVersion() { return "0.1.0"; }
        @Override public String minecraftVersion() { return "1.8.9"; }
        @Override public String brandSuffix() { return ",legacy-fabric"; }
        @Override public String modVersion(String id) {
            if (id == null || id.trim().isEmpty()) return "?";
            return FabricLoader.getInstance().getModContainer(id)
                .map(container -> container.getMetadata().getVersion().getFriendlyString()).orElse("?");
        }
        @Override public Path gameDirectory() { return FabricLoader.getInstance().getGameDir(); }
        @Override public int installedModCount() {
            return FabricLoader.getInstance().getAllMods().size();
        }
    }
}
