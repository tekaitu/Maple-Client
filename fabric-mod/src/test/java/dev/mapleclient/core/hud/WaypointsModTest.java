package dev.mapleclient.core.hud;

import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.waypoint.Waypoint;
import dev.mapleclient.core.waypoint.WaypointsMod;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class WaypointsModTest {
    private final TestContext game = new TestContext();
    private final WaypointsMod mod = new WaypointsMod();

    private void set(String key, String value) { ModSettings.set(game.config, mod.id(), ModSettings.find(mod.settings(), key), value); }
    private TestContext.Rec draw() {
        TestContext.Rec out = new TestContext.Rec();
        mod.draw(out, game);
        assertEquals(0, out.depth);
        return out;
    }
    private Path file() throws IOException {
        try (Stream<Path> files = Files.list(game.config.folder().resolve("waypoints"))) { return files.findFirst().orElseThrow(); }
    }

    @Test void addingMarksThePlaceAndSwitchesTheModOn() {
        game.px = -10.5; game.py = 64; game.pz = 7.9;
        assertFalse(mod.enabled(game.config));
        assertEquals("Added Waypoint 1.", mod.add(game, " ", ""));
        assertTrue(mod.enabled(game.config));
        assertEquals("-11 64 7", mod.points(game).get(0).position());
        assertEquals("Added Base.", mod.add(game, "Base\t", "100, -5  20"));
        assertEquals("100 -5 20", mod.points(game).get(1).position());
        assertNotEquals(mod.points(game).get(0).rgb, mod.points(game).get(1).rgb, "two in a row differ");
    }

    @Test void aPositionThatIsNotOneIsRefused() {
        for (String wrong : List.of("1 2", "1 2 3 4", "a b c", "1 2 99999999999", "40000000 1 1")) assertTrue(mod.add(game, "X", wrong).startsWith("Write"), wrong);
        assertTrue(mod.points(game).isEmpty());
        game.inWorld = false;
        assertEquals("Join a world first.", mod.add(game, "X", ""));
    }

    @Test void everyWorldKeepsItsOwnAcrossRestarts() throws IOException {
        mod.add(game, "Käse", "1 2 3");
        mod.toggle(game, 0);
        mod.nextColor(game, 0);
        int color = mod.points(game).get(0).rgb;
        game.worldId = "server example.net";
        assertTrue(mod.points(game).isEmpty());
        game.worldId = "world test";
        Waypoint again = new WaypointsMod().points(game).get(0);
        assertEquals("Käse", again.name);
        assertEquals(color, again.rgb);
        assertFalse(again.shown);
        Files.writeString(file(), Files.readString(file()) + "broken line\nA\tx\t1\t1\td\tff\tshown\n");
        assertEquals(1, new WaypointsMod().points(game).size(), "a damaged line is left out");
    }

    @Test void changingAndDeleting() {
        mod.add(game, "Base", "1 2 3");
        assertEquals("Changed Farm.", mod.change(game, 0, "Farm", ""));
        assertEquals("1 2 3", mod.points(game).get(0).position());
        assertTrue(mod.change(game, 0, "Farm", "x").startsWith("Write"));
        assertEquals("Changed Farm.", mod.change(game, 0, "", "4 5 6"));
        assertEquals("4 5 6 \u00B7 Overworld \u00B7 9 m", mod.detail(game, mod.points(game).get(0)));
        assertEquals("That waypoint is gone.", mod.delete(game, 1));
        assertEquals("Deleted Farm.", mod.delete(game, 0));
        assertTrue(mod.points(game).isEmpty());
    }

    @Test void markersStandWhereThePointIsAndTellTheDistance() {
        mod.add(game, "Base", "20 0 1500");
        mod.add(game, "Near", "0 0 1");
        mod.add(game, "Behind", "0 0 -50");
        TestContext.Rec out = draw();
        assertEquals(List.of("Base  1.5 km"), out.texts);
        assertEquals("234.0,118.5,1.0", out.transforms.get(0));
        game.dimension = "minecraft:the_nether";
        assertTrue(draw().texts.isEmpty());
        game.dimension = "minecraft:overworld";
        set("range", "500 blocks");
        assertTrue(draw().texts.isEmpty());
        set("range", "2000 blocks");
        mod.toggle(game, 0);
        assertTrue(draw().texts.isEmpty());
        mod.toggle(game, 0);
        set("size", "200");
        assertTrue(draw().transforms.get(0).endsWith(",2.0"));
        mod.setEnabled(game.config, false);
        assertTrue(draw().transforms.isEmpty());
    }

    @Test void namesCanWaitUntilThePlayerLooks() {
        set("names", "When looked at");
        mod.add(game, "Ahead", "0 0 100");
        mod.add(game, "Aside", "60 0 100");
        TestContext.Rec out = draw();
        assertEquals(2, out.transforms.size());
        assertEquals(List.of("Ahead  100 m"), out.texts);
    }

    @Test void theLastDeathTakesThePlaceOfTheOneBefore() {
        mod.setEnabled(game.config, true);
        mod.tick(game, true);
        game.px = 10;
        mod.tick(game, false);
        mod.tick(game, false);
        assertEquals("10 0 0", mod.points(game).get(0).position());
        mod.tick(game, true);
        game.px = 30;
        mod.tick(game, false);
        assertEquals(1, mod.points(game).size());
        assertEquals("30 0 0", mod.points(game).get(0).position());
        mod.change(game, 0, "Loot", "");
        assertFalse(mod.points(game).get(0).death, "one the player has named is theirs");
        set("death", "false");
        mod.tick(game, true);
        mod.tick(game, false);
        assertEquals(1, mod.points(game).size());
    }

    @Test void aWorldThatCannotBeReadIsNotOverwritten() throws IOException {
        mod.add(game, "Base", "1 2 3");
        Path file = file();
        Files.delete(file);
        Files.createDirectory(file);
        // A folder in its place stands for a file that can't be read.
        WaypointsMod again = new WaypointsMod();
        assertTrue(again.points(game).isEmpty());
        assertTrue(again.add(game, "New", "").contains("could not be read"));
        assertTrue(again.points(game).isEmpty());
    }
}
