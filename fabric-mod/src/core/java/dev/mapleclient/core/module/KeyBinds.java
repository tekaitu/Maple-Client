package dev.mapleclient.core.module;

/** Maple's keys in the game's own controls, by row. The game keeps and saves them; the Key binds page only shows and changes them. */
public interface KeyBinds {
    int count();
    /** What the key does. */
    String name(int row);
    /** The key as the game names it. */
    String key(int row);
    boolean bound(int row);
    /** The name of something else that uses the same key, or empty. */
    String conflict(int row);
    /** {@code code} is a key in the game's own numbering, as the screen received it. */
    void bind(int row, int code);
    void clear(int row);
    /** Gives every key its default. */
    void reset();
}
