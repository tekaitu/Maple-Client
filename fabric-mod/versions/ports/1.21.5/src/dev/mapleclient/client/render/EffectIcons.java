package dev.mapleclient.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

/** The pictures of potion effects. Up to 1.21.5 they are not among the interface's pictures but in a sheet of their own. */
public final class EffectIcons {
    private EffectIcons() { }

    /** @return false when there is no such effect */
    public static boolean draw(GuiGraphics g, String name, int x, int y, int size) {
        var effect = BuiltInRegistries.MOB_EFFECT.get(ResourceLocation.fromNamespaceAndPath("minecraft", name));
        if (effect.isEmpty()) return false;
        g.blitSprite(RenderType::guiTextured, Minecraft.getInstance().getMobEffectTextures().get(effect.get()), x, y, size, size);
        return true;
    }
}
