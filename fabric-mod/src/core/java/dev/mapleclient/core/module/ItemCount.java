package dev.mapleclient.core.module;

/** How many items of one kind the player carries. Immutable. {@code stack} is a game item to draw, also when the count is 0. */
public final class ItemCount {
    private final Object stack;
    private final int count;

    public ItemCount(Object stack, int count) { this.stack = stack; this.count = count; }

    public Object stack() { return stack; }
    public int count() { return count; }
}
