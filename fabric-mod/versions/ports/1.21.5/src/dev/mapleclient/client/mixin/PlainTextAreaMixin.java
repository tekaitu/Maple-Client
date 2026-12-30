package dev.mapleclient.client.mixin;

import dev.mapleclient.client.compat.PlainTextArea;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.MultiLineEditBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Draws the text of {@link PlainTextArea} in its own colour. Every other text area stays as it is. */
@Mixin(MultiLineEditBox.class)
public abstract class PlainTextAreaMixin {
    @Redirect(method = "renderContents", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)I"), require = 0)
    private int maple$text(GuiGraphics graphics, Font font, String text, int x, int y, int color) {
        return (Object) this instanceof PlainTextArea plain ? graphics.drawString(font, text, x, y, plain.color, false) : graphics.drawString(font, text, x, y, color);
    }

    @Redirect(method = "renderContents", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V"), require = 0)
    private void maple$caret(GuiGraphics graphics, int left, int top, int right, int bottom, int color) {
        graphics.fill(left, top, right, bottom, (Object) this instanceof PlainTextArea plain ? plain.color : color);
    }
}
