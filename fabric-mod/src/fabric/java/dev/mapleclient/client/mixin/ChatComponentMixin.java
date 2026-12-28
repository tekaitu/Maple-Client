package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.GuiMessageTag;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Chat tools: hidden words, stacked repeats, message times and a longer history. Nick Hider: the player's name in the lines shown. */
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
    @Shadow @Final private List<GuiMessage> allMessages;
    @Shadow @Final private List<GuiMessage.Line> trimmedMessages;
    @Shadow private int chatScrollbarPos;
    @Shadow public abstract void addMessage(Component message, MessageSignature signature, GuiMessageTag tag);
    @Unique private boolean maple$adding;
    @Unique private Component maple$newest;

    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V",
        at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$onMessage(Component message, MessageSignature signature, GuiMessageTag tag, CallbackInfo ci) {
        if (maple$adding) return;
        if (PvpHooks.chatHides(message)) {
            ci.cancel();
            return;
        }
        int times = PvpHooks.chatTimes(message, !allMessages.isEmpty() && allMessages.get(0).content() == maple$newest);
        if (times > 1) maple$removeNewest();
        Component shown = maple$newest = PvpHooks.chatMessage(message, times);
        if (shown == message) return;
        ci.cancel();
        maple$adding = true;
        try { addMessage(shown, signature, tag); } finally { maple$adding = false; }
    }

    /** Takes the newest message out, with all of its lines. They are listed from the bottom up, so its last line comes first. */
    @Unique private void maple$removeNewest() {
        allMessages.remove(0);
        int lines = 0;
        while (!trimmedMessages.isEmpty() && (lines == 0 || !trimmedMessages.get(0).endOfEntry())) {
            trimmedMessages.remove(0);
            lines++;
        }
        chatScrollbarPos = Math.max(0, chatScrollbarPos - lines);
    }

    @ModifyVariable(method = "addMessageToDisplayQueue", at = @At("HEAD"), argsOnly = true, require = 0)
    private GuiMessage maple$hideName(GuiMessage message) { return PvpHooks.hideNameInChat(message); }

    @ModifyConstant(method = {"addMessageToDisplayQueue", "addMessageToQueue"}, constant = @Constant(intValue = 100), require = 0)
    private int maple$history(int vanilla) { return PvpHooks.chatHistory(vanilla); }
}
