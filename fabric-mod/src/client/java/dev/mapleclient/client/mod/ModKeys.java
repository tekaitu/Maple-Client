package dev.mapleclient.client.mod;

import com.mojang.blaze3d.platform.InputConstants;
import dev.mapleclient.client.runtime.MapleKeyRegistry;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * An optional "toggle" key for every module that works in game, created from the registry so new modules get one automatically.
 * The keys are ordinary Minecraft key mappings (unbound by default): they also appear in vanilla Controls and are saved in options.txt.
 * Add a "key.maple.toggle.<id>" entry to the language file so vanilla Controls shows a readable name.
 */
public final class ModKeys {
    static final KeyMapping.Category CATEGORY = MapleKeyRegistry.registerCategory(Identifier.fromNamespaceAndPath("maple_core", "modules"));
    private static final Map<String, KeyMapping> KEYS = new LinkedHashMap<>();

    private ModKeys() { }

    /** Call once at client start, after every module is registered. */
    public static void registerAll() {
        for (MapleMod mod : ModRegistry.all()) {
            if (!mod.available()) continue;
            KEYS.put(mod.id(), MapleKeyRegistry.register(
                new KeyMapping("key.maple.toggle." + mod.id(), InputConstants.Type.KEYSYM, Keys.UNKNOWN, CATEGORY)
            ));
        }
        MapleKeyRegistry.onClientTick(client -> {
            MapleConfig cfg = MapleConfig.get(client.gameDirectory.toPath());
            for (Map.Entry<String, KeyMapping> e : KEYS.entrySet()) {
                while (e.getValue().consumeClick()) {
                    if (client.screen == null) {
                        ModRegistry.find(e.getKey()).ifPresent(m -> dev.mapleclient.core.hud.HudLayout.switchMod(m, !m.enabled(cfg), cfg, ClientModContext.INSTANCE));
                    }
                }
            }
        });
    }

    public static boolean supported(String modId) { return KEYS.containsKey(modId); }

    /** The key's name for display, or "None". */
    public static String label(String modId) {
        KeyMapping key = KEYS.get(modId);
        if (key == null || key.isUnbound()) return "None";
        return key.getTranslatedKeyMessage().getString();
    }

    /** Binds a GLFW key code, or clears the binding when the code is negative. Saved to options.txt straight away. */
    public static void bind(String modId, int glfwKey) {
        KeyMapping key = KEYS.get(modId);
        if (key == null) return;
        Minecraft mc = Minecraft.getInstance();
        key.setKey(glfwKey < 0 ? InputConstants.UNKNOWN : InputConstants.Type.KEYSYM.getOrCreate(glfwKey));
        KeyMapping.resetMapping();
        mc.options.save();
    }
}
