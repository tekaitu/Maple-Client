package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Makes one kind of sound louder or quieter, which the game's own sliders can't: they only know whole groups such as "Blocks".
 * Works on the names the game gives its sounds, which are entirely different before and after 1.9.
 */
public final class SoundsMod implements MapleMod {
    /** The first kind that knows a sound's name wins, so the narrow kinds stand above the wide ones. */
    private enum Kind {
        ARROW_DING("arrow_ding", "My arrow hits", "The ding when your arrow hits a player.", "Fighting",
            "random\\.successful_hit", "entity\\.arrow\\.hit_player"),
        ATTACKS("attacks", "Attacks", "Swings, sweeps, critical and strong hits.", "Fighting",
            null, "entity\\.player\\.attack\\..+"),
        HURT("hurt", "Players getting hurt", "You and other players taking damage, falling or dying.", "Fighting",
            "game\\.player\\.(hurt|die).*", "entity\\.player\\.(hurt.*|death|big_fall|small_fall)"),
        SHOOTING("shooting", "Shooting and throwing", "Bows, arrows that land, and thrown pearls, potions and rods.", "Fighting",
            "random\\.(bow|bowhit)|game\\.potion\\.smash", "entity\\.(arrow|spectral_arrow)\\..+|item\\.(crossbow|trident)\\..+|entity\\.[a-z_]+\\.throw|entity\\.(splash|lingering)_potion\\.break"),
        SHIELDS("shields", "Shields", "Hits on a shield, and shields that break.", "Fighting",
            null, "item\\.shield\\..+"),
        TOTEMS("totems", "Totems", "A totem of undying that saves someone.", "Fighting",
            null, "item\\.totem\\..+"),
        EXPLOSIONS("explosions", "Explosions and TNT", "TNT, creepers, crystals and everything else that explodes.", "Fighting",
            "random\\.explode|game\\.tnt\\.primed|creeper\\.primed", "entity\\.(generic|dragon_fireball)\\.explode|entity\\.(tnt|creeper)\\.primed"),

        STEPS("steps", "Footsteps", "Steps and landings of players and creatures, on any ground.", "World",
            "step\\..+|mob\\..+\\.(step|walk)", ".+\\.step(_.+)?|block\\..+\\.fall"),
        PISTONS("pistons", "Pistons", "Pistons that move.", "World",
            "tile\\.piston\\..+", "block\\.piston\\..+"),
        DOORS("doors", "Doors and chests", "Doors, gates, chests and barrels that open and close.", "World",
            "random\\.(door|chest).+", "block\\.([a-z_]*(door|trapdoor|fence_gate|chest[a-z_]*|barrel|shulker_box))\\.(open|close|locked)"),
        BUTTONS("buttons", "Buttons and levers", "Buttons, levers, pressure plates and dispensers.", "World",
            "random\\.(wood_)?click", "block\\.([a-z_]*(button|pressure_plate|lever|tripwire|dispenser|comparator))\\..+"),
        NOTES("notes", "Note blocks", "Every instrument of a note block.", "World",
            "note\\..+", "block\\.note_block\\..+"),
        ANVILS("anvils", "Anvils", "Anvils that are used, land or break.", "World",
            "random\\.anvil_.+", "block\\.anvil\\..+"),
        MINING("mining", "Mining and building", "Blocks that are hit, broken or placed.", "World",
            "dig\\..+", "block\\..+\\.(break|place|hit)"),
        PORTALS("portals", "Portals", "Portals nearby, and travelling through one.", "World",
            "portal\\..+", "block\\.(portal|end_portal|end_gateway)\\..+"),
        RAIN("rain", "Rain", "Rain on the ground and above you.", "World",
            "ambient\\.weather\\.rain", "weather\\.rain.*"),
        THUNDER("thunder", "Thunder", "Thunder and lightning.", "World",
            "ambient\\.weather\\.thunder", "entity\\.lightning_bolt\\..+"),
        FIRE("fire", "Fire and lava", "Burning, lava and flames that go out.", "World",
            "fire\\..+|liquid\\.lava.*|random\\.fizz|item\\.fireCharge\\.use", "block\\.(fire|lava|campfire|furnace|blastfurnace|smoker|candle)\\..+|item\\.(firecharge|flintandsteel)\\..+"),
        WATER("water", "Water", "Flowing water, swimming and splashes.", "World",
            "liquid\\.water|random\\.splash|game\\..+\\.swim.*", "block\\.water\\..+|ambient\\.underwater\\..+|entity\\..+\\.(swim|splash|splash\\.high_speed)"),
        FIREWORKS("fireworks", "Fireworks", "Rockets that start and burst.", "World",
            "fireworks\\..+", "entity\\.firework_rocket\\..+"),

        EATING("eating", "Eating and drinking", "Food, potions and the burp after a meal.", "Player",
            "random\\.(eat|drink|burp)", "entity\\.(generic\\.(eat|drink)|player\\.burp)|item\\.(honey_bottle|ominous_bottle)\\..+"),
        EXPERIENCE("experience", "Experience", "Collected orbs and new levels.", "Player",
            "random\\.(orb|levelup)", "entity\\.experience_orb\\.pickup|entity\\.player\\.levelup"),
        PICKUP("pickup", "Picked up items", "The pop of an item you collect.", "Player",
            "random\\.pop", "entity\\.item\\.pickup"),
        BREAKING("breaking", "Breaking tools", "Tools, weapons and armour that break.", "Player",
            "random\\.break", "entity\\.item\\.break|item\\..+\\.break"),
        ELYTRA("elytra", "Elytra wind", "The wind while you glide.", "Player",
            null, "item\\.elytra\\..+"),
        MENU("menu", "Menu buttons", "The click of a button in a menu.", "Player",
            "gui\\.button\\.press", "ui\\.button\\.click"),

        VILLAGERS("villagers", "Villagers", "Villagers that talk, trade or get hurt.", "Creatures",
            "mob\\.villager\\..+", "entity\\.villager\\..+"),
        ENDERMEN("endermen", "Endermen", "Endermen, also when they teleport or scream.", "Creatures",
            "mob\\.endermen\\..+", "entity\\.enderman\\..+"),
        GHASTS("ghasts", "Ghasts", "The cries and fireballs of ghasts.", "Creatures",
            "mob\\.ghast\\..+", "entity\\.ghast\\..+"),
        BOSSES("bosses", "Withers and dragons", "Withers and the ender dragon, which are heard from afar.", "Creatures",
            "mob\\.(wither|enderdragon)\\..+", "entity\\.(wither|ender_dragon)\\..+");

        final String key, label, hint, group;
        /** The names before 1.9 and the ones since; null where that game has no such sound. */
        final Pattern old, current;

        Kind(String key, String label, String hint, String group, String old, String current) {
            this.key = key; this.label = label; this.hint = hint; this.group = group;
            this.old = old == null ? null : Pattern.compile(old);
            this.current = current == null ? null : Pattern.compile(current);
        }
        Pattern names(boolean oldNames) { return oldNames ? old : current; }
    }

    /** Stands for sounds of no kind, so a name is only looked at once. */
    private static final String NONE = "";

    private final boolean oldNames;
    private final List<Setting> settings;
    /** From a sound's name to its setting. The game has a fixed list of sounds, so this stays small. */
    private final Map<String, String> keys = new HashMap<String, String>();

    /** @param oldNames whether the game uses the sound names from before 1.9 */
    public SoundsMod(boolean oldNames) {
        this.oldNames = oldNames;
        List<Setting> all = new ArrayList<Setting>();
        for (Kind kind : Kind.values()) {
            if (kind.names(oldNames) != null) all.add(Setting.slider(kind.key, kind.label, kind.hint, 100, 0, 200, 10, "%").group(kind.group));
        }
        settings = Collections.unmodifiableList(all);
    }

    public String id() { return "sounds"; }
    public String name() { return "Sounds"; }
    public String description() { return "Makes each kind of sound louder or quieter. Above 100%, quiet and distant sounds gain the most."; }
    public ModCategory category() { return ModCategory.UTILITY; }
    @Override public int icon() { return Icons.SOUNDS; }
    @Override public List<Setting> settings() { return settings; }

    /** The option that sets how loud this sound is, or null when it keeps the game's volume. */
    public String kindOf(String sound) {
        String key = keys.get(sound);
        if (key == null) {
            key = NONE;
            for (Kind kind : Kind.values()) {
                Pattern names = kind.names(oldNames);
                if (names != null && names.matcher(sound).matches()) { key = kind.key; break; }
            }
            keys.put(sound, key);
        }
        return key.equals(NONE) ? null : key;
    }

    /** How loud to play a sound the game wants to play this loud. {@code sound} is its name without "minecraft:". */
    public float volume(MapleConfig c, String sound, float volume) {
        if (volume <= 0 || !enabled(c)) return volume;
        String kind = kindOf(sound);
        if (kind == null) return volume;
        int percent = ModSettings.number(c, id(), settings, kind);
        return percent == 100 ? volume : volume * percent / 100;
    }
}
