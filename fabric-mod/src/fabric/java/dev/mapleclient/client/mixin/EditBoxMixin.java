package dev.mapleclient.client.mixin;

import dev.mapleclient.client.ui.MapleEditBox;
import net.minecraft.client.gui.components.EditBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** In Maple's fields the caret is a line at the end of the text too. The game draws an underscore there, unless the field is full. */
@Mixin(EditBox.class)
public abstract class EditBoxMixin {
    @Shadow private int maxLength;

    @Redirect(method = "renderWidget", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/EditBox;getMaxLength()I"))
    private int maple$lineCaret(EditBox box) { return (Object) this instanceof MapleEditBox ? 0 : maxLength; }
}
