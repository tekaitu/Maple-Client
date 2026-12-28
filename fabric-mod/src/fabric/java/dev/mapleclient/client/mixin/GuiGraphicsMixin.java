package dev.mapleclient.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.client.render.ElementSink;
import dev.mapleclient.client.ui.ServerListLook;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.joml.Vector2ic;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lets Maple draw a whole shape as one element, inside the open clip. Scrollable Tooltips: moves a tooltip that is taller than the screen. Shiny Potions: the colour behind a potion.
 * The server list: text in the colours of the theme. */
@Mixin(GuiGraphics.class)
public abstract class GuiGraphicsMixin implements ElementSink {
    @Shadow @Final GuiRenderState guiRenderState;
    @Unique private ScreenRectangle maple$clip;

    @Override public void maple$submit(GuiElementRenderState element) { guiRenderState.submitGuiElement(element); }

    @Override public ScreenRectangle maple$clip() { return maple$clip; }

    @ModifyExpressionValue(method = "enableScissor", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphics$ScissorStack;push(Lnet/minecraft/client/gui/navigation/ScreenRectangle;)Lnet/minecraft/client/gui/navigation/ScreenRectangle;"))
    private ScreenRectangle maple$clipOpened(ScreenRectangle clip) { return maple$clip = clip; }

    @ModifyExpressionValue(method = "disableScissor", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphics$ScissorStack;pop()Lnet/minecraft/client/gui/navigation/ScreenRectangle;"))
    private ScreenRectangle maple$clipClosed(ScreenRectangle outer) { return maple$clip = outer; }

    @Redirect(method = "renderTooltip", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;positionTooltip(IIIIII)Lorg/joml/Vector2ic;"))
    private Vector2ic maple$placeTooltip(ClientTooltipPositioner positioner, int screenWidth, int screenHeight, int x, int y, int width, int height) {
        return PvpHooks.placeTooltip(positioner.positionTooltip(screenWidth, screenHeight, x, y, width, height), width, height, screenHeight);
    }

    @Inject(method = "drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$serverListText(Font font, FormattedCharSequence line, int x, int y, int color, boolean shadow, CallbackInfo ci) {
        if (ServerListLook.write((GuiGraphics) (Object) this, font, line, x, y, color)) ci.cancel();
    }

    @Inject(method = "renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;III)V", at = @At("HEAD"), require = 0)
    private void maple$behindItem(LivingEntity owner, Level level, ItemStack stack, int x, int y, int seed, CallbackInfo ci) {
        PvpHooks.behindItem((GuiGraphics) (Object) this, stack, x, y);
    }
}
