package dev.mapleclient.core.hud;

import dev.mapleclient.core.module.BossBarInfo;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.module.ScoreboardInfo;
import dev.mapleclient.core.settings.ModSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BossBarAndStopwatchTest {
    private static final long SECOND = 1_000_000_000L;
    private TestContext ctx;

    @BeforeEach void setUp() {
        ModRegistry.reset(); HudElementRegistry.reset();
        ctx = new TestContext();
        ModRegistry.bind(ctx);
        CoreWidgets.register();
    }
    @AfterEach void tearDown() { ModRegistry.reset(); HudElementRegistry.reset(); }

    private static HudMod widget(String id) { return (HudMod) HudElementRegistry.find(id).get(); }
    private void option(String id, String key, String value) { ModSettings.set(ctx.config, id, ModSettings.find(widget(id).settings(), key), value); }
    private TestContext.Rec drawn() {
        TestContext.Rec rec = new TestContext.Rec();
        widget("boss_bar").render(rec, 0, 0, 0, ctx);
        return rec;
    }
    private static BossBarInfo bar(String name, float progress, int notches) { return new BossBarInfo(new ScoreboardInfo.Line(name, name.length() * 5), progress, 0xFFFF0000, notches); }

    @Test void bossBarDrawsNothingWithoutABoss() {
        TestContext.Rec rec = drawn();
        assertTrue(rec.texts.isEmpty());
        assertEquals(0, rec.fills);
        ctx.editing = true;
        assertEquals(Arrays.asList("Ender Dragon"), drawn().texts, "but it can be found while arranging");
    }

    @Test void bossBarOptionsChangeWhatIsShown() {
        ctx.bossBars.add(bar("Wither", 0.004f, 0));
        ctx.bossBars.add(bar("Raid", 0.5f, 10));
        assertEquals(Arrays.asList("Wither", "Raid"), drawn().texts);
        option("boss_bar", "percent", "true");
        assertEquals(Arrays.asList("Wither", "1%", "Raid", "50%"), drawn().texts, "something is left, so not 0%");
        int two = widget("boss_bar").height();
        option("boss_bar", "most", "1");
        assertEquals(Arrays.asList("Wither", "1%"), drawn().texts);
        assertTrue(widget("boss_bar").height() < two);
        option("boss_bar", "bar", "false");
        assertEquals(0, drawn().fills);
        option("boss_bar", "hidden", "true");
        assertTrue(drawn().texts.isEmpty());
    }

    @Test void aLongNameWidensTheWidget() {
        ctx.bossBars.add(bar("A very long boss name that some servers use as a banner", 1f, 0));
        assertEquals(55 * 5, widget("boss_bar").width());
    }

    @Test void stopwatchRunsPausesAndResets() {
        StopwatchMod watch = CoreWidgets.stopwatch();
        watch.toggle(ctx.config, 0);
        assertFalse(watch.running(), "its keys do nothing while it is off");
        watch.setEnabled(ctx.config, true);
        assertEquals("0:00.0", watch.at(ctx.config, 5 * SECOND));
        watch.toggle(ctx.config, 10 * SECOND);
        assertEquals("1:05.2", watch.at(ctx.config, 75 * SECOND + 250_000_000L));
        watch.toggle(ctx.config, 80 * SECOND);
        assertEquals("1:10.0", watch.at(ctx.config, 500 * SECOND), "paused");
        watch.toggle(ctx.config, 600 * SECOND);
        assertEquals("1:11.0", watch.at(ctx.config, 601 * SECOND), "goes on from there");
        option("stopwatch", "tenths", "false");
        assertEquals("1:11", watch.at(ctx.config, 601 * SECOND));
        watch.reset(ctx.config);
        assertEquals("0:00", watch.at(ctx.config, 700 * SECOND));
        option("stopwatch", "hideidle", "true");
        assertNull(watch.at(ctx.config, 700 * SECOND));
    }

    @Test void bothWaitInTheWidgetList() {
        for (String id : new String[] {"boss_bar", "stopwatch"}) assertFalse(widget(id).visible(ctx.config), id);
        List<HudElement> all = HudElementRegistry.all();
        assertTrue(all.contains(widget("boss_bar")) && all.contains(widget("stopwatch")));
    }
}
