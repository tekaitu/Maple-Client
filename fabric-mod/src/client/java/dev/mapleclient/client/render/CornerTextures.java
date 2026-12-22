package dev.mapleclient.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import dev.mapleclient.core.render.CornerMask;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

import java.util.LinkedHashMap;
import java.util.Map;

/** Uploads {@link CornerMask} coverage as white textures, once per (radius, thickness), and remembers them. */
public final class CornerTextures {
    private static final int MAX_RADIUS = 64;
    private static final int MAX_CACHE_SIZE = 64;
    private static final Map<Integer, Identifier> CACHE = new LinkedHashMap<>(16, 0.75f, true);
    private static boolean lifecycleRegistered;
    private CornerTextures() { }

    public static void registerLifecycle() {
        if (lifecycleRegistered) return;
        lifecycleRegistered = true;
        Identifier id = Identifier.fromNamespaceAndPath("maple_core", "corner_texture_cache");
        ResourceManagerReloadListener listener = manager -> clearAll(Minecraft.getInstance());
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloader(id, listener);
    }

    static Identifier get(int r, int t) {
        r = Math.max(1, Math.min(MAX_RADIUS, r));
        t = Math.max(0, Math.min(r, t));
        int key = r * 1024 + t;
        Identifier cached = CACHE.get(key);
        if (cached != null) return cached;
        int size = r * 2;
        int[] alpha = CornerMask.alpha(r, t);
        NativeImage image = new NativeImage(size, size, false);
        for (int j = 0; j < size; j++) for (int i = 0; i < size; i++) image.setPixel(i, j, (alpha[j * size + i] << 24) | 0xFFFFFF);
        Identifier id = Identifier.fromNamespaceAndPath("maple_core", "generated/corner_" + r + "_" + t);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "Maple corner " + id.getPath(), image));
        if (CACHE.size() >= MAX_CACHE_SIZE) {
            var oldest = CACHE.entrySet().iterator();
            if (oldest.hasNext()) {
                Identifier evicted = oldest.next().getValue();
                oldest.remove();
                Minecraft.getInstance().getTextureManager().release(evicted);
            }
        }
        CACHE.put(key, id);
        return id;
    }

    /** Releases generated corner textures on reload or shutdown. Must run on Minecraft's render thread. */
    public static void clearAll(Minecraft client) {
        if (client == null) return;
        if (!client.isSameThread()) { client.execute(() -> clearAll(client)); return; }
        for (Identifier id : CACHE.values()) client.getTextureManager().release(id);
        CACHE.clear();
    }
}
