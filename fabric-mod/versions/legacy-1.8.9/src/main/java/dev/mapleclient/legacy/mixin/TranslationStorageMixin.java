package dev.mapleclient.legacy.mixin;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.minecraft.client.resource.language.TranslationStorage;
import net.minecraft.resource.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** Adds Maple's names for its keys. 1.8.9 does not look for language files inside mods, and not in the JSON format. */
@Mixin(TranslationStorage.class)
public abstract class TranslationStorageMixin {
    @Shadow Map<String, String> translations;

    @Inject(method = "load(Lnet/minecraft/resource/ResourceManager;Ljava/util/List;)V", at = @At("RETURN"))
    private void maple$addNames(ResourceManager resources, List<String> languages, CallbackInfo ci) {
        try (InputStream in = TranslationStorageMixin.class.getResourceAsStream("/assets/maple_core/lang/en_us.json")) {
            if (in == null) return;
            for (Map.Entry<String, JsonElement> entry : new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().entrySet())
                translations.put(entry.getKey(), entry.getValue().getAsString());
        } catch (IOException | RuntimeException unreadable) {
            System.err.println("[Maple] Could not read the names of Maple's keys: " + unreadable);
        }
    }
}
