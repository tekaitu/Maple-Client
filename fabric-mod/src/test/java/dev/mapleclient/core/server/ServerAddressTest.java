package dev.mapleclient.core.server;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ServerAddressTest {
    @Test void spellingsOfTheSamePlaceAreEqual() {
        ServerAddress plain = ServerAddress.parse("play.example.com");
        for (String same : new String[] {" Play.Example.COM ", "play.example.com:25565", "play.example.com."}) assertEquals(plain, ServerAddress.parse(same));
        assertNotEquals(plain, ServerAddress.parse("play.example.com:25566"));
        assertNotEquals(plain, ServerAddress.parse("eu.play.example.com"));
        assertEquals("xn--bcher-kva.example", ServerAddress.parse("Bücher.example").host);
    }

    @Test void numericAddresses() {
        assertEquals("127.0.0.1:7", ServerAddress.parse("127.0.0.1:7").toString());
        assertEquals("2001:db8::1", ServerAddress.parse("2001:db8::1").host);
        assertEquals(25570, ServerAddress.parse("[2001:db8::1]:25570").port);
        assertEquals("2001:db8::1", ServerAddress.parse("[2001:db8::1]:25570").host);
    }

    @Test void nonsenseIsNoAddress() {
        for (String bad : new String[] {null, "", "  ", ":25565", "a:b", "a:0", "a:70000", "two words", "http://example.com/", "a..b"})
            assertNull(ServerAddress.parse(bad), bad);
    }
}
