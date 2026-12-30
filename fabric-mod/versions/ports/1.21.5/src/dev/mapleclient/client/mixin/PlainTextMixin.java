package dev.mapleclient.client.mixin;

import dev.mapleclient.client.compat.PlainText;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Lets Maple's text fields draw their text without a shadow. */
@Mixin(EditBox.class)
public abstract class PlainTextMixin implements PlainText {
    @Unique private boolean maple$plain;

    @Override public void maple$withoutShadow() { maple$plain = true; }

    @Redirect(method = "renderWidget", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;III)I"), require = 0)
    private int maple$text(GuiGraphics graphics, Font font, FormattedCharSequence text, int x, int y, int color) {
        // The game counts the width of the shadow into where the text ends; one unit less without it.
        return graphics.drawString(font, text, x, y, color, !maple$plain) + (maple$plain ? 1 : 0);
    }

    @Redirect(method = "renderWidget", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)I"), require = 0)
    private int maple$caret(GuiGraphics graphics, Font font, String text, int x, int y, int color) { return graphics.drawString(font, text, x, y, color, !maple$plain); }
}
