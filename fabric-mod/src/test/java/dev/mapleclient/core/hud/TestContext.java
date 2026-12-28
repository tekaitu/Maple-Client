package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.input.GameAction;
import dev.mapleclient.core.input.InputState;
import dev.mapleclient.core.input.InputTracker;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.text.TextMetrics;
import dev.mapleclient.core.text.TextStyle;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** A scripted game for module and HUD tests: no Minecraft anywhere. */
final class TestContext implements ModContext {
    final java.nio.file.Path directory;
    final MapleConfig config;
    final InputTracker input = new InputTracker();
    int fps = 144, ping = 30, screenW = 427, screenH = 240;
    boolean inWorld = true, editing = false;
    double px, py, pz;
    float yaw;
    List<dev.mapleclient.core.module.EffectInfo> effects = new ArrayList<dev.mapleclient.core.module.EffectInfo>();
    final Set<GameAction> down = EnumSet.noneOf(GameAction.class);

    TestContext() {
        try { directory = Files.createTempDirectory("maple-test"); config = MapleConfig.get(directory); } catch (IOException e) { throw new IllegalStateException(e); }
    }

    @Override public MapleConfig config() { return config; }
    @Override public InputState input() { return input; }
    @Override public TextMetrics text() {
        return new TextMetrics() {
            @Override public int width(String text, TextStyle style) { return text.length() * 5; }
            @Override public int lineHeight(TextStyle style) { return 9; }
        };
    }
    @Override public int screenWidth() { return screenW; }
    @Override public int screenHeight() { return screenH; }
    @Override public int fps() { return fps; }
    @Override public int pingMillis() { return ping; }
    @Override public boolean editing() { return editing; }
    @Override public boolean inWorld() { return inWorld; }
    @Override public boolean isActionDown(GameAction action) { return down.contains(action); }
    @Override public double playerX() { return px; }
    @Override public double playerY() { return py; }
    @Override public double playerZ() { return pz; }
    @Override public float playerYaw() { return yaw; }
    double speed;
    final List<dev.mapleclient.core.module.ItemInfo> armor = new ArrayList<dev.mapleclient.core.module.ItemInfo>();
    @Override public List<dev.mapleclient.core.module.ItemInfo> armor() { return armor; }
    long worldTime = -1;
    String server = "";
    List<String> packs = new ArrayList<String>();
    final dev.mapleclient.core.combat.CombatTracker combat = new dev.mapleclient.core.combat.CombatTracker();
    @Override public double playerSpeed() { return speed; }
    @Override public long worldTime() { return worldTime; }
    @Override public String serverAddress() { return server; }
    @Override public List<String> resourcePacks() { return packs; }
    @Override public dev.mapleclient.core.combat.CombatTracker combat() { return combat; }
    @Override public List<dev.mapleclient.core.module.EffectInfo> effects() { return effects; }

    List<dev.mapleclient.core.module.BossBarInfo> bossBars = new ArrayList<dev.mapleclient.core.module.BossBarInfo>();
    @Override public List<dev.mapleclient.core.module.BossBarInfo> bossBars() { return bossBars; }
    List<dev.mapleclient.core.module.CooldownInfo> cooldowns = new ArrayList<dev.mapleclient.core.module.CooldownInfo>();
    @Override public List<dev.mapleclient.core.module.CooldownInfo> cooldowns() { return cooldowns; }
    int hunger = 20;
    float saturation;
    dev.mapleclient.core.module.ScoreboardInfo scoreboard;
    final java.util.Map<dev.mapleclient.core.module.ItemKind, dev.mapleclient.core.module.ItemCount> items = new java.util.HashMap<dev.mapleclient.core.module.ItemKind, dev.mapleclient.core.module.ItemCount>();
    @Override public int hunger() { return hunger; }
    @Override public float saturation() { return saturation; }
    @Override public dev.mapleclient.core.module.ScoreboardInfo scoreboard() { return scoreboard; }
    @Override public dev.mapleclient.core.module.ItemCount itemCount(dev.mapleclient.core.module.ItemKind kind) { return items.get(kind); }

    dev.mapleclient.core.module.BlockInfo block;
    @Override public dev.mapleclient.core.module.BlockInfo lookedAtBlock() { return block; }

    String worldId = "world test", dimension = "minecraft:overworld";
    @Override public String worldId() { return worldId; }
    @Override public String dimension() { return dimension; }
    /** Looks along +z from the player: one block is one unit, however far away. */
    @Override public boolean project(double x, double y, double z, float[] out) {
        out[0] = (float) (screenW / 2.0 + x - px);
        out[1] = (float) (screenH / 2.0 - y + py);
        return z > pz;
    }

    /** Lit TNT as {id, x, y, z, ticks left}. */
    final List<double[]> tnt = new ArrayList<double[]>();
    java.util.function.Predicate<double[]> hidden = at -> false;
    @Override public void litTnt(TntVisitor visitor) { for (double[] t : tnt) visitor.tnt((int) t[0], t[1], t[2], t[3], (float) t[4]); }
    final java.util.Map<Integer, double[]> living = new java.util.HashMap<Integer, double[]>();
    @Override public boolean living(int id, double[] out) {
        double[] it = living.get(id);
        if (it != null) System.arraycopy(it, 0, out, 0, 4);
        return it != null;
    }
    @Override public boolean canSee(double x, double y, double z) { return !hidden.test(new double[] {x, y, z}); }

    /** Records what a widget draws. */
    static final class Rec implements Canvas {
        final List<String> texts = new ArrayList<String>();
        /** Everything drawn as text, joined: a widget may draw one line in several coloured pieces. */
        String line() { StringBuilder b = new StringBuilder(); for (String t : texts) b.append(t); return b.toString(); }
        final List<Integer> textColors = new ArrayList<Integer>();
        final List<String> transforms = new ArrayList<String>();
        int fills, masks, depth;
        @Override public int scale() { return 2; }
        @Override public void beginPixels() { }
        @Override public void endPixels() { }
        @Override public void fill(int x0, int y0, int x1, int y1, int argb) { fills++; }
        @Override public void cornerMask(int r, int t, int qx, int qy, int x, int y, int argb) { masks++; }
        @Override public void icon(int index, int x, int y, int size, int argb) { }
        @Override public void text(String text, TextStyle style, int x, int y, int argb, boolean shadow) { texts.add(text); textColors.add(argb); }
        @Override public void pushTransform(float x, float y, float scale) { depth++; transforms.add(x + "," + y + "," + scale); }
        @Override public void popTransform() { depth--; }
        @Override public void pushClip(int x, int y, int w, int h) { }
        @Override public void popClip() { }
    }
}
