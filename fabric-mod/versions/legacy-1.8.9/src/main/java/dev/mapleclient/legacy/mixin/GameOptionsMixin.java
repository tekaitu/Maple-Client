package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.hud.LegacyHud;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.GameOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.File;

/** Adds Maple's keys to the game's Controls screen. */
@Mixin(GameOptions.class)
public abstract class GameOptionsMixin {
    @Inject(method = "<init>(Lnet/minecraft/client/MinecraftClient;Ljava/io/File;)V", at = @At("RETURN"))
    private void maple$addKeys(MinecraftClient client, File directory, CallbackInfo ci) { LegacyHud.addKeys((GameOptions) (Object) this); }
}
