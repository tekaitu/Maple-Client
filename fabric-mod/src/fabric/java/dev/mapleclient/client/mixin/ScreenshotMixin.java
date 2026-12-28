package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import dev.mapleclient.client.mod.ScreenshotHook;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.io.File;
import java.util.function.Consumer;

/** Screenshot Tools: the message of a saved screenshot. The method is the lambda that writes the file; its second message is about a failure. */
@Mixin(Screenshot.class)
public abstract class ScreenshotMixin {
    @Redirect(method = "method_22691", at = @At(value = "INVOKE", target = "Ljava/util/function/Consumer;accept(Ljava/lang/Object;)V", ordinal = 0, remap = false), require = 0)
    private static void maple$saved(Consumer<Object> chat, Object message, NativeImage image, File file, Consumer<Component> same) {
        chat.accept(ScreenshotHook.saved(file, (Component) message));
    }
}
