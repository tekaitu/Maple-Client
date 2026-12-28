package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.Path;
import java.util.stream.Stream;

/** Pack Organizer: the packs to choose from in the player's order, and a button beside the game's search field to change it. */
@Mixin(PackSelectionScreen.class)
public abstract class PackSelectionScreenMixin extends Screen {
    @Shadow @Nullable private EditBox search;
    @Shadow @Final private Path packDir;
    @Shadow private void populateLists(@Nullable PackSelectionModel.EntryBase moved) { }
    @Unique @Nullable private Button maple$sort;

    private PackSelectionScreenMixin(Component title) { super(title); }

    @Redirect(method = {"populateLists", "updateFilteredEntries"}, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/screens/packs/PackSelectionModel;getUnselected()Ljava/util/stream/Stream;"))
    private Stream<PackSelectionModel.Entry> maple$sorted(PackSelectionModel model) { return PvpHooks.sortedPacks(model.getUnselected(), packDir); }

    @Inject(method = "init", at = @At("TAIL"))
    private void maple$button(CallbackInfo ci) {
        maple$sort = !PvpHooks.sortsPacks() ? null : addRenderableWidget(Button.builder(PvpHooks.packOrder(), button -> {
            PvpHooks.nextPackOrder();
            button.setMessage(PvpHooks.packOrder());
            populateLists(null);
        }).build());
        maple$place(ci);
    }

    @Inject(method = "repositionElements", at = @At("TAIL"))
    private void maple$place(CallbackInfo ci) {
        if (maple$sort == null || search == null) return;
        int x = search.getRight() + 4;
        maple$sort.setRectangle(Math.min(84, width - x - 4), search.getHeight(), x, search.getY());
    }
}
