package dev.mapleclient.client.gametest;


import dev.mapleclient.core.input.Keys;
import dev.mapleclient.client.MapleDashboardScreen;
import dev.mapleclient.client.MapleMenuScreen;
import dev.mapleclient.client.MapleMenus;
import dev.mapleclient.client.MapleModsScreen;
import dev.mapleclient.client.SocialScreen;
import dev.mapleclient.client.WardrobeScreen;
import dev.mapleclient.client.MapleTitleScreen;
import dev.mapleclient.client.HudEditorScreen;
import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.ValueEntryScreen;
import dev.mapleclient.client.nativeui.MapleUiNative;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.TitleScreen;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Runs the real Minecraft client and photographs every Maple screen at several window sizes and GUI scales.
 * Only used by CI (runClientGameTest); it never runs for players.
 */
public final class MapleScreenshotTest implements FabricClientGameTest {
    private static final int[][] WINDOWS = {{854, 480}, {1280, 720}, {1920, 1080}};
    private static final int[][] SCALES = {{854, 480, 3}, {1280, 720, 1}, {1280, 720, 2}, {1920, 1080, 4}};
    private static final int[][] DASHBOARD_PARITY_SCALES = {
        {1920, 1080, 1}, {1920, 1080, 2}, {1920, 1080, 3}, {1920, 1080, 4}, {854, 480, 3}
    };

    @Override
    public void runTest(ClientGameTestContext context) {
        if ("1".equals(System.getenv("MAPLE_TITLE_CAPTURE"))) {
            context.waitTicks(40);
            for (int[] combo : DASHBOARD_PARITY_SCALES) {
                context.getInput().resizeWindow(combo[0], combo[1]);
                context.runOnClient(mc -> {
                    mc.options.guiScale().set(combo[2]);
                    mc.resizeDisplay();
                });
                context.setScreen(MapleTitleScreen::new);
                context.waitTicks(10);
                context.takeScreenshot("panorama-title-" + combo[0] + "x" + combo[1] + "-gui" + combo[2]);
            }
            return;
        }
        if ("1".equals(System.getenv("MAPLE_RUST_UI_CAPTURE"))) {
            context.waitTicks(20);
            for (int[] combo : DASHBOARD_PARITY_SCALES) {
                context.getInput().resizeWindow(combo[0], combo[1]);
                context.runOnClient(mc -> {
                    mc.options.guiScale().set(combo[2]);
                    mc.resizeDisplay();
                });
                context.setScreen(() -> new MapleUiRustDemoScreen(null));
                context.waitTicks(4);
                context.takeScreenshot("rust-ui-" + combo[0] + "x" + combo[1] + "-gui" + combo[2]);
            }
            context.getInput().resizeWindow(1280, 720);
            context.runOnClient(mc -> {
                mc.options.guiScale().set(2);
                mc.resizeDisplay();
            });
            context.waitTicks(4);
            verifyRustUi(context);
            context.setScreen(MapleTitleScreen::new);
            context.waitTicks(3);
            return;
        }
        if ("1".equals(System.getenv("MAPLE_DASHBOARD_CAPTURE"))) {
            boolean nativeAvailable = MapleUiNative.available();
            System.out.println("[maple-dashboard] nativeAvailable=" + nativeAvailable
                + " nativeRequired=" + Boolean.getBoolean("maple.ui.native.required")
                + " fallbackRequired=" + Boolean.getBoolean("maple.ui.fallback.required"));
            if (Boolean.getBoolean("maple.ui.native.required")) {
                check("the real Maple Dashboard loads the required Rust UI library", nativeAvailable);
            }
            if (Boolean.getBoolean("maple.ui.fallback.required")) {
                check("the real Maple Dashboard uses Java fallback when native is disabled or incompatible", !nativeAvailable);
            }
            String path = MapleUiNative.available() ? "rust" : "java-fallback";
            context.waitTicks(20);
            context.runOnClient(mc -> {
                try {
                    var cache = mc.gameDirectory.toPath().resolve("config/maple-client/dashboard-cache.json");
                    java.nio.file.Files.createDirectories(cache.getParent());
                    java.nio.file.Files.writeString(cache, FIXTURE);
                } catch (java.io.IOException e) { throw new IllegalStateException(e); }
                dev.mapleclient.core.dashboard.MapleDashboard.reloadForTest();
                dev.mapleclient.core.config.MapleConfig.get(mc.gameDirectory.toPath()).put("onboarding.complete", "true");
            });
            for (int[] combo : DASHBOARD_PARITY_SCALES) {
                context.getInput().resizeWindow(combo[0], combo[1]);
                context.runOnClient(mc -> {
                    mc.options.guiScale().set(combo[2]);
                    mc.resizeDisplay();
                });
                context.setScreen(() -> new MapleDashboardScreen(null));
                context.waitTicks(4);
                context.runOnClient(mc -> {
                    if (mc.screen instanceof MapleDashboardScreen dashboard) {
                        var layout = dashboard.layoutSnapshot();
                        check("dashboard session panel follows the shared responsive breakpoint",
                            layout.split() == layout.session().visible()
                                && layout.split() == layout.sessionHeading().visible());
                        System.out.printf("[maple-dashboard] layout=%dx%d split=%s main=%d side=%d session=%s%n",
                            layout.width(), layout.height(), layout.split(), layout.mainWidth(), layout.sideWidth(), layout.session());
                    }
                });
                context.takeScreenshot("maple-dashboard-" + path + "-" + combo[0] + "x" + combo[1] + "-gui" + combo[2]);
            }
            context.getInput().resizeWindow(1280, 720);
            context.runOnClient(mc -> {
                mc.options.guiScale().set(2);
                mc.resizeDisplay();
            });
            verifyDashboardPath(context);
            for (int[] combo : DASHBOARD_PARITY_SCALES) {
                context.getInput().resizeWindow(combo[0], combo[1]);
                context.runOnClient(mc -> {
                    mc.options.guiScale().set(combo[2]);
                    mc.resizeDisplay();
                });
                context.setScreen(MapleTitleScreen::new);
                context.waitTicks(3);
                context.takeScreenshot("maple-title-parity-" + path + "-" + combo[0] + "x" + combo[1] + "-gui" + combo[2]);
            }
            return;
        }
        if ("1".equals(System.getenv("MAPLE_SERVERS_CAPTURE"))) {
            context.waitTicks(24);
            verifyServerList(context);
            verifyServerDialogs(context);
            return;
        }
        if ("1".equals(System.getenv("MAPLE_WEBSITE_CAPTURE"))) {
            readWebsite(context);
            return;
        }
        if ("1".equals(System.getenv("MAPLE_COST_CAPTURE"))) {
            context.waitTicks(24);
            measureScreens(context);
            return;
        }
        if ("1".equals(System.getenv("MAPLE_TITLE_MENUS_CAPTURE"))) {
            context.waitTicks(24);
            verifyTitleMenus(context);
            return;
        }
        if ("1".equals(System.getenv("MAPLE_TITLE_BACKGROUND_CAPTURE"))) {
            context.waitTicks(24);
            verifyTitleBackground(context);
            return;
        }
        if ("1".equals(System.getenv("MAPLE_COSMETICS_CAPTURE"))) {
            context.waitTicks(24);
            CosmeticsCapture.run(context);
            return;
        }
        if ("1".equals(System.getenv("MAPLE_NAMES_CAPTURE"))) {
            context.waitTicks(24);
            verifyMapleGlyph(context);
            context.setScreen(MapleTitleScreen::new);
            context.waitTicks(3);
            return;
        }
        if ("1".equals(System.getenv("MAPLE_PAGES_CAPTURE"))) {
            context.waitTicks(24);
            verifyFriendsPage(context);
            capturePages(context);
            return;
        }
        if ("1".equals(System.getenv("MAPLE_MODS_CAPTURE"))) {
            context.waitTicks(24);
            verifyShapes(context);
            verifyModsScreen(context);
            context.setScreen(MapleTitleScreen::new);
            context.waitTicks(3);
            return;
        }
        if ("1".equals(System.getenv("MAPLE_HUD_EDITOR_CAPTURE"))) {
            String path = MapleUiNative.available() ? "native" : "fallback";
            context.waitTicks(24);
            for (int[] combo : DASHBOARD_PARITY_SCALES) {
                context.getInput().resizeWindow(combo[0], combo[1]);
                context.runOnClient(mc -> {
                    mc.options.guiScale().set(combo[2]);
                    mc.resizeDisplay();
                });
                context.setScreen(() -> new HudEditorScreen(null, "fps"));
                context.waitTicks(6);
                context.takeScreenshot("hud-editor-" + path + "-" + combo[0] + "x" + combo[1] + "-gui" + combo[2]);
            }
            // Each capture leaves a live editor open. Close it so the interaction test starts with a
            // stable vanilla HUD setting instead of inheriting the editor's temporary hideGui=true.
            context.setScreen(MapleTitleScreen::new);
            context.waitTicks(3);
            context.getInput().resizeWindow(1280, 720);
            context.runOnClient(mc -> {
                mc.options.guiScale().set(2);
                mc.resizeDisplay();
            });
            context.waitTicks(6);
            Map<String, Supplier<Screen>> hudScreens = new LinkedHashMap<>();
            hudScreens.put("hud-editor", () -> new HudEditorScreen(null));
            hudScreens.put("hud-editor-fps", () -> new HudEditorScreen(null, "fps"));
            verifyHudEditor(context, hudScreens);
            context.setScreen(MapleTitleScreen::new);
            context.waitTicks(3);
            return;
        }
        Map<String, Supplier<Screen>> screens = new LinkedHashMap<>();
        screens.put("title", MapleTitleScreen::new);
        screens.put("multiplayer", () -> new JoinMultiplayerScreen(null));
        screens.put("menu", () -> new MapleMenuScreen(null));
        screens.put("menu-profiles", () -> new MapleMenuScreen(null, true));
        screens.put("menu-fps", () -> new MapleMenuScreen(null).withModule("fps"));
        screens.put("menu-armor_status", () -> new MapleMenuScreen(null).withModule("armor_status"));
        screens.put("menu-planned", () -> new MapleMenuScreen(null).withModule("zoom"));
        screens.put("dashboard", () -> new MapleDashboardScreen(null));
        screens.put("wardrobe-default", () -> new WardrobeScreen(null));
        screens.put("social", () -> new SocialScreen(null));
        screens.put("hud-editor", () -> new HudEditorScreen(null));
        if (MapleUiNative.available()) {
            screens.put("rust-ui", () -> new MapleUiRustDemoScreen(null));
        } else {
            System.out.println("[maple-ui] Rust UI screenshot checks skipped: optional native library is not packaged.");
        }
        screens.put("hud-editor-fps", () -> new HudEditorScreen(null, "fps"));
        for (String id : new String[] {"armor_status", "keystrokes", "fps", "ping"})
            screens.put("settings-" + id, () -> new dev.mapleclient.client.ModSettingsScreen(null, dev.mapleclient.core.module.ModRegistry.find(id).orElseThrow()));

        context.waitTicks(40);
        context.takeScreenshot("boot");
        context.runOnClient(mc -> {
            var menu = new dev.mapleclient.client.ui.MapleContextMenu();
            boolean[] invoked = {false};
            menu.open(20, 20, java.util.List.of(
                new dev.mapleclient.client.ui.MapleContextMenu.Item("First", -1, false, () -> {}),
                new dev.mapleclient.client.ui.MapleContextMenu.Item("Second", -1, false, () -> invoked[0] = true)),
                mc.font, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
            boolean moved = menu.keyPressed(Keys.DOWN) && menu.keyPressed(Keys.DOWN);
            boolean confirmed = menu.keyPressed(Keys.ENTER);
            check("context menu supports roving keyboard selection and activation", moved && confirmed && invoked[0] && !menu.isOpen());
        });
        // A labelled test-only dashboard so the partner features can be photographed. These servers do not exist (127.0.0.1 has no
        // Minecraft server in CI), so their rows honestly show as unreachable; nothing here ships in the mod.
        context.runOnClient(mc -> {
            try {
                var cache = mc.gameDirectory.toPath().resolve("config/maple-client/dashboard-cache.json");
                java.nio.file.Files.createDirectories(cache.getParent());
                java.nio.file.Files.writeString(cache, FIXTURE);
            } catch (java.io.IOException e) { throw new IllegalStateException(e); }
            dev.mapleclient.core.dashboard.MapleDashboard.reloadForTest();
        });
        context.runOnClient(mc -> dev.mapleclient.core.config.MapleConfig.get(mc.gameDirectory.toPath()).put("onboarding.complete", "true"));
        context.runOnClient(mc -> {      // a couple of saved servers so the Multiplayer screenshots show real rows
            var list = new net.minecraft.client.multiplayer.ServerList(mc);
            list.load();
            if (list.size() == 0) {
                list.add(new net.minecraft.client.multiplayer.ServerData("My Survival World", "survival.example.com", net.minecraft.client.multiplayer.ServerData.Type.OTHER), false);
                list.add(new net.minecraft.client.multiplayer.ServerData("Friends Realm", "friends.example.com:25570", net.minecraft.client.multiplayer.ServerData.Type.OTHER), false);
                list.save();
            }
        });
        for (int[] combo : SCALES) {
            context.getInput().resizeWindow(combo[0], combo[1]);
            int scale = combo[2];
            context.runOnClient(mc -> {
                mc.options.guiScale().set(scale);
                mc.resizeDisplay();
            });
            context.waitTicks(5);
            for (Map.Entry<String, Supplier<Screen>> entry : screens.entrySet()) {
                context.setScreen(entry.getValue());
                // Screens render synchronously. Allow extra time only for the multiplayer ping-backed rows.
                context.waitTicks(entry.getKey().equals("multiplayer") ? 20 : 3);
                context.takeScreenshot(entry.getKey() + "-" + combo[0] + "x" + combo[1] + "-gui" + scale);
            }
        }
        // Enable the HUD elements at the most common setup.
        context.getInput().resizeWindow(1280, 720);
        context.runOnClient(mc -> {
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
            var cfg = dev.mapleclient.core.config.MapleConfig.get(mc.gameDirectory.toPath());
            cfg.put("enabled.armor_status", "true");
        });
        context.waitTicks(5);
        verifyTitleNavigation(context);
        verifyDashboardPath(context);
        // Non-default options, to prove the settings change what is drawn: armor as percentages, side by side, no background.
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.core.config.MapleConfig.get(mc.gameDirectory.toPath());
            var armor = dev.mapleclient.core.module.ModRegistry.find("armor_status").orElseThrow();
            for (var st : armor.settings()) {
                String v = switch (st.key()) { case "display" -> "Percentage"; case "layout" -> "Horizontal"; case "background" -> "false"; case "shadow" -> "true"; case "scale" -> "130"; default -> st.defaultValue(); };
                dev.mapleclient.core.settings.ModSettings.set(cfg, "armor_status", st, v);
            }
            var keys = dev.mapleclient.core.module.ModRegistry.find("keystrokes").orElseThrow();
            for (var st : keys.settings()) {
                String v = switch (st.key()) { case "mouse" -> "false"; case "background" -> "false"; default -> st.defaultValue(); };
                dev.mapleclient.core.settings.ModSettings.set(cfg, "keystrokes", st, v);
            }
        });
        for (String id : new String[] {"armor_status", "keystrokes"}) {
            context.setScreen(() -> new dev.mapleclient.client.ModSettingsScreen(null, dev.mapleclient.core.module.ModRegistry.find(id).orElseThrow()));
            context.waitTicks(4);
            context.takeScreenshot("settings-" + id + "-custom-1280x720-gui2");
        }
        context.setScreen(() -> new HudEditorScreen(null, "armor_status"));
        context.waitTicks(4);
        context.takeScreenshot("hud-editor-custom-1280x720-gui2");
        // Real profile round trip: save two setups, switch between them, share one as a code and import it again.
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.core.config.MapleConfig.get(mc.gameDirectory.toPath());
            var profiles = new dev.mapleclient.core.profile.Profiles(mc.gameDirectory.toPath());
            var fps = dev.mapleclient.core.module.ModRegistry.find("fps").orElseThrow();
            var scale = fps.settings().stream().filter(st -> st.key().equals("scale")).findFirst().orElseThrow();
            try {
                dev.mapleclient.core.settings.ModSettings.set(cfg, "fps", scale, "150");
                fps.setEnabled(cfg, true);
                profiles.create("PvP");
                dev.mapleclient.core.settings.ModSettings.set(cfg, "fps", scale, "80");
                fps.setEnabled(cfg, false);
                profiles.create("Casual");
                profiles.apply("PvP");
                check("PvP restores scale", dev.mapleclient.core.settings.ModSettings.get(cfg, "fps", fps.settings(), "scale").equals("150"));
                check("PvP restores the switch", fps.enabled(cfg));
                String code = profiles.share("Casual");
                String imported = profiles.importCode(code);
                check("import is a new profile", imported.equals("Casual 2"));
                profiles.apply(imported);
                check("imported profile restores scale", dev.mapleclient.core.settings.ModSettings.get(cfg, "fps", fps.settings(), "scale").equals("80"));
                check("imported profile restores the switch", !fps.enabled(cfg));
                profiles.apply("PvP");
            } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        });
        context.setScreen(() -> new MapleMenuScreen(null).withProfileMenu());
        context.waitTicks(4);
        context.takeScreenshot("menu-profile-dropdown-1280x720-gui2");
        for (String shot : new String[] {"menu-profiles", "menu-fps"}) {
            context.setScreen(screens.get(shot));
            context.waitTicks(4);
            context.takeScreenshot(shot + "-with-profiles-1280x720-gui2");
        }
        dumpSignatures(context);
        dumpPvpSignatures(context);
        verifyArchitecture(context);
        verifyHudEditor(context, screens);
        verifyAppearance(context);
        verifyPvpModules(context);
        verifyMapleGlyph(context);
        measurePerformance(context, screens);
        verifyRustUi(context);
        context.setScreen(MapleTitleScreen::new);
        context.waitTicks(10);
        ensureServerStopped(context, null);
    }

    /** Prints the method signatures of the vanilla classes the PvP modules hook, so mixin targets are taken from the real 1.21.11 jar. */
    private static void dumpPvpSignatures(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            String[] names = {"net.minecraft.client.renderer.GameRenderer", "net.minecraft.client.renderer.ScreenEffectRenderer", "net.minecraft.client.KeyMapping",
                "net.minecraft.client.Options", "net.minecraft.client.renderer.entity.EntityRenderDispatcher", "net.minecraft.client.gui.Gui",
                "net.minecraft.client.Camera", "net.minecraft.world.effect.MobEffectInstance", "net.minecraft.client.player.LocalPlayer",
                "net.minecraft.client.renderer.debug.DebugRenderer", "net.minecraft.client.gui.components.debug.DebugScreenEntries",
                "net.minecraft.client.gui.components.debug.DebugScreenEntryList", "net.minecraft.client.Minecraft"};
            java.util.Set<String> keep = new java.util.HashSet<>(java.util.Arrays.asList("GameRenderer", "ScreenEffectRenderer", "KeyMapping", "Options", "EntityRenderDispatcher", "Gui",
                "Camera", "MobEffectInstance", "LocalPlayer", "DebugRenderer", "DebugScreenEntries", "DebugScreenEntryList", "Minecraft"));
            for (String n : names) {
                try {
                    Class<?> c = Class.forName(n);
                    System.out.println("[maple-pvp] class " + n);
                    for (var f : c.getDeclaredFields()) {
                        String fn = f.getName().toLowerCase(java.util.Locale.ROOT);
                        if (fn.contains("hitbox") || fn.contains("raw") || fn.contains("gamma") || fn.contains("particle") || fn.contains("fov") || fn.contains("sprint") || fn.contains("shift") || fn.contains("sneak") || fn.contains("crosshair") || fn.contains("debug"))
                            System.out.println("[maple-pvp]   field " + f.getType().getName() + " " + f.getName());
                    }
                    for (var me : c.getDeclaredMethods()) {
                        if (me.isSynthetic()) continue;
                        String mn = me.getName().toLowerCase(java.util.Locale.ROOT);
                        boolean all = !n.endsWith("Minecraft") && !n.endsWith("Options") && !n.endsWith("LocalPlayer");
                        if (all || mn.contains("hitbox") || mn.contains("sprint") || mn.contains("shift") || mn.contains("sneak") || mn.contains("raw") || mn.contains("particle") || mn.contains("fov") || mn.contains("effect") || mn.contains("debug"))
                            System.out.println("[maple-pvp]   method " + java.lang.reflect.Modifier.toString(me.getModifiers()) + " " + me.getReturnType().getName() + " " + me.getName() + java.util.Arrays.toString(me.getParameterTypes()));
                    }
                } catch (Throwable t) { System.out.println("[maple-pvp] missing " + n + " (" + t.getClass().getSimpleName() + ")"); }
            }
            try {
                var src = net.minecraft.client.Minecraft.class.getProtectionDomain().getCodeSource().getLocation();
                try (var zip = new java.util.zip.ZipFile(new java.io.File(src.toURI()))) {
                    zip.stream().map(e -> e.getName()).filter(e -> e.toLowerCase(java.util.Locale.ROOT).contains("hitbox") && e.endsWith(".class")).forEach(e -> System.out.println("[maple-pvp] jar class " + e));
                }
            } catch (Throwable t) { System.out.println("[maple-pvp] jar scan failed " + t); }
        });
    }

    /** The PvP modules on the real game: registered, hooks merged into the game's classes, vanilla options switched and restored, and a look at the drawing. */
    private static void verifyPvpModules(ClientGameTestContext context) {
        String[] ids = {"cps", "coordinates", "potion_effects", "crosshair", "zoom", "hit_color", "low_fire", "toggle_sprint", "raw_input", "hitboxes"};
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            for (String id : ids) {
                var m = dev.mapleclient.core.module.ModRegistry.find(id).orElseThrow(() -> new AssertionError("module not registered: " + id));
                check(id + " is a real module, not a catalogue entry", m.available());
                check(id + " starts off for a new player", !m.defaultEnabled());
            }
            check("Zoom hook is merged into GameRenderer", hasHook("net.minecraft.client.renderer.GameRenderer", "maple$zoomFov"));
            check("Low Fire hooks are merged into ScreenEffectRenderer", hasHook("net.minecraft.client.renderer.ScreenEffectRenderer", "maple$fireDown") && hasHook("net.minecraft.client.renderer.ScreenEffectRenderer", "maple$fireBack"));
            check("Custom Crosshair hook is merged into Gui", hasHook("net.minecraft.client.gui.Gui", "maple$customCrosshair"));
            check("Custom Crosshair native-sprite hook is merged into Gui", hasHook("net.minecraft.client.gui.Gui", "maple$nativeCrosshair"));
            check("HUD overlay hook is merged into Gui", hasHook("net.minecraft.client.gui.Gui", "maple$renderHud"));
            check("Lifecycle hooks are merged into Minecraft", hasHook("net.minecraft.client.Minecraft", "maple$onTick") && hasHook("net.minecraft.client.Minecraft", "maple$onStop") && hasHook("net.minecraft.client.Minecraft", "maple$replaceTitleScreen"));
            check("Pause screen hooks are merged into PauseScreen", hasHook("net.minecraft.client.gui.screens.PauseScreen", "maple$onPauseInit") && hasHook("net.minecraft.client.gui.screens.PauseScreen", "maple$onPauseBeforeRender") && hasHook("net.minecraft.client.gui.screens.PauseScreen", "maple$onPauseAfterRender"));
            check("Options key mapping hook is merged into Options", hasHook("net.minecraft.client.Options", "maple$appendKeyMappings"));
            check("Options implements MapleOptionsAccess", dev.mapleclient.client.runtime.MapleOptionsAccess.class.isAssignableFrom(net.minecraft.client.Options.class));
            check("Client brand hook is merged into ClientBrandRetriever", hasHook("net.minecraft.client.ClientBrandRetriever", "maple$clientBrandName"));
            check("the star, banner and flag are merged into the rows of the server list", hasHook("net.minecraft.client.gui.screens.multiplayer.ServerSelectionList$OnlineServerEntry", "maple$name"));
            check("RuntimeEnvironment identifies Fabric and MC version", dev.mapleclient.core.runtime.RuntimeEnvironment.isFabric() && !"?".equals(dev.mapleclient.core.runtime.RuntimeEnvironment.minecraftVersion()));
            check("ClientBrandRetriever includes ,fabric suffix", net.minecraft.client.ClientBrandRetriever.getClientModName().endsWith(",fabric"));
            check("Maple tick hook has executed", dev.mapleclient.core.runtime.HookRegistry.hasRun(dev.mapleclient.core.runtime.HookId.TICK));
            java.util.Set<String> seenKeys = new java.util.HashSet<>();
            int duplicateKeys = 0;
            for (var km : mc.options.keyMappings) {
                if (km != null && !seenKeys.add(km.getName())) duplicateKeys++;
            }
            check("Options.keyMappings contains Maple open_gui, zoom, and toggle.fps with zero duplicates",
                duplicateKeys == 0 && seenKeys.contains("key.maple.open_gui") && seenKeys.contains("key.maple.zoom") && seenKeys.contains("key.maple.toggle.fps"));
            Screen prevScreen = mc.screen;
            try {
                var pause = new net.minecraft.client.gui.screens.PauseScreen(true);
                // The title-screen GameTest has no LocalPlayer. Minecraft's 1.21.11 PauseScreen.init
                // dereferences player.connection before rendering, so exercise Maple's registered hook
                // directly here; the production Mixin still runs from PauseScreen.init in a world.
                var pauseWidgets = new java.util.ArrayList<net.minecraft.client.gui.components.AbstractWidget>();
                dev.mapleclient.client.runtime.MapleHooks.onScreenInit(pause, pauseWidgets::add);
                boolean hasMaplePauseBtn = pauseWidgets.stream().anyMatch(c ->
                    c instanceof net.minecraft.client.gui.components.AbstractWidget w && w.getMessage().getString().equals("Wardrobe"));
                check("PauseScreenMixin attaches Maple's bar onto PauseScreen", hasMaplePauseBtn);
                mc.setScreen(new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(pause, mc.options));
                check("KeyBindsScreen opens cleanly with Maple custom key categories", mc.screen instanceof net.minecraft.client.gui.screens.options.controls.KeyBindsScreen);
            } finally {
                mc.setScreen(prevScreen);
            }
            check("Custom Crosshair starts on the game's own (Native) shape", dev.mapleclient.core.pvp.CrosshairMod.isNative(cfg));
            check("the game has a hitbox display Maple can drive", dev.mapleclient.client.mod.PvpHooks.hitboxesShown(mc) != null);
            check("hitboxes start hidden", Boolean.FALSE.equals(dev.mapleclient.client.mod.PvpHooks.hitboxesShown(mc)));
            for (String id : new String[] {"toggle_sprint", "raw_input", "hitboxes"}) dev.mapleclient.core.module.ModRegistry.find(id).orElseThrow().setEnabled(cfg, true);
        });
        context.waitTicks(4);
        boolean[] before = new boolean[1];
        context.runOnClient(mc -> {
            check("Toggle Sprint switches the game's own toggle-sprint option on", mc.options.toggleSprint().get());
            check("Raw Mouse Input switches the game's raw input option on", mc.options.rawMouseInput().get());
            check("Hitboxes turns the game's hitbox display on", Boolean.TRUE.equals(dev.mapleclient.client.mod.PvpHooks.hitboxesShown(mc)));
            check("Toggle Sneak stays the player's own choice by default", !mc.options.toggleCrouch().get());
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            for (String id : new String[] {"toggle_sprint", "raw_input", "hitboxes"}) dev.mapleclient.core.module.ModRegistry.find(id).orElseThrow().setEnabled(cfg, false);
        });
        context.waitTicks(4);
        context.runOnClient(mc -> {
            check("switching Toggle Sprint off puts the player's own value back", !mc.options.toggleSprint().get());
            check("switching Hitboxes off hides them again", Boolean.FALSE.equals(dev.mapleclient.client.mod.PvpHooks.hitboxesShown(mc)));
        });

        // Hit Color repaints the game's own hit-flash texture; Zoom narrows the field of view the game's renderer reports.
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            var hit = dev.mapleclient.client.mod.PvpHooks.HIT_COLOR;
            dev.mapleclient.core.settings.ModSettings.set(cfg, "hit_color", dev.mapleclient.core.settings.ModSettings.find(hit.settings(), "color"), "Blue");
            dev.mapleclient.core.settings.ModSettings.set(cfg, "hit_color", dev.mapleclient.core.settings.ModSettings.find(hit.settings(), "strength"), "100");
            hit.setEnabled(cfg, true);
        });
        context.waitTicks(4);
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            int px = dev.mapleclient.client.mod.PvpHooks.hitFlashPixel(mc);
            check("Hit Color paints the game's hit flash (read back 0x" + Integer.toHexString(px) + ")", px == 0x015AA9FF);
            dev.mapleclient.client.mod.PvpHooks.HIT_COLOR.setEnabled(cfg, false);
        });
        context.waitTicks(4);
        context.runOnClient(mc -> {
            int px = dev.mapleclient.client.mod.PvpHooks.hitFlashPixel(mc);
            check("switching Hit Color off puts the game's own flash back (read back 0x" + Integer.toHexString(px) + ")", px == dev.mapleclient.core.pvp.HitColorMod.vanillaArgb());
            dev.mapleclient.core.settings.ModSettings.reset(dev.mapleclient.client.mod.ClientModContext.INSTANCE.config(), "hit_color", dev.mapleclient.client.mod.PvpHooks.HIT_COLOR.settings());
        });
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            float plain = gameFov(mc);
            var zoom = dev.mapleclient.client.mod.PvpHooks.ZOOM;
            dev.mapleclient.core.settings.ModSettings.set(cfg, "zoom", dev.mapleclient.core.settings.ModSettings.find(zoom.settings(), "smooth"), "false");
            zoom.setEnabled(cfg, true);
            float released = gameFov(mc);
            float hookReleased = dev.mapleclient.client.mod.PvpHooks.applyZoom(70f);
            dev.mapleclient.client.mod.PvpHooks.testHoldZoom = true;
            float zoomed = gameFov(mc);
            float hookZoomed = dev.mapleclient.client.mod.PvpHooks.applyZoom(70f);
            dev.mapleclient.client.mod.PvpHooks.testHoldZoom = false;
            zoom.setEnabled(cfg, false);
            dev.mapleclient.core.settings.ModSettings.reset(cfg, "zoom", zoom.settings());
            check("the Zoom hook leaves the field of view alone with the key up (" + hookReleased + ")", Math.abs(hookReleased - 70f) < 0.01f);
            check("the Zoom hook narrows 70 to 21 degrees with the key held (" + hookZoomed + ")", Math.abs(hookZoomed - 21f) < 0.05f);
            if (plain > 1f) {
                check("Zoom with the key up leaves the game's field of view alone (" + released + ")", Math.abs(released - plain) < 0.01f);
                check("Zoom with the key held narrows the game's field of view to 30% (" + plain + " -> " + zoomed + ")", Math.abs(zoomed - plain * 0.3f) < 0.05f);
            } else {
                System.out.println("[maple-pvp] the game's getFov reports " + plain + " outside a world, so Zoom could not be measured through the renderer here");
            }
        });

        // How the widgets and the crosshair look on the real renderer (sample values; there is no world here).
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            for (String id : new String[] {"cps", "coordinates", "potion_effects"}) dev.mapleclient.core.module.ModRegistry.find(id).orElseThrow().setEnabled(cfg, true);
        });
        context.setScreen(PvpPreview::new);
        context.waitTicks(10);
        context.takeScreenshot("pvp-widgets-crosshairs-1280x720-gui2");
        // The crosshair's own settings (with its preview), and the colour picker over them.
        context.setScreen(() -> new dev.mapleclient.client.ModSettingsScreen(null, dev.mapleclient.client.mod.PvpHooks.CROSSHAIR));
        context.waitTicks(8);
        context.takeScreenshot("crosshair-settings-1280x720-gui2");
        // Wardrobe (Default theme + 3D player skin + 3-column layout) and Social screen.
        context.setScreen(() -> new WardrobeScreen(null));
        context.waitTicks(20);
        context.takeScreenshot("wardrobe-default-1280x720-gui2");
        context.setScreen(() -> new SocialScreen(null));
        context.waitTicks(10);
        context.takeScreenshot("social-1280x720-gui2");
        // Transparent HUD + Friends HUD positioning preview (sample HUD + temporary friends source, cleanly restored).
        context.runOnClient(mc -> {
            dev.mapleclient.core.social.SocialData.setFriends(() -> java.util.List.of(
                new dev.mapleclient.core.social.FriendEntry("notniko", dev.mapleclient.core.social.FriendEntry.Presence.ONLINE, ""),
                new dev.mapleclient.core.social.FriendEntry("voidtek", dev.mapleclient.core.social.FriendEntry.Presence.IN_GAME, "Hypixel")
            ));
        });
        context.setScreen(HudPreview::new);
        context.waitTicks(10);
        context.takeScreenshot("hud-transparent-friends-1280x720-gui2");
        context.runOnClient(mc -> dev.mapleclient.core.social.SocialData.setFriends(null));
        // A choice setting opens a list that previews how each option will look (FPS format), under the top navigation bar.
        context.setScreen(() -> new MapleMenuScreen(null).withModule("fps"));
        context.waitTicks(8);
        context.runOnClient(mc -> check("the FPS format dropdown opens", ((MapleMenuScreen) mc.screen).openChoiceForTest("format")));
        context.waitTicks(8);
        context.takeScreenshot("dropdown-fps-format-1280x720-gui2");
        context.setScreen(() -> new dev.mapleclient.client.ColorPickerScreen(new dev.mapleclient.client.ModSettingsScreen(null, dev.mapleclient.client.mod.PvpHooks.CROSSHAIR),
            "Colour", "#E25303", "#FFFFFF", hex -> { }));
        context.waitTicks(8);
        context.takeScreenshot("color-picker-1280x720-gui2");
        context.setScreen(() -> new dev.mapleclient.client.ModSettingsScreen(null, new dev.mapleclient.core.hud.KeystrokesMod()));
        context.waitTicks(8);
        context.takeScreenshot("keystrokes-settings-1280x720-gui2");
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            for (String id : new String[] {"cps", "coordinates", "potion_effects"}) dev.mapleclient.core.module.ModRegistry.find(id).orElseThrow().setEnabled(cfg, false);
        });
    }

    /** The field of view the game's renderer computes for the main camera, or -1 when it cannot be asked. */
    private static float gameFov(net.minecraft.client.Minecraft mc) {
        try {
            for (var m : net.minecraft.client.renderer.GameRenderer.class.getDeclaredMethods()) {
                if (!m.getName().equals("getFov") || m.getParameterCount() != 3) continue;
                m.setAccessible(true);
                return (Float) m.invoke(mc.gameRenderer, mc.gameRenderer.getMainCamera(), 0f, true);
            }
        } catch (ReflectiveOperationException | RuntimeException e) { System.out.println("[maple-pvp] getFov could not be called: " + e); }
        return -1f;
    }

    /** Draws the new widgets and the four crosshair shapes with the real renderer. */
    private static final class PvpPreview extends Screen {
        PvpPreview() { super(net.minecraft.network.chat.Component.literal("pvp")); }
        @Override public void render(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float delta) {
            g.fill(0, 0, width, height, 0xFF3B7A3B);
            var ctx = dev.mapleclient.client.mod.ClientModContext.INSTANCE;
            var canvas = dev.mapleclient.client.render.McCanvas.of(g);
            int y = 10;
            for (String id : new String[] {"cps", "coordinates", "potion_effects"}) {
                var e = (dev.mapleclient.core.hud.HudElement) dev.mapleclient.core.module.ModRegistry.find(id).orElseThrow();
                e.render(canvas, 10, y, 0f, ctx);
                y += e.height() + 8;
            }
            String[] styles = {dev.mapleclient.core.pvp.CrosshairMod.CROSS, dev.mapleclient.core.pvp.CrosshairMod.DOT, dev.mapleclient.core.pvp.CrosshairMod.CIRCLE, dev.mapleclient.core.pvp.CrosshairMod.CROSS_DOT};
            for (int i = 0; i < styles.length; i++) {
                int cx = width / 2 - 90 + i * 60, cy = height / 2;
                dev.mapleclient.core.pvp.CrosshairMod.draw(canvas, cx, cy, styles[i], 5, 1, 0, 0xFFFFFFFF, false);
                g.drawCenteredString(font, styles[i], cx, cy + 22, 0xFFFFFFFF);
            }
            dev.mapleclient.client.mod.PvpHooks.drawNativePreview(g, width / 2 + 150, height / 2, 2f, 0xFFFF3B3B);
            g.drawCenteredString(font, "Native, red, 200%", width / 2 + 150, height / 2 + 22, 0xFFFFFFFF);
        }
    }

    /** Renders all active default HUD elements (including Friends HUD at BOTTOM_RIGHT and transparent HUD modules) at real screen positions. */
    private static final class HudPreview extends Screen {
        HudPreview() { super(net.minecraft.network.chat.Component.literal("hud-preview")); }
        @Override public void render(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float delta) {
            g.fillGradient(0, 0, width, height / 2, 0xFF4B7BB6, 0xFF83AEDB);
            g.fillGradient(0, height / 2, width, height, 0xFF3E6C36, 0xFF234222);
            var ctx = dev.mapleclient.client.mod.ClientModContext.INSTANCE;
            var cfg = ctx.config();
            var canvas = dev.mapleclient.client.render.McCanvas.of(g);
            for (var e : dev.mapleclient.core.hud.HudElementRegistry.all()) {
                if (e.visible(cfg)) {
                    e.render(canvas, e.x(cfg, width), e.y(cfg, height), 0f, ctx);
                }
            }
        }
    }

    /** Phase 2 integration checks on the real 1.21.11 game: Core input events, ModContext and the Core HUD model. */
    private static void verifyArchitecture(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            var ctx = dev.mapleclient.client.mod.ClientModContext.INSTANCE;
            var cfg = ctx.config();
            check("ModContext reports a GUI size", ctx.screenWidth() > 0 && ctx.screenHeight() > 0);
            check("ModContext reports fps", ctx.fps() >= 0);
            check("ModContext measures text", ctx.text().width("FPS: 000", dev.mapleclient.core.text.TextStyle.BODY) > 0);
            check("no world: not in world and no ping", !ctx.inWorld() && ctx.pingMillis() == -1);
            var input = dev.mapleclient.client.render.McInput.INSTANCE;
            check("input polling: nothing held", !input.isKeyDown(Keys.SPACE) && !input.isMouseDown(dev.mapleclient.core.input.MouseButtons.LEFT)
                && !input.isMouseDown(dev.mapleclient.core.input.MouseButtons.RIGHT) && !input.isMouseDown(dev.mapleclient.core.input.MouseButtons.MIDDLE) && input.modifiers() == 0);
            check("ClientBrandRetriever reports MapleClient without legacy brand",
                net.minecraft.client.ClientBrandRetriever.getClientModName().startsWith("MapleClient:v")
                    && !net.minecraft.client.ClientBrandRetriever.getClientModName().contains("Lunar"));
            check("Friends HUD element is registered and available",
                dev.mapleclient.core.hud.HudElementRegistry.find("friends")
                    .map(e -> ((dev.mapleclient.core.module.MapleMod) e).available())
                    .orElse(false));
            var friendsHud = dev.mapleclient.core.hud.HudElementRegistry.find("friends").orElseThrow();
            var armorHud = dev.mapleclient.core.hud.HudElementRegistry.find("armor_status").orElseThrow();
            check("Friends HUD sits at bottom-right cleanly without overlapping ArmorStatus",
                friendsHud.x(cfg, 640) >= 420 && friendsHud.y(cfg, 360) >= 200
                    && (friendsHud.y(cfg, 360) >= armorHud.y(cfg, 360) + armorHud.height()
                        || armorHud.y(cfg, 360) >= friendsHud.y(cfg, 360) + friendsHud.height()
                        || friendsHud.x(cfg, 640) >= armorHud.x(cfg, 640) + armorHud.width()
                        || armorHud.x(cfg, 640) >= friendsHud.x(cfg, 640) + friendsHud.width()));
            var fps = dev.mapleclient.core.hud.HudElementRegistry.find("fps").orElseThrow();
            fps.setPosition(cfg, 100, 60, ctx.screenWidth(), ctx.screenHeight());
            dev.mapleclient.core.hud.HudLayout.remove(fps, cfg);
            check("removed widget leaves the active list", !dev.mapleclient.core.hud.HudLayout.isActive(fps, cfg)
                && dev.mapleclient.core.hud.HudLayout.removed(dev.mapleclient.core.hud.HudElementRegistry.all(), cfg).contains(fps));
            dev.mapleclient.core.hud.HudLayout.restore(fps, cfg);
            check("restored widget is back where it was", dev.mapleclient.core.hud.HudLayout.isActive(fps, cfg)
                && fps.x(cfg, ctx.screenWidth()) == 100 && fps.y(cfg, ctx.screenHeight()) == 60);
            var drag = new dev.mapleclient.core.hud.HudDrag();
            drag.begin(fps, cfg, ctx.screenWidth(), ctx.screenHeight(), 105, 63);
            drag.update(cfg, ctx.screenWidth(), ctx.screenHeight(), 205, 93);
            drag.end();
            check("dragging moves and persists the widget", fps.x(cfg, ctx.screenWidth()) == 200 && fps.y(cfg, ctx.screenHeight()) == 90);
            dev.mapleclient.core.hud.HudLayout.resetPosition(fps, cfg, ctx.screenWidth(), ctx.screenHeight());
        });
        // Real key events through a Maple screen must reach the Core input model.
        final int[] pressed = {0};
        final dev.mapleclient.core.input.InputAdapter counter = new dev.mapleclient.core.input.InputAdapter() {
            @Override public void onKeyPressed(int key, int modifiers) { if (key == Keys.DOWN) pressed[0]++; }
        };
        context.runOnClient(mc -> dev.mapleclient.client.render.McInput.INSTANCE.events().addListener(counter));
        context.setScreen(() -> new MapleMenuScreen(null));
        context.waitTicks(10);
        context.getInput().pressKey(Keys.DOWN);
        context.waitTicks(5);
        context.runOnClient(mc -> {
            dev.mapleclient.client.render.McInput.INSTANCE.events().removeListener(counter);
            check("a real key press reaches the Core input listeners", pressed[0] >= 1);
        });
    }

    /**
     * Logs the real method signatures of the 1.21.11 classes the Maple glyph hooks into, as "[maple-dump]" lines. The hooks are written
     * against these names; this keeps them checkable on every run instead of guessed.
     */
    private static void dumpSignatures(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            String[] names = {"net.minecraft.client.gui.components.PlayerTabOverlay", "net.minecraft.client.renderer.entity.EntityRenderer",
                "net.minecraft.client.renderer.entity.player.AvatarRenderer", "net.minecraft.client.renderer.entity.player.PlayerRenderer",
                "net.minecraft.client.renderer.entity.LivingEntityRenderer", "net.minecraft.client.renderer.entity.state.EntityRenderState",
                "net.minecraft.client.renderer.entity.state.AvatarRenderState", "net.minecraft.client.renderer.entity.state.PlayerRenderState",
                "net.minecraft.client.multiplayer.PlayerInfo", "com.mojang.authlib.GameProfile", "net.minecraft.client.player.RemotePlayer",
                "net.minecraft.client.multiplayer.ClientLevel"};
            for (String n : names) {
                try {
                    Class<?> c = Class.forName(n);
                    System.out.println("[maple-dump] class " + n + " extends " + c.getSuperclass().getName());
                    for (var f : c.getDeclaredFields()) if (n.contains("State")) System.out.println("[maple-dump]   field " + f.getType().getName() + " " + f.getName());
                    for (var ctor : c.getDeclaredConstructors()) System.out.println("[maple-dump]   ctor " + java.util.Arrays.toString(ctor.getParameterTypes()));
                    for (var me : c.getDeclaredMethods()) {
                        String name = me.getName().toLowerCase(java.util.Locale.ROOT);
                        if (name.contains("name") || name.equals("id") || name.contains("profile") || name.contains("addentity") || name.contains("addplayer") || name.contains("display") || name.contains("extract") || name.contains("tag") || name.contains("render") && n.endsWith("TabOverlay"))
                            System.out.println("[maple-dump]   method " + me.getReturnType().getName() + " " + me.getName() + java.util.Arrays.toString(me.getParameterTypes()));
                    }
                } catch (Throwable t) { System.out.println("[maple-dump] missing " + n + " (" + t.getClass().getSimpleName() + ")"); }
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static <T> T onEditor(ClientGameTestContext context, java.util.function.Function<HudEditorScreen, T> fn) {
        Object[] out = new Object[1];
        context.runOnClient(mc -> out[0] = fn.apply((HudEditorScreen) mc.screen));
        return (T) out[0];
    }

    /** Moves the real cursor to a GUI-unit point and presses a real mouse button there (0 = left, 1 = right). */
    private static void clickGui(ClientGameTestContext context, int[] gui, int button) {
        moveGui(context, gui);
        context.getInput().pressMouse(button);
        context.waitTick();
    }

    private static void verifyTitleNavigation(ClientGameTestContext context) {
        context.setScreen(MapleTitleScreen::new);
        context.waitTicks(4);
        int[] hoverCentre = new int[2];
        context.runOnClient(mc -> {
            var button = mc.screen.children().stream()
                .filter(c -> c instanceof net.minecraft.client.gui.components.AbstractWidget w
                    && w.getMessage().getString().equals("Singleplayer"))
                .map(c -> (net.minecraft.client.gui.components.AbstractWidget) c).findFirst().orElseThrow();
            hoverCentre[0] = button.getX() + button.getWidth() / 2;
            hoverCentre[1] = button.getY() + button.getHeight() / 2;
        });
        moveGui(context, hoverCentre);
        context.waitTicks(12);
        context.takeScreenshot("component-button-hover-title-1280x720-gui2");
        context.getInput().pressKey(Keys.TAB);
        context.waitTick();
        context.runOnClient(mc -> check("title supports keyboard focus", mc.screen.getFocused() != null));
        for (String label : new String[] {"Cosmetics", "Multiplayer"}) {
            int[] centre = new int[2];
            context.runOnClient(mc -> {
                var button = mc.screen.children().stream()
                    .filter(c -> c instanceof net.minecraft.client.gui.components.AbstractWidget w
                        && w.getMessage().getString().equals(label))
                    .map(c -> (net.minecraft.client.gui.components.AbstractWidget) c).findFirst().orElseThrow();
                centre[0] = button.getX() + button.getWidth() / 2;
                centre[1] = button.getY() + button.getHeight() / 2;
            });
            clickGui(context, centre, 0);
            context.waitTicks(3);
            context.runOnClient(mc -> check("title opens " + label,
                label.equals("Cosmetics") ? mc.screen instanceof WardrobeScreen
                    : mc.screen instanceof JoinMultiplayerScreen));
            if (label.equals("Cosmetics")) {
                for (String themeAction : new String[] {"Themes", "Close"}) {
                    int[] point = new int[2];
                    context.runOnClient(mc -> {
                        var button = mc.screen.children().stream()
                            .filter(c -> c instanceof net.minecraft.client.gui.components.AbstractWidget w
                                && w.getMessage().getString().equals(themeAction))
                            .map(c -> (net.minecraft.client.gui.components.AbstractWidget) c).findFirst().orElseThrow();
                        point[0] = button.getX() + button.getWidth() / 2;
                        point[1] = button.getY() + button.getHeight() / 2;
                    });
                    clickGui(context, point, 0);
                    context.waitTicks(2);
                }
            }
            context.getInput().pressKey(Keys.ESCAPE);
            context.waitTicks(3);
            context.runOnClient(mc -> check("return to title after " + label, mc.screen instanceof MapleTitleScreen));
        }
    }

    private static void verifyDashboardPath(ClientGameTestContext context) {
        boolean nativeAvailable = MapleUiNative.available();
        String expectedPath = System.getProperty("maple.ui.test.path", "any");
        if ("native".equals(expectedPath)) check("the production dashboard test has the native library enabled", nativeAvailable);
        if ("fallback".equals(expectedPath)) check("the production dashboard test has the Java fallback enabled", !nativeAvailable);
        System.out.println("[maple-dashboard] integration path=" + (nativeAvailable ? "native Rust" : "Java fallback"));
        context.setScreen(() -> new MapleDashboardScreen(null));
        context.waitTicks(4);
        context.runOnClient(mc -> check("the production dashboard uses the selected rendering path",
            mc.screen instanceof MapleDashboardScreen dashboard && dashboard.usesNativeUi() == nativeAvailable));
        context.takeScreenshot("maple-dashboard-" + (nativeAvailable ? "rust" : "java-fallback") + "-1280x720-gui2");
        if (nativeAvailable) {
            // The Rust dashboard owns its body focus order, so the first Tab focuses its primary action.
            context.getInput().pressKey(Keys.TAB);
            context.waitTick();
        } else {
            // Java's shared header participates in vanilla focus traversal. Walk the actual widget order
            // until the dashboard's primary action is focused instead of assuming it is the first target.
            int[] bounds = new int[4];
            context.runOnClient(mc -> {
                if (mc.screen instanceof MapleDashboardScreen dashboard) {
                    int[] action = dashboard.primaryActionBounds();
                    System.arraycopy(action, 0, bounds, 0, action.length);
                }
            });
            boolean[] focused = {false};
            for (int i = 0; i < 32 && !focused[0]; i++) {
                context.getInput().pressKey(Keys.TAB);
                context.waitTick();
                context.runOnClient(mc -> focused[0] = mc.screen.children().stream()
                    .filter(c -> c instanceof net.minecraft.client.gui.components.AbstractWidget widget
                        && widget.getX() == bounds[0] && widget.getY() == bounds[1]
                        && widget.getWidth() == bounds[2] && widget.getHeight() == bounds[3])
                    .anyMatch(c -> mc.screen.getFocused() == c));
            }
            check("Java fallback keyboard traversal reaches the dashboard primary action", focused[0]);
        }
        // Java's vanilla widget traversal can pass several header targets before reaching the hero.
        // Let the shared focus transitions settle so the comparison captures one stable focus state.
        context.waitTicks(10);
        context.takeScreenshot("maple-dashboard-" + (nativeAvailable ? "rust" : "java-fallback") + "-keyboard-focus-1280x720-gui2");
        context.getInput().pressKey(Keys.ENTER);
        context.waitTicks(3);
        context.runOnClient(mc -> check("keyboard activation opens multiplayer in either dashboard path",
            mc.screen instanceof JoinMultiplayerScreen));
        context.setScreen(() -> new MapleDashboardScreen(null));
        context.waitTicks(3);
        context.runOnClient(mc -> check("reopening the production dashboard keeps the selected rendering path",
            mc.screen instanceof MapleDashboardScreen dashboard && dashboard.usesNativeUi() == nativeAvailable));
        int[] heroCentre = new int[2];
        context.runOnClient(mc -> {
            if (mc.screen instanceof MapleDashboardScreen dashboard) {
                int[] bounds = dashboard.primaryActionBounds();
                heroCentre[0] = bounds[0] + bounds[2] / 2;
                heroCentre[1] = bounds[1] + bounds[3] / 2;
            }
            check("the shared dashboard primary action is present", heroCentre[0] > 0 && heroCentre[1] > 0);
        });
        moveGui(context, heroCentre);
        context.takeScreenshot("maple-dashboard-" + (nativeAvailable ? "rust" : "java-fallback") + "-hero-hover-1280x720-gui2");
        clickGui(context, heroCentre, 0);
        context.getInput().releaseMouse(0);
        context.waitTicks(3);
        context.runOnClient(mc -> check("the Minecraft mouse click activates the dashboard primary action",
            mc.screen instanceof JoinMultiplayerScreen));
        context.getInput().pressKey(Keys.ESCAPE);
        context.waitTicks(3);
        context.runOnClient(mc -> check("Escape returns from multiplayer to the same dashboard path",
            mc.screen instanceof MapleDashboardScreen dashboard && dashboard.usesNativeUi() == nativeAvailable));

        Class<?>[] destinations = {context.computeOnClient(mc -> MapleMenus.mods(null).getClass()), WardrobeScreen.class, SocialScreen.class, HudEditorScreen.class};
        String[] actionNames = {"settings", "wardrobe", "friends", "hud"};
        for (int i = 0; i < destinations.length; i++) {
            int[] bounds = new int[4];
            int actionIndex = i;
            context.runOnClient(mc -> {
                if (mc.screen instanceof MapleDashboardScreen dashboard) {
                    int[] action = dashboard.quickActionBounds(actionIndex);
                    System.arraycopy(action, 0, bounds, 0, action.length);
                }
            });
            check("dashboard quick action has visible bounds: " + actionNames[i], bounds[2] > 0 && bounds[3] > 0);
            int[] centre = {bounds[0] + bounds[2] / 2, bounds[1] + bounds[3] / 2};
            moveGui(context, centre);
            context.takeScreenshot("maple-dashboard-" + (nativeAvailable ? "rust" : "java-fallback")
                + "-quick-" + actionNames[i] + "-hover-1280x720-gui2");
            clickGui(context, centre, 0);
            context.waitTicks(3);
            Class<?> destination = destinations[i];
            context.runOnClient(mc -> check("dashboard quick action opens " + actionNames[actionIndex],
                mc.screen != null && destination.isInstance(mc.screen)));
            context.getInput().pressKey(Keys.ESCAPE);
            context.waitTicks(3);
            context.runOnClient(mc -> check("Escape returns from " + actionNames[actionIndex] + " to the dashboard",
                mc.screen instanceof MapleDashboardScreen dashboard && dashboard.usesNativeUi() == nativeAvailable));
        }
        verifyFeaturedServer(context, nativeAvailable ? "rust" : "java-fallback");
    }

    /** A click on a featured server reaches that server, here one that only listens. */
    private static void verifyFeaturedServer(ClientGameTestContext context, String path) {
        String before = context.computeOnClient(mc -> {
            var cache = mc.gameDirectory.toPath().resolve("config/maple-client/dashboard-cache.json");
            try { return java.nio.file.Files.exists(cache) ? java.nio.file.Files.readString(cache) : null; } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        });
        try (var server = new java.net.ServerSocket(0, 5, java.net.InetAddress.getLoopbackAddress())) {
            server.setSoTimeout(20_000);
            var reached = java.util.concurrent.CompletableFuture.supplyAsync(() -> { try (var player = server.accept()) { return true; } catch (java.io.IOException e) { return false; } });
            useDashboard(context, FIXTURE.replace("127.0.0.1:25597", "127.0.0.1:" + server.getLocalPort()));
            context.setScreen(() -> new MapleDashboardScreen(null));
            context.waitTicks(4);
            clickGui(context, context.computeOnClient(mc -> {
                var card = ((MapleDashboardScreen) mc.screen).layoutSnapshot().featuredCards().get(1);
                int[] first = ((MapleDashboardScreen) mc.screen).quickActionBounds(0);
                var action = ((MapleDashboardScreen) mc.screen).layoutSnapshot().cards().get(0);
                return new int[] {first[0] - action.x() + card.x() + card.width() / 2, first[1] - action.y() + card.y() + card.height() / 2};
            }), 0);
            for (int i = 0; i < 400 && !reached.isDone(); i++) context.waitTicks(1);
            check("a featured server is joined by its card", reached.getNow(false));
            context.waitFor(mc -> mc.screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen, 400);
            context.takeScreenshot("maple-dashboard-" + path + "-featured-server-refused");
            context.runOnClient(mc -> mc.screen.children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.Button).map(c -> (net.minecraft.client.gui.components.Button) c)
                .reduce((a, b) -> b).orElseThrow().onPress(new net.minecraft.client.input.KeyEvent(Keys.ENTER, 0, 0)));
            context.waitTicks(3);
            check("after a refusal the button leads to the server list", context.computeOnClient(mc -> mc.screen instanceof JoinMultiplayerScreen));
            context.runOnClient(mc -> mc.screen.onClose());
            check("and from there back to the Dashboard", context.computeOnClient(mc -> mc.screen instanceof MapleDashboardScreen));
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        useDashboard(context, before);
        context.setScreen(() -> new MapleDashboardScreen(null));
        context.waitTicks(3);
    }

    private static void moveGui(ClientGameTestContext context, int[] gui) {
        double[] px = new double[2];
        context.runOnClient(mc -> { double scale = mc.getWindow().getGuiScale(); px[0] = gui[0] * scale; px[1] = gui[1] * scale; });
        context.getInput().setCursorPos(px[0], px[1]);
        context.waitTick();
    }

    private static boolean hideGui(ClientGameTestContext context) {
        boolean[] out = new boolean[1];
        context.runOnClient(mc -> out[0] = mc.options.hideGui);
        return out[0];
    }

    /**
     * Redesign checks on the real game, driven with real mouse and keyboard input: the editor hides the vanilla HUD, the right-click menu
     * disables, enables and removes a widget, the Widgets list restores it where it was, Customize changes and resets options, dragging
     * moves and persists, Mods opens the Click GUI and Esc returns to the same editor, and Done restores the vanilla HUD.
     */
    private static void verifyHudEditor(ClientGameTestContext context, Map<String, Supplier<Screen>> screens) {
        String expectedPath = System.getProperty("maple.ui.test.path", "any");
        boolean nativeAvailable = MapleUiNative.available();
        if ("native".equals(expectedPath)) check("the HUD migration is running through native Maple-UI", nativeAvailable);
        if ("fallback".equals(expectedPath)) check("the HUD migration is running through the Java fallback", !nativeAvailable);
        System.out.println("[maple-hud] integration path=" + (nativeAvailable ? "native Rust" : "Java fallback"));
        context.runOnClient(mc -> {
            var ctx = dev.mapleclient.client.mod.ClientModContext.INSTANCE;
            var cfg = ctx.config();
            var fps = dev.mapleclient.core.hud.HudElementRegistry.find("fps").orElseThrow();
            check("FPS format defaults to the Maple style (FPS : 144)", dev.mapleclient.core.settings.ModSettings.get(cfg, "fps", ((dev.mapleclient.core.module.MapleMod) fps).settings(), "format").equals("Maple"));
            for (var e : dev.mapleclient.core.hud.HudElementRegistry.all()) dev.mapleclient.core.hud.HudLayout.restore(e, cfg);
            fps.setPosition(cfg, 520, 200, ctx.screenWidth(), ctx.screenHeight());
        });
        boolean hiddenBefore = hideGui(context);
        context.setScreen(screens.get("hud-editor-fps"));
        context.waitTicks(15);
        check("the editor hides the vanilla HUD", hideGui(context));
        context.takeScreenshot("hud-editor-fps-1280x720-gui2");
        context.getInput().pressKey(Keys.RIGHT);
        context.getInput().pressKey(Keys.DOWN);
        context.waitTicks(5);
        context.runOnClient(mc -> {
            var ctx = dev.mapleclient.client.mod.ClientModContext.INSTANCE;
            var fps = dev.mapleclient.core.hud.HudElementRegistry.find("fps").orElseThrow();
            check("arrow keys nudge the selected widget by one unit", fps.x(ctx.config(), ctx.screenWidth()) == 521 && fps.y(ctx.config(), ctx.screenHeight()) == 201);
            fps.setPosition(ctx.config(), 520, 200, ctx.screenWidth(), ctx.screenHeight());
        });

        // Right-click -> compact menu.
        clickGui(context, onEditor(context, e -> e.widgetCentre("fps")), 1);
        context.waitTicks(3);
        check("right-click opens the context menu", onEditor(context, HudEditorScreen::openPopup).equals("MENU"));
        check("the menu offers Disable, Remove and Customize", onEditor(context, HudEditorScreen::menuLabels).equals(java.util.List.of("Disable widget", "Remove widget", "Customize")));
        context.takeScreenshot("hud-editor-context-menu-1280x720-gui2");

        // Disable: stays configured and in the layout, off the HUD.
        clickGui(context, onEditor(context, e -> e.menuRowCentre(0)), 0);
        context.waitTicks(3);
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            var fps = dev.mapleclient.core.hud.HudElementRegistry.find("fps").orElseThrow();
            check("Disable switches the widget off but keeps it in the layout", dev.mapleclient.core.hud.HudLayout.isDisabled(fps, cfg) && !dev.mapleclient.core.hud.HudLayout.isActive(fps, cfg));
        });
        context.takeScreenshot("hud-editor-disabled-1280x720-gui2");

        // Enable it again from the same menu.
        clickGui(context, onEditor(context, e -> e.widgetCentre("fps")), 1);
        check("a disabled widget offers Enable", onEditor(context, HudEditorScreen::menuLabels).get(0).equals("Enable widget"));
        clickGui(context, onEditor(context, e -> e.menuRowCentre(0)), 0);
        context.waitTicks(3);
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            check("Enable puts it back on the HUD", dev.mapleclient.core.hud.HudLayout.isActive(dev.mapleclient.core.hud.HudElementRegistry.find("fps").orElseThrow(), cfg));
        });

        // Remove: leaves the layout.
        clickGui(context, onEditor(context, e -> e.widgetCentre("fps")), 1);
        clickGui(context, onEditor(context, e -> e.menuRowCentre(1)), 0);
        context.waitTicks(3);
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            var fps = dev.mapleclient.core.hud.HudElementRegistry.find("fps").orElseThrow();
            check("Remove takes the widget out of the layout", dev.mapleclient.core.hud.HudLayout.isRemoved(fps, cfg) && !dev.mapleclient.core.hud.HudLayout.isPresent(fps, cfg));
        });
        context.takeScreenshot("hud-editor-removed-1280x720-gui2");

        // Restore from the Widgets list, back where it was.
        clickGui(context, onEditor(context, e -> e.clusterButtonCentre(1)), 0);
        context.waitTicks(3);
        check("Widgets opens the list", onEditor(context, HudEditorScreen::openPopup).equals("LIST"));
        context.takeScreenshot("hud-editor-widgets-list-1280x720-gui2");
        int fpsIndex = dev.mapleclient.core.hud.HudElementRegistry.all().indexOf(dev.mapleclient.core.hud.HudElementRegistry.find("fps").orElseThrow());
        clickGui(context, onEditor(context, e -> e.listChipCentre(fpsIndex)), 0);
        context.waitTicks(3);
        context.runOnClient(mc -> {
            var ctx = dev.mapleclient.client.mod.ClientModContext.INSTANCE;
            var fps = dev.mapleclient.core.hud.HudElementRegistry.find("fps").orElseThrow();
            check("the list restores a removed widget where it was", dev.mapleclient.core.hud.HudLayout.isActive(fps, ctx.config())
                && fps.x(ctx.config(), ctx.screenWidth()) == 520 && fps.y(ctx.config(), ctx.screenHeight()) == 200);
        });
        context.getInput().pressKey(Keys.ESCAPE);
        context.waitTicks(2);
        check("Esc closes the list before leaving the editor", onEditor(context, HudEditorScreen::openPopup).equals("NONE"));

        // Customize: popover with the widget's options; change, then reset with a real click.
        clickGui(context, onEditor(context, e -> e.widgetCentre("fps")), 1);
        clickGui(context, onEditor(context, e -> e.menuRowCentre(2)), 0);
        context.waitTicks(3);
        check("Customize opens the options popover", onEditor(context, HudEditorScreen::openPopup).equals("CUSTOMIZE"));
        context.takeScreenshot("hud-editor-customize-1280x720-gui2");
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            var fps = (dev.mapleclient.core.module.MapleMod) dev.mapleclient.core.hud.HudElementRegistry.find("fps").orElseThrow();
            for (var st : fps.settings()) {
                String v = switch (st.key()) { case "color" -> "#E25303"; case "labelcolor" -> "#5AA9FF"; case "background" -> "true"; case "bgcolor" -> "#14284B"; case "opacity" -> "55"; case "scale" -> "130"; default -> st.defaultValue(); };
                dev.mapleclient.core.settings.ModSettings.set(cfg, "fps", st, v);
            }
        });
        context.waitTicks(3);
        context.takeScreenshot("hud-editor-customize-styled-1280x720-gui2");
        clickGui(context, onEditor(context, e -> e.customizeChipCentre(0)), 0);
        context.waitTicks(3);
        context.takeScreenshot("hud-editor-reset-dialog-1280x720-gui2");
        clickGui(context, onEditor(context, HudEditorScreen::confirmResetButtonCentre), 0);
        context.waitTicks(3);
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            var fps = (dev.mapleclient.core.module.MapleMod) dev.mapleclient.core.hud.HudElementRegistry.find("fps").orElseThrow();
            check("Reset options restores the defaults", dev.mapleclient.core.settings.ModSettings.get(cfg, "fps", fps.settings(), "color").equals("#FFFFFF")
                && dev.mapleclient.core.settings.ModSettings.get(cfg, "fps", fps.settings(), "opacity").equals("80")
                && dev.mapleclient.core.settings.ModSettings.get(cfg, "fps", fps.settings(), "scale").equals("100"));
        });
        if (nativeAvailable) {
            int[] before = onEditor(context, e -> e.widgetBounds("fps"));
            moveGui(context, new int[] {before[0] + before[2] - 2, before[1] + before[3] - 2});
            context.getInput().holdMouse(0);
            context.waitTick();
            moveGui(context, new int[] {before[0] + before[2] + 18, before[1] + before[3] + 10});
            context.waitTicks(2);
            context.getInput().releaseMouse(0);
            context.waitTicks(3);
            context.takeScreenshot("hud-editor-resized-1280x720-gui2");
            context.runOnClient(mc -> {
                var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
                var fpsElement = dev.mapleclient.core.hud.HudElementRegistry.find("fps").orElseThrow();
                var fps = (dev.mapleclient.core.module.MapleMod) fpsElement;
                check("the native resize handle updates the live scale", dev.mapleclient.core.settings.ModSettings.number(cfg, "fps", fps.settings(), "scale") > 100);
                check("native resizing changes the live widget bounds", fpsElement.width() > before[2] && fpsElement.height() > before[3]);
                dev.mapleclient.core.settings.ModSettings.reset(cfg, "fps", fps.settings());
                fpsElement.setPosition(cfg, 520, 200, dev.mapleclient.client.mod.ClientModContext.INSTANCE.screenWidth(),
                    dev.mapleclient.client.mod.ClientModContext.INSTANCE.screenHeight());
            });
        }
        context.getInput().pressKey(Keys.ESCAPE);
        context.waitTicks(2);

        // Drag with the left button: moves and persists.
        int[] from = onEditor(context, e -> e.widgetCentre("fps"));
        moveGui(context, from);
        context.getInput().holdMouse(0);
        context.waitTick();
        moveGui(context, new int[] {from[0] + 90, from[1] + 50});
        context.waitTicks(2);
        context.takeScreenshot("hud-editor-dragging-1280x720-gui2");
        context.getInput().releaseMouse(0);
        context.waitTicks(2);
        context.runOnClient(mc -> {
            var ctx = dev.mapleclient.client.mod.ClientModContext.INSTANCE;
            var fps = dev.mapleclient.core.hud.HudElementRegistry.find("fps").orElseThrow();
            check("left-drag moves the widget and keeps the new position", fps.x(ctx.config(), ctx.screenWidth()) >= 560 && fps.y(ctx.config(), ctx.screenHeight()) >= 240);
            System.out.println("[maple-pvp] menu background blurriness option = " + mc.options.menuBackgroundBlurriness().get());
        });

        if (nativeAvailable) verifyLinksAndLooks(context);

        // Mods opens the Click GUI; Esc comes back to the very same editor with its state.
        HudEditorScreen[] editor = new HudEditorScreen[1];
        context.runOnClient(mc -> editor[0] = (HudEditorScreen) mc.screen);
        clickGui(context, onEditor(context, e -> e.clusterButtonCentre(0)), 0);
        context.waitTicks(10);
        context.runOnClient(mc -> check("the floating Mods button opens the Mods menu", MapleMenus.isMods(mc.screen)));
        context.takeScreenshot("hud-editor-to-mods-1280x720-gui2");
        context.getInput().pressKey(Keys.ESCAPE);
        context.waitTicks(10);
        context.runOnClient(mc -> check("closing Mods returns to the same editor, vanilla HUD still hidden", mc.screen == editor[0] && mc.options.hideGui));

        // Done leaves the editor and brings the vanilla HUD back.
        clickGui(context, onEditor(context, e -> e.clusterButtonCentre(2)), 0);
        context.waitTicks(5);
        check("leaving the editor restores the vanilla HUD", hideGui(context) == hiddenBefore);
        context.runOnClient(mc -> {
            var ctx = dev.mapleclient.client.mod.ClientModContext.INSTANCE;
            dev.mapleclient.core.hud.HudLayout.resetPosition(dev.mapleclient.core.hud.HudElementRegistry.find("fps").orElseThrow(), ctx.config(), ctx.screenWidth(), ctx.screenHeight());
        });
        context.setScreen(screens.get("hud-editor"));
        context.waitTicks(10);
        context.takeScreenshot("hud-editor-1280x720-gui2");
    }

    /** In the open editor: linking two widgets with the toolbar, dragging one of them, and giving one widget's look to the others. */
    private static void verifyLinksAndLooks(ClientGameTestContext context) {
        final int link = 324, customize = 320, confirm = 350, look = 337, undo = 338;
        var ctx = dev.mapleclient.client.mod.ClientModContext.INSTANCE;
        var fps = (dev.mapleclient.core.hud.HudMod) dev.mapleclient.core.hud.HudElementRegistry.find("fps").orElseThrow();
        var ping = (dev.mapleclient.core.hud.HudMod) dev.mapleclient.core.hud.HudElementRegistry.find("ping").orElseThrow();
        context.runOnClient(mc -> {
            fps.setPosition(ctx.config(), 130, 130, ctx.screenWidth(), ctx.screenHeight());
            dev.mapleclient.core.hud.HudLayout.restore(ping, ctx.config());
            ping.setPosition(ctx.config(), 130, 132 + fps.height(), ctx.screenWidth(), ctx.screenHeight());
        });
        context.setScreen(() -> new HudEditorScreen(null, "fps"));
        context.waitTicks(4);
        clickGui(context, onEditor(context, e -> e.componentCentre(link)), 0);
        context.waitTicks(12);
        context.takeScreenshot("hud-editor-linked-1280x720-gui2");
        int small = fps.height();
        int[] corner = onEditor(context, e -> new int[] {fps.x(ctx.config(), ctx.screenWidth()) + fps.width() - 1, fps.y(ctx.config(), ctx.screenHeight()) + fps.height() - 1});
        moveGui(context, corner);
        context.getInput().holdMouse(0);
        context.waitTick();
        moveGui(context, new int[] {corner[0] + 60, corner[1] + 20});
        context.waitTicks(3);
        context.takeScreenshot("hud-editor-linked-resized-1280x720-gui2");
        context.runOnClient(mc -> check("a linked widget makes room for the one that is made larger", fps.height() > small
            && ping.y(ctx.config(), ctx.screenHeight()) == fps.y(ctx.config(), ctx.screenHeight()) + fps.height() + 2));
        moveGui(context, corner);
        context.waitTicks(2);
        context.getInput().releaseMouse(0);
        context.waitTicks(2);
        context.runOnClient(mc -> check("and comes back when it is made smaller again", fps.height() == small && ping.y(ctx.config(), ctx.screenHeight()) == 132 + small));
        int[] from = onEditor(context, e -> e.widgetCentre("fps"));
        moveGui(context, from);
        context.getInput().holdMouse(0);
        context.waitTick();
        moveGui(context, new int[] {from[0] + 70, from[1] + 80});
        context.waitTicks(2);
        context.getInput().releaseMouse(0);
        context.waitTicks(2);
        context.runOnClient(mc -> {
            int x = fps.x(ctx.config(), ctx.screenWidth()), y = fps.y(ctx.config(), ctx.screenHeight());
            check("dragging a linked widget moves the other one along", x > 180 && y > 190
                && ping.x(ctx.config(), ctx.screenWidth()) == x && ping.y(ctx.config(), ctx.screenHeight()) == y + 2 + fps.height());
            dev.mapleclient.core.settings.ModSettings.set(ctx.config(), "fps", dev.mapleclient.core.settings.ModSettings.find(fps.settings(), "background"), "true");
        });

        clickGui(context, onEditor(context, e -> e.componentCentre(customize)), 0);
        context.waitTicks(4);
        clickGui(context, onEditor(context, e -> e.componentCentre(look)), 0);
        context.waitTicks(6);
        clickGui(context, onEditor(context, e -> e.componentCentre(confirm)), 0);
        context.waitTicks(10);
        context.takeScreenshot("hud-editor-look-1280x720-gui2");
        context.runOnClient(mc -> check("one widget's look is given to the others",
            dev.mapleclient.core.settings.ModSettings.bool(ctx.config(), "ping", ping.settings(), "background")));
        clickGui(context, onEditor(context, e -> e.componentCentre(undo)), 0);
        context.waitTicks(3);
        context.runOnClient(mc -> {
            check("and taken back", !dev.mapleclient.core.settings.ModSettings.bool(ctx.config(), "ping", ping.settings(), "background"));
            dev.mapleclient.core.settings.ModSettings.reset(ctx.config(), "fps", fps.settings());
        });
        context.getInput().pressKey(Keys.ESCAPE);
        context.waitTicks(2);
        clickGui(context, onEditor(context, e -> e.componentCentre(link)), 0);
        context.waitTicks(2);
        context.runOnClient(mc -> check("the same button parts them again",
            dev.mapleclient.core.hud.HudLinks.group(ping, dev.mapleclient.core.hud.HudElementRegistry.all(), ctx.config()) == 0));
    }

    /** The shared Mods screen, used with a real mouse and keyboard: pages, a switch, a key bind, a profile, the font, and what the old menu costs next to it. */
    /** The Cooldowns widget's times against the game's own cooldowns; there is no player here to have any. */
    private static void verifyCooldowns(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            var game = new net.minecraft.world.item.ItemCooldowns();
            var pearl = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ENDER_PEARL);
            var shield = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD);
            var bag = new net.minecraft.world.SimpleContainer(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE), pearl, shield, pearl.copy());
            check("ready items have no cooldown", dev.mapleclient.client.mod.ClientModContext.cooldowns(game, bag).isEmpty());
            game.addCooldown(pearl, 20);
            game.addCooldown(shield, 300);
            for (int i = 0; i < 5; i++) game.tick();
            var shown = dev.mapleclient.client.mod.ClientModContext.cooldowns(game, bag);
            check("each item on cooldown is listed once", shown.size() == 2 && shown.get(0).stack() == pearl && shown.get(1).stack() == shield);
            check("the time left matches the game: " + shown.get(0).seconds() + " and " + shown.get(1).seconds(),
                Math.abs(shown.get(0).seconds() - 0.75f) < 0.01f && Math.abs(shown.get(1).seconds() - 14.75f) < 0.05f);
            for (int i = 0; i < 14; i++) game.tick();
            check("the last tick still counts", Math.abs(dev.mapleclient.client.mod.ClientModContext.cooldowns(game, bag).get(0).seconds() - 0.05f) < 0.001f);
            game.tick();
            check("a finished cooldown disappears", dev.mapleclient.client.mod.ClientModContext.cooldowns(game, bag).size() == 1);
        });
    }

    /** Hidden words and stacked repeats in the game's own chat. */
    private static void verifyChatTools(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            var config = dev.mapleclient.core.config.MapleConfig.get(mc.gameDirectory.toPath());
            var chat = mc.gui.getChat();
            java.util.function.Consumer<String> say = text -> chat.addMessage(net.minecraft.network.chat.Component.literal(text));
            config.put("enabled.chat_tools", "true");
            config.put("mod.chat_tools.time", "Off");
            config.put("mod.chat_tools.hide", "buy gems, ");
            chat.clearMessages(true);
            String wide = "wide ".repeat(60).trim();
            say.accept("first");
            for (int i = 0; i < 3; i++) say.accept(wide);
            check("repeats become one message with a count", chatLines(chat, "allMessages").equals(java.util.List.of(wide + " (x3)", "first")));
            int lines = chatLines(chat, "trimmedMessages").size();
            say.accept(wide);
            check("a long repeated message leaves no lines behind", lines > 2 && chatLines(chat, "trimmedMessages").size() == lines);
            say.accept("BUY GEMS here");
            check("a hidden word keeps the message out", chatLines(chat, "allMessages").size() == 2);
            say.accept("second");
            say.accept(wide);
            check("a message after another one starts again", chatLines(chat, "allMessages").equals(java.util.List.of(wide, "second", wide + " (x4)", "first")));
            config.put("enabled.chat_tools", "false");
            say.accept(wide);
            check("nothing changes while Chat Tools is off", chatLines(chat, "allMessages").size() == 5);
            chat.clearMessages(true);
        });
        context.getInput().resizeWindow(1280, 720);
        context.runOnClient(mc -> {
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
            mc.setScreen(MapleMenus.options(null, "chat_tools"));
        });
        context.waitTicks(6);
        context.takeScreenshot("mods-text-option");
        context.runOnClient(mc -> {
            var config = dev.mapleclient.core.config.MapleConfig.get(mc.gameDirectory.toPath());
            for (String key : new String[] {"enabled.chat_tools", "mod.chat_tools.time", "mod.chat_tools.hide"}) config.put(key, key.startsWith("enabled") ? "false" : key.endsWith("time") ? "24-hour" : "");
        });
    }

    /** One of the chat's private lists, newest first: messages as text, or lines. */
    private static java.util.List<String> chatLines(net.minecraft.client.gui.components.ChatComponent chat, String list) {
        try {
            var field = net.minecraft.client.gui.components.ChatComponent.class.getDeclaredField(list);
            field.setAccessible(true);
            return ((java.util.List<?>) field.get(chat)).stream()
                .map(line -> line instanceof net.minecraft.client.GuiMessage message ? message.content().getString() : "line").toList();
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    private static void verifyModsScreen(ClientGameTestContext context) {
        verifyCooldowns(context);
        verifyChatTools(context);
        context.runOnClient(mc -> {
            String renderer = "net.minecraft.client.renderer.";
            check("the block outline hooks are applied", hasHook(renderer + "LevelRenderer", "maple$fillBlock")
                && hasHook(renderer + "LevelRenderer", "maple$outlineColor") && hasHook(renderer + "LevelRenderer", "maple$outlineWidth"));
            verifyFilledBlock(mc);
            check("the fog hook is applied", hasHook(renderer + "fog.FogRenderer", "maple$thinFog"));
            check("the attack hooks are applied", hasHook("net.minecraft.client.multiplayer.MultiPlayerGameMode", "maple$onAttack")
                && hasHook("net.minecraft.client.multiplayer.MultiPlayerGameMode", "maple$onStab"));
            check("the hurt camera hook is applied", hasHook(renderer + "GameRenderer", "maple$hurtTilt"));
        });
        verifyTitleAndPing(context);
        verifySaturation(context);
        verifyMotionBlur(context);
        verifySkinLayers(context);
        verifyGlint(context);
        verifyShinyPotions(context);
        verifyItemPhysics(context);
        verifyNickHider(context);
            verifyScreenshotTools(context);
            verifyPackScreen(context);
            verifyLeaveGuard(context);
            verifyServerSwitcher(context);
            verifyServerList(context);
            verifyServerDialogs(context);
            verifyFriendsPage(context);
            verifyTitleMenus(context);
            verifyTitleBackground(context);
            verifyChatSlide(context);
            verifyLessClutter(context);
            verifyBorderless(context);
            verifyTallTooltip(context);
            verifyWaypoints(context);
        context.runOnClient(mc -> {
            dev.mapleclient.core.config.MapleConfig.get(mc.gameDirectory.toPath()).put("onboarding.complete", "true");
            check("the Mods menu is the shared screen", MapleMenus.mods(null) instanceof MapleModsScreen);
        });
        for (int[] combo : new int[][] {{640, 480, 2}, {854, 480, 2}, {1920, 1080, 3}, {1280, 720, 2}}) {
            context.getInput().resizeWindow(combo[0], combo[1]);
            context.runOnClient(mc -> {
                mc.options.guiScale().set(combo[2]);
                mc.resizeDisplay();
            });
            context.setScreen(() -> MapleMenus.mods(null));
            context.waitTicks(8);
            context.takeScreenshot("mods-" + combo[0] + "x" + combo[1] + "-gui" + combo[2]);
        }
        context.getInput().setCursorPos(800, 500);
        for (int page = 1; page <= 8; page++) {
            context.getInput().scroll(-5);
            context.waitTicks(6);
            context.takeScreenshot("mods-icons-" + page);
        }
        // At this size the icons of all mods no longer fit the small texture, so it has to grow while the list scrolls.
        context.getInput().resizeWindow(1920, 1080);
        context.runOnClient(mc -> {
            mc.options.guiScale().set(4);
            mc.resizeDisplay();
        });
        context.setScreen(() -> MapleMenus.mods(null));
        context.waitTicks(8);
        context.takeScreenshot("mods-1920x1080-gui4");
        context.getInput().setCursorPos(1100, 700);
        for (int page = 1; page <= 24; page++) {
            context.getInput().scroll(-3);
            context.waitTicks(4);
            if (page % 8 == 0) context.takeScreenshot("mods-icons-gui4-" + page);
        }
        context.getInput().scroll(200);
        context.waitTicks(6);
        context.takeScreenshot("mods-icons-gui4-top");
        context.getInput().resizeWindow(1280, 720);
        context.runOnClient(mc -> {
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
        });
        context.waitTicks(4);
        context.setScreen(() -> MapleMenus.mods(null));
        context.waitTicks(8);
        var config = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
        var fps = dev.mapleclient.core.module.ModRegistry.find("fps").orElseThrow();
        boolean on = fps.enabled(config);
        // The name strip of the first card is its switch, the gear next to it opens the options.
        clickGui(context, new int[] {215, 149}, 0);
        context.waitTicks(4);
        check("clicking a card switches the mod", fps.enabled(config) != on);
        clickGui(context, new int[] {215, 149}, 0);
        context.waitTicks(4);
        check("and clicking again switches it back", fps.enabled(config) == on);
        clickGui(context, new int[] {289, 149}, 0);
        context.waitTicks(8);
        context.takeScreenshot("mods-options-1280x720-gui2");
        context.getInput().pressKey(Keys.ESCAPE);
        context.waitTicks(4);
        context.runOnClient(mc -> check("Escape goes from the options to the list", mc.screen instanceof MapleModsScreen));
        verifyAnimationsSwitch(context);
        context.setScreen(() -> MapleMenus.options(null, "fps"));
        context.waitTicks(4);
        context.getInput().pressKey(Keys.ESCAPE);
        context.waitTicks(4);
        context.runOnClient(mc -> check("Escape closes options that were opened directly", !(mc.screen instanceof MapleModsScreen)));
        context.setScreen(() -> MapleMenus.mods(null));
        context.waitTicks(6);

        clickGui(context, new int[] {70, 190}, 0);
        context.waitTicks(6);
        context.takeScreenshot("mods-keys-1280x720-gui2");
        var stopwatch = dev.mapleclient.client.runtime.MapleKeyRegistry.mappings().stream().filter(k -> k.getName().equals("key.maple.stopwatch")).findFirst().orElseThrow();
        int row = dev.mapleclient.client.runtime.MapleKeyRegistry.mappings().stream().filter(k -> !k.getName().startsWith("key.maple.toggle.")).toList().indexOf(stopwatch);
        clickGui(context, new int[] {528, 71 + 34 * row}, 0);
        context.waitTicks(4);
        context.getInput().pressKey(Keys.F);
        context.waitTicks(4);
        check("a key bind takes the next key", stopwatch.saveString().equals("key.keyboard.f"));
        context.takeScreenshot("mods-keys-changed-1280x720-gui2");
        context.runOnClient(mc -> new dev.mapleclient.client.mod.ModernKeyBinds().reset());
        check("resetting restores the default key", stopwatch.isDefault());

        context.runOnClient(mc -> mc.setScreen(MapleMenus.profiles(null)));
        context.waitTicks(8);
        context.takeScreenshot("mods-profiles-1280x720-gui2");
        for (String[] look : new String[][] {{"theme", "Default"}, {"theme", "Dark"}, {"font", "Minecraft"}, {"theme", "Liquid Glass"}}) {
            context.runOnClient(mc -> {
                var all = dev.mapleclient.core.theme.Appearance.settings();
                dev.mapleclient.core.settings.ModSettings.set(config, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.settings.ModSettings.find(all, look[0]), look[1]);
                mc.setScreen(MapleMenus.appearance(null));
            });
            context.waitTicks(8);
            context.takeScreenshot("mods-appearance-" + look[1].toLowerCase(java.util.Locale.ROOT).replace(' ', '-') + "-1280x720-gui2");
        }
        context.runOnClient(mc -> dev.mapleclient.core.settings.ModSettings.reset(config, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.theme.Appearance.settings()));
        context.getInput().resizeWindow(640, 480);
        context.runOnClient(mc -> mc.setScreen(MapleMenus.appearance(null)));
        context.waitTicks(8);
        context.takeScreenshot("mods-appearance-640x480-gui2");
        context.getInput().resizeWindow(1280, 720);
        context.waitTicks(4);

        // Right Shift closes the menu, but not while it types a capital letter.
        context.setScreen(() -> MapleMenus.mods(null));
        context.waitTicks(4);
        context.getInput().pressKey(Keys.RIGHT_SHIFT);
        context.waitTicks(4);
        context.runOnClient(mc -> check("Right Shift closes the menu", !(mc.screen instanceof MapleModsScreen)));

        var meter = dev.mapleclient.core.perf.PerfMeter.MENU;
        for (boolean shared : new boolean[] {false, true}) {
            context.setScreen(() -> shared ? MapleMenus.mods(null) : new MapleMenuScreen(null));
            context.waitTicks(20);
            context.runOnClient(mc -> { meter.clear(); dev.mapleclient.core.perf.PerfMeter.setEnabled(true); });
            context.waitTicks(60);
            context.runOnClient(mc -> System.out.println("[maple-perf] mods menu " + (shared ? "shared" : "java") + " " + meter.stats()));
        }
    }

    /**
     * Appearance page on the real game: opened from the Click GUI, every option changes the live theme (checked on the values the menus read),
     * the page is photographed in the default look and with a different theme, accent, text colour and font, and Reset appearance restores the defaults.
     */
    private static void verifyAppearance(ClientGameTestContext context) {
        context.runOnClient(mc -> dev.mapleclient.core.settings.ModSettings.reset(dev.mapleclient.client.mod.ClientModContext.INSTANCE.config(), dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.theme.Appearance.settings()));
        context.setScreen(() -> new MapleMenuScreen(null));
        context.waitTicks(10);
        context.runOnClient(mc -> ((MapleMenuScreen) mc.screen).showAppearance());
        context.waitTicks(5);
        context.takeScreenshot("appearance-default-1280x720-gui2");
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            var all = dev.mapleclient.core.theme.Appearance.settings();
            dev.mapleclient.core.settings.ModSettings.set(cfg, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.settings.ModSettings.find(all, "theme"), "Midnight");
            dev.mapleclient.core.settings.ModSettings.set(cfg, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.settings.ModSettings.find(all, "accent"), "Ocean");
            dev.mapleclient.core.settings.ModSettings.set(cfg, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.settings.ModSettings.find(all, "textcolor"), "Warm");
            dev.mapleclient.core.settings.ModSettings.set(cfg, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.settings.ModSettings.find(all, "font"), "Minecraft");
            dev.mapleclient.core.settings.ModSettings.set(cfg, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.settings.ModSettings.find(all, "menuopacity"), "60");
        });
        context.waitTicks(5);
        context.runOnClient(mc -> {
            var t = dev.mapleclient.core.theme.MapleTheme.current(dev.mapleclient.client.mod.ClientModContext.INSTANCE.config());
            check("the Appearance choices reach the live theme", t.accent == 0xFF2E8BE6 && t.text == 0xFFFFF0E3 && (t.panel >>> 24) == Math.round(255 * 0.6f));
            check("the font choice reaches the menus", dev.mapleclient.client.ui.Look.MINECRAFT_FONT);
        });
        context.takeScreenshot("appearance-midnight-ocean-1280x720-gui2");
        // The first screen a player sees must follow the theme and accent too, and the colour icons sit on the menu.
        context.setScreen(MapleTitleScreen::new);
        context.waitTicks(10);
        context.takeScreenshot("title-midnight-ocean-1280x720-gui2");
        context.setScreen(() -> new MapleMenuScreen(null));
        context.waitTicks(10);
        context.takeScreenshot("menu-midnight-ocean-1280x720-gui2");
        context.setScreen(() -> new MapleMenuScreen(null).withModule("fps"));
        context.waitTicks(10);
        context.takeScreenshot("menu-fps-midnight-ocean-1280x720-gui2");
        context.setScreen(() -> new MapleMenuScreen(null).withModule("fps"));
        context.waitTicks(5);
        context.runOnClient(mc -> mc.setScreen(new ValueEntryScreen(mc.screen, "Corner radius", "6", "6", 0, 14, "px", v -> { })));   // opened over the live, initialised screen like in the game
        context.waitTicks(10);
        context.takeScreenshot("value-entry-1280x720-gui2");
        context.setScreen(() -> new MapleMenuScreen(null));
        context.waitTicks(3);
        context.runOnClient(mc -> ((MapleMenuScreen) mc.screen).showAppearance());
        context.waitTicks(3);
        // Glass: translucent panels with a sheen and a rim; blur is the game's own and follows the vanilla blur option.
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            dev.mapleclient.core.settings.ModSettings.reset(cfg, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.theme.Appearance.settings());
            var all = dev.mapleclient.core.theme.Appearance.settings();
            dev.mapleclient.core.settings.ModSettings.set(cfg, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.settings.ModSettings.find(all, "theme"), "Glass");
            dev.mapleclient.core.settings.ModSettings.set(cfg, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.settings.ModSettings.find(all, "menuopacity"), "60");
        });
        context.waitTicks(5);
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            check("the Glass theme is live", dev.mapleclient.core.theme.MapleTheme.current(cfg).glass && dev.mapleclient.client.ui.Look.GLASS);
            check("Glass blurs behind menus by default", dev.mapleclient.core.theme.Appearance.blurMenus(cfg));
        });
        context.takeScreenshot("appearance-glass-1280x720-gui2");
        context.setScreen(() -> new WardrobeScreen(null));
        context.waitTicks(12);
        context.takeScreenshot("wardrobe-glass-1280x720-gui2");
        context.setScreen(() -> new MapleMenuScreen(null));
        context.waitTicks(10);
        context.takeScreenshot("menu-glass-1280x720-gui2");
        context.setScreen(MapleTitleScreen::new);
        context.waitTicks(10);
        context.runOnClient(mc -> {
            MapleTitleScreen title = (MapleTitleScreen) mc.screen;
            check("title notification drawer opens via bell hook", title.openNotificationsForTest());
        });
        context.waitTicks(3);
        context.takeScreenshot("title-glass-notifications-1280x720-gui2");
        context.getInput().pressKey(Keys.ESCAPE);
        context.waitTicks(2);
        context.takeScreenshot("title-glass-1280x720-gui2");

        // Light theme across Main Menu, Click GUI, and Social split window.
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            dev.mapleclient.core.settings.ModSettings.reset(cfg, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.theme.Appearance.settings());
            var all = dev.mapleclient.core.theme.Appearance.settings();
            dev.mapleclient.core.settings.ModSettings.set(cfg, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.settings.ModSettings.find(all, "theme"), "Light");
            check("the Light theme sets light=true", dev.mapleclient.core.theme.MapleTheme.current(cfg).light);
        });
        context.setScreen(MapleTitleScreen::new);
        context.waitTicks(8);
        context.takeScreenshot("title-light-1280x720-gui2");
        context.setScreen(() -> new MapleMenuScreen(null));
        context.waitTicks(8);
        context.takeScreenshot("menu-light-1280x720-gui2");
        context.setScreen(() -> new SocialScreen(null));
        context.waitTicks(8);
        context.takeScreenshot("social-light-1280x720-gui2");

        // Colorful theme (emerald forest + #E25303 ember orange).
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            var all = dev.mapleclient.core.theme.Appearance.settings();
            dev.mapleclient.core.settings.ModSettings.set(cfg, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.settings.ModSettings.find(all, "theme"), "Colorful");
        });
        context.setScreen(MapleTitleScreen::new);
        context.waitTicks(8);
        context.takeScreenshot("title-colorful-1280x720-gui2");
        context.setScreen(() -> new MapleMenuScreen(null));
        context.waitTicks(8);
        context.takeScreenshot("menu-colorful-1280x720-gui2");

        context.setScreen(() -> null);
        context.runOnClient(mc -> dev.mapleclient.core.settings.ModSettings.reset(dev.mapleclient.client.mod.ClientModContext.INSTANCE.config(), dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.theme.Appearance.settings()));
    }

    private static final java.util.UUID VERIFIED_ID = java.util.UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
    private static final java.util.UUID PLAIN_ID = java.util.UUID.fromString("8667ba71-b85a-4004-af54-457a9734eed7");

    /** A plain screen that draws name components the way the tab list does, to photograph the real hooked output. */
    private static final class NameRows extends Screen {
        private final java.util.List<net.minecraft.network.chat.Component> rows;
        NameRows(java.util.List<net.minecraft.network.chat.Component> rows) { super(net.minecraft.network.chat.Component.literal("names")); this.rows = rows; }
        @Override public void render(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float delta) {
            g.fill(0, 0, width, height, 0xFF3B7A3B);
            int w = 140, x = (width - w) / 2, y = height / 2 - rows.size() * 5 - 4;
            g.fill(x - 4, y - 4, x + w + 4, y + rows.size() * 10 + 2, 0x80000000);
            for (int i = 0; i < rows.size(); i++) g.drawString(font, rows.get(i), x, y + i * 10, 0xFFFFFFFF);
        }
    }

    /**
     * Maple glyph checks on the real game. The verified-identity source is a test double installed only here: this client has no real
     * source yet, so with nothing installed nobody is verified (also checked). Tab list: the real PlayerTabOverlay#getNameForDisplay runs
     * through the mixin for crafted PlayerInfo entries (it needs a world for team lookups). Name tag: the real EntityRenderer#getNameTag runs for real remote players in a world.
     */
    private static void verifyMapleGlyph(ClientGameTestContext context) {
        String glyph = dev.mapleclient.client.glyph.MapleGlyph.CHARACTER;

        // Part A, no world needed: the two hooks are really applied to the game's classes, and the decoration itself behaves.
        context.runOnClient(mc -> {
            dev.mapleclient.core.identity.MapleIdentity.setProvider(null);
            check("the tab list hook is applied to PlayerTabOverlay", hasHook("net.minecraft.client.gui.components.PlayerTabOverlay"));
            check("the name tag hook is applied to EntityRenderer", hasHook("net.minecraft.client.renderer.entity.EntityRenderer"));
            check("the hook for names a server draws itself is applied", hasHook("net.minecraft.client.renderer.entity.DisplayRenderer$TextDisplayRenderer", "maple$mark"));
            check("the player list opens below the boss bars", hasHook("net.minecraft.client.gui.components.PlayerTabOverlay", "maple$belowBossBars"));
            for (var rank : dev.mapleclient.core.identity.MapleRank.values())
                check("every rank has a mark as wide as the leaf: " + rank.id(), mc.font.width(dev.mapleclient.client.glyph.MapleGlyph.prefix(rank)) == mc.font.width(dev.mapleclient.client.glyph.MapleGlyph.prefix(null)));
            check("the client brand hook is applied", hasHook("net.minecraft.client.ClientBrandRetriever", "maple$clientBrandName"));
            String brand = net.minecraft.client.ClientBrandRetriever.getClientModName();
            check("the Minecraft brand includes Maple's metadata version", brand.startsWith("MapleClient:v"));
            check("the Minecraft brand preserves the Fabric brand", brand.toLowerCase(java.util.Locale.ROOT).contains("fabric"));
            var name = net.minecraft.network.chat.Component.literal("Maple_Verified");
            check("no glyph while nobody is verified", dev.mapleclient.client.glyph.MapleGlyph.decorate(name, VERIFIED_ID).getString().equals("Maple_Verified"));
            dev.mapleclient.core.identity.MapleIdentity.setProvider(id -> id.equals(VERIFIED_ID) || id.version() == 3);
            check("a verified player's name is prefixed with the glyph", dev.mapleclient.client.glyph.MapleGlyph.decorate(name, VERIFIED_ID).getString().equals(glyph + " Maple_Verified"));
            check("an unverified player's name is untouched", dev.mapleclient.client.glyph.MapleGlyph.decorate(name, PLAIN_ID).getString().equals("Maple_Verified"));
            var localId = mc.getGameProfile().id();
            var serverName = net.minecraft.network.chat.Component.literal("[VIP] ")
                .withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0xFFFFAA00))
                .copy().append(net.minecraft.network.chat.Component.literal("Maple_Local"));
            var localDecorated = dev.mapleclient.client.glyph.MapleGlyph.decorate(serverName, localId);
            String localMark = String.valueOf(dev.mapleclient.core.identity.MaplePlatformState.rankForLocal().glyphChar());
            check("the local Maple player always gets the leaf", localDecorated.getString().startsWith(localMark + " "));
            check("the local mark preserves the server rank prefix", localDecorated.getString().contains("[VIP] Maple_Local"));
            check("the leaf is idempotent across renderer hooks",
                dev.mapleclient.client.glyph.MapleGlyph.decorate(localDecorated, localId).getString().equals(localDecorated.getString()));
            // The leaf is part of the client: no setting turns it off, and the Nametag module starts on with your own name shown.
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            check("no Appearance option can switch the Maple leaf off", dev.mapleclient.core.theme.Appearance.settings().stream().noneMatch(o -> o.key().equals("nametagicon")));
            check("the Nametag module is on by default", dev.mapleclient.client.mod.PvpHooks.NAMETAG.enabled(cfg));
            check("your own nametag is on by default", dev.mapleclient.client.mod.PvpHooks.showOwnNametag());
            check("the Nametag module is in the module list", java.util.Arrays.stream(dev.mapleclient.client.mod.PvpHooks.modules()).anyMatch(m -> m.id().equals("nametag")));
            check("the own-nametag hook is applied to AvatarRenderer", hasHook("net.minecraft.client.renderer.entity.player.AvatarRenderer", "maple$ownNametag"));
            check("the cosmetic layer hook is applied to AvatarRenderer", hasHook("net.minecraft.client.renderer.entity.player.AvatarRenderer", "maple$attachCosmeticLayer"));
            check("the cosmetic extract hook is applied to AvatarRenderer", hasHook("net.minecraft.client.renderer.entity.player.AvatarRenderer", "maple$extractCosmeticState"));
            check("AvatarRenderState implements MapleAvatarRenderStateAccess",
                dev.mapleclient.client.cosmetics.MapleAvatarRenderStateAccess.class.isAssignableFrom(
                    net.minecraft.client.renderer.entity.state.AvatarRenderState.class));
            check("the armour hit-tint hooks are applied", hasHook("net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer", "maple$armorBegin") && hasHook("net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer", "maple$armorOverlay"));
            var offline = java.util.UUID.nameUUIDFromBytes("OfflinePlayer:Cracked_Player".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            check("an offline-mode UUID never gets the glyph, even if the source says yes", dev.mapleclient.client.glyph.MapleGlyph.decorate(name, offline).getString().equals("Maple_Verified"));
        });
        context.setScreen(() -> new NameRows(java.util.List.of(
            dev.mapleclient.client.glyph.MapleGlyph.decorate(net.minecraft.network.chat.Component.literal("Local_Maple"),
                net.minecraft.client.Minecraft.getInstance().getGameProfile().id()),
            dev.mapleclient.client.glyph.MapleGlyph.decorate(net.minecraft.network.chat.Component.literal("Maple_Verified"), VERIFIED_ID),
            dev.mapleclient.client.glyph.MapleGlyph.decorate(net.minecraft.network.chat.Component.literal("Plain_Player"), PLAIN_ID),
            dev.mapleclient.client.glyph.MapleGlyph.decorate(net.minecraft.network.chat.Component.literal("Cracked_Player"),
                java.util.UUID.nameUUIDFromBytes("OfflinePlayer:Cracked_Player".getBytes(java.nio.charset.StandardCharsets.UTF_8))))));
        context.waitTicks(10);
        context.takeScreenshot("tab-names-glyph-preview-1280x720-gui2");
        context.runOnClient(mc -> dev.mapleclient.core.identity.MapleIdentity.setProvider(null));

        // Part B, needs a world: the real hooked methods. Always restore client options and guarantee clean integrated server shutdown.
        int[] prevRenderDist = new int[1];
        int[] prevSimDist = new int[1];
        int[] prevFpsLimit = new int[1];
        context.runOnClient(mc -> {
            prevRenderDist[0] = mc.options.renderDistance().get();
            prevSimDist[0] = mc.options.simulationDistance().get();
            prevFpsLimit[0] = mc.options.framerateLimit().get();
            mc.options.renderDistance().set(2);
            mc.options.simulationDistance().set(5);
            if (prevFpsLimit[0] < 60) mc.options.framerateLimit().set(60);
        });
        if (!Boolean.getBoolean("maple.worldTests")) {
            System.out.println("[maple-world] SKIPPED: in-world checks are opt-in (-Dmaple.worldTests=true); tab list and name tag were not exercised in a world");
            context.runOnClient(mc -> {
                mc.options.renderDistance().set(prevRenderDist[0]);
                mc.options.simulationDistance().set(prevSimDist[0]);
                mc.options.framerateLimit().set(prevFpsLimit[0]);
            });
            return;
        }
        registerHurtHook();
        registerServerLifecycleHook();
        Throwable failure = null;
        net.minecraft.server.MinecraftServer[] worldServer = new net.minecraft.server.MinecraftServer[1];
        try (var world = context.worldBuilder().create()) {
            context.waitTicks(60);
            context.runOnClient(mc -> {
                worldServer[0] = mc.getSingleplayerServer();
                dev.mapleclient.core.identity.MapleIdentity.setProvider(id -> id.equals(VERIFIED_ID) || id.version() == 3);
            });
            context.setScreen(() -> {
                var mc = net.minecraft.client.Minecraft.getInstance();
                var tab = new net.minecraft.client.gui.components.PlayerTabOverlay(mc, mc.gui);
                var verified = tab.getNameForDisplay(new net.minecraft.client.multiplayer.PlayerInfo(new com.mojang.authlib.GameProfile(VERIFIED_ID, "Maple_Verified"), false));
                var plain = tab.getNameForDisplay(new net.minecraft.client.multiplayer.PlayerInfo(new com.mojang.authlib.GameProfile(PLAIN_ID, "Plain_Player"), false));
                var offline = tab.getNameForDisplay(new net.minecraft.client.multiplayer.PlayerInfo(
                    new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("OfflinePlayer:Cracked_Player".getBytes(java.nio.charset.StandardCharsets.UTF_8)), "Cracked_Player"), false));
                check("the real tab list shows the glyph for a verified player", verified.getString().contains(glyph) && verified.getString().endsWith("Maple_Verified"));
                check("the real tab list leaves an unverified player alone", plain.getString().equals("Plain_Player"));
                check("the real tab list never decorates an offline-mode player", offline.getString().equals("Cracked_Player"));
                return new NameRows(java.util.List.of(verified, plain, offline));
            });
            context.waitTicks(10);
            context.takeScreenshot("tab-names-glyph-1280x720-gui2");
            context.setScreen(() -> null);
            context.waitTicks(10);
            context.takeScreenshot("world-hud-1280x720-gui2");
            context.setScreen(() -> new HudEditorScreen(null, "fps"));
            context.waitTicks(10);
            context.takeScreenshot("world-hud-editor-1280x720-gui2");
            clickGui(context, onEditor(context, e -> e.widgetCentre("fps")), 1);
            context.waitTicks(3);
            context.takeScreenshot("world-hud-editor-menu-1280x720-gui2");
            context.getInput().pressKey(Keys.ESCAPE);
            context.getInput().pressKey(Keys.ESCAPE);
            context.setScreen(() -> null);
            context.waitTicks(5);
            context.runOnClient(mc -> {
                spawnRemote(mc, VERIFIED_ID, "Maple_Verified", -0.9);
                spawnRemote(mc, PLAIN_ID, "Plain_Player", 0.9);
            });
            context.waitTicks(20);
            context.runOnClient(mc -> {
                for (var p : mc.level.players()) {
                    if (p == mc.player) continue;
                    String tag = nameTagOf(mc, p);
                    System.out.println("[maple-nametag] " + p.getName().getString() + " -> '" + tag + "'");
                    if (p.getUUID().equals(VERIFIED_ID)) check("a verified player's name tag carries the glyph", tag.contains(glyph));
                    else check("an unverified player's name tag is untouched", !tag.contains(glyph));
                }
            });
            context.takeScreenshot("world-nametags-1280x720-gui2");
            // Hit Color on worn armour and the Hitboxes display, in a real world, on two remote players in diamond armour that are held in the "just hit" state.
            context.runOnClient(mc -> {
                var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
                for (var p : mc.level.players()) {
                    if (p == mc.player) continue;
                    p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_HELMET));
                    p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_CHESTPLATE));
                    p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.LEGS, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_LEGGINGS));
                    p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.FEET, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_BOOTS));
                }
                FORCE_HURT = true;
                var hit = dev.mapleclient.core.module.ModRegistry.find("hit_color").orElseThrow();
                dev.mapleclient.core.settings.ModSettings.set(cfg, "hit_color", dev.mapleclient.core.settings.ModSettings.find(hit.settings(), "color"), "#2E8BE6");
                hit.setEnabled(cfg, true);
                dev.mapleclient.core.module.ModRegistry.find("hitboxes").orElseThrow().setEnabled(cfg, true);
            });
            context.waitTicks(15);
            context.runOnClient(mc -> check("Hitboxes turns the game's hitbox display on inside a world", Boolean.TRUE.equals(dev.mapleclient.client.mod.PvpHooks.hitboxesShown(mc))));
            context.takeScreenshot("world-hit-tint-armor-on-hitboxes-1280x720-gui2");
            context.runOnClient(mc -> dev.mapleclient.core.module.ModRegistry.find("hit_color").orElseThrow().setEnabled(dev.mapleclient.client.mod.ClientModContext.INSTANCE.config(), false));
            context.waitTicks(10);
            context.takeScreenshot("world-hit-tint-armor-off-1280x720-gui2");
            context.runOnClient(mc -> {
                FORCE_HURT = false;
                dev.mapleclient.core.module.ModRegistry.find("hitboxes").orElseThrow().setEnabled(dev.mapleclient.client.mod.ClientModContext.INSTANCE.config(), false);
            });
            verifyWorldCosmeticRendering(context);
            verifyPublishedRuntimeCosmeticRendering(context);
            context.setScreen(() -> null);
            context.waitTicks(2);
        } catch (RuntimeException | Error t) {
            failure = t;
            throw t;
        } finally {
            FORCE_HURT = false;
            context.runOnClient(mc -> {
                dev.mapleclient.core.identity.MaplePlatformState.clear();
                dev.mapleclient.client.cosmetics.MapleCosmeticManager.clear();
                dev.mapleclient.core.identity.MapleIdentity.setProvider(null);
                mc.options.renderDistance().set(prevRenderDist[0]);
                mc.options.simulationDistance().set(prevSimDist[0]);
                mc.options.framerateLimit().set(prevFpsLimit[0]);
            });
            try {
                ensureServerStopped(context, worldServer[0]);
            } catch (RuntimeException | Error shutdownErr) {
                if (failure != null) {
                    failure.addSuppressed(shutdownErr);
                } else {
                    throw shutdownErr;
                }
            }
        }
    }

    /** Verifies non-blocking .bbmodel download, parsing, GPU texture upload, local & remote rendering across player models, swap/unequip/sign-out cleanup, and lookup overhead inside a live world. */
    private static void verifyWorldCosmeticRendering(ClientGameTestContext context) {
        try {
            byte[] pngBytes = new byte[] {
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D,
                0x49, 0x48, 0x44, 0x52, 0x00, 0x00, 0x00, 0x02, 0x00, 0x00, 0x00, 0x02,
                0x08, 0x02, 0x00, 0x00, 0x00, (byte) 0xFD, (byte) 0xD4, (byte) 0x9A, 0x73, 0x00, 0x00, 0x00,
                0x10, 0x49, 0x44, 0x41, 0x54, 0x78, (byte) 0x9C, 0x63, (byte) 0xF8, 0x3A, (byte) 0x8F, 0x1B,
                (byte) 0x88, 0x18, 0x20, 0x14, 0x00, 0x30, (byte) 0xFE, 0x06, 0x79, (byte) 0x89, (byte) 0xE7, (byte) 0xBC,
                (byte) 0xB6, 0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44, (byte) 0xAE, 0x42, 0x60,
                (byte) 0x82
            };
            String embeddedTex = java.util.Base64.getEncoder().encodeToString(pngBytes);
            String crownJson = "{\"name\":\"CI Test Crown\",\"resolution\":{\"width\":16,\"height\":16},"
                + "\"elements\":[{\"uuid\":\"crown1\",\"from\":[-4,32,-4],\"to\":[4,35,4],\"origin\":[0,24,0],\"uv_offset\":[0,0]}],"
                + "\"outliner\":[{\"name\":\"head\",\"origin\":[0,24,0],\"children\":[\"crown1\"]}],"
                + "\"textures\":[{\"source\":\"data:image/png;base64," + embeddedTex + "\"}]}";
            String wingsJson = "{\"name\":\"CI Test Wings\",\"resolution\":{\"width\":16,\"height\":16},"
                + "\"elements\":["
                + "{\"uuid\":\"lw1\",\"from\":[1,14,2],\"to\":[9,22,3],\"origin\":[1,20,2],\"rotation\":[0,18,0],\"uv_offset\":[0,0]},"
                + "{\"uuid\":\"rw1\",\"from\":[-9,14,2],\"to\":[-1,22,3],\"origin\":[-1,20,2],\"rotation\":[0,-18,0],\"uv_offset\":[0,0]}"
                + "],"
                + "\"outliner\":["
                + "{\"name\":\"left_wing\",\"origin\":[1,20,2],\"children\":[\"lw1\"]},"
                + "{\"name\":\"right_wing\",\"origin\":[-1,20,2],\"children\":[\"rw1\"]}"
                + "],"
                + "\"textures\":[{\"source\":\"data:image/png;base64," + embeddedTex + "\"}]}";

            byte[] crownBytes = crownJson.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            byte[] wingsBytes = wingsJson.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            String crownSha = sha256Hex(crownBytes);
            String wingsSha = sha256Hex(wingsBytes);

            com.sun.net.httpserver.HttpServer srv = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
            srv.createContext("/ci-crown.bbmodel", ex -> {
                ex.getResponseHeaders().set("Content-Type", "application/json");
                ex.getResponseHeaders().set("X-Maple-Asset-Sha256", crownSha);
                ex.sendResponseHeaders(200, crownBytes.length);
                try (java.io.OutputStream os = ex.getResponseBody()) { os.write(crownBytes); }
            });
            srv.createContext("/ci-wings.bbmodel", ex -> {
                ex.getResponseHeaders().set("Content-Type", "application/json");
                ex.getResponseHeaders().set("X-Maple-Asset-Sha256", wingsSha);
                ex.sendResponseHeaders(200, wingsBytes.length);
                try (java.io.OutputStream os = ex.getResponseBody()) { os.write(wingsBytes); }
            });
            srv.start();
            net.minecraft.client.CameraType[] prevCamera = new net.minecraft.client.CameraType[1];
            try {
                String baseUrl = "http://127.0.0.1:" + srv.getAddress().getPort();
                var crownItem = new dev.mapleclient.core.identity.MaplePlatformState.Cosmetic(
                    "ci-crown", "hats", "CI Test Crown", null, "bbmodel", "v1", baseUrl + "/ci-crown.bbmodel", crownSha, null
                );
                var wingsItem = new dev.mapleclient.core.identity.MaplePlatformState.Cosmetic(
                    "ci-wings", "wings", "CI Test Wings", null, "bbmodel", "v1", baseUrl + "/ci-wings.bbmodel", wingsSha, null
                );

                context.runOnClient(mc -> {
                    // Verify MapleCosmeticLayer is attached to BOTH classic and slim AvatarRenderers.
                    int attachedCount = countCosmeticLayerRenderers(mc);
                    check("MapleCosmeticLayer attaches to all classic and slim AvatarRenderers (found " + attachedCount + ")",
                        attachedCount >= 2);
                    check("local player's active AvatarRenderer has MapleCosmeticLayer attached",
                        hasCosmeticLayerOnRenderer(mc.getEntityRenderDispatcher().getRenderer(mc.player)));

                    try {
                        var cfgMethod = dev.mapleclient.client.cosmetics.MapleCosmeticManager.class.getDeclaredMethod(
                            "configureForTesting",
                            java.nio.file.Path.class,
                            Class.forName("dev.mapleclient.client.cosmetics.MapleCosmeticManager$Host"),
                            boolean.class
                        );
                        cfgMethod.setAccessible(true);
                        cfgMethod.invoke(null, mc.gameDirectory.toPath().resolve("maple/cache/cosmetics"), null, true);
                    } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }

                    prevCamera[0] = mc.options.getCameraType();
                    mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);

                    dev.mapleclient.core.identity.MaplePlatformState.putVerifiedPlayers(java.util.Map.of(
                        dev.mapleclient.core.identity.MaplePlatformState.normalizeUuid(VERIFIED_ID.toString()),
                        new dev.mapleclient.core.identity.MaplePlatformState.VerifiedPlayerProfile(
                            VERIFIED_ID.toString(), "Maple_Verified", true, true, "plus", java.util.List.of(), java.util.List.of(crownItem)
                        )
                    ));
                    dev.mapleclient.core.identity.MaplePlatformState.setSnapshot(new dev.mapleclient.core.identity.MaplePlatformState.Snapshot(
                        true, "ci-acct", "CI_Player", mc.player.getUUID().toString(),
                        true, true, "2099-01-01T00:00:00Z", "maple_plus",
                        java.util.List.of(), java.util.List.of(crownItem),
                        "mod", java.util.List.of("mod:read"), java.util.Map.of("cosmetics3d", true),
                        java.util.List.of(), "2026-12-12T00:00:00Z"
                    ));
                    dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticsForPlayer(mc.player.getUUID());
                    dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticsForPlayer(VERIFIED_ID);
                });
                awaitCondition(context, 200, "initial 3D cosmetic downloads & uploads", mc ->
                    dev.mapleclient.client.cosmetics.MapleCosmeticManager.inFlightCount() == 0
                        && !dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticsForPlayer(VERIFIED_ID).isEmpty());
                context.waitTicks(2);
                context.runOnClient(mc -> {
                    var localResolved = dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticsForPlayer(mc.player.getUUID());
                    var remoteResolved = dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticsForPlayer(VERIFIED_ID);
                    check("offline-mode test player is denied 3D cosmetics", localResolved.isEmpty());
                    check("remote verified player receives 3D cosmetic in world", !remoteResolved.isEmpty());
                    check("unverified player receives zero 3D cosmetics in world",
                        dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticsForPlayer(PLAIN_ID).isEmpty());
                });
                context.takeScreenshot("world-cosmetics-crown-1280x720-gui2");

                // Swap the verified remote player from crown -> wings live. The dev client uses an offline UUID,
                // which Maple intentionally rejects even when the local test snapshot says it is verified.
                context.runOnClient(mc -> {
                    dev.mapleclient.core.identity.MaplePlatformState.putVerifiedPlayers(java.util.Map.of(
                        dev.mapleclient.core.identity.MaplePlatformState.normalizeUuid(VERIFIED_ID.toString()),
                        new dev.mapleclient.core.identity.MaplePlatformState.VerifiedPlayerProfile(
                            VERIFIED_ID.toString(), "Maple_Verified", true, true, "plus", java.util.List.of(), java.util.List.of(wingsItem)
                        )
                    ));
                    dev.mapleclient.core.identity.MaplePlatformState.setSnapshot(new dev.mapleclient.core.identity.MaplePlatformState.Snapshot(
                        true, "ci-acct", "CI_Player", mc.player.getUUID().toString(),
                        true, true, "2099-01-01T00:00:00Z", "maple_plus",
                        java.util.List.of(), java.util.List.of(),
                        "mod", java.util.List.of("mod:read"), java.util.Map.of("cosmetics3d", true),
                        java.util.List.of(), "2026-12-12T00:00:01Z"
                    ));
                    dev.mapleclient.client.cosmetics.MapleCosmeticManager.onSessionStateChanged();
                });
                awaitCondition(context, 200, "live cosmetic swap to wings", mc -> {
                    var sw = dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticsForPlayer(VERIFIED_ID);
                    return dev.mapleclient.client.cosmetics.MapleCosmeticManager.inFlightCount() == 0
                        && sw.size() == 1 && "ci-wings".equals(sw.get(0).id());
                });
                context.waitTicks(2);
                context.runOnClient(mc -> {
                    var localSwapped = dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticsForPlayer(mc.player.getUUID());
                    var remoteSwapped = dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticsForPlayer(VERIFIED_ID);
                    check("offline-mode local player remains denied after the swap", localSwapped.isEmpty());
                    check("verified remote player swaps to wings live in world",
                        remoteSwapped.size() == 1 && "ci-wings".equals(remoteSwapped.get(0).id()));
                    check("stale crown texture was released after the live swap",
                        dev.mapleclient.client.cosmetics.MapleCosmeticManager.cachedResolvedCount() == 1);

                    // Verify non-blocking per-frame cosmetic lookup stays sub-millisecond across 1,000 calls.
                    long t0 = System.nanoTime();
                    for (int i = 0; i < 1000; i++) {
                        dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticsForPlayer(mc.player.getUUID());
                        dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticsForPlayer(VERIFIED_ID);
                    }
                    long elapsedUs = (System.nanoTime() - t0) / 1_000L;
                    System.out.println("[maple-perf] cosmetic-lookup 2000_calls=" + elapsedUs + "us");
                    check("cosmetic render-path lookup stays fast and non-blocking", elapsedUs < 200_000L);
                });
                context.takeScreenshot("world-cosmetics-wings-remote-1280x720-gui2");

                // Unequipping the only verified remote player releases the remaining GPU texture.
                context.runOnClient(mc -> {
                    dev.mapleclient.core.identity.MaplePlatformState.putVerifiedPlayers(java.util.Map.of(
                        dev.mapleclient.core.identity.MaplePlatformState.normalizeUuid(VERIFIED_ID.toString()),
                        new dev.mapleclient.core.identity.MaplePlatformState.VerifiedPlayerProfile(
                            VERIFIED_ID.toString(), "Maple_Verified", true, true, "plus", java.util.List.of(), java.util.List.of()
                        )
                    ));
                    dev.mapleclient.core.identity.MaplePlatformState.setSnapshot(new dev.mapleclient.core.identity.MaplePlatformState.Snapshot(
                        true, "ci-acct", "CI_Player", mc.player.getUUID().toString(),
                        true, true, "2099-01-01T00:00:00Z", "maple_plus",
                        java.util.List.of(), java.util.List.of(),
                        "mod", java.util.List.of("mod:read"), java.util.Map.of("cosmetics3d", true),
                        java.util.List.of(), "2026-12-12T00:00:02Z"
                    ));
                    dev.mapleclient.client.cosmetics.MapleCosmeticManager.onSessionStateChanged();
                    check("unequipping all cosmetics drops all cached GPU textures",
                        dev.mapleclient.client.cosmetics.MapleCosmeticManager.cachedResolvedCount() == 0);
                    check("local player has zero cosmetics after unequip",
                        dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticsForPlayer(mc.player.getUUID()).isEmpty());
                    check("remote player has zero cosmetics after unequip",
                        dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticsForPlayer(VERIFIED_ID).isEmpty());

                    // Re-equip and verify logout cleanup wipes state + GPU cache cleanly.
                    dev.mapleclient.core.identity.MaplePlatformState.setSnapshot(new dev.mapleclient.core.identity.MaplePlatformState.Snapshot(
                        true, "ci-acct", "CI_Player", mc.player.getUUID().toString(),
                        true, true, "2099-01-01T00:00:00Z", "maple_plus",
                        java.util.List.of(), java.util.List.of(crownItem),
                        "mod", java.util.List.of("mod:read"), java.util.Map.of("cosmetics3d", true),
                        java.util.List.of(), "2026-12-12T00:00:03Z"
                    ));
                    dev.mapleclient.client.cosmetics.MapleCosmeticManager.onSessionStateChanged();
                });
                awaitCondition(context, 200, "re-equipped cosmetic resolution before logout", mc ->
                    dev.mapleclient.client.cosmetics.MapleCosmeticManager.inFlightCount() == 0
                        && dev.mapleclient.client.cosmetics.MapleCosmeticManager.cachedResolvedCount() >= 1);
                context.runOnClient(mc -> {
                    check("re-equipped cosmetic resolves before logout",
                        dev.mapleclient.client.cosmetics.MapleCosmeticManager.cachedResolvedCount() >= 1);
                    dev.mapleclient.core.identity.MaplePlatformState.clear();
                    dev.mapleclient.client.cosmetics.MapleCosmeticManager.onSessionStateChanged();
                    check("signed-out state clears 3D cosmetics cleanly for local & remote",
                        dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticsForPlayer(mc.player.getUUID()).isEmpty()
                            && dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticsForPlayer(VERIFIED_ID).isEmpty()
                            && dev.mapleclient.client.cosmetics.MapleCosmeticManager.cachedResolvedCount() == 0);
                });
            } finally {
                context.runOnClient(mc -> {
                    dev.mapleclient.core.identity.MaplePlatformState.clear();
                    dev.mapleclient.client.cosmetics.MapleCosmeticManager.clear();
                    if (prevCamera[0] != null) {
                        mc.options.setCameraType(prevCamera[0]);
                    }
                });
                awaitCondition(context, 100, "background cosmetic loader tasks to finish", mc ->
                    dev.mapleclient.client.cosmetics.MapleCosmeticManager.inFlightCount() == 0);
                srv.stop(0);
            }
        } catch (Exception e) {
            throw new IllegalStateException("In-world cosmetic verification failed", e);
        }
    }

    private static void awaitCondition(ClientGameTestContext context, int maxTicks, String description, java.util.function.Predicate<net.minecraft.client.Minecraft> predicate) {
        for (int i = 0; i < maxTicks; i++) {
            boolean[] met = new boolean[1];
            context.runOnClient(mc -> met[0] = predicate.test(mc));
            if (met[0]) return;
            context.waitTick();
        }
        throw new IllegalStateException("Timed out after " + maxTicks + " ticks waiting for: " + description);
    }

    /** Sends Maple-UI compiler fixtures through package verification, FFI, texture upload and the live avatar render layer. */
    private static void verifyPublishedRuntimeCosmeticRendering(ClientGameTestContext context) {
        dev.mapleclient.client.cosmetics.RuntimePackageGameTestFixture fixture;
        try {
            fixture = new dev.mapleclient.client.cosmetics.RuntimePackageGameTestFixture();
        } catch (java.io.IOException error) {
            throw new IllegalStateException("Could not load category-specific runtime package fixtures", error);
        }

        net.minecraft.client.CameraType[] previousCamera = new net.minecraft.client.CameraType[1];
        java.util.Set<String> geometrySignatures = new java.util.HashSet<>();
        try {
            context.runOnClient(mc -> {
                check("Maple-UI native package loader is available in the Minecraft client", MapleUiNative.available());
                int attachedCount = countCosmeticLayerRenderers(mc);
                check("runtime packages have a MapleCosmeticLayer on classic and slim avatar renderers (found " + attachedCount + ")",
                    attachedCount >= 2);
                previousCamera[0] = mc.options.getCameraType();
                mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
                fixture.install(mc.gameDirectory.toPath().resolve("maple/cache/cosmetics"));
            });

            String[][] cases = {
                {"hat", "hats", "CI Runtime Hat", "head_top"},
                {"wings", "wings", "CI Runtime Wings", "back"},
                {"backpack", "backpacks", "CI Runtime Backpack", "back"},
                {"cloak", "cloaks", "CI Runtime Cloak", "back"},
            };
            for (String[] testCase : cases) {
                String fixtureName = testCase[0];
                var cosmetic = fixture.cosmetic(fixtureName, "ci-runtime-" + fixtureName, testCase[1], testCase[2]);
                context.runOnClient(mc -> {
                    dev.mapleclient.core.identity.MaplePlatformState.putVerifiedPlayers(java.util.Map.of(
                        dev.mapleclient.core.identity.MaplePlatformState.normalizeUuid(VERIFIED_ID.toString()),
                        new dev.mapleclient.core.identity.MaplePlatformState.VerifiedPlayerProfile(
                            VERIFIED_ID.toString(), "Maple_Verified", true, true, "plus", java.util.List.of(), java.util.List.of(cosmetic)
                        )
                    ));
                    dev.mapleclient.core.identity.MaplePlatformState.setSnapshot(new dev.mapleclient.core.identity.MaplePlatformState.Snapshot(
                        true, "ci-acct", "CI_Player", mc.player.getUUID().toString(), true, true, "2099-01-01T00:00:00Z", "maple_plus",
                        java.util.List.of(), java.util.List.of(), "mod", java.util.List.of("mod:read"),
                        java.util.Map.of("cosmetics3d", true), java.util.List.of(), "2026-12-31T00:00:00Z"
                    ));
                    dev.mapleclient.client.cosmetics.MapleCosmeticManager.onSessionStateChanged();
                    dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticsForPlayer(VERIFIED_ID);
                });
                awaitCondition(context, 200, "published runtime " + fixtureName + " package to reach the renderer", mc -> {
                    var loaded = dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticsForPlayer(VERIFIED_ID);
                    return dev.mapleclient.client.cosmetics.MapleCosmeticManager.inFlightCount() == 0
                        && loaded.size() == 1 && ("ci-runtime-" + fixtureName).equals(loaded.get(0).id());
                });
                context.runOnClient(mc -> {
                    var loaded = dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticsForPlayer(VERIFIED_ID);
                    check("runtime " + fixtureName + " FFI output has model geometry", loaded.size() == 1
                        && !loaded.get(0).model().parts().isEmpty());
                    if (loaded.size() != 1) return;
                    var rendered = loaded.get(0);
                    var attachment = rendered.attachment();
                    check("runtime " + fixtureName + " FFI output preserves the package identity",
                        attachment != null && attachment.cosmeticId().equals("ci-runtime-" + fixtureName)
                            && attachment.packageVersion().equals(cosmetic.runtimePackageVersion()));
                    check("runtime " + fixtureName + " uses its category anchor",
                        attachment != null && attachment.anchor().equals(testCase[3]));
                    check("runtime " + fixtureName + " preserves package placement, orientation and scale",
                        attachment != null && java.util.Arrays.equals(attachment.position(), new float[] {0, 0, 2})
                            && java.util.Arrays.equals(attachment.rotationDegrees(), new float[] {0, 0, 0})
                            && java.util.Arrays.equals(attachment.scale(), new float[] {1, 1, 1}));
                    check("runtime " + fixtureName + " uploads its compiled texture to the game",
                        rendered.textureId() != null && rendered.textureWidth() > 0 && rendered.textureHeight() > 0);
                    boolean expectedMotion = switch (fixtureName) {
                        case "wings" -> rendered.model().parts().stream().anyMatch(part ->
                                part.motion == dev.mapleclient.core.cosmetics.CosmeticModel.Motion.LEFT_WING)
                            && rendered.model().parts().stream().anyMatch(part ->
                                part.motion == dev.mapleclient.core.cosmetics.CosmeticModel.Motion.RIGHT_WING);
                        case "cloak" -> rendered.model().parts().stream().anyMatch(part ->
                            part.motion == dev.mapleclient.core.cosmetics.CosmeticModel.Motion.CAPE);
                        default -> rendered.model().parts().stream().anyMatch(part ->
                            part.motion == dev.mapleclient.core.cosmetics.CosmeticModel.Motion.STILL);
                    };
                    check("runtime " + fixtureName + " preserves its compiler-defined part motion", expectedMotion);
                    StringBuilder signature = new StringBuilder();
                    for (var part : rendered.model().parts()) signature.append(java.util.Arrays.toString(part.corners()));
                    geometrySignatures.add(signature.toString());
                });
                context.waitTicks(3);
                context.takeScreenshot("world-runtime-package-" + fixtureName + "-1280x720-gui2");
            }

            check("all four runtime categories reached Maple-UI as distinct compiled geometry", geometrySignatures.size() == 4);
            check("the local runtime distribution served four packages and eight verified assets",
                fixture.packageReads() == 4 && fixture.assetReads() == 8);
        } finally {
            context.runOnClient(mc -> {
                dev.mapleclient.core.identity.MaplePlatformState.clear();
                dev.mapleclient.client.cosmetics.MapleCosmeticManager.clear();
                if (previousCamera[0] != null) mc.options.setCameraType(previousCamera[0]);
            });
            awaitCondition(context, 100, "runtime package loader tasks to finish", mc ->
                dev.mapleclient.client.cosmetics.MapleCosmeticManager.inFlightCount() == 0);
        }
    }

    private static final java.util.Set<net.minecraft.server.MinecraftServer> ACTIVE_SERVERS =
        java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()));
    private static volatile boolean serverLifecycleHooked;

    private static void registerServerLifecycleHook() {
        if (serverLifecycleHooked) return;
        serverLifecycleHooked = true;
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(ACTIVE_SERVERS::add);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(ACTIVE_SERVERS::remove);
    }

    private static java.util.List<net.minecraft.server.MinecraftServer> trackedServers(
            net.minecraft.client.Minecraft mc,
            net.minecraft.server.MinecraftServer capturedServer) {
        java.util.List<net.minecraft.server.MinecraftServer> servers = new java.util.ArrayList<>();
        if (capturedServer != null) servers.add(capturedServer);
        var current = mc.getSingleplayerServer();
        if (current != null && !servers.contains(current)) servers.add(current);
        synchronized (ACTIVE_SERVERS) {
            for (var s : ACTIVE_SERVERS) {
                if (s != null && !servers.contains(s)) servers.add(s);
            }
        }
        return servers;
    }

    private static void ensureServerStopped(ClientGameTestContext context, net.minecraft.server.MinecraftServer capturedServer) {
        for (int tick = 0; tick < 600; tick++) {
            boolean[] active = new boolean[1];
            final int step = tick;
            context.runOnClient(mc -> {
                var servers = trackedServers(mc, capturedServer);
                boolean serverRunning = false;
                for (var s : servers) {
                    if (!s.isStopped() || ACTIVE_SERVERS.contains(s)) {
                        serverRunning = true;
                        break;
                    }
                }
                boolean clientAttached = mc.level != null || mc.getSingleplayerServer() != null || mc.hasSingleplayerServer();
                if (!clientAttached && !serverRunning) {
                    return;
                }
                active[0] = true;
                if (step == 0) {
                    System.out.println("[maple-world] Waiting for integrated server shutdown (level="
                        + (mc.level != null)
                        + ", singleplayerServer=" + (mc.getSingleplayerServer() != null)
                        + ", hasSingleplayer=" + mc.hasSingleplayerServer()
                        + ", activeServers=" + ACTIVE_SERVERS.size()
                        + ", capturedStopped=" + (capturedServer == null || capturedServer.isStopped())
                        + ", screen=" + (mc.screen == null ? "null" : mc.screen.getClass().getSimpleName())
                        + ")");
                    if (mc.level != null) {
                        disconnectClientLevelCleanly(mc);
                    } else if (mc.getSingleplayerServer() != null || mc.hasSingleplayerServer()) {
                        detachSingleplayerServerCleanly(mc);
                    }
                }
                if (step == 20 || step == 200) {
                    for (var s : servers) {
                        if (!s.isStopped()) {
                            System.out.println("[maple-world] Integrated server still running after " + step + " ticks; requesting clean halt(false)");
                            // halt() waits for the server thread, which itself waits for this test phase to end, so calling it
                            // here would deadlock. On the server thread it runs without waiting.
                            var server = s;
                            server.execute(() -> server.halt(false));
                        }
                    }
                }
                if (step == 40 || step == 80) {
                    if (mc.level != null) {
                        disconnectClientLevelCleanly(mc);
                    } else if (mc.getSingleplayerServer() != null || mc.hasSingleplayerServer()) {
                        detachSingleplayerServerCleanly(mc);
                    }
                }
            });
            if (!active[0]) {
                return;
            }
            context.waitTick();
        }
        context.runOnClient(mc -> {
            var servers = trackedServers(mc, capturedServer);
            boolean anyRunning = false;
            for (var s : servers) {
                if (!s.isStopped() || ACTIVE_SERVERS.contains(s)) {
                    anyRunning = true;
                    break;
                }
            }
            if (mc.level != null || mc.getSingleplayerServer() != null || mc.hasSingleplayerServer() || anyRunning) {
                throw new IllegalStateException(
                    "Integrated server did not shut down cleanly after world test (level="
                        + (mc.level != null)
                        + ", singleplayerServer=" + (mc.getSingleplayerServer() != null)
                        + ", hasSingleplayer=" + mc.hasSingleplayerServer()
                        + ", activeServers=" + ACTIVE_SERVERS.size()
                        + ", serverRunning=" + anyRunning
                        + ")"
                );
            }
        });
    }

    private static void disconnectClientLevelCleanly(net.minecraft.client.Minecraft mc) {
        try {
            if (invokeDisconnectMethod(mc, false)) {
                return;
            }
            if (mc.level != null) {
                var quitting = net.minecraft.network.chat.Component.translatable("menu.quitting");
                for (var m : mc.level.getClass().getMethods()) {
                    if (!m.getName().equals("disconnect")) continue;
                    var p = m.getParameterTypes();
                    if (p.length == 1 && net.minecraft.network.chat.Component.class.isAssignableFrom(p[0])) {
                        System.out.println("[maple-world] Disconnecting client level via ClientLevel#disconnect(Component)");
                        m.invoke(mc.level, quitting);
                        return;
                    }
                    if (p.length == 0) {
                        System.out.println("[maple-world] Disconnecting client level via ClientLevel#disconnect()");
                        m.invoke(mc.level);
                        return;
                    }
                }
            }
            if (mc.level != null) {
                java.util.List<String> available = new java.util.ArrayList<>();
                for (var m : mc.getClass().getMethods()) {
                    if (m.getName().contains("disconnect") || m.getName().contains("clear")) {
                        available.add(m.getName() + java.util.Arrays.toString(m.getParameterTypes()));
                    }
                }
                throw new IllegalStateException("No compatible disconnect method found on Minecraft (" + available + ")");
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not disconnect client level cleanly", e);
        }
    }

    private static void detachSingleplayerServerCleanly(net.minecraft.client.Minecraft mc) {
        try {
            invokeDisconnectMethod(mc, true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not detach singleplayer server cleanly", e);
        }
    }

    private static boolean invokeDisconnectMethod(net.minecraft.client.Minecraft mc, boolean preferClear) throws ReflectiveOperationException {
        if (preferClear) {
            for (var m : mc.getClass().getMethods()) {
                if (!m.getName().equals("clearClientLevel")) continue;
                var p = m.getParameterTypes();
                if (p.length == 1 && Screen.class.isAssignableFrom(p[0])) {
                    System.out.println("[maple-world] Detaching client level via Minecraft#clearClientLevel(Screen)");
                    m.invoke(mc, new TitleScreen());
                    return true;
                }
            }
        }
        for (var m : mc.getClass().getMethods()) {
            if (m.getName().equals("disconnectWithSavingScreen") && m.getParameterCount() == 0) {
                System.out.println("[maple-world] Disconnecting via Minecraft#disconnectWithSavingScreen()");
                m.invoke(mc);
                return true;
            }
        }
        var quitting = net.minecraft.network.chat.Component.translatable("menu.quitting");
        for (var m : mc.getClass().getMethods()) {
            if (m.getName().equals("disconnectFromWorld") && m.getParameterCount() == 1
                    && net.minecraft.network.chat.Component.class.isAssignableFrom(m.getParameterTypes()[0])) {
                System.out.println("[maple-world] Disconnecting via Minecraft#disconnectFromWorld(Component)");
                m.invoke(mc, quitting);
                return true;
            }
        }
        for (var m : mc.getClass().getMethods()) {
            if (!m.getName().equals("disconnect")) continue;
            var p = m.getParameterTypes();
            if (p.length == 3 && Screen.class.isAssignableFrom(p[0]) && p[1] == boolean.class && p[2] == boolean.class) {
                System.out.println("[maple-world] Disconnecting via Minecraft#disconnect(Screen, boolean, boolean)");
                m.invoke(mc, new TitleScreen(), false, false);
                return true;
            }
        }
        for (var m : mc.getClass().getMethods()) {
            if (!m.getName().equals("disconnect")) continue;
            var p = m.getParameterTypes();
            if (p.length == 2 && Screen.class.isAssignableFrom(p[0]) && p[1] == boolean.class) {
                System.out.println("[maple-world] Disconnecting via Minecraft#disconnect(Screen, boolean)");
                m.invoke(mc, new TitleScreen(), false);
                return true;
            }
        }
        for (var m : mc.getClass().getMethods()) {
            if (!m.getName().equals("disconnect")) continue;
            var p = m.getParameterTypes();
            if (p.length == 1 && Screen.class.isAssignableFrom(p[0])) {
                System.out.println("[maple-world] Disconnecting via Minecraft#disconnect(Screen)");
                m.invoke(mc, new TitleScreen());
                return true;
            }
            if (p.length == 0) {
                System.out.println("[maple-world] Disconnecting via Minecraft#disconnect()");
                m.invoke(mc);
                return true;
            }
        }
        if (!preferClear) {
            for (var m : mc.getClass().getMethods()) {
                if (!m.getName().equals("clearClientLevel")) continue;
                var p = m.getParameterTypes();
                if (p.length == 1 && Screen.class.isAssignableFrom(p[0])) {
                    System.out.println("[maple-world] Disconnecting via Minecraft#clearClientLevel(Screen)");
                    m.invoke(mc, new TitleScreen());
                    return true;
                }
            }
        }
        return false;
    }

    private static String sha256Hex(byte[] bytes) throws java.security.NoSuchAlgorithmException {
        byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder shaSb = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            shaSb.append(Character.forDigit((b >> 4) & 0xF, 16));
            shaSb.append(Character.forDigit(b & 0xF, 16));
        }
        return shaSb.toString();
    }

    private static int countCosmeticLayerRenderers(net.minecraft.client.Minecraft mc) {
        int attached = 0;
        var dispatcher = mc.getEntityRenderDispatcher();
        for (var f : dispatcher.getClass().getDeclaredFields()) {
            if (!java.util.Map.class.isAssignableFrom(f.getType())) continue;
            f.setAccessible(true);
            try {
                var map = (java.util.Map<?, ?>) f.get(dispatcher);
                if (map == null || map.isEmpty()) continue;
                int hits = 0;
                for (Object val : map.values()) {
                    if (val instanceof net.minecraft.client.renderer.entity.player.AvatarRenderer<?> && hasCosmeticLayerOnRenderer(val)) {
                        hits++;
                    }
                }
                attached = Math.max(attached, hits);
            } catch (IllegalAccessException ignored) { }
        }
        return attached;
    }

    private static boolean hasCosmeticLayerOnRenderer(Object renderer) {
        if (renderer == null) return false;
        for (Class<?> cls = renderer.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            for (var f : cls.getDeclaredFields()) {
                if (!java.util.List.class.isAssignableFrom(f.getType())) continue;
                f.setAccessible(true);
                try {
                    var list = (java.util.List<?>) f.get(renderer);
                    if (list == null) continue;
                    for (Object item : list) {
                        if (item instanceof dev.mapleclient.client.cosmetics.MapleCosmeticLayer<?>) {
                            return true;
                        }
                    }
                } catch (IllegalAccessException ignored) { }
            }
        }
        return false;
    }

    /** While true every remote player is kept in the "just hit" state, so the hurt overlay can be looked at. */
    private static volatile boolean FORCE_HURT;
    private static boolean hurtHookRegistered;

    private static void registerHurtHook() {
        if (hurtHookRegistered) return;
        hurtHookRegistered = true;
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (!FORCE_HURT || mc.level == null) return;
            for (var p : mc.level.players()) if (p != mc.player) { p.hurtTime = 10; p.hurtDuration = 10; }
        });
    }

    /** True when a mixin handler named maple$prefixVerified has been merged into the class (Mixin renames merged handlers). */
    /** Runs the saturation effects on the picture of the last frame, as the game does with the world. */
    private static void verifySaturation(ClientGameTestContext context) {
        check("the saturation hook is applied", hasHook("net.minecraft.client.renderer.GameRenderer", "maple$saturate"));
        var mod = dev.mapleclient.client.mod.PvpHooks.SATURATION;
        var amount = mod.settings().get(0);
        for (int percent : new int[] {0, 50, 200}) {
            var shots = new java.util.concurrent.ConcurrentLinkedQueue<int[]>();
            context.runOnClient(mc -> {
                var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
                mod.setEnabled(cfg, true);
                dev.mapleclient.core.settings.ModSettings.set(cfg, mod.id(), amount, Integer.toString(percent));
                java.util.function.Consumer<com.mojang.blaze3d.platform.NativeImage> keep = image -> { try (image) { shots.add(image.getPixels()); } };
                var target = mc.getMainRenderTarget();
                com.mojang.blaze3d.systems.RenderSystem.getDevice().createCommandEncoder().clearColorTexture(target.getColorTexture(), 0xFF805040);
                net.minecraft.client.Screenshot.takeScreenshot(target, keep);
                dev.mapleclient.client.mod.PvpHooks.saturate(com.mojang.blaze3d.resource.GraphicsResourceAllocator.UNPOOLED);
                net.minecraft.client.Screenshot.takeScreenshot(target, keep);
                dev.mapleclient.core.settings.ModSettings.set(cfg, mod.id(), amount, amount.defaultValue());
                mod.setEnabled(cfg, false);
            });
            context.waitTicks(5);
            check("both pictures were read back", shots.size() == 2);
            int before = shots.poll()[1000], after = shots.poll()[1000];
            float[] rgb = {before >> 16 & 255, before >> 8 & 255, before & 255};
            float luma = rgb[0] * 0.3f + rgb[1] * 0.59f + rgb[2] * 0.11f;
            for (int i = 0; i < 3; i++) {
                float expected = Math.max(0, Math.min(255, luma + (rgb[i] - luma) * percent / 100f));
                int actual = after >> 16 - 8 * i & 255;
                check(percent + "% saturation turns " + Integer.toHexString(before) + " into the right colour, not " + Integer.toHexString(after), Math.abs(expected - actual) <= 3);
            }
        }
    }

    /** Shows a red and then a blue picture, as if the world changed from one frame to the next. */
    private static void verifyMotionBlur(ClientGameTestContext context) {
        var shots = new java.util.concurrent.ConcurrentLinkedQueue<int[]>();
        context.runOnClient(mc -> {
            var blur = new dev.mapleclient.client.render.MotionBlur();
            var target = mc.getMainRenderTarget();
            var commands = com.mojang.blaze3d.systems.RenderSystem.getDevice().createCommandEncoder();
            java.util.function.Consumer<com.mojang.blaze3d.platform.NativeImage> keep = image -> { try (image) { shots.add(image.getPixels()); } };
            commands.clearColorTexture(target.getColorTexture(), 0xFFFF0000);
            blur.apply(target, 0.5f);
            net.minecraft.client.Screenshot.takeScreenshot(target, keep);
            for (float amount : new float[] {0.75f, 0.5f}) {
                commands.clearColorTexture(target.getColorTexture(), 0xFF0000FF);
                blur.apply(target, amount);
                net.minecraft.client.Screenshot.takeScreenshot(target, keep);
            }
            for (int i = 0; i < 300; i++) {
                commands.clearColorTexture(target.getColorTexture(), 0xFF0000FF);
                blur.apply(target, 0.999f);
            }
            net.minecraft.client.Screenshot.takeScreenshot(target, keep);
            blur.close();
        });
        context.waitTicks(5);
        check("all pictures were read back", shots.size() == 4);
        for (int[] expected : new int[][] {{255, 0}, {191, 64}, {96, 159}, {0, 255}}) {
            int pixel = shots.poll()[1000];
            check("motion blur shows " + Integer.toHexString(pixel) + " instead of red " + expected[0] + " and blue " + expected[1],
                Math.abs((pixel >> 16 & 255) - expected[0]) <= 2 && Math.abs((pixel & 255) - expected[1]) <= 2);
        }
    }

    /** With "Animations" off the switch of an open mod is at its end right after the click, and buttons drawn in Java follow too. */
    private static void verifyAnimationsSwitch(ClientGameTestContext context) {
        var config = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
        var all = dev.mapleclient.core.theme.Appearance.settings();
        var animations = dev.mapleclient.core.settings.ModSettings.find(all, "animations");
        for (boolean on : new boolean[] {true, false}) {
            context.runOnClient(mc -> dev.mapleclient.core.settings.ModSettings.set(config, dev.mapleclient.core.theme.Appearance.ID, animations, Boolean.toString(on)));
            context.setScreen(() -> MapleMenus.options(null, "fps")); // A menu reads the look when it opens and after each click in it.
            context.waitTicks(8);
            context.runOnClient(mc -> {
                try {
                    var field = MapleModsScreen.class.getDeclaredField("ui");
                    field.setAccessible(true);
                    var ui = (MapleUiNative.Session) field.get(mc.screen);
                    if (ui == null) return; // No library for this system: the Java menus are checked below.
                    float[] box = ui.componentBounds(36); // ENABLED in Maple-UI's mods_screen.rs
                    float x = box[0] + 10, y = box[1] + box[3] / 2;
                    // Twice, so that the mod ends as it was.
                    for (int click = 0; click < 2; click++) {
                        ui.mouse(x, y, 0, true);
                        ui.mouse(x, y, 0, false);
                        byte[] first = ui.render(x, y);
                        ui.frame();
                        Thread.sleep(400);
                        ui.frame();
                        check("a switch " + (on ? "moves" : "does not move") + " after the click with animations " + (on ? "on" : "off"),
                            java.util.Arrays.equals(first, ui.render(x, y)) != on);
                    }
                } catch (ReflectiveOperationException | InterruptedException e) { throw new IllegalStateException(e); }
            });
            context.waitTicks(4);
            context.runOnClient(mc -> {
                dev.mapleclient.client.ui.Look.refresh(config);
                check("menus drawn in Java follow the switch", dev.mapleclient.client.ui.Motion.off() != on
                    && dev.mapleclient.client.ui.Motion.approach(0f, 1f, 0.01f, 18f) == 1f != on);
            });
        }
        context.runOnClient(mc -> dev.mapleclient.core.settings.ModSettings.reset(config, dev.mapleclient.core.theme.Appearance.ID, all));
    }

    /** Shows enchanted items with the game's shine, two colours of Maple's and none. */
    private static void verifyGlint(ClientGameTestContext context) {
        check("the glint hooks are applied", hasHook("net.minecraft.client.renderer.rendertype.RenderType", "maple$hideGlint")
            && hasHook("net.minecraft.client.renderer.rendertype.RenderType", "maple$tintGlint")
            && hasHook("net.minecraft.client.renderer.rendertype.RenderSetup", "maple$grayGlint"));
        var mod = dev.mapleclient.client.mod.PvpHooks.GLINT;
        context.setScreen(() -> new net.minecraft.client.gui.screens.Screen(net.minecraft.network.chat.Component.empty()) {
            @Override public void render(net.minecraft.client.gui.GuiGraphics g, int mouseX, int mouseY, float delta) {
                g.fill(0, 0, width, height, 0xFF202020);
                g.pose().pushMatrix();
                g.pose().scale(6, 6);
                var items = new net.minecraft.world.item.Item[] {net.minecraft.world.item.Items.IRON_SWORD, net.minecraft.world.item.Items.IRON_CHESTPLATE, net.minecraft.world.item.Items.BOW};
                for (int i = 0; i < items.length; i++) {
                    var stack = new net.minecraft.world.item.ItemStack(items[i]);
                    stack.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
                    g.renderItem(stack, 10 + 30 * i, 20);
                }
                g.pose().popMatrix();
            }
        });
        for (String look : new String[] {"game", "#E25303", "#20E040", "hidden"}) {
            context.runOnClient(mc -> {
                var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
                mod.setEnabled(cfg, !look.equals("game"));
                dev.mapleclient.core.settings.ModSettings.set(cfg, mod.id(), mod.settings().get(0), Boolean.toString(!look.equals("hidden")));
                if (look.startsWith("#")) dev.mapleclient.core.settings.ModSettings.set(cfg, mod.id(), mod.settings().get(1), look);
            });
            context.runOnClient(mc -> {
                for (var picture : new net.minecraft.resources.Identifier[] {net.minecraft.client.renderer.entity.ItemRenderer.ENCHANTED_GLINT_ITEM, net.minecraft.client.renderer.entity.ItemRenderer.ENCHANTED_GLINT_ARMOR}) {
                    var view = mc.getTextureManager().getTexture(picture).getTextureView();
                    check(picture + " is replaced only with the mod", (dev.mapleclient.client.render.GlintColor.picture(view) == view) == look.equals("game"));
                }
            });
            context.waitTicks(6);
            context.takeScreenshot("glint-" + look.replace("#", ""));
        }
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            for (var setting : mod.settings()) dev.mapleclient.core.settings.ModSettings.set(cfg, mod.id(), setting, setting.defaultValue());
            mod.setEnabled(cfg, false);
        });
    }

    /** Potions beside a bottle of water, as the game shows them and with the mod. */
    private static void verifyShinyPotions(ClientGameTestContext context) {
        var mod = dev.mapleclient.client.mod.PvpHooks.SHINY_POTIONS;
        var potions = new java.util.ArrayList<net.minecraft.world.item.ItemStack>();
        context.runOnClient(mc -> {
            for (var kind : java.util.List.of(net.minecraft.world.item.alchemy.Potions.HEALING, net.minecraft.world.item.alchemy.Potions.SWIFTNESS, net.minecraft.world.item.alchemy.Potions.FIRE_RESISTANCE, net.minecraft.world.item.alchemy.Potions.WATER))
                potions.add(net.minecraft.world.item.alchemy.PotionContents.createItemStack(net.minecraft.world.item.Items.POTION, kind));
        });
        context.setScreen(() -> new net.minecraft.client.gui.screens.Screen(net.minecraft.network.chat.Component.empty()) {
            @Override public void render(net.minecraft.client.gui.GuiGraphics g, int mouseX, int mouseY, float delta) {
                g.fill(0, 0, width, height, 0xFF8B8B8B);
                g.pose().pushMatrix();
                g.pose().scale(6, 6);
                for (int i = 0; i < potions.size(); i++) g.renderItem(potions.get(i), 8 + 20 * i, 20);
                g.pose().popMatrix();
            }
        });
        for (boolean on : new boolean[] {false, true}) {
            context.runOnClient(mc -> {
                mod.setEnabled(dev.mapleclient.client.mod.ClientModContext.INSTANCE.config(), on);
                for (int i = 0; i < 4; i++) check("potion " + i + " shines only with the mod, and water never", potions.get(i).hasFoil() == (on && i < 3));
            });
            context.waitTicks(4);
            context.takeScreenshot("potions-" + (on ? "maple" : "game"));
        }
        context.runOnClient(mc -> mod.setEnabled(dev.mapleclient.client.mod.ClientModContext.INSTANCE.config(), false));
    }

    /** Shows players with the flat and with the raised outer layer beside each other, because a world can't be loaded here. */
    private static void verifySkinLayers(ClientGameTestContext context) {
        String renderer = "net.minecraft.client.renderer.entity.player.AvatarRenderer";
        check("the skin hooks are applied", hasHook(renderer, "maple$raiseSkin") && hasHook(renderer, "maple$raiseSleeve"));
        var players = new java.util.ArrayList<net.minecraft.client.renderer.entity.state.AvatarRenderState>();
        // The shapes are built beside the game.
        context.waitFor(mc -> java.util.stream.Stream.of("wide/steve", "slim/alex").allMatch(skin -> dev.mapleclient.client.render.SkinLayers.shape(
            new net.minecraft.core.ClientAsset.ResourceTexture(net.minecraft.resources.Identifier.withDefaultNamespace("entity/player/" + skin)).texturePath(), skin.startsWith("slim")) != null), 200);
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            var mod = dev.mapleclient.client.mod.PvpHooks.SKIN_LAYERS;
            for (String skin : new String[] {"wide/steve", "slim/alex"}) for (boolean on : new boolean[] {false, true}) {
                var state = new net.minecraft.client.renderer.entity.state.AvatarRenderState();
                state.entityType = net.minecraft.world.entity.EntityType.PLAYER;
                state.lightCoords = 0xF000F0;
                state.boundingBoxHeight = 1.8f;
                state.skin = net.minecraft.world.entity.player.PlayerSkin.insecure(
                    new net.minecraft.core.ClientAsset.ResourceTexture(net.minecraft.resources.Identifier.withDefaultNamespace("entity/player/" + skin)), null, null,
                    skin.startsWith("slim") ? net.minecraft.world.entity.player.PlayerModelType.SLIM : net.minecraft.world.entity.player.PlayerModelType.WIDE);
                mod.setEnabled(cfg, on);
                dev.mapleclient.client.render.SkinLayers.prepare(state);
                var raised = (dev.mapleclient.client.render.RaisedSkin) state;
                check(skin + " has a shape only with the mod", (raised.maple$shape() != null) == on);
                for (var part : dev.mapleclient.core.visual.SkinShape.Part.values()) check(part + " is raised only with the mod", raised.maple$raised(part) == on);
                check("the game draws either its layer or none", state.showHat != on && state.showJacket != on && state.showLeftSleeve != on && state.showRightPants != on);
                players.add(state);
            }
            players.get(1).distanceToCameraSq = 0;
            var far = new net.minecraft.client.renderer.entity.state.AvatarRenderState();
            far.skin = players.get(1).skin;
            far.distanceToCameraSq = 100 * 100;
            dev.mapleclient.client.render.SkinLayers.prepare(far);
            check("players far away stay flat", far.showHat && ((dev.mapleclient.client.render.RaisedSkin) far).maple$shape() == null);
            mod.setEnabled(cfg, false);
        });
        for (int turn : new int[] {35, 215}) {
            context.setScreen(() -> new net.minecraft.client.gui.screens.Screen(net.minecraft.network.chat.Component.empty()) {
                @Override public void render(net.minecraft.client.gui.GuiGraphics g, int mouseX, int mouseY, float delta) {
                    g.fill(0, 0, width, height, 0xFF6F8FAF);
                    for (int i = 0; i < 4; i++) {
                        var state = players.get(i);
                        state.bodyRot = turn;
                        state.walkAnimationPos = 1;
                        state.walkAnimationSpeed = 0.5f;
                        g.submitEntityRenderState(state, height * 0.42f, new org.joml.Vector3f(0, 0.95f, 0),
                            new org.joml.Quaternionf().rotateZ((float) Math.PI).rotateX(0.25f), null, i * width / 4, 0, (i + 1) * width / 4, height);
                    }
                }
            });
            context.waitTicks(3);
            context.takeScreenshot("skin-layers-" + turn);
        }
        context.setScreen(MapleTitleScreen::new);
        context.waitTicks(3);
    }

    /** Lets the game draw dropped items and measures where their corners end up, because a world can't be loaded here. */
    private static void verifyItemPhysics(ClientGameTestContext context) {
        check("the held item hooks are applied", java.util.stream.Stream.of("maple$steady", "maple$swordBlock", "maple$swing")
            .allMatch(hook -> hasHook("net.minecraft.client.renderer.ItemInHandRenderer", hook)));
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            var mod = dev.mapleclient.client.mod.PvpHooks.ITEM_PHYSICS;
            var sword = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD);
            var block = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GRASS_BLOCK);
            float[] before = droppedItem(mc, sword, 1);
            check("the game lets a sword float upright: " + java.util.Arrays.toString(before), before[0] > 0.05f && before[1] - before[0] > 0.3f);
            mod.setEnabled(cfg, true);
            float[] flat = droppedItem(mc, sword, 1), stack = droppedItem(mc, sword, 5), one = droppedItem(mc, block, 1), heap = droppedItem(mc, block, 5);
            mod.setEnabled(cfg, false);
            check("a sword lies on the ground: " + java.util.Arrays.toString(flat), flat[0] >= 0 && flat[0] < 0.02f && flat[1] < 0.06f);
            check("a stack lies on the ground: " + java.util.Arrays.toString(stack), stack[0] >= 0 && stack[0] < 0.02f && stack[1] > flat[1] && stack[1] < 0.3f);
            check("a block stands on the ground: " + java.util.Arrays.toString(one), one[0] >= 0 && one[0] < 0.02f && Math.abs(one[1] - 0.26f) < 0.02f);
            check("a heap of blocks does too: " + java.util.Arrays.toString(heap), heap[0] >= 0 && heap[0] < 0.02f && heap[1] > one[1]);
            var pictures = dev.mapleclient.client.mod.PvpHooks.FLAT_ITEMS;
            var view = new org.joml.Quaternionf().rotationYXZ(2, -0.6f, 0);
            check("the game turns a sword its own way", droppedItem(mc, sword, 1, view)[2] > 0.1f);
            pictures.setEnabled(cfg, true);
            mod.setEnabled(cfg, true);
            float[] facing = droppedItem(mc, sword, 1, view), cube = droppedItem(mc, block, 1, view);
            mod.setEnabled(cfg, false);
            pictures.setEnabled(cfg, false);
            check("a 2D item faces the player, also with Item Physics: " + java.util.Arrays.toString(facing), facing[2] < 0.04f && facing[0] > 0.05f && facing[1] - facing[0] > 0.3f);
            var bigger = dev.mapleclient.client.mod.PvpHooks.BIGGER_ITEMS;
            var gold = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLD_INGOT);
            float[] usual = droppedItem(mc, gold, 1);
            bigger.setEnabled(cfg, true);
            float[] large = droppedItem(mc, gold, 1), other = droppedItem(mc, sword, 1);
            mod.setEnabled(cfg, true);
            float[] lying = droppedItem(mc, gold, 1);
            mod.setEnabled(cfg, false);
            bigger.setEnabled(cfg, false);
            check("gold is twice as large and stands higher: " + java.util.Arrays.toString(large), Math.abs(large[0] - usual[0] * 2) < 0.001f && Math.abs(large[1] - usual[1] * 2) < 0.001f);
            check("a sword is as before", other[0] == before[0] && other[1] == before[1]);
            check("large gold lies on the ground too: " + java.util.Arrays.toString(lying), lying[0] >= 0 && lying[0] < 0.04f && lying[1] < 0.12f);
            check("the hooks for a calm view are applied", hasHook("net.minecraft.client.renderer.GameRenderer", "maple$swayWorld") && hasHook("net.minecraft.client.renderer.GameRenderer", "maple$swayHand"));
            var background = dev.mapleclient.client.mod.PvpHooks.BACKGROUND_FPS;
            int limit = mc.getFramerateLimitTracker().getFramerateLimit();
            background.setEnabled(cfg, true);
            int now = mc.getFramerateLimitTracker().getFramerateLimit();
            background.setEnabled(cfg, false);
            check("fewer frames only in the background: " + limit + ", " + now + ", " + mc.isWindowActive(), now == (mc.isWindowActive() ? limit : Math.min(limit, 15)));
            check("a block is not a picture", cube[0] >= 0 && cube[0] < 0.02f && cube[2] > 0.2f);
        });
    }

    private static float[] droppedItem(net.minecraft.client.Minecraft mc, net.minecraft.world.item.ItemStack stack, int count) {
        return droppedItem(mc, stack, count, new org.joml.Quaternionf());
    }

    /** The lowest and the highest point of a dropped item above the ground, and how deep it is for a player who looks this way. */
    @SuppressWarnings("unchecked")
    private static float[] droppedItem(net.minecraft.client.Minecraft mc, net.minecraft.world.item.ItemStack stack, int count, org.joml.Quaternionf view) {
        var camera = new net.minecraft.client.renderer.state.CameraRenderState();
        camera.orientation = view;
        var toView = new org.joml.Quaternionf(view).invert();
        float[] depth = {Float.MAX_VALUE, -Float.MAX_VALUE};
        var state = new net.minecraft.client.renderer.entity.state.ItemEntityRenderState();
        state.entityType = net.minecraft.world.entity.EntityType.ITEM;
        state.count = count;
        state.seed = net.minecraft.client.renderer.entity.state.ItemClusterRenderState.getSeedForItemStack(stack);
        state.bobOffset = 1;
        ((dev.mapleclient.client.render.RestingItem) state).maple$rest(1, true);
        ((dev.mapleclient.client.render.RestingItem) state).maple$scale(dev.mapleclient.client.mod.PvpHooks.itemScale(stack));
        mc.getItemModelResolver().updateForTopItem(state.item, stack, net.minecraft.world.item.ItemDisplayContext.GROUND, null, null, 0);
        float[] range = {Float.MAX_VALUE, -Float.MAX_VALUE};
        var collector = (net.minecraft.client.renderer.SubmitNodeCollector) java.lang.reflect.Proxy.newProxyInstance(MapleScreenshotTest.class.getClassLoader(),
            new Class<?>[] {net.minecraft.client.renderer.SubmitNodeCollector.class}, (proxy, method, args) -> {
                if (args == null || args.length != 9) return null;
                var pose = ((com.mojang.blaze3d.vertex.PoseStack) args[0]).last().pose();
                for (var quad : (java.util.List<net.minecraft.client.renderer.block.model.BakedQuad>) args[6]) for (int i = 0; i < 4; i++) {
                    var point = pose.transformPosition(quad.position(i), new org.joml.Vector3f());
                    float y = point.y, away = toView.transform(point).z;
                    depth[0] = Math.min(depth[0], away);
                    depth[1] = Math.max(depth[1], away);
                    range[0] = Math.min(range[0], y);
                    range[1] = Math.max(range[1], y);
                }
                return null;
            });
        mc.getEntityRenderDispatcher().getRenderer(state).submit(state, new com.mojang.blaze3d.vertex.PoseStack(), collector, camera);
        return new float[] {range[0], range[1], depth[1] - depth[0]};
    }

    /** The player's name in chat, in the tab list and in Maple's menus, hidden and shown again. */
    private static void verifyNickHider(ClientGameTestContext context) {
        check("the Nick Hider hooks are applied", hasHook("net.minecraft.client.gui.components.ChatComponent", "maple$hideName") && hasHook("net.minecraft.client.gui.Gui", "maple$sidebarName"));
        var mod = dev.mapleclient.client.mod.PvpHooks.NICK_HIDER;
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            String own = mc.getUser().getName();
            var chat = mc.gui.getChat();
            chat.clearMessages(true);
            chat.addMessage(net.minecraft.network.chat.Component.translatable("chat.type.text", net.minecraft.network.chat.Component.literal(own).withStyle(net.minecraft.ChatFormatting.GOLD), "hello, it's " + own));
            check("the chat shows the real name while the mod is off", chatText(chat).contains(own));
            mod.setEnabled(cfg, true);
        });
        context.waitTicks(2);
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            String own = mc.getUser().getName(), text = chatText(mc.gui.getChat());
            check("switching the mod on hides the name in older messages: " + text, !text.contains(own) && text.contains("<You> hello, it's You"));
            check("the coloured name keeps its colour", net.minecraft.ChatFormatting.GOLD.getColor().equals(chatColour(mc.gui.getChat(), 'Y')));
            var info = new net.minecraft.client.multiplayer.PlayerInfo(new com.mojang.authlib.GameProfile(new java.util.UUID(1, 2), own), false);
            info.setTabListDisplayName(net.minecraft.network.chat.Component.literal(own));
            check("the tab list hides the name", mc.gui.getTabList().getNameForDisplay(info).getString().endsWith("You"));
            check("Maple's menus hide the name", dev.mapleclient.client.mod.PvpHooks.ownName().equals("You"));
            mod.setEnabled(cfg, false);
        });
        context.waitTicks(2);
        context.runOnClient(mc -> {
            check("switching the mod off brings the name back", chatText(mc.gui.getChat()).contains(mc.getUser().getName()));
            mc.gui.getChat().clearMessages(true);
        });
    }

    @SuppressWarnings("unchecked")
    private static java.util.List<net.minecraft.client.GuiMessage.Line> chatLines(net.minecraft.client.gui.components.ChatComponent chat) {
        try {
            var lines = net.minecraft.client.gui.components.ChatComponent.class.getDeclaredField("trimmedMessages");
            lines.setAccessible(true);
            return (java.util.List<net.minecraft.client.GuiMessage.Line>) lines.get(chat);
        } catch (ReflectiveOperationException e) { throw new AssertionError("the lines of the chat could not be read", e); }
    }

    private static String chatText(net.minecraft.client.gui.components.ChatComponent chat) {
        var text = new StringBuilder();
        for (var line : chatLines(chat)) line.content().accept((at, style, codePoint) -> { text.appendCodePoint(codePoint); return true; });
        return text.toString();
    }

    /** The colour of the first such letter in the chat, or null. */
    private static Integer chatColour(net.minecraft.client.gui.components.ChatComponent chat, char letter) {
        Integer[] found = {null};
        for (var line : chatLines(chat)) line.content().accept((at, style, codePoint) -> {
            if (codePoint != letter) return true;
            found[0] = style.getColor() == null ? null : style.getColor().getValue();
            return false;
        });
        return found[0];
    }

    /** Takes a real screenshot and clicks through the buttons of its message. */
    private static void verifyScreenshotTools(ClientGameTestContext context) {
        check("the screenshot hooks are applied", hasHook("net.minecraft.client.Screenshot", "maple$saved") && hasHook("net.minecraft.client.gui.screens.ChatScreen", "maple$screenshotButton"));
        var mod = dev.mapleclient.client.mod.PvpHooks.SCREENSHOTS;
        var folder = new java.io.File(System.getProperty("java.io.tmpdir"), "maple-shots-" + System.nanoTime());
        check("a folder for the screenshot", folder.mkdirs());
        var file = new java.io.File(folder, "screenshots/shot.png");
        context.runOnClient(mc -> {
            mc.gui.getChat().clearMessages(true);
            mod.setEnabled(dev.mapleclient.client.mod.ClientModContext.INSTANCE.config(), true);
            net.minecraft.client.Screenshot.grab(folder, "shot.png", mc.getMainRenderTarget(), 1, message -> mc.execute(() -> mc.gui.getChat().addMessage(message)));
        });
        context.waitFor(mc -> chatText(mc.gui.getChat()).contains("[Delete]"));
        context.runOnClient(mc -> {
            check("the message has its buttons: " + chatText(mc.gui.getChat()), chatText(mc.gui.getChat()).contains("shot.png [Copy] [Folder] [Delete]"));
            clickChat(mc, chatStyle(mc.gui.getChat(), "Copy"));
        });
        context.waitFor(mc -> chatText(mc.gui.getChat()).contains("Copied shot.png."));
        context.runOnClient(mc -> {
            check("the folder button opens the folder", chatStyle(mc.gui.getChat(), "Folder").getClickEvent() instanceof net.minecraft.network.chat.ClickEvent.OpenFile open && open.file().equals(file.getParentFile()));
            clickChat(mc, chatStyle(mc.gui.getChat(), "Delete"));
            check("the first click only asks", file.isFile() && chatText(mc.gui.getChat()).contains("for good?"));
            clickChat(mc, chatStyle(mc.gui.getChat(), "[Delete]"));
            check("the second click deletes", !file.exists() && chatText(mc.gui.getChat()).contains("Deleted shot.png."));
            mod.setEnabled(dev.mapleclient.client.mod.ClientModContext.INSTANCE.config(), false);
            mc.gui.getChat().clearMessages(true);
        });
        file.getParentFile().delete();
        folder.delete();
    }

    private static void clickChat(net.minecraft.client.Minecraft mc, net.minecraft.network.chat.Style style) {
        try {
            var click = net.minecraft.client.gui.screens.ChatScreen.class.getDeclaredMethod("handleComponentClicked", net.minecraft.network.chat.Style.class, boolean.class);
            click.setAccessible(true);
            check("the click was used", (boolean) click.invoke(new net.minecraft.client.gui.screens.ChatScreen("", false), style, false));
        } catch (ReflectiveOperationException e) { throw new AssertionError("the chat could not be clicked", e); }
    }

    /** The style of the first such text in the newest line that has it. */
    private static net.minecraft.network.chat.Style chatStyle(net.minecraft.client.gui.components.ChatComponent chat, String text) {
        for (var line : chatLines(chat)) {
            var letters = new StringBuilder();
            var styles = new java.util.ArrayList<net.minecraft.network.chat.Style>();
            line.content().accept((at, style, codePoint) -> {
                letters.append((char) codePoint);
                styles.add(style);
                return true;
            });
            int at = letters.indexOf(text);
            // "Delete shot.png" is a question, not a button.
            while (at >= 0 && styles.get(at).getClickEvent() == null) at = letters.indexOf(text, at + 1);
            if (at >= 0) return styles.get(at);
        }
        throw new AssertionError("no button " + text + " in the chat");
    }

    /** The world can't be loaded here, so the page is empty and the camera is a made-up one. */
    private static void verifyWaypoints(ClientGameTestContext context) {
        check("the waypoint hook is applied", hasHook("net.minecraft.client.renderer.GameRenderer", "maple$worldProjection"));
        check("the particle hooks are applied", hasHook("net.minecraft.client.particle.ParticleEngine", "maple$hitParticles")
            && java.util.stream.Stream.of("maple$particle", "maple$explosion", "maple$blockBroken", "maple$blockMined").allMatch(hook -> hasHook("net.minecraft.client.multiplayer.ClientLevel", hook)));
        var game = dev.mapleclient.client.mod.ClientModContext.INSTANCE;
        context.runOnClient(mc -> {
            check("no world has a name yet", game.worldId().isEmpty() && game.dimension().isEmpty());
            // A camera that has not moved yet looks south from the middle of the world.
            game.look(new org.joml.Matrix4f().perspective((float) Math.toRadians(90), 1f, 0.05f, 1000f), new net.minecraft.client.Camera());
            float[] at = new float[2];
            var ahead = new net.minecraft.client.Camera().forwardVector();
            check("a point ahead is in the middle", game.project(ahead.x() * 10, 0, ahead.z() * 10, at)
                && Math.abs(at[0] - game.screenWidth() / 2f) < 0.1f && Math.abs(at[1] - game.screenHeight() / 2f) < 0.1f);
            check("a point above it is higher", game.project(ahead.x() * 10, 5, ahead.z() * 10, at) && Math.abs(at[1] - game.screenHeight() / 4f) < 0.1f);
            check("a point behind has no place", !game.project(ahead.x() * -10, 0, ahead.z() * -10, at));
            // Without a world there is no TNT either, and asking must be harmless: the HUD does it in every frame.
            var tnt = dev.mapleclient.client.mod.PvpHooks.TNT;
            game.litTnt((id, x, y, z, left) -> check("there is no TNT", false));
            check("nothing is in sight", !game.canSee(0, 0, 0));
            check("this version knows the fuse", tnt.settings().stream().noneMatch(s -> s.key().equals("fuse")));
            check("nothing lives here", !game.living(1, new double[4]));
            var particles = dev.mapleclient.client.mod.PvpHooks.PARTICLES;
            var config = game.config();
            var explosion = net.minecraft.core.particles.ParticleTypes.EXPLOSION;
            check("particles stay as the game makes them", !dev.mapleclient.client.mod.PvpHooks.hidesParticle(explosion, 0, 0, 0) && !dev.mapleclient.client.mod.PvpHooks.hidesBlockPieces());
            particles.setEnabled(config, true);
            for (String key : new String[] {"blocks", "explosions", "bubbles"})
                dev.mapleclient.core.settings.ModSettings.set(config, particles.id(), dev.mapleclient.core.settings.ModSettings.find(particles.settings(), key), "false");
            check("explosions and block pieces can be hidden", dev.mapleclient.client.mod.PvpHooks.hidesParticle(explosion, 0, 0, 0) && dev.mapleclient.client.mod.PvpHooks.hidesBlockPieces());
            check("other particles stay", !dev.mapleclient.client.mod.PvpHooks.hidesParticle(net.minecraft.core.particles.ParticleTypes.FLAME, 0, 0, 0));
            dev.mapleclient.core.settings.ModSettings.reset(config, particles.id(), particles.settings());
            particles.setEnabled(config, false);
            check("the sound hooks are applied", hasHook("net.minecraft.client.sounds.SoundEngine", "maple$volume") && hasHook("net.minecraft.client.sounds.SoundEngine", "maple$startVolume"));
            var sounds = dev.mapleclient.client.mod.PvpHooks.SOUNDS;
            var click = net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 1);
            click.resolve(mc.getSoundManager());
            float normal = engineVolume(mc, click);
            check("a sound is as loud as the game makes it", normal > 0);
            sounds.setEnabled(config, true);
            check("so it is before the player changes a kind", engineVolume(mc, click) == normal);
            dev.mapleclient.core.settings.ModSettings.set(config, sounds.id(), dev.mapleclient.core.settings.ModSettings.find(sounds.settings(), "menu"), "50");
            check("the game plays this kind at half its volume", Math.abs(engineVolume(mc, click) - normal / 2) < 0.001f);
            dev.mapleclient.core.settings.ModSettings.reset(config, sounds.id(), sounds.settings());
            sounds.setEnabled(config, false);
            var used = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE);
            var tracker = dev.mapleclient.core.hud.CoreWidgets.itemTracker();
            Object someone = new Object();
            tracker.setEnabled(config, true);
            for (int i = 0; i < 3; i++) {
                check("the item tracker listens", tracker.begin(config, someone, true, 10_000 + i * 3000));
                if (i == 2) used.shrink(1);
                tracker.slot(used.isEmpty() ? null : used, used.getCount(), dev.mapleclient.client.mod.PvpHooks.STACKS);
                tracker.end(config, 10_000 + i * 3000);
            }
            check("a used up item keeps its name and picture", tracker.lines().equals(java.util.List.of("-1 Golden Apple")) && tracker.pictures().stream().noneMatch(s -> ((net.minecraft.world.item.ItemStack) s).isEmpty()));
            tracker.setEnabled(config, false);
            // Every sound of this version, so that a kind whose names changed in an update is found.
            var kinds = new java.util.HashSet<String>();
            for (var id : net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.keySet()) { String kind = sounds.kindOf(id.getPath()); if (kind != null) kinds.add(kind); }
            check("every kind of sound exists in this version: " + kinds, kinds.size() == sounds.settings().size());
            mc.setScreen(MapleMenus.waypoints());
        });
        context.waitTicks(4);
        context.takeScreenshot("maple-waypoints");
        context.runOnClient(mc -> check("the page opens", mc.screen instanceof MapleModsScreen));
        context.setScreen(MapleTitleScreen::new);
    }

    /** How loud the game's sound engine would play this. */
    private static float engineVolume(net.minecraft.client.Minecraft mc, net.minecraft.client.resources.sounds.SoundInstance sound) {
        try {
            var engine = net.minecraft.client.sounds.SoundManager.class.getDeclaredField("soundEngine");
            engine.setAccessible(true);
            var volume = net.minecraft.client.sounds.SoundEngine.class.getDeclaredMethod("calculateVolume", net.minecraft.client.resources.sounds.SoundInstance.class);
            volume.setAccessible(true);
            return (float) volume.invoke(engine.get(mc.getSoundManager()), sound);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private static void verifyPackScreen(ClientGameTestContext context) {
        var packs = dev.mapleclient.client.mod.PvpHooks.PACKS;
        java.nio.file.Path folder = context.computeOnClient(mc -> mc.getResourcePackDirectory());
        String[] names = {"PvP Pack 10", "Faithful", "PvP Pack 2"};
        try {
            for (int i = 0; i < names.length; i++) {
                java.nio.file.Path pack = java.nio.file.Files.createDirectories(folder.resolve(names[i]));
                java.nio.file.Files.writeString(pack.resolve("pack.mcmeta"), "{\"pack\":{\"description\":\"Test pack\",\"min_format\":75,\"max_format\":75}}");
                java.nio.file.Files.setLastModifiedTime(pack, java.nio.file.attribute.FileTime.fromMillis(1_700_000_000_000L + i * 1000));
            }
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        context.runOnClient(mc -> packs.setEnabled(dev.mapleclient.client.mod.ClientModContext.INSTANCE.config(), true));
        context.setScreen(() -> new net.minecraft.client.gui.screens.packs.PackSelectionScreen(net.minecraft.client.Minecraft.getInstance().getResourcePackRepository(),
            repository -> { }, folder, net.minecraft.network.chat.Component.translatable("resourcePack.title")));
        context.waitTicks(4);
        context.runOnClient(mc -> check("the newest packs come first: " + shownPacks(mc), shownPacks(mc).equals(java.util.List.of("PvP Pack 2", "Faithful", "PvP Pack 10"))));
        context.takeScreenshot("packs-newest");
        context.runOnClient(mc -> {
            for (int i = 0; i < 2; i++) mc.screen.children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.Button b && b.getMessage().getString().startsWith("Sort: "))
                .map(c -> (net.minecraft.client.gui.components.Button) c).findFirst().orElseThrow().onPress(null);
            check("the button sorts by name: " + shownPacks(mc), shownPacks(mc).equals(java.util.List.of("Faithful", "PvP Pack 2", "PvP Pack 10")));
        });
        context.waitTicks(2);
        context.takeScreenshot("packs-names");
        context.runOnClient(mc -> {
            var config = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            dev.mapleclient.core.settings.ModSettings.reset(config, packs.id(), packs.settings());
            packs.setEnabled(config, false);
        });
        context.setScreen(MapleTitleScreen::new);
        try {
            for (String name : names) { java.nio.file.Files.delete(folder.resolve(name).resolve("pack.mcmeta")); java.nio.file.Files.delete(folder.resolve(name)); }
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
    }

    /** The packs of this test in the order the game's screen lists them. */
    private static java.util.List<String> shownPacks(net.minecraft.client.Minecraft mc) {
        return mc.screen.children().stream().filter(c -> c instanceof net.minecraft.client.gui.screens.packs.TransferableSelectionList).findFirst()
            .map(c -> ((net.minecraft.client.gui.screens.packs.TransferableSelectionList) c).children().stream()
                .map(row -> row.getNarration().getString()).map(text -> java.util.stream.Stream.of("PvP Pack 10", "PvP Pack 2", "Faithful").filter(text::contains).findFirst().orElse(null))
                .filter(java.util.Objects::nonNull).toList()).orElseThrow();
    }

    /** Placed heads are drawn or left out. The other hooks need a world, so here only their presence is checked. */
    private static void verifyLessClutter(ClientGameTestContext context) {
        check("the hooks for arrows, the chat and the crosshair are applied", hasHook("net.minecraft.client.renderer.entity.layers.StuckInBodyLayer", "maple$hideStuckArrows")
            && hasHook("net.minecraft.client.renderer.entity.EntityRenderDispatcher", "maple$hideLandedArrows")
            && hasHook("net.minecraft.client.multiplayer.ClientPacketListener", "maple$keepChat") && hasHook("net.minecraft.client.gui.Gui", "maple$crosshairView"));
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            var mod = dev.mapleclient.client.mod.PvpHooks.CLUTTER;
            var heads = dev.mapleclient.core.settings.ModSettings.find(mod.settings(), "heads");
            int usual = placedHead(mc);
            mod.setEnabled(cfg, true);
            int chosenNot = placedHead(mc);
            dev.mapleclient.core.settings.ModSettings.set(cfg, mod.id(), heads, "true");
            int hidden = placedHead(mc);
            dev.mapleclient.core.settings.ModSettings.set(cfg, mod.id(), heads, "false");
            mod.setEnabled(cfg, false);
            check("a placed head is left out only when chosen: " + usual + ", " + chosenNot + ", " + hidden, usual > 0 && chosenNot == usual && hidden == 0);
        });
    }

    /** How many parts the game draws for a head on a block. */
    private static int placedHead(net.minecraft.client.Minecraft mc) {
        var renderer = mc.getBlockEntityRenderDispatcher().getRenderer(new net.minecraft.world.level.block.entity.SkullBlockEntity(
            net.minecraft.core.BlockPos.ZERO, net.minecraft.world.level.block.Blocks.SKELETON_SKULL.defaultBlockState()));
        var state = new net.minecraft.client.renderer.blockentity.state.SkullBlockRenderState();
        state.skullType = net.minecraft.world.level.block.SkullBlock.Types.SKELETON;
        int[] parts = {0};
        var collector = (net.minecraft.client.renderer.SubmitNodeCollector) java.lang.reflect.Proxy.newProxyInstance(MapleScreenshotTest.class.getClassLoader(),
            new Class<?>[] {net.minecraft.client.renderer.SubmitNodeCollector.class}, (proxy, method, args) -> { parts[0]++; return null; });
        ((net.minecraft.client.renderer.blockentity.SkullBlockRenderer) (Object) renderer).submit(state, new com.mojang.blaze3d.vertex.PoseStack(), collector,
            new net.minecraft.client.renderer.state.CameraRenderState());
        return parts[0];
    }

    /** Fullscreen as a window without a border, changed over while it is open, and back to the usual window. */
    private static void verifyBorderless(ClientGameTestContext context) {
        var mod = dev.mapleclient.client.mod.PvpHooks.BORDERLESS;
        String usual = context.computeOnClient(MapleScreenshotTest::windowNow);
        context.runOnClient(mc -> { mod.setEnabled(dev.mapleclient.client.mod.ClientModContext.INSTANCE.config(), true); mc.getWindow().toggleFullScreen(); });
        context.waitTicks(10);
        String covering = context.computeOnClient(MapleScreenshotTest::windowNow);
        String screen = context.computeOnClient(mc -> { var mode = mc.getWindow().findBestMonitor().getCurrentMode(); return mode.getWidth() + "x" + mode.getHeight(); });
        check("fullscreen is a window without a border: " + usual + " / " + covering + " / " + screen, covering.equals("window, no border, " + screen));
        context.runOnClient(mc -> mod.setEnabled(dev.mapleclient.client.mod.ClientModContext.INSTANCE.config(), false));
        context.waitTicks(10);
        String exclusive = context.computeOnClient(MapleScreenshotTest::windowNow);
        check("without the mod the game takes the screen over: " + exclusive, exclusive.startsWith("screen"));
        context.runOnClient(mc -> mod.setEnabled(dev.mapleclient.client.mod.ClientModContext.INSTANCE.config(), true));
        context.waitTicks(10);
        check("and back", covering.equals(context.computeOnClient(MapleScreenshotTest::windowNow)));
        context.runOnClient(mc -> mc.getWindow().toggleFullScreen());
        context.waitTicks(10);
        String after = context.computeOnClient(MapleScreenshotTest::windowNow);
        context.runOnClient(mc -> mod.setEnabled(dev.mapleclient.client.mod.ClientModContext.INSTANCE.config(), false));
        check("the usual window is back: " + usual + " / " + after, after.equals(usual));
    }

    private static String windowNow(net.minecraft.client.Minecraft mc) {
        long window = mc.getWindow().handle();
        int[] w = {0}, h = {0};
        org.lwjgl.glfw.GLFW.glfwGetWindowSize(window, w, h);
        return (org.lwjgl.glfw.GLFW.glfwGetWindowMonitor(window) != 0 ? "screen" : "window")
            + (org.lwjgl.glfw.GLFW.glfwGetWindowAttrib(window, org.lwjgl.glfw.GLFW.GLFW_DECORATED) == 0 ? ", no border, " : ", border, ") + w[0] + "x" + h[0];
    }

    /** The pause menu needs a world, so this checks the hook and what a click does to the button. */
    private static void verifyLeaveGuard(ClientGameTestContext context) {
        check("the leave guard's hooks are applied", hasHook("net.minecraft.client.gui.screens.PauseScreen", "maple$leave") && hasHook("net.minecraft.client.gui.screens.PauseScreen", "maple$stopAsking"));
        context.runOnClient(mc -> {
            var config = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            var guard = dev.mapleclient.client.mod.PvpHooks.LEAVE;
            var button = net.minecraft.client.gui.components.Button.builder(net.minecraft.network.chat.Component.literal("Disconnect"), b -> { }).build();
            check("it stays out of the way while off", dev.mapleclient.client.mod.PvpHooks.mayLeave(button, false) && button.getMessage().getString().equals("Disconnect"));
            guard.setEnabled(config, true);
            check("the first click asks", !dev.mapleclient.client.mod.PvpHooks.mayLeave(button, false) && button.getMessage().getString().equals("Click again to leave"));
            check("the second one leaves", dev.mapleclient.client.mod.PvpHooks.mayLeave(button, false));
            guard.setEnabled(config, false);
        });
    }

    /**
     * The pause menu as a player sees it, over an empty background. Its buttons ask the player's connection for the server's links, so an
     * empty player and connection stand in while they are made.
     */
    private static void verifyPauseMenu(ClientGameTestContext context) {
        var cfg = context.computeOnClient(mc -> dev.mapleclient.core.config.MapleConfig.get(mc.gameDirectory.toPath()));
        var all = dev.mapleclient.core.theme.Appearance.settings();
        int guiScale = context.computeOnClient(mc -> mc.options.guiScale().get());
        for (int[] size : new int[][] {{1280, 720, 2}, {640, 480, 2}, {1280, 720, 3}, {854, 480, 2}}) for (String theme : new String[] {"Light", "Dark"}) {
            context.setScreen(MapleTitleScreen::new);
            context.getInput().resizeWindow(size[0], size[1]);
            context.getInput().setCursorPos(size[0] / 2.0, size[1] * 0.42);
            context.runOnClient(mc -> {
                dev.mapleclient.core.settings.ModSettings.set(cfg, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.settings.ModSettings.find(all, "theme"), theme);
                mc.options.guiScale().set(size[2]);
                mc.resizeDisplay();
                openPauseMenu(mc);
                var widgets = mc.screen.children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.AbstractWidget w && w.active)
                    .map(c -> (net.minecraft.client.gui.components.AbstractWidget) c).toList();
                check("the pause menu has its buttons and Maple's", widgets.size() >= 14);
                for (var a : widgets) for (var b : widgets)
                    check("nothing in the pause menu overlaps: " + a.getMessage().getString() + ", " + b.getMessage().getString(), a == b
                        || a.getX() >= b.getRight() || b.getX() >= a.getRight() || a.getY() >= b.getBottom() || b.getY() >= a.getBottom());
            });
            context.waitTicks(4);
            context.takeScreenshot("pause-" + size[0] + "-gui" + size[2] + "-" + theme.toLowerCase(java.util.Locale.ROOT));
        }
        context.runOnClient(mc -> {
            dev.mapleclient.core.settings.ModSettings.set(cfg, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.settings.ModSettings.find(all, "pausemenu"), "false");
            openPauseMenu(mc);
        });
        context.waitTicks(4);
        context.takeScreenshot("pause-minecraft");
        context.runOnClient(mc -> {
            mc.setScreen(new MapleTitleScreen());
            dev.mapleclient.core.settings.ModSettings.reset(cfg, dev.mapleclient.core.theme.Appearance.ID, all);
            mc.options.guiScale().set(guiScale);
            mc.resizeDisplay();
        });
    }

    private static void openPauseMenu(net.minecraft.client.Minecraft mc) {
        try {
            var field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            var unsafe = (sun.misc.Unsafe) field.get(null);
            var dialogs = new net.minecraft.core.MappedRegistry<>(net.minecraft.core.registries.Registries.DIALOG, com.mojang.serialization.Lifecycle.stable());
            dialogs.bindAllTagsToEmpty();
            dialogs.freeze();
            var player = (net.minecraft.client.player.LocalPlayer) unsafe.allocateInstance(net.minecraft.client.player.LocalPlayer.class);
            var connection = unsafe.allocateInstance(net.minecraft.client.multiplayer.ClientPacketListener.class);
            put(unsafe, player, net.minecraft.client.player.LocalPlayer.class, "connection", connection);
            put(unsafe, connection, net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl.class, "serverLinks", net.minecraft.server.ServerLinks.EMPTY);
            put(unsafe, connection, net.minecraft.client.multiplayer.ClientPacketListener.class, "registryAccess", new net.minecraft.core.RegistryAccess.ImmutableRegistryAccess(java.util.List.of(dialogs)).freeze());
            mc.player = player;
            var pause = new net.minecraft.client.gui.screens.PauseScreen(true);
            pause.init(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
            mc.screen = pause;
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        } finally {
            mc.player = null;
        }
    }

    private static void put(sun.misc.Unsafe unsafe, Object target, Class<?> owner, String name, Object value) throws ReflectiveOperationException {
        unsafe.putObject(target, unsafe.objectFieldOffset(owner.getDeclaredField(name)), value);
    }

    /** Without its buttons the pause menu opens without a world, and Maple's tabs are there. Joining a server needs a world to leave. */
    private static void verifyServerSwitcher(ClientGameTestContext context) {
        check("the hook that leaves the world first is applied", hasHook("net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen", "maple$leaveFirst"));
        verifyPauseMenu(context);
        context.setScreen(() -> new net.minecraft.client.gui.screens.PauseScreen(false));
        context.waitTicks(2);
        clickTab(context, 1);
        check("the Multiplayer tab of the pause menu opens the server list", context.computeOnClient(mc -> mc.screen instanceof JoinMultiplayerScreen));
        context.takeScreenshot("servers-from-pause-menu");
        context.runOnClient(mc -> mc.screen.onClose());
        context.waitTicks(2);
        check("one step leads back to the pause menu", context.computeOnClient(mc -> mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen));
    }

    /** Asks the real website, so it is not part of the normal run. Needs -Dmaple.dashboard.url=https://mapleclient.net/api/v1/client/dashboard. */
    private static void readWebsite(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            dev.mapleclient.core.config.MapleConfig.get(mc.gameDirectory.toPath()).put("onboarding.complete", "true");
            dev.mapleclient.client.ui.ServerRowArt.row("play.example.com").partner();
        });
        context.setScreen(MapleTitleScreen::new);
        for (int i = 0; i < 200 && (!dev.mapleclient.core.server.ServerRowsFixture.websiteAnswered()
            || !dev.mapleclient.core.dashboard.MapleDashboard.get().store().enabled()); i++) context.waitTicks(1);
        var dashboard = dev.mapleclient.core.dashboard.MapleDashboard.get();
        System.out.println("[maple-website] store " + dashboard.store().url() + ", partners " + dashboard.partners().size() + ", announcements " + dashboard.news().size());
        check("the website sent the dashboard", dashboard.store().enabled());
        check("the website sent the partner list", dev.mapleclient.core.server.ServerRowsFixture.websiteAnswered());
        context.waitTicks(3);
        context.takeScreenshot("website-title");
        check("the notifications open", context.computeOnClient(mc -> ((MapleTitleScreen) mc.screen).openNotificationsForTest()));
        context.waitTicks(3);
        context.takeScreenshot("website-announcements");
        context.setScreen(() -> new MapleDashboardScreen(null));
        context.waitTicks(20);
        context.takeScreenshot("website-dashboard");
        context.setScreen(MapleTitleScreen::new);
        context.waitTicks(3);
    }

    /** Minecraft's own server list, with a star, a banner and a flag where they belong, and exactly as Minecraft draws it where they don't. */
    private static void verifyServerList(ClientGameTestContext context) {
        String[] names = {"Bright Network", "Plain Partner", "Broken Banner", "Missing Banner", "Friends", "At Home", "Unknown Address"};
        try { dev.mapleclient.core.server.ServerRowsFixture.install(); } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        var asked = dev.mapleclient.core.server.ServerRowsFixture.ASKED;
        context.runOnClient(mc -> {
            dev.mapleclient.core.config.MapleConfig.get(mc.gameDirectory.toPath()).put("onboarding.complete", "true");
            var saved = emptyServerList(mc);
            for (String name : names) saved.add(new net.minecraft.client.multiplayer.ServerData(name, name.toLowerCase(java.util.Locale.ROOT).replaceFirst("^at ", "").split(" ")[0] + ".example.com", net.minecraft.client.multiplayer.ServerData.Type.OTHER), false);
            saved.save();
        });
        int guiScale = context.computeOnClient(mc -> mc.options.guiScale().get());
        for (int[] size : new int[][] {{1280, 720, 2}, {640, 480, 2}, {1280, 720, 3}, {1920, 1080, 4}}) {
            context.getInput().resizeWindow(size[0], size[1]);
            context.runOnClient(mc -> { mc.options.guiScale().set(size[2]); mc.resizeDisplay(); });
            context.setScreen(() -> new JoinMultiplayerScreen(null));
            context.waitTicks(2);
            answerServers(context);
            context.waitTicks(20);
            check("the list is Minecraft's own", context.computeOnClient(mc -> mc.screen.getClass() == JoinMultiplayerScreen.class && serverRows(mc).size() == names.length));
            context.runOnClient(mc -> {
                for (var entry : serverRows(mc)) {
                    var row = dev.mapleclient.client.ui.ServerRowArt.row(entry.getServerData().ip);
                    String name = entry.getServerData().name, code = row.country() == null ? "" : row.country().code;
                    check("the star of " + name, row.partner() == (name.endsWith("Network") || name.endsWith("Partner") || name.endsWith("Banner")));
                    check("the banner of " + name, (row.banner(entry.getContentWidth() * size[2], entry.getContentHeight() * size[2]) != null) == (name.equals("Bright Network") || name.equals("At Home")));
                    check("the country of " + name + " is " + code, code.equals(switch (name) {
                        case "Bright Network" -> "US";
                        case "Plain Partner" -> "DE";
                        case "Broken Banner" -> "CA";
                        case "Friends" -> "SA";
                        default -> "";
                    }));
                }
            });
            context.takeScreenshot("servers-" + size[0] + "-gui" + size[2]);
        }
        int before = asked.size();
        clickGui(context, button(context, "Refresh"), 0);
        context.waitTicks(20);
        check("a refresh asks for nothing again, but asked for " + asked.subList(before, asked.size()), asked.size() == before);
        check("each thing was asked for once, " + asked, asked.size() == new java.util.HashSet<>(asked).size());
        context.runOnClient(mc -> mc.screen.children().stream().filter(net.minecraft.client.gui.components.AbstractSelectionList.class::isInstance)
            .forEach(list -> ((net.minecraft.client.gui.components.AbstractSelectionList<?>) list).setScrollAmount(1000)));
        context.waitTicks(2);
        context.takeScreenshot("servers-end-of-the-list");
        context.runOnClient(mc -> mc.screen.children().stream().filter(net.minecraft.client.gui.components.AbstractSelectionList.class::isInstance)
            .forEach(list -> ((net.minecraft.client.gui.components.AbstractSelectionList<?>) list).setScrollAmount(0)));
        for (int part : new int[] {3, 100}) {
            int[] at = context.computeOnClient(mc -> {
                var first = serverRows(mc).get(0);
                int name = first.getContentX() + 35;
                return new int[] {part == 3 ? name + 3 : name + 14 + mc.font.width(first.getServerData().name) + 6, first.getContentY() + 4};
            });
            moveGui(context, at);
            context.waitTicks(2);
            context.takeScreenshot("servers-hint-" + (part == 3 ? "flag" : "star"));
        }
        dev.mapleclient.core.server.ServerRowsFixture.uninstall();
        context.getInput().resizeWindow(1280, 720);
        context.runOnClient(mc -> { mc.options.guiScale().set(guiScale); mc.resizeDisplay(); emptyServerList(mc).save(); });
        context.setScreen(MapleTitleScreen::new);
        context.waitTicks(3);
    }

    private static net.minecraft.client.multiplayer.ServerList emptyServerList(net.minecraft.client.Minecraft mc) {
        var list = new net.minecraft.client.multiplayer.ServerList(mc);
        list.load();
        while (list.size() > 0) list.remove(list.get(0));
        return list;
    }

    /** One server answers, the others can't be reached. */
    private static void answerServers(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            for (var entry : serverRows(mc)) {
                var data = entry.getServerData();
                boolean online = !data.name.startsWith("At") && !data.name.startsWith("Unknown");
                data.setState(online ? net.minecraft.client.multiplayer.ServerData.State.SUCCESSFUL : net.minecraft.client.multiplayer.ServerData.State.UNREACHABLE);
                data.ping = 42;
                data.status = online ? net.minecraft.network.chat.Component.literal("128/500").withColor(0xFFAAAAAA) : net.minecraft.network.chat.CommonComponents.EMPTY;
                data.motd = online ? net.minecraft.network.chat.Component.literal("\u00a7eYellow \u00a7fwhite \u00a7bAqua \u00a7aGreen \u00a7dPink \u00a7lbold\n\u00a77Gray and \u00a76gold on the second line")
                    : net.minecraft.network.chat.Component.translatable("multiplayer.status.cannot_connect").withColor(0xFFFF0000);
            }
        });
    }

    /** Adds, changes and deletes a server and joins one by its address, in pages that are Minecraft's own. */
    private static void verifyServerDialogs(ClientGameTestContext context) {
        try (var silent = new java.net.ServerSocket(0, 5, java.net.InetAddress.getLoopbackAddress())) {
            String address = "127.0.0.1:" + silent.getLocalPort();
            context.runOnClient(mc -> emptyServerList(mc).save());
            context.setScreen(() -> new JoinMultiplayerScreen(null));
            context.waitTicks(2);
            clickGui(context, button(context, "Add Server"), 0);
            check("adding a server needs an address", context.computeOnClient(mc -> mc.screen instanceof net.minecraft.client.gui.screens.ManageServerScreen && !widget(mc, "Done").active));
            clickGui(context, serverField(context, 1), 0);
            context.getInput().typeChars(address);
            context.waitTicks(2);
            context.takeScreenshot("server-add");
            clickGui(context, button(context, "Done"), 0);
            context.waitTicks(2);
            check("the server is in the list, " + address, context.computeOnClient(mc -> mc.screen instanceof JoinMultiplayerScreen && serverRows(mc).size() == 1 && serverRows(mc).get(0).getServerData().ip.equals(address)));
            Runnable select = () -> context.runOnClient(mc -> { for (var row : serverRows(mc)) ((net.minecraft.client.gui.components.AbstractSelectionList) serverList(mc)).setSelected(row); });
            select.run();
            clickGui(context, button(context, "Edit"), 0);
            clickGui(context, serverField(context, 0), 0);
            context.getInput().typeChars(" two");
            context.waitTicks(2);
            context.takeScreenshot("server-edit");
            clickGui(context, button(context, "Done"), 0);
            context.waitTicks(2);
            check("the new name is saved", context.computeOnClient(mc -> serverRows(mc).get(0).getServerData().name.endsWith(" two")));
            select.run();
            clickGui(context, button(context, "Delete"), 0);
            check("deleting asks first", context.computeOnClient(mc -> mc.screen.getClass() == net.minecraft.client.gui.screens.ConfirmScreen.class));
            context.takeScreenshot("server-delete");
            clickGui(context, button(context, "Delete"), 0);
            context.waitTicks(2);
            check("the server is gone", context.computeOnClient(mc -> serverRows(mc).isEmpty()));
            clickGui(context, button(context, "Direct Connection"), 0);
            context.runOnClient(mc -> mc.screen.children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.EditBox).forEach(c -> ((net.minecraft.client.gui.components.EditBox) c).setValue("")));
            context.getInput().typeChars(address);
            context.waitTicks(2);
            context.takeScreenshot("server-direct");
            clickGui(context, button(context, "Join Server"), 0);
            context.waitTicks(20);
            check("the game is connecting, " + context.computeOnClient(mc -> mc.screen), context.computeOnClient(mc -> mc.screen instanceof net.minecraft.client.gui.screens.ConnectScreen));
            context.takeScreenshot("server-connecting");
            clickGui(context, button(context, "Cancel"), 0);
            context.waitTicks(2);
            context.setScreen(() -> new net.minecraft.client.gui.screens.DisconnectedScreen(new JoinMultiplayerScreen(null), net.minecraft.network.chat.Component.translatable("connect.failed"),
                net.minecraft.network.chat.Component.literal("\u00a7cYou are not on the list.")));
            context.waitTicks(3);
            context.takeScreenshot("server-refused");
            clickGui(context, button(context, "Back to Server List"), 0);
            check("the way back leads to the list, " + context.computeOnClient(mc -> mc.screen), context.computeOnClient(mc -> mc.screen instanceof JoinMultiplayerScreen));
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        context.setScreen(MapleTitleScreen::new);
        context.waitTicks(3);
    }

    private static int[] serverField(ClientGameTestContext context, int number) {
        return context.computeOnClient(mc -> {
            var field = (net.minecraft.client.gui.components.EditBox) mc.screen.children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.EditBox).toList().get(number);
            return new int[] {field.getRight() - 4, field.getY() + field.getHeight() / 2};
        });
    }

    /** Pictures of the friends page (signed out, then with made-up friends), the wardrobe and the welcome page. */
    private static void capturePages(ClientGameTestContext context) {
        var cfg = context.computeOnClient(mc -> dev.mapleclient.core.config.MapleConfig.get(mc.gameDirectory.toPath()));
        var themes = dev.mapleclient.core.theme.Appearance.settings();
        for (int[] size : new int[][] {{1280, 720, 2}, {640, 480, 2}, {1280, 720, 4}}) for (String theme : new String[] {"Light", "Dark"}) {
            String name = size[0] + "-gui" + size[2] + "-" + theme.toLowerCase(java.util.Locale.ROOT);
            context.getInput().resizeWindow(size[0], size[1]);
            context.runOnClient(mc -> {
                dev.mapleclient.core.settings.ModSettings.set(cfg, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.settings.ModSettings.find(themes, "theme"), theme);
                mc.options.guiScale().set(size[2]);
                mc.resizeDisplay();
            });
            page(context, dev.mapleclient.client.MapleWelcomeScreen::new, "welcome-" + name);
            page(context, WardrobeScreen::new, "wardrobe-" + name);
            fakeSocial(false);
            page(context, SocialScreen::new, "social-out-" + name);
            fakeSocial(true);
            for (String tab : new String[] {"FRIENDS", "CHATS", "REQUESTS", "FIND", "BLOCKED", "PRIVACY"}) page(context, parent -> {
                var screen = new SocialScreen(parent);
                socialField(SocialScreen.class, screen, "activeSubTab", java.util.Arrays.stream(socialType("activeSubTab").getEnumConstants()).filter(v -> v.toString().equals(tab)).findFirst().orElseThrow());
                return screen;
            }, "social-" + tab.toLowerCase(java.util.Locale.ROOT) + "-" + name);
            page(context, parent -> new SocialScreen(parent).withConversation("c1"), "social-open-" + name);
            page(context, parent -> {
                var screen = new SocialScreen(parent).withConversation("c1");
                socialField(SocialScreen.class, screen, "reportMode", true);
                return screen;
            }, "social-report-" + name);
            context.runOnClient(mc -> {
                var report = socialValue(mc.screen, "report");
                socialField(report.getClass(), report, "category", 1);
                socialField(report.getClass(), report, "text", "Keeps writing insults in every chat, also after I asked to stop. It began yesterday on the build server and went on today.");
                mc.screen.resize(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
            });
            context.waitTicks(2);
            context.takeScreenshot("page-social-report-filled-" + name);
            context.runOnClient(mc -> {
                ((dev.mapleclient.client.ui.ReportForm) socialValue(mc.screen, "report")).sent();
                mc.screen.resize(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
            });
            context.waitTicks(2);
            context.takeScreenshot("page-social-report-sent-" + name);
            page(context, parent -> {
                var wardrobe = new WardrobeScreen(parent);
                wardrobe.init(net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScaledWidth(), net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScaledHeight());
                return new dev.mapleclient.client.ColorPickerScreen(wardrobe, "Accent colour", "#3B82F6", "#E25303", hex -> { });
            }, "picker-" + name);
            page(context, parent -> {
                var wardrobe = new WardrobeScreen(parent);
                wardrobe.init(net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScaledWidth(), net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScaledHeight());
                return new ValueEntryScreen(wardrobe, "Corner radius", "6", "6", 0, 14, "px", v -> { });
            }, "value-" + name);
        }
        fakeSocial(false);
        context.runOnClient(mc -> dev.mapleclient.core.settings.ModSettings.reset(cfg, dev.mapleclient.core.theme.Appearance.ID, themes));
        context.setScreen(MapleTitleScreen::new);
        context.waitTicks(3);
    }

    /** The report is typed and its reason chosen before it can be sent, "Block" asks once more, and typing agrees with what is measured. */
    private static void verifyReport(ClientGameTestContext context) {
        context.setScreen(() -> new SocialScreen(null).withConversation("c1"));
        context.waitTicks(2);
        clickGui(context, button(context, "Block"), 0);
        check("Block asks for a second click", context.computeOnClient(mc -> widget(mc, "Sure?") != null && widget(mc, "Block") == null));
        clickGui(context, button(context, "Report"), 0);
        check("an empty report can't be sent", !context.computeOnClient(mc -> widget(mc, "Send report").active));
        clickGui(context, button(context, "Scam"), 0);
        check("a report needs its text", !context.computeOnClient(mc -> widget(mc, "Send report").active));
        clickGui(context, button(context, "What happened"), 0);
        context.getInput().typeChars("Asked for my password");
        context.waitTicks(2);
        check("a reason and a text make a report", context.computeOnClient(mc -> widget(mc, "Send report").active
            && ((dev.mapleclient.client.ui.ReportForm) socialValue(mc.screen, "report")).text().equals("Asked for my password")));
        clickGui(context, button(context, "Cancel"), 0);
        check("Cancel goes back to the chat", context.computeOnClient(mc -> widget(mc, "Report") != null && widget(mc, "Send report") == null));
        context.runOnClient(mc -> {
            var box = new dev.mapleclient.client.ui.MapleEditBox(mc.font, 0, 0, 400, 12, net.minecraft.network.chat.Component.literal("test"));
            box.setBordered(false);
            box.setMaxLength(100);
            box.setValue("WWWWWW ill");
            int before = dev.mapleclient.client.ui.MapleUi.bodyWidth(mc.font, "WWWWWW");
            check("a field measures Maple's font, " + box.getScreenX(6) + " " + before + " " + mc.font.width("WWWWWW"), Math.abs(box.getScreenX(6) - before) <= 1 && Math.abs(before - mc.font.width("WWWWWW")) > 8);
            box.onClick(new net.minecraft.client.input.MouseButtonEvent(before + 1, 4, new net.minecraft.client.input.MouseButtonInfo(0, 0)), false);
            check("a click puts the caret between the right letters, was " + box.getCursorPosition(), box.getCursorPosition() == 6);
        });
    }

    private static net.minecraft.client.gui.components.AbstractWidget widget(net.minecraft.client.Minecraft mc, String name) {
        return mc.screen.children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.AbstractWidget w && w.getMessage().getString().equals(name))
            .map(c -> (net.minecraft.client.gui.components.AbstractWidget) c).findFirst().orElse(null);
    }

    private static int[] button(ClientGameTestContext context, String name) {
        return context.computeOnClient(mc -> {
            var w = widget(mc, name);
            if (w == null) throw new AssertionError("no \"" + name + "\" on " + mc.screen);
            return new int[] {w.getX() + w.getWidth() / 2, w.getY() + w.getHeight() / 2};
        });
    }

    /** In a small window: a row that is scrolled out of sight takes no clicks, and every privacy choice can be reached. */
    private static void verifyFriendsPage(ClientGameTestContext context) {
        int guiScale = context.computeOnClient(mc -> mc.options.guiScale().get());
        context.runOnClient(mc -> { mc.options.guiScale().set(4); mc.resizeDisplay(); });
        fakeSocial(true);
        context.setScreen(() -> new SocialScreen(null));
        context.waitTicks(2);
        var layout = (dev.mapleclient.core.layout.SocialLayout) context.computeOnClient(mc -> socialValue(mc.screen, "layout"));
        check("the small friends page shows icons", layout.iconTabs);
        clickGui(context, center(layout.tab(1)), 0);
        check("a tab opens its section", context.computeOnClient(mc -> socialValue(mc.screen, "activeSubTab").toString()).equals("CHATS"));
        context.runOnClient(mc -> { socialField(SocialScreen.class, mc.screen, "listScroll", 20f); socialField(SocialScreen.class, mc.screen, "listScrollTarget", 20f); });
        context.waitTicks(2);
        clickGui(context, center(layout.tab(5)), 0);
        check("a hidden row does not take the click on a tab", context.computeOnClient(mc -> socialValue(mc.screen, "selectedConversationId")) == null);
        check("the privacy section opens", context.computeOnClient(mc -> socialValue(mc.screen, "activeSubTab").toString()).equals("PRIVACY"));
        verifyReport(context);
        context.setScreen(() -> new SocialScreen(null));
        context.waitTicks(2);
        clickGui(context, center(layout.tab(5)), 0);
        context.runOnClient(mc -> socialField(SocialScreen.class, mc.screen, "listScrollTarget", 500f));
        context.waitTicks(20);
        context.runOnClient(mc -> check("the last privacy choice can be clicked", ((java.util.List<?>) socialValue(mc.screen, "hitActions")).stream()
            .filter(hit -> (int) socialValue(hit, "h") == 18 && (int) socialValue(hit, "w") > 60 && (int) socialValue(hit, "y") > layout.friendsList.y()).count() >= 2));
        fakeSocial(false);
        context.runOnClient(mc -> { mc.options.guiScale().set(guiScale); mc.resizeDisplay(); });
        context.setScreen(MapleTitleScreen::new);
        context.waitTicks(3);
    }

    private static int[] center(dev.mapleclient.core.layout.MenuLayout.Rect r) { return new int[] {r.x() + r.w() / 2, r.y() + r.h() / 2}; }

    private static Object socialValue(Object target, String field) {
        try {
            var f = target.getClass().getDeclaredField(field);
            f.setAccessible(true);
            return f.get(target);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    /** The title screen with its two menus, signed out and signed in, in Light and Dark and in small windows. */
    /** "Maple title screen" decides what the game's own title screen becomes, and what a Maple one becomes after the switch was turned off. */
    private static void verifyTitleChoice(ClientGameTestContext context) {
        var cfg = context.computeOnClient(mc -> dev.mapleclient.core.config.MapleConfig.get(mc.gameDirectory.toPath()));
        var all = dev.mapleclient.core.theme.Appearance.settings();
        var choice = dev.mapleclient.core.settings.ModSettings.find(all, "titlescreen");
        context.runOnClient(mc -> {
            cfg.put("onboarding.complete", "true");
            dev.mapleclient.core.settings.ModSettings.set(cfg, dev.mapleclient.core.theme.Appearance.ID, choice, "false");
            mc.setScreen(new MapleTitleScreen());
            check("Minecraft's own title screen shows when Maple's is off", mc.screen.getClass() == net.minecraft.client.gui.screens.TitleScreen.class);
        });
        context.waitTicks(3);
        context.takeScreenshot("title-minecraft");
        context.runOnClient(mc -> {
            var button = mc.screen.children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.AbstractWidget w && w.getMessage().getString().equals("Maple Client"))
                .map(c -> (net.minecraft.client.gui.components.AbstractWidget) c).findFirst().orElse(null);
            check("Minecraft's title screen has one button for Maple", button != null);
            for (var other : mc.screen.children())
                check("the Maple button covers nothing", other == button || !(other instanceof net.minecraft.client.gui.components.AbstractWidget w)
                    || w.getX() >= button.getRight() || w.getRight() <= button.getX() || w.getY() >= button.getBottom() || w.getBottom() <= button.getY());
            mc.screen.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(button.getX() + 5, button.getY() + 5, new net.minecraft.client.input.MouseButtonInfo(0, 0)), false);
            check("that button opens Maple Home", mc.screen instanceof MapleDashboardScreen);
            dev.mapleclient.core.settings.ModSettings.set(cfg, dev.mapleclient.core.theme.Appearance.ID, choice, "true");
            mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
            check("Maple's title screen shows when it is on", mc.screen instanceof MapleTitleScreen);
        });
    }

    private static void verifyWelcome(ClientGameTestContext context) {
        var cfg = context.computeOnClient(mc -> dev.mapleclient.core.config.MapleConfig.get(mc.gameDirectory.toPath()));
        for (int leave : new int[] {dev.mapleclient.core.ui.WelcomePage.MODS, dev.mapleclient.core.ui.WelcomePage.START}) {
            context.runOnClient(mc -> {
                cfg.put("onboarding.complete", "false");
                mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
                check("the first start shows the welcome page", mc.screen instanceof dev.mapleclient.client.MapleWelcomeScreen);
            });
            for (int look : new int[] {dev.mapleclient.core.ui.WelcomePage.DARK, dev.mapleclient.core.ui.WelcomePage.LIGHT}) {
                clickGui(context, welcomePart(context, look), 0);
                context.runOnClient(mc -> check("a look is applied and the page stays", mc.screen instanceof dev.mapleclient.client.MapleWelcomeScreen
                    && dev.mapleclient.core.theme.Appearance.distinctTheme(cfg).equals(dev.mapleclient.core.ui.WelcomePage.label(look))));
            }
            clickGui(context, welcomePart(context, leave), 0);
            context.waitTicks(2);
            context.runOnClient(mc -> {
                check("the welcome page shows once", !dev.mapleclient.core.ui.WelcomePage.wanted(cfg));
                if (leave == dev.mapleclient.core.ui.WelcomePage.MODS) {
                    check("Choose mods opens the mods, was " + mc.screen, !(mc.screen instanceof MapleTitleScreen) && !(mc.screen instanceof dev.mapleclient.client.MapleWelcomeScreen));
                    mc.screen.onClose();
                }
                check("then the title screen follows, was " + mc.screen, mc.screen instanceof MapleTitleScreen);
            });
        }
    }

    private static int[] welcomePart(ClientGameTestContext context, int part) {
        return context.computeOnClient(mc -> center(((dev.mapleclient.core.ui.WelcomePage) socialValue(mc.screen, "page")).part(part)));
    }

    private static void verifyTitleMenus(ClientGameTestContext context) {
        verifyWelcome(context);
        verifyTitleChoice(context);
        var cfg = context.computeOnClient(mc -> dev.mapleclient.core.config.MapleConfig.get(mc.gameDirectory.toPath()));
        var themes = dev.mapleclient.core.theme.Appearance.settings();
        int guiScale = context.computeOnClient(mc -> mc.options.guiScale().get());
        useDashboard(context, FIXTURE);
        for (int[] size : new int[][] {{1280, 720, 2}, {640, 480, 2}, {1280, 720, 4}}) for (String theme : new String[] {"Light", "Dark"}) {
            String name = size[0] + "-gui" + size[2] + "-" + theme.toLowerCase(java.util.Locale.ROOT);
            context.getInput().resizeWindow(size[0], size[1]);
            context.runOnClient(mc -> {
                dev.mapleclient.core.settings.ModSettings.set(cfg, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.settings.ModSettings.find(themes, "theme"), theme);
                mc.options.guiScale().set(size[2]);
                mc.resizeDisplay();
            });
            context.getInput().setCursorPos(2, 2);
            context.setScreen(MapleTitleScreen::new);
            context.waitTicks(4);
            context.takeScreenshot("title-" + name);
            for (boolean signedIn : new boolean[] {false, true}) {
                fakeSocial(signedIn);
                var off = dev.mapleclient.core.identity.MaplePlatformState.Snapshot.OFFLINE;
                if (signedIn) dev.mapleclient.core.identity.MaplePlatformState.setSnapshot(new dev.mapleclient.core.identity.MaplePlatformState.Snapshot(
                    true, "test-account", "Player", PLAIN_ID.toString(), true, false, null, "none", java.util.List.of(), java.util.List.of()));
                String state = signedIn ? "in-" : "out-";
                Object layout = context.computeOnClient(mc -> socialValue(mc.screen, "layout"));
                for (String menu : new String[] {"profile", "bell"}) {
                    int[] at = center((dev.mapleclient.core.layout.MenuLayout.Rect) socialValue(layout, menu));
                    String field = menu.equals("bell") ? "notificationTray" : "profileMenu";
                    clickGui(context, at, 0);
                    context.waitTicks(2);
                    check(menu + " opens its menu", context.computeOnClient(mc -> titleMenuOpen(mc.screen, field)));
                    context.takeScreenshot("title-" + menu + "-" + state + name);
                    clickGui(context, at, 0);
                    context.waitTicks(2);
                    check(menu + " closes its menu again", !context.computeOnClient(mc -> titleMenuOpen(mc.screen, field)));
                }
                dev.mapleclient.core.identity.MaplePlatformState.setSnapshot(off);
            }
        }
        useDashboard(context, null);
        fakeSocial(false);
        context.getInput().resizeWindow(1280, 720);
        context.runOnClient(mc -> {
            mc.options.guiScale().set(guiScale);
            mc.resizeDisplay();
            dev.mapleclient.core.settings.ModSettings.reset(cfg, dev.mapleclient.core.theme.Appearance.ID, themes);
        });
        context.setScreen(MapleTitleScreen::new);
        context.waitTicks(3);
    }

    /** Maple's title background appears, moves, stands still without animations or Maple-UI's part of it, and can be switched off. */
    private static void verifyTitleBackground(ClientGameTestContext context) {
        var cfg = context.computeOnClient(mc -> dev.mapleclient.core.config.MapleConfig.get(mc.gameDirectory.toPath()));
        var all = dev.mapleclient.core.theme.Appearance.settings();
        int guiScale = context.computeOnClient(mc -> mc.options.guiScale().get());
        context.setScreen(MapleTitleScreen::new);
        context.waitTicks(10);
        check("Minecraft's own title background is the default", context.computeOnClient(mc -> !dev.mapleclient.core.theme.Appearance.titleBackground(cfg) && !dev.mapleclient.client.render.SceneRenderer.covers()));
        context.runOnClient(mc -> dev.mapleclient.core.settings.ModSettings.set(cfg, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.settings.ModSettings.find(all, "titlebackground"), "Maple"));
        context.getInput().setCursorPos(640, 700);
        for (int[] size : new int[][] {{640, 480, 2}, {1280, 720, 2}, {1920, 1080, 3}, {1920, 720, 2}}) {
            context.getInput().resizeWindow(size[0], size[1]);
            context.runOnClient(mc -> {
                mc.options.guiScale().set(size[2]);
                mc.resizeDisplay();
            });
            context.setScreen(MapleTitleScreen::new);
            context.waitTicks(4);
            context.waitFor(mc -> dev.mapleclient.client.render.SceneRenderer.covers(), 200);
            context.takeScreenshot("title-background-" + size[0] + "x" + size[1] + "-gui" + size[2]);
        }
        context.waitTicks(60);
        context.takeScreenshot("title-background-later");
        for (String[] choice : new String[][] {{"animations", "false"}, {"titlebackground", "Minecraft"}}) {
            context.runOnClient(mc -> dev.mapleclient.core.settings.ModSettings.set(cfg, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.settings.ModSettings.find(all, choice[0]), choice[1]));
            context.waitTicks(4);
            context.takeScreenshot("title-background-" + choice[0] + "-" + choice[1].toLowerCase(java.util.Locale.ROOT));
        }
        check("switching it off frees Maple's pictures", context.computeOnClient(mc -> !dev.mapleclient.client.render.SceneRenderer.covers()));
        context.runOnClient(mc -> dev.mapleclient.core.settings.ModSettings.reset(cfg, dev.mapleclient.core.theme.Appearance.ID, all));
        // The switch can be reached on the Appearance page.
        context.setScreen(() -> MapleMenus.appearance(null));
        context.waitTicks(6);
        context.getInput().setCursorPos(1200, 500);
        context.getInput().scroll(-40);
        context.waitTicks(8);
        context.takeScreenshot("title-background-setting");
        context.setScreen(MapleTitleScreen::new);
        context.waitTicks(2);
        context.getInput().resizeWindow(1280, 720);
        context.runOnClient(mc -> {
            mc.options.guiScale().set(guiScale);
            mc.resizeDisplay();
        });
    }

    /** Makes the last good download this text, or none. */
    private static void useDashboard(ClientGameTestContext context, String json) {
        context.runOnClient(mc -> {
            var cache = mc.gameDirectory.toPath().resolve("config/maple-client/dashboard-cache.json");
            try {
                java.nio.file.Files.createDirectories(cache.getParent());
                if (json == null) java.nio.file.Files.deleteIfExists(cache);
                else java.nio.file.Files.writeString(cache, json);
            } catch (java.io.IOException e) { throw new IllegalStateException(e); }
            dev.mapleclient.core.dashboard.MapleDashboard.reloadForTest();
        });
    }

    private static boolean titleMenuOpen(Screen title, String field) {
        return socialValue(title, field) instanceof dev.mapleclient.client.ui.MapleNotificationTray tray ? tray.isOpen()
            : ((dev.mapleclient.client.ui.MapleProfileMenu) socialValue(title, field)).isOpen();
    }

    /** Shapes reach Minecraft as one element each, and the blur behind panels is a real blur the right way up. */
    private static void verifyShapes(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            var state = new net.minecraft.client.gui.render.state.GuiRenderState();
            var g = new net.minecraft.client.gui.GuiGraphics(mc, state, 0, 0);
            dev.mapleclient.client.ui.Gfx.fillRound(g, 10, 10, 60, 30, 6, 0xFF112233);
            dev.mapleclient.client.ui.Gfx.strokeRound(g, 10, 10, 60, 30, 6, 1, 0xFF445566);
            dev.mapleclient.client.ui.Gfx.shadow(g, 10, 10, 60, 30, 6, 8, 0x80000000);
            dev.mapleclient.client.ui.Gfx.horizontalGradient(g, 10, 50, 200, 4, 0xFF000000, 0xFFFFFFFF);
            g.enableScissor(0, 0, 400, 320);
            g.enableScissor(300, 300, 310, 310);
            dev.mapleclient.client.ui.Gfx.fillRound(g, 10, 10, 60, 30, 6, 0xFF112233);
            g.disableScissor();
            dev.mapleclient.client.ui.Gfx.fillRound(g, 390, 10, 60, 30, 6, 0xFF112233);
            g.disableScissor();
            dev.mapleclient.client.ui.Gfx.fillRound(g, 390, 60, 60, 30, 6, 0xFF112233);
            var areas = new java.util.ArrayList<net.minecraft.client.gui.navigation.ScreenRectangle>();
            state.forEachElement(e -> areas.add(e.bounds()), net.minecraft.client.gui.render.state.GuiRenderState.TraverseRange.ALL);
            check("each shape is one element, and none outside its clip: " + areas, areas.size() == 6);
            var panel = new net.minecraft.client.gui.navigation.ScreenRectangle(10, 10, 60, 30);
            check("the outer clip counts again once the inner one is closed: " + areas, areas.contains(new net.minecraft.client.gui.navigation.ScreenRectangle(390, 10, 10, 30))
                && areas.contains(new net.minecraft.client.gui.navigation.ScreenRectangle(390, 60, 60, 30)));
            check("a shape covers its own area: " + areas, java.util.Collections.frequency(areas, panel) == 2);
        });
        var pictures = new java.util.concurrent.atomic.AtomicInteger();
        context.runOnClient(mc -> {
            int w = 400, h = 300;
            var picture = new com.mojang.blaze3d.platform.NativeImage(w, h, false);
            // White in the left half of the lower part. Textures start at the bottom.
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) picture.setPixel(x, y, x < 200 && y < 100 ? 0xFFFFFFFF : 0xFF000000);
            var screen = new com.mojang.blaze3d.pipeline.TextureTarget("Maple blur test", w, h, false);
            com.mojang.blaze3d.systems.RenderSystem.getDevice().createCommandEncoder().writeToTexture(screen.getColorTexture(), picture);
            picture.close();
            try {
                var type = Class.forName("dev.mapleclient.client.nativeui.MapleUiBlurRenderer");
                var constructor = type.getDeclaredConstructor();
                constructor.setAccessible(true);
                var blur = (AutoCloseable) constructor.newInstance();
                var capture = type.getDeclaredMethod("capture", net.minecraft.client.Minecraft.class, com.mojang.blaze3d.pipeline.RenderTarget.class, int.class);
                capture.setAccessible(true);
                for (int radius : new int[] {3, 16}) {
                    Object backdrop = capture.invoke(blur, mc, screen, radius);
                    var field = backdrop.getClass().getDeclaredField("result");
                    field.setAccessible(true);
                    var result = (com.mojang.blaze3d.pipeline.RenderTarget) field.get(backdrop);
                    int half = w / result.width;
                    check("a wide blur is made at half size", half == (radius == 3 ? 1 : 2));
                    net.minecraft.client.Screenshot.takeScreenshot(result, image -> {
                        // Screenshots start at the top, so the white part is at the bottom left.
                        int[][] points = {{50, 280, 255}, {350, 280, 0}, {50, 20, 0}, {200, 280, 128}, {200 - radius / 2, 280, radius == 3 ? 170 : 191}, {50, 200, 128}};
                        for (int[] point : points) {
                            int red = image.getPixel(point[0] / half, point[1] / half) >> 16 & 0xFF;
                            check("blur " + radius + " at " + point[0] + "," + point[1] + " is " + red + " instead of " + point[2], Math.abs(red - point[2]) <= (radius == 3 ? 40 : 10));
                        }
                        image.close();
                        pictures.incrementAndGet();
                    });
                }
                blur.close();
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); } catch (Exception e) { throw new RuntimeException(e); }
            screen.destroyBuffers();
        });
        context.waitTicks(5);
        check("both blurred pictures were read back", pictures.get() == 2);
    }

    /**
     * Prints what one frame of each screen costs on the render thread: time, memory and GUI elements. It only covers building the frame,
     * which is Maple's part; Minecraft draws the elements afterwards. Run it on an idle machine and compare runs, not machines.
     */
    private static void measureScreens(ClientGameTestContext context) {
        context.getInput().resizeWindow(1280, 720);
        context.runOnClient(mc -> { mc.options.guiScale().set(2); mc.resizeDisplay(); dev.mapleclient.core.config.MapleConfig.get(mc.gameDirectory.toPath()).put("onboarding.complete", "true"); });
        fakeSocial(true);
        Map<String, Supplier<Screen>> screens = new LinkedHashMap<>();
        screens.put("vanilla options", () -> new net.minecraft.client.gui.screens.options.OptionsScreen(null, net.minecraft.client.Minecraft.getInstance().options));
        screens.put("title", () -> titleOver("Maple", true));
        screens.put("title-still", () -> titleOver("Maple", false));
        screens.put("title-minecraft", () -> titleOver("Minecraft", true));
        screens.put("dashboard", () -> new MapleDashboardScreen(null));
        screens.put("servers", () -> new JoinMultiplayerScreen(null));
        screens.put("wardrobe", () -> new WardrobeScreen(null));
        screens.put("friends", () -> new SocialScreen(null));
        screens.put("mods", () -> dev.mapleclient.client.MapleMenus.mods(null));
        screens.put("appearance", () -> dev.mapleclient.client.MapleMenus.appearance(null));
        screens.put("hud editor", () -> new HudEditorScreen(null, "fps"));
        // The widgets as they are drawn over the game, once with the values they show without a world and once with their examples.
        screens.put("hud", () -> new Screen(net.minecraft.network.chat.Component.empty()) {
            @Override public void render(net.minecraft.client.gui.GuiGraphics g, int mouseX, int mouseY, float tick) { dev.mapleclient.client.MapleHudSettings.render(g); }
            @Override public void renderBackground(net.minecraft.client.gui.GuiGraphics g, int mouseX, int mouseY, float tick) { }
        });
        screens.put("hud-examples", () -> new dev.mapleclient.client.ui.MapleScreen(net.minecraft.network.chat.Component.empty(), null) {
            @Override protected void drawSurfaces(net.minecraft.client.gui.GuiGraphics g, int mouseX, int mouseY, float tick, dev.mapleclient.core.theme.MapleTheme theme) { dev.mapleclient.client.MapleHudSettings.render(g); }
            @Override public void renderBackground(net.minecraft.client.gui.GuiGraphics g, int mouseX, int mouseY, float tick) { }
        });
        String profile = System.getenv("MAPLE_COST_PROFILE"), only = System.getenv("MAPLE_COST_ONLY");
        if (only != null) screens.keySet().retainAll(java.util.Arrays.asList(only.split(",")));
        Map<String, double[]> opened = new java.util.HashMap<>();
        for (int round = 0; round < 2; round++) for (var entry : screens.entrySet()) {
            boolean warmUp = round == 0;
            context.setScreen(() -> null);
            context.waitTicks(2);
            double[] open = context.computeOnClient(mc -> {
                long start = System.nanoTime();
                mc.setScreen(entry.getValue().get());
                long made = System.nanoTime();
                var gui = GuiCost.of(mc);
                gui.build(mc);
                gui.draw();
                return new double[] {(made - start) / 1e6, (System.nanoTime() - made) / 1e6};
            });
            opened.putIfAbsent(entry.getKey(), open);
            context.waitTicks(10);
            context.runOnClient(mc -> {
                var gui = GuiCost.of(mc);
                for (long end = System.nanoTime() + 2_000_000_000L; System.nanoTime() < end; gui.draw()) gui.build(mc);
                if (warmUp) return;
                jdk.jfr.Recording recording = null;
                if (profile != null) {
                    recording = new jdk.jfr.Recording();
                    recording.enable("jdk.ObjectAllocationSample").with("throttle", "3000/s").withStackTrace();
                    recording.enable("jdk.ExecutionSample").withPeriod(java.time.Duration.ofMillis(10)).withStackTrace();
                    recording.enable("jdk.NativeMethodSample").withPeriod(java.time.Duration.ofMillis(10)).withStackTrace();
                    recording.start();
                }
                double[] build = cost(recording == null ? 1 : 4, () -> gui.build(mc), gui::draw);
                gui.draw();
                if (recording != null) {
                    recording.stop();
                    try { recording.dump(java.nio.file.Path.of(profile, entry.getKey().replace(' ', '-') + ".jfr")); } catch (java.io.IOException e) { throw new IllegalStateException(e); }
                    recording.close();
                }
                double[] draw = cost(2, gui::draw, () -> gui.build(mc));
                double[] whole = cost(2, () -> {
                    gui.build(mc);
                    gui.draw();
                    org.lwjgl.opengl.GL11.glFinish();
                }, () -> { });
                double[] cold = opened.get(entry.getKey()), again = open;
                System.out.printf("[maple-cost] %-16s first open %.1f + %.1f ms, again %.1f + %.1f ms | page %.3f ms, p95 %.3f, %.0f KB | Minecraft %.3f ms, p95 %.3f, %.0f KB | finished %.2f ms | %s%n", entry.getKey(),
                    cold[0], cold[1], again[0], again[1], build[0], build[1], build[2], draw[0], draw[1], draw[2], whole[0], gui.counts(mc));
            });
        }
        fakeSocial(false);
        context.setScreen(() -> titleOver("Maple", true));
        context.waitTicks(3);
    }

    private static Screen titleOver(String background, boolean animated) {
        var config = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
        var all = dev.mapleclient.core.theme.Appearance.settings();
        dev.mapleclient.core.settings.ModSettings.set(config, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.settings.ModSettings.find(all, "titlebackground"), background);
        dev.mapleclient.core.settings.ModSettings.set(config, dev.mapleclient.core.theme.Appearance.ID, dev.mapleclient.core.settings.ModSettings.find(all, "animations"), String.valueOf(animated));
        return new MapleTitleScreen();
    }

    private static final long[] COST_TIMES = new long[200_000];

    /** Median and 95th percentile in milliseconds and the memory of one run in KB, over the given time. */
    private static double[] cost(int seconds, Runnable part, Runnable before) {
        var times = COST_TIMES;
        int runs = 0;
        long bytes = 0;
        for (long end = System.nanoTime() + seconds * 1_000_000_000L; System.nanoTime() < end && runs < times.length; runs++) {
            before.run();
            long used = GuiCost.THREADS.getCurrentThreadAllocatedBytes(), start = System.nanoTime();
            part.run();
            times[runs] = System.nanoTime() - start;
            bytes += GuiCost.THREADS.getCurrentThreadAllocatedBytes() - used;
        }
        java.util.Arrays.sort(times, 0, runs);
        return new double[] {times[runs / 2] / 1e6, times[runs * 95 / 100] / 1e6, bytes / 1024.0 / runs};
    }

    /** Runs one frame of a page through the game's own GUI renderer, in two parts: what Maple does, and what the game then does with it. */
    private record GuiCost(net.minecraft.client.gui.render.GuiRenderer renderer, net.minecraft.client.gui.render.state.GuiRenderState state, com.mojang.blaze3d.buffers.GpuBufferSlice fog) {
        static final com.sun.management.ThreadMXBean THREADS = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();

        static GuiCost of(net.minecraft.client.Minecraft mc) {
            var fog = (net.minecraft.client.renderer.fog.FogRenderer) read(mc.gameRenderer, "fogRenderer");
            return new GuiCost((net.minecraft.client.gui.render.GuiRenderer) read(mc.gameRenderer, "guiRenderer"), (net.minecraft.client.gui.render.state.GuiRenderState) read(mc.gameRenderer, "guiRenderState"),
                fog.getBuffer(net.minecraft.client.renderer.fog.FogRenderer.FogMode.NONE));
        }

        void build(net.minecraft.client.Minecraft mc) {
            state.reset();
            mc.screen.renderWithTooltipAndSubtitles(new net.minecraft.client.gui.GuiGraphics(mc, state, 2, 2), 2, 2, 0f);
        }

        void draw() { renderer.render(fog); }

        String counts(net.minecraft.client.Minecraft mc) {
            build(mc);
            int[] elements = new int[2];
            state.forEachElement(e -> elements[0]++, net.minecraft.client.gui.render.state.GuiRenderState.TraverseRange.ALL);
            state.forEachText(e -> elements[1]++);
            try {
                var prepare = renderer.getClass().getDeclaredMethod("prepare");
                prepare.setAccessible(true);
                prepare.invoke(renderer);
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
            var draws = (java.util.List<?>) read(renderer, "draws");
            int indices = 0;
            for (Object draw : draws) indices += (int) read(draw, "indexCount");
            String counts = elements[0] + " elements, " + elements[1] + " texts, " + draws.size() + " draws, " + indices / 6 + " quads";
            draws.clear();
            ((java.util.List<?>) read(renderer, "meshesToDraw")).clear();
            state.reset();
            return counts;
        }

        private static Object read(Object from, String field) {
            try {
                var f = from.getClass().getDeclaredField(field);
                f.setAccessible(true);
                return f.get(from);
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        }
    }

    private static void page(ClientGameTestContext context, java.util.function.Function<Screen, Screen> screen, String name) {
        context.setScreen(() -> screen.apply(null));
        context.waitTicks(4);
        context.takeScreenshot("page-" + name);
    }

    private static Class<?> socialType(String field) {
        try { return SocialScreen.class.getDeclaredField(field).getType(); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    private static void socialField(Class<?> owner, Object target, String field, Object value) {
        try {
            var f = owner.getDeclaredField(field);
            f.setAccessible(true);
            f.set(target, value);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    private static void fakeSocial(boolean signedIn) {
        var client = dev.mapleclient.client.bridge.MapleSocialClient.class;
        var friends = new java.util.ArrayList<dev.mapleclient.client.bridge.MapleSocialClient.FriendItem>();
        var chats = new java.util.ArrayList<dev.mapleclient.client.bridge.MapleSocialClient.ConversationItem>();
        String[] names = {"Alder", "Birch_Builder", "ALongNameOf16Char", "Cedar", "Willow", "Rowan", "Hazel", "Juniper"};
        for (int i = 0; signedIn && i < names.length; i++) {
            var card = card(names[i], i);
            var presence = new dev.mapleclient.client.bridge.MapleSocialClient.Presence(card.minecraftUuid(), i == 0 ? "online" : i == 1 ? "away" : i == 2 ? "dnd" : "offline", i < 3 ? "mod" : null,
                i == 0 ? "bright-network.example.com" : null, "2026-12-28T10:00:00Z", null, false);
            friends.add(new dev.mapleclient.client.bridge.MapleSocialClient.FriendItem("f" + i, "2026-12-01T10:00:00Z", card, presence));
            if (i < 4) chats.add(new dev.mapleclient.client.bridge.MapleSocialClient.ConversationItem("c" + (i + 1), card.minecraftUuid(), card, presence, "m1", i == 0 ? "Want to join the server later today, around eight?" : "See you!",
                "2026-12-28T1" + i + ":00:00Z", i == 1 ? 3 : 0, null, null, i != 3, i == 3 ? "This player only accepts messages from friends." : null, "2026-12-28T10:00:00Z"));
        }
        var requests = !signedIn ? dev.mapleclient.client.bridge.MapleSocialClient.FriendRequestsList.EMPTY : new dev.mapleclient.client.bridge.MapleSocialClient.FriendRequestsList(
            java.util.List.of(new dev.mapleclient.client.bridge.MapleSocialClient.FriendRequestItem("r1", "incoming", "pending", "a", "b", "2026-12-28T10:00:00Z", card("Maple_Fan", 20))),
            java.util.List.of(new dev.mapleclient.client.bridge.MapleSocialClient.FriendRequestItem("r2", "outgoing", "pending", "b", "c", "2026-12-28T10:00:00Z", card("Sycamore", 21))));
        var messages = new java.util.ArrayList<dev.mapleclient.client.bridge.MapleSocialClient.DmMessageItem>();
        String[] texts = {"Hi! Are you building tonight?", "Yes, I'm finishing the roof of the big hall. It takes longer than I thought because of all the stairs.", "Nice", "Want to join the server later today, around eight?"};
        for (int i = 0; i < texts.length; i++) messages.add(new dev.mapleclient.client.bridge.MapleSocialClient.DmMessageItem("m" + i, "c1", i % 2 == 0 ? card("Alder", 0).minecraftUuid() : "me", "x", texts[i], null, "2026-12-28T10:0" + i + ":00Z"));
        socialField(client, null, "signedIn", signedIn);
        socialField(client, null, "selfUuidNormalized", signedIn ? "me" : "");
        socialField(client, null, "friends", java.util.List.copyOf(friends));
        socialField(client, null, "conversations", java.util.List.copyOf(chats));
        socialField(client, null, "requests", requests);
        socialField(client, null, "friendLimit", signedIn ? new dev.mapleclient.client.bridge.MapleSocialClient.FriendLimitMetadata(8, 50, 42, false, false) : dev.mapleclient.client.bridge.MapleSocialClient.FriendLimitMetadata.UNKNOWN);
        socialField(client, null, "blocks", signedIn ? java.util.List.of(new dev.mapleclient.client.bridge.MapleSocialClient.BlockItem(card("Spammer", 30).minecraftUuid(), "spam", "2026-12-28T10:00:00Z", card("Spammer", 30))) : java.util.List.of());
        try {
            var f = client.getDeclaredField("MESSAGES_BY_CONVERSATION");
            f.setAccessible(true);
            @SuppressWarnings("unchecked") var pages = (Map<String, Object>) f.get(null);
            pages.clear();
            if (signedIn) pages.put("c1", new dev.mapleclient.client.bridge.MapleSocialClient.MessagesPage("c1", java.util.List.copyOf(messages), false, null, null));
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    private static dev.mapleclient.client.bridge.MapleSocialClient.PlayerCard card(String name, int id) {
        return new dev.mapleclient.client.bridge.MapleSocialClient.PlayerCard(new java.util.UUID(0x4000L, 0x8000000000000000L + id).toString(), name, id < 2, null, id == 0, null);
    }

    private static net.minecraft.client.gui.screens.multiplayer.ServerSelectionList serverList(net.minecraft.client.Minecraft mc) {
        return (net.minecraft.client.gui.screens.multiplayer.ServerSelectionList) mc.screen.children().stream().filter(c -> c instanceof net.minecraft.client.gui.screens.multiplayer.ServerSelectionList).findFirst().orElseThrow();
    }

    private static java.util.List<net.minecraft.client.gui.screens.multiplayer.ServerSelectionList.OnlineServerEntry> serverRows(net.minecraft.client.Minecraft mc) {
        var rows = new java.util.ArrayList<net.minecraft.client.gui.screens.multiplayer.ServerSelectionList.OnlineServerEntry>();
        for (var row : serverList(mc).children()) if (row instanceof net.minecraft.client.gui.screens.multiplayer.ServerSelectionList.OnlineServerEntry online) rows.add(online);
        return rows;
    }

    /** Clicks a tab of the strip at the top. */
    private static void clickTab(ClientGameTestContext context, int index) {
        int[] at = context.computeOnClient(mc -> {
            var tabs = mc.screen.children().stream().filter(c -> c.getClass().getName().endsWith("MapleChrome$TabTile"))
                .map(c -> (net.minecraft.client.gui.components.AbstractWidget) c).toList();
            check("the tab works", tabs.get(index).active);
            double k = mc.getWindow().getGuiScale();
            return new int[] {(int) ((tabs.get(index).getX() + tabs.get(index).getWidth() / 2) * k), (int) ((tabs.get(index).getY() + tabs.get(index).getHeight() / 2) * k)};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.getInput().pressMouse(0);
        context.waitTicks(3);
    }

    private static void verifyChatSlide(ClientGameTestContext context) {
        String chatClass = "net.minecraft.client.gui.components.ChatComponent";
        check("the chat's slide hooks are applied", hasHook(chatClass, "maple$slide") && hasHook(chatClass, "maple$moveDown") && hasHook(chatClass, "maple$moveBack"));
        context.runOnClient(mc -> {
            var config = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            var mod = dev.mapleclient.client.mod.PvpHooks.CHAT;
            var slide = dev.mapleclient.core.settings.ModSettings.find(mod.settings(), "slide");
            var chat = mc.gui.getChat();
            mod.setEnabled(config, true);
            chat.addMessage(net.minecraft.network.chat.Component.literal("one"));
            check("the chat stays put by default", dev.mapleclient.client.mod.PvpHooks.chatSlide() == 0);
            dev.mapleclient.core.settings.ModSettings.set(config, mod.id(), slide, "true");
            chat.clearMessages(true);
            chat.addMessage(net.minecraft.network.chat.Component.literal("two"));
            float moved = dev.mapleclient.client.mod.PvpHooks.chatSlide();
            check("it moves up from below: " + moved, moved > 0 && moved <= 36);
            dev.mapleclient.core.settings.ModSettings.set(config, mod.id(), slide, "false");
            mod.setEnabled(config, false);
            chat.clearMessages(true);
        });
    }

    private static void verifyTallTooltip(ClientGameTestContext context) {
        check("the tooltip hooks are applied", hasHook("net.minecraft.client.gui.GuiGraphics", "maple$placeTooltip") && hasHook("net.minecraft.client.MouseHandler", "maple$scroll"));
        var mod = dev.mapleclient.client.mod.PvpHooks.TOOLTIPS;
        context.runOnClient(mc -> mod.setEnabled(dev.mapleclient.client.mod.ClientModContext.INSTANCE.config(), true));
        context.setScreen(() -> new net.minecraft.client.gui.screens.Screen(net.minecraft.network.chat.Component.empty()) {
            @Override public void render(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float delta) {
                g.fill(0, 0, width, height, 0xFF405060);
                var lines = new java.util.ArrayList<net.minecraft.network.chat.Component>();
                for (int i = 1; i <= 60; i++) lines.add(net.minecraft.network.chat.Component.literal("Line " + i));
                g.setComponentTooltipForNextFrame(font, lines, 100, 100);
            }
        });
        context.waitTicks(4);
        context.takeScreenshot("tooltip-tall");
        context.getInput().scroll(-5);
        context.waitTicks(4);
        context.takeScreenshot("tooltip-tall-scrolled");
        context.runOnClient(mc -> mod.setEnabled(dev.mapleclient.client.mod.ClientModContext.INSTANCE.config(), false));
    }

    /** Shows the game's own title and tab list ping on a bare screen, as the game draws them and with the mods on. */
    private static void verifyTitleAndPing(ClientGameTestContext context) {
        String tab = "net.minecraft.client.gui.components.PlayerTabOverlay";
        check("the tab list hooks are applied", hasHook(tab, "maple$pingRoom") && hasHook(tab, "maple$ping") && hasHook(tab, "maple$header") && hasHook(tab, "maple$footer"));
        check("the title hooks are applied", hasHook("net.minecraft.client.gui.Gui", "maple$hideTitle") && hasHook("net.minecraft.client.gui.Gui", "maple$titleSize"));
        context.getInput().resizeWindow(1280, 720);
        for (boolean on : new boolean[] {false, true}) {
            context.runOnClient(mc -> {
                mc.options.guiScale().set(2);
                mc.resizeDisplay();
                var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
                dev.mapleclient.client.mod.PvpHooks.TITLES.setEnabled(cfg, on);
                dev.mapleclient.client.mod.PvpHooks.TAB_LIST.setEnabled(cfg, on);
                mc.gui.setTimes(0, 1000, 0);
                mc.gui.setSubtitle(net.minecraft.network.chat.Component.literal("A subtitle under it"));
                mc.gui.setTitle(net.minecraft.network.chat.Component.literal("A long title from the server"));
            });
            context.setScreen(() -> new net.minecraft.client.gui.screens.Screen(net.minecraft.network.chat.Component.empty()) {
                @Override public void render(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float delta) {
                    g.fill(0, 0, width, height, 0xFF405060);
                    try {
                        var title = net.minecraft.client.gui.Gui.class.getDeclaredMethod("renderTitle", net.minecraft.client.gui.GuiGraphics.class, net.minecraft.client.DeltaTracker.class);
                        title.setAccessible(true);
                        title.invoke(minecraft.gui, g, net.minecraft.client.DeltaTracker.ZERO);
                        var info = new net.minecraft.client.multiplayer.PlayerInfo(new com.mojang.authlib.GameProfile(new java.util.UUID(1, 2), "Maple"), false);
                        var latency = net.minecraft.client.multiplayer.PlayerInfo.class.getDeclaredMethod("setLatency", int.class);
                        latency.setAccessible(true);
                        latency.invoke(info, 87);
                        var ping = net.minecraft.client.gui.components.PlayerTabOverlay.class.getDeclaredMethod("renderPingIcon", net.minecraft.client.gui.GuiGraphics.class,
                            int.class, int.class, int.class, net.minecraft.client.multiplayer.PlayerInfo.class);
                        ping.setAccessible(true);
                        g.fill(40, 40, 140, 48, 0x40FFFFFF);
                        ping.invoke(minecraft.gui.getTabList(), g, 100, 40, 40, info);
                    } catch (ReflectiveOperationException e) { throw new AssertionError("the game's title or ping could not be drawn", e); }
                }
            });
            context.waitTicks(3);
            context.takeScreenshot("title-and-ping-" + (on ? "maple" : "game"));
        }
        context.runOnClient(mc -> {
            var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
            dev.mapleclient.client.mod.PvpHooks.TITLES.setEnabled(cfg, false);
            dev.mapleclient.client.mod.PvpHooks.TAB_LIST.setEnabled(cfg, false);
            mc.gui.clearTitles();
        });
    }

    /** Has the game draw the outline of a made-up block through its own method, since no world loads here. */
    private static void verifyFilledBlock(net.minecraft.client.Minecraft mc) {
        var cfg = dev.mapleclient.client.mod.ClientModContext.INSTANCE.config();
        var mod = dev.mapleclient.client.mod.PvpHooks.BLOCK_OUTLINE;
        var level = new net.minecraft.client.renderer.state.LevelRenderState();
        level.cameraRenderState.pos = new net.minecraft.world.phys.Vec3(0.5, 1, 0.5);
        level.blockOutlineRenderState = new net.minecraft.client.renderer.state.BlockOutlineRenderState(new net.minecraft.core.BlockPos(0, 0, 3), false, false,
            net.minecraft.world.phys.shapes.Shapes.block());
        java.util.Map<String, Integer> drawn = new java.util.HashMap<>();
        var fill = net.minecraft.client.renderer.rendertype.RenderTypes.debugFilledBox();
        var buffers = new net.minecraft.client.renderer.MultiBufferSource.BufferSource(new com.mojang.blaze3d.vertex.ByteBufferBuilder(4096), new java.util.LinkedHashMap<>()) {
            @Override public com.mojang.blaze3d.vertex.VertexConsumer getBuffer(net.minecraft.client.renderer.rendertype.RenderType type) {
                drawn.merge(type == fill ? "fill" : "lines", 1, Integer::sum);
                return super.getBuffer(type);
            }
        };
        try {
            var draw = net.minecraft.client.renderer.LevelRenderer.class.getDeclaredMethod("renderBlockOutline", net.minecraft.client.renderer.MultiBufferSource.BufferSource.class,
                com.mojang.blaze3d.vertex.PoseStack.class, boolean.class, net.minecraft.client.renderer.state.LevelRenderState.class);
            draw.setAccessible(true);
            // Fabric API listens to this method too and looks the block up in the world being drawn.
            for (var field : net.minecraft.client.renderer.LevelRenderer.class.getDeclaredFields()) {
                if (!field.getType().getSimpleName().equals("WorldRenderContextImpl")) continue;
                field.setAccessible(true);
                var state = field.getType().getDeclaredField("worldRenderState");
                state.setAccessible(true);
                state.set(field.get(mc.levelRenderer), level);
            }
            mod.setEnabled(cfg, true);
            draw.invoke(mc.levelRenderer, buffers, new com.mojang.blaze3d.vertex.PoseStack(), false, level);
            check("the block outline draws lines and no sides by default", drawn.equals(java.util.Map.of("lines", 1)));
            drawn.clear();
            for (var s : mod.settings()) if (s.key().equals("fill")) dev.mapleclient.core.settings.ModSettings.set(cfg, mod.id(), s, "true");
            draw.invoke(mc.levelRenderer, buffers, new com.mojang.blaze3d.vertex.PoseStack(), false, level);
            check("the block outline draws filled sides and lines", drawn.equals(java.util.Map.of("fill", 1, "lines", 1)));
            drawn.clear();
            for (var s : mod.settings()) if (s.key().equals("show")) dev.mapleclient.core.settings.ModSettings.set(cfg, mod.id(), s, "false");
            draw.invoke(mc.levelRenderer, buffers, new com.mojang.blaze3d.vertex.PoseStack(), false, level);
            check("the sides stay when the lines are hidden", drawn.equals(java.util.Map.of("fill", 1)));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("the game's block outline could not be drawn", e);
        } finally {
            for (var s : mod.settings()) dev.mapleclient.core.settings.ModSettings.set(cfg, mod.id(), s, s.defaultValue());
            mod.setEnabled(cfg, false);
        }
    }

    private static boolean hasHook(String className) { return hasHook(className, "maple$prefixVerified"); }

    private static boolean hasHook(String className, String handler) {
        try {
            for (var m : Class.forName(className).getDeclaredMethods()) if (m.getName().contains(handler)) return true;
            return false;
        } catch (ClassNotFoundException e) { return false; }
    }

    private static void spawnRemote(net.minecraft.client.Minecraft mc, java.util.UUID id, String name, double side) {
        try {
            var profile = new com.mojang.authlib.GameProfile(id, name);
            Class<?> type = Class.forName("net.minecraft.client.player.RemotePlayer");
            var remote = (net.minecraft.world.entity.Entity) type.getConstructor(net.minecraft.client.multiplayer.ClientLevel.class, com.mojang.authlib.GameProfile.class).newInstance(mc.level, profile);
            var look = mc.player.getLookAngle();
            var forward = new net.minecraft.world.phys.Vec3(look.x, 0, look.z).normalize();
            var right = new net.minecraft.world.phys.Vec3(-forward.z, 0, forward.x);
            var pos = mc.player.position().add(forward.scale(4)).add(right.scale(side * 1.5));
            remote.setPos(pos.x, pos.y, pos.z);
            boolean added = false;
            for (var m : mc.level.getClass().getMethods()) {
                var p = m.getParameterTypes();
                if (!m.getName().equals("addEntity") && !m.getName().equals("addPlayer")) continue;
                if (p.length == 1 && p[0].isAssignableFrom(remote.getClass())) { m.invoke(mc.level, remote); added = true; break; }
                if (p.length == 2 && p[0] == int.class && p[1].isAssignableFrom(remote.getClass())) { m.invoke(mc.level, 9000 + (int) (side * 10), remote); added = true; break; }
            }
            check("a remote player could be added to the test world", added);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    private static String nameTagOf(net.minecraft.client.Minecraft mc, net.minecraft.world.entity.Entity entity) {
        try {
            var renderer = mc.getEntityRenderDispatcher().getRenderer(entity);
            var method = net.minecraft.client.renderer.entity.EntityRenderer.class.getDeclaredMethod("getNameTag", net.minecraft.world.entity.Entity.class);
            method.setAccessible(true);
            return ((net.minecraft.network.chat.Component) method.invoke(renderer, entity)).getString();
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    /**
     * Phase 1 performance prototype: times how long Maple spends issuing its own draw calls per frame on three screens at 1280x720,
     * GUI scale 2. The numbers are printed to the log as "[maple-perf]" lines. They are CPU time on the CI machine's software
     * renderer, so they say nothing about a player's GPU; the draw-operation counts per frame are meaningful on any machine.
     */
    private static void measurePerformance(ClientGameTestContext context, Map<String, Supplier<Screen>> screens) {
        context.runOnClient(mc -> dev.mapleclient.core.perf.PerfMeter.setEnabled(true));
        for (String name : new String[] {"menu", "menu-fps", "menu-profiles", "rust-ui"}) {
            Supplier<Screen> screenFactory = screens.get(name);
            if (screenFactory == null) {
                System.out.println("[maple-perf] screen=" + name + " skipped: optional screen is unavailable");
                continue;
            }
            context.setScreen(screenFactory);
            context.waitTicks(10);
            context.runOnClient(mc -> dev.mapleclient.core.perf.PerfMeter.MENU.clear());
            context.waitTicks(200);
            context.runOnClient(mc -> System.out.println("[maple-perf] screen=" + name + " 1280x720 gui2: " + dev.mapleclient.core.perf.PerfMeter.MENU.stats()));
        }
        context.runOnClient(mc -> dev.mapleclient.core.perf.PerfMeter.setEnabled(false));
    }

    private static void verifyRustUi(ClientGameTestContext context) {
        boolean nativeAvailable = MapleUiNative.available();
        System.out.println("[maple-ui-path] nativeAvailable=" + nativeAvailable
            + " nativeRequired=" + Boolean.getBoolean("maple.ui.native.required")
            + " fallbackRequired=" + Boolean.getBoolean("maple.ui.fallback.required"));
        if (Boolean.getBoolean("maple.ui.native.required")) {
            check("the packaged Rust library loads for native-required qualification", nativeAvailable);
        }
        if (Boolean.getBoolean("maple.ui.fallback.required")) {
            check("the Java fallback is active for fallback-required qualification", !nativeAvailable);
        }
        if (!nativeAvailable) return;
        context.setScreen(() -> new MapleUiRustDemoScreen(null));
        context.waitTicks(4);
        context.runOnClient(mc -> {
            var screen = (MapleUiRustDemoScreen) mc.screen;
            check("the optional Rust library created a live Minecraft UI session", screen.hasNativeSession());
        });
        context.takeScreenshot("maple-ui-components-default-1280x720-gui2");
        context.getInput().pressKey(Keys.TAB);
        context.waitTick();
        context.runOnClient(mc -> check("Rust button receives keyboard focus", ((MapleUiRustDemoScreen) mc.screen).nativeFocused()));
        context.takeScreenshot("maple-ui-components-keyboard-focus-1280x720-gui2");
        context.getInput().pressKey(Keys.ENTER);
        context.waitTick();
        context.runOnClient(mc -> check("Enter activates the Rust button", ((MapleUiRustDemoScreen) mc.screen).nativeActivationCount() == 1));
        clickGui(context, new int[] {24, 56}, 0);
        context.getInput().releaseMouse(0);
        context.waitTick();
        context.runOnClient(mc -> check("the primary button responds to Minecraft mouse input", ((MapleUiRustDemoScreen) mc.screen).nativeActivationCount() == 2));
        context.takeScreenshot("maple-ui-components-mouse-activated-1280x720-gui2");

        clickGui(context, new int[] {20, 90}, 0);
        context.getInput().releaseMouse(0);
        context.runOnClient(mc -> check("Minecraft text input reaches the Rust text field", ((MapleUiRustDemoScreen) mc.screen).typeTextForTest("Maple")));
        context.waitTick();
        context.takeScreenshot("maple-ui-components-text-entry-1280x720-gui2");

        clickGui(context, new int[] {504, 90}, 0);
        context.getInput().releaseMouse(0);
        context.waitTick();
        context.takeScreenshot("maple-ui-components-dropdown-open-1280x720-gui2");
        clickGui(context, new int[] {504, 132}, 0);
        context.getInput().releaseMouse(0);
        context.waitTick();
        context.takeScreenshot("maple-ui-components-dropdown-selected-1280x720-gui2");

        clickGui(context, new int[] {20, 276}, 1);
        context.getInput().releaseMouse(1);
        context.waitTick();
        context.takeScreenshot("maple-ui-components-context-menu-1280x720-gui2");
        clickGui(context, new int[] {20, 297}, 0);
        context.getInput().releaseMouse(0);

        moveGui(context, new int[] {170, 276});
        context.waitTicks(3);
        context.takeScreenshot("maple-ui-components-tooltip-1280x720-gui2");

        clickGui(context, new int[] {24, 312}, 0);
        context.getInput().releaseMouse(0);
        context.waitTicks(2);
        context.takeScreenshot("maple-ui-components-dialog-1280x720-gui2");
        context.getInput().pressKey(Keys.ESCAPE);
        context.waitTick();

        context.runOnClient(mc -> check("scrolling changes the nested list", ((MapleUiRustDemoScreen) mc.screen).scrollForTest(100, 214, -1.0)));
        context.waitTick();
        context.takeScreenshot("maple-ui-components-scrolled-list-1280x720-gui2");

        // Capture the lower component catalog independently from the nested list so every reusable widget is visible.
        context.setScreen(() -> new MapleUiRustDemoScreen(null));
        context.waitTicks(2);
        context.runOnClient(mc -> check("the Rust showcase lower section scrolls at GUI scale 2",
            ((MapleUiRustDemoScreen) mc.screen).scrollForTest(610, 340, -100.0)));
        context.waitTick();
        context.takeScreenshot("maple-ui-components-lower-1280x720-gui2");

        context.setScreen(() -> new MapleUiRustDemoScreen(null));
        context.waitTicks(2);
        context.runOnClient(mc -> {
            var screen = (MapleUiRustDemoScreen) mc.screen;
            for (int index = 0; index < 24; index++) screen.tabForTest(false);
            check("keyboard focus scrolls clipped showcase controls into view", screen.scrollOffsetForTest() > 0.0f);
        });
        context.takeScreenshot("maple-ui-components-keyboard-scrolled-1280x720-gui2");

        context.getInput().resizeWindow(1280, 720);
        context.runOnClient(mc -> {
            mc.options.guiScale().set(1);
            mc.resizeDisplay();
        });
        context.setScreen(() -> new MapleUiRustDemoScreen(null));
        context.waitTicks(3);
        context.takeScreenshot("maple-ui-components-default-1280x720-gui1");

        context.getInput().resizeWindow(1920, 1080);
        context.runOnClient(mc -> {
            mc.options.guiScale().set(3);
            mc.resizeDisplay();
        });
        context.setScreen(() -> new MapleUiRustDemoScreen(null));
        context.waitTicks(3);
        context.takeScreenshot("maple-ui-components-default-1920x1080-gui3");

        // The scale-4 logical viewport is intentionally short; verify that the whole nested showcase remains reachable.
        context.runOnClient(mc -> {
            mc.options.guiScale().set(4);
            mc.resizeDisplay();
        });
        context.setScreen(() -> new MapleUiRustDemoScreen(null));
        context.waitTicks(3);
        context.runOnClient(mc -> check("the compact Rust showcase scrolls at GUI scale 4",
            ((MapleUiRustDemoScreen) mc.screen).scrollForTest(80, 150, -8.0)));
        context.waitTick();
        context.takeScreenshot("maple-ui-components-scrolled-gui4-1920x1080");
        context.getInput().resizeWindow(1280, 720);
        context.runOnClient(mc -> mc.resizeDisplay());
        context.setScreen(() -> new MapleUiRustDemoScreen(null));
        context.waitTicks(3);
        context.takeScreenshot("maple-ui-components-compact-1280x720-gui4");
        context.runOnClient(mc -> check("compact GUI scale 4 content remains scrollable",
            ((MapleUiRustDemoScreen) mc.screen).scrollForTest(90, 140, -100.0)));
        context.waitTick();
        context.takeScreenshot("maple-ui-components-compact-scrolled-1280x720-gui4");
        context.getInput().resizeWindow(1280, 720);
        context.runOnClient(mc -> {
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
        });
        context.setScreen(() -> new MapleUiRustDemoScreen(null));
        context.waitTicks(2);
    }

    private static void check(String what, boolean ok) { if (!ok) throw new IllegalStateException("Profile check failed: " + what); }

    private static final String FIXTURE = """
        {"schema":1,"revision":1,
         "partners":[
           {"id":"fixture-network","name":"Fixture Network","address":"127.0.0.1:25598","tagline":"CI fixture","order":1},
           {"id":"fixture-minigames","name":"Fixture Minigames","address":"127.0.0.1:25597","tagline":"CI fixture","order":2}],
         "advertised":{"partnerId":"fixture-network","startButton":true,"label":"START"},
         "news":[
           {"id":"n1","title":"Beta applications are open","body":"Tell us what you play and which computer you use, and help to find the last bugs.","url":"https://mapleclient.net/news"},
           {"id":"n2","title":"An announcement without a link and with a title that is much too long for one line","body":"Short."}]}
        """;
}
