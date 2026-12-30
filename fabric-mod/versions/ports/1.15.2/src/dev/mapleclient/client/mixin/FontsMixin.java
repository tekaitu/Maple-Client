package dev.mapleclient.client.mixin;

import dev.mapleclient.client.compat.Texts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontManager;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Every font is an object of its own here; Maple asks for its own ones by name. */
@Mixin(Minecraft.class)
public abstract class FontsMixin implements Texts.Fonts {
    @Shadow @Final private FontManager fontManager;

    @Override public Font maple$font(ResourceLocation name) { return fontManager.get(name); }
}
