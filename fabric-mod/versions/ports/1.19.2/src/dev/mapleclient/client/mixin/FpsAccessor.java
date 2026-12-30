package dev.mapleclient.client.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Up to 1.19.2 the frame rate has no method of its own. */
@Mixin(Minecraft.class)
public interface FpsAccessor {
    @Accessor("fps") static int maple$fps() { throw new AssertionError(); }
}
