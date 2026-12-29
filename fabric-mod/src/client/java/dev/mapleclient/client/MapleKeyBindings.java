package dev.mapleclient.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.mapleclient.client.runtime.MapleKeyRegistry;
import dev.mapleclient.core.input.Keys;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.resources.Identifier;

/** Right Shift opens/closes Maple in gameplay and vanilla navigation screens, never while typing. */
final class MapleKeyBindings {
    private MapleKeyBindings() { }

    static void register() {
        KeyMapping key = MapleKeyRegistry.register(new KeyMapping(
            "key.maple.open_gui",
            InputConstants.Type.KEYSYM,
            Keys.RIGHT_SHIFT,
            MapleKeyRegistry.registerCategory(Identifier.fromNamespaceAndPath("maple_core", "general"))
        ));
        KeyMapping edit = MapleKeyRegistry.register(new KeyMapping("key.maple.hud_editor", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), key.getCategory()));
        MapleKeyRegistry.onClientTick(client -> {
            while (key.consumeClick()) {
                // In gameplay and vanilla navigation screens Right Shift opens the mod menu. Inside Maple screens MapleScreen closes itself.
                if (client.screen == null || client.screen instanceof TitleScreen || client.screen instanceof PauseScreen) {
                    client.setScreen(MapleMenus.mods(client.screen));
                }
            }
            while (edit.consumeClick()) if (client.screen == null) client.setScreen(new HudEditorScreen(null));
        });
    }
}
