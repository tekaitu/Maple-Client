package dev.mapleclient.legacy.mixin;

import net.minecraft.client.gui.RotatingCubeMapRenderer;
import net.minecraft.client.gui.screen.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Minecraft's moving background, without its buttons and its name. */
@Mixin(TitleScreen.class)
public interface TitleScreenAccessor {
    @Accessor("PANORAMA_CUBE_FACES") RotatingCubeMapRenderer maple$panorama();
}
