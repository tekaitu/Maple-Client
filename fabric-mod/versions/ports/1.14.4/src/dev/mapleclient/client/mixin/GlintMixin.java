package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.renderer.entity.ItemRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Enchantment Glint on items, in hands, menus and the world. The game draws the item twice more in the colour of the shine. */
@Mixin(ItemRenderer.class)
public abstract class GlintMixin {
    @Inject(method = "renderFoilLayer", at = @At("HEAD"), cancellable = true, require = 0)
    private static void maple$hideGlint(CallbackInfo ci) {
        if (PvpHooks.glintHidden()) ci.cancel();
        else if (PvpHooks.glintColored()) {
            // Shields and tridents take the colour that is set; everything else brings its own, see below.
            int rgb = PvpHooks.glintColor();
            GlStateManager.color4f((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, 1);
        }
    }

    @ModifyVariable(method = "renderModelLists(Lnet/minecraft/client/resources/model/BakedModel;I)V", at = @At("HEAD"), argsOnly = true, require = 0)
    private int maple$glintColor(int color) { return color == 0xFF8040CC && PvpHooks.glintColored() ? 0xFF000000 | PvpHooks.glintColor() : color; }
}
