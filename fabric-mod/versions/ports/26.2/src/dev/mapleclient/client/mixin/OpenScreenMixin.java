package dev.mapleclient.client.mixin;

import dev.mapleclient.client.runtime.MapleHooks;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Shows Maple's title screen in place of the game's. Since 26.2 the open screen belongs to {@link Gui}. */
@Mixin(Gui.class)
public abstract class OpenScreenMixin {
    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true, require = 0)
    private Screen maple$replaceTitleScreen(Screen incoming) { return MapleHooks.replaceTitleScreenIfNeeded(incoming); }
}
