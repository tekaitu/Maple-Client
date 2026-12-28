package dev.mapleclient.legacy.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.io.File;

/** The file of a resource pack, for its age. */
@Mixin(targets = "net.minecraft.client.resource.ResourcePackLoader$Entry")
public interface ResourcePackEntryAccessor {
    @Accessor("resourcePackFile") File maple$file();
}
