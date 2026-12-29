package dev.mapleclient.core.runtime;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Every integration point where Maple attaches to the Minecraft client runtime, whether through
 * Fabric Mixins or the standalone Vanilla ASM agent.
 */
public enum HookId {
    TICK("client tick", false),
    SHUTDOWN("client shutdown", false),
    HUD_RENDER("HUD overlay", false),
    SCREEN_INIT("screen init", false),
    SCREEN_RENDER("screen tooltip overlay", false),
    KEY_REGISTRY("key bindings", false),
    CLIENT_BRAND("client brand", false),
    ZOOM_FOV("field of view (Zoom)", true, "zoom"),
    CROSSHAIR("crosshair", true, "crosshair"),
    LOW_FIRE("low fire", false, "low_fire"),
    HITBOXES("entity hitboxes", false, "hitboxes"),
    HIT_COLOR_CAPTURE("armor hit-color capture", false, "hit_color"),
    HIT_COLOR_APPLY("armor hit-color tint", false, "hit_color"),
    NAMETAG_TEXT("player nametag", false, "nametag"),
    AVATAR_LAYER("player cosmetics layer", false, "cosmetics"),
    TAB_OVERLAY("tab list badge", false),
    SERVER_LIST_ACCESS("star, banner and flag in the server list", false);

    private final String label;
    private final boolean expectInWorld;
    private final List<String> moduleIds;

    HookId(String label, boolean expectInWorld, String... moduleIds) {
        this.label = label;
        this.expectInWorld = expectInWorld;
        this.moduleIds = moduleIds == null || moduleIds.length == 0
            ? Collections.<String>emptyList()
            : Collections.unmodifiableList(Arrays.asList(moduleIds));
    }

    public String label() { return label; }

    /** True when this hook is expected to execute regularly while inside a world (used for passive health checks). */
    public boolean expectInWorld() { return expectInWorld; }

    /** Maple module IDs that rely on this hook (empty for core/UI chrome hooks). */
    public List<String> moduleIds() { return moduleIds; }
}
