package dev.mapleclient.client.mixin;

import dev.mapleclient.client.runtime.MapleHooks;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The way into Maple from Minecraft's own title screen, for players who switched Maple's off. */
@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen {
    protected TitleScreenMixin(Component title) { super(title); }

    @Inject(method = "init", at = @At("TAIL"), require = 0)
    private void maple$addButton(CallbackInfo ci) { MapleHooks.onScreenInit(this, this::addRenderableWidget); }
}
