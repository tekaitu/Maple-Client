package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.texture.TextureManager;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Enchantment Glint on items, in hands, menus and the world. Shiny Potions: the colour behind a potion. */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {
    @Inject(method = "renderGlint", at = @At("HEAD"), cancellable = true)
    private static void maple$hideGlint(TextureManager textures, Runnable item, int size, CallbackInfo ci) { if (LegacyMods.glintHidden()) ci.cancel(); }

    @Inject(method = "renderInGuiWithOverrides", at = @At("HEAD"))
    private void maple$behindItem(ItemStack stack, int x, int y, CallbackInfo ci) { LegacyMods.behindItem(stack, x, y); }

    /** The game draws an item in one colour only for its glint. */
    @ModifyVariable(method = "renderBakedItemModel(Lnet/minecraft/client/render/model/BakedModel;I)V", at = @At("HEAD"), argsOnly = true)
    private int maple$glintColor(int vanilla) { return LegacyMods.glintColor(vanilla); }
}
