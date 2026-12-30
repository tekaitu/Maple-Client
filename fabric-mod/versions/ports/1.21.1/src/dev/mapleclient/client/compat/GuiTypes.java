package dev.mapleclient.client.compat;

import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Batches for tinted pictures in the interface. The game has them itself since 1.21.2. Render thread only. */
public final class GuiTypes {
    private static final Map<ResourceLocation, RenderType> TEXTURED = new HashMap<>(), CROSSHAIR = new HashMap<>();

    private static net.minecraft.client.renderer.ShaderInstance shader;
    private static boolean missing;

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

    /** Up to 1.21.1 the game's own shader leaves out everything that is less than a tenth visible, so faint surfaces need this one. */
    private static net.minecraft.client.renderer.ShaderInstance shader() {
        if (shader == null && !missing) {
            try {
                shader = new net.minecraft.client.renderer.ShaderInstance(Minecraft.getInstance().getResourceManager(), "maple_shape", DefaultVertexFormat.POSITION_TEX_COLOR);
            } catch (IOException | RuntimeException e) {
                missing = true;
                LoggerFactory.getLogger("Maple").warn("Maple's shader for faint surfaces could not be used; Minecraft's own is used.", e);
            }
        }
        return shader != null ? shader : GameRenderer.getPositionTexColorShader();
    }

    private static final class Batch extends RenderType {
        Batch(String name, ResourceLocation picture, Runnable blend) {
            super(name, DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 1536, false, false, () -> {
                RenderSystem.setShaderTexture(0, picture);
                RenderSystem.setShader(GuiTypes::shader);
                RenderSystem.enableBlend();
                blend.run();
                RenderSystem.enableDepthTest();
                RenderSystem.depthFunc(515);
            }, () -> {
                RenderSystem.disableDepthTest();
                RenderSystem.disableBlend();
                RenderSystem.defaultBlendFunc();
            });
        }
    }
}
