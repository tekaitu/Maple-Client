package dev.mapleclient.core.hud;

import dev.mapleclient.core.module.CooldownInfo;
import dev.mapleclient.core.module.ItemCount;
import dev.mapleclient.core.module.ItemKind;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.settings.ModSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class CooldownsTest {
    private static final long SECOND = 1_000_000_000L;
    private TestContext ctx;

    @BeforeEach void setUp() { register(true); }
    @AfterEach void tearDown() { ModRegistry.reset(); HudElementRegistry.reset(); }

    private void register(boolean itemCooldowns) {
        ModRegistry.reset(); HudElementRegistry.reset();
        ctx = new TestContext();
        ModRegistry.bind(ctx);
        CoreWidgets.register(itemCooldowns);
    }
    private void option(String key, String value) {
        ModSettings.set(ctx.config, "cooldowns", ModSettings.find(CoreWidgets.cooldowns().settings(), key), value);
    }
    private TestContext.Rec drawn() {
        TestContext.Rec rec = new TestContext.Rec();
        CoreWidgets.cooldowns().render(rec, 0, 0, 0, ctx);
        return rec;
    }

    @Test void showsEveryItemThatIsNotReady() {
        assertTrue(drawn().texts.isEmpty());
        ctx.cooldowns.add(new CooldownInfo("pearl", 0.95f, 0.9f));
        int one = CoreWidgets.cooldowns().height();
        ctx.cooldowns.add(new CooldownInfo("shield", 4.21f, 0.5f));
        assertEquals(Arrays.asList("1.0", "4.3"), drawn().texts);
        assertTrue(CoreWidgets.cooldowns().height() > one);
        option("layout", "Horizontal");
        assertEquals(one, CoreWidgets.cooldowns().height());
        option("tenths", "false");
        assertEquals(Arrays.asList("1", "5"), drawn().texts);
        int withBar = drawn().fills;
        option("bar", "false");
        assertTrue(drawn().fills < withBar);
    }

    @Test void anExampleStandsInWhileArranging() {
        ctx.items.put(ItemKind.ENDER_PEARLS, new ItemCount("pearl", 0));
        assertTrue(drawn().texts.isEmpty());
        ctx.editing = true;
        assertEquals(Arrays.asList("12.3"), drawn().texts);
    }

    @Test void timeNeverSaysZeroTooEarly() {
        assertEquals("0.1", CooldownsMod.time(0.01f, true));
        assertEquals("1", CooldownsMod.time(0.01f, false));
        assertEquals("16.0", CooldownsMod.time(16f, true));
        assertEquals("1:05", CooldownsMod.time(65f, true));
        assertEquals("2:00", CooldownsMod.time(119.5f, false));
    }

    @Test void timeComesFromTheShareOfOneTick() {
        for (int whole : new int[] {10, 20, 100, 6000}) {
            for (int ticks = whole; ticks > 0; ticks -= Math.max(1, whole / 7)) {
                CooldownInfo info = CooldownInfo.fromParts(null, (float) ticks / whole, (float) (ticks - 1) / whole);
                assertEquals(ticks / 20f, info.seconds(), ticks / 20f * 0.002f, ticks + " of " + whole);
            }
        }
    }

    @Test void pearlTimerRunsFromTheFirstThrow() {
        PearlTimer timer = new PearlTimer();
        assertEquals(0, timer.left(16, 5 * SECOND));
        timer.thrown(16, 10 * SECOND);
        assertEquals(12, timer.left(16, 14 * SECOND), 0.001);
        timer.thrown(16, 14 * SECOND);
        assertEquals(10, timer.left(16, 16 * SECOND), 0.001, "a refused throw changes nothing");
        assertEquals(0, timer.left(16, 27 * SECOND));
        timer.thrown(16, 27 * SECOND);
        assertEquals(16, timer.left(16, 27 * SECOND), 0.001);
        timer.reset();
        assertEquals(0, timer.left(16, 28 * SECOND));
    }

    @Test void onlyVersionsWithoutCooldownsAskForThePearlTime() {
        assertTrue(CoreWidgets.cooldowns().settings().stream().noneMatch(s -> s.key().equals("pearl")));
        register(false);
        assertEquals(16, CoreWidgets.cooldowns().pearlSeconds(ctx.config));
        option("pearl", "8");
        assertEquals(8, CoreWidgets.cooldowns().pearlSeconds(ctx.config));
    }
}
