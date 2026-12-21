package dev.mapleclient.client.mixin;

import dev.mapleclient.client.runtime.MapleHooks;
import net.minecraft.client.ClientBrandRetriever;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Reports Maple Client's authentic client brand identifier in F3 / server brand packets.
 */
@Mixin(ClientBrandRetriever.class)
public abstract class ClientBrandRetrieverMixin {
    @Inject(method = "getClientModName", at = @At("HEAD"), cancellable = true, require = 0)
    private static void maple$clientBrandName(CallbackInfoReturnable<String> cir) {
        cir.setReturnValue(MapleHooks.clientBrand());
    }
}
