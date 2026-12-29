package dev.mapleclient.legacy.mod;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.chat.AutoTextMod;
import dev.mapleclient.core.chat.ChatToolsMod;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.player.HeldKeysMod;
import dev.mapleclient.core.player.LeaveGuardMod;
import dev.mapleclient.core.player.ServerSwitcherMod;
import dev.mapleclient.core.player.SteadyInventoryMod;
import dev.mapleclient.core.player.NametagMod;
import dev.mapleclient.core.player.NickHiderMod;
import dev.mapleclient.core.pvp.CrosshairMod;
import dev.mapleclient.core.pvp.HitColorMod;
import dev.mapleclient.core.pvp.HitboxesMod;
import dev.mapleclient.core.pvp.KeyLatch;
import dev.mapleclient.core.pvp.LowFireMod;
import dev.mapleclient.core.pvp.RawInputMod;
import dev.mapleclient.core.pvp.ToggleSprintMod;
import dev.mapleclient.core.pvp.ZoomMod;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.screenshot.ScreenshotToolsMod;
import dev.mapleclient.core.visual.BlockOutlineMod;
import dev.mapleclient.core.visual.BoxSides;
import dev.mapleclient.core.visual.ChunkBordersMod;
import dev.mapleclient.core.visual.FieldOfViewMod;
import dev.mapleclient.core.visual.FogMod;
import dev.mapleclient.core.visual.FullbrightMod;
import dev.mapleclient.core.visual.GlintMod;
import dev.mapleclient.core.visual.HurtCameraMod;
import dev.mapleclient.core.visual.SaturationMod;
import dev.mapleclient.core.visual.SkinLayersMod;
import dev.mapleclient.core.visual.TabListMod;
import dev.mapleclient.core.visual.TitlesMod;
import dev.mapleclient.core.visual.TntCountdownMod;
import dev.mapleclient.core.visual.TooltipScrollMod;
import dev.mapleclient.core.visual.ClassicPvpMod;
import dev.mapleclient.core.visual.FlatItemsMod;
import dev.mapleclient.core.visual.ItemPhysicsMod;
import dev.mapleclient.core.visual.ShinyPotionsMod;
import dev.mapleclient.core.pack.PackOrganizerMod;
import dev.mapleclient.core.visual.BackgroundFpsMod;
import dev.mapleclient.core.visual.BiggerItemsMod;
import dev.mapleclient.core.visual.BorderlessMod;
import dev.mapleclient.core.visual.LessClutterMod;
import dev.mapleclient.core.visual.SnapLookMod;
import dev.mapleclient.core.visual.ViewBobbingMod;
import dev.mapleclient.core.visual.SoundsMod;
import dev.mapleclient.core.visual.MenuBlurMod;
import dev.mapleclient.core.visual.MotionBlurMod;
import dev.mapleclient.core.visual.DamageIndicatorMod;
import dev.mapleclient.core.visual.ParticlesMod;
import dev.mapleclient.core.visual.PerspectiveMod;
import dev.mapleclient.core.visual.TimeWeatherMod;
import dev.mapleclient.core.waypoint.WaypointsMod;
import dev.mapleclient.legacy.hud.LegacyModContext;
import dev.mapleclient.legacy.hud.LegacyWorldView;
import dev.mapleclient.legacy.mixin.ResourcePackEntryAccessor;
import dev.mapleclient.legacy.ui.LegacyCanvas;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.particle.ParticleManager;
import net.minecraft.client.particle.ParticleType;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.json.ModelTransformation;
import net.minecraft.client.gui.screen.resourcepack.ResourcePackEntryWidget;
import net.minecraft.client.gui.screen.resourcepack.ResourcePackWidget;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.util.Window;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.item.Items;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.lwjgl.input.Keyboard;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.PotionItem;
import org.lwjgl.opengl.GL11;

import java.time.LocalTime;
import java.util.List;
import java.util.Random;

/** Where the shared gameplay modules meet Minecraft 1.8.9. The mixins only ask this class. Nothing here is written to the game's options. */
public final class LegacyMods {
    public static final KeyBinding ZOOM_KEY = new KeyBinding("key.maple.zoom", Keyboard.KEY_C, "key.category.maple_core.general");
    public static final KeyBinding PERSPECTIVE_KEY = new KeyBinding("key.maple.perspective", Keyboard.KEY_LMENU, "key.category.maple_core.general");
    public static final KeyBinding SNAPLOOK_KEY = new KeyBinding("key.maple.snaplook", Keyboard.KEY_V, "key.category.maple_core.general");
    private static final ZoomMod ZOOM = new ZoomMod();
    private static final ToggleSprintMod TOGGLE = new ToggleSprintMod();
    private static final CrosshairMod CROSSHAIR = new CrosshairMod();
    private static final LowFireMod LOW_FIRE = new LowFireMod();
    private static final HitColorMod HIT_COLOR = new HitColorMod();
    private static final HitboxesMod HITBOXES = new HitboxesMod();
    private static final FullbrightMod FULLBRIGHT = new FullbrightMod();
    private static final BlockOutlineMod BLOCK_OUTLINE = new BlockOutlineMod();
    private static final FieldOfViewMod FIELD_OF_VIEW = new FieldOfViewMod();
    private static final TitlesMod TITLES = new TitlesMod();
    private static final TabListMod TAB_LIST = new TabListMod();
    private static final GlintMod GLINT = new GlintMod();
    private static final ClassicPvpMod CLASSIC = new ClassicPvpMod(false);
    private static final ItemPhysicsMod ITEM_PHYSICS = new ItemPhysicsMod();
    private static final SkinLayersMod SKIN_LAYERS = new SkinLayersMod();
    private static final MotionBlurMod MOTION_BLUR = new MotionBlurMod();
    private static final SaturationMod SATURATION = new SaturationMod();
    private static final MenuBlurMod MENU_BLUR = new MenuBlurMod();
    private static final TooltipScrollMod TOOLTIPS = new TooltipScrollMod();
    private static final ChunkBordersMod CHUNK_BORDERS = new ChunkBordersMod();
    private static final FogMod FOG = new FogMod();
    private static final HurtCameraMod HURT_CAMERA = new HurtCameraMod();
    public static final WaypointsMod WAYPOINTS = new WaypointsMod();
    private static final ParticlesMod PARTICLES = new ParticlesMod();
    public static final DamageIndicatorMod DAMAGE = new DamageIndicatorMod();
    public static final TntCountdownMod TNT = new TntCountdownMod(false);
    private static final ChatToolsMod CHAT = new ChatToolsMod();
    private static final AutoTextMod AUTO_TEXT = new AutoTextMod();
    private static final ScreenshotToolsMod SCREENSHOTS = new ScreenshotToolsMod(true);
    private static final NickHiderMod NICK_HIDER = new NickHiderMod();
    private static final PerspectiveMod PERSPECTIVE = new PerspectiveMod();
    private static final SnapLookMod SNAPLOOK = new SnapLookMod();
    private static final BiggerItemsMod BIGGER_ITEMS = new BiggerItemsMod();
    private static final BackgroundFpsMod BACKGROUND_FPS = new BackgroundFpsMod();
    private static final ViewBobbingMod CALM_VIEW = new ViewBobbingMod();
    private static final LessClutterMod CLUTTER = new LessClutterMod();
    private static final BorderlessMod BORDERLESS = new BorderlessMod();
    private static final SteadyInventoryMod STEADY_INVENTORY = new SteadyInventoryMod();
    private static final ServerSwitcherMod SWITCHER = new ServerSwitcherMod();
    public static final LeaveGuardMod LEAVE = new LeaveGuardMod();
    private static final HeldKeysMod HELD_KEYS = new HeldKeysMod();
    public static final PackOrganizerMod PACKS = new PackOrganizerMod(true);
    private static final SoundsMod SOUNDS = new SoundsMod(true);
    private static final FlatItemsMod FLAT_ITEMS = new FlatItemsMod();
    private static final ShinyPotionsMod SHINY_POTIONS = new ShinyPotionsMod();
    private static final TimeWeatherMod TIME_WEATHER = new TimeWeatherMod();
    private static final NametagMod NAMETAG = new NametagMod();
    private static final RawInputMod RAW_INPUT = new RawInputMod();
    private static final KeyLatch SPRINT = new KeyLatch(), SNEAK = new KeyLatch();
    private static final Anim.Clock CLOCK = new Anim.Clock();

    private LegacyMods() { }

    public static void register() {
        for (MapleMod mod : new MapleMod[] {ZOOM, TOGGLE, CROSSHAIR, LOW_FIRE, HIT_COLOR, HITBOXES, FULLBRIGHT, TIME_WEATHER, BLOCK_OUTLINE, FIELD_OF_VIEW, FOG, HURT_CAMERA, TITLES, TAB_LIST, GLINT, SATURATION, MOTION_BLUR, ITEM_PHYSICS, FLAT_ITEMS, BIGGER_ITEMS, SHINY_POTIONS, SKIN_LAYERS, CLASSIC, MENU_BLUR, TOOLTIPS, CHUNK_BORDERS, PERSPECTIVE, SNAPLOOK, CHAT, AUTO_TEXT, SCREENSHOTS, NICK_HIDER, WAYPOINTS, TNT, DAMAGE, PARTICLES, SOUNDS, CLUTTER, CALM_VIEW, BACKGROUND_FPS, BORDERLESS, PACKS, SWITCHER, LEAVE, HELD_KEYS, STEADY_INVENTORY, NAMETAG}) if (mod != BORDERLESS || BorderlessMod.supported()) ModRegistry.register(mod);
        // Where the mouse can't be read directly the option would do nothing, so it is not listed.
        if (LegacyRawMouse.supported()) ModRegistry.register(RAW_INPUT);
    }

    private static MapleConfig config() { return LegacyModContext.INSTANCE.config(); }
    private static boolean on(MapleMod mod) { return mod.enabled(config()); }

    // ---- classic pvp -----------------------------------------------------------------------------------------------------------

    public static boolean steadyItem() { return CLASSIC.steady(config()); }
    public static boolean swingsWhileUsing() { return CLASSIC.swings(config()); }

    // ---- player skins ----------------------------------------------------------------------------------------------------------

    public static boolean raisesSkin(double distanceSquared) { return SKIN_LAYERS.near(config(), distanceSquared); }
    public static boolean raisesOwnSleeve() { return SKIN_LAYERS.hand(config()); }
    public static float skinDepth() { return SKIN_LAYERS.depth(config()); }

    // ---- dropped items ---------------------------------------------------------------------------------------------------------

    /** The game places the blocks of every drawn stack by the same numbers. */
    private static final long HEAP_SEED = 187;

    public static boolean itemsLie() { return on(ITEM_PHYSICS); }

    /** Places a dropped item on the ground. The game draws it in half its size, around this point. */
    public static void layItem(ItemEntity item, double x, double y, double z, BakedModel model, int count) {
        boolean flat = !model.hasDepth();
        float scale = model.getTransformation().getTransformation(ModelTransformation.Mode.GROUND).scale.y;
        float layers = 0.046875f * (count - 1), halfHeight = (flat ? 0.25f : 0.125f) * scale, halfDepth = flat ? (0.03125f * scale + layers) / 2 : halfHeight;
        float angle = ITEM_PHYSICS.angle(config(), item.getEntityId(), item.onGround || item.isTouchingWater(), flat, System.nanoTime());
        float heap = flat || count == 1 ? 0 : ItemPhysicsMod.lowest(new Random(HEAP_SEED)::nextFloat, count);
        GlStateManager.translate((float) x, (float) y + ItemPhysicsMod.lift(angle, halfHeight, halfDepth) + heap + ItemPhysicsMod.layer(item.getEntityId()), (float) z);
        GlStateManager.rotate((float) Math.toDegrees(item.hoverHeight), 0, 1, 0);
        GlStateManager.rotate(angle, 1, 0, 0);
        if (flat) GlStateManager.translate(0, 0, -layers / 2);
        GlStateManager.color(1, 1, 1, 1);
    }

    /** Whether this item is a flat picture that turns to the player; that goes before Item Physics. */
    public static boolean facesPlayer(BakedModel model) { return !model.hasDepth() && on(FLAT_ITEMS); }

    // ---- potions ---------------------------------------------------------------------------------------------------------------

    private static boolean hasEffect(ItemStack stack) {
        if (stack == null || !(stack.getItem() instanceof PotionItem)) return false;
        List<StatusEffectInstance> effects = ((PotionItem) stack.getItem()).getCustomPotionEffects(stack);
        return effects != null && !effects.isEmpty();
    }

    /** This version's potions shine by themselves, so the option can only take it away. */
    public static boolean dullPotion(ItemStack stack) { return on(SHINY_POTIONS) && !SHINY_POTIONS.shines(config()) && hasEffect(stack); }

    /** Fills the place of a potion in a menu or the hotbar before the potion is drawn. */
    public static void behindItem(ItemStack stack, int x, int y) {
        if (!on(SHINY_POTIONS) || !hasEffect(stack)) return;
        int argb = SHINY_POTIONS.behind(config(), ((PotionItem) stack.getItem()).getDisplayColor(stack, 0));
        if (argb == 0) return;
        boolean lit = GL11.glIsEnabled(GL11.GL_LIGHTING), deep = GL11.glIsEnabled(GL11.GL_DEPTH_TEST), blended = GL11.glIsEnabled(GL11.GL_BLEND);
        GlStateManager.disableLighting();
        GlStateManager.disableDepthTest();
        ShinyPotionsMod.fill(DrawableHelper::fill, x, y, argb);
        if (lit) GlStateManager.enableLighting();
        if (deep) GlStateManager.enableDepthTest();
        if (blended) GlStateManager.enableBlend();
        GlStateManager.color(1, 1, 1, 1);
    }

    public static int frameLimit(boolean windowActive, int limit) { return BACKGROUND_FPS.limit(config(), windowActive, limit); }
    public static boolean worldSways() { return CALM_VIEW.worldSways(config()); }
    public static boolean handSways() { return CALM_VIEW.handSways(config()); }

    /** How many times its usual size this dropped item is drawn. */
    public static float itemScale(ItemStack stack) {
        if (stack.getItem() == null || !on(BIGGER_ITEMS)) return 1;
        Identifier name = Item.REGISTRY.getIdentifier(stack.getItem());
        return name == null ? 1 : BIGGER_ITEMS.scale(config(), name.getPath());
    }

    public static boolean hidesStuckArrows() { return CLUTTER.hidesStuckArrows(config()); }
    public static boolean hidesLandedArrows() { return CLUTTER.hidesLandedArrows(config()); }
    public static boolean hidesHeads() { return CLUTTER.hidesHeads(config()); }
    public static void chatArrived(int lines) { if (on(CHAT)) CHAT.arrived(lines, System.nanoTime()); }
    public static float chatSlide() { return CHAT.slide(config(), System.nanoTime()); }
    public static boolean switchesServers() { return on(SWITCHER); }
    public static boolean chatStaysOpen() { return CHAT.staysOpen(config()); }
    public static int inventoryLeft(int screen, int inventory, int game) { return STEADY_INVENTORY.left(config(), screen, inventory, game); }

    /** Whether fullscreen is a window without a border. */
    public static boolean borderless() { return BorderlessMod.supported() && on(BORDERLESS); }

    /** The mouse belongs to the world again after a menu. The game let go of all keys when the menu opened. */
    public static void menuClosed(MinecraftClient game) {
        if (!on(HELD_KEYS)) return;
        // Mouse buttons have numbers below 0. They stay out, as in newer versions: the click that closed the menu must not hit anything.
        for (KeyBinding key : game.options.allKeys) if (key.getCode() > 0 && Keyboard.isKeyDown(key.getCode())) KeyBinding.setKeyPressed(key.getCode(), true);
    }

    /** The rows of the game's resource pack screen. */
    public static final PackOrganizerMod.Packs<ResourcePackWidget> PACK_FILES = new PackOrganizerMod.Packs<ResourcePackWidget>() {
        @Override public String name(ResourcePackWidget pack) { return pack instanceof ResourcePackEntryWidget ? ((ResourcePackEntryWidget) pack).getEntry().getName() : ""; }
        @Override public long time(ResourcePackWidget pack) {
            return pack instanceof ResourcePackEntryWidget ? ((ResourcePackEntryAccessor) ((ResourcePackEntryWidget) pack).getEntry()).maple$file().lastModified() : 0;
        }
    };

    /** How loud to play a sound the game wants to play this loud. The sound library of this version knows nothing above 1. */
    public static float soundVolume(SoundInstance sound, float volume) {
        return Math.min(1, SOUNDS.volume(config(), sound.getIdentifier().getPath(), volume));
    }

    // ---- particles -------------------------------------------------------------------------------------------------------------

    private static boolean addingHitParticles;

    /** Whether the hit particles the game asked for are taken care of, and it must not add its own. */
    public static boolean replaceHitParticles(ParticleManager particles, Entity entity, ParticleType kind) {
        if (addingHitParticles || kind != ParticleType.CRIT && kind != ParticleType.CRIT_MAGIC) return false;
        int times = PARTICLES.onGameHit(config(), entity.getEntityId(), kind == ParticleType.CRIT ? ParticlesMod.Hit.CRITICAL : ParticlesMod.Hit.ENCHANTED, System.currentTimeMillis());
        if (times == 1) return false;
        addHitParticles(particles, entity, kind, times);
        return true;
    }

    /** The local player is attacking {@code target}. */
    public static void attacked(Entity target) {
        if (!(target instanceof LivingEntity)) return;
        DAMAGE.attacked(LegacyModContext.INSTANCE, target.getEntityId(), System.currentTimeMillis());
        ParticlesMod.Hit kind = PARTICLES.onAttack(config(), target.getEntityId(), System.currentTimeMillis());
        if (kind != null) addHitParticles(MinecraftClient.getInstance().particleManager, target, kind == ParticlesMod.Hit.CRITICAL ? ParticleType.CRIT : ParticleType.CRIT_MAGIC, PARTICLES.times(config()));
    }

    private static void addHitParticles(ParticleManager particles, Entity entity, ParticleType kind, int times) {
        addingHitParticles = true;
        try { for (int i = 0; i < times; i++) particles.addEmitter(entity, kind); } finally { addingHitParticles = false; }
    }

    public static boolean hidesBlockPieces() { return PARTICLES.hidesBlocks(config()); }
    public static boolean hidesExplosions() { return PARTICLES.hidesExplosions(config()); }

    public static boolean hidesParticle(int kind, double x, double y, double z) {
        if (kind == ParticleType.LARGE_EXPLOSION.getId() || kind == ParticleType.HUGE_EXPLOSION.getId()) return hidesExplosions();
        if (kind != ParticleType.MOB_SPELL.getId() && kind != ParticleType.AMBIENT_MOB_SPELL.getId() || !PARTICLES.hidesMyBubbles(config())) return false;
        Entity player = MinecraftClient.getInstance().player;
        return player != null && player.getBoundingBox().expand(0.3, 0.3, 0.3).contains(new Vec3d(x, y, z));
    }

    // ---- perspective -----------------------------------------------------------------------------------------------------------

    private static int perspectiveBefore;
    private static Entity turned;
    private static float yaw, prevYaw, pitch, prevPitch;

    /** Mouse movement in the units of the game's own turning. Returns true when it moved the camera and must not turn the player. */
    public static boolean turnCamera(float yawBy, float pitchBy) {
        if (!PERSPECTIVE.look.active()) return false;
        PERSPECTIVE.look.turn(yawBy * 0.15f, -pitchBy * 0.15f);
        return true;
    }

    /**
     * This version has no camera of its own: it reads the player's angles wherever it needs the view. So the player faces the camera's
     * way for just those calls, between this and {@link #endCamera}, and everything else, aiming included, sees the real angles.
     */
    public static void beginCamera() {
        Entity player = MinecraftClient.getInstance().player;
        if (!PERSPECTIVE.look.active() || turned != null || player == null) return;
        turned = player;
        yaw = player.yaw;
        prevYaw = player.prevYaw;
        pitch = player.pitch;
        prevPitch = player.prevPitch;
        player.yaw = player.prevYaw = PERSPECTIVE.look.yaw();
        player.pitch = player.prevPitch = PERSPECTIVE.look.pitch();
    }

    public static void endCamera() {
        if (turned == null) return;
        turned.yaw = yaw;
        turned.prevYaw = prevYaw;
        turned.pitch = pitch;
        turned.prevPitch = prevPitch;
        turned = null;
    }

    // ---- mouse -----------------------------------------------------------------------------------------------------------------

    public static boolean rawMouse() { return LegacyRawMouse.supported() && on(RAW_INPUT); }

    // ---- nametag ---------------------------------------------------------------------------------------------------------------

    /** Whether other Maple players may see that you are using Maple. */
    public static boolean recognizable() { return NAMETAG.recognizable(config()); }

    /** Your own name over your head in third person. Menus that draw the player turn entity shadows off first and stay without a name. */
    public static boolean showsOwnName(LivingEntity entity) {
        MinecraftClient game = MinecraftClient.getInstance();
        return entity == game.player && game.options.perspective != 0 && MinecraftClient.isHudEnabled()
            && game.getEntityRenderManager().shouldRenderShadows() && LegacyNametags.showsOwn(entity, NAMETAG);
    }

    static boolean marksServerNames() { return NAMETAG.marksServerNames(config()); }

    // ---- toggle sprint and sneak ---------------------------------------------------------------------------------------------

    /** Once per tick in a world. The game itself never asks how often these two keys were pressed, so the count is ours to use. */
    public static void tick(MinecraftClient game) {
        MapleConfig config = config();
        refreshChatNames(game);
        LegacyNametags.tick(game, NAMETAG);
        boolean enabled = on(TOGGLE);
        SPRINT.update(enabled && TOGGLE.sprint(config), presses(game.options.sprintKey));
        SNEAK.update(enabled && TOGGLE.sneak(config), presses(game.options.sneakKey));
        boolean inGame = game.currentScreen == null && game.getCameraEntity() == game.player, allowed = on(PERSPECTIVE) && inGame;
        // Perspective goes first: Snaplook lets go of the view before the other one takes it.
        if (SNAPLOOK.update(on(SNAPLOOK) && inGame && !PERSPECTIVE.look.active() && !(allowed && PERSPECTIVE_KEY.isPressed()), SNAPLOOK_KEY.isPressed())) {
            if (SNAPLOOK.active()) {
                perspectiveBefore = game.options.perspective;
                game.options.perspective = SNAPLOOK.front(config) ? 2 : 1;
            } else {
                game.options.perspective = perspectiveBefore;
            }
        }
        if (PERSPECTIVE.look.update(allowed, PERSPECTIVE_KEY.isPressed(), PERSPECTIVE.tap(config), game.player.yaw, game.player.pitch)) {
            if (PERSPECTIVE.look.active()) {
                perspectiveBefore = game.options.perspective;
                game.options.perspective = 1;
            } else {
                game.options.perspective = perspectiveBefore;
            }
        }
    }

    private static int presses(KeyBinding key) {
        int count = 0;
        while (key.wasPressed()) count++;
        return count;
    }

    /** A new world starts with nothing held. */
    public static void worldChanged() {
        SPRINT.release();
        SNEAK.release();
    }

    /** Whether a toggled key counts as held. Not while a screen is open: the game lets go of every key there too. */
    public static boolean holds(KeyBinding key) {
        if (!SPRINT.held() && !SNEAK.held()) return false;
        MinecraftClient game = MinecraftClient.getInstance();
        if (game.options == null || game.currentScreen != null) return false;
        return key == game.options.sprintKey ? SPRINT.held() : key == game.options.sneakKey && SNEAK.held();
    }

    // ---- zoom ------------------------------------------------------------------------------------------------------------------

    public static float zoom(float fov) {
        if (!on(ZOOM)) {
            if (ZOOM.state.active()) ZOOM.state.reset();
            return fov;
        }
        MapleConfig config = config();
        boolean held = ZOOM_KEY.isPressed() && MinecraftClient.getInstance().currentScreen == null;
        return fov * ZOOM.state.update(held, ZOOM.target(config), ZOOM.smooth(config), CLOCK.tick());
    }

    // ---- crosshair -------------------------------------------------------------------------------------------------------------

    /** Draws the player's crosshair in place of the game's, which has decided to show one, or leaves it out in third person. Returns false when the module is off. */
    public static boolean drawCrosshair(DrawableHelper hud) {
        if (!on(CROSSHAIR)) return false;
        MinecraftClient game = MinecraftClient.getInstance();
        MapleConfig config = config();
        if (game.options.perspective != 0 && !CrosshairMod.inThirdPerson(config, true)) return true;
        Window window = new Window(game);
        if (CrosshairMod.isNative(config)) {
            int argb = CrosshairMod.argb(config);
            float alpha = Colors.alpha(argb) / 255f, shade = 1f;
            if (CrosshairMod.nativeBlend(config)) {
                GlStateManager.blendFuncSeparate(GL11.GL_ONE_MINUS_DST_COLOR, GL11.GL_ONE_MINUS_SRC_COLOR, 1, 0);
                shade = alpha; // This blend ignores alpha; a darker source inverts less.
            }
            GlStateManager.enableAlphaTest();
            GlStateManager.color((argb >> 16 & 255) / 255f * shade, (argb >> 8 & 255) / 255f * shade, (argb & 255) / 255f * shade, alpha);
            float scale = CrosshairMod.nativeScale(config);
            GlStateManager.pushMatrix();
            // The arms cross in the middle of pixel 7 of the 16-pixel sprite, which the game puts at the middle of the screen.
            GlStateManager.translate(window.getWidth() / 2 + 0.5f, window.getHeight() / 2 + 0.5f, 0f);
            GlStateManager.scale(scale, scale, 1f);
            GlStateManager.translate(-0.5f, -0.5f, 0f);
            hud.drawTexture(-7, -7, 0, 0, 16, 16);
            GlStateManager.popMatrix();
        } else {
            LegacyCanvas canvas = LegacyCanvas.shared();
            canvas.begin(0, 0, null);
            CrosshairMod.draw(canvas, window.getWidth() / 2, window.getHeight() / 2, config);
            canvas.end();
            // The game's HUD goes on with its icon sheet and blending.
            game.getTextureManager().bindTexture(DrawableHelper.GUI_ICONS_TEXTURE);
            GlStateManager.enableBlend();
        }
        GlStateManager.color(1f, 1f, 1f, 1f);
        return true;
    }

    // ---- low fire --------------------------------------------------------------------------------------------------------------

    /** How far down the fire overlay goes, or 0 when the module is off. */
    public static float fireOffset() { return on(LOW_FIRE) ? LOW_FIRE.offset(config()) : 0f; }

    // ---- light, time and weather -----------------------------------------------------------------------------------------------

    public static float brightness(float vanilla) { return on(FULLBRIGHT) ? FULLBRIGHT.brightness(config()) : vanilla; }

    /** Whether this world's sky follows the module: only the client's copy, and only where there is a sky. */
    private static boolean changesSky(World world) { return world instanceof ClientWorld && on(TIME_WEATHER) && !world.dimension.hasNoSkylight(); }

    public static float skyAngle(World world, float real, float tickDelta) {
        if (!changesSky(world)) return real;
        long time = world.getTimeOfDay(), shown = TIME_WEATHER.time(config(), time);
        return shown == time ? real : world.dimension.getSkyAngle(shown, tickDelta);
    }

    public static float rain(World world, float real) { return changesSky(world) ? TIME_WEATHER.rain(config(), real) : real; }
    public static float thunder(World world, float real) { return changesSky(world) ? TIME_WEATHER.thunder(config(), real) : real; }

    // ---- chat ------------------------------------------------------------------------------------------------------------------

    /** This version cannot copy on a click. As its own class it can't be confused with an event sent by a server. */
    private static final class CopyEvent extends ClickEvent {
        CopyEvent(String text) { super(Action.SUGGEST_COMMAND, text); }
    }

    /** A chat message as it is shown: with its time in front, which copies the message when it is clicked. */
    public static boolean chatHides(Text message) { return on(CHAT) && CHAT.hides(config(), plain(message)); }

    /** How many times in a row this message has come; the previous one then makes room for it. */
    public static int chatTimes(Text message, boolean lastIsNewest) { return on(CHAT) ? CHAT.times(config(), plain(message), lastIsNewest) : 1; }

    private static String plain(Text message) { return Formatting.strip(message.asUnformattedString()); }

    public static Text chatMessage(Text message, int times) {
        if (!on(CHAT)) return message;
        String count = ChatToolsMod.count(times);
        Text line = stamped(message);
        if (count.isEmpty()) return line;
        Text gray = new LiteralText(count);
        gray.getStyle().setFormatting(Formatting.GRAY);
        return new LiteralText("").append(line).append(gray);
    }

    private static Text stamped(Text message) {
        String stamp = CHAT.stamp(config(), LocalTime.now());
        if (stamp.isEmpty()) return message;
        Text time = new LiteralText(stamp);
        time.getStyle().setFormatting(Formatting.GRAY);
        if (CHAT.copies(config())) time.getStyle()
            .setClickEvent(new CopyEvent(plain(message)))
            .setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new LiteralText("Click to copy")));
        return new LiteralText("").append(time).append(" ").append(message);
    }

    /** The text to copy when this part of the chat is clicked, or null when it is not one of our times. */
    public static String copied(Text clicked) {
        ClickEvent event = clicked == null ? null : clicked.getStyle().getClickEvent();
        return event instanceof CopyEvent ? event.getValue() : null;
    }

    public static Text screenshotSaved(Text message) { return on(SCREENSHOTS) ? LegacyScreenshots.saved(SCREENSHOTS, config(), message) : message; }

    /** Whether the clicked part of the chat was a button behind a screenshot's message. */
    public static boolean screenshotButton(Text clicked) { return LegacyScreenshots.clicked(clicked); }

    public static int chatHistory(int vanilla) { return on(CHAT) ? CHAT.history(config()) : vanilla; }

    // ---- auto text and nick hider ---------------------------------------------------------------------------------------------

    /** The key of a saved message was pressed. A command starts with a slash, as in the chat. */
    public static void sendText(int index) {
        String text = AUTO_TEXT.pressed(config(), index, System.nanoTime());
        if (text != null) MinecraftClient.getInstance().player.sendChatMessage(text);
    }

    private static String chatName;

    private static String realName() { return MinecraftClient.getInstance().getSession().getUsername(); }

    /** A name or a line with the player's own name in it, as this screen shows it. */
    public static String hideName(String text) { return NickHiderMod.replace(text, realName(), NICK_HIDER.shown(config(), realName())); }

    /** A chat message with the player's name replaced; every piece keeps its style. The chat keeps the real one. */
    public static Text hideNameInChat(Text message) {
        String own = realName(), shown = NICK_HIDER.shownInChat(config(), own);
        if (own.equals(shown)) return message;
        String plain = message.asUnformattedString();
        if (NickHiderMod.replace(plain, own, shown) == plain) return message;
        Text out = new LiteralText("");
        for (Text part : message) {
            Text piece = new LiteralText(NickHiderMod.replace(part.computeValue(), own, shown));
            piece.setStyle(part.getStyle().deepCopy());
            out.append(piece);
        }
        return out;
    }

    /** Lays the chat out again when the name shown in it has changed. */
    private static void refreshChatNames(MinecraftClient game) {
        String name = NICK_HIDER.shownInChat(config(), realName());
        if (chatName != null && !chatName.equals(name)) game.inGameHud.getChatHud().reset();
        chatName = name;
    }

    // ---- titles, tab list, glint ----------------------------------------------------------------------------------------------

    public static boolean titlesHidden() { return on(TITLES) && !TITLES.shows(config()); }

    /** The size of both title lines as a part of the game's own. */
    public static float titleScale(String title, String subtitle) {
        if (!on(TITLES)) return 1;
        net.minecraft.client.font.TextRenderer font = MinecraftClient.getInstance().textRenderer;
        return TITLES.scale(config(), Math.max(font.getStringWidth(title) * 4, font.getStringWidth(subtitle) * 2), LegacyModContext.INSTANCE.screenWidth());
    }

    public static int tabPingRoom(int vanilla) { return on(TAB_LIST) ? TAB_LIST.room(config(), vanilla) : vanilla; }
    public static boolean tabHeaderHidden() { return on(TAB_LIST) && !TAB_LIST.header(config()); }
    public static boolean tabFooterHidden() { return on(TAB_LIST) && !TAB_LIST.footer(config()); }

    /** Draws a player's ping in the tab list; false leaves it to the game. */
    public static boolean drawTabPing(int right, int y, int ms) {
        if (!on(TAB_LIST) || TAB_LIST.bars(config())) return false;
        String text = TAB_LIST.text(config(), ms);
        net.minecraft.client.font.TextRenderer font = MinecraftClient.getInstance().textRenderer;
        if (!text.isEmpty()) font.drawWithShadow(text, right - 1 - font.getStringWidth(text), y, TAB_LIST.color(config(), ms));
        return true;
    }

    public static boolean glintHidden() { return on(GLINT) && !GLINT.shows(config()); }
    public static int glintColor(int vanilla) { return on(GLINT) ? GLINT.argb(config()) : vanilla; }

    // ---- colour saturation, menu blur, tooltips, chunk borders ----------------------------------------------------------------

    private static final LegacyScreenEffect SATURATE = new LegacyScreenEffect("Colour Saturation", "desaturate", "Saturation");
    private static final LegacyScreenEffect BLUR = new LegacyScreenEffect("Menu Blur", "blur", "Radius");

    private static final LegacyMotionBlur MOTION = new LegacyMotionBlur();

    /** Mixes the last world picture into the finished one, before the HUD is drawn on it. */
    public static void blurMotion() {
        if (on(MOTION_BLUR)) MOTION.apply(MOTION_BLUR.keep(config(), System.nanoTime()));
        else MOTION.close();
    }

    /** Recolours the finished world picture, before the HUD is drawn on it. */
    public static void saturate(float tickDelta) {
        int percent = on(SATURATION) ? SATURATION.percent(config()) : 100;
        if (percent != 100) SATURATE.render(percent / 100f, tickDelta);
    }

    /** Blurs the world and the HUD before a menu is drawn over them. */
    public static void blurBehindMenu() {
        MinecraftClient game = MinecraftClient.getInstance();
        if (game.world == null || !on(MENU_BLUR)) return;
        int radius = MENU_BLUR.radius(config(), game.height, System.nanoTime());
        if (radius == 0) return;
        // The game's effect weighs every pixel in reach the same, which leaves double edges. Twice looks smooth.
        BLUR.render(radius, 0);
        BLUR.render(radius, 0);
        // The effect switches off what menus rely on.
        GlStateManager.enableDepthTest();
        GlStateManager.enableAlphaTest();
    }

    public static int menuShade(int argb) { return on(MENU_BLUR) ? MENU_BLUR.shade(config(), argb) : argb; }

    public static void scrollTooltip(int wheel) { if (wheel != 0 && on(TOOLTIPS)) TOOLTIPS.scrolled(wheel / 120.0, System.currentTimeMillis()); }

    public static int tooltipTop(int placed, java.util.List<String> lines, int screenHeight) {
        if (!on(TOOLTIPS)) return placed;
        int height = lines.size() == 1 ? 8 : 10 * lines.size(); // as the game counts it: two more units under the first line
        return TOOLTIPS.top(config(), placed, height, screenHeight, lines.hashCode(), System.currentTimeMillis());
    }

    /** Everything in the world is drawn; the hand and the HUD come next. */
    public static void worldDrawn(float tickDelta) {
        if (on(WAYPOINTS) || on(TNT) || on(DAMAGE)) LegacyWorldView.drawn(tickDelta);
        drawChunkBorders(tickDelta);
    }

    private static void drawChunkBorders(float tickDelta) {
        Entity camera = MinecraftClient.getInstance().getCameraEntity();
        if (!on(CHUNK_BORDERS) || camera == null) return;
        int argb = CHUNK_BORDERS.argb(config());
        final double x = (camera.chunkX << 4) - camera.prevTickX - (camera.x - camera.prevTickX) * tickDelta, y = -camera.prevTickY - (camera.y - camera.prevTickY) * tickDelta,
            z = (camera.chunkZ << 4) - camera.prevTickZ - (camera.z - camera.prevTickZ) * tickDelta;
        GlStateManager.disableTexture();
        GlStateManager.disableLighting();
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GlStateManager.color((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, Colors.alpha(argb) / 255f);
        GL11.glLineWidth(1f);
        final BufferBuilder buffer = Tessellator.getInstance().getBuffer();
        buffer.begin(GL11.GL_LINES, VertexFormats.POSITION);
        CHUNK_BORDERS.draw(config(), 256, (x0, y0, z0, x1, y1, z1) -> {
            buffer.vertex(x + x0, y + y0, z + z0).next();
            buffer.vertex(x + x1, y + y1, z + z1).next();
        });
        Tessellator.getInstance().draw();
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.disableBlend();
        GlStateManager.enableTexture();
    }

    // ---- block outline, fog, hurt camera --------------------------------------------------------------------------------------

    /** Draws the outline and the filled sides of the block the player looks at. The game has set up colour, blending and depth. */
    public static void drawBlockOutline(Box box) {
        if (!on(BLOCK_OUTLINE) || BLOCK_OUTLINE.shows(config())) WorldRenderer.drawBox(box);
        int argb = on(BLOCK_OUTLINE) ? BLOCK_OUTLINE.fill(config()) : 0;
        if (argb == 0) return;
        GlStateManager.color((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, Colors.alpha(argb) / 255f);
        final BufferBuilder buffer = Tessellator.getInstance().getBuffer();
        buffer.begin(GL11.GL_QUADS, VertexFormats.POSITION);
        BoxSides.add(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, (x, y, z) -> buffer.vertex(x, y, z).next());
        Tessellator.getInstance().draw();
    }

    /** One part of the outline's colour: red, green, blue, then opacity. */
    public static float blockOutlineColor(int part, float vanilla) {
        return on(BLOCK_OUTLINE) ? (BLOCK_OUTLINE.argb(config()) >> (part == 3 ? 24 : 16 - 8 * part) & 255) / 255f : vanilla;
    }

    public static float blockOutlineWidth(float vanilla) { return on(BLOCK_OUTLINE) ? BLOCK_OUTLINE.width(config()) : vanilla; }

    /** What sprinting, speed and a drawn bow do to the field of view. */
    public static float fovFactor(PlayerEntity player, float vanilla) {
        if (!on(FIELD_OF_VIEW)) return vanilla;
        float bow = 1;
        if (player.isUsingItem() && player.getUsedItem().getItem() == Items.BOW) {
            float drawn = Math.min(1, player.getRemainingUseTime() / 20f); // despite its name, the ticks since the draw began
            bow = 1 - drawn * drawn * 0.15f;
        }
        return FIELD_OF_VIEW.factor(config(), vanilla, bow);
    }

    /** The game narrows the view under water to this many degrees out of 70. */
    public static float underwaterFov(float vanilla) { return on(FIELD_OF_VIEW) && !FIELD_OF_VIEW.water(config()) ? 70 : vanilla; }

    public static float hurtTilt(float vanilla) { return on(HURT_CAMERA) ? vanilla * HURT_CAMERA.strength(config()) : vanilla; }

    private static boolean thins(boolean thick) { return on(FOG) && (!thick || FOG.thick(config())); }

    /** @param part where the game begins this fog, as a part of its end */
    public static float fogStart(float vanilla, float part, boolean thick) { return thins(thick) ? FOG.start(config(), vanilla, vanilla / part) : vanilla; }
    public static float fogEnd(float vanilla, boolean thick) { return thins(thick) ? FOG.end(config(), vanilla) : vanilla; }

    // ---- hit colour ------------------------------------------------------------------------------------------------------------

    public static boolean hitColorOn() { return on(HIT_COLOR); }

    /** One part of the hurt flash: red, green, blue, then strength. {@code vanilla} is returned while the module is off. */
    public static float hitColor(int part, float vanilla) {
        if (!on(HIT_COLOR)) return vanilla;
        MapleConfig config = config();
        return part == 3 ? HIT_COLOR.strength(config) : (HIT_COLOR.color(config) >> (16 - 8 * part) & 255) / 255f;
    }

    // ---- hitboxes --------------------------------------------------------------------------------------------------------------

    public static boolean hitboxesOn() { return on(HITBOXES); }

    private static HitboxesMod.Kind kind(Entity entity) {
        return entity instanceof PlayerEntity ? HitboxesMod.Kind.PLAYER : entity instanceof Monster ? HitboxesMod.Kind.HOSTILE
            : entity instanceof MobEntity ? HitboxesMod.Kind.PASSIVE : HitboxesMod.Kind.OTHER;
    }

    /** The game's own F3+B lines with the chosen look, for an entity drawn at (x, y, z). */
    public static void drawHitbox(Entity entity, double x, double y, double z, float tickDelta) {
        MapleConfig config = config();
        if (!HITBOXES.shows(config, kind(entity))) return;
        int argb = HITBOXES.argb(config), alpha = Colors.alpha(argb);
        GlStateManager.depthMask(false);
        GlStateManager.disableTexture();
        GlStateManager.disableLighting();
        GlStateManager.disableCull();
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GL11.glLineWidth(HITBOXES.lineWidth(config));
        Box box = entity.getBoundingBox();
        double dx = x - entity.x, dy = y - entity.y, dz = z - entity.z;
        WorldRenderer.drawBox(new Box(box.minX + dx, box.minY + dy, box.minZ + dz, box.maxX + dx, box.maxY + dy, box.maxZ + dz),
            argb >> 16 & 255, argb >> 8 & 255, argb & 255, alpha);
        double eyes = y + entity.getEyeHeight(), half = entity.width / 2.0;
        if (entity instanceof LivingEntity && HITBOXES.eyeLine(config))
            WorldRenderer.drawBox(new Box(x - half, eyes - 0.01, z - half, x + half, eyes + 0.01, z + half), 255, 0, 0, alpha);
        if (HITBOXES.lookLine(config)) {
            Vec3d look = entity.getRotationVector(tickDelta);
            Tessellator tessellator = Tessellator.getInstance();
            BufferBuilder buffer = tessellator.getBuffer();
            buffer.begin(GL11.GL_LINE_STRIP, VertexFormats.POSITION_COLOR);
            buffer.vertex(x, eyes, z).color(0, 0, 255, alpha).next();
            buffer.vertex(x + look.x * 2, eyes + look.y * 2, z + look.z * 2).color(0, 0, 255, alpha).next();
            tessellator.draw();
        }
        GL11.glLineWidth(1f);
        GlStateManager.enableTexture();
        GlStateManager.enableLighting();
        GlStateManager.enableCull();
        GlStateManager.disableBlend();
        GlStateManager.depthMask(true);
    }
}
