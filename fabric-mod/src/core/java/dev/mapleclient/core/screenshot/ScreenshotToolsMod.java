package dev.mapleclient.core.screenshot;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Buttons behind the game's "Saved screenshot" message: copy the picture, open its folder, delete it. */
public final class ScreenshotToolsMod implements MapleMod {
    /** What a click on a button does. {@code ASK} is the delete button of the message, {@code DELETE} the one that confirms it. */
    public enum Action {
        COPY("Copy", "Copy the picture"), FOLDER("Folder", "Open the screenshots folder"), ASK("Delete", "Delete the picture"), DELETE("Delete", "Delete it for good");

        public final String label, hint;
        Action(String label, String hint) { this.label = label; this.hint = hint; }
    }

    private final boolean copies;
    private final List<Setting> settings;

    /** @param copies whether this version of the game can put a picture on the clipboard */
    public ScreenshotToolsMod(boolean copies) {
        this.copies = copies;
        List<Setting> list = new ArrayList<Setting>();
        if (copies) {
            list.add(Setting.toggle("auto", "Copy at once", "Every new screenshot goes to the clipboard, ready to paste.", false));
            list.add(Setting.toggle("copy", "Copy button", "Copies the picture, ready to paste.", true).group("Buttons"));
        }
        list.add(Setting.toggle("folder", "Folder button", "Opens the screenshots folder.", true).group("Buttons"));
        list.add(Setting.toggle("delete", "Delete button", "Deletes the picture after asking once more.", true).group("Buttons"));
        settings = Collections.unmodifiableList(list);
    }

    public String id() { return "screenshot_tools"; }
    public String name() { return "Screenshot Tools"; }
    public String description() {
        return copies ? "Copy, find or delete a screenshot right from its chat message." : "Find or delete a screenshot right from its chat message.";
    }
    public ModCategory category() { return ModCategory.UTILITY; }
    @Override public int icon() { return Icons.SCREENSHOTS; }
    @Override public List<Setting> settings() { return settings; }

    public boolean copiesAtOnce(MapleConfig c) { return copies && ModSettings.bool(c, id(), settings, "auto"); }

    /** The buttons to put behind the message, in order. */
    public List<Action> buttons(MapleConfig c) {
        List<Action> out = new ArrayList<Action>(3);
        if (copies && ModSettings.bool(c, id(), settings, "copy")) out.add(Action.COPY);
        if (ModSettings.bool(c, id(), settings, "folder")) out.add(Action.FOLDER);
        if (ModSettings.bool(c, id(), settings, "delete")) out.add(Action.ASK);
        return out;
    }

    /** Deletes a screenshot and nothing else. Returns what to tell the player. */
    public static String delete(File file) {
        if (!file.isFile()) return file.getName() + " is already gone.";
        boolean deleted = file.getName().toLowerCase(Locale.ROOT).endsWith(".png") && file.delete();
        return deleted ? "Deleted " + file.getName() + "." : file.getName() + " could not be deleted.";
    }
}
