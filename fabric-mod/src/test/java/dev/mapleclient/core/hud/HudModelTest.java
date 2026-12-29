package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.module.ModRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HudModelTest {
    private TestContext ctx;

    @BeforeEach void setUp() { ModRegistry.reset(); HudElementRegistry.reset(); ctx = new TestContext(); ModRegistry.bind(ctx); }
    @AfterEach void tearDown() { ModRegistry.reset(); HudElementRegistry.reset(); }

    /** A bare widget with a fixed size, not tied to a module. */
    private static HudElement box(final String id, final int w, final int h) {
        return new HudElement() {
            @Override public String id() { return id; }
            @Override public String label() { return id; }
            @Override public int width() { return w; }
            @Override public int height() { return h; }
            @Override public void render(dev.mapleclient.core.render.Canvas canvas, int x, int y, float tick, ModContext c) { }
        };
    }

    @Test void disablingKeepsAWidgetInTheLayoutButOffTheHud() {
        MapleConfig c = ctx.config();
        HudElement e = box("a", 40, 16);
        e.setPosition(c, 100, 60, 427, 240);
        HudLayout.disable(e, c);
        assertFalse(HudLayout.isActive(e, c), "not drawn in the game");
        assertTrue(HudLayout.isDisabled(e, c));
        assertTrue(HudLayout.isPresent(e, c), "still part of the layout, so the editor can show it dimmed");
        assertFalse(HudLayout.isRemoved(e, c));
        assertTrue(HudLayout.removed(Arrays.asList(e), c).isEmpty(), "a disabled widget is not in the restore list");
        assertEquals(Arrays.asList(e), HudLayout.present(Arrays.asList(e), c));
        assertSame(e, HudLayout.hit(Arrays.asList(e), c, 427, 240, 110, 66, 0), "it can still be grabbed and moved");
        HudLayout.enable(e, c);
        assertTrue(HudLayout.isActive(e, c));
        assertEquals(100, e.x(c, 427));
        assertEquals(60, e.y(c, 240));
    }

    @Test void removedWidgetsLeaveTheLayoutAndRestoreFromTheList() {
        MapleConfig c = ctx.config();
        HudElement e = box("a", 40, 16);
        List<HudElement> all = Arrays.asList(e);
        HudLayout.remove(e, c);
        assertTrue(HudLayout.isRemoved(e, c));
        assertFalse(HudLayout.isPresent(e, c));
        assertFalse(HudLayout.isActive(e, c));
        assertTrue(HudLayout.present(all, c).isEmpty());
        assertEquals(all, HudLayout.removed(all, c));
        assertNull(HudLayout.hit(all, c, 427, 240, e.x(c, 427) + 1, e.y(c, 240) + 1, 0));
    }

    @Test void restoringARemovedWidgetSwitchesItBackOnEvenIfItWasDisabledBeforeRemoval() {
        MapleConfig c = ctx.config();
        HudElement e = box("a", 40, 16);
        HudLayout.disable(e, c);
        HudLayout.remove(e, c);
        HudLayout.restore(e, c);
        assertTrue(HudLayout.isActive(e, c));
        assertTrue(HudLayout.isPresent(e, c));
    }

    @Test void removedAndDisabledAreIndependentPerWidgetAndStoredInTheConfig() {
        MapleConfig c = ctx.config();
        HudElement a = box("a", 40, 16), b = box("b", 40, 16);
        HudLayout.remove(a, c);
        HudLayout.disable(b, c);
        assertEquals("true", c.getString("hud.removed.a", ""));
        assertEquals("false", c.getString("hud.enabled.b", "true"));
        assertFalse(HudLayout.isRemoved(b, c));
        assertFalse(HudLayout.isActive(a, c));
        assertTrue(HudLayout.isDisabled(b, c));
    }

    @Test void removedWidgetsKeepTheirPositionAndComeBackWhereTheyWere() {
        MapleConfig c = ctx.config();
        HudElement e = box("a", 40, 16);
        e.setPosition(c, 100, 60, 427, 240);
        assertTrue(HudLayout.isActive(e, c));
        HudLayout.remove(e, c);
        assertFalse(HudLayout.isActive(e, c));
        assertEquals(Arrays.asList(e), HudLayout.removed(Arrays.asList(e), c));
        assertTrue(HudLayout.active(Arrays.asList(e), c).isEmpty());
        HudLayout.restore(e, c);
        assertTrue(HudLayout.isActive(e, c));
        assertEquals(100, e.x(c, 427));
        assertEquals(60, e.y(c, 240));
    }

    @Test void positionsAreClampedToTheScreenAndPersist() {
        MapleConfig c = ctx.config();
        HudElement e = box("a", 40, 16);
        e.setPosition(c, -50, 9999, 427, 240);
        assertEquals(0, e.x(c, 427));
        assertEquals(224, e.y(c, 240));
        assertEquals("0", c.getString("hud.x.a", ""));
        assertEquals("224", c.getString("hud.y.a", ""));
    }

    @Test void resetPositionReturnsToTheDefault() {
        MapleConfig c = ctx.config();
        HudElement e = box("a", 40, 16);
        e.setPosition(c, 200, 100, 427, 240);
        HudLayout.resetPosition(e, c, 427, 240);
        assertEquals(8, e.x(c, 427));
        assertEquals(8, e.y(c, 240));
    }

    @Test void bottomCenteredDefaultAnchorIsResponsiveAndRestored() {
        MapleConfig c = ctx.config();
        HudElement e = new HudElement() {
            @Override public String id() { return "center"; }
            @Override public String label() { return "center"; }
            @Override public int width() { return 40; }
            @Override public int height() { return 16; }
            @Override public String defaultAnchor() { return "BOTTOM_CENTER"; }
            @Override public void render(dev.mapleclient.core.render.Canvas canvas, int x, int y, float tick, ModContext c) { }
        };
        assertEquals(193, e.x(c, 427));
        assertEquals(160, e.y(c, 240));
        assertEquals(80, e.y(c, 160), "a bottom anchor stays in view when Minecraft's logical viewport shrinks");
        e.setPosition(c, 20, 30, 427, 240);
        assertEquals(20, e.x(c, 427), "dragging an anchored widget makes its position explicit");
        assertEquals(30, e.y(c, 240));
        HudLayout.resetPosition(e, c, 427, 240);
        assertEquals("BOTTOM_CENTER", c.getString("hud.anchor.center", ""));
        assertEquals(193, e.x(c, 427));
        assertEquals(160, e.y(c, 240));
    }

    @Test void hitFindsTheTopmostActiveWidget() {
        MapleConfig c = ctx.config();
        HudElement under = box("under", 40, 16), over = box("over", 40, 16);
        under.setPosition(c, 50, 50, 427, 240);
        over.setPosition(c, 60, 55, 427, 240);
        List<HudElement> all = Arrays.asList(under, over);
        assertSame(over, HudLayout.hit(all, c, 427, 240, 65, 58, 0));
        assertSame(under, HudLayout.hit(all, c, 427, 240, 52, 51, 0));
        assertNull(HudLayout.hit(all, c, 427, 240, 300, 200, 0));
        assertSame(under, HudLayout.hit(all, c, 427, 240, 48, 48, 3), "the padding makes the edge easier to grab");
        HudLayout.remove(over, c);
        assertSame(under, HudLayout.hit(all, c, 427, 240, 65, 58, 0), "a removed widget cannot be grabbed");
    }

    @Test void dragKeepsTheGrabOffsetAndPersistsEveryStep() {
        MapleConfig c = ctx.config();
        HudElement e = box("a", 40, 16);
        e.setPosition(c, 100, 100, 427, 240);
        HudDrag drag = new HudDrag();
        assertFalse(drag.update(c, 427, 240, 0, 0), "nothing to drag yet");
        drag.begin(e, c, 427, 240, 110, 104);           // grabbed 10 right and 4 below the corner
        assertTrue(drag.active());
        drag.update(c, 427, 240, 210, 154);
        assertEquals(200, e.x(c, 427));
        assertEquals(150, e.y(c, 240));
        drag.update(c, 427, 240, 5000, -5000);          // off screen: clamped
        assertEquals(387, e.x(c, 427));
        assertEquals(0, e.y(c, 240));
        drag.end();
        assertFalse(drag.active());
        assertFalse(drag.update(c, 427, 240, 0, 0));
    }

    @Test void centeredDragPlacesTheMiddleUnderThePointer() {
        MapleConfig c = ctx.config();
        HudElement e = box("a", 40, 16);
        HudDrag drag = new HudDrag();
        drag.beginCentered(e);
        drag.update(c, 427, 240, 200, 100);
        assertEquals(180, e.x(c, 427));
        assertEquals(92, e.y(c, 240));
    }

    @Test void registriesRejectDuplicatesAndDoNotAllocateOnRead() {
        HudElementRegistry.register(box("a", 1, 1));
        assertThrows(IllegalArgumentException.class, () -> HudElementRegistry.register(box("a", 2, 2)));
        assertSame(HudElementRegistry.all(), HudElementRegistry.all(), "the snapshot is reused until something registers");
        assertTrue(HudElementRegistry.find("a").isPresent());
        assertFalse(HudElementRegistry.find("zzz").isPresent());
    }

    // ---- the shipped widgets, driven through the context ---------------------------------------------------------------

    @Test void fpsDrawsTheCurrentFramerate() {
        FpsMod fps = new FpsMod();
        ModRegistry.register(fps);
        ctx.fps = 87;
        TestContext.Rec canvas = new TestContext.Rec();
        fps.render(canvas, 10, 10, 0, ctx);
        assertEquals("FPS : 87", canvas.line(), "the default format is the Maple style");
        assertEquals(0, canvas.fills + canvas.masks, "plain text by default: no background drawn");
        assertEquals(("FPS : 000".length() * 5) + 10, fps.width());
        assertEquals(16, fps.height());
    }

    @Test void backgroundOptionAddsASurface() {
        FpsMod fps = new FpsMod();
        ModRegistry.register(fps);
        ctx.config().put("mod.fps.background", "true");
        TestContext.Rec canvas = new TestContext.Rec();
        fps.render(canvas, 10, 10, 0, ctx);
        assertTrue(canvas.fills + canvas.masks > 0);
    }

    @Test void pingShowsASampleInMenusDashesWithoutDataAndTheRealValueInGame() {
        PingMod ping = new PingMod();
        ModRegistry.register(ping);
        TestContext.Rec canvas = new TestContext.Rec();
        ctx.inWorld = false;
        ping.render(canvas, 0, 0, 0, ctx);
        ctx.inWorld = true; ctx.ping = -1;
        ping.render(canvas, 0, 0, 0, ctx);
        ctx.ping = 57;
        ping.render(canvas, 0, 0, 0, ctx);
        assertEquals("Ping : 42 msPing : -- msPing : 57 ms", canvas.line());
    }

    @Test void scaleIsAppliedAsABalancedTransformAndChangesTheSize() {
        FpsMod fps = new FpsMod();
        ModRegistry.register(fps);
        ctx.config().put("mod.fps.scale", "200");
        TestContext.Rec canvas = new TestContext.Rec();
        fps.render(canvas, 30, 40, 0, ctx);
        assertEquals(Arrays.asList("30.0,40.0,2.0"), canvas.transforms);
        assertEquals(0, canvas.depth);
        assertEquals(32, fps.height());
    }

    @Test void keystrokesFollowTheContextsKeyBindingsAndOptions() {
        KeystrokesMod keys = new KeystrokesMod();
        ModRegistry.register(keys);
        TestContext.Rec canvas = new TestContext.Rec();
        keys.render(canvas, 0, 0, 0, ctx);
        assertEquals(Arrays.asList("W", "A", "S", "D", "LMB", "RMB", "SPACE"), canvas.texts);
        int full = keys.height();
        ctx.config().put("mod.keystrokes.mouse", "false");
        ctx.config().put("mod.keystrokes.space", "false");
        TestContext.Rec small = new TestContext.Rec();
        keys.render(small, 0, 0, 0, ctx);
        assertEquals(Arrays.asList("W", "A", "S", "D"), small.texts);
        assertTrue(keys.height() < full);
    }

    @Test void keystrokesNamesAreTheOnesOnThePlayersKeyboard() {
        assertEquals("LSHIFT", KeystrokesMod.brief("Left Shift"));
        assertEquals("RCTRL", KeystrokesMod.brief("Right Control"));
        assertEquals("UP", KeystrokesMod.brief("Up Arrow"));
        assertEquals("KP5", KeystrokesMod.brief("Keypad 5"));
        assertEquals("Z", KeystrokesMod.brief("z"));
        assertEquals("LEFT", KeystrokesMod.brief("LEFT"));
    }

    @Test void aLineKeepsToItsSideOfTheScreenAndToTheMiddleOfAPanel() {
        CpsMod cps = new CpsMod();
        ModRegistry.register(cps);
        int box = cps.baseWidth(ctx), middle = (ctx.screenWidth() - box) / 2;
        cps.render(new TestContext.Rec(), 0, 0, 0, ctx);
        assertEquals(5, cps.inset(ctx, box, box - 16));
        cps.render(new TestContext.Rec(), ctx.screenWidth() - box, 0, 0, ctx);
        assertEquals(11, cps.inset(ctx, box, box - 16));
        cps.render(new TestContext.Rec(), middle, 0, 0, ctx);
        assertEquals(8, cps.inset(ctx, box, box - 16));
        ctx.config().put("mod.cps.background", "true");
        cps.render(new TestContext.Rec(), 0, 0, 0, ctx);
        assertEquals(8, cps.inset(ctx, box, box - 16));
        assertEquals(0, cps.inset(ctx, box, box + 9));
    }

    @Test void hudModuleSwitchControlsTheWidgetAndRunsLifecycleOnce() {
        final int[] enabled = {0}, disabled = {0};
        HudMod m = new HudMod() {
            public String id() { return "probe"; }
            public String name() { return "Probe"; }
            public String description() { return ""; }
            public dev.mapleclient.core.module.ModCategory category() { return dev.mapleclient.core.module.ModCategory.HUD; }
            @Override protected int baseWidth(ModContext c) { return 10; }
            @Override protected int baseHeight(ModContext c) { return 10; }
            @Override protected void draw(dev.mapleclient.core.render.Canvas canvas, int x, int y, float tick, ModContext c) { }
            @Override public void onEnable(ModContext c) { enabled[0]++; }
            @Override public void onDisable(ModContext c) { disabled[0]++; }
        };
        ModRegistry.register(m);
        MapleConfig c = ctx.config();
        assertTrue(HudLayout.isActive(m, c), "HUD modules are on by default");
        HudLayout.disable(m, c);
        HudLayout.disable(m, c);
        assertFalse(HudLayout.isActive(m, c));
        assertEquals(1, disabled[0], "switching a module off twice runs its shutdown once");
        HudLayout.enable(m, c);
        assertEquals(1, enabled[0]);
        assertTrue(((MapleMod) m).enabled(c));
        HudLayout.remove(m, c);
        assertFalse(HudLayout.isActive(m, c), "removed widgets are not drawn");
        assertEquals(1, disabled[0], "removing only takes it out of the layout; the module's switch is untouched");
        HudLayout.restore(m, c);
        assertTrue(HudLayout.isActive(m, c));
    }

    @Test void aMovedWidgetStaysAtItsSideWhenTheScreenChanges() {
        MapleConfig c = ctx.config();
        HudElement e = box("a", 40, 16);
        e.setPosition(c, 427 - 40 - 10, 240 - 16 - 6, 427, 240);
        assertEquals(640 - 40 - 10, e.x(c, 640));
        assertEquals(360 - 16 - 6, e.y(c, 360));
        e.setPosition(c, (427 - 40) / 2 + 5, 7, 427, 240);
        assertEquals((640 - 40) / 2 + 5, e.x(c, 640));
        assertEquals(7, e.y(c, 360));
        assertEquals(0, e.x(c, 30), "never off a small screen");
        HudLayout.resetPosition(e, c, 640, 360);
        assertEquals(e.defaultX(), e.x(c, 640));
    }

    @Test void positionsFromOlderVersionsAndDamagedOnesStillWork() {
        MapleConfig c = ctx.config();
        HudElement e = box("a", 40, 16);
        c.put("hud.x.a", "120");
        assertEquals(120, e.x(c, 640));
        for (String damaged : new String[] {"END:", "END:x", "SIDEWAYS:4", ":", "nonsense"}) {
            c.put("hud.fromx.a", damaged);
            assertEquals(120, e.x(c, 640), damaged);
        }
    }
}
