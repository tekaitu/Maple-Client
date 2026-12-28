package dev.mapleclient.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import dev.mapleclient.core.render.CornerMask;
import dev.mapleclient.core.render.ShelfPacker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.texture.DynamicTexture;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The top left corners of rounded shapes as white pictures, drawn once per (radius, thickness) and kept together in a few
 * textures. Every texture also has a white spot for the straight parts, so a whole shape needs only one of them.
 */
public final class CornerTextures {
    private static final int SIZE = 256;
    /** Larger corners are drawn stretched. Two of this size and their gaps fit side by side. */
    private static final int MAX_RADIUS = 96;
    /** Reached only by shapes that keep changing their size; then all pictures are drawn again. */
    private static final int MAX_PAGES = 12;
    private static final int SPOT = 4;
    /** The middle of the white spot, for both texture coordinates. */
    static final float WHITE = SPOT / 2f / SIZE;

    record Mask(Page page, float u0, float v0, float u1, float v1) { }

    static final class Page {
        private final NativeImage image = new NativeImage(SIZE, SIZE, true);
        private final DynamicTexture texture;
        private final TextureSetup setup;
        private final ShelfPacker packer = new ShelfPacker(SIZE);

        Page() {
            packer.place(SPOT + 1, SPOT + 1);
            for (int y = 0; y < SPOT; y++) for (int x = 0; x < SPOT; x++) image.setPixel(x, y, 0xFFFFFFFF);
            texture = new DynamicTexture(() -> "Maple corners", image);
            setup = TextureSetup.singleTexture(texture.getTextureView(), texture.getSampler());
        }

        TextureSetup setup() { return setup; }

        /** Null when this texture is full. */
        Mask draw(int r, int t) {
            if (!packer.place(r + 1, r + 1)) return null;
            int left = packer.x(), top = packer.y();
            int[] alpha = CornerMask.topLeft(r, t);
            for (int y = 0; y < r; y++) for (int x = 0; x < r; x++) image.setPixel(left + x, top + y, (alpha[y * r + x] << 24) | 0xFFFFFF);
            texture.upload();
            return new Mask(this, left / (float) SIZE, top / (float) SIZE, (left + r) / (float) SIZE, (top + r) / (float) SIZE);
        }
    }

    private static final Map<Integer, Mask> MASKS = new HashMap<>();
    private static final List<Page> PAGES = new ArrayList<>();
    private static boolean clearing;
    private CornerTextures() { }

    /** A texture for shapes without round corners. */
    static Page white() {
        if (PAGES.isEmpty()) PAGES.add(new Page());
        return PAGES.get(PAGES.size() - 1);
    }

    static Mask get(int r, int t) {
        if (r > MAX_RADIUS) {
            t = t == 0 ? 0 : Math.max(1, Math.round(t * (float) MAX_RADIUS / r));
            r = MAX_RADIUS;
        }
        int key = r * 1024 + t;
        Mask mask = MASKS.get(key);
        if (mask != null) return mask;
        mask = white().draw(r, t);
        if (mask == null) {
            Page page = new Page();
            PAGES.add(page);
            mask = page.draw(r, t);
            if (PAGES.size() > MAX_PAGES && !clearing) {
                // Not now: what is already on the screen still needs its texture until the frame has been drawn.
                clearing = true;
                Minecraft client = Minecraft.getInstance();
                client.schedule(() -> clearAll(client));
            }
        }
        MASKS.put(key, mask);
        return mask;
    }

    /** Releases the textures on reload or shutdown. Must run on Minecraft's render thread, between two frames. */
    public static void clearAll(Minecraft client) {
        if (client == null) return;
        if (!client.isSameThread()) { client.execute(() -> clearAll(client)); return; }
        clearing = false;
        for (Page page : PAGES) page.texture.close();
        PAGES.clear();
        MASKS.clear();
    }
}
