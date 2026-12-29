package dev.mapleclient.legacy.mixin;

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
    private void maple$hideName(PlayerListEntry entry, CallbackInfoReturnable<String> cir) { 
        cir.setReturnValue(LegacyLeaf.decorate(LegacyMods.hideName(cir.getReturnValue()), entry.getProfile().getId()));
    }

    /** The room at the end of each row for the ping. */
    @ModifyConstant(method = "render", constant = @Constant(intValue = 13))
    private int maple$pingRoom(int vanilla) { return LegacyMods.tabPingRoom(vanilla); }

    @Inject(method = "renderLatencyIcon", at = @At("HEAD"), cancellable = true)
    private void maple$ping(int width, int x, int y, PlayerListEntry entry, CallbackInfo ci) {
        if (LegacyMods.drawTabPing(x + width, y, entry.getLatency())) ci.cancel();
    }

    @Redirect(method = "render", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, target = "Lnet/minecraft/client/gui/hud/PlayerListHud;header:Lnet/minecraft/text/Text;"))
    private Text maple$header(PlayerListHud self) { return LegacyMods.tabHeaderHidden() ? null : header; }

    @Redirect(method = "render", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, target = "Lnet/minecraft/client/gui/hud/PlayerListHud;footer:Lnet/minecraft/text/Text;"))
    private Text maple$footer(PlayerListHud self) { return LegacyMods.tabFooterHidden() ? null : footer; }
}
