package dev.mapleclient.client.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/** The order of the groups in the Controls screen, which has to know every group. */
@Mixin(KeyMapping.class)
public interface KeyCategoriesAccessor {
    @Accessor("CATEGORY_SORT_ORDER")
    static Map<String, Integer> maple$order() { throw new AssertionError(); }
}
