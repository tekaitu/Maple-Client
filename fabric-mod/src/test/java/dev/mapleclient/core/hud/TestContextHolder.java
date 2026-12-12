package dev.mapleclient.core.hud;

import dev.mapleclient.core.module.ModContext;

/** Lets tests in other packages get a scripted {@link ModContext}. */
public final class TestContextHolder {
    public ModContext get() { return new TestContext(); }
}
