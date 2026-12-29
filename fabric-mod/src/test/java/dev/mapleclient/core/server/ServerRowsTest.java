package dev.mapleclient.core.server;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The three additions to the server list, with work that runs only when the test says so. */
class ServerRowsTest {
    private static final String BANNER = "https://pictures.example.com/a.png";
    @TempDir Path cache;
    private final ArrayDeque<Runnable> waiting = new ArrayDeque<>();
    private final List<String> asked = new ArrayList<>();
    private final Map<String, byte[]> files = new HashMap<>();
    private final Map<String, String> machines = new HashMap<>();
    private long now = 1_000_000_000_000L;

    private ServerRows rows() {
        return new ServerRows(cache, (url, max) -> {
            asked.add(url);
            byte[] file = files.get(url);
            if (file == null) throw new IOException("HTTP 404");
            return file;
        }, address -> {
            asked.add(address.host);
            if (!machines.containsKey(address.host)) throw new UnknownHostException(address.host);
            return InetAddress.getByName(machines.get(address.host));
        }, waiting::add, () -> now);
    }

    private void work() { while (!waiting.isEmpty()) waiting.poll().run(); }

    private void partners(String json) { files.put(PartnerServers.URL, json.getBytes(StandardCharsets.UTF_8)); }

    private static byte[] png(int width, int height, int left, int right) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setRGB(x, y, x < width / 2 ? left : right);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    @Test void onlyServersOnMaplesListArePartners() {
        partners("{\"servers\":[{\"id\":\"a\",\"address\":\"Play.Example.com\"},{\"address\":\"b.example.com:1234\"},{\"address\":7},{\"address\":\"not an address\"},5]}");
        ServerRows rows = rows();
        assertFalse(rows.row("play.example.com").partner(), "nobody is a partner before the website answered");
        work();
        assertTrue(rows.row("play.example.com:25565").partner());
        assertTrue(rows.row("b.example.com:1234").partner());
        assertFalse(rows.row("b.example.com").partner());
        assertFalse(rows.row("other.example.com").partner());
        assertFalse(rows.row("").partner());
        assertEquals(List.of(PartnerServers.URL), asked);
    }

    @Test void theListOfPartnersIsKeptWhenTheWebsiteFails() {
        partners("{\"servers\":[{\"address\":\"a.example.com\"}]}");
        ServerRows rows = rows();
        rows.row("a.example.com").partner();
        work();
        files.clear();
        now += PartnerServers.KEEP;
        rows.row("a.example.com").partner();
        work();
        assertTrue(rows.row("a.example.com").partner());
        assertTrue(waiting.isEmpty(), "a failure is not repeated at once");
        partners("not json");
        now += PartnerServers.TRY_AGAIN;
        rows.row("a.example.com").partner();
        work();
        assertTrue(rows.row("a.example.com").partner());
        partners("{\"servers\":[]}");
        now += PartnerServers.TRY_AGAIN;
        rows.row("a.example.com").partner();
        work();
        assertFalse(rows.row("a.example.com").partner(), "Maple took the server off its list");
    }

    @Test void bannerAddressesHaveToBeHttps() {
        for (String bad : new String[] {"http://x.example/a.png", "https://user@x.example/a.png", "file:///etc/passwd", "https://a b", ""}) {
            var found = PartnerServers.parse("{\"servers\":[{\"address\":\"a\",\"bannerUrl\":\"" + bad + "\"}]}");
            assertTrue(found.partner(ServerAddress.parse("a")));
            assertNull(found.banner(ServerAddress.parse("a")), bad);
        }
        for (String bad : new String[] {"{\"servers\":7}", "{\"banners\":[]}", "[]", "7"}) assertThrows(IllegalArgumentException.class, () -> PartnerServers.parse(bad), bad);
    }

    @Test void aServerCanHaveABannerWithoutBeingAPartner() {
        var found = PartnerServers.parse("{\"servers\":[{\"address\":\"a\",\"bannerUrl\":\"https://x.example/a.png\"},{\"address\":\"b\",\"bannerUrl\":null}],"
            + "\"banners\":[{\"address\":\"c\",\"bannerUrl\":\"" + BANNER + "\"},{\"address\":\"b\",\"bannerUrl\":\"" + BANNER + "\"},{\"address\":\"d\"},7]}");
        assertEquals("https://x.example/a.png", found.banner(ServerAddress.parse("a")));
        assertTrue(found.partner(ServerAddress.parse("b")));
        assertEquals(BANNER, found.banner(ServerAddress.parse("b")));
        assertFalse(found.partner(ServerAddress.parse("c")));
        assertEquals(BANNER, found.banner(ServerAddress.parse("c")));
        assertNull(found.banner(ServerAddress.parse("d")));
        assertFalse(found.partner(ServerAddress.parse("d")));
    }

    @Test void aBannerFillsTheRowAndIsDownloadedOnce() throws Exception {
        partners("{\"servers\":[{\"address\":\"a.example.com\",\"bannerUrl\":\"" + BANNER + "\"}]}");
        files.put(BANNER, png(400, 200, 0xFFFFFF, 0x204060));
        ServerRows rows = rows();
        assertNull(rows.row("a.example.com").banner(200, 20));
        work();
        assertNull(rows.row("a.example.com").banner(200, 20));
        work();
        ServerBanner banner = rows.row("a.example.com").banner(200, 20);
        assertEquals(200, banner.width);
        assertEquals(20, banner.height);
        assertEquals(new Color(128, 128, 128).getRGB(), banner.argb[0], "dark enough for text");
        assertEquals(new Color(16, 32, 48).getRGB(), banner.argb[199]);
        assertSame(banner, rows.row("a.example.com").banner(200, 20));

        ServerBanner old = rows.row("a.example.com").banner(400, 40);
        assertSame(banner, old, "the old size stays until the new one is ready");
        work();
        assertEquals(400, rows.row("a.example.com").banner(400, 40).width);
        assertEquals(List.of(PartnerServers.URL, BANNER), asked);

        ServerRows next = rows();
        next.row("a.example.com").banner(200, 20);
        work();
        next.row("a.example.com").banner(200, 20);
        work();
        assertNotNull(next.row("a.example.com").banner(200, 20));
        assertEquals(1, asked.stream().filter(BANNER::equals).count(), "the next start uses the file");

        now += ServerBanners.KEEP;
        files.remove(BANNER);
        next.row("a.example.com").banner(200, 20);
        work();
        assertNotNull(next.row("a.example.com").banner(200, 20), "an old banner is better than none");
        assertEquals(2, asked.stream().filter(BANNER::equals).count());
    }

    @Test void unusablePicturesAreNoBanner() throws Exception {
        byte[] good = png(400, 100, 1, 2), cut = java.util.Arrays.copyOf(good, 60);
        for (byte[] bad : new byte[][] {"<html>".getBytes(StandardCharsets.UTF_8), new byte[0], cut, png(20, 10, 1, 2), png(ServerBanners.MAX_WIDTH + 1, 16, 1, 2)})
            assertThrows(Exception.class, () -> ServerBanners.decode(bad));
        partners("{\"servers\":[{\"address\":\"a.example.com\",\"bannerUrl\":\"" + BANNER + "\"}]}");
        files.put(BANNER, cut);
        ServerRows rows = rows();
        for (int i = 0; i < 5; i++) {
            assertNull(rows.row("a.example.com").banner(200, 20));
            work();
        }
        assertTrue(rows.row("a.example.com").partner());
        assertEquals(1, asked.stream().filter(BANNER::equals).count(), "it is not downloaded in every frame");
        try (var kept = Files.walk(cache)) { assertEquals(0, kept.filter(Files::isRegularFile).count()); }
    }

    @Test void aCountryIsLookedUpOnceAWeek() {
        machines.put("a.example.com", "5.9.0.1");
        ServerRows rows = rows();
        assertNull(rows.row("a.example.com").country(), "the first question doesn't wait");
        rows.row("a.example.com").country();
        assertEquals(1, waiting.size());
        work();
        assertEquals("DE", rows.row("a.example.com").country().code);
        assertEquals("Germany", rows.row("a.example.com:25565").country().name);
        assertEquals(List.of("a.example.com"), asked);

        machines.put("a.example.com", "8.8.8.8");
        now += ServerCountries.KEEP - 1;
        ServerRows next = rows();
        next.row("a.example.com").country();
        work();
        assertEquals("DE", next.row("a.example.com").country().code, "kept for the next start");
        assertEquals(1, asked.size());
        now += 1;
        assertEquals("DE", next.row("a.example.com").country().code, "shown while it is asked again");
        work();
        assertEquals("US", next.row("a.example.com").country().code);
    }

    @Test void noCountryIsMadeUp() throws Exception {
        machines.put("home.example.com", "192.168.1.20");
        machines.put("six.example.com", "2001:4860:4860::8888");
        ServerRows rows = rows();
        for (int i = 0; i < 3; i++) {
            for (String none : new String[] {"home.example.com", "six.example.com", "unknown.example.com", "not an address"}) assertNull(rows.row(none).country());
            work();
        }
        assertEquals(3, asked.size());
        assertFalse(Files.exists(cache.resolve("server-countries.txt")));
        machines.put("unknown.example.com", "8.8.8.8");
        now += ServerCountries.TRY_AGAIN;
        rows.row("unknown.example.com").country();
        work();
        assertEquals("US", rows.row("unknown.example.com").country().code, "a failure is tried again later");
    }

    @Test void aDamagedFileIsNoProblem() throws Exception {
        Files.write(cache.resolve("server-countries.txt"), List.of("rubbish", "a.example.com:25565 QQ 9999999999999", "b.example.com:25565 DE soon", ""));
        machines.put("a.example.com", "5.9.0.1");
        ServerRows rows = rows();
        rows.row("a.example.com").country();
        work();
        assertEquals("DE", rows.row("a.example.com").country().code);
    }
}
