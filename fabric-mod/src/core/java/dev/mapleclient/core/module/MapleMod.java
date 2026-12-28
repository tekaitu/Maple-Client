package dev.mapleclient.core.module;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.settings.SettingPreview;

import java.util.Collections;
import java.util.List;

/**
 * A self-contained feature contribution: its identity, whether it is on, and its options. Nothing here depends on a Minecraft
 * version; anything that needs the game goes through {@link ModContext}. Lifecycle hooks are optional.
 */
public interface MapleMod {
    String id();
    String name();
    String description();
    ModCategory category();

    /** Index into the Maple icon sheet (see {@code Icons}). Defaults to the category's icon; modules override it with their own. */
    default int icon() { return category().glyph; }

    /** AVAILABLE modules work in game; PLANNED ones are catalogue entries that can never be switched on. */
    default ModStatus status() { return ModStatus.AVAILABLE; }
    default boolean available() { return status() == ModStatus.AVAILABLE; }
    /** True when the module provides core Maple identity/branding and cannot be disabled by users. */
    default boolean isCoreProtected() { return false; }
    /** True when the module is an internal/technical utility that should not appear in user-facing Mod Manager lists. */
    default boolean isInternalOnly() { return false; }
    /** "Planned" or "On hold": what the menu shows instead of a switch while the module is not available. */
    default String statusLabel() { return status().label; }

    /** Optional one-line note shown with the module, for example who provides a platform feature. */
    default String note() { return ""; }
    default boolean defaultEnabled() { return false; }
    default boolean favorite(MapleConfig config) { return config.getBoolean("favorite." + id(), false); }
    default boolean enabled(MapleConfig config) { return available() && (isCoreProtected() || config.getBoolean(MapleConfig.key("enabled.", id()), defaultEnabled())); }

    /** Switches the module and runs its lifecycle hook (when the registry has a bound {@link ModContext}). */
    default void setEnabled(MapleConfig config, boolean enabled) {
        if (!available()) return;
        if (isCoreProtected() && !enabled) return;
        boolean wasEnabled = enabled(config);
        if (wasEnabled == enabled) return;
        config.put(MapleConfig.key("enabled.", id()), Boolean.toString(enabled));
        if (!ModRegistry.isBound()) return;
        if (enabled) onEnable(ModRegistry.context()); else onDisable(ModRegistry.context());
    }

    default void setFavorite(MapleConfig config, boolean favorite) { config.put("favorite." + id(), Boolean.toString(favorite)); }
    default void onEnable(ModContext context) { }
    default void onDisable(ModContext context) { }

    /** The options this feature exposes; each feature has its own list and its own settings page. */
    default List<Setting> settings() { return Collections.emptyList(); }
    default boolean hasSettings() { return !settings().isEmpty(); }

    /** How {@code choice} of the choice option {@code setting} will look, for its dropdown; null when it has no preview and the dropdown shows its name. */
    default SettingPreview preview(Setting setting, String choice) { return null; }
}
