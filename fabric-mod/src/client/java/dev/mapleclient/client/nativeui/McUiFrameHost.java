package dev.mapleclient.client.nativeui;

import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.render.SharpImages;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.Look;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.ui.UiFrameHost;
import dev.mapleclient.core.ui.UiType;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;

import java.util.Map;

/** Minecraft 1.21.11 side of a Maple-UI frame: Inter text, GUI gradients, region blur and registered textures. */
record McUiFrameHost(GuiGraphics graphics, Font font, MapleUiBlurRenderer blur,
                     Map<Integer, MapleUiNative.TextureSpec> textures,
                     MapleUiNative.HostWidgetRenderer hostWidgets) implements UiFrameHost {

    @Override public Canvas canvas() { return McCanvas.of(graphics); }

    @Override public void text(String value, float x, float y, int argb, float fontSize, int weight, int align) {
        Component component = MapleUiNative.mapleText(value, fontSize, weight);
        float left = align == ALIGN_LEFT ? x : x - font.width(component) * (align == ALIGN_CENTER ? 0.5f : 1f);
        int tx = Math.round(left);
        int ty = Math.round(y) + UiType.of(fontSize, weight).nudge;
        graphics.drawString(font, component, tx, ty, argb, false);
        // The vanilla pixel font has no medium weight; a second pass one unit across stands in for it.
        if (weight == WEIGHT_MEDIUM && Look.MINECRAFT_FONT) graphics.drawString(font, component, tx + 1, ty, argb, false);
    }

    @Override public void gradient(float x, float y, float width, float height, int startArgb, int endArgb, boolean horizontal) {
        if (horizontal) Gfx.horizontalGradient(graphics, x, y, width, height, startArgb, endArgb);
        else graphics.fillGradient(Math.round(x), Math.round(y), Math.round(x + width), Math.round(y + height), startArgb, endArgb);
    }

    @Override public void backdropBlur(float x, float y, float width, float height, float radius, float corner) {
        blur.draw(graphics, x, y, width, height, radius, corner);
    }

    @Override public void texture(int handle, float x, float y, float width, float height, int tintArgb) {
        MapleUiNative.TextureSpec texture = textures.get(handle);
        if (texture == null) return;
        if (texture.id().equals(SharpImages.LOGO)) {
            // The logo keeps its own colors; only the opacity of the tint counts.
            float size = Math.min(width, height);
            SharpImages.logo(graphics, x + (width - size) / 2, y + (height - size) / 2, size, tintArgb | 0xFFFFFF);
            return;
        }
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture.id(), Math.round(x), Math.round(y), 0.0f, 0.0f,
            Math.round(width), Math.round(height), texture.width(), texture.height(), texture.width(), texture.height(), tintArgb);
    }

    @Override public void hostWidget(int id, float x, float y, float width, float height, int flags) {
        if (hostWidgets != null) hostWidgets.render(graphics, id, x, y, width, height, flags);
    }
}
