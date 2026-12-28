package dev.mapleclient.legacy.hud;

import dev.mapleclient.core.combat.CombatTracker;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.input.GameAction;
import dev.mapleclient.core.input.InputState;
import dev.mapleclient.core.module.EffectInfo;
import dev.mapleclient.core.module.ItemInfo;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.runtime.RuntimeEnvironment;
import dev.mapleclient.core.text.TextMetrics;
import dev.mapleclient.legacy.ui.LegacyCanvas;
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
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/** The Minecraft 1.8.9 implementation of {@link ModContext}. */
public final class LegacyModContext implements ModContext {
    public static final LegacyModContext INSTANCE = new LegacyModContext();
    private final InputState input = new LegacyInput();
    final CombatTracker combat = new CombatTracker();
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
    @Override public boolean editing() { return game().currentScreen != null; }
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

    @Override public String serverAddress() {
        MinecraftClient game = game();
        return game.isIntegratedServerRunning() || game.getCurrentServerEntry() == null || game.getCurrentServerEntry().address == null
            ? "" : game.getCurrentServerEntry().address;
    }

    @Override public List<String> resourcePacks() {
        List<String> names = new ArrayList<String>();
        for (ResourcePackLoader.Entry pack : game().getResourcePackLoader().getSelectedResourcePacks()) names.add(0, pack.getName());
        return names;
    }

    @Override public List<ItemInfo> armor() {
        ClientPlayerEntity p = player();
        List<ItemInfo> out = new ArrayList<ItemInfo>(4);
        for (int i = 0; i < 4; i++) {
            // The game counts from the boots up.
            ItemStack stack = p == null ? sampleArmor(i) : p.inventory.armor[3 - i];
            out.add(stack == null ? null : new ItemInfo(stack, stack.isDamageable() ? stack.getMaxDamage() : 0, stack.getMaxDamage() - stack.getDamage()));
        }
        return out;
    }

    private static ItemStack sampleArmor(int slot) {
        ItemStack stack = new ItemStack(slot == 0 ? Items.DIAMOND_HELMET : slot == 1 ? Items.DIAMOND_CHESTPLATE : slot == 2 ? Items.IRON_LEGGINGS : Items.GOLDEN_BOOTS);
        stack.setDamage(new int[] {40, 120, 180, 60}[slot]);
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

    @Override public boolean isActionDown(GameAction action) {
        GameOptions o = game().options;
        KeyBinding key;
        switch (action) {
            case FORWARD: key = o.forwardKey; break;
            case LEFT: key = o.leftKey; break;
            case BACK: key = o.backKey; break;
            case RIGHT: key = o.rightKey; break;
            case JUMP: key = o.jumpKey; break;
            case ATTACK: key = o.attackKey; break;
            case USE: key = o.useKey; break;
            default: return false;
        }
        return key.isPressed();
    }
}
