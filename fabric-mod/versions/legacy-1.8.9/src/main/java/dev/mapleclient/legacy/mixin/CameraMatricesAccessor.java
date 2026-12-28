package dev.mapleclient.legacy.mixin;

import net.minecraft.client.render.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.nio.FloatBuffer;

/** The matrices the world is drawn with, which the game reads back once in every frame. */
@Mixin(Camera.class)
public interface CameraMatricesAccessor {
    @Accessor("MODEL_MATRIX") static FloatBuffer maple$model() { throw new AssertionError(); }
    @Accessor("PROJECTION_MATRIX") static FloatBuffer maple$projection() { throw new AssertionError(); }
}
