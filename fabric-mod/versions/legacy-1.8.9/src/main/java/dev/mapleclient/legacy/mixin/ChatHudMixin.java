package dev.mapleclient.legacy.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ChatHudLine;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Chat tools: hidden words, stacked repeats, message times, a longer history and the slide. Nick Hider: the player's name in the lines shown. */
@Mixin(ChatHud.class)
public abstract class ChatHudMixin {
    @Shadow @Final private List<ChatHudLine> messages;
    @Shadow @Final private List<ChatHudLine> visibleMessages;
    @Shadow private int scrolledLines;
    @Shadow public abstract void addMessage(Text message, int id);
    @Unique private Text maple$newest;
    @Unique private int maple$newestLines;

    // Only here: messages with an id are the game's own, such as name suggestions, which it replaces.
    @Inject(method = "addMessage(Lnet/minecraft/text/Text;)V", at = @At("HEAD"), cancellable = true)
    private void maple$onMessage(Text message, CallbackInfo ci) {
        ci.cancel();
        if (LegacyMods.chatHides(message)) return;
        int times = LegacyMods.chatTimes(message, !messages.isEmpty() && messages.get(0).getText() == maple$newest);
        if (times > 1) maple$removeNewest();
        maple$newest = LegacyMods.chatMessage(message, times);
        addMessage(maple$newest, 0);
        // A repeat only changes its count, and a chat that was scrolled up stays where it is.
        if (times == 1 && scrolledLines == 0) LegacyMods.chatArrived(maple$newestLines);
    }

    @Inject(method = "render(I)V", at = @At("HEAD"))
    private void maple$moveDown(int tick, CallbackInfo ci) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(0f, LegacyMods.chatSlide(), 0f);
    }

    @Inject(method = "render(I)V", at = @At("RETURN"))
    private void maple$moveBack(int tick, CallbackInfo ci) { GlStateManager.popMatrix(); }

    /** Takes the newest message out, with all of its lines. */
    @Unique private void maple$removeNewest() {
        messages.remove(0);
        int lines = Math.min(maple$newestLines, visibleMessages.size());
        visibleMessages.subList(0, lines).clear();
        scrolledLines = Math.max(0, scrolledLines - lines);
    }

    @Inject(method = "addMessage(Lnet/minecraft/text/Text;IIZ)V", at = @At("HEAD"))
    private void maple$startLines(Text message, int id, int tick, boolean again, CallbackInfo ci) { maple$newestLines = 0; }

    @Inject(method = "addMessage(Lnet/minecraft/text/Text;IIZ)V", at = @At(value = "INVOKE", target = "Ljava/util/List;add(ILjava/lang/Object;)V", ordinal = 0))
    private void maple$countLine(Text message, int id, int tick, boolean again, CallbackInfo ci) { maple$newestLines++; }

    @ModifyArg(method = "addMessage(Lnet/minecraft/text/Text;IIZ)V", index = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/util/Texts;wrapLines(Lnet/minecraft/text/Text;ILnet/minecraft/client/font/TextRenderer;ZZ)Ljava/util/List;"))
    private Text maple$hideName(Text message) { return LegacyMods.hideNameInChat(message); }

    @ModifyConstant(method = "addMessage(Lnet/minecraft/text/Text;IIZ)V", constant = @Constant(intValue = 100), require = 2)
    private int maple$history(int vanilla) { return LegacyMods.chatHistory(vanilla); }
}
