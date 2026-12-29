package dev.mapleclient.client.glyph;

import dev.mapleclient.core.identity.MapleBadge;
import dev.mapleclient.core.identity.MapleIdentity;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.identity.MapleRank;
import dev.mapleclient.core.identity.NameMarks;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

import java.util.UUID;

/**
 * Renders the permanent pre-name Maple rank leaf ({@code [Maple Role Icon] PlayerName}) and at most
 * one post-name equipped badge ({@code [0 or 1 Equipped Badge]}) in nametags and the tab list.
 *
 * <p>The mark sits in a bitmap font ({@code font/marks_<height>.json}, see {@link NameMarks}) before the player's name
 * and cannot be unequipped. Equipped badges are rendered strictly after the player name in default text style.
 */
public final class MapleGlyph {
    private MapleGlyph() { }

    /** The marks before names, put together once for every picture size and mark. */
    private static final Component[][] PREFIXES = new Component[NameMarks.sizes()][NameMarks.COUNT];
    private static final MapleRank[] RANKS = MapleRank.values();
    /** Default regular leaf private-use character. */
    public static final String CHARACTER = "\uE000";

    /** The mark {@code rank} has, for text drawn at GUI size. */
    public static Component prefix(MapleRank rank) { return prefix(rank == null ? MapleRank.REGULAR : rank, guiPixels()); }

    /**
     * A mark followed by a gap of one unit. Siblings under an unstyled {@code Component.empty()} parent ensure the font of the marks never
     * leaks onto the player's name or post-name badge.
     */
    private static Component prefix(MapleRank rank, float pixels) {
        int size = NameMarks.size(pixels), mark = rank.ordinal();
        Component known = PREFIXES[size][mark];
        if (known != null) return known;
        Style style = Style.EMPTY.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath("maple_core", "marks_" + NameMarks.height(size))))
            .withColor(0xFFFFFF).withShadowColor(0);
        String character = String.valueOf(rank.glyphChar());
        return PREFIXES[size][mark] = Component.empty().append(Component.literal(character).withStyle(style)).append(Component.literal(" ").withStyle(style));
    }

    /** The height of a mark in text that is drawn at the size of the GUI, such as the player list. */
    public static float guiPixels() { return NameMarks.UNITS * Math.max(1, Minecraft.getInstance().getWindow().getGuiScale()); }

    /**
     * Formats the single optional post-name badge (` [Badge]`), returning {@code null} when
     * no post-name badge is equipped or if a rank-only entry is passed.
     */
    public static Component badgeSuffix(MapleBadge equippedBadge) {
        if (equippedBadge == null || equippedBadge.isRankOnly()) {
            return null;
        }
        String label = equippedBadge.label();
        if (label == null || label.trim().isEmpty()) {
            return null;
        }
        Style badgeStyle = Style.EMPTY.withColor(equippedBadge.color().argb());
        return Component.literal(" [" + label.trim() + "]").withStyle(badgeStyle);
    }

    private static boolean hasMark(Component name) {
        String raw = name.getString();
        if (raw.isEmpty()) return false;
        char first = raw.charAt(0);
        for (MapleRank rank : RANKS) if (rank.glyphChar() == first) return true;
        return false;
    }

    /** On a server without online mode your id is another one there than in your account. */
    private static boolean isLocalPlayer(UUID playerId) {
        Minecraft mc = Minecraft.getInstance();
        return playerId.equals(mc.getGameProfile().id()) || mc.player != null && playerId.equals(mc.player.getUUID());
    }

    /** Whether this player's name carries a mark: yourself, and players who are using Maple now. */
    public static boolean isMarked(UUID playerId) { return isLocalPlayer(playerId) || playerId.version() != 3 && MapleIdentity.isVerified(playerId); }

    /** {@link #decorate(Component, UUID, float)} for text at GUI size. */
    public static Component decorate(Component name, UUID playerId) { return decorate(name, playerId, guiPixels()); }

    /**
     * Puts the mark of a Maple player before the name: the leaf in the colour of the rank. Your own leaf is
     * always there, whatever your account.
     * Idempotent across renderer hooks and preserves the server's complete component tree, prefixes, suffixes, and formatting.
     *
     * @param pixels how high the mark will be on the screen
     */
    public static Component decorate(Component name, UUID playerId, float pixels) {
        if (name == null || playerId == null || !isMarked(playerId) || hasMark(name)) return name;
        MutableComponent decorated = Component.empty().append(mark(playerId, pixels)).append(name);
        Component suffix = badgeSuffix(MaplePlatformState.equippedBadgeFor(playerId));
        return suffix == null ? decorated : decorated.append(suffix);
    }

    /** The mark of a player for whom {@link #isMarked} holds. */
    public static Component mark(UUID playerId, float pixels) {
        return prefix(isLocalPlayer(playerId) ? MaplePlatformState.rankForLocal() : MaplePlatformState.rankFor(playerId), pixels);
    }
}
