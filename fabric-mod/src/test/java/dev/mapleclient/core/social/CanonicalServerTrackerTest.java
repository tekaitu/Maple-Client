package dev.mapleclient.core.social;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CanonicalServerTrackerTest {
    @Test void preservesRecognizedNetworkAcrossProxySubNodeHops() {
        CanonicalServerTracker tracker = new CanonicalServerTracker();
        assertEquals("mc.hypixel.net:25565", tracker.resolveTransition("mc.hypixel.net:25565"));
        assertEquals("mc.hypixel.net:25565", tracker.resolveTransition("10.0.4.18:25577"));
        assertEquals("mc.hypixel.net:25565", tracker.resolveTransition("mini42a.hypixel.net"));
        assertEquals("mc.hypixel.net:25565", tracker.resolveTransition("lobby-03.internal"));
    }

    @Test void switchesWhenJoiningDifferentServerAndClearsOnDisconnect() {
        CanonicalServerTracker t2 = new CanonicalServerTracker();
        assertEquals("mc.hypixel.net", t2.resolveTransition("mc.hypixel.net"));
        assertEquals("minemen.club", t2.resolveTransition("minemen.club"));
        assertNull(t2.resolveTransition(null));
        assertNull(t2.canonicalServer());
        assertEquals("play.example.net:25566", t2.resolveTransition("play.example.net/1.2.3.4:25566"));
    }
}
