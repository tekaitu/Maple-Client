package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.ScreenshotHook;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Screenshot Tools: clicks on the buttons behind a screenshot's message. */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {
    @Inject(method = "handleComponentClicked", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$screenshotButton(Style style, boolean insert, CallbackInfoReturnable<Boolean> cir) { if (ScreenshotHook.clicked(style)) cir.setReturnValue(true); }
}
