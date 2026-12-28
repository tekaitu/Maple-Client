package dev.mapleclient.client.mod;

import com.mojang.blaze3d.platform.InputConstants;
import dev.mapleclient.client.runtime.MapleKeyRegistry;
import dev.mapleclient.core.module.KeyBinds;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;

import java.util.ArrayList;
import java.util.List;

/** Maple's keys in the controls of the running Minecraft, which saves them in options.txt. */
public final class ModernKeyBinds implements KeyBinds {
    private static final String TOGGLE = "key.maple.toggle.";
    /** Mouse buttons are numbered from here, keys from 0. */
    private static final int MOUSE = -100;
    private final List<KeyMapping> keys = new ArrayList<>();
    private final List<String> names = new ArrayList<>();

    public ModernKeyBinds() {
        List<KeyMapping> toggles = new ArrayList<>();
        for (KeyMapping key : MapleKeyRegistry.mappings()) {
            if (key.getName().startsWith(TOGGLE)) toggles.add(key);
            else add(key, I18n.get(key.getName()));
        }
        for (KeyMapping key : toggles)
            ModRegistry.find(key.getName().substring(TOGGLE.length())).filter(MapleMod::available).ifPresent(mod -> add(key, mod.name() + " on/off"));
    }

    private void add(KeyMapping key, String name) {
        keys.add(key);
        names.add(name);
    }

    public static int mouse(int button) { return MOUSE + button; }

    @Override public int count() { return keys.size(); }
    @Override public String name(int row) { return names.get(row); }
    @Override public String key(int row) { return bound(row) ? keys.get(row).getTranslatedKeyMessage().getString() : "None"; }
    @Override public boolean bound(int row) { return !keys.get(row).isUnbound(); }

    @Override public String conflict(int row) {
        KeyMapping mine = keys.get(row);
        if (!bound(row)) return "";
        for (KeyMapping other : Minecraft.getInstance().options.keyMappings) {
            if (other == mine || !other.same(mine)) continue;
            int maple = keys.indexOf(other);
            return maple >= 0 ? names.get(maple) : I18n.get(other.getName());
        }
        return "";
    }

    @Override public void bind(int row, int code) {
        set(row, code < 0 ? InputConstants.Type.MOUSE.getOrCreate(code - MOUSE) : InputConstants.Type.KEYSYM.getOrCreate(code));
    }

    @Override public void clear(int row) { set(row, InputConstants.UNKNOWN); }

    private void set(int row, InputConstants.Key key) {
        keys.get(row).setKey(key);
        save();
    }

    @Override public void reset() {
        for (KeyMapping key : keys) key.setKey(key.getDefaultKey());
        save();
    }

    private static void save() {
        KeyMapping.resetMapping();
        Minecraft.getInstance().options.save();
    }
}
