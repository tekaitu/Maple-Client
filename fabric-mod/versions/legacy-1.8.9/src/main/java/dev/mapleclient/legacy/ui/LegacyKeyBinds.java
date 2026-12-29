package dev.mapleclient.legacy.ui;

import dev.mapleclient.core.module.KeyBinds;
import dev.mapleclient.legacy.hud.LegacyHud;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.resource.language.I18n;
import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Maple's keys in the controls of Minecraft 1.8.9, which saves them in options.txt. */
public final class LegacyKeyBinds implements KeyBinds {
    private final List<KeyBinding> keys = new ArrayList<KeyBinding>();
    private final List<String> names = new ArrayList<String>();

    LegacyKeyBinds() {
        for (Map.Entry<KeyBinding, String> key : LegacyHud.keys().entrySet()) {
            keys.add(key.getKey());
            names.add(key.getValue());
        }
    }

    private static GameOptions options() { return MinecraftClient.getInstance().options; }

    @Override public int count() { return keys.size(); }
    @Override public String name(int row) { return names.get(row); }
    @Override public String key(int row) { return label(keys.get(row).getCode()); }

    /** The game calls these keys LMENU and the like. */
    public static String label(int code) {
        switch (code) {
            case Keyboard.KEY_NONE: return "None";
            case Keyboard.KEY_LSHIFT: return "Left Shift";
            case Keyboard.KEY_RSHIFT: return "Right Shift";
            case Keyboard.KEY_LCONTROL: return "Left Ctrl";
            case Keyboard.KEY_RCONTROL: return "Right Ctrl";
            case Keyboard.KEY_LMENU: return "Left Alt";
            case Keyboard.KEY_RMENU: return "Right Alt";
            default: return GameOptions.getFormattedNameForKeyCode(code);
        }
    }
    @Override public boolean bound(int row) { return keys.get(row).getCode() != Keyboard.KEY_NONE; }

    /** This version gives a pressed key to only one of the bindings that share it, so sharing one matters. */
    @Override public String conflict(int row) {
        KeyBinding mine = keys.get(row);
        if (!bound(row)) return "";
        for (KeyBinding other : options().allKeys) {
            if (other == mine || other.getCode() != mine.getCode()) continue;
            int maple = keys.indexOf(other);
            return maple >= 0 ? names.get(maple) : I18n.translate(other.getTranslationKey());
        }
        return "";
    }

    @Override public void bind(int row, int code) {
        options().setKeyBindingCode(keys.get(row), code);
        KeyBinding.updateKeysByCode();
    }

    @Override public void clear(int row) { bind(row, Keyboard.KEY_NONE); }

    @Override public void reset() {
        for (KeyBinding key : keys) key.setCode(key.getDefaultCode());
        options().save();
        KeyBinding.updateKeysByCode();
    }
}
