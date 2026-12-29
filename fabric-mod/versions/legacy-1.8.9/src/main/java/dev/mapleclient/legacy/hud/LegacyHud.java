package dev.mapleclient.legacy.hud;

import dev.mapleclient.core.chat.AutoTextMod;
import dev.mapleclient.core.combat.CombatTracker;
import dev.mapleclient.core.compose.GameHud;
import dev.mapleclient.core.compose.HudStage;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.hud.CoreWidgets;
import dev.mapleclient.core.hud.HudElement;
import dev.mapleclient.core.hud.HudElementRegistry;
import dev.mapleclient.core.hud.HudLayout;
import dev.mapleclient.core.hud.ItemTrackerMod;
import dev.mapleclient.core.identity.LauncherRecognition;
import dev.mapleclient.core.identity.PlayerRecognition;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.legacy.mod.LegacyMods;
import dev.mapleclient.legacy.ui.LegacyCanvas;
import dev.mapleclient.legacy.ui.MapleLegacyHudEditorScreen;
import dev.mapleclient.legacy.ui.MapleLegacyModsScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.client.util.Window;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.slot.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Box;
import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Runs the shared Maple widgets in Minecraft 1.8.9: registration, keys, the per-tick update and drawing. Called by the mixins. */
public final class LegacyHud {
    private static final HudStage STAGE = new HudStage(GameHud.LIVE);
    private static final Map<MapleMod, KeyBinding> TOGGLES = new LinkedHashMap<MapleMod, KeyBinding>();
    private static final KeyBinding OPEN = new KeyBinding("key.maple.open_gui", Keyboard.KEY_RSHIFT, "key.category.maple_core.general");
    private static final KeyBinding EDIT = new KeyBinding("key.maple.hud_editor", Keyboard.KEY_NONE, "key.category.maple_core.general");
    private static final KeyBinding STOPWATCH = new KeyBinding("key.maple.stopwatch", Keyboard.KEY_J, "key.category.maple_core.general");
    private static final KeyBinding STOPWATCH_RESET = new KeyBinding("key.maple.stopwatch_reset", Keyboard.KEY_K, "key.category.maple_core.general");
    private static final KeyBinding WAYPOINTS = new KeyBinding("key.maple.waypoints", Keyboard.KEY_B, "key.category.maple_core.general");
    private static final KeyBinding WAYPOINT_ADD = new KeyBinding("key.maple.waypoint_add", Keyboard.KEY_NONE, "key.category.maple_core.general");
    /** The keys of the saved messages; the player chooses them. */
    private static final KeyBinding[] MESSAGES = new KeyBinding[AutoTextMod.MESSAGES];
    /** Maple's keys that are not a module's on/off key, in the order they are listed. */
    private static final List<KeyBinding> ACTIONS = new ArrayList<KeyBinding>(Arrays.asList(OPEN, EDIT, LegacyMods.ZOOM_KEY, LegacyMods.PERSPECTIVE_KEY, LegacyMods.SNAPLOOK_KEY, STOPWATCH, STOPWATCH_RESET, WAYPOINTS, WAYPOINT_ADD));
    static {
        for (int i = 0; i < MESSAGES.length; i++)
            ACTIONS.add(MESSAGES[i] = new KeyBinding("key.maple.auto_text_" + (i + 1), Keyboard.KEY_NONE, "key.category.maple_core.general"));
    }
    private static Object world;

    private LegacyHud() { }

    /** Call once, before the game reads its options. */
    public static void register() {
        ModRegistry.bind(LegacyModContext.INSTANCE);
        CoreWidgets.register(false);
        LegacyMods.register();
        ModRegistry.initialize(LegacyModContext.INSTANCE.config());
        LauncherRecognition.start(new PlayerRecognition.Visibility() {
            @Override public boolean visible() { return LegacyMods.recognizable(); }
        });
        for (MapleMod mod : ModRegistry.all())
            TOGGLES.put(mod, new KeyBinding("key.maple.toggle." + mod.id(), Keyboard.KEY_NONE, "key.category.maple_core.modules"));
    }

    /** Adds Maple's keys to the game's own list, so they appear in Controls and are saved in options.txt. */
    public static void addKeys(GameOptions options) {
        KeyBinding[] keys = Arrays.copyOf(options.allKeys, options.allKeys.length + ACTIONS.size() + TOGGLES.size());
        int at = options.allKeys.length;
        for (KeyBinding key : ACTIONS) keys[at++] = key;
        for (KeyBinding key : TOGGLES.values()) keys[at++] = key;
        options.allKeys = keys;
        // The constructor has read options.txt already, without these keys.
        options.load();
        // Right Shift opened the editor here before it opened the menu, as on newer versions. A key saved then would now belong to both.
        if (OPEN.getCode() == Keyboard.KEY_RSHIFT && EDIT.getCode() == Keyboard.KEY_RSHIFT) {
            EDIT.setCode(Keyboard.KEY_NONE);
            KeyBinding.updateKeysByCode();
        }
    }

    /** Maple's own keys, in the order they are listed, with what they do. */
    public static Map<KeyBinding, String> keys() {
        Map<KeyBinding, String> keys = new LinkedHashMap<KeyBinding, String>();
        for (KeyBinding key : ACTIONS) keys.put(key, I18n.translate(key.getTranslationKey()));
        for (Map.Entry<MapleMod, KeyBinding> toggle : TOGGLES.entrySet())
            if (toggle.getKey().available()) keys.put(toggle.getValue(), toggle.getKey().name() + " on/off");
        return keys;
    }

    public static void tick(MinecraftClient game) {
        CombatTracker combat = LegacyModContext.INSTANCE.combat;
        if (game.world != world) {
            world = game.world;
            combat.reset();
            LegacyModContext.INSTANCE.pearls.reset();
            LegacyMods.worldChanged();
        }
        if (game.player == null) return;
        // F3 with another key is a command of the game, but this version also counts it as a press of whatever that key does: F3+B
        // opened the waypoints.
        if (Keyboard.isKeyDown(Keyboard.KEY_F3)) {
            for (KeyBinding key : ACTIONS) while (key.wasPressed()) { }
            for (KeyBinding key : TOGGLES.values()) while (key.wasPressed()) { }
        }
        LegacyMods.tick(game);
        combat.tick(combat.target() instanceof LivingEntity && ((LivingEntity) combat.target()).hurtTime > 0, game.player.hurtTime > 0,
            System.currentTimeMillis());
        MapleConfig config = LegacyModContext.INSTANCE.config();
        for (Map.Entry<MapleMod, KeyBinding> toggle : TOGGLES.entrySet()) {
            while (toggle.getValue().wasPressed()) HudLayout.switchMod(toggle.getKey(), !toggle.getKey().enabled(config), config, LegacyModContext.INSTANCE);
        }
        while (STOPWATCH.wasPressed()) CoreWidgets.stopwatch().toggle(config, System.nanoTime());
        while (STOPWATCH_RESET.wasPressed()) CoreWidgets.stopwatch().reset(config);
        for (int i = 0; i < MESSAGES.length; i++) while (MESSAGES[i].wasPressed()) LegacyMods.sendText(i);
        while (WAYPOINTS.wasPressed()) if (game.currentScreen == null) game.setScreen(new MapleLegacyModsScreen(null, "waypoint_list"));
        while (WAYPOINT_ADD.wasPressed()) game.inGameHud.setOverlayMessage(LegacyMods.WAYPOINTS.add(LegacyModContext.INSTANCE, "", ""), false);
        LegacyMods.WAYPOINTS.tick(LegacyModContext.INSTANCE, game.player.getHealth() > 0);
        LegacyMods.TNT.tick(LegacyModContext.INSTANCE);
        trackItems(game.player, config);
        LegacyMods.DAMAGE.tick(LegacyModContext.INSTANCE, System.currentTimeMillis());
        while (OPEN.wasPressed()) if (game.currentScreen == null) game.setScreen(new MapleLegacyModsScreen(null));
        while (EDIT.wasPressed()) if (game.currentScreen == null) game.setScreen(new MapleLegacyHudEditorScreen(null));
    }

    private static final ItemTrackerMod.Stacks STACKS = new ItemTrackerMod.Stacks() {
        @Override public String name(Object stack) { return ((ItemStack) stack).getCustomName(); }
        @Override public Object icon(Object stack) {
            ItemStack copy = ((ItemStack) stack).copy();
            copy.count = 1;
            return copy;
        }
    };

    /** Tells the item tracker what the player carries. The stack on the mouse and in the small crafting grid haven't left yet. */
    private static void trackItems(PlayerEntity player, MapleConfig config) {
        ItemTrackerMod tracker = CoreWidgets.itemTracker();
        long now = System.currentTimeMillis();
        if (!tracker.begin(config, player, player.getHealth() > 0, now)) return;
        List<Slot> slots = player.playerScreenHandler.slots;
        for (int i = 1; i < slots.size(); i++) trackItem(tracker, slots.get(i).getStack());
        trackItem(tracker, player.inventory.getCursorStack());
        tracker.end(config, now);
    }

    private static void trackItem(ItemTrackerMod tracker, ItemStack stack) {
        boolean empty = stack == null || stack.count <= 0;
        tracker.slot(empty ? null : stack, empty ? 0 : stack.count, STACKS);
    }

    /** The local player is attacking {@code target}. */
    public static void attacked(Entity target) {
        LegacyMods.attacked(target);
        Entity player = MinecraftClient.getInstance().player;
        if (player == null) return;
        Box box = target.getBoundingBox();
        LegacyModContext.INSTANCE.combat.attacked(target, CombatTracker.distanceToBox(player.x, player.y + player.getEyeHeight(), player.z,
            box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ), System.currentTimeMillis());
    }

    /** The local player threw an ender pearl. */
    public static void pearlThrown() {
        LegacyModContext.INSTANCE.pearls.thrown(CoreWidgets.cooldowns().pearlSeconds(LegacyModContext.INSTANCE.config()), System.nanoTime());
    }

    /** The editor draws the widgets itself, and the game's own HUD would only be in the way. */
    public static boolean editorOpen() { return MinecraftClient.getInstance().currentScreen instanceof MapleLegacyHudEditorScreen; }

    public static void render() {
        MinecraftClient game = MinecraftClient.getInstance();
        if (game.options.hudHidden || game.options.debugEnabled || game.player == null) return;
        MapleConfig config = LegacyModContext.INSTANCE.config();
        List<HudElement> all = HudElementRegistry.all();
        LegacyCanvas canvas = null;
        if ((LegacyMods.WAYPOINTS.enabled(config) || LegacyMods.TNT.enabled(config) || LegacyMods.DAMAGE.enabled(config)) && !editorOpen()) {
            LegacyCanvas.shared().begin(0, 0, null);
            LegacyMods.WAYPOINTS.draw(LegacyCanvas.shared(), LegacyModContext.INSTANCE);
            LegacyMods.TNT.draw(LegacyCanvas.shared(), LegacyModContext.INSTANCE);
            LegacyMods.DAMAGE.draw(LegacyCanvas.shared(), LegacyModContext.INSTANCE, System.currentTimeMillis());
            LegacyCanvas.shared().end();
        }
        if (editorOpen()) return;
        Window window = new Window(game);
        STAGE.update(all, LegacyModContext.INSTANCE, window.getWidth(), window.getHeight(), System.currentTimeMillis());
        for (int i = 0; i < all.size(); i++) {
            if (!STAGE.visible(i)) continue;
            if (canvas == null) {
                canvas = LegacyCanvas.shared();
                canvas.begin(0, 0, null);
            }
            all.get(i).render(canvas, STAGE.x(i), STAGE.y(i), 0f, LegacyModContext.INSTANCE);
        }
        if (canvas != null) canvas.end();
    }
}
