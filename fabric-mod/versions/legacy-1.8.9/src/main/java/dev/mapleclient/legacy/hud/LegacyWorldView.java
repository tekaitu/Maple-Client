package dev.mapleclient.legacy.hud;

import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.legacy.mixin.CameraMatricesAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.Window;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.TntEntity;
import net.minecraft.util.math.Vec3d;

import java.nio.FloatBuffer;
import java.util.List;

/** From the world to the screen, with the matrices the game itself reads back for its particles in every frame. */
public final class LegacyWorldView {
    private static double eyeX, eyeY, eyeZ;
    private static boolean ready;
    private static int width, height;
    private static float partial;

    private LegacyWorldView() { }

    /** The world has just been drawn. The game draws it around this point. */
    public static void drawn(float tickDelta) {
        MinecraftClient game = MinecraftClient.getInstance();
        Entity camera = game.getCameraEntity();
        ready = camera != null;
        if (!ready) return;
        partial = tickDelta;
        eyeX = camera.prevTickX + (camera.x - camera.prevTickX) * tickDelta;
        eyeY = camera.prevTickY + (camera.y - camera.prevTickY) * tickDelta;
        eyeZ = camera.prevTickZ + (camera.z - camera.prevTickZ) * tickDelta;
        Window window = new Window(game);
        width = window.getWidth();
        height = window.getHeight();
    }

    static boolean project(double x, double y, double z, float[] out) {
        if (!ready) return false;
        FloatBuffer model = CameraMatricesAccessor.maple$model(), projection = CameraMatricesAccessor.maple$projection();
        float px = (float) (x - eyeX), py = (float) (y - eyeY), pz = (float) (z - eyeZ);
        float vx = row(model, 0, px, py, pz, 1), vy = row(model, 1, px, py, pz, 1), vz = row(model, 2, px, py, pz, 1), vw = row(model, 3, px, py, pz, 1);
        float w = row(projection, 3, vx, vy, vz, vw);
        if (w <= 0.05f) return false;
        out[0] = (row(projection, 0, vx, vy, vz, vw) / w + 1) / 2 * width;
        out[1] = (1 - row(projection, 1, vx, vy, vz, vw) / w) / 2 * height;
        return true;
    }

    static void litTnt(ModContext.TntVisitor visitor) {
        MinecraftClient game = MinecraftClient.getInstance();
        if (game.world == null) return;
        List<Entity> all = game.world.loadedEntities;
        for (int i = 0; i < all.size(); i++) {
            Entity entity = all.get(i);
            if (!(entity instanceof TntEntity) || entity.removed) continue;
            // It explodes in the tick that starts at zero.
            visitor.tnt(entity.getEntityId(), entity.prevTickX + (entity.x - entity.prevTickX) * partial, entity.prevTickY + (entity.y - entity.prevTickY) * partial,
                entity.prevTickZ + (entity.z - entity.prevTickZ) * partial, ((TntEntity) entity).fuseTimer + 1 - partial);
        }
    }

    static boolean living(int id, double[] out) {
        MinecraftClient game = MinecraftClient.getInstance();
        Entity entity = game.world == null ? null : game.world.getEntityById(id);
        if (!(entity instanceof LivingEntity)) return false;
        out[0] = entity.x; out[1] = entity.y + entity.getEyeHeight(); out[2] = entity.z;
        out[3] = ((LivingEntity) entity).getHealth() + ((LivingEntity) entity).getAbsorption();
        return true;
    }

    static boolean canSee(double x, double y, double z) {
        MinecraftClient game = MinecraftClient.getInstance();
        Entity camera = game.getCameraEntity();
        if (game.world == null || camera == null) return false;
        // Grass and other blocks without a collision box do not count.
        return game.world.rayTrace(new Vec3d(eyeX, eyeY + camera.getEyeHeight(), eyeZ), new Vec3d(x, y, z), false, true, false) == null;
    }

    private static float row(FloatBuffer m, int row, float x, float y, float z, float w) {
        return m.get(row) * x + m.get(4 + row) * y + m.get(8 + row) * z + m.get(12 + row) * w;
    }
}
