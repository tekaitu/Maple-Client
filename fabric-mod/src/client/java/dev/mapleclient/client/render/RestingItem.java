package dev.mapleclient.client.render;

/** What Item Physics needs to know about a dropped item when it is drawn. */
public interface RestingItem {
    int maple$entity();
    boolean maple$resting();
    void maple$rest(int entity, boolean resting);
}
