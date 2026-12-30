package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.font.GlyphProvider;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Map;

/**
 * Letters that Maple's text fonts do not have come from Minecraft's font. Since 1.20 a font can say so itself. The first entry of a list stands
 * for missing letters and the last one is asked first. The pictures are shared, not loaded again.
 */
@Mixin(targets = "net.minecraft.client.gui.font.FontManager$1")
public abstract class FontManagerMixin {
    @Inject(method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V", at = @At("HEAD"), require = 0)
    private void maple$otherLetters(Map<ResourceLocation, List<GlyphProvider>> fonts, ResourceManager resources, ProfilerFiller profiler, CallbackInfo ci) {
        List<GlyphProvider> vanilla = fonts.get(Minecraft.DEFAULT_FONT);
        if (vanilla == null || vanilla.size() < 2) return;
        fonts.forEach((name, font) -> {
            if (name.getNamespace().equals("maple_core") && name.getPath().startsWith("ui") && !font.isEmpty()) font.addAll(1, vanilla.subList(1, vanilla.size()));
        });
    }
}
