package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.BossBarHook;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.client.mod.SidebarHook;
import dev.mapleclient.client.runtime.MapleHooks;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.Identifier;
import net.minecraft.world.scores.Objective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Custom Crosshair and Maple HUD overlay pass. The Native shape restyles the game's own crosshair sprite where the game draws it;
 * the other shapes replace the vanilla crosshair with a drawn one while the player is in first person.
 */
@Mixin(Gui.class)
public abstract class GuiMixin {
    @Redirect(method = "renderCrosshair", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private void maple$nativeCrosshair(GuiGraphics graphics, RenderPipeline pipeline, Identifier sprite, int x, int y, int w, int h) {
        PvpHooks.blitCrosshair(graphics, pipeline, sprite, x, y, w, h);
    }

    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$customCrosshair(GuiGraphics graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (PvpHooks.drawCrosshair(graphics)) ci.cancel();
    }

    @Inject(method = "render", at = @At("HEAD"), require = 0)
    private void maple$beforeHud(GuiGraphics graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        SidebarHook.beginFrame();
        BossBarHook.beginFrame();
    }

    /** The Scoreboard widget draws the sidebar in its own place. */
    @Inject(method = "displayScoreboardSidebar", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$sidebar(GuiGraphics graphics, Objective objective, CallbackInfo ci) {
        if (SidebarHook.take(objective)) ci.cancel();
    }

    @Inject(method = "render", at = @At("TAIL"), require = 0)
    private void maple$renderHud(GuiGraphics graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        MapleHooks.onHudRender(graphics);
    }
}
