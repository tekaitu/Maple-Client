package dev.mapleclient.legacy.mixin;

import net.minecraft.client.render.model.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The display list a piece of a model is drawn from. */
@Mixin(ModelPart.class)
public interface ModelPartAccessor {
    @Accessor("glList") int maple$list();
    @Accessor("glList") void maple$list(int list);
    @Accessor("compiledList") boolean maple$compiled();
    @Accessor("compiledList") void maple$compiled(boolean compiled);
}
