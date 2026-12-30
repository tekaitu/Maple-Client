package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.mapleclient.client.compat.PlainTextArea;
import net.minecraft.client.gui.components.AbstractScrollWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No frame around {@link PlainTextArea}; before 1.20 only the game's own class could decide that. */
@Mixin(AbstractScrollWidget.class)
public abstract class PlainTextAreaFrameMixin {
    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$noFrame(PoseStack pose, CallbackInfo ci) { if ((Object) this instanceof PlainTextArea) ci.cancel(); }
}
