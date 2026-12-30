package dev.mapleclient.client.compat;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/** How a batch of Maple's own drawing is set up. The game has these itself since 1.15. Render thread only. */
public class RenderType {
    private static final Map<ResourceLocation, RenderType> SOLID = new HashMap<>(), SEE_THROUGH = new HashMap<>();

    /** Slightly nearer than what it lies on. */
    protected static final State PROJECTION_LAYERING = new State(() -> {
        GlStateManager.matrixMode(5889);
        GlStateManager.pushMatrix();
        GlStateManager.scalef(1, 1, 0.999f);
        GlStateManager.matrixMode(5888);
    }, () -> {
        GlStateManager.matrixMode(5889);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(5888);
    });
    protected static final State TRANSLUCENT_TRANSPARENCY = new State(() -> {
        GlStateManager.enableBlend();
        usualBlend();
    }, GlStateManager::disableBlend);

    protected record State(Runnable setup, Runnable clear) {
        public void setupRenderState() { setup.run(); }
        public void clearRenderState() { clear.run(); }
    }

    final VertexFormat format;
    final int mode;
    private final State state;

    public RenderType(String name, VertexFormat format, int mode, int size, boolean crumbles, boolean sorted, Runnable setup, Runnable clear) {
        this.format = format;
        this.mode = mode;
        state = new State(setup, clear);
    }

    void setup() { state.setup.run(); }
    void clear() { state.clear.run(); }

    public static void usualBlend() { GlStateManager.blendFuncSeparate(SourceFactor.SRC_ALPHA, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ZERO); }

    /** On a body that the game is drawing, so the light is on already. */
    public static RenderType entityCutoutNoCull(ResourceLocation picture) { return SOLID.computeIfAbsent(picture, p -> body(p, () -> { }, () -> { })); }

    public static RenderType entityTranslucent(ResourceLocation picture) {
        return SEE_THROUGH.computeIfAbsent(picture, p -> body(p, TRANSLUCENT_TRANSPARENCY.setup, TRANSLUCENT_TRANSPARENCY.clear));
    }

    private static RenderType body(ResourceLocation picture, Runnable more, Runnable less) {
        return new RenderType("maple_body", DefaultVertexFormat.POSITION_TEX_NORMAL, 7, 1536, false, false, () -> {
            Minecraft.getInstance().getTextureManager().bind(picture);
            GlStateManager.color4f(1, 1, 1, 1);
            GlStateManager.disableCull();
            GlStateManager.enableRescaleNormal();
            more.run();
        }, less);
    }
}
