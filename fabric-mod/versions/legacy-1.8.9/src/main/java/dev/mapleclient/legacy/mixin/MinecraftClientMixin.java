package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.hud.LegacyHud;
import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Maple's per-tick work: keys and hit tracking. Also Held Keys. */
@Mixin(MinecraftClient.class)
public abstract class MinecraftClientMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void maple$tick(CallbackInfo ci) { LegacyHud.tick((MinecraftClient) (Object) this); }

    /** The name is misleading: this closes the menu, if there is one, and gives the mouse back to the world. */
    @Inject(method = "closeScreen", at = @At("TAIL"))
    private void maple$menuClosed(CallbackInfo ci) { LegacyMods.menuClosed((MinecraftClient) (Object) this); }
}
