package dev.mapleclient.legacy.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.Glyph;
import net.minecraft.client.font.GlyphRenderer;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.texture.TextureManager;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.Map;

/** One of {@link LegacyLeaf}'s marks as a letter of the font system that came with 1.13. Render thread only. */
public final class LeafLetter extends GlyphRenderer {
    public static final Glyph SIZE = new Glyph() {
        @Override public float getAdvance() { return LegacyLeaf.width(); }
        @Override public float getBoldOffset() { return 0; }
        @Override public float getShadowOffset() { return 0; }
    };
    private static final Map<Character, LeafLetter> LETTERS = new HashMap<Character, LeafLetter>();

    /** Its picture, in the game's list of textures. It doesn't come from a resource pack, so a reload leaves it as it is. */
    private static final class Picture extends AbstractTexture {
        Picture(int id) { glId = id; }
        @Override public void load(ResourceManager resources) { }
    }

    private final Identifier picture;

    private LeafLetter(Identifier picture) {
        // The game puts a letter 3 units above these heights; the leaf begins 1 above the line.
        super(picture, 0, 1, 0, 1, 0, LegacyLeaf.SIZE, 2, 2 + LegacyLeaf.SIZE);
        this.picture = picture;
    }

    public static LeafLetter of(char c) {
        LeafLetter known = LETTERS.get(c);
        if (known != null) return known;
        int texture = LegacyLeaf.texture(c);
        Identifier id = texture == 0 ? null : new Identifier("maple_core", "leaf/" + LETTERS.size());
        if (id != null) MinecraftClient.getInstance().getTextureManager().loadTexture(id, new Picture(texture));
        LETTERS.put(c, known = new LeafLetter(id));
        return known;
    }

    /** In its own colours, whatever the colour of the text. */
    @Override public void draw(TextureManager textures, boolean italic, float x, float y, BufferBuilder out, float red, float green, float blue, float alpha) {
        if (picture != null) super.draw(textures, italic, x, y, out, 1, 1, 1, alpha);
    }
}
