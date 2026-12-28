package dev.mapleclient.legacy.mixin;

import dev.mapleclient.core.pack.PackOrganizerMod;
import dev.mapleclient.legacy.hud.LegacyModContext;
import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.gui.screen.ResourcePackScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.resourcepack.ResourcePackWidget;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.lwjgl.input.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Pack Organizer: a search field and a sort button above the packs to choose from. The game's list keeps what it shows in
 * {@code availablePackList}, so packs that the search leaves out wait in a list of our own. The chosen packs are never touched.
 */
@Mixin(ResourcePackScreen.class)
public abstract class ResourcePackScreenMixin extends Screen {
    @Unique private static final int SORT = 2742;
    @Shadow private List<ResourcePackWidget> availablePackList;
    @Shadow private boolean dirty;
    @Unique private final List<ResourcePackWidget> maple$left = new ArrayList<ResourcePackWidget>();
    @Unique private TextFieldWidget maple$search;
    @Unique private boolean maple$arrange;

    @Inject(method = "init", at = @At("TAIL"))
    private void maple$addControls(CallbackInfo ci) {
        // The game has just listed the packs anew, unless the player already moved some.
        if (!dirty) maple$left.clear();
        String text = maple$search == null ? "" : maple$search.getText();
        maple$search = null;
        if (!LegacyMods.PACKS.enabled(LegacyModContext.INSTANCE.config())) return;
        int x = Math.max(4, width / 2 - 203), right = Math.min(width - 4, width / 2 + 203);
        maple$search = new TextFieldWidget(0, textRenderer, x, 11, width / 2 - 64 - x, 16);
        maple$search.setText(text);
        maple$search.setFocused(true);
        buttons.add(new ButtonWidget(SORT, right - 80, 9, 80, 20, LegacyMods.PACKS.button(LegacyModContext.INSTANCE.config())));
        Keyboard.enableRepeatEvents(true);
        maple$arrange = true;
    }

    /** The game calls this before it has moved the pack, so the work waits for the next frame. */
    @Inject(method = "markDirty", at = @At("TAIL"))
    private void maple$moved(CallbackInfo ci) { maple$arrange = true; }

    @Inject(method = "render", at = @At("HEAD"))
    private void maple$arrange(int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (!maple$arrange || maple$search == null) return;
        maple$arrange = false;
        List<ResourcePackWidget> all = new ArrayList<ResourcePackWidget>(availablePackList);
        all.addAll(maple$left);
        availablePackList.clear();
        maple$left.clear();
        for (ResourcePackWidget pack : LegacyMods.PACKS.sorted(LegacyModContext.INSTANCE.config(), all, LegacyMods.PACK_FILES))
            (PackOrganizerMod.matches(LegacyMods.PACK_FILES.name(pack), maple$search.getText()) ? availablePackList : maple$left).add(pack);
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void maple$drawSearch(int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (maple$search == null) return;
        maple$search.render();
        if (maple$search.getText().isEmpty())
            textRenderer.drawWithShadow("Search...", maple$search.x + (maple$search.isFocused() ? 11 : 4), maple$search.y + 4, 0x707070);
        else if (availablePackList.isEmpty()) drawCenteredString(textRenderer, "No pack is called that", width / 2 - 104, height / 2 - 10, 0x808080);
    }

    @Inject(method = "buttonClicked", at = @At("HEAD"), cancellable = true)
    private void maple$sort(ButtonWidget button, CallbackInfo ci) {
        if (button.id != SORT) return;
        LegacyMods.PACKS.next(LegacyModContext.INSTANCE.config());
        button.message = LegacyMods.PACKS.button(LegacyModContext.INSTANCE.config());
        maple$arrange = true;
        ci.cancel();
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"))
    private void maple$click(int mouseX, int mouseY, int button, CallbackInfo ci) {
        if (maple$search != null) maple$search.mouseClicked(mouseX, mouseY, button);
    }

    @Override protected void keyPressed(char typed, int key) {
        if (maple$search != null && maple$search.keyPressed(typed, key)) maple$arrange = true;
        else super.keyPressed(typed, key);
    }

    @Override public void tick() {
        super.tick();
        if (maple$search != null) maple$search.tick();
    }

    @Override public void removed() {
        super.removed();
        Keyboard.enableRepeatEvents(false);
    }
}
