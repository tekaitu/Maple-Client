package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.hud.LegacyBossBar;
import dev.mapleclient.legacy.hud.LegacyHud;
import dev.mapleclient.legacy.hud.LegacySidebar;
import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.util.Window;
import net.minecraft.scoreboard.ScoreboardObjective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Draws the Maple widgets and crosshair with the game's HUD, and clears the stage while they are being arranged. */
@Mixin(InGameHud.class)
public abstract class InGameHudMixin {
    @Inject(method = "render(F)V", at = @At("HEAD"), cancellable = true)
    private void maple$hideWhileEditing(float tickDelta, CallbackInfo ci) {
        if (!LegacyHud.editorOpen()) {
            LegacySidebar.beginFrame();
            LegacyBossBar.beginFrame();
            return;
        }
        // The game switches to 2D drawing in here, and the screen drawn next relies on it.
        MinecraftClient.getInstance().gameRenderer.setupHudMatrixMode();
        ci.cancel();
    }

    @Inject(method = "showCrosshair()Z", at = @At("RETURN"), cancellable = true)
    private void maple$crosshair(CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && LegacyMods.drawCrosshair((InGameHud) (Object) this)) cir.setReturnValue(false);
    }

    /** The Scoreboard widget draws the sidebar in its own place. */
    @Inject(method = "renderScoreboardObjective", at = @At("HEAD"), cancellable = true)
    private void maple$sidebar(ScoreboardObjective objective, Window window, CallbackInfo ci) {
        if (LegacySidebar.take(objective)) ci.cancel();
    }

    /** The Boss Bar widget draws the bar in its own place. */
    @Inject(method = "renderBossBar()V", at = @At("HEAD"), cancellable = true)
    private void maple$bossBar(CallbackInfo ci) { if (LegacyBossBar.take()) ci.cancel(); }

    @Inject(method = "render(F)V", at = @At("TAIL"))
    private void maple$renderWidgets(float tickDelta, CallbackInfo ci) { LegacyHud.render(); }
}
