package dev.mapleclient.client.mixin;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.ClientBrandRetriever;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Appends Maple's real mod metadata version at Minecraft's vanilla client-brand source. */
@Mixin(ClientBrandRetriever.class)
public abstract class ClientBrandRetrieverMixin {
    @Inject(method = "getClientModName()Ljava/lang/String;", at = @At("RETURN"), cancellable = true, require = 0)
    private static void maple$appendClientBrand(CallbackInfoReturnable<String> cir) {
        String existing = cir.getReturnValue();
        if (existing != null && existing.startsWith("MapleClient:v")) return;

        String version = FabricLoader.getInstance().getModContainer("maple_core")
            .map(container -> container.getMetadata().getVersion().getFriendlyString())
            .orElse("unknown");
        String brand = "MapleClient:v" + version;
        if (existing != null && !existing.isBlank()) {
            brand += "," + existing.trim();
        }
        cir.setReturnValue(brand);
    }
}
