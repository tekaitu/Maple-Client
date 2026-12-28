package dev.mapleclient.legacy.mixin;

import net.minecraft.client.gui.screen.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Minecraft's moving background, without its buttons and its name. */
@Mixin(TitleScreen.class)
public interface TitleScreenAccessor {
    @Invoker("renderBackground") void maple$panorama(int mouseX, int mouseY, float partialTicks);
}
