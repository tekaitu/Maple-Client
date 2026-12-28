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

import java.util.ArrayList;
import java.util.List;

/** One of the game's own effects over everything drawn so far, with one of its values chosen by a mod. Loaded when first used. */
final class LegacyScreenEffect {
    private final String mod, file, value;
    private final List<GlUniform> uniforms = new ArrayList<GlUniform>();
    private ShaderEffect effect;
    private int width, height;
    private boolean broken;

    /**
     * @param mod   named in the log when the effect can't be used
     * @param file  such as {@code desaturate}
     * @param value the name of the value to change in every step that has it
     */
    LegacyScreenEffect(String mod, String file, String value) { this.mod = mod; this.file = file; this.value = value; }

    /** Draws the effect and leaves the game as it is between the world and the HUD. Does nothing where the effect is not available. */
    void render(float amount, float tickDelta) {
        MinecraftClient game = MinecraftClient.getInstance();
        Framebuffer screen = game.getFramebuffer();
        if (broken || !GLX.shadersSupported || !load(game, screen)) return;
        if (width != game.width || height != game.height) effect.setupDimensions(width = game.width, height = game.height);
        for (GlUniform uniform : uniforms) uniform.set(amount);
        GlStateManager.matrixMode(GL11.GL_TEXTURE);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        effect.render(tickDelta);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        screen.bind(true);
    }

    private boolean load(MinecraftClient game, Framebuffer screen) {
        if (effect != null) return true;
        try {
            ShaderEffect loaded = new ShaderEffect(game.getTextureManager(), game.getResourceManager(), screen, new Identifier("shaders/post/" + file + ".json"));
            for (PostProcessShader pass : ((ShaderEffectAccessor) loaded).maple$passes()) {
                GlUniform uniform = pass.getProgram().getUniformByName(value);
                if (uniform != null) uniforms.add(uniform);
            }
            if (uniforms.isEmpty()) throw new IllegalStateException("the effect has no value named " + value);
            effect = loaded;
            return true;
        } catch (Exception error) { // a resource pack can replace the effect with a broken one
            broken = true;
            LogManager.getLogger("Maple").warn(mod + " is not available; the game keeps its own look", error);
            return false;
        }
    }
}
