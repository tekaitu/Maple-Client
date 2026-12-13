package dev.mapleclient.core.identity;

import java.util.Locale;

/**
 * Authoritative pre-name Maple identity rank.
 *
 * The Maple leaf is always rendered BEFORE the player's name and cannot be unequipped
 * or overridden by client claims. +Maple is strictly a Tebex subscription benefit and
 * never grants staff or administrative permissions.
 */
public enum MapleRank {
    REGULAR("regular", "Regular", 0xFFDF4D0E, '\uE000', "maple_glyph.png", false),
    ADMIN("admin", "Administration", 0xFFB70000, '\uE001', "maple_glyph_admin.png", true),
    DEVELOPMENT("development", "Development", 0xFF617AEB, '\uE002', "maple_glyph_dev.png", true),
    HEAD("head", "Head", 0xFFE3DF74, '\uE003', "maple_glyph_head.png", true),
    MODERATION("moderation", "Moderation", 0xFF73E6CF, '\uE004', "maple_glyph_mod.png", true),
    PRODUCTION("production", "Production", 0xFF5EF072, '\uE005', "maple_glyph_prod.png", true),
    CREATOR("creator", "Creator", 0xFF8F5BBD, '\uE006', "maple_glyph_creator.png", false),
    PARTNER("partner", "Partner", 0xFF7A00B6, '\uE007', "maple_glyph_partner.png", false),
    BOOSTER("booster", "Booster", 0xFFFF74DC, '\uE008', "maple_glyph_booster.png", false),
    MAPLE_PLUS("maple_plus", "+Maple", 0xFF956D00, '\uE009', "maple_glyph_plus.png", false);

    private final String id;
    private final String label;
    private final int argb;
    private final char glyphChar;
    private final String glyphTexture;
    private final boolean staff;

    MapleRank(String id, String label, int argb, char glyphChar, String glyphTexture, boolean staff) {
        this.id = id;
        this.label = label;
        this.argb = argb;
        this.glyphChar = glyphChar;
        this.glyphTexture = glyphTexture;
        this.staff = staff;
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public int argb() {
        return argb;
    }

    public char glyphChar() {
        return glyphChar;
    }

    public String glyphTexture() {
        return glyphTexture;
    }

    public String texturePath() {
        return "textures/font/" + glyphTexture;
    }

    public boolean isStaff() {
        return staff;
    }

    /**
     * Resolves an authoritative backend rank string into a MapleRank.
     *
     * +Maple strings supplied in {@code rawRole} are ignored as authority claims; +Maple is
     * only granted from verified Tebex entitlement when {@code signedIn && maplePlusActive}.
     */
    public static MapleRank fromWire(String rawRole, boolean maplePlusActive, boolean signedIn) {
        if (!signedIn) {
            return REGULAR;
        }
        if (rawRole != null) {
            String normalized = rawRole.trim().toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
            if (!normalized.isEmpty()) {
                if ("admin".equals(normalized) || "administration".equals(normalized)
                        || "owner".equals(normalized) || "manager".equals(normalized)
                        || "administrator".equals(normalized)) {
                    return ADMIN;
                }
                if ("development".equals(normalized) || "developement".equals(normalized)
                        || "developer".equals(normalized) || "dev".equals(normalized)) {
                    return DEVELOPMENT;
                }
                if ("head".equals(normalized)) {
                    return HEAD;
                }
                if ("moderation".equals(normalized) || "moderator".equals(normalized) || "mod".equals(normalized)) {
                    return MODERATION;
                }
                if ("production".equals(normalized) || "maple_team".equals(normalized)
                        || "team".equals(normalized) || "staff".equals(normalized)) {
                    return PRODUCTION;
                }
                if ("creator".equals(normalized) || "creator_partner".equals(normalized)) {
                    return CREATOR;
                }
                if ("partner".equals(normalized) || "server_partner".equals(normalized)) {
                    return PARTNER;
                }
                if ("booster".equals(normalized)) {
                    return BOOSTER;
                }
            }
        }
        if (signedIn && maplePlusActive) {
            return MAPLE_PLUS;
        }
        return REGULAR;
    }
}
