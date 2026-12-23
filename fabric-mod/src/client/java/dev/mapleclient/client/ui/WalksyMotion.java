package dev.mapleclient.client.ui;

/** Adapted from WalksyLib MathUtils.approach, Copyright (c) 2026 Walksy.
 * MIT license in META-INF/licenses/WalksyLib-MIT.txt. Source 4fc94eebb191d9a233f7022276a99cab4cf2419d.
 */
public final class WalksyMotion {
    private WalksyMotion() { }

    public static float approach(float current, float target, float speed, float dt, boolean reducedMotion) {
        if (reducedMotion) return target;
        if (dt <= 0f || !Float.isFinite(dt)) return current;
        final float k = 1f - (float) Math.exp(-speed * dt);
        return current + (target - current) * k;
    }
}
