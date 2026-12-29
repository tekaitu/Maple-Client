package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.input.GameAction;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.EffectInfo;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.pvp.*;
import dev.mapleclient.core.settings.ColorValue;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PvpModsTest {
    private TestContext ctx;

    @BeforeEach void setUp() { ModRegistry.reset(); HudElementRegistry.reset(); ctx = new TestContext(); ModRegistry.bind(ctx); }
    @AfterEach void tearDown() { ModRegistry.reset(); HudElementRegistry.reset(); }

    // ---- CPS ----------------------------------------------------------------------------------------------------------------

    @Test void clickCounterCountsPressesInTheLastSecondOnly() {
        ClickCounter c = new ClickCounter();
        c.press(0); c.press(100); c.press(900);
        assertEquals(3, c.count(900));
        assertEquals(2, c.count(1050), "the press at 0 is older than a second");
        assertEquals(0, c.count(3000));
    }

    @Test void holdingTheKeyIsOnePressNotManyAndEachRisingEdgeCounts() {
        ClickCounter c = new ClickCounter();
        for (int i = 0; i < 10; i++) c.sample(true, i * 10);
        assertEquals(1, c.count(100), "a held button is one click");
        c.sample(false, 110); c.sample(true, 120); c.sample(false, 130); c.sample(true, 140);
        assertEquals(3, c.count(150));
    }

    @Test void clickCounterNeverGrowsPastItsCapacity() {
        ClickCounter c = new ClickCounter();
        for (int i = 0; i < 500; i++) c.press(i);
        assertTrue(c.count(500) <= 64);
    }

    @Test void cpsShowsLeftAndOptionallyRight() {
        CpsMod m = new CpsMod();
        ctx.down.add(GameAction.ATTACK);
        assertEquals("1", m.value(ctx, 0));
        ctx.down.clear();
        m.value(ctx, 50);
        ctx.down.add(GameAction.ATTACK); ctx.down.add(GameAction.USE);
        assertEquals("2", m.value(ctx, 100));
        ModSettings.set(ctx.config(), "cps", ModSettings.find(m.settings(), "right"), "true");
        assertEquals("2 | 1", m.value(ctx, 150));
    }

    @Test void cpsHasNoActivityOutsideAWorld() {
        CpsMod m = new CpsMod();
        ctx.inWorld = false;
        ctx.down.add(GameAction.ATTACK);
        assertEquals("0", m.value(ctx, 0));
    }

    // ---- Coordinates ---------------------------------------------------------------------------------------------------------

    @Test void facingNamesTheCompassDirection() {
        assertEquals("S", Facing.of(0)); assertEquals("W", Facing.of(90)); assertEquals("N", Facing.of(180)); assertEquals("E", Facing.of(270));
        assertEquals("E", Facing.of(-90)); assertEquals("N", Facing.of(540)); assertEquals("SW", Facing.of(45)); assertEquals("S", Facing.of(359));
    }

    @Test void coordinatesUseFloorLikeTheGameAndCanShowDecimals() {
        assertEquals("-1", CoordinatesMod.num(-0.5, false));
        assertEquals("12", CoordinatesMod.num(12.9, false));
        assertEquals("-0.5", CoordinatesMod.num(-0.5, true));
        assertEquals("12.9", CoordinatesMod.num(12.99, true));
    }

    @Test void coordinatesLayoutsAndFacing() {
        CoordinatesMod m = new CoordinatesMod();
        ctx.px = 10.5; ctx.py = 64; ctx.pz = -3.2; ctx.yaw = 180f;
        assertEquals(Arrays.asList("10, 64, -4 N"), m.lines(ctx));
        MapleConfig c = ctx.config();
        ModSettings.set(c, "coordinates", ModSettings.find(m.settings(), "layout"), "Stacked");
        ModSettings.set(c, "coordinates", ModSettings.find(m.settings(), "direction"), "false");
        assertEquals(Arrays.asList("X: 10", "Y: 64", "Z: -4"), m.lines(ctx));
        assertTrue(m.height() > 0 && m.width() > 0);
    }

    @Test void coordinatesShowSampleValuesOutsideAWorld() {
        ctx.inWorld = false;
        assertFalse(new CoordinatesMod().lines(ctx).get(0).isEmpty());
    }

    // ---- Potion effects ------------------------------------------------------------------------------------------------------

    @Test void effectTimeAndLevelFormatting() {
        assertEquals("1:23", EffectTime.format(20 * 83));
        assertEquals("0:07", EffectTime.format(20 * 7 + 5));
        assertEquals("**:**", EffectTime.format(-1));
        assertEquals("I", EffectTime.level(0)); assertEquals("IV", EffectTime.level(3)); assertEquals("12", EffectTime.level(11));
    }

    @Test void potionEffectsListsRealEffectsAndCapsTheRows() {
        PotionEffectsMod m = new PotionEffectsMod();
        for (int i = 0; i < 12; i++) ctx.effects.add(new EffectInfo("E" + i, i, 20 * 30, true));
        assertEquals(8, m.shown(ctx).size());
        assertEquals("E1 II  0:30", m.row(ctx.effects.get(1), false));
        assertEquals("E1 0:30", m.row(ctx.effects.get(1), true));
        ctx.effects.clear();
        assertTrue(m.shown(ctx).isEmpty());
        assertTrue(m.height() > 0, "an empty list still has a size so it can be moved in the editor");
        ctx.editing = true;
        assertEquals(3, m.shown(ctx).size(), "examples while arranging widgets in a world with no effects");
        assertEquals("speed", m.shown(ctx).get(0).sprite());
        ctx.editing = false;
        ctx.inWorld = false;
        assertEquals(3, m.shown(ctx).size(), "sample effects in menus");
    }

    @Test void pingColoursTheNumberByLatencyAndFpsNamesItselfInTheAccentColour() {
        assertEquals(0xFF5BE37D, PingMod.latencyColor(20));
        assertEquals(0xFFFFE45C, PingMod.latencyColor(80));
        assertEquals(0xFFFF9A3C, PingMod.latencyColor(150));
        assertEquals(0xFFFF5C5C, PingMod.latencyColor(400));
        assertEquals(0, PingMod.latencyColor(-1));
        FpsMod fps = new FpsMod();
        ModRegistry.register(fps);
        TestContext.Rec rec = new TestContext.Rec();
        ctx.fps = 144;
        fps.render(rec, 0, 0, 0, ctx);
        assertEquals("FPS : 144", rec.line());
        assertEquals(dev.mapleclient.core.theme.MapleTheme.current(ctx.config()).accent, (int) rec.textColors.get(rec.texts.indexOf("FPS")), "the name uses the accent colour");
        assertEquals(0xFFFFFFFF, (int) rec.textColors.get(rec.texts.indexOf("144")), "the number is white");
    }

    @Test void draggableHudModsAreRealHudElements() {
        for (HudMod m : new HudMod[] {new CpsMod(), new CoordinatesMod(), new PotionEffectsMod()}) {
            ModRegistry.register(m);
            HudElementRegistry.register(m);
        }
        assertTrue(HudElementRegistry.find("cps").isPresent() && HudElementRegistry.find("coordinates").isPresent() && HudElementRegistry.find("potion_effects").isPresent());
        TestContext.Rec rec = new TestContext.Rec();
        for (HudElement e : HudElementRegistry.all()) e.render(rec, 10, 10, 0f, ctx);
        assertEquals(0, rec.depth);
        assertFalse(rec.texts.isEmpty());
    }

    @Test void hitboxesStartLikeTheGamesOwnDisplayAndFollowTheSettings() {
        HitboxesMod m = new HitboxesMod();
        MapleConfig c = ctx.config();
        List<Setting> s = m.settings();
        assertEquals(0xFFFFFFFF, m.argb(c), "white and solid by default");
        for (HitboxesMod.Kind k : HitboxesMod.Kind.values()) assertTrue(m.shows(c, k), "every kind is shown by default: " + k);
        assertTrue(m.eyeLine(c));
        assertTrue(m.lookLine(c));
        ModSettings.set(c, "hitboxes", ModSettings.find(s, "color"), "#5AA9FF");
        ModSettings.set(c, "hitboxes", ModSettings.find(s, "opacity"), "50");
        ModSettings.set(c, "hitboxes", ModSettings.find(s, "width"), "4");
        ModSettings.set(c, "hitboxes", ModSettings.find(s, "hostile"), "false");
        ModSettings.set(c, "hitboxes", ModSettings.find(s, "eyeline"), "false");
        assertEquals(0x7F5AA9FF, m.argb(c) & 0xFFFFFFFF, "colour at half opacity");
        assertEquals(4, m.lineWidth(c));
        assertFalse(m.shows(c, HitboxesMod.Kind.HOSTILE));
        assertTrue(m.shows(c, HitboxesMod.Kind.PLAYER));
        assertFalse(m.eyeLine(c));
        ModSettings.set(c, "hitboxes", ModSettings.find(s, "width"), "99");
        assertEquals(10, m.lineWidth(c), "a hand-edited width stays inside the slider range");
    }

    // ---- Crosshair ------------------------------------------------------------------------------------------------------------

    @Test void hitColorStartsExactlyLikeTheGamesOwnFlashAndFollowsTheSettings() {
        HitColorMod m = new HitColorMod();
        MapleConfig c = ctx.config();
        assertEquals(HitColorMod.vanillaArgb(), m.argb(c), "defaults equal the game's own red");
        List<Setting> s = m.settings();
        ModSettings.set(c, "hit_color", ModSettings.find(s, "color"), "#5AA9FF");
        ModSettings.set(c, "hit_color", ModSettings.find(s, "strength"), "50");
        assertEquals(0x7F5AA9FF, m.argb(c), "alpha is the share of the entity's own texture");
        assertEquals(0.5f, m.strength(c));
        ModSettings.set(c, "hit_color", ModSettings.find(s, "strength"), "100");
        assertEquals(0x015AA9FF, m.argb(c), "the strongest flash hides the texture and is not mistaken for no flash");
        assertFalse(m.defaultEnabled());
    }

    @Test void aLatchHoldsAKeyUntilItIsPressedAgain() {
        KeyLatch latch = new KeyLatch();
        latch.update(true, 1);
        assertTrue(latch.held());
        latch.update(true, 0);
        assertTrue(latch.held(), "stays held without the key");
        latch.update(true, 2);
        assertTrue(latch.held(), "two presses in one tick cancel out");
        latch.update(true, 1);
        assertFalse(latch.held());
        latch.update(true, 1);
        latch.update(false, 0);
        assertFalse(latch.held(), "switching the module off lets go");
        latch.update(false, 1);
        latch.update(true, 0);
        assertFalse(latch.held(), "presses while the module is off do not count");
        latch.update(true, 1);
        latch.release();
        assertFalse(latch.held());
    }

    @Test void crosshairStartsAsAThinWhitePlusLikeTheGamesOwn() {
        MapleConfig c = ctx.config();
        TestContext.Rec r = new TestContext.Rec();
        CrosshairMod.draw(r, 100, 100, c);
        assertEquals(4, r.fills, "four arms and no outline by default");
        List<Setting> s = new CrosshairMod().settings();
        assertEquals("false", ModSettings.get(c, "crosshair", s, "outline"));
        assertEquals("0", ModSettings.get(c, "crosshair", s, "gap"));
        assertEquals("1", ModSettings.get(c, "crosshair", s, "thickness"));
        assertEquals("#FFFFFF", ModSettings.get(c, "crosshair", s, "color"));
    }

    @Test void colourOptionsAreFreeAndOldNamesStillWork() {
        Setting text = HudColors.setting();
        assertEquals(Setting.Kind.COLOR, text.kind());
        assertEquals("#FFFFFF", text.normalize(null));
        assertEquals("#12AB9F", text.normalize("#12ab9f"), "any hex colour is kept, upper-cased");
        assertEquals("#FF5A5A", text.normalize("Red"), "an old colour name becomes its hex value");
        assertEquals("#FFFFFF", text.normalize("not a colour"), "garbage falls back to the default");
        assertEquals("#000000", HudColors.backgroundSetting().normalize("Black"));
        assertEquals(0xFF12AB9F, HudColors.argb("#12AB9F"));
        assertEquals(0xFF1B1E24, HudColors.background("Graphite"));
    }

    @Test void drawnShapeOptionsAreDisabledWhileTheShapeIsNative() {
        MapleConfig c = ctx.config();
        List<Setting> s = new CrosshairMod().settings();
        assertFalse(ModSettings.active(c, "crosshair", s, ModSettings.find(s, "thickness")), "thickness is for drawn shapes");
        assertTrue(ModSettings.active(c, "crosshair", s, ModSettings.find(s, "scale")), "native size is for the native shape");
        ModSettings.set(c, "crosshair", ModSettings.find(s, "style"), CrosshairMod.CIRCLE);
        assertTrue(ModSettings.active(c, "crosshair", s, ModSettings.find(s, "thickness")));
        assertFalse(ModSettings.active(c, "crosshair", s, ModSettings.find(s, "scale")));
    }

    @Test void hsvRoundTripsAndKnowsThePrimaries() {
        assertEquals(0xFF0000, ColorValue.fromHsv(0, 1, 1));
        assertEquals(0x00FF00, ColorValue.fromHsv(120, 1, 1));
        assertEquals(0x0000FF, ColorValue.fromHsv(240, 1, 1));
        assertEquals(0xFFFFFF, ColorValue.fromHsv(0, 0, 1));
        for (int rgb : new int[] {0xE25303, 0x12AB9F, 0x808080, 0x010203, 0xFEDCBA}) {
            float[] h = ColorValue.toHsv(rgb);
            int back = ColorValue.fromHsv(h[0], h[1], h[2]);
            for (int sh = 0; sh <= 16; sh += 8) assertTrue(Math.abs(((back >> sh) & 0xFF) - ((rgb >> sh) & 0xFF)) <= 1, "round trip of " + Integer.toHexString(rgb));
        }
        assertEquals("#00000A", ColorValue.hex(10));
    }

    @Test void keystrokesOffersStyleAndPressedColour() {
        List<Setting> s = new KeystrokesMod().settings();
        assertEquals("Modern", ModSettings.get(ctx.config(), "keystrokes", s, "style"));
        assertEquals("#FFFFFF", ModSettings.get(ctx.config(), "keystrokes", s, "pressed"));
    }

    @Test void crosshairDrawsFourArmsAndACentreDotAsChosen() {
        MapleConfig c = ctx.config();
        List<Setting> s = new CrosshairMod().settings();
        ModSettings.set(c, "crosshair", ModSettings.find(s, "outline"), "false");
        TestContext.Rec cross = new TestContext.Rec();
        CrosshairMod.draw(cross, 100, 100, c);
        assertEquals(4, cross.fills, "four arms");
        ModSettings.set(c, "crosshair", ModSettings.find(s, "style"), CrosshairMod.CROSS_DOT);
        TestContext.Rec both = new TestContext.Rec();
        CrosshairMod.draw(both, 100, 100, c);
        assertEquals(5, both.fills);
        ModSettings.set(c, "crosshair", ModSettings.find(s, "style"), CrosshairMod.DOT);
        TestContext.Rec dot = new TestContext.Rec();
        CrosshairMod.draw(dot, 100, 100, c);
        assertEquals(1, dot.fills);
        ModSettings.set(c, "crosshair", ModSettings.find(s, "outline"), "true");
        TestContext.Rec outlined = new TestContext.Rec();
        CrosshairMod.draw(outlined, 100, 100, c);
        assertEquals(2, outlined.fills, "the outline is drawn under the dot");
        ModSettings.set(c, "crosshair", ModSettings.find(s, "style"), CrosshairMod.CIRCLE);
        TestContext.Rec ring = new TestContext.Rec();
        CrosshairMod.draw(ring, 100, 100, c);
        assertTrue(ring.masks > 0, "the circle is drawn with rounded corners");
    }

    // ---- Zoom -----------------------------------------------------------------------------------------------------------------

    @Test void zoomEasesInHoldsAndReturnsToNormal() {
        ZoomState z = new ZoomState();
        assertFalse(z.active());
        float f = 1f;
        for (int i = 0; i < 60; i++) f = z.update(true, 0.3f, true, 0.016f);
        assertEquals(0.3f, f, 0.01f);
        assertTrue(z.active());
        for (int i = 0; i < 120; i++) f = z.update(false, 0.3f, true, 0.016f);
        assertEquals(1f, f, 0.001f);
        assertFalse(z.active());
    }

    @Test void zoomWithoutSmoothingSnapsAndClampsItsTarget() {
        ZoomState z = new ZoomState();
        assertEquals(0.5f, z.update(true, 0.5f, false, 0.016f), 0.0001f);
        assertEquals(0.1f, z.update(true, 0.0f, false, 0.016f), 0.0001f);
        assertEquals(1f, z.update(false, 0.5f, false, 0.016f), 0.0001f);
    }

    @Test void zoomSettingsComeFromTheConfig() {
        ZoomMod m = new ZoomMod();
        assertEquals(0.3f, m.target(ctx.config()), 0.0001f);
        ModSettings.set(ctx.config(), "zoom", ModSettings.find(m.settings(), "level"), "50");
        assertEquals(0.5f, m.target(ctx.config()), 0.0001f);
        ModSettings.set(ctx.config(), "zoom", ModSettings.find(m.settings(), "level"), "999");
        assertEquals(0.9f, m.target(ctx.config()), 0.0001f, "out-of-range values are clamped");
    }

    // ---- The rest of the PvP set ------------------------------------------------------------------------------------------------

    @Test void lowFireAndToggleSprintReadTheirOptions() {
        LowFireMod fire = new LowFireMod();
        assertEquals(0.25f, fire.offset(ctx.config()), 0.0001f);
        ToggleSprintMod t = new ToggleSprintMod();
        assertTrue(t.sprint(ctx.config()));
        assertFalse(t.sneak(ctx.config()));
        ModSettings.set(ctx.config(), "toggle_sprint", ModSettings.find(t.settings(), "sneak"), "true");
        assertTrue(t.sneak(ctx.config()));
    }

    @Test void nametagIsOnByDefaultAndItsOptionControlsYourOwnName() {
        dev.mapleclient.core.player.NametagMod m = new dev.mapleclient.core.player.NametagMod();
        MapleConfig c = ctx.config();
        assertTrue(m.available());
        assertTrue(m.enabled(c), "the Nametag module starts on");
        assertTrue(m.showOwn(c), "and shows your own name by default");
        assertTrue(m.recognizable(c), "other Maple players see you by default");
        ModSettings.set(c, "nametag", ModSettings.find(m.settings(), "recognizable"), "false");
        assertFalse(m.recognizable(c), "and you can hide from them");
        assertEquals(java.util.Arrays.asList("own", "serverown", "servermark", "recognizable"), m.settings().stream().map(Setting::key).sorted(java.util.Comparator.comparingInt(java.util.Arrays.asList("own", "serverown", "servermark", "recognizable")::indexOf)).toList(),
            "the leaf on Minecraft's own nametags is not an option");
        assertTrue(m.showOwn(c, false, false));
        assertFalse(m.showOwn(c, true, false), "a name the server hides from everybody stays hidden");
        assertFalse(m.showOwn(c, false, true), "the server draws it already");
        assertTrue(m.marksServerNames(c));
        ModSettings.set(c, "nametag", ModSettings.find(m.settings(), "serverown"), "Both");
        assertTrue(m.showOwn(c, true, true));
        ModSettings.set(c, "nametag", ModSettings.find(m.settings(), "servermark"), "false");
        assertFalse(m.marksServerNames(c));
        ModSettings.set(c, "nametag", ModSettings.find(m.settings(), "own"), "false");
        assertFalse(m.showOwn(c));
        assertFalse(m.showOwn(c, false, false));
        ModSettings.set(c, "nametag", ModSettings.find(m.settings(), "own"), "true");
        assertTrue(m.isCoreProtected(), "core Maple nametag identity cannot be disabled");
        m.setEnabled(c, false);
        assertTrue(m.enabled(c), "core-protected Nametag module remains active");
        assertTrue(m.showOwn(c), "and third-person own-nametag option still applies");
        assertTrue(m.description().contains("leaf"));
    }

    @Test void formatChoicesPreviewHowTheyWillLook() {
        FpsMod fps = new FpsMod();
        Setting format = ModSettings.find(fps.settings(), "format");
        assertEquals("(144)", fps.preview(format, FormatTemplate.PARENTHESES).text);
        assertEquals("144", fps.preview(format, FormatTemplate.PLAIN).text);
        assertEquals("FPS : 144", fps.preview(format, FormatTemplate.MAPLE).text);
        assertEquals("FPS", fps.preview(format, FormatTemplate.MAPLE).accent, "the name is accent coloured in the Maple style");
        assertEquals("", fps.preview(format, FormatTemplate.PLAIN).accent);
        PingMod ping = new PingMod();
        Setting pf = ModSettings.find(ping.settings(), "format");
        assertEquals("Ping : 32 ms", ping.preview(pf, FormatTemplate.MAPLE).text);
        assertEquals("32 ms", ping.preview(pf, FormatTemplate.SUFFIX).text);
        assertNull(fps.preview(ModSettings.find(fps.settings(), "labelcolor"), "x"), "only the format option has previews");
    }

    @Test void everyPvpModuleIsAvailableOffByDefaultAndHasAUniqueId() {
        List<MapleMod> all = Arrays.<MapleMod>asList(new CpsMod(), new CoordinatesMod(), new PotionEffectsMod(), new CrosshairMod(), new ZoomMod(),
            new HitColorMod(), new LowFireMod(), new RawInputMod(), new ToggleSprintMod(), new HitboxesMod());
        java.util.Set<String> ids = new java.util.HashSet<String>();
        for (MapleMod m : all) {
            assertTrue(ids.add(m.id()), "duplicate " + m.id());
            assertTrue(m.available(), m.id());
            assertFalse(m.name().isEmpty() || m.description().isEmpty(), m.id());
            if (!(m instanceof HudMod)) assertFalse(m.defaultEnabled(), m.id() + " changes the game, so it must start off");
            for (Setting s : m.settings()) assertEquals(s.defaultValue(), s.normalize("not a value") , m.id() + "." + s.key());
        }
    }
}
