package dev.mapleclient.client;

import dev.mapleclient.client.runtime.MapleClientBootstrap;
import net.fabricmc.api.ClientModInitializer;

/**
 * Minimal Fabric compatibility shim.
 *
 * <p>Uses Fabric Loader strictly as an entrypoint and delegates all initialization, modules, UI, services,
 * and runtime hooks into the loader-independent Maple Core runtime. Does not require Fabric API.
 */
public final class MapleFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        MapleClientBootstrap.start(FabricRuntimeEnv.INSTANCE, MapleKeyBindings::register);
    }
}
