package dev.mapleclient.legacy.mixin;

import net.minecraft.client.gui.widget.TextFieldWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TextFieldWidget.class)
public interface TextFieldAccessor {
    @Accessor("firstCharacterIndex") int maple$first();
    @Accessor("focusedTicks") int maple$ticks();
}
