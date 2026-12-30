package dev.mapleclient.client.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.mapleclient.client.render.ElementSink;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;

/**
 * What Maple draws the interface with. Minecraft has a class of this name since 1.20; before, it handed a {@link PoseStack} to everything that
 * draws, and drew at once. So whoever gets that stack from the game takes the graphics from {@link #of} and calls {@link #flush} at the end:
 * what Maple has collected must be on the screen before the game draws the next thing. Render thread only.
 */
public final class GuiGraphics implements ElementSink {
    private static final Vanilla VANILLA = new Vanilla();
    private static GuiGraphics last;

    /** Minecraft's own drawing, of which some was only open to its own classes. */
    private static final class Vanilla extends GuiComponent {
        void gradient(PoseStack pose, int left, int top, int right, int bottom, int from, int to) { fillGradient(pose, left, top, right, bottom, from, to); }
        void picture(PoseStack pose, int x, int y, int u, int v, int width, int height) { blit(pose, x, y, u, v, width, height); }
    }

    private final Minecraft minecraft = Minecraft.getInstance();
    private final MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
    private final ArrayDeque<ScreenRectangle> clips = new ArrayDeque<>();
    private final PoseStack pose;

    private GuiGraphics(PoseStack pose) { this.pose = pose; }

    public static GuiGraphics of(PoseStack pose) {
        if (last == null || last.pose != pose) last = new GuiGraphics(pose);
        return last;
    }

    public PoseStack pose() { return pose; }
    public int guiWidth() { return minecraft.getWindow().getGuiScaledWidth(); }
    public int guiHeight() { return minecraft.getWindow().getGuiScaledHeight(); }
    public MultiBufferSource.BufferSource bufferSource() { return buffers; }
    @Override public MultiBufferSource.BufferSource maple$buffers() { return buffers; }
    @Override public ScreenRectangle maple$clip() { return clips.peekLast(); }

    public void flush() {
        RenderSystem.disableDepthTest();
        buffers.endBatch();
        RenderSystem.enableDepthTest();
    }

    public void fill(int left, int top, int right, int bottom, int color) { fill(left, top, right, bottom, 0, color); }

    public void fill(int left, int top, int right, int bottom, int depth, int color) {
        flush();
        pose.pushPose();
        pose.translate(0, 0, depth);
        GuiComponent.fill(pose, left, top, right, bottom, color);
        pose.popPose();
        RenderSystem.enableBlend();
    }

    public void fillGradient(int left, int top, int right, int bottom, int from, int to) {
        flush();
        VANILLA.gradient(pose, left, top, right, bottom, from, to);
        RenderSystem.enableBlend();
    }

    public void blit(ResourceLocation picture, int x, int y, int u, int v, int width, int height) {
        flush();
        RenderSystem.setShaderTexture(0, picture);
        VANILLA.picture(pose, x, y, u, v, width, height);
    }

    /** A part of the sheet that the game has chosen before. */
    public void blit(int x, int y, int u, int v, int width, int height) {
        flush();
        VANILLA.picture(pose, x, y, u, v, width, height);
    }

    public void blit(ResourceLocation picture, int x, int y, int width, int height, float u, float v, int partWidth, int partHeight, int pictureWidth, int pictureHeight) {
        flush();
        RenderSystem.setShaderTexture(0, picture);
        GuiComponent.blit(pose, x, y, width, height, u, v, partWidth, partHeight, pictureWidth, pictureHeight);
    }

    public int drawString(Font font, String text, int x, int y, int color) { return drawString(font, text, x, y, color, true); }
    public int drawString(Font font, Component text, int x, int y, int color) { return drawString(font, text.getVisualOrderText(), x, y, color, true); }
    public int drawString(Font font, Component text, int x, int y, int color, boolean shadow) { return drawString(font, text.getVisualOrderText(), x, y, color, shadow); }

    public int drawString(Font font, String text, int x, int y, int color, boolean shadow) {
        if (text == null) return 0;
        int end = font.drawInBatch(text, x, y, color, shadow, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        flush();
        return end;
    }

    public int drawString(Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow) {
        int end = font.drawInBatch(text, x, y, color, shadow, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        flush();
        return end;
    }

    public void renderItem(ItemStack stack, int x, int y) {
        flush();
        minecraft.getItemRenderer().renderAndDecorateItem(pose, stack, x, y);
    }

    public void enableScissor(int left, int top, int right, int bottom) {
        ScreenRectangle clip = new ScreenRectangle(left, top, right - left, bottom - top), outer = clips.peekLast();
        if (outer != null) {
            clip = clip.intersection(outer);
            if (clip == null) clip = ScreenRectangle.empty();
        }
        flush();
        clips.addLast(clip);
        clip(clip);
    }

    public void disableScissor() {
        flush();
        clips.pollLast();
        clip(clips.peekLast());
    }

    private void clip(ScreenRectangle clip) {
        if (clip == null) {
            RenderSystem.disableScissor();
            return;
        }
        var window = minecraft.getWindow();
        double scale = window.getGuiScale();
        RenderSystem.enableScissor((int) (clip.left() * scale), (int) (window.getHeight() - clip.bottom() * scale), Math.max(0, (int) (clip.width() * scale)), Math.max(0, (int) (clip.height() * scale)));
    }
}
