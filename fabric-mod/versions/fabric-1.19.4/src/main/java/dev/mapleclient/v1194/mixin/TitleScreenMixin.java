package dev.mapleclient.v1194.mixin;

import dev.mapleclient.v1194.ui.Maple1194DashboardScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds a single Maple entry while preserving the vanilla title screen and panorama. */
@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen {
    protected TitleScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void maple$addDashboardEntry(CallbackInfo callback) {
        int x = Math.max(10, width - 112);
        int y = Math.max(10, height - 32);
        addRenderableWidget(Button.builder(Component.literal("Maple Client"), button ->
            Minecraft.getInstance().setScreen(new Maple1194DashboardScreen((Screen) (Object) this)))
            .bounds(x, y, 100, 20).build());
    }
}
