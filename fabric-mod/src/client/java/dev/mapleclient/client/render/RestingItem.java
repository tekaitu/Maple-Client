package dev.mapleclient.client.render;

/** What Item Physics and Bigger Items need to know about a dropped item when it is drawn. */
public interface RestingItem {
    int maple$entity();
    boolean maple$resting();
    void maple$rest(int entity, boolean resting);
    float maple$scale();
    void maple$scale(float scale);
}
