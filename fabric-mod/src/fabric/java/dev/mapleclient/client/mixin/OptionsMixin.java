package dev.mapleclient.client.mixin;

import dev.mapleclient.client.runtime.MapleHooks;
import dev.mapleclient.client.runtime.MapleOptionsAccess;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Appends Maple's registered {@link KeyMapping}s onto {@link Options#keyMappings} before {@code options.txt}
 * is parsed, replacing Fabric API's {@code KeyBindingHelper}.
 */
@Mixin(Options.class)
public abstract class OptionsMixin implements MapleOptionsAccess {
    @Shadow @Final @Mutable public KeyMapping[] keyMappings;

    @Inject(method = "load", at = @At("HEAD"), require = 0)
    private void maple$appendKeyMappings(CallbackInfo ci) {
        this.keyMappings = MapleHooks.appendKeyMappings(this.keyMappings);
    }

    @Override
    public void maple$setKeyMappings(KeyMapping[] keyMappings) {
        this.keyMappings = keyMappings;
    }
}
