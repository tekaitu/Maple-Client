package dev.mapleclient.client.mixin;

import net.minecraft.server.packs.repository.Pack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Pack Organizer: the pack behind a row, which tells its file. The game gives it since 1.19.4. */
@Mixin(targets = "net.minecraft.client.gui.screens.packs.PackSelectionModel$EntryBase")
public interface PackEntryAccessor {
    @Accessor("pack") Pack maple$pack();
}
