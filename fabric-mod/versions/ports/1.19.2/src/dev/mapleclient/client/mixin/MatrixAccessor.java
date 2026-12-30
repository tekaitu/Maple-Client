package dev.mapleclient.client.mixin;

import com.mojang.math.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The numbers of Minecraft's own matrix, named by row and column. */
@Mixin(Matrix4f.class)
public interface MatrixAccessor {
    @Accessor("m00") float maple$m00();
    @Accessor("m10") float maple$m10();
    @Accessor("m11") float maple$m11();
    @Accessor("m03") float maple$x();
    @Accessor("m13") float maple$y();
    @Accessor("m03") void maple$x(float x);
    @Accessor("m13") void maple$y(float y);
}
