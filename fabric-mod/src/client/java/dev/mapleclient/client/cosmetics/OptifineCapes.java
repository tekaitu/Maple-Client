package dev.mapleclient.client.cosmetics;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Pattern;

/**
 * Looks up the player's OptiFine cape. OptiFine serves a cape for a username at {@code https://s.optifine.net/capes/<name>.png}; this asks
 * that one address, once per name, and keeps the picture in memory. It sends nothing but the username (which that address needs), runs only
 * when the player has the Wardrobe option on, never follows redirects, accepts only a small PNG and never blocks the game thread.
 * The cape is for the Wardrobe preview; this class does not change what the game draws on any player.
 */
public final class OptifineCapes {
    private OptifineCapes() { }

    public enum State { OFF, LOADING, FOUND, NONE }

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final int MAX_BYTES = 262_144;
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("maple_core", "optifine_cape");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
        .followRedirects(HttpClient.Redirect.NEVER).build();

    private static volatile State state = State.OFF;
    private static volatile String requested = "";
    private static volatile int width, height;

    public static State state() { return state; }
    public static Identifier texture() { return TEXTURE; }
    public static int width() { return width; }
    public static int height() { return height; }

    /** Starts the lookup for {@code name} unless it has been done already (or the name cannot be one). */
    public static synchronized void request(String name) {
        if (name == null || !NAME.matcher(name).matches()) { state = State.NONE; return; }
        if (name.equals(requested) && state != State.OFF) return;
        requested = name;
        state = State.LOADING;
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://s.optifine.net/capes/" + name + ".png"))
                .timeout(Duration.ofSeconds(6)).header("User-Agent", "Maple-Client").GET().build();
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream())
                .thenApply(response -> {
                    if (response.statusCode() != 200) {
                        try { response.body().close(); } catch (IOException ignored) { }
                        return null;
                    }
                    try (InputStream input = response.body()) {
                        byte[] bytes = input.readNBytes(MAX_BYTES + 1);
                        return bytes.length <= MAX_BYTES ? bytes : null;
                    } catch (IOException ignored) {
                        return null;
                    }
                }).whenComplete((body, error) -> {
                    if (!name.equals(requested)) return;
                    if (error != null || body == null || body.length == 0) { state = State.NONE; return; }
                    Minecraft.getInstance().execute(() -> {
                        try {
                            NativeImage image = NativeImage.read(new ByteArrayInputStream(body));
                            width = image.getWidth(); height = image.getHeight();
                            Minecraft.getInstance().getTextureManager().register(TEXTURE, new DynamicTexture(() -> "maple_optifine_cape", image));
                            if (name.equals(requested)) state = State.FOUND;
                        } catch (Exception e) {
                            state = State.NONE;
                        }
                    });
                });
    }

    /** Back to "not asked" (the player switched the lookup off). The picture is dropped with the next lookup. */
    public static synchronized void reset() {
        requested = "";
        state = State.OFF;
        width = 0;
        height = 0;
        Minecraft client = Minecraft.getInstance();
        if (client != null) {
            Runnable release = () -> client.getTextureManager().release(TEXTURE);
            if (client.isSameThread()) release.run(); else client.execute(release);
        }
    }
}
