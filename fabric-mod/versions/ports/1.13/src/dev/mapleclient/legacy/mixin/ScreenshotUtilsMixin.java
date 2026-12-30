package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.util.ScreenshotUtils;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.File;

/** Screenshot Tools: the message of a saved screenshot. */
@Mixin(ScreenshotUtils.class)
public abstract class ScreenshotUtilsMixin {
    @Inject(method = "saveScreenshot(Ljava/io/File;Ljava/lang/String;IILnet/minecraft/client/gl/Framebuffer;)Lnet/minecraft/text/Text;", at = @At("RETURN"), cancellable = true)
    private static void maple$saved(File folder, String name, int width, int height, Framebuffer picture, CallbackInfoReturnable<Text> cir) {
        cir.setReturnValue(LegacyMods.screenshotSaved(cir.getReturnValue()));
    }
}
