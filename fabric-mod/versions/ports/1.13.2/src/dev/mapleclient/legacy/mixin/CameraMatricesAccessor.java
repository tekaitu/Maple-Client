package dev.mapleclient.legacy.mixin;

import net.minecraft.client.render.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.nio.FloatBuffer;

/** The matrices the world is drawn with. Since this version the game reads them back once in every frame to know what is in view. */
@Mixin(Frustum.class)
public interface CameraMatricesAccessor {
    @Accessor("instance") static Frustum maple$view() { throw new AssertionError(); }
    @Accessor("modelBuffer") FloatBuffer maple$model();
    @Accessor("projectionBuffer") FloatBuffer maple$projection();
}
