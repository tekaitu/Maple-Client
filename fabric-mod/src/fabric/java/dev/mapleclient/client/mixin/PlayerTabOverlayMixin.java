package dev.mapleclient.client.mixin;

import dev.mapleclient.client.glyph.MapleGlyph;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Puts the Maple leaf before a verified Maple player's name in the tab list. The tab list measures and draws whatever this returns, so
 * the layout accounts for the glyph. Does nothing for anyone {@code MapleIdentity} does not vouch for. Only the returned text is
 * changed: no game state, no other rendering. The Tab List mod changes how the ping is shown and which server text is kept.
 */
@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
    @Shadow @Nullable private Component header;
    @Shadow @Nullable private Component footer;

    @Inject(method = "getNameForDisplay", at = @At("RETURN"), cancellable = true, require = 0)
    private void maple$prefixVerified(PlayerInfo info, CallbackInfoReturnable<Component> cir) {
        if (info == null || info.getProfile() == null) return;
        cir.setReturnValue(PvpHooks.hideName(MapleGlyph.decorate(cir.getReturnValue(), info.getProfile().id())));
    }

    /** The room at the end of each row for the ping. */
    @ModifyConstant(method = "render", constant = @Constant(intValue = 13), require = 0)
    private int maple$pingRoom(int vanilla) { return PvpHooks.tabPingRoom(vanilla); }

    @Inject(method = "renderPingIcon", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$ping(GuiGraphics graphics, int width, int x, int y, PlayerInfo info, CallbackInfo ci) {
        if (PvpHooks.drawTabPing(graphics, x + width, y, info.getLatency())) ci.cancel();
    }

    @Redirect(method = "render", require = 0,
        at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;header:Lnet/minecraft/network/chat/Component;"))
    private Component maple$header(PlayerTabOverlay self) { return PvpHooks.tabHeaderHidden() ? null : header; }

    @Redirect(method = "render", require = 0,
        at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;footer:Lnet/minecraft/network/chat/Component;"))
    private Component maple$footer(PlayerTabOverlay self) { return PvpHooks.tabFooterHidden() ? null : footer; }
}
