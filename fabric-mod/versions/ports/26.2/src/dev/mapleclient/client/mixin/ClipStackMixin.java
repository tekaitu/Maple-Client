package dev.mapleclient.client.mixin;

import dev.mapleclient.client.render.ClipStack;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(targets = "net.minecraft.client.gui.GuiGraphicsExtractor$ScissorStack")
public abstract class ClipStackMixin implements ClipStack {
    @Shadow public abstract ScreenRectangle peek();
    @Override public ScreenRectangle maple$top() { return peek(); }
}
