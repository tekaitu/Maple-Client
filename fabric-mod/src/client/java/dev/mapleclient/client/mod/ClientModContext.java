package dev.mapleclient.client.mod;

import dev.mapleclient.client.render.McInput;
import dev.mapleclient.client.render.McTextMetrics;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.input.GameAction;
import dev.mapleclient.core.input.InputState;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.text.TextMetrics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;

/** The Minecraft 1.21.11 implementation of {@link ModContext}: the one place Core modules reach the running game. */
public final class ClientModContext implements ModContext {
    public static final ClientModContext INSTANCE = new ClientModContext();
    private MapleConfig config;

    private ClientModContext() { }

    /** The game directory never changes during a run, so the config handle is looked up once. */
    @Override public MapleConfig config() {
        MapleConfig c = config;
        if (c == null) config = c = MapleConfig.get(Minecraft.getInstance().gameDirectory.toPath());
        return c;
    }

    @Override public InputState input() { return McInput.INSTANCE; }

    @Override public TextMetrics text() { return McTextMetrics.INSTANCE; }

    @Override public int screenWidth() { return Minecraft.getInstance().getWindow().getGuiScaledWidth(); }

    @Override public int screenHeight() { return Minecraft.getInstance().getWindow().getGuiScaledHeight(); }

    @Override public int fps() { return Minecraft.getInstance().getFps(); }

    /** -1 when there is nothing to measure (no connection, or a local singleplayer world). */
    @Override public int pingMillis() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null || mc.hasSingleplayerServer()) return -1;
        var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? -1 : info.getLatency();
    }

    /** Only Maple's screens: behind the chat, the inventory or the death screen the HUD goes on showing the real game. */
    @Override public boolean editing() {
        var screen = Minecraft.getInstance().screen;
        return screen instanceof dev.mapleclient.client.ui.MapleScreen || screen instanceof dev.mapleclient.client.ValueEntryScreen
            || screen instanceof dev.mapleclient.client.ColorPickerScreen;
    }

    @Override public boolean inWorld() { return Minecraft.getInstance().player != null; }

    @Override public double playerX() { var p = Minecraft.getInstance().player; return p == null ? 0 : p.getX(); }
    @Override public double playerY() { var p = Minecraft.getInstance().player; return p == null ? 0 : p.getY(); }
    @Override public double playerZ() { var p = Minecraft.getInstance().player; return p == null ? 0 : p.getZ(); }
    @Override public float playerYaw() { var p = Minecraft.getInstance().player; return p == null ? 0 : p.getYRot(); }

    @Override public double playerSpeed() {
        var p = Minecraft.getInstance().player;
        return p == null ? 0 : Math.hypot(p.getX() - p.xo, p.getZ() - p.zo) * 20;
    }

    @Override public long worldTime() { var level = Minecraft.getInstance().level; return level == null ? -1 : level.getLevelData().getDayTime(); }

    private net.minecraft.world.level.block.state.BlockState lookedState;
    private net.minecraft.core.BlockPos lookedPos;
    private dev.mapleclient.core.module.BlockInfo looked, exampleBlock;

    /** Put together again only when the crosshair moves to another block or the block changes. */
    @Override public dev.mapleclient.core.module.BlockInfo lookedAtBlock() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit) || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) return null;
        var state = mc.level.getBlockState(hit.getBlockPos());
        if (state.isAir()) return null;
        if (state != lookedState || !hit.getBlockPos().equals(lookedPos)) {
            lookedState = state;
            lookedPos = hit.getBlockPos().immutable();
            var stack = state.getCloneItemStack(mc.level, lookedPos, false);
            looked = new dev.mapleclient.core.module.BlockInfo(stack.isEmpty() ? null : stack, state.getBlock().getName().getString(),
                net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(), lookedPos.getX(), lookedPos.getY(), lookedPos.getZ());
        }
        return looked;
    }

    @Override public dev.mapleclient.core.module.BlockInfo exampleBlock() {
        if (exampleBlock == null) {
            var block = net.minecraft.world.level.block.Blocks.GRASS_BLOCK;
            exampleBlock = new dev.mapleclient.core.module.BlockInfo(new net.minecraft.world.item.ItemStack(block), block.getName().getString(), "minecraft:grass_block", 0, 64, 0);
        }
        return exampleBlock;
    }

    @Override public String serverAddress() {
        Minecraft mc = Minecraft.getInstance();
        var server = mc.hasSingleplayerServer() ? null : mc.getCurrentServer();
        return server == null || server.ip == null ? "" : server.ip;
    }

    private Object idSource;
    private String worldId = "";

    /** Put together again only when the player goes to another world or server. */
    @Override public String worldId() {
        Minecraft mc = Minecraft.getInstance();
        Object source = mc.hasSingleplayerServer() ? mc.getSingleplayerServer() : mc.getCurrentServer();
        if (source != idSource) {
            idSource = source;
            worldId = source instanceof net.minecraft.server.MinecraftServer server
                ? "world " + server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize().getFileName()
                : serverAddress().isEmpty() ? "" : "server " + serverAddress().toLowerCase(java.util.Locale.ROOT);
        }
        return worldId;
    }

    private net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimensionKey;
    private String dimension = "";

    @Override public String dimension() {
        var level = Minecraft.getInstance().level;
        if (level == null) return "";
        if (level.dimension() != dimensionKey) {
            dimensionKey = level.dimension();
            dimension = dimensionKey.identifier().toString();
        }
        return dimension;
    }

    // From the world to the screen, as the last frame of the world was drawn.
    private final org.joml.Matrix4f view = new org.joml.Matrix4f();
    private final org.joml.Vector4f projected = new org.joml.Vector4f();
    private net.minecraft.world.phys.Vec3 eye;

    /** The world is about to be drawn with this projection, view bobbing included. */
    public void look(org.joml.Matrix4f projection, net.minecraft.client.Camera camera) {
        view.set(projection).rotate(camera.rotation().conjugate(new org.joml.Quaternionf()));
        eye = camera.position();
    }

    @Override public boolean project(double x, double y, double z, float[] out) {
        if (eye == null) return false;
        view.transform(projected.set((float) (x - eye.x), (float) (y - eye.y), (float) (z - eye.z), 1f));
        if (projected.w <= 0.05f) return false;
        out[0] = (projected.x / projected.w + 1) / 2 * screenWidth();
        out[1] = (1 - projected.y / projected.w) / 2 * screenHeight();
        return true;
    }

    @Override public void litTnt(TntVisitor visitor) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        for (var entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof net.minecraft.world.entity.item.PrimedTnt tnt)) continue;
            var at = tnt.getPosition(partial);
            visitor.tnt(tnt.getId(), at.x, at.y, at.z, tnt.getFuse() - partial);
        }
    }

    @Override public boolean living(int id, double[] out) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getEntity(id) instanceof net.minecraft.world.entity.LivingEntity living)) return false;
        out[0] = living.getX(); out[1] = living.getEyeY(); out[2] = living.getZ();
        out[3] = living.getHealth() + living.getAbsorptionAmount();
        return true;
    }

    @Override public boolean canSee(double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return false;
        return mc.level.clip(new net.minecraft.world.level.ClipContext(mc.player.getEyePosition(), new net.minecraft.world.phys.Vec3(x, y, z),
            net.minecraft.world.level.ClipContext.Block.VISUAL, net.minecraft.world.level.ClipContext.Fluid.NONE, mc.player)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    @Override public java.util.List<String> resourcePacks() {
        java.util.List<String> names = new java.util.ArrayList<>();
        for (var pack : Minecraft.getInstance().getResourcePackRepository().getSelectedPacks()) {
            // The built-in packs are always there; only what the player added is worth showing.
            if (!pack.isRequired() && !pack.isFixedPosition() && pack.getId().startsWith("file/")) names.add(0, pack.getTitle().getString());
        }
        return names;
    }

    private static final net.minecraft.world.entity.EquipmentSlot[] ARMOR = {net.minecraft.world.entity.EquipmentSlot.HEAD,
        net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET};

    @Override public java.util.List<dev.mapleclient.core.module.ItemInfo> armor() {
        var player = Minecraft.getInstance().player;
        java.util.List<dev.mapleclient.core.module.ItemInfo> out = new java.util.ArrayList<>(4);
        // While the HUD is arranged without armor on, examples show what the widget will look like.
        boolean example = player == null;
        if (!example && editing()) {
            example = true;
            for (var slot : ARMOR) example &= player.getItemBySlot(slot).isEmpty();
        }
        for (int i = 0; i < ARMOR.length; i++) {
            var stack = example ? sampleArmor(i) : player.getItemBySlot(ARMOR[i]);
            out.add(stack.isEmpty() ? null : new dev.mapleclient.core.module.ItemInfo(stack,
                stack.isDamageableItem() ? stack.getMaxDamage() : 0, stack.getMaxDamage() - stack.getDamageValue()));
        }
        return out;
    }

    private static net.minecraft.world.item.ItemStack sampleArmor(int slot) {
        var stack = new net.minecraft.world.item.ItemStack(switch (slot) {
            case 0 -> net.minecraft.world.item.Items.NETHERITE_HELMET;
            case 1 -> net.minecraft.world.item.Items.DIAMOND_CHESTPLATE;
            case 2 -> net.minecraft.world.item.Items.IRON_LEGGINGS;
            default -> net.minecraft.world.item.Items.GOLDEN_BOOTS;
        });
        stack.setDamageValue(new int[] {40, 120, 180, 60}[slot]);
        return stack;
    }

    @Override public int hunger() { var p = Minecraft.getInstance().player; return p == null ? 20 : p.getFoodData().getFoodLevel(); }
    @Override public float saturation() { var p = Minecraft.getInstance().player; return p == null ? 0 : p.getFoodData().getSaturationLevel(); }

    @Override public dev.mapleclient.core.module.ScoreboardInfo scoreboard() { return SidebarHook.current(); }
    @Override public java.util.List<dev.mapleclient.core.module.BossBarInfo> bossBars() { return BossBarHook.current(); }

    @Override public dev.mapleclient.core.module.ItemCount itemCount(dev.mapleclient.core.module.ItemKind kind) {
        var player = Minecraft.getInstance().player;
        var held = player == null ? net.minecraft.world.item.ItemStack.EMPTY : player.getMainHandItem();
        if (kind == dev.mapleclient.core.module.ItemKind.HELD && (held.isEmpty() || held.isDamageableItem())) return null;
        net.minecraft.world.item.ItemStack icon = null;
        int count = 0;
        if (player != null) {
            var inventory = player.getInventory();
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                var stack = inventory.getItem(i);
                if (stack.isEmpty() || !belongs(kind, stack, held)) continue;
                if (icon == null) icon = stack;
                count += stack.getCount();
            }
        }
        if (icon == null) icon = sampleItem(kind);
        return new dev.mapleclient.core.module.ItemCount(icon, player == null ? 16 : count);
    }

    /** The game tells only which part of a cooldown is left, so the time comes from comparing it with the next tick. */
    @Override public java.util.List<dev.mapleclient.core.module.CooldownInfo> cooldowns() {
        var player = Minecraft.getInstance().player;
        return player == null ? java.util.List.of() : cooldowns(player.getCooldowns(), player.getInventory());
    }

    public static java.util.List<dev.mapleclient.core.module.CooldownInfo> cooldowns(net.minecraft.world.item.ItemCooldowns all, net.minecraft.world.Container inventory) {
        java.util.List<dev.mapleclient.core.module.CooldownInfo> out = null;
        java.util.Set<net.minecraft.resources.Identifier> seen = null;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var stack = inventory.getItem(i);
            if (stack.isEmpty() || !all.isOnCooldown(stack)) continue;
            if (out == null) {
                out = new java.util.ArrayList<>();
                seen = new java.util.HashSet<>();
            }
            if (seen.add(all.getCooldownGroup(stack)))
                out.add(dev.mapleclient.core.module.CooldownInfo.fromParts(stack, all.getCooldownPercent(stack, 0), all.getCooldownPercent(stack, 1)));
        }
        return out == null ? java.util.List.of() : out;
    }

    private static boolean belongs(dev.mapleclient.core.module.ItemKind kind, net.minecraft.world.item.ItemStack stack, net.minecraft.world.item.ItemStack held) {
        return switch (kind) {
            case HELD -> net.minecraft.world.item.ItemStack.isSameItemSameComponents(stack, held);
            case ARROWS -> stack.is(net.minecraft.tags.ItemTags.ARROWS);
            case GOLDEN_APPLES -> stack.is(net.minecraft.world.item.Items.GOLDEN_APPLE) || stack.is(net.minecraft.world.item.Items.ENCHANTED_GOLDEN_APPLE);
            case ENDER_PEARLS -> stack.is(net.minecraft.world.item.Items.ENDER_PEARL);
            case HEALING_POTIONS -> {
                var potion = stack.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
                yield potion != null && !stack.is(net.minecraft.tags.ItemTags.ARROWS)
                    && (potion.is(net.minecraft.world.item.alchemy.Potions.HEALING) || potion.is(net.minecraft.world.item.alchemy.Potions.STRONG_HEALING));
            }
            case BLOCKS -> stack.getItem() instanceof net.minecraft.world.item.BlockItem;
        };
    }

    private static final java.util.Map<dev.mapleclient.core.module.ItemKind, net.minecraft.world.item.ItemStack> SAMPLES = new java.util.EnumMap<>(dev.mapleclient.core.module.ItemKind.class);
    private static net.minecraft.world.item.ItemStack sampleItem(dev.mapleclient.core.module.ItemKind kind) {
        return SAMPLES.computeIfAbsent(kind, k -> switch (k) {
            case ARROWS -> new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW);
            case GOLDEN_APPLES -> new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE);
            case ENDER_PEARLS -> new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ENDER_PEARL);
            case HEALING_POTIONS -> net.minecraft.world.item.alchemy.PotionContents.createItemStack(net.minecraft.world.item.Items.SPLASH_POTION, net.minecraft.world.item.alchemy.Potions.STRONG_HEALING);
            default -> new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE);
        });
    }

    @Override public dev.mapleclient.core.combat.CombatTracker combat() { return CombatHooks.TRACKER; }

    @Override public java.util.List<dev.mapleclient.core.module.EffectInfo> effects() {
        var p = Minecraft.getInstance().player;
        if (p == null || p.getActiveEffects().isEmpty()) return java.util.Collections.emptyList();
        java.util.List<dev.mapleclient.core.module.EffectInfo> out = new java.util.ArrayList<>();
        for (var e : p.getActiveEffects()) {
            var effect = e.getEffect().value();
            out.add(new dev.mapleclient.core.module.EffectInfo(effect.getDisplayName().getString(), e.getAmplifier(), e.isInfiniteDuration() ? -1 : e.getDuration(), effect.isBeneficial(), spriteOf(String.valueOf(net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.getKey(effect)))));
        }
        return out;
    }

    /** {@code minecraft:speed} to {@code speed}: the name of the game's own icon for the effect. */
    private static String spriteOf(String registeredName) {
        int colon = registeredName.indexOf(':');
        return colon >= 0 ? registeredName.substring(colon + 1) : registeredName;
    }

    @Override public boolean isActionDown(GameAction action) { return key(action).isDown(); }

    @Override public String actionKey(GameAction action) {
        KeyMapping key = key(action);
        if (key.isUnbound()) return "";
        var bound = com.mojang.blaze3d.platform.InputConstants.getKey(key.saveString());
        if (bound.getType() == com.mojang.blaze3d.platform.InputConstants.Type.MOUSE)
            return switch (bound.getValue()) { case 0 -> "LMB"; case 1 -> "RMB"; case 2 -> "MMB"; default -> "M" + (bound.getValue() + 1); };
        return key.getTranslatedKeyMessage().getString();
    }

    private static KeyMapping key(GameAction action) {
        var o = Minecraft.getInstance().options;
        return switch (action) {
            case FORWARD -> o.keyUp;
            case LEFT -> o.keyLeft;
            case BACK -> o.keyDown;
            case RIGHT -> o.keyRight;
            case JUMP -> o.keyJump;
            case ATTACK -> o.keyAttack;
            case USE -> o.keyUse;
        };
    }
}
