package dev.mapleclient.core.module;

/** One item as the HUD needs it. Immutable. {@code stack} is the game's own item object, only ever handed back to {@link dev.mapleclient.core.render.Canvas#item}. */
public final class ItemInfo {
    private final Object stack;
    private final int maxDurability, durability;

    /** {@code maxDurability} is 0 for an item that does not wear down. */
    public ItemInfo(Object stack, int maxDurability, int durability) {
        this.stack = stack; this.maxDurability = Math.max(0, maxDurability); this.durability = Math.max(0, Math.min(durability, this.maxDurability));
    }

    public Object stack() { return stack; }
    public boolean wears() { return maxDurability > 0; }
    public int durability() { return durability; }
    /** 1 for a new item, 0 for one about to break. */
    public float condition() { return maxDurability == 0 ? 1f : (float) durability / maxDurability; }
}
