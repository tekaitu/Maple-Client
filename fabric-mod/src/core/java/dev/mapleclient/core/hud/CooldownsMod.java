package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.CooldownInfo;
import dev.mapleclient.core.module.ItemCount;
import dev.mapleclient.core.module.ItemKind;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** The items that can't be used yet, each with the time left. */
public final class CooldownsMod extends HudMod {
    private static final int ROW = 20, PAD = 4, GAP = 4, ICON = 16, BAR = 2;
    private final boolean itemCooldowns;
    private final List<Setting> own;

    /** @param itemCooldowns whether this game version has cooldowns; without them the widget times the player's ender pearls */
    CooldownsMod(boolean itemCooldowns) {
        this.itemCooldowns = itemCooldowns;
        List<Setting> settings = new ArrayList<Setting>();
        if (!itemCooldowns) settings.add(Setting.slider("pearl", "Ender pearl cooldown",
            "The time your server makes you wait. This Minecraft version can't tell, so set it yourself.", 16, 1, 60, 1, " s").group("Items"));
        settings.add(Setting.toggle("tenths", "Tenths", "Show tenths of a second.", true).group("Behaviour"));
        settings.add(Setting.toggle("bar", "Bar", "Show a bar under each item that runs out with the time.", true).group("Behaviour"));
        settings.add(Setting.choice("layout", "Layout", "Stack the items top to bottom or lay them out side by side.", "Vertical", "Vertical", "Horizontal").group("Behaviour"));
        settings.add(HudColors.setting());
        own = Collections.unmodifiableList(settings);
    }

    @Override public String id() { return "cooldowns"; }
    @Override public String name() { return "Cooldowns"; }
    @Override public String description() {
        return itemCooldowns ? "Shows how long until you can use an item again, such as an ender pearl or a shield."
            : "Counts down after you throw an ender pearl.";
    }
    @Override public ModCategory category() { return ModCategory.HUD; }
    @Override public int icon() { return Icons.COOLDOWN; }
    @Override protected List<Setting> featureSettings() { return own; }
    @Override protected List<Setting> appearance() { return SIMPLE; }
    @Override public boolean defaultEnabled() { return false; }
    @Override public boolean startsRemoved() { return true; }
    @Override public String defaultAnchor() { return "TOP_CENTER"; }
    /** A little under the crosshair. */
    @Override public int defaultY(int screenHeight) { return screenHeight / 2 + 24; }

    /** The ender pearl cooldown the player set, in seconds. Only where the game has none of its own. */
    public int pearlSeconds(MapleConfig c) { return num(c, "pearl"); }

    /** What to show now. An example stands in while arranging and in menus. */
    private List<CooldownInfo> shown(ModContext m) {
        List<CooldownInfo> live = m.inWorld() ? m.cooldowns() : Collections.<CooldownInfo>emptyList();
        if (!live.isEmpty() || m.inWorld() && !m.editing()) return live;
        ItemCount pearl = m.itemCount(ItemKind.ENDER_PEARLS);
        return pearl == null ? live : Collections.singletonList(new CooldownInfo(pearl.stack(), 12.3f, 0.75f));
    }

    private boolean horizontal(ModContext m) { return opt(m.config(), "layout").equals("Horizontal"); }

    /** Rounded up, so that it never says 0 while there is time left. */
    static String time(float seconds, boolean tenths) {
        // The small step back keeps float noise from adding a whole unit.
        if (tenths && seconds < 60) return String.format(Locale.ROOT, "%.1f", Math.ceil(seconds * 10 - 0.01) / 10);
        int whole = (int) Math.ceil(seconds - 0.001);
        return whole < 60 ? Integer.toString(whole) : whole / 60 + ":" + (whole % 60 < 10 ? "0" : "") + whole % 60;
    }

    private int cell(ModContext m) {
        // Room for the longest usual time, so the panel does not shrink while it counts.
        return ICON + GAP + m.text().width(on(m.config(), "tenths") ? "00.0" : "0:00", TextStyle.HUD);
    }

    @Override protected int baseWidth(ModContext m) {
        int items = horizontal(m) ? Math.max(1, shown(m).size()) : 1;
        return items * cell(m) + (items - 1) * GAP * 2 + PAD * 2;
    }

    @Override public boolean hasContent(ModContext m) { return !shown(m).isEmpty(); }
    @Override protected int baseHeight(ModContext m) { return PAD * 2 - 2 + ROW * (horizontal(m) ? 1 : Math.max(1, shown(m).size())); }

    @Override protected void draw(Canvas canvas, int x, int y, float tick, ModContext m) {
        List<CooldownInfo> items = shown(m);
        if (items.isEmpty()) return;
        MapleConfig c = m.config();
        MapleTheme theme = MapleTheme.current(c);
        surface(canvas, x, y, baseWidth(m), baseHeight(m), 6, c, theme);
        boolean horizontal = horizontal(m), shadow = shadowOn(c), tenths = on(c, "tenths"), bar = on(c, "bar");
        int color = textColor(c), cell = cell(m), cx = x + PAD, cy = y + PAD;
        for (CooldownInfo item : items) {
            canvas.item(item.stack(), cx, cy - 1);
            canvas.text(time(item.seconds(), tenths), TextStyle.HUD, cx + ICON + GAP, cy + 3, color, shadow);
            if (bar) {
                Shapes.fillRound(canvas, cx, cy + ICON, cell, BAR, BAR / 2f, Colors.withAlpha(0xFF000000, 0x70));
                float filled = cell * Math.min(1f, item.left());
                if (filled > 0) Shapes.fillRound(canvas, cx, cy + ICON, Math.max(1f, filled), BAR, BAR / 2f, theme.accent);
            }
            if (horizontal) cx += cell + GAP * 2; else cy += ROW;
        }
    }
}
