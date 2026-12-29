package dev.mapleclient.core.server;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** Made-up partners, banners (one for a server that is no partner) and addresses for the server list, without any network. */
public final class ServerRowsFixture {
    /** Every address that was downloaded or resolved. */
    public static final List<String> ASKED = new CopyOnWriteArrayList<>();
    private static final String PARTNERS = """
        {"servers": [
          {"address": "bright.example.com", "bannerUrl": "https://pictures.example.com/bright.png"},
          {"address": "plain.example.com:25565"},
          {"address": "broken.example.com", "bannerUrl": "https://pictures.example.com/broken.png"},
          {"address": "missing.example.com", "bannerUrl": "https://pictures.example.com/missing.png"}
        ], "banners": [
          {"address": "home.example.com", "bannerUrl": "https://pictures.example.com/small.png"}
        ]}""";
    private static final Map<String, String> MACHINES = Map.of("bright.example.com", "8.8.8.8", "plain.example.com", "5.9.0.1", "broken.example.com", "51.222.1.1",
        "friends.example.com", "78.95.1.1", "home.example.com", "192.168.1.20");

    private ServerRowsFixture() { }

    public static void install() throws IOException {
        Path cache = Files.createTempDirectory("maple-servers");
        ServerRows.shared = new ServerRows(cache, (url, max) -> {
            ASKED.add(url);
            if (url.equals(PartnerServers.URL)) return PARTNERS.getBytes(StandardCharsets.UTF_8);
            if (url.endsWith("bright.png")) return picture(1220, 160);
            // The size that servers already use for Feather.
            if (url.endsWith("small.png")) return picture(909, 102);
            if (url.endsWith("broken.png")) return "not a picture".getBytes(StandardCharsets.UTF_8);
            throw new IOException("HTTP 404");
        }, address -> {
            ASKED.add(address.host);
            String machine = MACHINES.get(address.host);
            if (machine == null) throw new UnknownHostException(address.host);
            return InetAddress.getByName(machine);
        }, dev.mapleclient.core.runtime.Background.THREADS, System::currentTimeMillis);
    }

    /** Whether the real website has sent its list, which can be empty. */
    public static boolean websiteAnswered() { return ServerRows.shared != null && ServerRows.shared.website.listed() != PartnerServers.Listed.NOTHING; }

    public static void uninstall() { ServerRows.shared = null; }

    /** Hills under an evening sky. */
    private static byte[] picture(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.scale(width / 1220.0, height / 160.0);
        g.setPaint(new GradientPaint(0, 0, new Color(0xF28C38), 0, 160, new Color(0x5B2A86)));
        g.fillRect(0, 0, 1220, 160);
        for (int layer = 0; layer < 3; layer++) {
            g.setColor(new Color(new int[] {0x3F6E4A, 0x2D5740, 0x1C3D33}[layer]));
            for (int x = 0; x < 1220; x += 20) {
                int top = 90 + layer * 20 + (int) (18 * Math.sin(x / (60.0 + 25 * layer) + layer)) / 10 * 10;
                g.fillRect(x, top, 20, 160 - top);
            }
        }
        g.setColor(new Color(0xFFF3C4));
        g.fillRect(900, 20, 40, 40);
        g.dispose();
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }
}
