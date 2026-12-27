package dev.mapleclient.core.runtime;

import dev.mapleclient.compat.PlatformCapability;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RuntimeContractsTest {
    @BeforeEach
    void reset() {
        RuntimeEnvironment.resetForTest();
        HookRegistry.resetForTest();
    }

    @Test
    void runtimeEnvironmentFallsBackSafelyWhenUnbound() {
        assertEquals("unknown", RuntimeEnvironment.loaderName());
        assertEquals("1.2.0", RuntimeEnvironment.coreVersion());
        assertEquals("MapleClient:v1.2.0", RuntimeEnvironment.clientBrand());
        assertEquals("?", RuntimeEnvironment.modVersion("fabric-api"));
        assertEquals(0, RuntimeEnvironment.installedModCount());
        assertFalse(RuntimeEnvironment.isFabric());
        assertFalse(RuntimeEnvironment.isVanilla());
        assertEquals("unknown", RuntimeEnvironment.platformDescriptor().loaderId());
        assertTrue(RuntimeEnvironment.platformDescriptor().capabilities().isEmpty());
    }

    @Test
    void runtimeEnvironmentSanitizesPlaceholderVersionAndFormatsBrand() {
        RuntimeEnvironment.bind(new RuntimeEnvironment.Provider() {
            @Override public String loaderName() { return "fabric"; }
            @Override public String coreVersion() { return "${version}"; }
            @Override public String minecraftVersion() { return "1.21.11"; }
            @Override public String brandSuffix() { return ",fabric"; }
            @Override public String modVersion(String id) { return "minecraft".equals(id) ? "1.21.11" : "?"; }
            @Override public int installedModCount() { return 5; }
        });
        assertTrue(RuntimeEnvironment.isFabric());
        assertFalse(RuntimeEnvironment.isVanilla());
        assertEquals("1.2.0", RuntimeEnvironment.coreVersion());
        assertEquals("MapleClient:v1.2.0,fabric", RuntimeEnvironment.clientBrand());
        assertEquals("1.21.11", RuntimeEnvironment.modVersion("minecraft"));
        assertEquals(5, RuntimeEnvironment.installedModCount());
        assertEquals("fabric", RuntimeEnvironment.platformDescriptor().loaderId());
        assertEquals("1.21.11 · Fabric", RuntimeEnvironment.platformDescriptor().dashboardLabel());
        assertFalse(RuntimeEnvironment.platformDescriptor().supports(PlatformCapability.SCREEN_LIFECYCLE),
            "adapters must not gain capabilities implicitly");
    }

    @Test
    void hookRegistryTripsCircuitBreakerOnceAndMarksModuleUnavailable() {
        assertTrue(HookRegistry.isAvailable(HookId.CROSSHAIR));
        assertTrue(HookRegistry.isModuleAvailable("crosshair"));

        assertTrue(HookRegistry.recordFailure(HookId.CROSSHAIR, new IllegalStateException("boom")));
        assertFalse(HookRegistry.recordFailure(HookId.CROSSHAIR, new IllegalStateException("second")));
        assertFalse(HookRegistry.isAvailable(HookId.CROSSHAIR));
        assertFalse(HookRegistry.isModuleAvailable("crosshair"));
        assertEquals(HookRegistry.State.FAILED_RUNTIME, HookRegistry.status(HookId.CROSSHAIR).state());
        assertTrue(HookRegistry.status(HookId.CROSSHAIR).detail().contains("boom"));
        assertTrue(HookRegistry.missingExpectedInWorldHooks().contains(HookId.CROSSHAIR));
    }

    @Test
    void hookRegistryTracksSkippedAndRunningHooks() {
        HookRegistry.recordRan(HookId.ZOOM_FOV);
        HookRegistry.recordRan(HookId.CROSSHAIR);
        assertTrue(HookRegistry.hasRun(HookId.ZOOM_FOV));
        assertTrue(HookRegistry.missingExpectedInWorldHooks().isEmpty());

        assertTrue(HookRegistry.recordSkipped(HookId.LOW_FIRE, "signature changed"));
        assertFalse(HookRegistry.isAvailable(HookId.LOW_FIRE));
        assertFalse(HookRegistry.isModuleAvailable("low_fire"));
    }
}
