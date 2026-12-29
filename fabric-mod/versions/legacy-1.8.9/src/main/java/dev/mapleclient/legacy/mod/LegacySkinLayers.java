package dev.mapleclient.legacy.mod;

import dev.mapleclient.core.visual.SkinLayersMod;
import dev.mapleclient.core.visual.SkinShape;
import dev.mapleclient.core.visual.SkinShape.Part;
import dev.mapleclient.legacy.mixin.ModelPartAccessor;
import dev.mapleclient.legacy.mixin.PlayerSkinTextureAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.texture.PlayerSkinTexture;
import net.minecraft.client.texture.ResourceTexture;
import net.minecraft.client.texture.Texture;
import net.minecraft.client.texture.TextureUtil;
import net.minecraft.client.util.GlAllocationUtils;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.resource.ReloadableResourceManager;
import net.minecraft.util.Identifier;
import org.lwjgl.opengl.GL11;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Draws the outer layer of player skins with depth. The game keeps each piece of its player model as a display list, so a piece is raised
 * by giving it another list while a player is drawn. Its place, its movement and whether it is shown stay the game's own.
 */
public final class LegacySkinLayers {
    private static final int KEPT = 64, PIECES = Part.values().length;

    private static final class Skin {
        /** Null once the lists are made. */
        CompletableFuture<SkinShape> building;
        /** The first display list, or 0 while there is none and for a skin without a usable picture. */
        int lists;
    }

    /** The skins seen last, by texture, arm width and depth. */
    private static final Map<List<?>, Skin> SKINS = new LinkedHashMap<List<?>, Skin>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<List<?>, Skin> eldest) {
            if (size() <= KEPT) return false;
            delete(eldest.getValue().lists);
            return true;
        }
    };
    private static final int[] BEFORE = new int[PIECES];
    private static final boolean[] COMPILED = new boolean[PIECES];
    /** A bit for each piece that has another list right now. */
    private static int raised;
    private static boolean listening;

    private LegacySkinLayers() { }

    /** Before a player is drawn. */
    public static void raise(AbstractClientPlayerEntity player, Identifier skin, PlayerEntityModel model, boolean slim) {
        int lists = lists(skin, slim);
        if (lists == 0) return;
        ItemStack helmet = player.inventory.armor[3];
        boolean leggings = player.inventory.armor[1] != null, mobHead = helmet != null && helmet.getItem() == Items.SKULL;
        for (Part part : Part.values()) if (SkinLayersMod.raised(part, leggings, mobHead)) {
            int bit = part.ordinal();
            ModelPartAccessor piece = (ModelPartAccessor) piece(model, part);
            BEFORE[bit] = piece.maple$list();
            COMPILED[bit] = piece.maple$compiled();
            piece.maple$list(lists + bit);
            piece.maple$compiled(true);
            raised |= 1 << bit;
        }
    }

    /** After a player is drawn: the model has the game's own pieces again. */
    public static void restore(PlayerEntityModel model) {
        if (raised == 0) return;
        for (Part part : Part.values()) if ((raised & 1 << part.ordinal()) != 0) {
            ModelPartAccessor piece = (ModelPartAccessor) piece(model, part);
            piece.maple$list(BEFORE[part.ordinal()]);
            piece.maple$compiled(COMPILED[part.ordinal()]);
        }
        raised = 0;
    }

    private static ModelPart piece(PlayerEntityModel model, Part part) {
        switch (part) {
            case HAT: return model.hat;
            case JACKET: return model.jacket;
            case RIGHT_SLEEVE: return model.rightSleeve;
            case LEFT_SLEEVE: return model.leftSleeve;
            case RIGHT_PANTS: return model.rightPants;
            default: return model.leftPants;
        }
    }

    private static int lists(Identifier skin, boolean slim) {
        Texture texture = MinecraftClient.getInstance().getTextureManager().getTexture(skin);
        BufferedImage downloaded = texture instanceof PlayerSkinTexture ? ((PlayerSkinTextureAccessor) texture).maple$image() : null;
        // Until a skin has loaded the game shows its own one in its place.
        if (!(texture instanceof ResourceTexture) || texture instanceof PlayerSkinTexture && downloaded == null) return 0;
        listen();
        List<?> key = Arrays.asList(texture, slim, LegacyMods.skinDepth());
        Skin known = SKINS.get(key);
        if (known == null) {
            known = new Skin();
            known.building = SkinShape.later(() -> pixels(downloaded != null ? downloaded : read(skin)), slim, LegacyMods.skinDepth());
            SKINS.put(key, known);
        }
        if (known.building != null && known.building.isDone()) {
            known.lists = compile(known.building.join());
            known.building = null;
        }
        return known.lists;
    }

    private static int[] pixels(BufferedImage image) {
        return image == null || image.getWidth() != SkinShape.SIZE || image.getHeight() != SkinShape.SIZE ? null
            : image.getRGB(0, 0, SkinShape.SIZE, SkinShape.SIZE, null, 0, SkinShape.SIZE);
    }

    private static BufferedImage read(Identifier skin) {
        try {
            return TextureUtil.create(MinecraftClient.getInstance().getResourceManager().getResource(skin).getInputStream());
        } catch (IOException missing) {
            // The game shows its missing texture then, which stays flat.
            return null;
        }
    }

    private static int compile(SkinShape shape) {
        if (shape == null) return 0;
        int lists = GlAllocationUtils.genLists(PIECES);
        for (Part part : Part.values()) {
            GL11.glNewList(lists + part.ordinal(), GL11.GL_COMPILE);
            draw(shape.corners(part));
            GL11.glEndList();
        }
        return lists;
    }

    private static void draw(float[] c) {
        if (c.length == 0) return;
        BufferBuilder out = Tessellator.getInstance().getBuffer();
        out.begin(GL11.GL_QUADS, VertexFormats.POSITION_TEXTURE_NORMAL);
        for (int i = 0; i < c.length; i += SkinShape.STRIDE)
            out.vertex(c[i], c[i + 1], c[i + 2]).texture(c[i + 3], c[i + 4]).normal(c[i + 5], c[i + 6], c[i + 7]).next();
        Tessellator.getInstance().draw();
    }

    private static void delete(int lists) { if (lists != 0) GlAllocationUtils.deleteLists(lists, PIECES); }

    /** A resource pack can bring other skins under the same names. */
    private static void listen() {
        if (listening) return;
        listening = true;
        ((ReloadableResourceManager) MinecraftClient.getInstance().getResourceManager()).registerListener(manager -> {
            for (Skin skin : SKINS.values()) delete(skin.lists);
            SKINS.clear();
        });
    }
}
