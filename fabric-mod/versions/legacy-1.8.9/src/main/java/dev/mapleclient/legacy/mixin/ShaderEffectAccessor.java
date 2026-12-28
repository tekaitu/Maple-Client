package dev.mapleclient.legacy.mixin;

import net.minecraft.client.gl.PostProcessShader;
import net.minecraft.client.gl.ShaderEffect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** The steps of an effect, to change their values while it is in use. */
@Mixin(ShaderEffect.class)
public interface ShaderEffectAccessor {
    @Accessor("passes") List<PostProcessShader> maple$passes();
}
