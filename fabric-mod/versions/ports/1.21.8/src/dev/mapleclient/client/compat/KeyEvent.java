package dev.mapleclient.client.compat;

/** What 1.21.9 calls a KeyEvent, so that Maple's screens are the same on releases that pass bare numbers. */
public record KeyEvent(int key, int scancode, int modifiers) { }
