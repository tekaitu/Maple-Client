package dev.mapleclient.client.compat;

import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;


import java.util.HashMap;
import java.util.Map;

/** Batches for tinted pictures in the interface. The game has them itself since 1.21.2. Render thread only.
 *  The game takes two batches of the same name for one before 1.17, so the name says which picture it is. */
public final class GuiTypes {
    private static final Map<ResourceLocation, RenderType> TEXTURED = new HashMap<>(), CROSSHAIR = new HashMap<>();

    private GuiTypes() { }

    public static RenderType textured(ResourceLocation picture) {
        RenderType type = TEXTURED.get(picture);
        if (type == null) TEXTURED.put(picture, type = new Batch("maple_gui_textured " + picture, picture, RenderSystem::defaultBlendFunc));
        return type;
    }

    /** Turns what is behind it to its opposite, as the game's crosshair does. */
    public static RenderType crosshair(ResourceLocation picture) {
        RenderType type = CROSSHAIR.get(picture);
        if (type == null) CROSSHAIR.put(picture, type = new Batch("maple_crosshair " + picture, picture, GuiTypes::invert));
        return type;
    }

    public static void invert() {
        RenderSystem.blendFuncSeparate(SourceFactor.ONE_MINUS_DST_COLOR, DestFactor.ONE_MINUS_SRC_COLOR, SourceFactor.ONE, DestFactor.ZERO);
    }

    private static final class Batch extends RenderType {
        Batch(String name, ResourceLocation picture, Runnable blend) {
            super(name, DefaultVertexFormat.POSITION_TEX_COLOR, 7, 1536, false, false, () -> {
                RenderSystem.enableTexture();
                Minecraft.getInstance().getTextureManager().bind(picture);
                RenderSystem.color4f(1, 1, 1, 1);
                RenderSystem.shadeModel(7425);
                // The game leaves out everything that is less than a tenth visible; faint surfaces and soft edges need it.
                RenderSystem.disableAlphaTest();
                RenderSystem.enableBlend();
                blend.run();
                RenderSystem.enableDepthTest();
                RenderSystem.depthFunc(515);
            }, () -> {
                RenderSystem.enableAlphaTest();
                RenderSystem.shadeModel(7424);
                RenderSystem.disableDepthTest();
                RenderSystem.disableBlend();
                RenderSystem.defaultBlendFunc();
            });
        }
    }
}
