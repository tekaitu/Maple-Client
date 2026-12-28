package dev.mapleclient.client.render;

import dev.mapleclient.core.visual.SkinShape;

/** Mixed onto {@code AvatarRenderState}: the raised pieces of a player's outer skin layer, for the frame the state describes. */
public interface RaisedSkin {
    /** The shape, or null when the game draws the whole layer itself. */
    SkinShape maple$shape();
    /** Whether a piece is drawn raised. */
    boolean maple$raised(SkinShape.Part part);
    /** @param pieces a bit for each raised piece, by its number */
    void maple$raise(SkinShape shape, int pieces);
}
