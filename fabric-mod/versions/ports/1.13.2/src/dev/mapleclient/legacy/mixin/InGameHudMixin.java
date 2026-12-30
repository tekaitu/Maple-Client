package dev.mapleclient.legacy.mixin;

import dev.mapleclient.core.compose.GameArea;
import dev.mapleclient.core.compose.GameHud;
import dev.mapleclient.legacy.hud.LegacyBossBar;
import dev.mapleclient.legacy.hud.LegacyGameHud;
import dev.mapleclient.legacy.hud.LegacyHud;
import dev.mapleclient.legacy.hud.LegacySidebar;
import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.scoreboard.ScoreboardObjective;
import org.objectweb.asm.Opcodes;
import net.minecraft.scoreboard.AbstractTeam;
import net.minecraft.scoreboard.Team;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Draws the Maple widgets and crosshair with the game's HUD, and clears the stage while they are being arranged. */
@Mixin(InGameHud.class)
public abstract class InGameHudMixin {
    @Inject(method = "render(F)V", at = @At("HEAD"), cancellable = true)
    private void maple$hideWhileEditing(float tickDelta, CallbackInfo ci) {
        if (!LegacyHud.editorOpen()) {
            LegacyGameHud.beginFrame();
            LegacySidebar.beginFrame();
            LegacyBossBar.beginFrame();
            return;
        }
        ci.cancel();
    }

    /** The crosshair is the first cell of the picture; the attack cooldown under it stays the game's. */
    @Redirect(method = "showCrosshair", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/hud/InGameHud;drawTexture(FFIIII)V"))
    private void maple$crosshair(InGameHud self, float x, float y, int u, int v, int w, int h) {
        if (u != 0 || v != 0 || !LegacyMods.drawCrosshair(self)) { self.drawTexture(x, y, u, v, w, h); return; }
        com.mojang.blaze3d.platform.GlStateManager.enableBlend();
        com.mojang.blaze3d.platform.GlStateManager.blendFuncSeparate(org.lwjgl.opengl.GL11.GL_ONE_MINUS_DST_COLOR, org.lwjgl.opengl.GL11.GL_ONE_MINUS_SRC_COLOR, 1, 0);
        com.mojang.blaze3d.platform.GlStateManager.enableAlphaTest();
    }

    /** This version shows the crosshair only where this is 0, in first person. */
    @Redirect(method = "showCrosshair", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, target = "Lnet/minecraft/client/option/GameOptions;perspective:I"))
    private int maple$crosshairView(net.minecraft.client.option.GameOptions options) { return LegacyMods.crosshairShows(options.perspective) ? 0 : 1; }

    /** The Scoreboard widget draws the sidebar in its own place. */
    @Inject(method = "renderScoreboardObjective", at = @At("HEAD"), cancellable = true)
    private void maple$sidebar(ScoreboardObjective objective, CallbackInfo ci) {
        if (LegacySidebar.take(objective)) ci.cancel();
    }

    /** Nick Hider: the player's own row in the game's sidebar, both where it is measured and where it is drawn. */
    @Redirect(method = "renderScoreboardObjective", at = @At(value = "INVOKE", target = "Lnet/minecraft/scoreboard/Team;decorateName(Lnet/minecraft/scoreboard/AbstractTeam;Lnet/minecraft/text/Text;)Lnet/minecraft/text/Text;"))
    private Text maple$sidebarName(AbstractTeam team, Text name) {
        Text row = Team.decorateName(team, name);
        String real = row.method_10863(), shown = LegacyMods.hideName(real);
        return shown.equals(real) ? row : new LiteralText(shown);
    }

    // The two names are swapped in the mappings: "subtitle" holds the large line.
    @Shadow private String title;
    @Shadow private String subtitle;
    @Shadow private int titleTotalTicks;

    /** The game draws titles while this counts down. */
    @Redirect(method = "render(F)V", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, target = "Lnet/minecraft/client/gui/hud/InGameHud;titleTotalTicks:I", ordinal = 0))
    private int maple$hideTitle(InGameHud self) { return LegacyMods.titlesHidden() ? 0 : titleTotalTicks; }

    /** Both lines are scaled around the middle of the screen; nothing else in this method is scaled. */
    @ModifyArgs(method = "render(F)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;scale(FFF)V"))
    private void maple$titleSize(Args args) {
        float scale = LegacyMods.titleScale(subtitle, title);
        for (int i = 0; i < 3; i++) args.set(i, args.<Float>get(i) * scale);
    }

    /** Above the hotbar and the boss bar, below what a server writes on the screen: action bar, titles, scoreboard, chat, player list. */
    @Inject(method = "render(F)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MinecraftClient;isDemo()Z"))
    private void maple$renderWidgets(float tickDelta, CallbackInfo ci) { LegacyHud.render(); }

    // ---- where the game draws its own elements, so that widgets can make room (core/compose) ----------------------------------------

    @Redirect(method = "renderScoreboardObjective", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/hud/InGameHud;fill(IIIII)V"))
    private void maple$sidebarArea(int left, int top, int right, int bottom, int color) {
        GameHud.LIVE.drawn(GameArea.SIDEBAR, left, top, right, bottom);
        DrawableHelper.fill(left, top, right, bottom, color);
    }

    @Shadow private String overlayMessage;
    @Shadow private int overlayRemaining;

    @Inject(method = "render(F)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MinecraftClient;isDemo()Z"))
    private void maple$actionBarArea(float tickDelta, CallbackInfo ci) { if (overlayRemaining > 0) LegacyGameHud.actionBar(overlayMessage); }
}
