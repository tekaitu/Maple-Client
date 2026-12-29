package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.hud.LegacyHud;
import dev.mapleclient.legacy.mod.LegacyBorderless;
import dev.mapleclient.legacy.mod.LegacyMods;
import dev.mapleclient.legacy.ui.LegacyScene;
import dev.mapleclient.legacy.ui.MapleLegacyTitleScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.LWJGLException;
import org.lwjgl.opengl.Display;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Maple's per-tick work: keys and hit tracking. Also Held Keys, Background FPS and Borderless Fullscreen. */
@Mixin(MinecraftClient.class)
public abstract class MinecraftClientMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void maple$tick(CallbackInfo ci) {
        LegacyHud.tick((MinecraftClient) (Object) this);
        if (((MinecraftClient) (Object) this).world != null) LegacyScene.release();
        if (fullscreen && LegacyBorderless.active() != LegacyMods.borderless()) {
            // The mod was switched while the game was in fullscreen.
            toggleFullscreen();
            toggleFullscreen();
        }
    }

    /** The game has chosen by now: with no menu and no world it is going to its title screen. */
    @ModifyVariable(method = "setScreen", argsOnly = true, at = @At(value = "JUMP", opcode = Opcodes.IFEQ, ordinal = 0))
    private Screen maple$titleScreen(Screen next) { return MapleLegacyTitleScreen.replace(next); }

    @Shadow private boolean fullscreen;
    @Shadow public abstract void toggleFullscreen();
    @Shadow private void updateDisplayMode() throws LWJGLException { throw new AssertionError(); }

    @Inject(method = "toggleFullscreen", at = @At("HEAD"))
    private void maple$leaveBorderless(CallbackInfo ci) { if (LegacyBorderless.active()) LegacyBorderless.leave(); }

    /** Here the game picks a resolution for the screen, and then reads its new size from the display. */
    @Redirect(method = "toggleFullscreen", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MinecraftClient;updateDisplayMode()V"))
    private void maple$enterBorderless(MinecraftClient game) throws LWJGLException {
        if (LegacyMods.borderless()) LegacyBorderless.enter();
        else updateDisplayMode();
    }

    @Redirect(method = "toggleFullscreen", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/Display;setFullscreen(Z)V", remap = false))
    private void maple$staysWindow(boolean on) throws LWJGLException { if (!LegacyBorderless.active()) Display.setFullscreen(on); }

    /** The name is misleading: this closes the menu, if there is one, and gives the mouse back to the world. */
    @Inject(method = "closeScreen", at = @At("TAIL"))
    private void maple$menuClosed(CallbackInfo ci) { LegacyMods.menuClosed((MinecraftClient) (Object) this); }

    @Inject(method = "getMaxFramerate", at = @At("RETURN"), cancellable = true)
    private void maple$background(CallbackInfoReturnable<Integer> cir) {
        int limit = LegacyMods.frameLimit(Display.isActive(), cir.getReturnValueI());
        if (limit != cir.getReturnValueI()) cir.setReturnValue(limit);
    }
}
