package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.hud.LegacyHud;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.InGameHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the Maple widgets over the game's HUD, and clears the stage while they are being arranged. */
@Mixin(InGameHud.class)
public abstract class InGameHudMixin {
    @Inject(method = "render(F)V", at = @At("HEAD"), cancellable = true)
    private void maple$hideWhileEditing(float tickDelta, CallbackInfo ci) {
        if (!LegacyHud.editorOpen()) return;
        // The game switches to 2D drawing in here, and the screen drawn next relies on it.
        MinecraftClient.getInstance().gameRenderer.setupHudMatrixMode();
        ci.cancel();
    }

    @Inject(method = "render(F)V", at = @At("TAIL"))
    private void maple$renderWidgets(float tickDelta, CallbackInfo ci) { LegacyHud.render(); }
}
