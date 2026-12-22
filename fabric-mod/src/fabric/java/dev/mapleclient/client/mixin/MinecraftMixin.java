package dev.mapleclient.client.mixin;

import dev.mapleclient.client.runtime.MapleHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces Fabric API tick, shutdown, and TitleScreen screen-replacement events with Maple's shared
 * {@link MapleHooks} dispatcher. Uses additive hooks only ({@code require = 0}).
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(method = "tick", at = @At("TAIL"), require = 0)
    private void maple$onTick(CallbackInfo ci) {
        MapleHooks.onClientTick((Minecraft) (Object) this);
    }

    @Inject(method = "stop", at = @At("HEAD"), require = 0)
    private void maple$onStop(CallbackInfo ci) {
        MapleHooks.onClientStopping((Minecraft) (Object) this);
    }

    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true, require = 0)
    private Screen maple$replaceTitleScreen(Screen incoming) {
        return MapleHooks.replaceTitleScreenIfNeeded(incoming);
    }
}
