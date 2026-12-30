package dev.mapleclient.client.mixin;

import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The height of a button that isn't Maple's own. */
@Mixin(AbstractWidget.class)
public interface WidgetHeight {
    @Accessor("height") int maple$height();
}
