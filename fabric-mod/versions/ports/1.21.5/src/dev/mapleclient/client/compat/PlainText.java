package dev.mapleclient.client.compat;

/** A text field that can leave out the shadow of its text. A mixin adds it to the game's fields, which got a setting for it in 1.21.6. */
public interface PlainText {
    void maple$withoutShadow();

    static void set(Object field) { ((PlainText) field).maple$withoutShadow(); }
}
