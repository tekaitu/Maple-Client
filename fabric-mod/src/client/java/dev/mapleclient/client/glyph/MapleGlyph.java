package dev.mapleclient.client.glyph;

import dev.mapleclient.core.identity.MapleBadge;
import dev.mapleclient.core.identity.MapleIdentity;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.identity.MapleRank;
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
 * <p>The Maple leaf sits in the bitmap font ({@code font/maple_glyph.json}) before the player's name
 * and cannot be unequipped. Equipped badges are rendered strictly after the player name in default text style.
 */
public final class MapleGlyph {
    private MapleGlyph() { }

    private static final FontDescription FONT = new FontDescription.Resource(Identifier.fromNamespaceAndPath("maple_core", "maple_glyph"));
    /** Default regular leaf private-use character. */
    public static final String CHARACTER = "\uE000";

    /**
     * Returns the default Maple leaf prefix component.
     */
    public static Component prefix() {
        return prefix(MapleRank.REGULAR);
    }

    /**
     * Returns the role-colored Maple leaf prefix followed by a thin 1px bitmap-font space.
     * Siblings under an unstyled {@code Component.empty()} parent ensure the glyph font never
     * leaks onto the player's name or post-name badge.
     */
    public static Component prefix(MapleRank rank) {
        MapleRank resolved = rank == null ? MapleRank.REGULAR : rank;
        Style leaf = Style.EMPTY.withFont(FONT).withColor(0xFFFFFF);
        return Component.empty()
                .append(Component.literal(String.valueOf(resolved.glyphChar())).withStyle(leaf))
                .append(Component.literal(" ").withStyle(leaf));
    }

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

    private static boolean hasMapleGlyphPrefix(Component name) {
        String raw = name.getString();
        if (raw == null || raw.isEmpty()) return false;
        char first = raw.charAt(0);
        for (MapleRank rank : MapleRank.values()) {
            if (rank.glyphChar() == first) {
                return true;
            }
        }
        return false;
    }

    private static boolean isLocalPlayer(UUID playerId) {
        try {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            return mc != null && mc.getGameProfile() != null && playerId.equals(mc.getGameProfile().id());
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Decorates {@code name} as {@code [Maple Role Icon] PlayerName [0 or 1 Equipped Badge]} when
     * {@code playerId} is a verified Maple player (never for offline/unverified players, including local).
     * Idempotent so applying across both EntityRenderer and AvatarRenderer never duplicates glyphs.
     * Preserves original team formatting/prefixes/suffixes inside {@code name}.
     */
    public static Component decorate(Component name, UUID playerId) {
        if (name == null || playerId == null) return name;
        if (playerId.version() == 3 || !MapleIdentity.isVerified(playerId)) return name;
        if (hasMapleGlyphPrefix(name)) return name;

        boolean local = isLocalPlayer(playerId);
        MapleRank rank = local ? MaplePlatformState.rankForLocal() : MaplePlatformState.rankFor(playerId);
        MapleBadge equippedBadge = MaplePlatformState.equippedBadgeFor(playerId);

        MutableComponent decorated = Component.empty()
                .append(prefix(rank))
                .append(name);
        Component suffix = badgeSuffix(equippedBadge);
        if (suffix != null) {
            decorated.append(suffix);
        }
        return decorated;
    }
}
