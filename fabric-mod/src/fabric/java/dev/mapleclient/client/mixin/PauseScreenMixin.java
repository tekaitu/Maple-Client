package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.client.runtime.MapleHooks;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.ui.PauseBar;
import dev.mapleclient.client.ui.PauseButtons;
import dev.mapleclient.core.player.LeaveGuardMod;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces Fabric API {@code ScreenEvents} / {@code Screens.getButtons} on {@link PauseScreen} with
 * direct hooks into {@link MapleHooks}.
 */
@Mixin(PauseScreen.class)
public abstract class PauseScreenMixin extends Screen {
    @Shadow @Nullable private Button disconnectButton;

    protected PauseScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"), require = 0)
    private void maple$onPauseInit(CallbackInfo ci) {
        MapleHooks.onScreenInit(this, this::addRenderableWidget);
        PvpHooks.LEAVE.reset();
        if (!PauseButtons.restyled(this)) return;
        for (GuiEventListener child : children())
            if (child instanceof StringWidget name) {
                name.setMessage(MapleUi.heading(name.getMessage().getString()));
                name.setX((width - name.getWidth()) / 2);
                name.setY(PauseBar.nameTop(this));
            }
    }

    /** Leave Guard: what the game does when its leave button is clicked. */
    @Inject(method = "method_19836(Lnet/minecraft/client/gui/components/Button;)V", at = @At("HEAD"), cancellable = true)
    private void maple$leave(Button button, CallbackInfo ci) {
        if (!PvpHooks.mayLeave(button, minecraft.isLocalServer())) ci.cancel();
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void maple$stopAsking(CallbackInfo ci) {
        if (disconnectButton == null || PvpHooks.LEAVE.asking(System.currentTimeMillis())) return;
        if (disconnectButton.getMessage().getString().equals(LeaveGuardMod.LABEL)) disconnectButton.setMessage(CommonComponents.disconnectButtonLabel(minecraft.isLocalServer()));
    }

    @Inject(method = "render", at = @At("HEAD"), require = 0)
    private void maple$onPauseBeforeRender(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        MapleHooks.onScreenBeforeRender(this);
    }

    @Inject(method = "render", at = @At("TAIL"), require = 0)
    private void maple$onPauseAfterRender(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        MapleHooks.onScreenAfterRender(this, graphics);
    }
}
