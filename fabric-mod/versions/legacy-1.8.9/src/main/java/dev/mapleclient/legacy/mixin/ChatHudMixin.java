package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Chat tools: message times and a longer history. */
@Mixin(ChatHud.class)
public abstract class ChatHudMixin {
    // Only here: messages with an id are the game's own, such as name suggestions, which it replaces.
    @ModifyArg(method = "addMessage(Lnet/minecraft/text/Text;)V", index = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/hud/ChatHud;addMessage(Lnet/minecraft/text/Text;I)V"))
    private Text maple$stamp(Text message) { return LegacyMods.chatMessage(message); }

    @ModifyConstant(method = "addMessage(Lnet/minecraft/text/Text;IIZ)V", constant = @Constant(intValue = 100), require = 2)
    private int maple$history(int vanilla) { return LegacyMods.chatHistory(vanilla); }
}
