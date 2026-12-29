package dev.mapleclient.core.ui;

import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.render.ModIcons;
import dev.mapleclient.core.text.TextStyle;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UiFrameTest {
    /** Written by Maple-UI's Rust encoder; see crates/maple-ui-render/tests/wire_contract.rs in that repository. */
    private static byte[] rustFixture() throws Exception {
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        try (InputStream in = UiFrameTest.class.getResourceAsStream("/maple-ui/all_commands.hex")) {
            assertNotNull(in, "shared fixture is missing");
            byte[] chunk = new byte[1024];
            for (int n; (n = in.read(chunk)) > 0;) text.write(chunk, 0, n);
        }
        String hex = new String(text.toByteArray(), StandardCharsets.US_ASCII).trim();
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        return out;
    }

    @Test void readsEveryCommandTheRustEncoderWrites() throws Exception {
        UiFrame frame = new UiFrame();
        assertTrue(frame.update(rustFixture()));
        RecordingHost host = new RecordingHost();
        frame.draw(host);
        assertEquals(Arrays.asList(
            "clip 0,0 200x100",
            "text Maple @12.0,22.0 #ff111111 size=12.0 weight=1 align=1",
            "text 1.8.9 · Ünï @14.0,24.0 #ff222222 size=7.0 weight=2 align=2",
            "icon 27 @5,6 12 #ff333333",
            "gradient 1.0,2.0 30.0x4.0 #ff000000 #0 horizontal=false",
            "gradient 0.0,0.0 25.0x4.0 #ff000001 #ff000002 horizontal=true",
            "gradient 25.0,0.0 75.0x4.0 #ff000002 #ff000003 horizontal=true",
            "blur 3.0,3.0 9.0x9.0 r=8.0 corner=4.0",
            "texture 1 7.0,7.0 16.0x16.0 #ffffffff",
            "widget 4 8.0,9.0 40.0x10.0 flags=5",
            "unclip"), host.calls);
        // One filled surface (3), its border (4) and a five-layer shadow (15); every one of the seven shapes has four corners.
        assertEquals(22, host.fills);
        assertEquals(28, host.masks);
    }

    @Test void identicalFramesAreRetainedAndChangedOnesAreNot() throws Exception {
        UiFrame frame = new UiFrame();
        byte[] bytes = rustFixture();
        assertTrue(frame.update(bytes));
        assertFalse(frame.update(bytes.clone()), "same content must not be decoded again");
        assertTrue(frame.update(empty()));
        assertEquals(0, frame.size());
        assertTrue(frame.update(null));
    }

    @Test void truncationAtAnyPointIsRejectedWithoutDrawing() throws Exception {
        byte[] whole = rustFixture();
        for (int length = 0; length < whole.length; length++) {
            UiFrame frame = new UiFrame();
            byte[] cut = Arrays.copyOf(whole, length);
            assertThrows(IllegalArgumentException.class, () -> frame.update(cut), "length " + cut.length);
            assertEquals(0, frame.size());
        }
    }

    @Test void unbalancedClipsUnknownCommandsAndTrailingBytesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new UiFrame().update(new byte[] {1, 0, 0, 0, 4}));
        assertThrows(IllegalArgumentException.class, () -> new UiFrame().update(frame(1, clip())));
        assertThrows(IllegalArgumentException.class, () -> new UiFrame().update(new byte[] {1, 0, 0, 0, 99}));
        assertThrows(IllegalArgumentException.class, () -> new UiFrame().update(new byte[] {0, 0, 0, 0, 0}));
        assertThrows(IllegalArgumentException.class, () -> new UiFrame().update(new byte[] {-1, -1, -1, -1}));
    }

    @Test void collapsedElementIsSkippedWithoutLosingTheRestOfTheScreen() {
        UiFrame frame = new UiFrame();
        frame.update(frame(3, icon(0f), icon(Float.NaN), icon(12f)));
        assertEquals(1, frame.size());
    }

    @Test void everyIconOfTheSheetCanBeDrawn() {
        UiFrame frame = new UiFrame();
        frame.update(frame(4, icon(Icons.COUNT - 1, 12f), icon(Icons.COUNT, 12f), icon(ModIcons.DETAILS, 12f), icon(ModIcons.LINES + Icons.COUNT, 12f)));
        RecordingHost host = new RecordingHost();
        frame.draw(host);
        assertEquals(Arrays.asList("icon " + (Icons.COUNT - 1) + " @0,0 12 #ffffffff", "icon 2000 @0,0 12 #ffffffff"), host.calls);
    }

    @Test void clipsOnFractionalEdgesKeepEveryPixelInside() {
        UiFrame frame = new UiFrame();
        frame.update(frame(4, clip(10.5f, 4.25f, 167.5f, 20f), new byte[] {4}, clip(10.001f, 4f, 20f, 0f), new byte[] {4}));
        RecordingHost host = new RecordingHost();
        frame.draw(host);
        assertEquals(Arrays.asList("clip 10,4 168x21", "unclip", "clip 10,4 20x0", "unclip"), host.calls);
    }

    @Test void clipsAreClosedWhenTheHostFails() {
        UiFrame frame = new UiFrame();
        frame.update(frame(3, clip(), icon(8f), new byte[] {4}));
        RecordingHost host = new RecordingHost() {
            @Override public void icon(int index, int x, int y, int size, int argb) { throw new IllegalStateException("host"); }
        };
        assertThrows(IllegalStateException.class, () -> frame.draw(host));
        assertEquals(Arrays.asList("clip 1,1 8x8", "unclip"), host.calls);
    }

    @Test void clockReportsRealSecondsAndNeverJumps() {
        UiClock clock = new UiClock();
        assertEquals(0f, clock.step(5_000_000_000L));
        assertEquals(1 / 144f, clock.step(5_000_000_000L + 1_000_000_000L / 144), 1e-6f);
        assertEquals(UiClock.MAX_STEP_SECONDS, clock.step(60_000_000_000L));
        assertEquals(0f, clock.step(1L), "a clock going backwards must not rewind animations");
        clock.reset();
        assertEquals(0f, clock.step(90_000_000_000L));
    }

    private static byte[] empty() { return new byte[4]; }

    private static byte[] frame(int count, byte[]... commands) {
        int size = 4;
        for (byte[] c : commands) size += c.length;
        ByteBuffer out = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).putInt(count);
        for (byte[] c : commands) out.put(c);
        return out.array();
    }

    private static byte[] clip() { return clip(1, 1, 8, 8); }

    private static byte[] clip(float x, float y, float w, float h) {
        return ByteBuffer.allocate(17).order(ByteOrder.LITTLE_ENDIAN).put((byte) 3).putFloat(x).putFloat(y).putFloat(w).putFloat(h).array();
    }

    private static byte[] icon(float size) { return icon(3, size); }

    private static byte[] icon(int icon, float size) {
        return ByteBuffer.allocate(25).order(ByteOrder.LITTLE_ENDIAN).put((byte) 6).putInt(icon).putFloat(0).putFloat(0)
            .putFloat(size).putFloat(size).putInt(-1).array();
    }

    private static class RecordingHost implements UiFrameHost, Canvas {
        final List<String> calls = new ArrayList<String>();
        int fills, masks;

        private static String hex(int argb) { return "#" + Integer.toHexString(argb); }
        private static String box(float x, float y, float w, float h) { return x + "," + y + " " + w + "x" + h; }

        @Override public Canvas canvas() { return this; }
        @Override public void text(String v, float x, float y, int c, float size, int weight, int align) {
            calls.add("text " + v + " @" + x + "," + y + " " + hex(c) + " size=" + size + " weight=" + weight + " align=" + align);
        }
        @Override public void gradient(float x, float y, float w, float h, int a, int b, boolean horizontal) {
            calls.add("gradient " + box(x, y, w, h) + " " + hex(a) + " " + hex(b) + " horizontal=" + horizontal);
        }
        @Override public void backdropBlur(float x, float y, float w, float h, float r, float corner) { calls.add("blur " + box(x, y, w, h) + " r=" + r + " corner=" + corner); }
        @Override public void texture(int handle, float x, float y, float w, float h, int tint) {
            calls.add("texture " + handle + " " + box(x, y, w, h) + " " + hex(tint));
        }
        @Override public void hostWidget(int id, float x, float y, float w, float h, int flags) {
            calls.add("widget " + id + " " + box(x, y, w, h) + " flags=" + flags);
        }

        @Override public int scale() { return 2; }
        @Override public void beginPixels() { }
        @Override public void endPixels() { }
        @Override public void fill(int x0, int y0, int x1, int y1, int argb) { fills++; }
        @Override public void cornerMask(int r, int t, int qx, int qy, int x, int y, int argb) { masks++; }
        @Override public void icon(int index, int x, int y, int size, int argb) { calls.add("icon " + index + " @" + x + "," + y + " " + size + " " + hex(argb)); }
        @Override public void text(String text, TextStyle style, int x, int y, int argb, boolean shadow) { throw new AssertionError("frames use the host text call"); }
        @Override public void pushTransform(float x, float y, float scale) { }
        @Override public void popTransform() { }
        @Override public void pushClip(int x, int y, int w, int h) { calls.add("clip " + x + "," + y + " " + w + "x" + h); }
        @Override public void popClip() { calls.add("unclip"); }
    }
}
