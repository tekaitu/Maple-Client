package dev.mapleclient.core.render;

/**
 * Numbers of Maple's own icons, in the order of {@code tools/icons/icons.svg}. They are white and tinted when drawn. Owned by Core so
 * modules and categories can name an icon without touching Minecraft. Maple-UI names some of them by number, so new icons go at
 * the end.
 */
public final class Icons {
    public static final int SINGLEPLAYER = 0, MULTIPLAYER = 1, COSMETICS = 2, SCREENSHOTS = 3, STORE = 4, POWER = 5, GRID = 6, CHAT = 7,
        SETTINGS = 8, GEM = 9, BOX = 10, LIST = 11, ADD = 12, REFRESH = 13, BACK = 14, EXTERNAL = 15,
        EDIT = 16, DELETE = 17, STAR = 18, GLOBE = 19, CHECK = 20, SEARCH = 21, SERVER = 22, CLOSE = 23,
        SWORD = 24, MOVE = 25, EYE = 26, HUD = 27, TOOLS = 28, DROPLET = 29, HEART = 30, CUBE = 31,
        TOGGLE = 32, ORBIT = 33, ZOOM = 34, SUN = 35, FALL = 36, LAYERS = 37, SPARKLES = 38, BLUR = 39,
        FLAME = 40, CLOUD = 41, MOUSE = 42, TILT = 43, SHIELD = 44, FLASK = 45, CROSSHAIR = 46, GAUGE = 47,
        SIGNAL = 48, KEYCAP = 49, CURSOR = 50, PIN = 51, CLOCK = 52, LOCKCHAT = 53, MIC = 54, HEADSET = 55,
        FILM = 56, EYE_OFF = 57, CHEVRON = 58, LINK = 59, KEY = 60, INFO = 61, BELL = 62, SEND = 63,
        TNT = 64, GLINT = 65, HITBOX = 66, OUTLINE = 67, BLOCK = 68, CROWN = 69, HEART_BROKEN = 70, FOG = 71,
        VIEW = 72, HOURGLASS = 73, BOLT = 74, RULER = 75, BOOT = 76, CHIP = 77, STOPWATCH = 78, COOLDOWN = 79,
        BACKPACK = 80, COMPASS = 81, TAG = 82, TOOLTIP = 83, TITLE = 84, PLAYERS = 85, CHUNKS = 86, SWORDS = 87,
        TROPHY = 88, PALETTE = 89, PERSPECTIVE = 90, MOON = 91, MOTION = 92, SKIN = 93, SPRINT = 94, LEAF = 95,
        FOOD = 96, AXES = 97, HOME = 98, WEATHER = 99, PACK = 100, HIT = 101, CALENDAR = 102, SLIDERS = 103,
        CHEVRON_DOWN = 104, CHEVRON_UP = 105, POTION = 106, FLAT_ITEM = 107, SNAPLOOK = 108, SOUNDS = 109, ITEM_TRACKER = 110, PACK_ORGANIZER = 111,
        LEAVE_GUARD = 112, HELD_KEYS = 113, BIGGER_ITEMS = 114, BACKGROUND_FPS = 115, CALM_VIEW = 116,
        LESS_CLUTTER = 117, BORDERLESS = 118, STEADY_INVENTORY = 119, SERVER_SWITCHER = 120, BLOCKED = 121, ADD_FRIEND = 122, PARTNER = 123;
    public static final int COLUMNS = 8, ROWS = 16, COUNT = 124;
    private Icons() { }
}
