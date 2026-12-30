package dev.mapleclient.client.compat;

import net.minecraft.client.Options;

/** The three views, which the options keep as a number on this release. */
public enum CameraType {
    FIRST_PERSON, THIRD_PERSON_BACK, THIRD_PERSON_FRONT;

    private static final CameraType[] ALL = values();

    public boolean isFirstPerson() { return this == FIRST_PERSON; }

    public static CameraType of(Options options) { return ALL[Math.floorMod(options.thirdPersonView, ALL.length)]; }

    public static void set(Options options, CameraType view) { options.thirdPersonView = view.ordinal(); }
}
