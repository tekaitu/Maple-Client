package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import dev.mapleclient.legacy.ui.LegacyDialog;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

import java.util.List;

/** Chat tools: a click on a message's time copies the message. Screenshot Tools: the buttons. Scrollable Tooltips: the wheel, which menus still get, and the place. Menu Blur: the world behind. */
@Mixin(Screen.class)
public abstract class ScreenMixin {
    @Inject(method = "handleTextClick(Lnet/minecraft/text/Text;)Z", at = @At("HEAD"), cancellable = true)
    private void maple$copy(Text clicked, CallbackInfoReturnable<Boolean> cir) {
        String text = LegacyMods.copied(clicked);
        if (text != null) Screen.setClipboard(text);
        else if (!LegacyMods.screenshotButton(clicked)) return;
        cir.setReturnValue(true);
    }

    @Inject(method = "renderBackground(I)V", at = @At("HEAD"))
    private void maple$blur(int offset, CallbackInfo ci) { LegacyMods.blurBehindMenu(); }

    /** The upper and the lower colour of the dark layer over the world. */
    @ModifyArgs(method = "renderBackground(I)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screen/Screen;fillGradient(IIIIII)V"))
    private void maple$shade(Args args) { for (int i = 4; i < 6; i++) args.set(i, LegacyMods.menuShade(args.<Integer>get(i))); }

    @Shadow public int height;

    /** Escape cancels a dialog. On most of these pages the game does nothing, or goes to the title screen. */
    @Inject(method = "handleKeyboard()V", at = @At("HEAD"), cancellable = true)
    private void maple$escape(CallbackInfo ci) {
        if (LegacyDialog.of((Screen) (Object) this) == null || !Keyboard.getEventKeyState() || Keyboard.getEventKey() != Keyboard.KEY_ESCAPE) return;
        LegacyDialog.Page page = (LegacyDialog.Page) this;
        if (page.maple$cancel() != null) page.maple$press(page.maple$cancel());
        ci.cancel();
    }

    @Inject(method = "handleInput()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screen/Screen;handleMouse()V"))
    private void maple$scroll(CallbackInfo ci) { LegacyMods.scrollTooltip(Mouse.getEventDWheel()); }

    /** Local variable 6 is the top of the text; the game has just made it fit the screen's lower edge. */
    @ModifyVariable(method = "renderTooltip(Ljava/util/List;II)V", index = 6,
        at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, target = "Lnet/minecraft/client/gui/screen/Screen;zOffset:F", ordinal = 0))
    private int maple$tooltipTop(int placed, List<String> lines, int x, int y) { return LegacyMods.tooltipTop(placed, lines, height); }
}
