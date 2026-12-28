package dev.mapleclient.legacy.mod;

import com.mojang.blaze3d.platform.GLX;
import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.legacy.mixin.ShaderEffectAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.GlUniform;
import net.minecraft.client.gl.PostProcessShader;
import net.minecraft.client.gl.ShaderEffect;
import net.minecraft.util.Identifier;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.opengl.GL11;

/** Colour Saturation: runs the game's own "desaturate" effect with the chosen strength. */
final class LegacySaturation {
    private static ShaderEffect effect;
    private static GlUniform strength;
    private static int width, height;
    private static boolean broken;

    private LegacySaturation() { }

    static void render(float saturation, float tickDelta) {
        MinecraftClient game = MinecraftClient.getInstance();
        Framebuffer screen = game.getFramebuffer();
        if (broken || !GLX.shadersSupported || !load(game, screen)) return;
        if (width != game.width || height != game.height) effect.setupDimensions(width = game.width, height = game.height);
        strength.set(saturation);
        GlStateManager.matrixMode(GL11.GL_TEXTURE);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        effect.render(tickDelta);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        screen.bind(true);
    }

    private static boolean load(MinecraftClient game, Framebuffer screen) {
        if (effect != null) return true;
        try {
            ShaderEffect loaded = new ShaderEffect(game.getTextureManager(), game.getResourceManager(), screen, new Identifier("shaders/post/desaturate.json"));
            for (PostProcessShader pass : ((ShaderEffectAccessor) loaded).maple$passes()) {
                GlUniform uniform = pass.getProgram().getUniformByName("Saturation");
                if (uniform != null) strength = uniform;
            }
            if (strength == null) throw new IllegalStateException("the effect has no Saturation value");
            effect = loaded;
            return true;
        } catch (Exception error) { // a resource pack can replace the effect with a broken one
            broken = true;
            LogManager.getLogger("Maple").warn("Colour Saturation is not available; the game keeps its own colours", error);
            return false;
        }
    }
}
