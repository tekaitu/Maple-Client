package dev.mapleclient.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import dev.mapleclient.client.mod.BossBarHook;
import dev.mapleclient.client.mod.GameHudHook;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.client.mod.SidebarHook;
import dev.mapleclient.client.runtime.MapleHooks;
import dev.mapleclient.core.compose.GameArea;
import dev.mapleclient.core.compose.GameHud;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/**
 * Custom Crosshair and Maple HUD overlay pass. The Native shape restyles the game's own crosshair sprite where the game draws it;
 * the other shapes replace the vanilla crosshair with a drawn one. The player also chooses whether it is there in third person.
 */
@Mixin(Gui.class)
public abstract class GuiMixin {
    @Redirect(method = "renderCrosshair", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private void maple$nativeCrosshair(GuiGraphics graphics, RenderPipeline pipeline, Identifier sprite, int x, int y, int w, int h) {
        PvpHooks.blitCrosshair(graphics, pipeline, sprite, x, y, w, h);
    }

    @Redirect(method = "renderCrosshair", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/CameraType;isFirstPerson()Z"), require = 0)
    private boolean maple$crosshairView(CameraType view) { return PvpHooks.crosshairIn(view); }

    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$customCrosshair(GuiGraphics graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (PvpHooks.drawCrosshair(graphics)) ci.cancel();
    }

    @Inject(method = "render", at = @At("HEAD"), require = 0)
    private void maple$beforeHud(GuiGraphics graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        GameHudHook.beginFrame(graphics.guiWidth(), graphics.guiHeight());
        SidebarHook.beginFrame();
        BossBarHook.beginFrame();
    }

    /** The Scoreboard widget draws the sidebar in its own place. */
    @Inject(method = "displayScoreboardSidebar", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$sidebar(GuiGraphics graphics, Objective objective, CallbackInfo ci) {
        if (SidebarHook.take(objective)) ci.cancel();
    }

    /** Nick Hider: the player's own row in the game's sidebar. The method is the lambda that turns a score into a row. */
    @Redirect(method = "method_55439", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/scores/PlayerTeam;formatNameForTeam(Lnet/minecraft/world/scores/Team;Lnet/minecraft/network/chat/Component;)Lnet/minecraft/network/chat/MutableComponent;"), require = 0)
    private MutableComponent maple$sidebarName(Team team, Component name) { return PlayerTeam.formatNameForTeam(team, PvpHooks.hideName(name)); }

    @Shadow @Nullable private Component title;
    @Shadow @Nullable private Component subtitle;
    @Shadow public abstract Font getFont();

    @Inject(method = "renderTitle", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$hideTitle(GuiGraphics graphics, DeltaTracker deltaTracker, CallbackInfo ci) { if (PvpHooks.titlesHidden()) ci.cancel(); }

    /** Both lines are scaled around the middle of the screen. */
    @ModifyArgs(method = "renderTitle", at = @At(value = "INVOKE", target = "Lorg/joml/Matrix3x2fStack;scale(FF)Lorg/joml/Matrix3x2f;"), require = 0)
    private void maple$titleSize(Args args, GuiGraphics graphics, DeltaTracker deltaTracker) {
        float scale = PvpHooks.titleScale(getFont(), title, subtitle, graphics.guiWidth());
        args.set(0, args.<Float>get(0) * scale);
        args.set(1, args.<Float>get(1) * scale);
    }

    /** Above the hotbar and the boss bars, below everything a server writes on the screen: scoreboard, action bar, titles, chat, player list. */
    @Inject(method = "render", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/Gui;renderScoreboardSidebar(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V"), require = 0)
    private void maple$renderHud(GuiGraphics graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        MapleHooks.onHudRender(graphics);
    }

    // ---- where the game draws its own elements, so that widgets can make room (core/compose) ----------------------------------------

    @WrapOperation(method = "displayScoreboardSidebar", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V"), require = 0)
    private void maple$sidebarArea(GuiGraphics graphics, int left, int top, int right, int bottom, int color, Operation<Void> original) {
        GameHud.LIVE.drawn(GameArea.SIDEBAR, left, top, right, bottom);
        original.call(graphics, left, top, right, bottom, color);
    }

    @WrapOperation(method = "renderEffects", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"), require = 0)
    private void maple$effectsArea(GuiGraphics graphics, RenderPipeline pipeline, Identifier sprite, int x, int y, int w, int h, Operation<Void> original) {
        GameHud.LIVE.drawn(GameArea.EFFECTS, x, y, x + w, y + h);
        original.call(graphics, pipeline, sprite, x, y, w, h);
    }

    @WrapOperation(method = "renderOverlayMessage", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphics;drawStringWithBackdrop(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIII)V"), require = 0)
    private void maple$actionBarArea(GuiGraphics graphics, Font font, Component text, int x, int y, int width, int color, Operation<Void> original) {
        // The game draws it around a point 68 above the lower edge.
        int top = graphics.guiHeight() - 68 + y;
        GameHudHook.centred(GameArea.ACTION_BAR, graphics.guiWidth(), width, top, top + font.lineHeight);
        original.call(graphics, font, text, x, y, width, color);
    }
}
