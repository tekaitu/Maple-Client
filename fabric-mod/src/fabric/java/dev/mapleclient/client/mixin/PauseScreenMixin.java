package dev.mapleclient.client.mixin;

import dev.mapleclient.client.runtime.MapleHooks;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces Fabric API {@code ScreenEvents} / {@code Screens.getButtons} on {@link PauseScreen} with
 * direct hooks into {@link MapleHooks}.
 */
@Mixin(PauseScreen.class)
public abstract class PauseScreenMixin extends Screen {
    protected PauseScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"), require = 0)
    private void maple$onPauseInit(CallbackInfo ci) {
        MapleHooks.onScreenInit(this, this::addRenderableWidget);
    }

    @Inject(method = "render", at = @At("HEAD"), require = 0)
    private void maple$onPauseBeforeRender(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        MapleHooks.onScreenBeforeRender(this);
    }

    @Inject(method = "render", at = @At("TAIL"), require = 0)
    private void maple$onPauseAfterRender(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        MapleHooks.onScreenAfterRender(this, graphics);
    }
}
