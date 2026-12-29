package dev.mapleclient.client.mod;

import com.mojang.blaze3d.platform.InputConstants;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.hud.CoreWidgets;
import dev.mapleclient.core.pvp.CrosshairMod;
import dev.mapleclient.core.pvp.HitColorMod;
import dev.mapleclient.core.pvp.HitboxesMod;
import dev.mapleclient.core.pvp.LowFireMod;
import dev.mapleclient.core.pvp.RawInputMod;
import dev.mapleclient.core.pvp.ToggleSprintMod;
import dev.mapleclient.core.pvp.ZoomMod;
import dev.mapleclient.core.chat.AutoTextMod;
import dev.mapleclient.core.chat.ChatToolsMod;
import dev.mapleclient.core.player.NickHiderMod;
import dev.mapleclient.core.screenshot.ScreenshotToolsMod;
import dev.mapleclient.core.visual.FullbrightMod;
import dev.mapleclient.core.visual.PerspectiveMod;
import dev.mapleclient.core.visual.TimeWeatherMod;
import dev.mapleclient.core.waypoint.WaypointsMod;
import dev.mapleclient.client.runtime.MapleClientBootstrap;
import dev.mapleclient.client.runtime.MapleKeyRegistry;
import dev.mapleclient.core.runtime.HookId;
import dev.mapleclient.core.runtime.HookRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.Identifier;

import java.lang.reflect.Field;

/**
 * Where the PvP modules meet the game. The mixins and the client tick only ask this class; it reads the module switches from the
 * Maple config. Everything that changes a vanilla option remembers the player's own value and puts it back when the module is
 * switched off or the game closes, so turning a module off always leaves the game as the player had it.
 */
public final class PvpHooks {
    public static final ZoomMod ZOOM = new ZoomMod();
    public static final HitColorMod HIT_COLOR = new HitColorMod();
    public static final LowFireMod LOW_FIRE = new LowFireMod();
    public static final CrosshairMod CROSSHAIR = new CrosshairMod();
    public static final ToggleSprintMod TOGGLE = new ToggleSprintMod();
    public static final RawInputMod RAW = new RawInputMod();
    public static final HitboxesMod HITBOXES = new HitboxesMod();
    public static final FullbrightMod FULLBRIGHT = new FullbrightMod();
    public static final dev.mapleclient.core.visual.BlockOutlineMod BLOCK_OUTLINE = new dev.mapleclient.core.visual.BlockOutlineMod();
    public static final dev.mapleclient.core.visual.FogMod FOG = new dev.mapleclient.core.visual.FogMod();
    public static final dev.mapleclient.core.visual.HurtCameraMod HURT_CAMERA = new dev.mapleclient.core.visual.HurtCameraMod();
    public static final dev.mapleclient.core.visual.TitlesMod TITLES = new dev.mapleclient.core.visual.TitlesMod();
    public static final dev.mapleclient.core.visual.TabListMod TAB_LIST = new dev.mapleclient.core.visual.TabListMod();
    public static final dev.mapleclient.core.visual.GlintMod GLINT = new dev.mapleclient.core.visual.GlintMod();
    public static final dev.mapleclient.core.visual.ClassicPvpMod CLASSIC = new dev.mapleclient.core.visual.ClassicPvpMod(true);
    public static final dev.mapleclient.core.visual.ItemPhysicsMod ITEM_PHYSICS = new dev.mapleclient.core.visual.ItemPhysicsMod();
    public static final dev.mapleclient.core.visual.SkinLayersMod SKIN_LAYERS = new dev.mapleclient.core.visual.SkinLayersMod();
    public static final dev.mapleclient.core.visual.MotionBlurMod MOTION_BLUR = new dev.mapleclient.core.visual.MotionBlurMod();
    public static final dev.mapleclient.core.visual.SaturationMod SATURATION = new dev.mapleclient.core.visual.SaturationMod();
    public static final dev.mapleclient.core.visual.TooltipScrollMod TOOLTIPS = new dev.mapleclient.core.visual.TooltipScrollMod();
    public static final ChatToolsMod CHAT = new ChatToolsMod();
    public static final AutoTextMod AUTO_TEXT = new AutoTextMod();
    /** Copying needs the Maple-UI library, so without it the option is not offered. */
    public static final ScreenshotToolsMod SCREENSHOTS = new ScreenshotToolsMod(dev.mapleclient.client.nativeui.MapleUiNative.available());
    public static final NickHiderMod NICK_HIDER = new NickHiderMod();
    public static final WaypointsMod WAYPOINTS = new WaypointsMod();
    public static final dev.mapleclient.core.visual.ParticlesMod PARTICLES = new dev.mapleclient.core.visual.ParticlesMod();
    public static final dev.mapleclient.core.visual.DamageIndicatorMod DAMAGE = new dev.mapleclient.core.visual.DamageIndicatorMod();
    public static final dev.mapleclient.core.visual.TntCountdownMod TNT = new dev.mapleclient.core.visual.TntCountdownMod(true);
    public static final PerspectiveMod PERSPECTIVE = new PerspectiveMod();
    public static final dev.mapleclient.core.visual.SnapLookMod SNAPLOOK = new dev.mapleclient.core.visual.SnapLookMod();
    public static final dev.mapleclient.core.visual.BiggerItemsMod BIGGER_ITEMS = new dev.mapleclient.core.visual.BiggerItemsMod();
    public static final dev.mapleclient.core.visual.BackgroundFpsMod BACKGROUND_FPS = new dev.mapleclient.core.visual.BackgroundFpsMod();
    public static final dev.mapleclient.core.visual.ViewBobbingMod CALM_VIEW = new dev.mapleclient.core.visual.ViewBobbingMod();
    public static final dev.mapleclient.core.visual.LessClutterMod CLUTTER = new dev.mapleclient.core.visual.LessClutterMod();
    public static final dev.mapleclient.core.visual.BorderlessMod BORDERLESS = new dev.mapleclient.core.visual.BorderlessMod();
    public static final dev.mapleclient.core.player.LeaveGuardMod LEAVE = new dev.mapleclient.core.player.LeaveGuardMod();
    public static final dev.mapleclient.core.pack.PackOrganizerMod PACKS = new dev.mapleclient.core.pack.PackOrganizerMod(false);
    public static final dev.mapleclient.core.visual.SoundsMod SOUNDS = new dev.mapleclient.core.visual.SoundsMod(false);
    public static final dev.mapleclient.core.visual.FlatItemsMod FLAT_ITEMS = new dev.mapleclient.core.visual.FlatItemsMod();
    public static final dev.mapleclient.core.visual.ShinyPotionsMod SHINY_POTIONS = new dev.mapleclient.core.visual.ShinyPotionsMod();
    public static final TimeWeatherMod TIME_WEATHER = new TimeWeatherMod();
    public static final dev.mapleclient.core.player.NametagMod NAMETAG = new dev.mapleclient.core.player.NametagMod();

    private static KeyMapping zoomKey, perspectiveKey, snapKey;
    private static net.minecraft.client.CameraType cameraBefore;
    /** Lets the in-game check hold the zoom key without a keyboard. Never set by the game itself. */
    public static volatile boolean testHoldZoom;
    private static final Anim.Clock CLOCK = new Anim.Clock();
    private static boolean fireShifted;

    // What the player had before a module changed it (valid only while the module's change is applied).
    private static boolean sprintApplied, sneakApplied, rawApplied, hitboxApplied;
    private static boolean prevSprint, prevSneak, prevRaw;
    private static Object prevHitbox;
    private static Object boxesLevel;

    private PvpHooks() { }

    public static MapleMod[] modules() { return new MapleMod[] {ZOOM, HIT_COLOR, LOW_FIRE, CROSSHAIR, TOGGLE, RAW, HITBOXES, FULLBRIGHT, TIME_WEATHER, BLOCK_OUTLINE, FOG, HURT_CAMERA, TITLES, TAB_LIST, GLINT, SATURATION, MOTION_BLUR, ITEM_PHYSICS, FLAT_ITEMS, BIGGER_ITEMS, SHINY_POTIONS, SKIN_LAYERS, CLASSIC, TOOLTIPS, PERSPECTIVE, SNAPLOOK, CHAT, AUTO_TEXT, SCREENSHOTS, NICK_HIDER, WAYPOINTS, TNT, DAMAGE, PARTICLES, SOUNDS, CLUTTER, CALM_VIEW, BACKGROUND_FPS, BORDERLESS, PACKS, LEAVE, NAMETAG}; }

    private static MapleConfig cfg() { return ClientModContext.INSTANCE.config(); }
    /** Whether the Hit Color module is on (armour takes its tint too). */
    public static boolean hitColorOn() { return on(HIT_COLOR); }

    private static boolean on(MapleMod m) { return m.enabled(cfg()); }

    /** Whether your own nametag is drawn in third person (the Nametag module and its option are on). */
    public static boolean showOwnNametag() { return NAMETAG.showOwn(cfg()); }

    /** Registers the zoom key and the tick that applies option-based modules. Call once at client start, after the modules are registered. */
    public static void register() {
        zoomKey = MapleKeyRegistry.register(new KeyMapping("key.maple.zoom", InputConstants.Type.KEYSYM, 67 /* GLFW_KEY_C */, ModKeys.CATEGORY));
        perspectiveKey = MapleKeyRegistry.register(new KeyMapping("key.maple.perspective", InputConstants.Type.KEYSYM, 342 /* GLFW_KEY_LEFT_ALT */, ModKeys.CATEGORY));
        snapKey = MapleKeyRegistry.register(new KeyMapping("key.maple.snaplook", InputConstants.Type.KEYSYM, 86 /* GLFW_KEY_V */, ModKeys.CATEGORY));
        KeyMapping stopwatch = MapleKeyRegistry.register(new KeyMapping("key.maple.stopwatch", InputConstants.Type.KEYSYM, 74 /* GLFW_KEY_J */, ModKeys.CATEGORY));
        KeyMapping stopwatchReset = MapleKeyRegistry.register(new KeyMapping("key.maple.stopwatch_reset", InputConstants.Type.KEYSYM, 75 /* GLFW_KEY_K */, ModKeys.CATEGORY));
        MapleKeyRegistry.onClientTick(mc -> {
            while (stopwatch.consumeClick()) CoreWidgets.stopwatch().toggle(cfg(), System.nanoTime());
            while (stopwatchReset.consumeClick()) CoreWidgets.stopwatch().reset(cfg());
        });
        KeyMapping[] messages = new KeyMapping[AutoTextMod.MESSAGES];
        for (int i = 0; i < messages.length; i++)
            messages[i] = MapleKeyRegistry.register(new KeyMapping("key.maple.auto_text_" + (i + 1), InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), ModKeys.CATEGORY));
        MapleKeyRegistry.onClientTick(mc -> {
            for (int i = 0; i < messages.length; i++) while (messages[i].consumeClick()) sendText(mc, i);
            refreshChatNames(mc);
        });
        KeyMapping waypoints = MapleKeyRegistry.register(new KeyMapping("key.maple.waypoints", InputConstants.Type.KEYSYM, 66 /* GLFW_KEY_B */, ModKeys.CATEGORY));
        KeyMapping addWaypoint = MapleKeyRegistry.register(new KeyMapping("key.maple.waypoint_add", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), ModKeys.CATEGORY));
        MapleKeyRegistry.onClientTick(mc -> {
            while (waypoints.consumeClick()) if (mc.screen == null && mc.player != null) mc.setScreen(dev.mapleclient.client.MapleMenus.waypoints());
            while (addWaypoint.consumeClick())
                if (mc.player != null) mc.gui.setOverlayMessage(net.minecraft.network.chat.Component.literal(WAYPOINTS.add(ClientModContext.INSTANCE, "", "")), false);
            if (mc.player != null) WAYPOINTS.tick(ClientModContext.INSTANCE, mc.player.isAlive());
        });
        MapleKeyRegistry.onClientTick(mc -> trackItems(mc.player));
        MapleKeyRegistry.onClientTick(PvpHooks::apply);
        MapleClientBootstrap.onShutdown(() -> releaseAll(Minecraft.getInstance()));
    }

    public static final dev.mapleclient.core.hud.ItemTrackerMod.Stacks STACKS = new dev.mapleclient.core.hud.ItemTrackerMod.Stacks() {
        @Override public String name(Object stack) { return ((net.minecraft.world.item.ItemStack) stack).getHoverName().getString(); }
        @Override public Object icon(Object stack) { return ((net.minecraft.world.item.ItemStack) stack).copyWithCount(1); }
    };

    /** Tells the item tracker what the player carries. The stack on the mouse and in the small crafting grid haven't left yet. */
    private static void trackItems(net.minecraft.world.entity.player.Player player) {
        var tracker = CoreWidgets.itemTracker();
        long now = System.currentTimeMillis();
        if (!tracker.begin(cfg(), player, player != null && player.isAlive(), now)) return;
        var slots = player.inventoryMenu.slots;
        for (int i = 1; i < slots.size(); i++) trackItem(tracker, slots.get(i).getItem());
        trackItem(tracker, player.containerMenu.getCarried());
        tracker.end(cfg(), now);
    }

    private static void trackItem(dev.mapleclient.core.hud.ItemTrackerMod tracker, net.minecraft.world.item.ItemStack stack) {
        boolean empty = stack.isEmpty();
        tracker.slot(empty ? null : stack, empty ? 0 : stack.getCount(), STACKS);
    }

    // ---- hooks used by the mixins ----------------------------------------------------------------------------------------

    /** The field of view after zoom. Cheap when the module is off. */
    public static float applyZoom(float fov) {
        HookHealth.zoomRan = true;
        HookRegistry.recordRan(HookId.ZOOM_FOV);
        if (!on(ZOOM)) { if (ZOOM.state.active()) ZOOM.state.reset(); return fov; }
        Minecraft mc = Minecraft.getInstance();
        boolean held = testHoldZoom || (zoomKey != null && zoomKey.isDown() && mc.screen == null);
        return fov * ZOOM.state.update(held, ZOOM.target(cfg()), ZOOM.smooth(cfg()), CLOCK.tick());
    }

    /** The camera's angles: the free ones while the player looks around their character, otherwise what the game asked for. */
    public static float cameraYaw(net.minecraft.world.entity.Entity entity, float vanilla) { return looksAround(entity) ? PERSPECTIVE.look.yaw() : vanilla; }
    public static float cameraPitch(net.minecraft.world.entity.Entity entity, float vanilla) { return looksAround(entity) ? PERSPECTIVE.look.pitch() : vanilla; }
    private static boolean looksAround(net.minecraft.world.entity.Entity entity) { return PERSPECTIVE.look.active() && entity == Minecraft.getInstance().player; }

    /** Mouse movement in the units of {@code Entity.turn}. Returns true when it moved the camera and must not turn the player. */
    public static boolean turnCamera(double yaw, double pitch) {
        if (!PERSPECTIVE.look.active()) return false;
        PERSPECTIVE.look.turn((float) yaw * 0.15f, (float) pitch * 0.15f);
        return true;
    }

    private static void applyPerspective(Minecraft mc, MapleConfig c) {
        boolean inGame = mc.player != null && mc.screen == null && mc.getCameraEntity() == mc.player, looks = perspectiveKey != null && perspectiveKey.isDown();
        boolean allowed = on(PERSPECTIVE) && inGame;
        // Perspective goes first: Snaplook lets go of the view before the other one takes it.
        if (SNAPLOOK.update(on(SNAPLOOK) && inGame && !PERSPECTIVE.look.active() && !(allowed && looks), snapKey != null && snapKey.isDown())) {
            if (SNAPLOOK.active()) {
                cameraBefore = mc.options.getCameraType();
                mc.options.setCameraType(SNAPLOOK.front(c) ? net.minecraft.client.CameraType.THIRD_PERSON_FRONT : net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            } else {
                mc.options.setCameraType(cameraBefore);
            }
        }
        float yaw = allowed ? mc.player.getYRot() : 0f, pitch = allowed ? mc.player.getXRot() : 0f;
        if (!PERSPECTIVE.look.update(allowed, looks, PERSPECTIVE.tap(c), yaw, pitch)) return;
        if (PERSPECTIVE.look.active()) {
            cameraBefore = mc.options.getCameraType();
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        } else {
            mc.options.setCameraType(cameraBefore);
        }
    }

    /** Called when the fire overlay starts drawing; returns how far to move it down, or 0 when the module is off. */
    public static float fireOffset() {
        fireShifted = on(LOW_FIRE);
        return fireShifted ? LOW_FIRE.offset(cfg()) : 0f;
    }

    public static boolean fireWasShifted() { boolean s = fireShifted; fireShifted = false; return s; }

    /** The brightness the light map is built with. The Darkness effect stays as dark as the game makes it. */
    public static float brightness(float vanilla) {
        if (!on(FULLBRIGHT)) return vanilla;
        var player = Minecraft.getInstance().player;
        return player != null && player.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS) ? vanilla : FULLBRIGHT.brightness(cfg());
    }

    /** Whether this level's sky follows the Time and Weather module: only the client's copy, and only where there is a sky. */
    private static boolean changesSky(net.minecraft.world.level.Level level) {
        return level instanceof net.minecraft.client.multiplayer.ClientLevel && on(TIME_WEATHER) && level.dimensionType().hasSkyLight();
    }

    public static long dayTime(net.minecraft.world.level.Level level, long real) { return changesSky(level) ? TIME_WEATHER.time(cfg(), real) : real; }
    public static float rain(net.minecraft.world.level.Level level, float real) { return changesSky(level) ? TIME_WEATHER.rain(cfg(), real) : real; }
    public static float thunder(net.minecraft.world.level.Level level, float real) { return changesSky(level) ? TIME_WEATHER.thunder(cfg(), real) : real; }

    /** A chat message as it is shown: with its time in front, which copies the message when it is clicked. */
    public static boolean chatHides(net.minecraft.network.chat.Component message) { return on(CHAT) && CHAT.hides(cfg(), message.getString()); }

    /** How many times in a row this message has come; the previous one then makes room for it. */
    public static int chatTimes(net.minecraft.network.chat.Component message, boolean lastIsNewest) {
        return on(CHAT) ? CHAT.times(cfg(), message.getString(), lastIsNewest) : 1;
    }

    public static net.minecraft.network.chat.Component chatMessage(net.minecraft.network.chat.Component message, int times) {
        if (!on(CHAT)) return message;
        String count = ChatToolsMod.count(times);
        var line = stamped(message);
        return count.isEmpty() ? line : net.minecraft.network.chat.Component.empty().append(line)
            .append(net.minecraft.network.chat.Component.literal(count).withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    private static net.minecraft.network.chat.Component stamped(net.minecraft.network.chat.Component message) {
        String stamp = CHAT.stamp(cfg(), java.time.LocalTime.now());
        if (stamp.isEmpty()) return message;
        var time = net.minecraft.network.chat.Component.literal(stamp).withStyle(net.minecraft.ChatFormatting.GRAY);
        if (CHAT.copies(cfg())) time.withStyle(style -> style
            .withClickEvent(new net.minecraft.network.chat.ClickEvent.CopyToClipboard(message.getString()))
            .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(net.minecraft.network.chat.Component.literal("Click to copy"))));
        return net.minecraft.network.chat.Component.empty().append(time).append(" ").append(message);
    }

    public static void chatArrived(int lines) { if (on(CHAT)) CHAT.arrived(lines, System.nanoTime()); }
    public static float chatSlide() { return CHAT.slide(cfg(), System.nanoTime()); }
    public static boolean chatStaysOpen() { return CHAT.staysOpen(cfg()); }
    public static int chatHistory(int vanilla) { return on(CHAT) ? CHAT.history(cfg()) : vanilla; }

    // ---- Auto Text and Nick Hider ------------------------------------------------------------------------------------------------

    private static void sendText(Minecraft mc, int index) {
        if (mc.player == null) return;
        String text = AUTO_TEXT.pressed(cfg(), index, System.nanoTime());
        if (text == null) return;
        if (text.startsWith("/")) mc.player.connection.sendCommand(text.substring(1));
        else mc.player.connection.sendChat(text);
    }

    private static String chatName;

    private static String realName() { return Minecraft.getInstance().getUser().getName(); }

    /** The player's name as this screen shows it: their own, or the one the Nick Hider puts in its place. */
    public static String ownName() { return NICK_HIDER.shown(cfg(), realName()); }

    /** A name or a line with the player's own name in it, as this screen shows it. */
    public static net.minecraft.network.chat.Component hideName(net.minecraft.network.chat.Component text) { return replaceName(text, ownName()); }

    public static String hideName(String text) { return NickHiderMod.replace(text, realName(), ownName()); }

    /** The chat keeps the real message, so switching the Nick Hider off brings the name back. */
    public static net.minecraft.client.GuiMessage hideNameInChat(net.minecraft.client.GuiMessage message) {
        var content = replaceName(message.content(), NICK_HIDER.shownInChat(cfg(), realName()));
        return content == message.content() ? message : new net.minecraft.client.GuiMessage(message.addedTime(), content, message.signature(), message.tag());
    }

    /** Every piece of the text keeps its style, clicks included. */
    private static net.minecraft.network.chat.Component replaceName(net.minecraft.network.chat.Component text, String shown) {
        String own = realName();
        if (text == null || own.equals(shown)) return text;
        String plain = text.getString();
        if (NickHiderMod.replace(plain, own, shown) == plain) return text;
        var out = net.minecraft.network.chat.Component.empty();
        text.visit((style, part) -> {
            out.append(net.minecraft.network.chat.Component.literal(NickHiderMod.replace(part, own, shown)).withStyle(style));
            return java.util.Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        return out;
    }

    /** Lays the chat out again when the name shown in it has changed. */
    private static void refreshChatNames(Minecraft mc) {
        String name = NICK_HIDER.shownInChat(cfg(), realName());
        if (chatName != null && !chatName.equals(name)) mc.gui.getChat().rescaleChat();
        chatName = name;
    }

    // ---- Titles and the tab list -------------------------------------------------------------------------------------------------

    public static boolean titlesHidden() { return on(TITLES) && !TITLES.shows(cfg()); }

    /** The size of both title lines as a part of the game's own. */
    public static float titleScale(net.minecraft.client.gui.Font font, net.minecraft.network.chat.Component title, net.minecraft.network.chat.Component subtitle, int screenWidth) {
        if (!on(TITLES)) return 1;
        return TITLES.scale(cfg(), Math.max(font.width(title) * 4, subtitle == null ? 0 : font.width(subtitle) * 2), screenWidth);
    }

    public static boolean glintHidden() { return on(GLINT) && !GLINT.shows(cfg()); }
    public static boolean glintColored() { return on(GLINT); }
    public static int glintColor() { return GLINT.argb(cfg()); }

    public static int tabPingRoom(int vanilla) { return on(TAB_LIST) ? TAB_LIST.room(cfg(), vanilla) : vanilla; }
    public static boolean tabHeaderHidden() { return on(TAB_LIST) && !TAB_LIST.header(cfg()); }
    public static boolean tabFooterHidden() { return on(TAB_LIST) && !TAB_LIST.footer(cfg()); }

    /** Draws a player's ping in the tab list; false leaves it to the game. */
    public static boolean drawTabPing(net.minecraft.client.gui.GuiGraphics g, int right, int y, int ms) {
        if (!on(TAB_LIST) || TAB_LIST.bars(cfg())) return false;
        String text = TAB_LIST.text(cfg(), ms);
        var font = net.minecraft.client.Minecraft.getInstance().font;
        if (!text.isEmpty()) g.drawString(font, text, right - 1 - font.width(text), y, TAB_LIST.color(cfg(), ms));
        return true;
    }

    // ---- Colour saturation and tooltips ------------------------------------------------------------------------------------------

    private static final dev.mapleclient.client.render.MotionBlur MOTION = new dev.mapleclient.client.render.MotionBlur();

    /** Mixes the last world picture into the finished one, before the HUD is drawn on it. */
    public static void blurMotion() {
        if (!on(MOTION_BLUR)) { MOTION.close(); return; }
        MOTION.apply(Minecraft.getInstance().getMainRenderTarget(), MOTION_BLUR.keep(cfg(), System.nanoTime()));
    }

    /** Recolours the finished world picture, before the HUD is drawn on it. */
    public static void saturate(com.mojang.blaze3d.resource.GraphicsResourceAllocator resources) {
        if (!on(SATURATION)) return;
        int percent = SATURATION.percent(cfg());
        if (percent == 100) return;
        var mc = net.minecraft.client.Minecraft.getInstance();
        var effect = mc.getShaderManager().getPostChain(net.minecraft.resources.Identifier.fromNamespaceAndPath("maple_core", "saturation_" + percent),
            net.minecraft.client.renderer.LevelTargetBundle.MAIN_TARGETS);
        if (effect != null) effect.process(mc.getMainRenderTarget(), resources);
    }

    public static void scrollTooltip(double notches) { if (on(TOOLTIPS)) TOOLTIPS.scrolled(notches, System.currentTimeMillis()); }

    public static org.joml.Vector2ic placeTooltip(org.joml.Vector2ic placed, int width, int height, int screenHeight) {
        if (!on(TOOLTIPS)) return placed;
        int top = TOOLTIPS.top(cfg(), placed.y(), height, screenHeight, 31 * width + height, System.currentTimeMillis());
        return top == placed.y() ? placed : new org.joml.Vector2i(placed.x(), top);
    }

    /** The projection the world is drawn with, kept while markers need it. */
    public static org.joml.Matrix4f worldProjection(org.joml.Matrix4f projection, net.minecraft.client.Camera camera) {
        dev.mapleclient.client.glyph.Nametags.projection(projection.m11());
        if (on(WAYPOINTS) || on(TNT) || on(DAMAGE)) ClientModContext.INSTANCE.look(projection, camera);
        return projection;
    }

    // ---- Classic PvP -----------------------------------------------------------------------------------------------------------

    public static boolean steadyItem() { return CLASSIC.steady(cfg()); }
    public static boolean swingsWhileUsing() { return CLASSIC.swings(cfg()); }

    /** Whether the player holds a sword and a shield, and the sword should be seen in its place. */
    public static boolean swordHidesShield(net.minecraft.world.entity.player.Player player) {
        return CLASSIC.swordBlocks(cfg()) && player.getOffhandItem().getItem() instanceof net.minecraft.world.item.ShieldItem
            && player.getMainHandItem().is(net.minecraft.tags.ItemTags.SWORDS);
    }

    // ---- Player skins ---------------------------------------------------------------------------------------------------------

    public static boolean raisesSkin(double distanceSquared) { return SKIN_LAYERS.near(cfg(), distanceSquared); }
    public static boolean raisesOwnSleeve() { return SKIN_LAYERS.hand(cfg()); }
    public static float skinDepth() { return SKIN_LAYERS.depth(cfg()); }

    // ---- Dropped items --------------------------------------------------------------------------------------------------------

    /** How many times its usual size this dropped item is drawn. */
    public static float itemScale(net.minecraft.world.item.ItemStack stack) {
        return on(BIGGER_ITEMS) ? BIGGER_ITEMS.scale(cfg(), net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath()) : 1;
    }

    public static boolean itemsLie() { return on(ITEM_PHYSICS); }

    /** Whether this item is a flat picture that turns to the player; that goes before Item Physics. */
    public static boolean facesPlayer(net.minecraft.client.renderer.entity.state.ItemEntityRenderState state) {
        return on(FLAT_ITEMS) && state.item.getModelBoundingBox().getZsize() <= 0.0625f;
    }

    // ---- Potions --------------------------------------------------------------------------------------------------------------

    public static boolean potionShines(net.minecraft.world.item.ItemStack stack) {
        var potion = stack.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
        return potion != null && potion.hasEffects() && SHINY_POTIONS.enabled(cfg()) && SHINY_POTIONS.shines(cfg());
    }

    /** Fills the place of a potion in a menu or the hotbar before the potion is drawn. */
    public static void behindItem(net.minecraft.client.gui.GuiGraphics graphics, net.minecraft.world.item.ItemStack stack, int x, int y) {
        var potion = stack.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
        if (potion == null || !potion.hasEffects()) return;
        int argb = SHINY_POTIONS.behind(cfg(), potion.getColor());
        if (argb != 0) dev.mapleclient.core.visual.ShinyPotionsMod.fill(graphics::fill, x, y, argb);
    }

    /** Places a dropped item on the ground, whatever its size and shape. */
    public static void layItem(com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.entity.state.ItemEntityRenderState state) {
        if (!(state instanceof dev.mapleclient.client.render.RestingItem item)) return;
        var box = state.item.getModelBoundingBox();
        float depth = (float) box.getZsize(), halfHeight = (float) box.getYsize() / 2;
        // The game's own rule for what it stacks in layers and what in a heap.
        boolean flat = depth <= 0.0625f;
        float halfDepth = flat ? depth * (1 + 1.5f * (state.count - 1)) / 2 : depth / 2;
        float angle = ITEM_PHYSICS.angle(cfg(), item.maple$entity(), item.maple$resting(), flat, System.nanoTime());
        float heap = 0;
        if (!flat && state.count > 1) {
            HEAP.setSeed(state.seed);
            heap = dev.mapleclient.core.visual.ItemPhysicsMod.lowest(HEAP::nextFloat, state.count);
        }
        pose.translate(0, dev.mapleclient.core.visual.ItemPhysicsMod.lift(angle, halfHeight, halfDepth) + heap + dev.mapleclient.core.visual.ItemPhysicsMod.layer(item.maple$entity()), 0);
        pose.mulPose(com.mojang.math.Axis.YP.rotation(state.bobOffset));
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(angle));
        var middle = box.getCenter();
        pose.translate(-middle.x, -middle.y, -middle.z);
    }

    private static final net.minecraft.util.RandomSource HEAP = net.minecraft.util.RandomSource.create();

    // ---- Particles ------------------------------------------------------------------------------------------------------------

    private static boolean addingHitParticles;

    /** The leave button of the pause menu was clicked. Returns false, and asks on the button, if that was only the first click. */
    public static boolean mayLeave(net.minecraft.client.gui.components.Button button, boolean ownWorld) {
        if (LEAVE.clicked(cfg(), ownWorld, System.currentTimeMillis())) return true;
        button.setMessage(net.minecraft.network.chat.Component.literal(dev.mapleclient.core.player.LeaveGuardMod.LABEL));
        return false;
    }

    public static int frameLimit(boolean windowActive, int limit) { return BACKGROUND_FPS.limit(cfg(), windowActive, limit); }
    public static boolean worldSways() { return CALM_VIEW.worldSways(cfg()); }
    public static boolean handSways() { return CALM_VIEW.handSways(cfg()); }

    public static boolean hidesStuckArrows() { return CLUTTER.hidesStuckArrows(cfg()); }
    public static boolean hidesLandedArrows() { return CLUTTER.hidesLandedArrows(cfg()); }
    public static boolean hidesHeads() { return CLUTTER.hidesHeads(cfg()); }

    /** Whether fullscreen is a window without a border. */
    public static boolean borderless() { return dev.mapleclient.core.visual.BorderlessMod.supported() && on(BORDERLESS); }

    public static boolean sortsPacks() { return on(PACKS); }
    public static void nextPackOrder() { PACKS.next(cfg()); }
    public static net.minecraft.network.chat.Component packOrder() { return net.minecraft.network.chat.Component.literal(PACKS.button(cfg())); }

    /** The packs that aren't chosen, in the player's order. Only those from the pack folder have a time. */
    public static java.util.stream.Stream<net.minecraft.client.gui.screens.packs.PackSelectionModel.Entry> sortedPacks(
            java.util.stream.Stream<net.minecraft.client.gui.screens.packs.PackSelectionModel.Entry> packs, java.nio.file.Path folder) {
        if (!on(PACKS)) return packs;
        return PACKS.sorted(cfg(), packs.toList(), new dev.mapleclient.core.pack.PackOrganizerMod.Packs<net.minecraft.client.gui.screens.packs.PackSelectionModel.Entry>() {
            @Override public String name(net.minecraft.client.gui.screens.packs.PackSelectionModel.Entry pack) { return pack.getTitle().getString(); }
            @Override public long time(net.minecraft.client.gui.screens.packs.PackSelectionModel.Entry pack) {
                String id = pack.getId();
                return id.startsWith("file/") ? folder.resolve(id.substring(5)).toFile().lastModified() : 0;
            }
        }).stream();
    }

    /** How loud to play a sound the game wants to play this loud. */
    public static float soundVolume(net.minecraft.client.resources.sounds.SoundInstance sound, float volume) {
        return SOUNDS.volume(cfg(), sound.getIdentifier().getPath(), volume);
    }

    /** Whether the hit particles the game asked for are taken care of, and it must not add its own. */
    public static boolean replaceHitParticles(net.minecraft.client.particle.ParticleEngine engine, net.minecraft.world.entity.Entity entity, net.minecraft.core.particles.ParticleOptions kind) {
        boolean critical = kind == net.minecraft.core.particles.ParticleTypes.CRIT;
        if (addingHitParticles || !critical && kind != net.minecraft.core.particles.ParticleTypes.ENCHANTED_HIT) return false;
        int times = PARTICLES.onGameHit(cfg(), entity.getId(), critical ? dev.mapleclient.core.visual.ParticlesMod.Hit.CRITICAL : dev.mapleclient.core.visual.ParticlesMod.Hit.ENCHANTED,
            System.currentTimeMillis());
        if (times == 1) return false;
        addHitParticles(engine, entity, kind, times);
        return true;
    }

    /** The local player is attacking {@code target}. */
    public static void attacked(net.minecraft.world.entity.Entity target) {
        if (!(target instanceof net.minecraft.world.entity.LivingEntity)) return;
        DAMAGE.attacked(ClientModContext.INSTANCE, target.getId(), System.currentTimeMillis());
        var kind = PARTICLES.onAttack(cfg(), target.getId(), System.currentTimeMillis());
        if (kind != null) addHitParticles(Minecraft.getInstance().particleEngine, target, kind == dev.mapleclient.core.visual.ParticlesMod.Hit.CRITICAL
            ? net.minecraft.core.particles.ParticleTypes.CRIT : net.minecraft.core.particles.ParticleTypes.ENCHANTED_HIT, PARTICLES.times(cfg()));
    }

    private static void addHitParticles(net.minecraft.client.particle.ParticleEngine engine, net.minecraft.world.entity.Entity entity, net.minecraft.core.particles.ParticleOptions kind, int times) {
        addingHitParticles = true;
        try { for (int i = 0; i < times; i++) engine.createTrackingEmitter(entity, kind); } finally { addingHitParticles = false; }
    }

    public static boolean hidesBlockPieces() { return PARTICLES.hidesBlocks(cfg()); }
    public static boolean hidesExplosions() { return PARTICLES.hidesExplosions(cfg()); }

    public static boolean hidesParticle(net.minecraft.core.particles.ParticleOptions kind, double x, double y, double z) {
        if (kind == net.minecraft.core.particles.ParticleTypes.EXPLOSION || kind == net.minecraft.core.particles.ParticleTypes.EXPLOSION_EMITTER) return hidesExplosions();
        if (kind.getType() != net.minecraft.core.particles.ParticleTypes.ENTITY_EFFECT || !PARTICLES.hidesMyBubbles(cfg())) return false;
        var player = Minecraft.getInstance().player;
        return player != null && player.getBoundingBox().inflate(0.3).contains(x, y, z);
    }

    // ---- Block outline, fog, hurt camera ---------------------------------------------------------------------------------------

    public static boolean blockOutlineHidden() { return on(BLOCK_OUTLINE) && !BLOCK_OUTLINE.shows(cfg()); }

    /** The game's high contrast outline is an accessibility choice and keeps its colour. */
    public static int blockOutlineColor(int vanilla) { return on(BLOCK_OUTLINE) && (vanilla & 0xFFFFFF) == 0 ? BLOCK_OUTLINE.argb(cfg()) : vanilla; }
    /** Tints the sides of the outlined block. It draws at once, so the game's own outline follows as usual. */
    public static void fillBlock(net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers, com.mojang.blaze3d.vertex.PoseStack pose,
                                 net.minecraft.client.renderer.state.LevelRenderState level) {
        int argb = on(BLOCK_OUTLINE) ? BLOCK_OUTLINE.fill(cfg()) : 0;
        var block = level.blockOutlineRenderState;
        if (argb == 0 || block == null) return;
        var type = net.minecraft.client.renderer.rendertype.RenderTypes.debugFilledBox();
        var out = buffers.getBuffer(type);
        var at = pose.last();
        double x = block.pos().getX() - level.cameraRenderState.pos.x, y = block.pos().getY() - level.cameraRenderState.pos.y,
            z = block.pos().getZ() - level.cameraRenderState.pos.z, edge = 0.002;
        block.shape().forAllBoxes((x0, y0, z0, x1, y1, z1) -> dev.mapleclient.core.visual.BoxSides.add(x + x0 - edge, y + y0 - edge, z + z0 - edge,
            x + x1 + edge, y + y1 + edge, z + z1 + edge, (cx, cy, cz) -> out.addVertex(at, (float) cx, (float) cy, (float) cz).setColor(argb)));
        buffers.endBatch(type);
    }

    public static float blockOutlineWidth(float vanilla) { return on(BLOCK_OUTLINE) ? BLOCK_OUTLINE.width(cfg()) : vanilla; }

    public static float hurtTilt(float vanilla) { return on(HURT_CAMERA) ? vanilla * HURT_CAMERA.strength(cfg()) : vanilla; }

    /**
     * Thins fog given as start and end distances: first the place's own, then the one at the edge of the loaded world. Fog the player
     * is meant to be hindered by, in water, lava or powder snow or by an effect, stays.
     */
    public static void thinFog(net.minecraft.client.Camera camera, float[] fog) {
        if (!on(FOG) || camera.getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE) return;
        if (camera.entity() instanceof net.minecraft.world.entity.LivingEntity living
            && (living.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS) || living.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS))) return;
        for (int at = FOG.thick(cfg()) ? 0 : 2; at < 4; at += 2) {
            float start = fog[at], end = fog[at + 1];
            fog[at] = FOG.start(cfg(), start, end);
            fog[at + 1] = FOG.end(cfg(), end);
        }
    }

    // ---- Hitboxes: how the game's own boxes are drawn -----------------------------------------------------------------------

    /** Whether the game's hitbox display should skip this entity, because its kind is switched off. False whenever the module is off. */
    public static boolean hitboxHidden(net.minecraft.world.entity.Entity entity) {
        if (!on(HITBOXES)) return false;
        HitboxesMod.Kind kind = entity instanceof net.minecraft.world.entity.player.Player ? HitboxesMod.Kind.PLAYER
            : entity instanceof net.minecraft.world.entity.monster.Enemy ? HitboxesMod.Kind.HOSTILE
            : entity instanceof net.minecraft.world.entity.Mob ? HitboxesMod.Kind.PASSIVE : HitboxesMod.Kind.OTHER;
        return !HITBOXES.shows(cfg(), kind);
    }

    /**
     * One box of the game's hitbox display, with the chosen colour, opacity and line width. The game's white box takes the chosen colour;
     * the other boxes (the seat of a rider, the eye height box) keep their own colour and only take opacity and width. The eye height box
     * can be switched off. Anything passes through unchanged while the module is off, so the game's own F3+B looks as it always does.
     */
    public static net.minecraft.gizmos.GizmoProperties hitboxCuboid(net.minecraft.world.phys.AABB box, net.minecraft.gizmos.GizmoStyle style) {
        if (!on(HITBOXES)) return net.minecraft.gizmos.Gizmos.cuboid(box, style);
        MapleConfig c = cfg();
        int own = style.stroke();
        if ((own & 0xFFFFFF) == 0xFF0000 && !HITBOXES.eyeLine(c)) return net.minecraft.gizmos.GizmoCollector.IGNORED;
        int mine = HITBOXES.argb(c);
        int rgb = own == -1 ? (mine & 0xFFFFFF) : (own & 0xFFFFFF);
        return net.minecraft.gizmos.Gizmos.cuboid(box, net.minecraft.gizmos.GizmoStyle.stroke((mine & 0xFF000000) | rgb, (float) HITBOXES.lineWidth(c)));
    }

    /** One arrow of the game's hitbox display (the look direction and the movement): chosen opacity and width, or none when switched off. */
    public static net.minecraft.gizmos.GizmoProperties hitboxArrow(net.minecraft.world.phys.Vec3 from, net.minecraft.world.phys.Vec3 to, int color) {
        if (!on(HITBOXES)) return net.minecraft.gizmos.Gizmos.arrow(from, to, color);
        MapleConfig c = cfg();
        int rgb = color & 0xFFFFFF;
        if (rgb == 0x0000FF && !HITBOXES.lookLine(c)) return net.minecraft.gizmos.GizmoCollector.IGNORED;
        if (rgb == 0xFF0000 && !HITBOXES.eyeLine(c)) return net.minecraft.gizmos.GizmoCollector.IGNORED;
        return net.minecraft.gizmos.Gizmos.arrow(from, to, (HITBOXES.argb(c) & 0xFF000000) | rgb, (float) HITBOXES.lineWidth(c));
    }

    private static final Identifier CROSSHAIR_SPRITE = Identifier.fromNamespaceAndPath("minecraft", "hud/crosshair");

    /**
     * The game's crosshair sprite call, with the Custom Crosshair's colour, opacity and size applied when its Native shape is chosen.
     * It is the game's own sprite through the game's own call, so it keeps the game's quality; every other sprite passes through.
     */
    public static void blitCrosshair(GuiGraphics g, com.mojang.blaze3d.pipeline.RenderPipeline pipeline, Identifier sprite, int x, int y, int w, int h) {
        if (!on(CROSSHAIR) || !CrosshairMod.isNative(cfg()) || !CROSSHAIR_SPRITE.equals(sprite)) { g.blitSprite(pipeline, sprite, x, y, w, h); return; }
        MapleConfig c = cfg();
        int s = Math.max(1, Math.round(w * CrosshairMod.nativeScale(c)));
        int nx = x + (w - s) / 2, ny = y + (h - s) / 2;
        g.blitSprite(CrosshairMod.nativeBlend(c) ? pipeline : net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, sprite, nx, ny, s, s, CrosshairMod.argb(c));
    }

    /** The native crosshair as the settings preview shows it (plain colour: the preview has no scene to invert). */
    public static void drawNativePreview(GuiGraphics g, int cx, int cy) {
        MapleConfig c = cfg();
        drawNativePreview(g, cx, cy, CrosshairMod.nativeScale(c), CrosshairMod.argb(c));
    }

    /** The native crosshair with explicit values, used by previews that must not mutate player settings. */
    public static void drawNativePreview(GuiGraphics g, int cx, int cy, float scale, int color) {
        int s = Math.max(1, Math.round(15 * scale));
        g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, CROSSHAIR_SPRITE, cx - s / 2, cy - s / 2, s, s, color);
    }

    /** Whether the crosshair is drawn in this view. */
    public static boolean crosshairIn(net.minecraft.client.CameraType view) {
        return on(CROSSHAIR) && !view.isFirstPerson() ? CrosshairMod.inThirdPerson(cfg(), false) : view.isFirstPerson();
    }

    /** Draws the custom-shaped crosshair and returns true when it replaced the vanilla one (never for the Native shape). */
    public static boolean drawCrosshair(GuiGraphics g) {
        HookHealth.crosshairRan = true;
        HookRegistry.recordRan(HookId.CROSSHAIR);
        if (!on(CROSSHAIR) || CrosshairMod.isNative(cfg())) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !crosshairIn(mc.options.getCameraType())) return false;
        CrosshairMod.draw(McCanvas.of(g), g.guiWidth() / 2, g.guiHeight() / 2, cfg());
        return true;
    }

    // ---- option-based modules ------------------------------------------------------------------------------------------------

    private static void apply(Minecraft mc) {
        if ((Object) mc.getWindow() instanceof dev.mapleclient.client.render.BorderlessWindow window) window.maple$refresh();
        if (mc.options == null) return;
        MapleConfig c = cfg();
        boolean wantSprint = on(TOGGLE) && TOGGLE.sprint(c), wantSneak = on(TOGGLE) && TOGGLE.sneak(c);
        if (wantSprint != sprintApplied) {
            if (wantSprint) { prevSprint = mc.options.toggleSprint().get(); mc.options.toggleSprint().set(true); } else mc.options.toggleSprint().set(prevSprint);
            sprintApplied = wantSprint;
        }
        if (wantSneak != sneakApplied) {
            if (wantSneak) { prevSneak = mc.options.toggleCrouch().get(); mc.options.toggleCrouch().set(true); } else mc.options.toggleCrouch().set(prevSneak);
            sneakApplied = wantSneak;
        }
        boolean wantRaw = on(RAW);
        if (wantRaw != rawApplied) {
            if (wantRaw) { prevRaw = mc.options.rawMouseInput().get(); mc.options.rawMouseInput().set(true); } else mc.options.rawMouseInput().set(prevRaw);
            rawApplied = wantRaw;
        }
        applyPerspective(mc, c);
        applyHitColor(mc);
        HookHealth.tick(mc);
        boolean wantBoxes = on(HITBOXES);
        if (wantBoxes != hitboxApplied) { setHitboxes(mc, wantBoxes); hitboxApplied = wantBoxes; }
        else if (wantBoxes && mc.level != null && mc.level != boxesLevel && !Boolean.TRUE.equals(hitboxesShown(mc))) setHitboxes(mc, true);   // a new world or dimension: make sure the display is still on
        boxesLevel = mc.level;
    }

    /** Puts every changed option back (game closing). */
    private static void releaseAll(Minecraft mc) {
        if (mc.options == null) return;
        if (sprintApplied) { mc.options.toggleSprint().set(prevSprint); sprintApplied = false; }
        if (sneakApplied) { mc.options.toggleCrouch().set(prevSneak); sneakApplied = false; }
        if (rawApplied) { mc.options.rawMouseInput().set(prevRaw); rawApplied = false; }
        if (hitboxApplied) { setHitboxes(mc, false); hitboxApplied = false; }
        if (hitColorApplied != 0) paintHitFlash(mc, HitColorMod.vanillaArgb());
        hitColorApplied = 0;
    }

    // ---- hit colour -------------------------------------------------------------------------------------------------------------

    /** ARGB currently painted into the game's hit-flash texture by this module, or 0 while the game's own colour is in place. */
    private static int hitColorApplied;

    /** Keeps the game's hit-flash colour in step with the Hit Color module (it is repainted only when the setting changes). */
    private static void applyHitColor(Minecraft mc) {
        int want = on(HIT_COLOR) ? HIT_COLOR.argb(cfg()) : 0;
        if (want == hitColorApplied) return;
        paintHitFlash(mc, want == 0 ? HitColorMod.vanillaArgb() : want);
        hitColorApplied = want;   // also when the texture is unreachable on this game version: do not retry every tick
    }

    /**
     * Paints the red half of the game's overlay texture (the 16x16 texture that tints a hurt entity, armour included) in one colour.
     * Rows 0 to 7 are the red hurt flash; the rest is the white creeper/TNT flash and is left alone. Returns false when this game
     * version has no such texture.
     */
    public static boolean paintHitFlash(Minecraft mc, int argb) {
        try {
            if (mc.gameRenderer == null) return false;
            net.minecraft.client.renderer.texture.OverlayTexture overlay = mc.gameRenderer.overlayTexture();
            for (Field f : net.minecraft.client.renderer.texture.OverlayTexture.class.getDeclaredFields()) {
                if (f.getType() != net.minecraft.client.renderer.texture.DynamicTexture.class) continue;
                f.setAccessible(true);
                var tex = (net.minecraft.client.renderer.texture.DynamicTexture) f.get(overlay);
                var pixels = tex == null ? null : tex.getPixels();
                if (pixels == null) return false;
                for (int y = 0; y < 8; y++) for (int x = 0; x < 16; x++) pixels.setPixel(x, y, argb);
                tex.upload();
                return true;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            dev.mapleclient.core.log.CoreLog.warn("Hit Color: the game's hit flash could not be recoloured", e);
        }
        return false;
    }

    /** The colour of the hit flash's red half as it is now (ARGB), or 0 when it cannot be read. For checks. */
    public static int hitFlashPixel(Minecraft mc) {
        try {
            for (Field f : net.minecraft.client.renderer.texture.OverlayTexture.class.getDeclaredFields()) {
                if (f.getType() != net.minecraft.client.renderer.texture.DynamicTexture.class) continue;
                f.setAccessible(true);
                var tex = (net.minecraft.client.renderer.texture.DynamicTexture) f.get(mc.gameRenderer.overlayTexture());
                return tex.getPixels().getPixel(0, 0);
            }
        } catch (ReflectiveOperationException | RuntimeException e) { return 0; }
        return 0;
    }

    /** Whether the game's own entity hitbox display is currently on, or null when this game version has no such entry. */
    public static Boolean hitboxesShown(Minecraft mc) {
        try {
            var list = debugList(mc);
            return list == null ? null : list.isCurrentlyEnabled(hitboxId());
        } catch (ReflectiveOperationException | RuntimeException e) { return null; }
    }

    /**
     * Turns the game's own hitbox display on, or puts it back to what the player had. The game's list is found by its type, never by a
     * field name, so it works under the real game's names as well as the development names.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void setHitboxes(Minecraft mc, boolean on) {
        try {
            var list = debugList(mc);
            if (list == null) return;
            Identifier id = hitboxId();
            if (on) {
                if (prevHitbox == null) prevHitbox = list.getStatus(id);   // keep what the player had, even when switching on twice
                list.setStatus(id, (net.minecraft.client.gui.components.debug.DebugScreenEntryStatus) net.minecraft.client.gui.components.debug.DebugScreenEntryStatus.ALWAYS_ON);
            } else if (prevHitbox != null) {
                list.setStatus(id, (net.minecraft.client.gui.components.debug.DebugScreenEntryStatus) prevHitbox);
                prevHitbox = null;
            }
            refreshDebugRenderers(mc);
        } catch (ReflectiveOperationException | RuntimeException e) {
            dev.mapleclient.core.log.CoreLog.warn("Hitboxes: the game's hitbox display could not be switched", e);
        }
    }

    /**
     * The game keeps a list of the debug renderers that are on and rebuilds it when its own F3 keys are pressed, not when the status is
     * set from code. Asking it to rebuild is what makes a changed hitbox status show up on screen.
     */
    private static void refreshDebugRenderers(Minecraft mc) {
        try {
            Object[] owners = {mc, mc.levelRenderer, mc.gameRenderer};
            for (Object owner : owners) {
                if (owner == null) continue;
                for (Field f : owner.getClass().getDeclaredFields()) {
                    if (f.getType() != net.minecraft.client.renderer.debug.DebugRenderer.class) continue;
                    f.setAccessible(true);
                    var renderer = (net.minecraft.client.renderer.debug.DebugRenderer) f.get(owner);
                    if (renderer != null) { renderer.refreshRendererList(); return; }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            dev.mapleclient.core.log.CoreLog.warn("Hitboxes: the game's debug renderers could not be refreshed", e);
        }
    }

    /**
     * The game's own hitbox entry. It is a direct reference on purpose: the field used to be looked up by its name, and a name written as
     * a string is not translated when the mod is built for the real game (whose names differ from the development names), so Hitboxes
     * worked in every check and never in the launcher.
     */
    private static Identifier hitboxId() {
        return net.minecraft.client.gui.components.debug.DebugScreenEntries.ENTITY_HITBOXES;
    }

    private static net.minecraft.client.gui.components.debug.DebugScreenEntryList debugList(Minecraft mc) throws ReflectiveOperationException {
        for (Field f : Minecraft.class.getDeclaredFields()) {
            if (f.getType() == net.minecraft.client.gui.components.debug.DebugScreenEntryList.class) {
                f.setAccessible(true);
                return (net.minecraft.client.gui.components.debug.DebugScreenEntryList) f.get(mc);
            }
        }
        return null;
    }
}
