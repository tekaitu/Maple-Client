package dev.mapleclient.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.Font;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;

import java.util.HashMap;
import java.util.Map;

/**
 * Texts of one font, kept from frame to frame. Minecraft has to put the letters of a text in their order of reading and measure them, and
 * pages and widgets show the same texts in nearly every frame.
 *
 * <p>Everything is forgotten after a moment, so that a new font or language, which nobody announces here, is never missed for long.
 */
public final class StyledTexts {
    private static final long KEEP_NANOS = 2_000_000_000L;
    private static final int MAX = 1000;

    private static final class Entry {
        final Component text;
        int width = -1;
        Entry(Component text) { this.text = text; }
    }

    /** Null for the game's own font. */
    private final Style style;
    private final Map<String, Entry> entries = new HashMap<>();
    private long since;
    private Language language;
    private boolean minecraftFont;

    StyledTexts(FontDescription font) { style = font == null ? null : Style.EMPTY.withFont(font); }

    /** Don't change what this returns: others get the same object. */
    public Component get(String value) { return RenderSystem.isOnRenderThread() ? entry(value).text : make(value); }

    public int width(Font font, String value) {
        if (!RenderSystem.isOnRenderThread()) return font.width(make(value));
        Entry entry = entry(value);
        if (entry.width < 0) entry.width = font.width(entry.text);
        return entry.width;
    }

    private Component make(String value) {
        return style == null || Look.MINECRAFT_FONT ? Component.literal(value) : Component.literal(value).setStyle(style);
    }

    private Entry entry(String value) {
        long now = System.nanoTime();
        if (now - since > KEEP_NANOS || entries.size() >= MAX || language != Language.getInstance() || minecraftFont != Look.MINECRAFT_FONT) {
            entries.clear();
            since = now;
            language = Language.getInstance();
            minecraftFont = Look.MINECRAFT_FONT;
        }
        Entry entry = entries.get(value);
        if (entry == null) entries.put(value, entry = new Entry(make(value)));
        return entry;
    }
}
