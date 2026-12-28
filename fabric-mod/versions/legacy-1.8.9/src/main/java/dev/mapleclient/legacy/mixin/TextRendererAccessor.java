package dev.mapleclient.legacy.mixin;

import net.minecraft.client.font.TextRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TextRenderer.class)
public interface TextRendererAccessor {
    /** The 16 colours that text can change to by itself, and after them the 16 of their shadows. */
    @Accessor("colorCodes") int[] maple$colors();
}
