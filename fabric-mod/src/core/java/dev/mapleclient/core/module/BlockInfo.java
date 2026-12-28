package dev.mapleclient.core.module;

/** The block under the crosshair as the HUD needs it. Immutable. {@code stack} is the game's item for it, or null for a block that has none, such as fire. */
public final class BlockInfo {
    private final Object stack;
    private final String name, id;
    private final int x, y, z;

    /** @param id the block's name in commands, such as {@code minecraft:stone} */
    public BlockInfo(Object stack, String name, String id, int x, int y, int z) { this.stack = stack; this.name = name; this.id = id; this.x = x; this.y = y; this.z = z; }

    public Object stack() { return stack; }
    public String name() { return name; }
    public String id() { return id; }
    public String position() { return x + " " + y + " " + z; }
}
