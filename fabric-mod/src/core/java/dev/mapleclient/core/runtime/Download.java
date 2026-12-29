package dev.mapleclient.core.runtime;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** One small file from an https address. Follows no redirects, and gives up on files that are larger than expected. */
public interface Download {
    byte[] get(String url, int maxBytes) throws IOException;

    Download HTTPS = new Download() {
        @Override public byte[] get(String url, int maxBytes) throws IOException {
            if (!url.startsWith("https://")) throw new IOException("Not https: " + url);
            HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(6000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("User-Agent", "Maple-Client");
            try {
                if (connection.getResponseCode() != 200) throw new IOException("HTTP " + connection.getResponseCode());
                try (InputStream in = connection.getInputStream()) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] part = new byte[8192];
                    for (int read; (read = in.read(part)) >= 0; ) {
                        out.write(part, 0, read);
                        if (out.size() > maxBytes) throw new IOException("Larger than " + maxBytes + " bytes");
                    }
                    return out.toByteArray();
                }
            } finally {
                connection.disconnect();
            }
        }
    };
}
