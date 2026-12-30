package dev.mapleclient.legacy.mixin;

import dev.mapleclient.core.pack.PackOrganizerMod;
import dev.mapleclient.legacy.hud.LegacyModContext;
import dev.mapleclient.legacy.input.Keyboard;
import dev.mapleclient.legacy.mod.LegacyMods;
import dev.mapleclient.legacy.ui.PressButton;
import net.minecraft.client.gui.screen.ResourcePackScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.resourcepack.AvailableResourcePackListWidget;
import net.minecraft.client.gui.screen.resourcepack.ResourcePackWidget;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Pack Organizer: a search field and a sort button above the packs to choose from. Packs that the search leaves out of the game's list wait in a
 * list of our own. The chosen packs are never touched.
 */
@Mixin(ResourcePackScreen.class)
public abstract class ResourcePackScreenMixin extends Screen {
    @Shadow private AvailableResourcePackListWidget availablePacks;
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
        ButtonWidget[] sort = new ButtonWidget[1];
        sort[0] = method_2219(new PressButton(2742, right - 80, 9, 80, 20, LegacyMods.PACKS.button(LegacyModContext.INSTANCE.config()), () -> {
            LegacyMods.PACKS.next(LegacyModContext.INSTANCE.config());
            sort[0].message = LegacyMods.PACKS.button(LegacyModContext.INSTANCE.config());
            maple$arrange = true;
        }));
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
        List<ResourcePackWidget> shown = availablePacks.method_1968(), all = new ArrayList<ResourcePackWidget>(shown);
        all.addAll(maple$left);
        shown.clear();
        maple$left.clear();
        for (ResourcePackWidget pack : LegacyMods.PACKS.sorted(LegacyModContext.INSTANCE.config(), all, LegacyMods.PACK_FILES)) {
            if (PackOrganizerMod.matches(LegacyMods.PACK_FILES.name(pack), maple$search.getText())) availablePacks.method_2690(pack);
            else maple$left.add(pack);
        }
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void maple$drawSearch(int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (maple$search == null) return;
        maple$search.render(mouseX, mouseY, delta);
        if (maple$search.getText().isEmpty())
            textRenderer.drawWithShadow("Search...", maple$search.x + (maple$search.isFocused() ? 11 : 4), maple$search.y + 4, 0x707070);
        else if (availablePacks.method_1968().isEmpty()) drawCenteredString(textRenderer, "No pack is called that", width / 2 - 104, height / 2 - 10, 0x808080);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        return maple$search != null && maple$search.mouseClicked(x, y, button) || super.mouseClicked(x, y, button);
    }

    @Override public boolean keyPressed(int key, int scancode, int modifiers) {
        if (key == Keyboard.KEY_ESCAPE || maple$search == null || !maple$search.keyPressed(key, scancode, modifiers)) return super.keyPressed(key, scancode, modifiers);
        maple$arrange = true;
        return true;
    }

    @Override public boolean charTyped(char typed, int modifiers) {
        if (maple$search == null || !maple$search.charTyped(typed, modifiers)) return super.charTyped(typed, modifiers);
        maple$arrange = true;
        return true;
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
