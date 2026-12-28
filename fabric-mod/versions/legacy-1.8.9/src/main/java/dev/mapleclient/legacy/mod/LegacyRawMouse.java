package dev.mapleclient.legacy.mod;

import dev.mapleclient.core.pvp.RawMotion;
import net.java.games.input.Component;
import net.java.games.input.Controller;
import net.java.games.input.Mouse;
import net.java.games.input.RawInputEnvironmentPlugin;
import org.apache.logging.log4j.LogManager;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the mouse without the system's acceleration, through JInput's Windows raw input, which ships with this Minecraft version. The
 * game's own window library has no such mode. On other systems JInput needs rights a player doesn't normally have, so only Windows
 * is supported. Everything but {@link #open} runs on the game's thread.
 */
public final class LegacyRawMouse {
    /** Movements kept between two frames. JInput's own 32 would lose some of a fast mouse's at a low frame rate. */
    private static final int BUFFER = 2048;
    private static final long RETRY_NANOS = 5_000_000_000L;
    /** Looking for mice leaves a waiting thread behind each time, so a mouse that is never heard is not looked for endlessly. */
    private static final int MAX_TRIES = 4;
    private static final RawMotion MOTION = new RawMotion();
    private static final boolean SUPPORTED = findLibrary();

    private static volatile Mouse[] mice = new Mouse[0];
    private static volatile boolean opening;
    private static boolean running;
    private static long openedAt;
    private static int rawX, rawY, tries;

    private LegacyRawMouse() { }

    /** Whether this is Windows with the library that Minecraft's launcher unpacks. Checked once, without loading it. */
    public static boolean supported() { return SUPPORTED; }

    private static boolean findLibrary() {
        if (!System.getProperty("os.name", "").startsWith("Windows")) return false;
        String file = "amd64".equals(System.getProperty("os.arch")) ? "jinput-raw_64.dll" : "jinput-raw.dll";
        String only = System.getProperty("net.java.games.input.librarypath");
        String path = only != null ? only : System.getProperty("java.library.path", "");
        for (String folder : path.split(File.pathSeparator)) if (new File(folder, file).isFile()) return true;
        return false;
    }

    /** One frame's movement, with the game's own as the fallback. Returns false when the game's own is to be used unchanged. */
    public static boolean read(int gameX, int gameY) {
        if (!LegacyMods.rawMouse()) {
            running = false;
            return false;
        }
        if (!running) {
            running = true;
            MOTION.reset();
            tries = 0;
            if (mice.length == 0) open(); else poll(); // Drops what the mouse did while the option was off.
            return false;
        }
        if (mice.length == 0 || !poll()) {
            retry();
            return false;
        }
        MOTION.update(rawX, rawY, gameX, gameY);
        if (MOTION.lost()) retry(); else if (rawX != 0 || rawY != 0) tries = 0;
        return true;
    }

    public static int x() { return MOTION.x(); }
    public static int y() { return MOTION.y(); }

    /** The game takes the mouse back from a screen: what it did there must not turn the player. */
    public static void discard() {
        if (!running) return;
        poll();
        MOTION.reset();
    }

    /** Adds up every mouse. Returns false when none could be read. */
    private static boolean poll() {
        rawX = rawY = 0;
        boolean heard = false;
        for (Mouse mouse : mice) {
            if (!mouse.poll()) continue;
            heard = true;
            rawX += moved(mouse.getX());
            rawY -= moved(mouse.getY()); // The game counts upwards.
        }
        return heard;
    }

    private static int moved(Component axis) { return axis == null ? 0 : Math.round(axis.getPollData()); }

    private static void retry() { if (tries < MAX_TRIES && System.nanoTime() - openedAt > RETRY_NANOS) open(); }

    /** Looks for mice away from the game's thread, because asking Windows for its devices can take a moment. */
    private static void open() {
        if (opening) return;
        opening = true;
        tries++;
        openedAt = System.nanoTime();
        Thread thread = new Thread(LegacyRawMouse::findMice, "Maple raw mouse");
        thread.setDaemon(true);
        thread.start();
    }

    private static void findMice() {
        try {
            List<Mouse> found = new ArrayList<>();
            for (Controller controller : new RawInputEnvironmentPlugin().getControllers()) {
                if (!(controller instanceof Mouse)) continue;
                controller.setEventQueueSize(BUFFER);
                found.add((Mouse) controller);
            }
            mice = found.toArray(new Mouse[0]);
            if (found.isEmpty()) LogManager.getLogger("Maple").warn("Raw mouse input found no mouse; using the game's own movement");
        } catch (Throwable error) {
            LogManager.getLogger("Maple").warn("Raw mouse input is not available; using the game's own movement", error);
        } finally {
            opening = false;
        }
    }
}
