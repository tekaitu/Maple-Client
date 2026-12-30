package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.util.ScreenshotUtils;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.function.Consumer;

/** Screenshot Tools: the message of a saved screenshot, which the game passes on once the file is written. */
@Mixin(ScreenshotUtils.class)
public abstract class ScreenshotUtilsMixin {
    @ModifyVariable(method = "saveScreenshot(Ljava/io/File;Ljava/lang/String;IILnet/minecraft/client/gl/Framebuffer;Ljava/util/function/Consumer;)V", at = @At("HEAD"), argsOnly = true)
    private static Consumer<Text> maple$saved(Consumer<Text> chat) { return message -> chat.accept(LegacyMods.screenshotSaved(message)); }
}
