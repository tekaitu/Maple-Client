package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Draws chosen dropped items larger, so that the loot that matters is seen from afar. They are picked up as before. */
public final class BiggerItemsMod implements MapleMod {
    /** Goes by the names items have in commands, which are nearly the same in all versions. */
    private enum Kind {
        APPLES("apples", "(enchanted_)?golden_apple"),
        GOLD("gold", "(raw_gold|gold_ingot|gold_nugget|([a-z]+_)?gold_ore|gold_block|raw_gold_block)"),
        HEADS("heads", "skull|[a-z_]+_(head|skull)"),
        DIAMONDS("diamonds", "diamond|([a-z]+_)?diamond_ore|diamond_block"),
        PEARLS("pearls", "ender_pearl"),
        POTIONS("potions", "([a-z]+_)?potion"),
        GEAR("gear", "[a-z]+_(sword|axe|spear|helmet|chestplate|leggings|boots)|bow|crossbow|trident|mace|shield|elytra|totem_of_undying");

        final String key;
        final Pattern names;
        Kind(String key, String names) { this.key = key; this.names = Pattern.compile(names); }
    }

    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        Setting.slider("size", "Size", "How large the chosen items are drawn.", 200, 125, 400, 25, "%"),
        item("apples", "Golden apples", "Enchanted ones too.", true),
        item("gold", "Gold", "Ingots, nuggets, ore and blocks.", true),
        item("heads", "Heads", "Heads of players and creatures.", true),
        item("diamonds", "Diamonds", "Diamonds, their ore and blocks.", false),
        item("pearls", "Ender pearls", "Pearls that lie on the ground.", false),
        item("potions", "Potions", "All kinds of potions.", false),
        item("gear", "Weapons and armour", "Swords, axes, bows, shields and every piece of armour.", false),
        Setting.text("also", "Others", "Names, or parts of names, of more items. Put commas between them.", 120, "None").group("Items")));

    private static Setting item(String key, String label, String hint, boolean on) { return Setting.toggle(key, label, hint, on).group("Items"); }

    private static final Object NONE = new Object();
    /** From an item's name to its kind. The game has a fixed list of items, so this stays small. */
    private final Map<String, Object> kinds = new HashMap<String, Object>();
    private String alsoText = "";
    private String[] also = new String[0];

    public String id() { return "bigger_items"; }
    public String name() { return "Bigger Items"; }
    public String description() { return "Draws dropped golden apples and other loot you choose larger, so you find it at once."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.BIGGER_ITEMS; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** How many times its usual size a dropped item is drawn. {@code item} is its name without "minecraft:". */
    public float scale(MapleConfig c, String item) { return enabled(c) && chosen(c, item) ? ModSettings.number(c, id(), SETTINGS, "size") / 100f : 1; }

    private boolean chosen(MapleConfig c, String item) {
        Object kind = kinds.get(item);
        if (kind == null) {
            kind = NONE;
            for (Kind k : Kind.values()) if (k.names.matcher(item).matches()) { kind = k; break; }
            kinds.put(item, kind);
        }
        if (kind != NONE && ModSettings.bool(c, id(), SETTINGS, ((Kind) kind).key)) return true;
        String text = ModSettings.get(c, id(), SETTINGS, "also");
        if (!text.equals(alsoText)) {
            alsoText = text;
            List<String> parts = new ArrayList<String>();
            for (String part : text.split(",")) if (!part.trim().isEmpty()) parts.add(part.trim().toLowerCase(Locale.ROOT).replace(' ', '_'));
            also = parts.toArray(new String[0]);
        }
        for (String part : also) if (item.contains(part)) return true;
        return false;
    }
}
