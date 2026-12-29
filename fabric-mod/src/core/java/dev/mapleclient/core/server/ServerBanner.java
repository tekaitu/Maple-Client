package dev.mapleclient.core.server;

/** A banner cut to the size of a row on the screen, dark enough for the text on it. */
public final class ServerBanner {
    /** ARGB, row by row. */
    public final int[] argb;
    public final int width, height;

    ServerBanner(int[] argb, int width, int height) {
        this.argb = argb;
        this.width = width;
        this.height = height;
    }
}
