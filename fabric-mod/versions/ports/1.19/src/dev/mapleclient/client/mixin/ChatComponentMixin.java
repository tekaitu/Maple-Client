package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.gui.Font;
import dev.mapleclient.client.compat.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Chat tools: hidden words, stacked repeats, message times, a longer history and the slide. Nick Hider: the player's name in the lines shown. */
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
    @Shadow @Final private List<GuiMessage<Component>> allMessages;
    @Shadow @Final private List<GuiMessage<FormattedCharSequence>> trimmedMessages;
    @Shadow private int chatScrollbarPos;
    @Shadow public abstract void addMessage(Component message);
    /** How many lines the newest message has; a line does not say itself where a message ends. */
    @Unique private int maple$lines;
    @Unique private boolean maple$adding, maple$repeated;
    @Unique private Component maple$newest;

    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;)V",
        at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$onMessage(Component message, CallbackInfo ci) {
        if (maple$adding) return;
        if (PvpHooks.chatHides(message)) {
            ci.cancel();
            return;
        }
        int times = PvpHooks.chatTimes(message, !allMessages.isEmpty() && allMessages.get(0).getMessage() == maple$newest);
        maple$repeated = times > 1;
        if (maple$repeated) maple$removeNewest();
        Component shown = maple$newest = PvpHooks.chatMessage(message, times);
        if (shown == message) return;
        ci.cancel();
        maple$adding = true;
        try { addMessage(shown); } finally { maple$adding = false; }
    }

    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;)V", at = @At("TAIL"), require = 0)
    private void maple$slide(Component message, CallbackInfo ci) {
        // A repeat only changes its count, and a chat that was scrolled up stays where it is.
        if (maple$repeated || chatScrollbarPos > 0) return;
        PvpHooks.chatArrived(maple$lines);
    }

    @Inject(method = "render", at = @At("HEAD"), require = 0)
    private void maple$moveDown(com.mojang.blaze3d.vertex.PoseStack maplePose, int tick, CallbackInfo ci) { GuiGraphics graphics = GuiGraphics.of(maplePose);
        graphics.pose().pushPose();
        graphics.pose().translate(0, PvpHooks.chatSlide(), 0);
    }

    @Inject(method = "render", at = @At("RETURN"), require = 0)
    private void maple$moveBack(com.mojang.blaze3d.vertex.PoseStack maplePose, int tick, CallbackInfo ci) { GuiGraphics graphics = GuiGraphics.of(maplePose);
        graphics.pose().popPose();
    }

    /** Takes the newest message out, with all of its lines. They are listed from the bottom up. */
    @Unique private void maple$removeNewest() {
        allMessages.remove(0);
        int lines = Math.min(maple$lines, trimmedMessages.size());
        trimmedMessages.subList(0, lines).clear();
        chatScrollbarPos = Math.max(0, chatScrollbarPos - lines);
    }

    @ModifyArg(method = "addMessage(Lnet/minecraft/network/chat/Component;IIZ)V", index = 0, require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ComponentRenderUtils;wrapComponents(Lnet/minecraft/network/chat/FormattedText;ILnet/minecraft/client/gui/Font;)Ljava/util/List;"))
    private FormattedText maple$hideName(FormattedText message) { return message instanceof Component text ? PvpHooks.hideNameInChat(text) : message; }

    @ModifyConstant(method = "addMessage(Lnet/minecraft/network/chat/Component;IIZ)V", constant = @Constant(intValue = 100), require = 0)
    private int maple$history(int vanilla) { return PvpHooks.chatHistory(vanilla); }

    @ModifyVariable(method = "addMessage(Lnet/minecraft/network/chat/Component;IIZ)V", at = @At("STORE"), require = 0)
    private List<FormattedCharSequence> maple$count(List<FormattedCharSequence> lines) {
        maple$lines = lines.size();
        return lines;
    }
}
