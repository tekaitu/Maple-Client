package dev.mapleclient.legacy.mixin;

import net.minecraft.class_305;
import net.minecraft.client.option.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The key that a binding has now; the game only tells its name. */
@Mixin(KeyBinding.class)
public interface KeyBindingAccessor {
    @Accessor("code") class_305.class_306 maple$bound();
}
