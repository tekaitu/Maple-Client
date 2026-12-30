package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.resourcepacks.ResourcePackSelectScreen;
import net.minecraft.client.gui.screens.resourcepacks.lists.AvailableResourcePackList;
import net.minecraft.client.gui.screens.resourcepacks.lists.ResourcePackList;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

/** Pack Organizer: the packs to choose from in the player's order, and a button above them to change it. The page keeps its own list here. */
@Mixin(ResourcePackSelectScreen.class)
public abstract class PackSelectionScreenMixin extends Screen {
    @Shadow private AvailableResourcePackList availableResourcePackList;

    private PackSelectionScreenMixin(Component title) { super(title); }

    @Unique private void maple$sort() {
        List<ResourcePackList.ResourcePackEntry> shown = availableResourcePackList.children();
        List<ResourcePackList.ResourcePackEntry> sorted = PvpHooks.sortedPacks(new ArrayList<>(shown), minecraft.getResourcePackDirectory().toPath());
        shown.clear();
        shown.addAll(sorted);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void maple$button(CallbackInfo ci) {
        if (!PvpHooks.sortsPacks()) return;
        maple$sort();
        addButton(new Button(width / 2 - 4 - 84, 32 - 18, 84, 16, PvpHooks.packOrder(), button -> {
            PvpHooks.nextPackOrder();
            button.setMessage(PvpHooks.packOrder());
            maple$sort();
        }));
    }

    @Inject(method = "deselect", at = @At("TAIL"))
    private void maple$putBack(CallbackInfo ci) { if (PvpHooks.sortsPacks()) maple$sort(); }
}
