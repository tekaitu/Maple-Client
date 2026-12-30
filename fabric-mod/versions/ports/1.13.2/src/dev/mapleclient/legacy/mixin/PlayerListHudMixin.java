package dev.mapleclient.legacy.mixin;

import dev.mapleclient.core.compose.GameArea;
import dev.mapleclient.core.compose.GameHud;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.legacy.hud.LegacyModContext;
import net.minecraft.client.MinecraftClient;
import dev.mapleclient.legacy.input.Window;
import net.minecraft.client.gui.DrawableHelper;
import dev.mapleclient.legacy.mod.LegacyMods;
import dev.mapleclient.legacy.ui.LegacyLeaf;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.text.Text;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tab List: how the ping is shown and which of the server's text is kept. */
@Mixin(PlayerListHud.class)
public abstract class PlayerListHudMixin {
    @Shadow private Text header;
    @Shadow private Text footer;

    /** Nick Hider: the player's own row. Then the leaf of a player who is using Maple. */
    @Inject(method = "getPlayerName", at = @At("RETURN"), cancellable = true)
    private void maple$hideName(PlayerListEntry entry, CallbackInfoReturnable<Text> cir) {
        String name = cir.getReturnValue().method_10863(), shown = LegacyLeaf.decorate(LegacyMods.hideName(name), entry.getProfile().getId());
        if (!shown.equals(name)) cir.setReturnValue(new net.minecraft.text.LiteralText(shown));
    }

    /** The room at the end of each row for the ping. */
    @ModifyConstant(method = "render", constant = @Constant(intValue = 13))
    private int maple$pingRoom(int vanilla) { return LegacyMods.tabPingRoom(vanilla); }

    /** Below the boss bars, which would otherwise show through the list. */
    @ModifyConstant(method = "render", constant = @Constant(intValue = 10))
    private int maple$belowBossBars(int vanilla) {
        return Appearance.listBelowBossBars(LegacyModContext.INSTANCE.config()) ? GameHud.LIVE.listTop(vanilla, new Window(MinecraftClient.getInstance()).getHeight()) : vanilla;
    }

    @Inject(method = "renderLatencyIcon", at = @At("HEAD"), cancellable = true)
    private void maple$ping(int width, int x, int y, PlayerListEntry entry, CallbackInfo ci) {
        if (LegacyMods.drawTabPing(x + width, y, entry.getLatency())) ci.cancel();
    }

    @Redirect(method = "render", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, target = "Lnet/minecraft/client/gui/hud/PlayerListHud;header:Lnet/minecraft/text/Text;"))
    private Text maple$header(PlayerListHud self) { return LegacyMods.tabHeaderHidden() ? null : header; }

    @Redirect(method = "render", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, target = "Lnet/minecraft/client/gui/hud/PlayerListHud;footer:Lnet/minecraft/text/Text;"))
    private Text maple$footer(PlayerListHud self) { return LegacyMods.tabFooterHidden() ? null : footer; }

    /** The list is made of several boxes; widgets behind any of them hide while it is open. */
    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/hud/PlayerListHud;fill(IIIII)V"))
    private void maple$listArea(int left, int top, int right, int bottom, int color) {
        GameHud.LIVE.drawn(GameArea.PLAYER_LIST, left, top, right, bottom);
        DrawableHelper.fill(left, top, right, bottom, color);
    }
}
