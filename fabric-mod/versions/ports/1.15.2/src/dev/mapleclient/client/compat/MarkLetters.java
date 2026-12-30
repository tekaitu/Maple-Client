package dev.mapleclient.client.compat;

import com.mojang.blaze3d.font.GlyphProvider;
import com.mojang.blaze3d.font.RawGlyph;
import dev.mapleclient.core.identity.MapleRank;
import dev.mapleclient.core.identity.NameMarks;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;

/**
 * Maple's marks inside the game's own font. A name can't change its font on this release, so every mark in every size has a letter of its own
 * there, in a range meant for private use that other packs rarely touch. Each size has sixteen letters, of which the last is the gap behind a mark.
 */
public final class MarkLetters implements GlyphProvider {
    private static final char FIRST = '\uF5A0';
    private static final int SIZE = 16, GAP = SIZE - 1;
    private final GlyphProvider[][] sheets = new GlyphProvider[NameMarks.sizes()][];

    public MarkLetters(Map<ResourceLocation, List<GlyphProvider>> fonts) {
        for (int size = 0; size < sheets.length; size++) {
            List<GlyphProvider> font = fonts.get(new ResourceLocation("maple_core", "marks_" + NameMarks.height(size)));
            // The first one stands for missing letters.
            sheets[size] = font == null || font.size() < 2 ? new GlyphProvider[0] : font.subList(1, font.size()).toArray(new GlyphProvider[0]);
        }
    }

    public static String text(int size, int mark) { return String.valueOf(new char[] {(char) (FIRST + size * SIZE + mark), (char) (FIRST + size * SIZE + GAP)}); }

    public static boolean isMark(char letter) { return letter >= FIRST && letter < FIRST + NameMarks.sizes() * SIZE; }

    @Override public RawGlyph getGlyph(char letter) {
        if (!isMark(letter)) return null;
        int size = (letter - FIRST) / SIZE, mark = (letter - FIRST) % SIZE;
        if (mark != GAP && mark >= NameMarks.COUNT) return null;
        char own = mark == GAP ? '\uE0FF' : MapleRank.values()[mark].glyphChar();
        for (GlyphProvider sheet : sheets[size]) {
            RawGlyph glyph = sheet.getGlyph(own);
            if (glyph != null) return glyph;
        }
        return null;
    }
}
