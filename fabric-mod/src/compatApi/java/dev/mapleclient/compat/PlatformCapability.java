package dev.mapleclient.compat;

/** Capabilities an adapter has actually implemented for its Minecraft runtime. */
public enum PlatformCapability {
    SCREEN_LIFECYCLE,
    GUI_RENDERING,
    TEXT_MEASUREMENT,
    KEYBOARD_INPUT,
    POINTER_INPUT,
    TEXT_INPUT,
    CLIPBOARD,
    RESOURCE_RELOAD,
    PLAYER_PREVIEW,
    HUD_RENDERING,
    WORLD_LIFECYCLE,
    SERVER_LIFECYCLE,
    NATIVE_UI,
    MAPLE_MODULE_SETTINGS,
    MAPLE_COSMETICS,
    MAPLE_SOCIAL,
    MAPLE_HUD_EDITOR
}
