package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.ItemCount;
import dev.mapleclient.core.module.ItemKind;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** How many of the chosen items the player carries, each with its icon. */
public final class ItemCounterMod extends HudMod {
    private static final int ROW = 18, PAD = 4, GAP = 4, ICON = 16;
    private static final List<Setting> OWN = Collections.unmodifiableList(Arrays.asList(
        item("held", "Held item", "Count every item like the one in your hand. Tools and armour are left out.", true),
        item("arrows", "Arrows", "Count all kinds of arrows.", true),
        item("apples", "Golden apples", "Count golden apples, enchanted ones too.", true),
        item("pearls", "Ender pearls", "Count ender pearls.", false),
        item("potions", "Healing potions", "Count potions of instant health, splash ones too.", false),
        item("blocks", "Blocks", "Count everything you can place as a block.", false),
        Setting.choice("layout", "Layout", "Stack the items top to bottom or lay them out side by side.", "Vertical", "Vertical", "Horizontal").group("Behaviour"),
        Setting.toggle("hidezero", "Hide items you don't have", "Leave out an item while you carry none of it.", true).group("Behaviour"),
        HudColors.setting()));

    private static Setting item(String key, String label, String hint, boolean on) { return Setting.toggle(key, label, hint, on).group("Items"); }

    /** The option that switches a kind on. */
    private static String option(ItemKind kind) {
        switch (kind) {
            case HELD: return "held";
            case ARROWS: return "arrows";
            case GOLDEN_APPLES: return "apples";
            case ENDER_PEARLS: return "pearls";
            case HEALING_POTIONS: return "potions";
            default: return "blocks";
        }
    }

    private static final ItemKind[] KINDS = ItemKind.values();

    @Override public String id() { return "item_counter"; }
    @Override public String name() { return "Item Counter"; }
    @Override public String description() { return "Counts the arrows, golden apples and other items you carry."; }
    @Override public ModCategory category() { return ModCategory.HUD; }
    @Override public int icon() { return Icons.BACKPACK; }
    @Override protected List<Setting> featureSettings() { return OWN; }
    @Override protected List<Setting> appearance() { return SIMPLE; }
    @Override public boolean defaultEnabled() { return false; }
    @Override public boolean startsRemoved() { return true; }
    @Override public String defaultAnchor() { return "BOTTOM_RIGHT"; }

    /** The items to show now. While arranging or previewing, items the player has none of are there too, so the widget can be found. */
    private List<ItemCount> shown(ModContext m) {
        MapleConfig c = m.config();
        boolean arranging = m.editing() || !m.inWorld(), hideZero = !arranging && on(c, "hidezero");
        List<ItemCount> out = new ArrayList<ItemCount>(KINDS.length);
        for (ItemKind kind : KINDS) {
            if (!on(c, option(kind))) continue;
            ItemCount item = m.itemCount(kind);
            if (item == null || hideZero && item.count() == 0) continue;
            // Holding something that is counted anyway must not list it twice.
            if (!out.isEmpty() && out.get(0).stack() == item.stack() && out.get(0).count() == item.count()) continue;
            out.add(item);
        }
        if (out.isEmpty() && arranging) {
            ItemCount example = m.itemCount(ItemKind.ARROWS);
            if (example != null) out.add(example);
        }
        return out;
    }

    private boolean horizontal(ModContext m) { return opt(m.config(), "layout").equals("Horizontal"); }

    private static int cell(ModContext m, ItemCount item) { return ICON + GAP + m.text().width(Integer.toString(item.count()), TextStyle.HUD); }

    @Override protected int baseWidth(ModContext m) {
        // Room for two digits, so the panel does not jump at every tenth item.
        int widest = ICON + GAP + m.text().width("64", TextStyle.HUD), row = 0;
        for (ItemCount item : shown(m)) {
            int w = cell(m, item);
            widest = Math.max(widest, w);
            row += w + (row == 0 ? 0 : GAP * 2);
        }
        return (horizontal(m) ? Math.max(widest, row) : widest) + PAD * 2;
    }

    @Override public boolean hasContent(ModContext m) { return !shown(m).isEmpty(); }
    @Override protected int baseHeight(ModContext m) { return PAD * 2 - 2 + ROW * (horizontal(m) ? 1 : Math.max(1, shown(m).size())); }

    @Override protected void draw(Canvas canvas, int x, int y, float tick, ModContext m) {
        List<ItemCount> items = shown(m);
        if (items.isEmpty()) return;
        MapleConfig c = m.config();
        surface(canvas, x, y, baseWidth(m), baseHeight(m), 6, c, MapleTheme.current(c));
        boolean horizontal = horizontal(m), shadow = shadowOn(c);
        int color = textColor(c), cx = x + PAD, cy = y + PAD;
        for (ItemCount item : items) {
            canvas.item(item.stack(), cx, cy);
            canvas.text(Integer.toString(item.count()), TextStyle.HUD, cx + ICON + GAP, cy + 4, color, shadow);
            if (horizontal) cx += cell(m, item) + GAP * 2; else cy += ROW;
        }
    }
}
