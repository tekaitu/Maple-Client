package dev.mapleclient.legacy.mod;

/** A downloaded skin as the game drew it into its texture, or null until it is there or when it has another size than 64 by 64. */
public interface SkinPixels {
    int[] maple$pixels();
}
