package dev.mapleclient.client.mixin;

import net.minecraft.client.gui.components.AbstractSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Replaces the 2-line {@code maple_core.accesswidener} so partner server rows can be appended to and
 * removed from the Multiplayer server list without requiring a Fabric access widener.
 */
@Mixin(AbstractSelectionList.class)
public interface AbstractSelectionListAccessor {
    @Invoker("addEntry")
    int maple$addEntry(AbstractSelectionList.Entry<?> entry);

    @Invoker("removeEntry")
    void maple$removeEntry(AbstractSelectionList.Entry<?> entry);
}
