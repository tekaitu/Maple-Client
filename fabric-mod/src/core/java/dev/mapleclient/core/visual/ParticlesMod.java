package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** More or fewer particles on hits, and none where they only hide the view. Changes nothing but the picture. */
public final class ParticlesMod implements MapleMod {
    /** The two kinds of particles the game shows on a hit. */
    public enum Hit { CRITICAL, ENCHANTED }

    private static final String GAME = "As in the game", ENCHANTED = "Enchanted", CRITICAL = "Critical";
    /** Something that was just hit can't be hurt again for this long, so clicking faster shows no more. */
    private static final long HURT_MILLIS = 450;
    /** How long the server can take to report a hit the player already saw particles for. */
    private static final long REPORT_MILLIS = 600;
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        Setting.slider("amount", "Amount on hits", "How many particles a hit shows. 0% shows none.", 100, 0, 500, 100, "%").group("Hits"),
        Setting.choice("every", "On each of my hits", "Shows these particles on every hit of yours, whatever you hold. Only you see them.", GAME, GAME, ENCHANTED, CRITICAL).group("Hits"),
        Setting.toggle("blocks", "Block pieces", "Pieces that fly off while a block is mined or broken.", true).group("Show"),
        Setting.toggle("explosions", "Explosions", "The clouds and smoke of an explosion.", true).group("Show"),
        Setting.toggle("bubbles", "My potion bubbles", "The bubbles around you while an effect is active.", true).group("Show")));

    private int target;
    private long hitAt = Long.MIN_VALUE / 2;
    private boolean reported = true;

    public String id() { return "particles"; }
    public String name() { return "Particles"; }
    public String description() { return "More or fewer particles on hits, and none where they are in the way."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.SPARKLES; }
    @Override public List<Setting> settings() { return SETTINGS; }

    public boolean hidesBlocks(MapleConfig c) { return hides(c, "blocks"); }
    public boolean hidesExplosions(MapleConfig c) { return hides(c, "explosions"); }
    public boolean hidesMyBubbles(MapleConfig c) { return hides(c, "bubbles"); }
    private boolean hides(MapleConfig c, String key) { return enabled(c) && !ModSettings.bool(c, id(), SETTINGS, key); }

    private int amount(MapleConfig c) { return ModSettings.number(c, id(), SETTINGS, "amount") / 100; }
    private Hit every(MapleConfig c) {
        String every = ModSettings.get(c, id(), SETTINGS, "every");
        return every.equals(ENCHANTED) ? Hit.ENCHANTED : every.equals(CRITICAL) ? Hit.CRITICAL : null;
    }

    /** The kind to show because the player hit something, or null. Show it {@link #times} times. */
    public Hit onAttack(MapleConfig c, int entity, long millis) {
        Hit every = enabled(c) ? every(c) : null;
        if (every == null || entity == target && millis - hitAt < HURT_MILLIS) return null;
        target = entity;
        hitAt = millis;
        reported = false;
        return every;
    }

    /** How often to show what the game is about to show once; it is not shown again when {@link #onAttack} already did. */
    public int onGameHit(MapleConfig c, int entity, Hit kind, long millis) {
        if (!enabled(c)) return 1;
        if (!reported && kind == every(c) && entity == target && millis - hitAt < REPORT_MILLIS) {
            reported = true;
            return 0;
        }
        return amount(c);
    }

    public int times(MapleConfig c) { return amount(c); }
}
