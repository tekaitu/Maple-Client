package dev.mapleclient.client.ui;

import dev.mapleclient.client.render.McCanvas;

import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.layout.ClickGuiLayout;
import dev.mapleclient.core.profile.ProfileCodec;
import dev.mapleclient.core.profile.ProfileStore;
import dev.mapleclient.core.profile.Profiles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * The Profiles page: save the current module settings under a name, switch between saved profiles, and share them as a code
 * (copied to the clipboard) or import a code from the clipboard.
 */
public final class ProfilesPage {
    private static final int ROW_H = 28;
    private final Profiles profiles;
    private final EditBox nameBox;
    private List<String> names = List.of();
    private String active = "", status = "", confirmDelete = "";
    private int x, y, w, h, scroll;
    private ClickGuiLayout.Rect createBtn, shareBtn, importBtn, listRect, nameRect;
    private boolean compactButtons;

    public ProfilesPage(Minecraft mc) {
        this.profiles = new Profiles(mc.gameDirectory.toPath());
        this.nameBox = new MapleEditBox(mc.font, 0, 0, 100, 12, Component.literal("Profile name"));
        nameBox.setBordered(false);
        nameBox.setTextShadow(false);
        nameBox.setMaxLength(24);
        nameBox.setHint(MapleUi.small("Name for a new profile"));
        nameBox.addFormatter((value, cursor) -> MapleUi.formatSearch(value));
        refresh();
    }

    public EditBox nameBox() { return nameBox; }
    public void refresh() { names = profiles.names(); active = profiles.active(); confirmDelete = ""; }

    public void layout(Font font, int x, int y, int w, int h) {
        this.x = x; this.y = y; this.w = w; this.h = h;
        int top = y + 36;
        int cw = Math.min(64, w / 4);
        nameRect = new ClickGuiLayout.Rect(x, top, w - cw - 6, 20);
        createBtn = new ClickGuiLayout.Rect(x + w - cw, top, cw, 20);
        nameBox.setX(nameRect.x() + 8); nameBox.setY(nameRect.y() + 4); nameBox.setWidth(Math.max(10, nameRect.w() - 16));
        int by = top + 26, half = (w - 6) / 2;
        shareBtn = new ClickGuiLayout.Rect(x, by, half, 20);
        importBtn = new ClickGuiLayout.Rect(x + half + 6, by, w - half - 6, 20);
        int ly = by + 28;
        listRect = new ClickGuiLayout.Rect(x, ly, w, Math.max(0, y + h - 14 - ly));
        compactButtons = w < 330;
        scroll = Math.max(0, Math.min(scroll, maxScroll()));
    }

    private int maxScroll() { return Math.max(0, names.size() * ROW_H - listRect.h()); }
    private ClickGuiLayout.Rect rowRect(int i) { return new ClickGuiLayout.Rect(x, listRect.y() + i * ROW_H - scroll, w - (maxScroll() > 0 ? 7 : 0), ROW_H - 4); }

    // actions per row, right to left: delete, share, save, load
    private int actionW() { return compactButtons ? 20 : 0; }
    private ClickGuiLayout.Rect action(ClickGuiLayout.Rect row, int slot) {
        int[] widths = compactButtons ? new int[] {20, 20, 20, 20} : new int[] {50, 44, 44, 44};
        int right = row.right() - 4;
        for (int i = 0; i <= slot; i++) { if (i == slot) return new ClickGuiLayout.Rect(right - widths[i], row.y() + (row.h() - 20) / 2, widths[i], 20); right -= widths[i] + 4; }
        return row;
    }
    private static final String[] LABELS = {"Delete", "Share", "Save", "Load"};
    private static final int[] GLYPHS = {Icons.DELETE, Icons.EXTERNAL, Icons.BOX, Icons.CHECK};
    private static final String[] TIPS = {"Delete this profile.", "Copy a share code for this profile to the clipboard.", "Overwrite this profile with your current settings.", "Switch to this profile."};

    public void render(GuiGraphics g, int mx, int my, MapleTheme t) {
        Font font = Minecraft.getInstance().font;
        int accentInk = t.light ? t.accent : t.accentLight;
        nameBox.setTextColor(t.text);
        nameBox.setTextColorUneditable(t.muted);
        Glyphs.draw(g, Icons.BOX, x, y + 1, 13, accentInk);
        MapleUi.text(g, font, "Profiles", x + 18, y, t.text, false);
        var lines = MapleUi.wrapSmall(font, "Save your module settings, switch between setups and share them as a code. Key bindings are not included.", w, 2);
        for (int i = 0; i < lines.size(); i++) MapleUi.smallText(g, font, lines.get(i), x, y + 13 + i * 10, t.muted, false);
        MapleTextField.drawChrome(g, nameRect.x(), nameRect.y(), nameRect.w(), nameRect.h(), 7f, nameBox.isFocused(), t);
        button(g, font, createBtn, "Create", Icons.ADD, false, mx, my, t, true, false);
        button(g, font, shareBtn, "Share current settings", Icons.EXTERNAL, false, mx, my, t, false, false);
        button(g, font, importBtn, "Import from clipboard", Icons.LIST, false, mx, my, t, false, false);
        McCanvas.of(g).pushClip(listRect.x() - 2, listRect.y(), (listRect.right() + 2) - (listRect.x() - 2), (listRect.bottom()) - (listRect.y()));
        for (int i = 0; i < names.size(); i++) {
            var r = rowRect(i);
            if (r.bottom() < listRect.y() || r.y() > listRect.bottom()) continue;
            String name = names.get(i);
            boolean isActive = name.equalsIgnoreCase(active);
            boolean hover = r.contains(mx, my) && listRect.contains(mx, my);
            int rowBg = isActive ? t.cardSelected : (hover ? t.cardHoverFill : t.cardSurface);
            int rowBorder = isActive ? Gfx.withAlpha(t.accent, 0x80) : t.border;
            MaplePanel.card(g, r.x(), r.y(), r.w(), r.h(), 6, rowBg, rowBorder, 0);
            int tx = r.x() + 10;
            int reserved = compactButtons ? 4 * 24 + 8 : 50 + 44 * 3 + 4 * 4 + 8;
            int tagW = isActive ? MapleUi.smallWidth(font, "Active") + 12 : 0;
            String fittedName = MapleUi.fitBody(font, name, r.w() - reserved - tagW - 20);
            MapleUi.text(g, font, fittedName, tx, r.y() + (r.h() - MapleUi.LINE) / 2, t.text, false);
            if (isActive) {
                int nx = tx + MapleUi.bodyWidth(font, fittedName) + 8;
                MapleBadgePill.drawSolid(g, font, "Active", t.accent, nx, r.y() + (r.h() - 12) / 2, 12);
            }
            for (int s = 0; s < 4; s++) {
                var b = action(r, s);
                boolean confirm = s == 0 && name.equals(confirmDelete);
                button(g, font, b, confirm ? "Sure?" : LABELS[s], GLYPHS[s], compactButtons && !confirm, mx, my, t, false, confirm);
            }
        }
        McCanvas.of(g).popClip();
        if (maxScroll() > 0) MapleUi.scrollbar(g, x + w - 3, listRect.y(), listRect.h(), scroll / (float) maxScroll(), listRect.h() / (float) (names.size() * ROW_H), t);
        if (names.isEmpty()) {
            int ey = listRect.y() + 12;
            for (String line : MapleUi.wrapSmall(font, "No profiles yet. Type a name and press Create to save your current settings.", Math.max(60, w - 24), 3)) {
                if (ey + 10 > listRect.bottom()) break;
                MapleUi.centeredSmall(g, font, line, x + w / 2, ey, t.muted);
                ey += 11;
            }
        }
        if (!status.isEmpty()) MapleUi.smallText(g, font, MapleUi.fitSmall(font, status, w), x, y + h - 10, accentInk, false);
    }

    private void button(GuiGraphics g, Font font, ClickGuiLayout.Rect r, String label, int glyph, boolean iconOnly, int mx, int my, MapleTheme t, boolean primary, boolean danger) {
        boolean hover = r.contains(mx, my);
        int fill = danger ? (hover ? 0xFFEF4444 : t.dangerBg) : (primary ? (hover ? t.accentLight : t.accent) : (hover ? t.cardHoverFill : t.cardSurface));
        Gfx.fillRound(g, r.x(), r.y(), r.w(), r.h(), 6, fill);
        Gfx.strokeRound(g, r.x(), r.y(), r.w(), r.h(), 6, 0.5f, danger ? t.dangerBorder : (primary ? Gfx.withAlpha(t.accentLight, 0x70) : t.border));
        int fg = primary ? dev.mapleclient.core.render.Colors.onColor(t.accent) : (danger ? (hover ? 0xFFFFFFFF : t.dangerText) : t.text);
        if (iconOnly || r.w() < 30) { Glyphs.draw(g, glyph, r.x() + (r.w() - 12) / 2, r.y() + (r.h() - 12) / 2, 12, fg); return; }
        boolean small = r.w() < 60;
        int tw = small ? MapleUi.smallWidth(font, label) : MapleUi.bodyWidth(font, label);
        boolean icon = !small && tw + 26 <= r.w();
        int cx = r.x() + (r.w() - tw - (icon ? 16 : 0)) / 2;
        if (icon) { Glyphs.draw(g, glyph, cx, r.y() + (r.h() - 12) / 2, 12, fg); cx += 16; }
        if (small) MapleUi.smallText(g, font, label, cx, r.y() + (r.h() - MapleUi.LINE) / 2, fg, false);
        else MapleUi.text(g, font, MapleUi.fitBody(font, label, r.w() - 6), cx, r.y() + (r.h() - MapleUi.LINE) / 2, fg, false);
    }

    public String tooltip(double mx, double my) {
        if (createBtn.contains(mx, my)) return "Save your current settings as a new profile.";
        if (shareBtn.contains(mx, my)) return "Copy a code of all your current module settings to the clipboard. Anyone can paste it into Import.";
        if (importBtn.contains(mx, my)) return "Read a Maple profile code from the clipboard and save it as a new profile.";
        for (int i = 0; i < names.size(); i++) {
            var r = rowRect(i);
            if (!listRect.contains(mx, my)) break;
            for (int s = 0; s < 4; s++) if (action(r, s).contains(mx, my)) return TIPS[s];
        }
        return null;
    }

    public boolean mouseClicked(double mx, double my) {
        Minecraft mc = Minecraft.getInstance();
        if (createBtn.contains(mx, my)) { create(); return true; }
        if (shareBtn.contains(mx, my)) { mc.keyboardHandler.setClipboard(profiles.shareCurrent()); status = "Share code copied to the clipboard."; return true; }
        if (importBtn.contains(mx, my)) { importFromClipboard(); return true; }
        if (!listRect.contains(mx, my)) { confirmDelete = ""; return false; }
        for (int i = 0; i < names.size(); i++) {
            var r = rowRect(i);
            for (int s = 0; s < 4; s++) {
                if (!action(r, s).contains(mx, my)) continue;
                String name = names.get(i);
                try {
                    switch (s) {
                        case 3 -> { profiles.apply(name); status = "Loaded " + name + "."; confirmDelete = ""; }
                        case 2 -> { profiles.save(name); status = "Saved your current settings to " + name + "."; confirmDelete = ""; }
                        case 1 -> { mc.keyboardHandler.setClipboard(profiles.share(name)); status = "Share code for " + name + " copied to the clipboard."; confirmDelete = ""; }
                        default -> {
                            if (name.equals(confirmDelete)) { profiles.delete(name); status = "Deleted " + name + "."; confirmDelete = ""; }
                            else { confirmDelete = name; status = "Click Delete again to remove " + name + "."; }
                        }
                    }
                } catch (IOException e) { status = "That did not work: " + (e.getMessage() == null ? "file error" : e.getMessage()); }
                refreshKeep();
                return true;
            }
        }
        confirmDelete = "";
        return true;
    }

    private void refreshKeep() { String c = confirmDelete; refresh(); confirmDelete = c; scroll = Math.max(0, Math.min(scroll, maxScroll())); }

    public void create() {
        if (profiles.atLimit()) { status = "You can keep up to " + ProfileStore.MAX_PROFILES + " profiles."; return; }
        try {
            String name = profiles.create(nameBox.getValue());
            nameBox.setValue("");
            status = "Saved your current settings as " + name + ".";
        } catch (IOException e) { status = "Could not save the profile."; }
        refreshKeep();
    }

    private void importFromClipboard() {
        if (profiles.atLimit()) { status = "You can keep up to " + ProfileStore.MAX_PROFILES + " profiles."; return; }
        try {
            String name = profiles.importCode(Minecraft.getInstance().keyboardHandler.getClipboard());
            status = "Imported as " + name + ". Press Load to use it.";
        } catch (IllegalArgumentException e) { status = e.getMessage(); }
        catch (IOException e) { status = "Could not save the imported profile."; }
        refreshKeep();
    }

    public boolean mouseScrolled(double mx, double my, double v) {
        if (!listRect.contains(mx, my) || maxScroll() == 0) return false;
        scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) (v * ROW_H)));
        return true;
    }

    public String activeName() { return active; }
    public List<String> names() { return names; }

    // Quick actions for the header drop-down; each returns a short message for the player.
    public String load(String name) {
        try { profiles.apply(name); refresh(); return "Loaded profile " + name + "."; }
        catch (IOException e) { return "Could not load " + name + "."; }
    }
    public String saveActive() {
        if (active.isEmpty()) return "Create a profile first (Profiles page).";
        try { profiles.save(active); return "Saved your settings to " + active + "."; }
        catch (IOException e) { return "Could not save " + active + "."; }
    }
    public String copyShareCode() {
        Minecraft.getInstance().keyboardHandler.setClipboard(profiles.shareCurrent());
        return "Share code copied. Friends can paste it under Profiles > Import.";
    }
}
