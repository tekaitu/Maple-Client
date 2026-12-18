package dev.mapleclient.client.mixin;

import net.fabricmc.loader.api.FabricLoader;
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
        String version = FabricLoader.getInstance()
            .getModContainer("maple_core")
            .map(c -> c.getMetadata().getVersion().getFriendlyString())
            .filter(v -> v != null && !v.isBlank() && !"${version}".equals(v))
            .orElse("1.2.0");
        cir.setReturnValue("MapleClient:v" + version + ",fabric");
    }
}
