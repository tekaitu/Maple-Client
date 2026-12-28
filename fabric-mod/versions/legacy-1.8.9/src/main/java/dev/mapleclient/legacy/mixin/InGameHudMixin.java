package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.hud.LegacyBossBar;
import dev.mapleclient.legacy.hud.LegacyHud;
import dev.mapleclient.legacy.hud.LegacySidebar;
import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.util.Window;
import net.minecraft.scoreboard.ScoreboardObjective;
import org.objectweb.asm.Opcodes;
import net.minecraft.scoreboard.AbstractTeam;
import net.minecraft.scoreboard.Team;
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

    /** Nick Hider: the player's own row in the game's sidebar, both where it is measured and where it is drawn. */
    @Redirect(method = "renderScoreboardObjective", at = @At(value = "INVOKE", target = "Lnet/minecraft/scoreboard/Team;decorateName(Lnet/minecraft/scoreboard/AbstractTeam;Ljava/lang/String;)Ljava/lang/String;"))
    private String maple$sidebarName(AbstractTeam team, String name) { return LegacyMods.hideName(Team.decorateName(team, name)); }

    /** The Boss Bar widget draws the bar in its own place. */
    @Inject(method = "renderBossBar()V", at = @At("HEAD"), cancellable = true)
    private void maple$bossBar(CallbackInfo ci) { if (LegacyBossBar.take()) ci.cancel(); }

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

    @Inject(method = "render(F)V", at = @At("TAIL"))
    private void maple$renderWidgets(float tickDelta, CallbackInfo ci) { LegacyHud.render(); }
}
