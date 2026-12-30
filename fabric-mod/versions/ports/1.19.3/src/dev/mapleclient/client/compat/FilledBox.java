package dev.mapleclient.client.compat;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;

/** The batch for the see-through sides of a box in the world. The game has one itself since 1.19.4. */
public final class FilledBox extends RenderType {
    public static final RenderType TYPE = new FilledBox();

    private FilledBox() {
        super("maple_filled_box", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.TRIANGLE_STRIP, 131072, false, true, () -> {
            com.mojang.blaze3d.systems.RenderSystem.setShader(GameRenderer::getPositionColorShader);
            VIEW_OFFSET_Z_LAYERING.setupRenderState();
            TRANSLUCENT_TRANSPARENCY.setupRenderState();
        }, () -> {
            TRANSLUCENT_TRANSPARENCY.clearRenderState();
            VIEW_OFFSET_Z_LAYERING.clearRenderState();
        });
    }
}
