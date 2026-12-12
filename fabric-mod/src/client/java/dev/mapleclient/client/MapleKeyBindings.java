package dev.mapleclient.client;


import dev.mapleclient.core.input.Keys;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.InputConstants;

/** Right Shift opens/closes Maple in gameplay and vanilla navigation screens, never while typing. */
final class MapleKeyBindings {
    private MapleKeyBindings(){}
    static void register(){
        KeyMapping key=KeyBindingHelper.registerKeyBinding(new KeyMapping("key.maple.open_gui",InputConstants.Type.KEYSYM,Keys.RIGHT_SHIFT,new KeyMapping.Category(Identifier.fromNamespaceAndPath("maple_core","general"))));
        ClientTickEvents.END_CLIENT_TICK.register(client->{while(key.consumeClick()){
            // In gameplay and vanilla navigation screens Right Shift opens the mod menu. Inside Maple screens MapleScreen closes itself.
            if(client.screen==null||client.screen instanceof TitleScreen||client.screen instanceof PauseScreen){client.setScreen(new MapleMenuScreen(client.screen));}
        }});
    }
}
