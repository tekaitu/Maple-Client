package dev.mapleclient.client.glyph;

import dev.mapleclient.core.identity.MapleIdentity;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

import java.util.UUID;

/**
 * The Maple leaf shown as a small prefix before a verified Maple player's name (tab list, in-world nametag). The leaf is a one-character
 * bitmap font ({@code font/maple_glyph.json}) so it sits in the text line like any letter and the game measures it for us.
 * Whether another player gets it is decided only by {@link MapleIdentity}; with no verified-identity source installed nobody does. It is not an option that can be switched off.
 */
public final class MapleGlyph {
    private MapleGlyph() { }

    private static final FontDescription FONT = new FontDescription.Resource(Identifier.fromNamespaceAndPath("maple_core", "maple_glyph"));
    /** The private-use character the font maps to the leaf. */
    public static final String CHARACTER = "";

    /**
     * The glyph followed by a thin gap (one unit of the leaf font's own space, so the leaf sits close to the name). White text colour so the
     * leaf keeps its own orange whatever colour the name has. Siblings under an unstyled parent: a child appended to the glyph would
     * inherit its font and the name would be drawn in it.
     */
    public static Component prefix() {
        Style leaf = Style.EMPTY.withFont(FONT).withColor(0xFFFFFF);
        return Component.empty()
                .append(Component.literal(CHARACTER).withStyle(leaf))
                .append(Component.literal(" ").withStyle(leaf));
    }

    /**
     * Your own name on your own screen. The game is running this client, so the leaf is true here; it is drawn only locally and says
     * nothing to anyone else. Other players still get it only when {@link MapleIdentity} vouches for them.
     */
    private static boolean isLocalPlayer(UUID playerId) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        return mc != null && mc.getGameProfile() != null && playerId.equals(mc.getGameProfile().id());
    }

    /** {@code name} with the glyph in front when {@code playerId} is a verified Maple player or the local player; {@code name} itself otherwise. */
    public static Component decorate(Component name, UUID playerId) {
        if (name == null || playerId == null) return name;
        if (!MapleIdentity.isVerified(playerId) && !isLocalPlayer(playerId)) return name;
        return Component.empty().append(prefix()).append(name);
    }
}
