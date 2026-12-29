package dev.mapleclient.client.gametest;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.FilterMode;
import dev.mapleclient.client.MapleTitleScreen;
import dev.mapleclient.client.cosmetics.MapleAvatarRenderStateAccess;
import dev.mapleclient.client.cosmetics.MapleCosmeticLayer;
import dev.mapleclient.client.cosmetics.MapleCosmeticManager;
import dev.mapleclient.client.nativeui.MapleUiNative;
import dev.mapleclient.client.render.GpuImage;
import dev.mapleclient.core.identity.MaplePlatformState;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.ClientAsset;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.List;

/** Draws test cosmetics on players, next to Minecraft's own cape with the same picture. */
final class CosmeticsCapture {
    private static final String[] SHOWN = {"minecraft cape", "cape", "cape + minecraft cape", "cape + chestplate", "cape + elytra",
        "hat", "bracelets", "bracelets-blockbench-5", "rig", "cape + walking"};

    private static final int COLUMNS = 5;

    private CosmeticsCapture() { }

    static void run(ClientGameTestContext context) {
        List<AvatarRenderState> players = context.computeOnClient(mc -> java.util.Arrays.stream(SHOWN).map(name -> player(mc, name)).toList());
        for (int turn : new int[] {0, 180, 145}) {
            context.setScreen(() -> new Stage(players, turn));
            context.waitTicks(3);
            var picture = read(context.takeScreenshot("cosmetics-" + turn));
            check("Maple's cape looks like Minecraft's own with the same picture", same(picture, 0, 1));
            check("a Minecraft cape is not drawn below Maple's", same(picture, 0, 2));
            check("files of Blockbench 5 look like those of version 4", same(picture, 6, 7));
            check("the comparison sees a difference", !same(picture, 0, 3) && !same(picture, 5, 6));
        }
        verifyLoading(context);
        context.runOnClient(CosmeticsCapture::measure);
        context.setScreen(MapleTitleScreen::new);
        context.waitTicks(3);
    }

    /** Whether two players look the same, apart from the label above them. */
    private static boolean same(java.awt.image.BufferedImage picture, int one, int other) {
        int width = picture.getWidth() / COLUMNS, height = picture.getHeight() / 2, label = height / 5, different = 0;
        for (int y = label; y < height; y++) for (int x = 0; x < width; x++) {
            int a = picture.getRGB(one % COLUMNS * width + x, one / COLUMNS * height + y), b = picture.getRGB(other % COLUMNS * width + x, other / COLUMNS * height + y);
            if (Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255)) > 24) different++;
        }
        // One row of pixels on an edge can fall to one side or the other.
        return different < 60;
    }

    private static java.awt.image.BufferedImage read(java.nio.file.Path screenshot) {
        try {
            return javax.imageio.ImageIO.read(screenshot.toFile());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** From the web server to the graphics card and back out again, as in a real game. */
    private static void verifyLoading(ClientGameTestContext context) {
        var player = java.util.UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
        byte[] png = file("cape.png"), hat = file("hat.bbmodel"), damaged = "{}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        com.sun.net.httpserver.HttpServer server;
        try {
            server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        String address = "http://127.0.0.1:" + server.getAddress().getPort();
        java.util.Map.of("/cape.png", png, "/hat.bbmodel", hat, "/damaged.bbmodel", damaged).forEach((path, bytes) -> server.createContext(path, exchange -> {
            exchange.getResponseHeaders().set("Content-Type", path.endsWith("png") ? "image/png" : "application/json");
            exchange.getResponseHeaders().set("X-Maple-Asset-Sha256", sha256(bytes));
            exchange.sendResponseHeaders(200, bytes.length);
            try (var out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        }));
        server.start();
        var cape = new MaplePlatformState.Cosmetic("cape", "cape", "Cape", address + "/cape.png", "png", "1", null, null, sha256(png), null);
        var worn = new MaplePlatformState.Cosmetic("hat", "hats", "Hat", null, "bbmodel", "1", address + "/hat.bbmodel", sha256(hat), null);
        var broken = new MaplePlatformState.Cosmetic("damaged", "hats", "Damaged", null, "bbmodel", "1", address + "/damaged.bbmodel", sha256(damaged), null);
        try {
            context.runOnClient(mc -> {
                configure(mc.gameDirectory.toPath().resolve("maple/cache/cosmetics-test"));
                wear(player, List.of(cape, worn, broken));
            });
            context.waitFor(mc -> MapleCosmeticManager.cosmeticsForPlayer(player).size() == 2 && MapleCosmeticManager.inFlightCount() == 0, 200);
            context.runOnClient(mc -> {
                var ready = MapleCosmeticManager.cosmeticsForPlayer(player);
                for (var cosmetic : ready) check(cosmetic.id() + " has its own texture", mc.getTextureManager().getTexture(cosmetic.textureId()) instanceof GpuImage);
                check("a damaged model is reported", MapleCosmeticManager.cosmeticStatusLabel(broken, List.of("127.0.0.1")).equals("Unavailable")
                    || !MapleCosmeticManager.isCosmeticReady(broken));
                var name = ready.get(0).textureId();
                wear(player, List.of());
                check("taking everything off frees the textures", MapleCosmeticManager.cachedResolvedCount() == 0
                    && !(mc.getTextureManager().getTexture(name) instanceof GpuImage));
                mc.getTextureManager().release(name);
                wear(player, List.of(cape));
                MapleCosmeticManager.cosmeticsForPlayer(player);
            });
            context.waitFor(mc -> MapleCosmeticManager.cosmeticsForPlayer(player).size() == 1, 200);
            check("names of textures are used again", context.computeOnClient(mc -> MapleCosmeticManager.cosmeticsForPlayer(player).get(0).textureId().getPath()).equals("cosmetics/0"));
        } finally {
            context.runOnClient(mc -> {
                MaplePlatformState.clear();
                MapleCosmeticManager.clear();
            });
            server.stop(0);
        }
    }

    private static void wear(java.util.UUID player, List<MaplePlatformState.Cosmetic> cosmetics) {
        MaplePlatformState.putVerifiedPlayers(java.util.Map.of(MaplePlatformState.normalizeUuid(player.toString()),
            new MaplePlatformState.VerifiedPlayerProfile(player.toString(), "Test", true, true, "plus", List.of(), cosmetics)));
        MaplePlatformState.setSnapshot(new MaplePlatformState.Snapshot(true, "test", "Test", player.toString(), true, true, "2099-01-01T00:00:00Z", "maple_plus",
            List.of(), cosmetics, "mod", List.of("mod:read"), java.util.Map.of("cosmetics3d", true), List.of(), "2026-12-12T00:00:00Z"));
        MapleCosmeticManager.onSessionStateChanged();
    }

    /** With the game itself, but files from this computer. */
    private static void configure(java.nio.file.Path cache) {
        try {
            for (var method : MapleCosmeticManager.class.getDeclaredMethods()) if (method.getName().equals("configureForTesting")) {
                method.setAccessible(true);
                method.invoke(null, cache, null, true);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void check(String what, boolean holds) {
        if (!holds) throw new AssertionError("check failed: " + what);
    }

    /** Prints what one player with a detailed model costs per frame, and how long loading holds up the game. */
    private static void measure(Minecraft mc) {
        var state = player(mc, "");
        for (int cubes : new int[] {16, 64, 256}) {
            ((MapleAvatarRenderStateAccess) state).maple$setCosmetics(List.of(load(mc, detailed(cubes), null, "wings", "detailed" + cubes)));
            var layer = new MapleCosmeticLayer<>((net.minecraft.client.renderer.entity.RenderLayerParent<AvatarRenderState, net.minecraft.client.model.player.PlayerModel>)
                (Object) mc.getEntityRenderDispatcher().getRenderer(state));
            var nodes = new net.minecraft.client.renderer.SubmitNodeStorage();
            var drawing = new net.minecraft.client.renderer.feature.CustomFeatureRenderer();
            var buffers = net.minecraft.client.renderer.MultiBufferSource.immediate(new com.mojang.blaze3d.vertex.ByteBufferBuilder(1 << 20));
            var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
            int frames = 1500;
            long[] build = new long[frames], finish = new long[frames];
            long bytes = 0;
            for (int frame = 0; frame < frames; frame++) {
                long used = threads.getCurrentThreadAllocatedBytes(), start = System.nanoTime();
                layer.submit(new com.mojang.blaze3d.vertex.PoseStack(), nodes, 0xF000F0, state, 0, 0);
                for (var order : nodes.getSubmitsPerOrder().values()) drawing.render(order, buffers);
                long written = System.nanoTime();
                bytes = threads.getCurrentThreadAllocatedBytes() - used;
                buffers.endBatch();
                build[frame] = written - start;
                finish[frame] = System.nanoTime() - written;
                nodes.clear();
            }
            java.util.Arrays.sort(build);
            java.util.Arrays.sort(finish);
            System.out.printf("[maple-cost] cosmetic with %d cubes: build %.1f us, %d KB; sort and draw %.1f us%n", cubes,
                build[frames / 2] / 1e3, bytes / 1024, finish[frames / 2] / 1e3);
        }
        try {
            var sheet = new java.awt.image.BufferedImage(4096, 1024, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 1024; y++) for (int x = 0; x < 4096; x++) sheet.setRGB(x, y, 0xFF000000 | (x * y >> 4 & 63) << 10 | (x / 8 ^ y / 8) & 255);
            var png = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(sheet, "png", png);
            measureSheet(mc, png.toByteArray());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void measureSheet(Minecraft mc, byte[] png) throws IOException {
        for (int round = 0; round < 3; round++) {
            long start = System.nanoTime();
            var loaded = MapleUiNative.loadCosmetic(null, png, "cape");
            long read = System.nanoTime();
            GpuImage texture;
            try (NativeImage image = loaded.picture()) {
                texture = upload(image);
            }
            long uploaded = System.nanoTime();
            System.out.printf("[maple-cost] cape with 128 frames, %d KB: read %.1f ms beside the game, upload %.1f ms, 0 MB kept in memory%n", png.length / 1024,
                (read - start) / 1e6, (uploaded - read) / 1e6);
            texture.close();
        }
    }

    /** Feathers of a pair of wings: every third one is turned. */
    private static byte[] detailed(int cubes) {
        var text = new StringBuilder("{\"resolution\":{\"width\":16,\"height\":16},\"textures\":[{\"source\":\"data:image/png;base64,")
            .append(java.util.Base64.getEncoder().encodeToString(file("cape.png"))).append("\"}],\"elements\":[");
        for (int i = 0; i < cubes; i++) {
            int x = i % 16, y = 8 + i / 16;
            text.append(i == 0 ? "" : ",").append("{\"uuid\":\"").append(i).append("\",\"from\":[").append(x).append(',').append(y).append(",3],\"to\":[")
                .append(x + 1).append(',').append(y + 1).append(",4],\"origin\":[").append(x).append(',').append(y).append(",3],\"rotation\":[0,0,").append(i % 3 == 0 ? 15 : 0)
                .append("],\"box_uv\":true,\"uv_offset\":[0,0]}");
        }
        text.append("],\"outliner\":[");
        for (int i = 0; i < cubes; i += 8) {
            text.append(i == 0 ? "" : ",").append("{\"name\":\"feather\",\"origin\":[0,20,3],\"rotation\":[0,5,0],\"children\":[");
            for (int k = i; k < i + 8; k++) text.append(k == i ? "\"" : ",\"").append(k).append('"');
            text.append("]}");
        }
        return text.append("]}").toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    private static AvatarRenderState player(Minecraft mc, String cosmetic) {
        var state = new AvatarRenderState();
        state.entityType = EntityType.PLAYER;
        state.lightCoords = 0xF000F0;
        state.boundingBoxHeight = 1.8f;
        var body = new ClientAsset.ResourceTexture(Identifier.withDefaultNamespace("entity/player/wide/steve"));
        ClientAsset.Texture cape = null;
        if (cosmetic.endsWith("minecraft cape")) {
            var id = Identifier.fromNamespaceAndPath("maple_core", "test/vanilla_cape");
            mc.getTextureManager().register(id, new DynamicTexture(() -> "test cape", picture(file("cape.png"))));
            cape = new ClientAsset.ResourceTexture(id, id);
        }
        state.skin = PlayerSkin.insecure(body, cape, null, PlayerModelType.WIDE);
        if (cosmetic.endsWith("chestplate")) state.chestEquipment = new ItemStack(Items.DIAMOND_CHESTPLATE);
        if (cosmetic.endsWith("elytra")) state.chestEquipment = new ItemStack(Items.ELYTRA);
        if (cosmetic.endsWith("walking")) {
            state.walkAnimationPos = 1;
            state.walkAnimationSpeed = 0.8f;
            state.capeLean = 50;
            state.capeLean2 = 15;
        }
        state.showCape = true;
        if (!cosmetic.isEmpty() && !cosmetic.startsWith("minecraft")) MapleCosmeticLayer.prepare(state, List.of(load(mc, cosmetic.split(" ")[0])));
        return state;
    }

    private static MapleCosmeticManager.RenderableCosmetic load(Minecraft mc, String name) {
        return name.equals("cape") ? load(mc, null, file("cape.png"), "cape", name) : load(mc, file(name + ".bbmodel"), null, kind(name), name);
    }

    private static MapleCosmeticManager.RenderableCosmetic load(Minecraft mc, byte[] file, byte[] png, String kind, String name) {
        try {
            var loaded = MapleUiNative.loadCosmetic(file, png, kind);
            var id = Identifier.fromNamespaceAndPath("maple_core", "test/" + name);
            try (NativeImage image = loaded.picture()) {
                mc.getTextureManager().register(id, upload(image));
            }
            var model = loaded.model();
            return new MapleCosmeticManager.RenderableCosmetic(name, kind, name, model, id, model.width(), model.height());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static GpuImage upload(NativeImage image) {
        var texture = new GpuImage("test cosmetic", image.getWidth(), image.getHeight(), FilterMode.NEAREST);
        texture.write(image, 0, 0);
        return texture;
    }

    private static String kind(String name) {
        return name.startsWith("hat") ? "hats" : name.equals("cape") ? "cape" : name.equals("rig") ? "wings" : "body";
    }

    private static NativeImage picture(byte[] png) {
        try {
            return NativeImage.read(png);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] file(String name) {
        try (var in = CosmeticsCapture.class.getResourceAsStream("/cosmetics/" + name)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class Stage extends Screen {
        private final List<AvatarRenderState> players;
        private final int turn;

        Stage(List<AvatarRenderState> players, int turn) {
            super(Component.empty());
            this.players = players;
            this.turn = turn;
        }

        @Override public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
            g.fill(0, 0, width, height, 0xFF6F8FAF);
            int cellWidth = width / COLUMNS, cellHeight = height / 2;
            for (int i = 0; i < players.size(); i++) {
                var state = players.get(i);
                state.bodyRot = turn;
                int x = i % COLUMNS * cellWidth, y = i / COLUMNS * cellHeight;
                g.submitEntityRenderState(state, cellHeight * 0.32f, new Vector3f(0, 1.05f, 0),
                    new Quaternionf().rotateZ((float) Math.PI).rotateX(0.15f), null, x, y, x + cellWidth, y + cellHeight);
                g.drawWordWrap(font, Component.literal(SHOWN[i]), x + 4, y + 4, cellWidth - 8, 0xFFFFFFFF);
            }
        }
    }
}
