package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.hud.LegacyBossBar;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.BossBarHud;
import net.minecraft.client.gui.hud.ClientBossBar;
import net.minecraft.client.util.Window;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.UUID;

/** The Boss Bar widget draws the bars in its own place. */
@Mixin(BossBarHud.class)
public abstract class BossBarHudMixin {
    @Shadow @Final private Map<UUID, ClientBossBar> bossBars;

    @Inject(method = "method_1796", at = @At("HEAD"), cancellable = true)
    private void maple$bossBars(CallbackInfo ci) {
        if (LegacyBossBar.take(bossBars.values())) ci.cancel();
        else if (!bossBars.isEmpty()) LegacyBossBar.drawn(bossBars.values(), new Window(MinecraftClient.getInstance()).getHeight());
    }
}
