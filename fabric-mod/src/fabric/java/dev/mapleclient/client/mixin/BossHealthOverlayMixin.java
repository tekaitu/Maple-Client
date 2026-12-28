package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.BossBarHook;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.UUID;

/** The Boss Bar widget draws the bars in its own place. */
@Mixin(BossHealthOverlay.class)
public abstract class BossHealthOverlayMixin {
    @Shadow @Final Map<UUID, LerpingBossEvent> events;

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$bossBars(GuiGraphics graphics, CallbackInfo ci) { if (BossBarHook.take(events.values())) ci.cancel(); }
}
