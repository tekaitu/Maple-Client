package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.hud.LegacyHud;
import dev.mapleclient.legacy.mod.LegacyBorderless;
import dev.mapleclient.legacy.ui.LegacyScene;
import dev.mapleclient.legacy.ui.MapleLegacyTitleScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Maple's per-tick work: keys and hit tracking. */
@Mixin(MinecraftClient.class)
public abstract class MinecraftClientMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void maple$tick(CallbackInfo ci) {
        MinecraftClient game = (MinecraftClient) (Object) this;
        LegacyHud.tick(game);
        if (game.world != null) LegacyScene.release();
        ((LegacyBorderless) (Object) game.window).maple$refresh();
    }

    /** The game has chosen by now: with no menu and no world it is going to its title screen. */
    @ModifyVariable(method = "setScreen", argsOnly = true, at = @At(value = "JUMP", opcode = Opcodes.IFNE, ordinal = 0))
    private Screen maple$titleScreen(Screen next) { return MapleLegacyTitleScreen.replace(next); }
}
