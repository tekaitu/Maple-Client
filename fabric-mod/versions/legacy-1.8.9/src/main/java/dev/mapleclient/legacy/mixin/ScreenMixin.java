package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Chat tools: a click on a message's time copies the message. */
@Mixin(Screen.class)
public abstract class ScreenMixin {
    @Inject(method = "handleTextClick(Lnet/minecraft/text/Text;)Z", at = @At("HEAD"), cancellable = true)
    private void maple$copy(Text clicked, CallbackInfoReturnable<Boolean> cir) {
        String text = LegacyMods.copied(clicked);
        if (text == null) return;
        Screen.setClipboard(text);
        cir.setReturnValue(true);
    }
}
