package dev.mapleclient.legacy.hud;

import dev.mapleclient.core.combat.CombatTracker;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.hud.CoreWidgets;
import dev.mapleclient.core.hud.PearlTimer;
import dev.mapleclient.core.input.GameAction;
import dev.mapleclient.core.input.InputState;
import dev.mapleclient.core.module.BossBarInfo;
import dev.mapleclient.core.module.EffectInfo;
import dev.mapleclient.core.module.CooldownInfo;
import dev.mapleclient.core.module.BlockInfo;
import dev.mapleclient.core.module.ItemCount;
import dev.mapleclient.core.module.ItemInfo;
import dev.mapleclient.core.module.ItemKind;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.module.ScoreboardInfo;
import dev.mapleclient.core.runtime.RuntimeEnvironment;
import dev.mapleclient.core.text.TextMetrics;
import dev.mapleclient.legacy.ui.LegacyCanvas;
import dev.mapleclient.legacy.ui.LegacyKeyBinds;
import dev.mapleclient.legacy.ui.MapleLegacyScreen;
import net.minecraft.block.Blocks;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.resource.ResourcePackLoader;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.client.util.Window;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The Minecraft 1.8.9 implementation of {@link ModContext}. */
public final class LegacyModContext implements ModContext {
    public static final LegacyModContext INSTANCE = new LegacyModContext();
    private final InputState input = new LegacyInput();
    final CombatTracker combat = new CombatTracker();
    final PearlTimer pearls = new PearlTimer();
    private MapleConfig config;

    private LegacyModContext() { }

    private static MinecraftClient game() { return MinecraftClient.getInstance(); }
    private static ClientPlayerEntity player() { return game().player; }

    @Override public MapleConfig config() {
        if (config == null) config = MapleConfig.get(RuntimeEnvironment.gameDirectory());
        return config;
    }

    @Override public InputState input() { return input; }
    @Override public TextMetrics text() { return LegacyCanvas.shared(); }
    @Override public int screenWidth() { return new Window(game()).getWidth(); }
    @Override public int screenHeight() { return new Window(game()).getHeight(); }
    @Override public int fps() { return MinecraftClient.getCurrentFps(); }
    @Override public boolean inWorld() { return player() != null; }
    /** Only Maple's screens: behind the chat, the inventory or the death screen the HUD goes on showing the real game. */
    @Override public boolean editing() { return game().currentScreen instanceof MapleLegacyScreen; }
    @Override public CombatTracker combat() { return combat; }

    @Override public int pingMillis() {
        ClientPlayerEntity player = player();
        if (player == null || player.networkHandler == null || game().isIntegratedServerRunning()) return -1;
        PlayerListEntry entry = player.networkHandler.getPlayerListEntry(player.getUuid());
        return entry == null ? -1 : entry.getLatency();
    }

    @Override public double playerX() { return inWorld() ? player().x : 0; }
    @Override public double playerY() { return inWorld() ? player().y : 0; }
    @Override public double playerZ() { return inWorld() ? player().z : 0; }
    @Override public float playerYaw() { return inWorld() ? player().yaw : 0; }

    @Override public double playerSpeed() {
        ClientPlayerEntity p = player();
        return p == null ? 0 : Math.hypot(p.x - p.prevX, p.z - p.prevZ) * 20;
    }

    @Override public long worldTime() { return game().world == null ? -1 : game().world.getTimeOfDay(); }

    private BlockState lookedState;
    private BlockPos lookedPos;
    private BlockInfo looked, exampleBlock;

    /** Put together again only when the crosshair moves to another block or the block changes. */
    @Override public BlockInfo lookedAtBlock() {
        MinecraftClient game = game();
        BlockHitResult hit = game.result;
        if (game.world == null || hit == null || hit.type != BlockHitResult.Type.BLOCK) return null;
        BlockPos pos = hit.getBlockPos();
        BlockState state = game.world.getBlockState(pos);
        if (state.getBlock() == Blocks.AIR) return null;
        if (state != lookedState || !pos.equals(lookedPos)) {
            lookedState = state;
            lookedPos = pos;
            looked = describe(state.getBlock(), pos);
        }
        return looked;
    }

    /** The item is found the way the game does when the player picks a block. */
    private static BlockInfo describe(Block block, BlockPos pos) {
        Item item = block.getPickItem(game().world, pos);
        ItemStack stack = null;
        if (item != null) {
            Block source = item instanceof BlockItem && !block.isFlowerPot() ? Block.getBlockFromItem(item) : block;
            stack = new ItemStack(item, 1, source.getMeta(game().world, pos));
        }
        return new BlockInfo(stack, stack == null ? block.getTranslatedName() : stack.getCustomName(), String.valueOf(Block.REGISTRY.getIdentifier(block)), pos.getX(), pos.getY(), pos.getZ());
    }

    @Override public BlockInfo exampleBlock() {
        if (exampleBlock == null) exampleBlock = new BlockInfo(new ItemStack(Blocks.GRASS), Blocks.GRASS.getTranslatedName(), "minecraft:grass", 0, 64, 0);
        return exampleBlock;
    }

    @Override public String serverAddress() {
        MinecraftClient game = game();
        return game.isIntegratedServerRunning() || game.getCurrentServerEntry() == null || game.getCurrentServerEntry().address == null
            ? "" : game.getCurrentServerEntry().address;
    }

    private Object idSource;
    private String worldId = "";

    /** Put together again only when the player goes to another world or server. */
    @Override public String worldId() {
        MinecraftClient game = game();
        Object source = game.isIntegratedServerRunning() ? game.getServer() : game.getCurrentServerEntry();
        if (source != idSource) {
            idSource = source;
            worldId = game.isIntegratedServerRunning() ? "world " + game.getServer().getLevelName()
                : serverAddress().isEmpty() ? "" : "server " + serverAddress().toLowerCase(Locale.ROOT);
        }
        return worldId;
    }

    /** Named as in later versions, which have the same three. */
    @Override public String dimension() {
        if (game().world == null) return "";
        int id = game().world.dimension.getType();
        return id == 0 ? "minecraft:overworld" : id == -1 ? "minecraft:the_nether" : id == 1 ? "minecraft:the_end" : "dimension:" + id;
    }

    @Override public boolean project(double x, double y, double z, float[] out) { return LegacyWorldView.project(x, y, z, out); }
    @Override public void litTnt(TntVisitor visitor) { LegacyWorldView.litTnt(visitor); }
    @Override public boolean living(int id, double[] out) { return LegacyWorldView.living(id, out); }
    @Override public boolean canSee(double x, double y, double z) { return LegacyWorldView.canSee(x, y, z); }

    @Override public List<String> resourcePacks() {
        List<String> names = new ArrayList<String>();
        for (ResourcePackLoader.Entry pack : game().getResourcePackLoader().getSelectedResourcePacks()) names.add(0, pack.getName());
        return names;
    }

    @Override public List<ItemInfo> armor() {
        ClientPlayerEntity p = player();
        List<ItemInfo> out = new ArrayList<ItemInfo>(4);
        // While the HUD is arranged without armor on, examples show what the widget will look like.
        boolean example = p == null;
        if (!example && editing()) {
            example = true;
            for (ItemStack worn : p.inventory.armor) example &= worn == null;
        }
        for (int i = 0; i < 4; i++) {
            // The game counts from the boots up.
            ItemStack stack = example ? sampleArmor(i) : p.inventory.armor[3 - i];
            out.add(stack == null ? null : new ItemInfo(stack, stack.isDamageable() ? stack.getMaxDamage() : 0, stack.getMaxDamage() - stack.getDamage()));
        }
        return out;
    }

    private static ItemStack sampleArmor(int slot) {
        ItemStack stack = new ItemStack(slot == 0 ? Items.DIAMOND_HELMET : slot == 1 ? Items.DIAMOND_CHESTPLATE : slot == 2 ? Items.IRON_LEGGINGS : Items.GOLDEN_BOOTS);
        stack.setDamage(new int[] {40, 120, 180, 60}[slot]);
        return stack;
    }

    @Override public int hunger() { return inWorld() ? player().getHungerManager().getFoodLevel() : 20; }
    @Override public float saturation() { return inWorld() ? player().getHungerManager().getSaturationLevel() : 0; }
    @Override public ScoreboardInfo scoreboard() { return LegacySidebar.current(); }
    @Override public List<BossBarInfo> bossBars() { return LegacyBossBar.current(); }

    @Override public ItemCount itemCount(ItemKind kind) {
        ClientPlayerEntity p = player();
        ItemStack held = p == null ? null : p.inventory.getMainHandStack(), icon = null;
        if (kind == ItemKind.HELD && (held == null || held.isDamageable())) return null;
        int count = 0;
        if (p != null) {
            for (ItemStack stack : p.inventory.main) {
                if (stack == null || !belongs(kind, stack, held)) continue;
                if (icon == null) icon = stack;
                count += stack.count;
            }
        }
        return new ItemCount(icon == null ? sampleItem(kind) : icon, p == null ? 16 : count);
    }

    /** This version has no cooldowns; the time since the player's own throw stands in. */
    @Override public List<CooldownInfo> cooldowns() {
        int whole = CoreWidgets.cooldowns().pearlSeconds(config());
        float left = pearls.left(whole, System.nanoTime());
        return left <= 0 ? Collections.<CooldownInfo>emptyList()
            : Collections.singletonList(new CooldownInfo(sampleItem(ItemKind.ENDER_PEARLS), left, left / whole));
    }

    private static boolean belongs(ItemKind kind, ItemStack stack, ItemStack held) {
        Item item = stack.getItem();
        switch (kind) {
            case HELD: return stack.equalsIgnoreNbt(held) && ItemStack.equalsIgnoreDamage(stack, held);
            case ARROWS: return item == Items.ARROW;
            case GOLDEN_APPLES: return item == Items.GOLDEN_APPLE;
            case ENDER_PEARLS: return item == Items.ENDER_PEARL;
            case HEALING_POTIONS: return item == Items.POTION && (stack.getData() & 0xF) == HEALING;
            default: return item instanceof BlockItem;
        }
    }

    /** Potions of this version keep their kind in the lowest four bits of the item's number. */
    private static final int HEALING = 5, SPLASH_HEALING_II = 16421;
    private static final Map<ItemKind, ItemStack> SAMPLES = new EnumMap<ItemKind, ItemStack>(ItemKind.class);

    private static ItemStack sampleItem(ItemKind kind) {
        ItemStack stack = SAMPLES.get(kind);
        if (stack == null) {
            stack = kind == ItemKind.ARROWS ? new ItemStack(Items.ARROW) : kind == ItemKind.GOLDEN_APPLES ? new ItemStack(Items.GOLDEN_APPLE)
                : kind == ItemKind.ENDER_PEARLS ? new ItemStack(Items.ENDER_PEARL)
                : kind == ItemKind.HEALING_POTIONS ? new ItemStack(Items.POTION, 1, SPLASH_HEALING_II) : new ItemStack(Blocks.STONE);
            SAMPLES.put(kind, stack);
        }
        return stack;
    }

    @Override public List<EffectInfo> effects() {
        ClientPlayerEntity p = player();
        Collection<StatusEffectInstance> active = p == null ? Collections.<StatusEffectInstance>emptyList() : p.getStatusEffectInstances();
        if (active.isEmpty()) return Collections.emptyList();
        List<EffectInfo> out = new ArrayList<EffectInfo>(active.size());
        for (StatusEffectInstance e : active) {
            StatusEffect kind = StatusEffect.STATUS_EFFECTS[e.getEffectId()];
            // 1.8.9 icons are cells of one sheet, so the sprite name is the cell number.
            out.add(new EffectInfo(I18n.translate(e.getTranslationKey()), e.getAmplifier(), e.isPermanent() ? -1 : e.getDuration(),
                !kind.isNegative(), kind.hasIcon() ? Integer.toString(kind.getIconLevel()) : ""));
        }
        return out;
    }

    @Override public boolean isActionDown(GameAction action) { return key(action).isPressed(); }

    @Override public String actionKey(GameAction action) {
        int code = key(action).getCode();
        // The game counts mouse buttons from -100.
        if (code < 0) return code == -100 ? "LMB" : code == -99 ? "RMB" : code == -98 ? "MMB" : "M" + (code + 101);
        return code == 0 ? "" : LegacyKeyBinds.label(code);
    }

    private static KeyBinding key(GameAction action) {
        GameOptions o = game().options;
        switch (action) {
            case FORWARD: return o.forwardKey;
            case LEFT: return o.leftKey;
            case BACK: return o.backKey;
            case RIGHT: return o.rightKey;
            case JUMP: return o.jumpKey;
            case ATTACK: return o.attackKey;
            default: return o.useKey;
        }
    }
}
