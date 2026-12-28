package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.input.Mouse;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Chat tools: a click on a message's time copies the message. Scrollable Tooltips: the wheel, which menus still get, and the place. */
@Mixin(Screen.class)
public abstract class ScreenMixin {
    @Inject(method = "handleTextClick(Lnet/minecraft/text/Text;)Z", at = @At("HEAD"), cancellable = true)
    private void maple$copy(Text clicked, CallbackInfoReturnable<Boolean> cir) {
        String text = LegacyMods.copied(clicked);
        if (text == null) return;
        Screen.setClipboard(text);
        cir.setReturnValue(true);
    }

    @Shadow public int height;

    @Inject(method = "handleInput()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screen/Screen;handleMouse()V"))
    private void maple$scroll(CallbackInfo ci) { LegacyMods.scrollTooltip(Mouse.getEventDWheel()); }

    /** Local variable 6 is the top of the text; the game has just made it fit the screen's lower edge. */
    @ModifyVariable(method = "renderTooltip(Ljava/util/List;II)V", index = 6,
        at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, target = "Lnet/minecraft/client/gui/screen/Screen;zOffset:F", ordinal = 0))
    private int maple$tooltipTop(int placed, List<String> lines, int x, int y) { return LegacyMods.tooltipTop(placed, lines, height); }
}
