package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.settings.ModSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SoundsModTest {
    @TempDir Path dir;

    /** Per kind: its names in 1.8.9, then its names in 1.21.11. */
    private static final String[][] NAMES = {
        {"arrow_ding", "random.successful_hit", "entity.arrow.hit_player"},
        {"attacks", "", "entity.player.attack.sweep entity.player.attack.crit"},
        {"hurt", "game.player.hurt game.player.hurt.fall.big game.player.die", "entity.player.hurt entity.player.hurt_on_fire entity.player.death entity.player.big_fall"},
        {"shooting", "random.bow random.bowhit game.potion.smash", "entity.arrow.shoot entity.arrow.hit item.crossbow.shoot entity.ender_pearl.throw entity.splash_potion.throw entity.splash_potion.break entity.fishing_bobber.throw"},
        {"shields", "", "item.shield.block item.shield.break"},
        {"totems", "", "item.totem.use"},
        {"explosions", "random.explode game.tnt.primed creeper.primed", "entity.generic.explode entity.tnt.primed entity.creeper.primed"},
        {"steps", "step.stone step.wood mob.zombie.step mob.irongolem.walk", "block.stone.step block.stone.fall entity.zombie.step entity.horse.step_wood"},
        {"pistons", "tile.piston.in tile.piston.out", "block.piston.extend block.piston.contract"},
        {"doors", "random.door_open random.door_close random.chestopen random.chestclosed", "block.wooden_door.open block.chest.close block.copper_chest_oxidized.open block.ender_chest.open block.iron_trapdoor.close block.barrel.open"},
        {"buttons", "random.click random.wood_click", "block.stone_button.click_on block.lever.click block.dispenser.fail block.stone_pressure_plate.click_off"},
        {"notes", "note.harp note.pling", "block.note_block.harp"},
        {"anvils", "random.anvil_use random.anvil_land random.anvil_break", "block.anvil.land block.anvil.break"},
        {"mining", "dig.stone dig.wood", "block.stone.break block.stone.place block.stone.hit"},
        {"portals", "portal.portal portal.travel portal.trigger", "block.portal.ambient block.end_portal.spawn"},
        {"rain", "ambient.weather.rain", "weather.rain weather.rain.above"},
        {"thunder", "ambient.weather.thunder", "entity.lightning_bolt.thunder entity.lightning_bolt.impact"},
        {"fire", "fire.fire fire.ignite liquid.lava liquid.lavapop random.fizz", "block.fire.ambient block.lava.pop item.firecharge.use item.flintandsteel.use"},
        {"water", "liquid.water random.splash game.player.swim game.player.swim.splash", "block.water.ambient ambient.underwater.loop entity.player.splash.high_speed entity.generic.swim"},
        {"fireworks", "fireworks.launch fireworks.largeBlast_far", "entity.firework_rocket.launch"},
        {"eating", "random.eat random.drink random.burp", "entity.generic.eat entity.generic.drink entity.player.burp item.honey_bottle.drink"},
        {"experience", "random.orb random.levelup", "entity.experience_orb.pickup entity.player.levelup"},
        {"pickup", "random.pop", "entity.item.pickup"},
        {"breaking", "random.break", "entity.item.break item.wolf_armor.break"},
        {"elytra", "", "item.elytra.flying"},
        {"menu", "gui.button.press", "ui.button.click"},
        {"villagers", "mob.villager.idle mob.villager.yes", "entity.villager.ambient entity.villager.trade"},
        {"endermen", "mob.endermen.portal", "entity.enderman.teleport"},
        {"ghasts", "mob.ghast.moan", "entity.ghast.scream"},
        {"bosses", "mob.wither.spawn mob.enderdragon.growl", "entity.wither.spawn entity.ender_dragon.growl"}};

    @Test void knowsTheKindOfASoundInBothGenerationsOfNames() {
        for (int version = 0; version < 2; version++) {
            SoundsMod mod = new SoundsMod(version == 0);
            int kinds = 0;
            for (String[] kind : NAMES) {
                if (kind[1 + version].isEmpty()) {
                    assertTrue(mod.settings().stream().noneMatch(s -> s.key().equals(kind[0])), kind[0] + " would be a slider without a sound");
                    continue;
                }
                kinds++;
                assertNotNull(ModSettings.find(mod.settings(), kind[0]));
                for (String name : kind[1 + version].split(" ")) assertEquals(kind[0], mod.kindOf(name), name);
            }
            assertEquals(kinds, mod.settings().size());
        }
    }

    @Test void leavesOtherSoundsAlone() {
        assertNull(new SoundsMod(true).kindOf("music.game"));
        assertNull(new SoundsMod(true).kindOf("mob.cow.say"));
        assertNull(new SoundsMod(false).kindOf("entity.cow.ambient"));
        assertNull(new SoundsMod(false).kindOf("some.server.sound"));
        assertNull(new SoundsMod(false).kindOf("some.server.sound"), "asked again");
    }

    @Test void changesOnlyTheChosenKindAndOnlyWhileOn() {
        MapleConfig c = MapleConfig.get(dir);
        SoundsMod mod = new SoundsMod(true);
        ModSettings.set(c, mod.id(), ModSettings.find(mod.settings(), "steps"), "50");
        ModSettings.set(c, mod.id(), ModSettings.find(mod.settings(), "explosions"), "0");
        ModSettings.set(c, mod.id(), ModSettings.find(mod.settings(), "rain"), "200");
        mod.setEnabled(c, false);
        assertEquals(0.8f, mod.volume(c, "step.stone", 0.8f));
        mod.setEnabled(c, true);
        assertEquals(0.4f, mod.volume(c, "step.stone", 0.8f), 1e-6);
        assertEquals(0, mod.volume(c, "random.explode", 1));
        assertEquals(0.4f, mod.volume(c, "ambient.weather.rain", 0.2f), 1e-6);
        assertEquals(0.8f, mod.volume(c, "dig.stone", 0.8f), "still 100%");
        assertEquals(0.8f, mod.volume(c, "music.game", 0.8f), "no kind at all");
        assertEquals(0, mod.volume(c, "step.stone", 0), "what the game silences stays silent");
    }
}
