package dev.mapleclient.core.server;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/** Against a small name server that knows one SRV record. */
class GameResolverTest {
    @Test void theSrvRecordDecidesWhereAServerIs() throws Exception {
        try (DatagramSocket socket = new DatagramSocket(0, InetAddress.getLoopbackAddress())) {
            Thread server = new Thread(() -> answer(socket));
            server.setDaemon(true);
            server.start();
            GameResolver resolver = new GameResolver("dns://127.0.0.1:" + socket.getLocalPort());
            assertEquals("8.8.8.8", resolver.target("srv.example.com"));
            assertEquals("8.8.8.8", resolver.resolve(ServerAddress.parse("srv.example.com")).getHostAddress());
            assertEquals("none.example.com", resolver.target("none.example.com"));
            assertEquals("5.9.0.1", resolver.resolve(ServerAddress.parse("5.9.0.1")).getHostAddress());
        }
    }

    @Test void damagedRecordsAreIgnored() {
        assertEquals("b.example", GameResolver.target("0 5 25570 b.example.", "a.example"));
        assertEquals("a.example", GameResolver.target("0 5 25570", "a.example"));
        assertEquals("a.example", GameResolver.target("0 5 25570 .", "a.example"));
    }

    private static void answer(DatagramSocket socket) {
        try {
            while (true) {
                DatagramPacket question = new DatagramPacket(new byte[512], 512);
                socket.receive(question);
                boolean known = new String(question.getData(), 0, question.getLength(), StandardCharsets.ISO_8859_1).contains("\3srv\7example");
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                out.write(question.getData(), 0, 2);
                out.write(new byte[] {(byte) 0x81, (byte) (known ? 0x80 : 0x83), 0, 1, 0, (byte) (known ? 1 : 0), 0, 0, 0, 0});
                int end = 12;
                while (question.getData()[end] != 0) end += question.getData()[end] + 1;
                out.write(question.getData(), 12, end + 5 - 12);
                if (known) {
                    byte[] target = {1, '8', 1, '8', 1, '8', 1, '8', 0};
                    out.write(new byte[] {(byte) 0xC0, 12, 0, 33, 0, 1, 0, 0, 0, 60, 0, (byte) (6 + target.length), 0, 0, 0, 5, 0x63, (byte) 0xDE});
                    out.write(target);
                }
                socket.send(new DatagramPacket(out.toByteArray(), out.size(), question.getSocketAddress()));
            }
        } catch (Exception closed) {
            // The test is over.
        }
    }
}
