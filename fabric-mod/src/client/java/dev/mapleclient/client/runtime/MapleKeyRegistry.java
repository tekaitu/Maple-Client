package dev.mapleclient.client.runtime;

import com.mojang.blaze3d.platform.InputConstants;
import dev.mapleclient.core.runtime.HookId;
import dev.mapleclient.core.runtime.HookRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Loader-independent key binding and category registry.
 *
 * <p>Replaces Fabric API's {@code KeyBindingHelper} and {@code ClientTickEvents} for Maple's own keys.
 * {@link #registerCategory(Identifier)} adds custom categories directly to vanilla {@code KeyMapping.Category.SORT_ORDER}
 * so the Controls screen displays and sorts them cleanly without Fabric API. {@link #appendTo(KeyMapping[])} appends
 * registered mappings directly onto {@code Options.keyMappings} before {@code Options.load()} parses {@code options.txt}.
 */
public final class MapleKeyRegistry {
    private static final Logger LOG = LoggerFactory.getLogger("Maple Client");
    private static final Map<Identifier, KeyMapping.Category> CATEGORIES = new LinkedHashMap<>();
    private static final Map<String, KeyMapping> MAPPINGS = new LinkedHashMap<>();
    private static final List<Consumer<Minecraft>> TICK_LISTENERS = new ArrayList<>();

    private MapleKeyRegistry() { }

    /**
     * Registers a custom {@link KeyMapping.Category} in vanilla Minecraft's {@code SORT_ORDER} once per identifier.
     * Safe if called repeatedly for the same id or if another mod already registered it.
     */
    public static KeyMapping.Category registerCategory(Identifier id) {
        if (id == null) return KeyMapping.Category.MISC;
        KeyMapping.Category cached = CATEGORIES.get(id);
        if (cached != null) return cached;
        KeyMapping.Category category;
        try {
            category = KeyMapping.Category.register(id);
        } catch (IllegalArgumentException alreadyRegistered) {
            category = new KeyMapping.Category(id);
        }
        CATEGORIES.put(id, category);
        return category;
    }

    /** Registers a Maple {@link KeyMapping}, deduplicating by translation key. */
    public static KeyMapping register(KeyMapping mapping) {
        if (mapping == null) return null;
        String name = mapping.getName();
        KeyMapping existing = MAPPINGS.get(name);
        if (existing != null) return existing;
        MAPPINGS.put(name, mapping);
        return mapping;
    }

    /** Maple's registered keys, in the order they were added. */
    public static List<KeyMapping> mappings() { return new ArrayList<>(MAPPINGS.values()); }

    /** Registers a listener invoked at the end of every client tick. */
    public static void onClientTick(Consumer<Minecraft> listener) {
        if (listener != null && !TICK_LISTENERS.contains(listener)) {
            TICK_LISTENERS.add(listener);
        }
    }

    /** Clears all registered keys and tick listeners (for clean restarts/tests). */
    public static void reset() {
        MAPPINGS.clear();
        TICK_LISTENERS.clear();
    }

    /**
     * Returns a copy of {@code existing} with any missing Maple key mappings appended.
     * Safe to call multiple times: mappings already present by name are never duplicated.
     */
    public static KeyMapping[] appendTo(KeyMapping[] existing) {
        if (MAPPINGS.isEmpty()) return existing;
        List<KeyMapping> merged = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (existing != null) {
            for (KeyMapping km : existing) {
                if (km == null) continue;
                merged.add(km);
                seen.add(km.getName());
            }
        }
        boolean changed = false;
        for (KeyMapping km : MAPPINGS.values()) {
            if (seen.add(km.getName())) {
                merged.add(km);
                changed = true;
            }
        }
        if (!changed) return existing;
        return merged.toArray(new KeyMapping[0]);
    }

    /**
     * Ensures Maple keys are attached to {@code mc.options} when {@code Options.load()} already ran before bootstrap,
     * applying only their saved {@code key_*} entries from {@code options.txt} without re-triggering a full options reload.
     */
    public static void attachIfNeeded(Minecraft mc) {
        if (mc == null || mc.options == null || MAPPINGS.isEmpty()) return;
        KeyMapping[] current = mc.options.keyMappings;
        Set<String> existingNames = new LinkedHashSet<>();
        if (current != null) {
            for (KeyMapping km : current) {
                if (km != null) existingNames.add(km.getName());
            }
        }
        KeyMapping[] updated = appendTo(current);
        if (updated == current) return;

        Map<String, KeyMapping> newlyAdded = new LinkedHashMap<>();
        for (KeyMapping km : MAPPINGS.values()) {
            if (!existingNames.contains(km.getName())) {
                newlyAdded.put("key_" + km.getName(), km);
            }
        }
        if (!(mc.options instanceof MapleOptionsAccess optionsAccess)) {
            if (HookRegistry.recordSkipped(HookId.KEY_REGISTRY, "OptionsMixin not applied")) {
                LOG.warn("OptionsMixin was not applied; Maple key mappings could not be attached to Options.keyMappings.");
            }
            return;
        }
        optionsAccess.maple$setKeyMappings(updated);
        HookRegistry.recordRan(HookId.KEY_REGISTRY);
        applySavedBindings(mc.gameDirectory == null ? null : mc.gameDirectory.toPath().resolve("options.txt"), newlyAdded);
        KeyMapping.resetMapping();
    }

    private static void applySavedBindings(Path optionsFile, Map<String, KeyMapping> targets) {
        if (optionsFile == null || targets.isEmpty() || !Files.isRegularFile(optionsFile)) return;
        try {
            for (String line : Files.readAllLines(optionsFile, StandardCharsets.UTF_8)) {
                int sep = line.indexOf(':');
                if (sep <= 0) continue;
                String optKey = line.substring(0, sep);
                KeyMapping mapping = targets.get(optKey);
                if (mapping == null) continue;
                String value = line.substring(sep + 1).trim();
                try {
                    mapping.setKey(InputConstants.getKey(value));
                } catch (IllegalArgumentException invalidKey) {
                    LOG.warn("Ignoring invalid saved keybind '{}' for {}", value, mapping.getName());
                }
            }
        } catch (IOException e) {
            LOG.warn("Could not read saved Maple keybinds from {}", optionsFile, e);
        }
    }

    /** Runs all registered tick listeners (called by {@link MapleHooks#onClientTick(Minecraft)}). */
    static void tickAll(Minecraft mc) {
        for (int i = 0; i < TICK_LISTENERS.size(); i++) {
            TICK_LISTENERS.get(i).accept(mc);
        }
    }
}
