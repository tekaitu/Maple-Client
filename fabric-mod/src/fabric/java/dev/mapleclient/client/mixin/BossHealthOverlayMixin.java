package dev.mapleclient.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.mapleclient.client.mod.BossBarHook;
import dev.mapleclient.client.mod.GameHudHook;
import dev.mapleclient.core.compose.GameArea;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.world.BossEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Boss Bar widget draws the bars in its own place. */
@Mixin(BossHealthOverlay.class)
public abstract class BossHealthOverlayMixin {
    @Shadow @Final Map<UUID, LerpingBossEvent> events;

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$bossBars(GuiGraphics graphics, CallbackInfo ci) { if (BossBarHook.take(events.values())) ci.cancel(); }

    @WrapOperation(method = "render", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/components/BossHealthOverlay;drawBar(Lnet/minecraft/client/gui/GuiGraphics;IILnet/minecraft/world/BossEvent;)V"), require = 0)
    private void maple$bossBarArea(BossHealthOverlay self, GuiGraphics graphics, int x, int y, BossEvent event, Operation<Void> original) {
        // The name stands on the bar and may be wider.
        GameHudHook.centred(GameArea.BOSS_BARS, graphics.guiWidth(), Math.max(182, Minecraft.getInstance().font.width(event.getName())), y - 9, y + 5);
        original.call(self, graphics, x, y, event);
    }
}
