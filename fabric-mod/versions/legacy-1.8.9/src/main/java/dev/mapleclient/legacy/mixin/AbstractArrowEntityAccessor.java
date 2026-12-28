package dev.mapleclient.legacy.mixin;

import net.minecraft.entity.projectile.AbstractArrowEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Less Clutter: whether an arrow has landed. */
@Mixin(AbstractArrowEntity.class)
public interface AbstractArrowEntityAccessor {
    @Accessor("inGround") boolean maple$landed();
}
