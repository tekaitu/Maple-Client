package dev.mapleclient.client.runtime;

import net.minecraft.client.KeyMapping;

/**
 * Duck interface mixed into {@code net.minecraft.client.Options} by {@code OptionsMixin}
 * so Maple can append key mappings onto the {@code final} {@code Options.keyMappings} field
 * through Mixin's {@code @Mutable @Shadow} without reflection or unsafe memory access.
 */
public interface MapleOptionsAccess {
    void maple$setKeyMappings(KeyMapping[] keyMappings);
}
