package dev.mapleclient.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.platform.WindowEventHandler;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.client.render.BorderlessWindow;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Borderless Fullscreen: since 26.3 the game can do it itself, so the module only stops it from taking the screen over. */
@Mixin(Window.class)
public abstract class FullscreenMixin implements BorderlessWindow {
    @Shadow private boolean fullscreen;
    @Shadow private boolean exclusiveFullscreen;
    @Shadow @Final private WindowEventHandler eventHandler;
    @Shadow private void setMode() { throw new AssertionError(); }
    @Unique private boolean maple$borderless;

    @Override public boolean maple$borderless() { return maple$borderless; }

    @Override public void maple$refresh() {
        if (!fullscreen || !exclusiveFullscreen || maple$borderless == PvpHooks.borderless()) return;
        setMode();
        eventHandler.framebufferSizeChanged();
    }

    @Inject(method = "setMode", at = @At("HEAD"), require = 0)
    private void maple$remember(CallbackInfo ci) { maple$borderless = PvpHooks.borderless(); }

    @ModifyExpressionValue(method = {"useBorderlessFullscreenWindow", "applyFullscreenMode"}, require = 0,
        at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, target = "Lcom/mojang/blaze3d/platform/Window;exclusiveFullscreen:Z"))
    private boolean maple$cover(boolean exclusive) { return exclusive && !maple$borderless; }
}
