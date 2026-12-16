package dev.mapleclient.client.ui;

import dev.mapleclient.client.mod.ModKeys;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.layout.ClickGuiLayout;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Dedicated Keybinds page inside the OneConfig Mod Menu shell: lists every bindable Maple module,
 * lets the player click to rebind or unbind its in-game toggle key, and filters cleanly alongside the header search.
 */
public final class KeybindsPage {
    private static final int ROW_H = 26, ROW_GAP = 4;

    private int x, y, w, h;
    private float scroll;
    private String listeningModId = "";
    private String query = "";
    private String tipKey;
    private String tipText;
    private final MapleModal.ConfirmDialog confirmClear = new MapleModal.ConfirmDialog();

    private record EntryRect(MapleMod mod, ClickGuiLayout.Rect row, ClickGuiLayout.Rect bindBtn, ClickGuiLayout.Rect clearBtn) { }
    private final List<EntryRect> entryRects = new ArrayList<>();
    private ClickGuiLayout.Rect clearAllBtn;

    public void layout(Font font, int x, int y, int w, int h) {
        this.x = x; this.y = y; this.w = w; this.h = h;
    }

    public void setQuery(String query) {
        String next = query == null ? "" : query;
        if (!next.equals(this.query)) {
            this.query = next;
            this.scroll = 0f;
        }
    }

    public boolean isListening() { return !listeningModId.isEmpty(); }
    public boolean isModalOpen() { return confirmClear.isOpen(); }
    public boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    public String tooltip() { return tipText; }
    public Object tooltipKey() { return tipKey; }

    private List<MapleMod> entries() {
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<MapleMod> out = new ArrayList<>();
        for (MapleMod m : ModRegistry.userVisible()) {
            if (!m.available() || !ModKeys.supported(m.id())) continue;
            if (!q.isEmpty() && !(m.name() + " " + m.category().label).toLowerCase(Locale.ROOT).contains(q)) continue;
            out.add(m);
        }
        out.sort(Comparator.comparing(m -> m.name().toLowerCase(Locale.ROOT)));
        return out;
    }

    public void render(GuiGraphics g, int mx, int my, MapleTheme t) {
        Font font = Minecraft.getInstance().font;
        entryRects.clear();
        tipKey = null;
        tipText = null;

        MaplePanel.card(g, x, y, w, h, 8, t.cardSurface, t.border, 0);
        int pad = 10;
        int accentInk = t.light ? t.accent : t.accentLight;

        int hdrH = 34;
        Gfx.fillRound(g, x + 1, y + 1, w - 2, hdrH, 7, t.headerFill);
        MaplePanel.divider(g, x + 1, y + hdrH + 1, w - 2, t);
        Glyphs.draw(g, Icons.KEY, x + pad, y + 10, 14, accentInk);
        MapleUi.text(g, font, "Module Keybinds", x + pad + 20, y + 7, t.text, false);
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, "Click any pill to bind a toggle key. Backspace clears.", w - pad * 2 - 110),
            x + pad + 20, y + 19, t.muted, false);

        int clearW = 72;
        clearAllBtn = new ClickGuiLayout.Rect(x + w - pad - clearW, y + 8, clearW, 18);
        boolean clrAllHover = !confirmClear.isOpen() && clearAllBtn.contains(mx, my);
        Gfx.fillRound(g, clearAllBtn.x(), clearAllBtn.y(), clearAllBtn.w(), clearAllBtn.h(), 5, clrAllHover ? t.cardHoverFill : t.subtleSurface);
        Gfx.strokeRound(g, clearAllBtn.x(), clearAllBtn.y(), clearAllBtn.w(), clearAllBtn.h(), 5, 0.5f, clrAllHover ? t.danger : t.border);
        MapleUi.centeredSmall(g, font, "Clear all", clearAllBtn.centerX(), clearAllBtn.y() + 5, clrAllHover ? t.danger : t.muted);
        if (clrAllHover) {
            tipKey = "keybinds:clearall";
            tipText = "Unbind all module toggle keys";
        }

        List<MapleMod> list = entries();
        int listX = x + pad;
        int listY = y + hdrH + 8;
        int listW = w - pad * 2;
        int listH = Math.max(0, h - hdrH - 16);

        if (list.isEmpty()) {
            MapleUi.centeredSmall(g, font, "No matching bindable modules.", x + w / 2, listY + listH / 2 - 4, t.muted);
            return;
        }

        int totalH = list.size() * (ROW_H + ROW_GAP) - ROW_GAP;
        float maxScroll = Math.max(0, totalH - listH);
        scroll = Math.max(0f, Math.min(maxScroll, scroll));
        int rowW = listW - (maxScroll > 0 ? 7 : 0);

        McCanvas.of(g).pushClip(listX - 1, listY, listW + 2, listH);
        int ry = listY - Math.round(scroll);
        MapleConfig cfg = MapleConfig.get(Minecraft.getInstance().gameDirectory.toPath());
        for (MapleMod m : list) {
            if (ry + ROW_H >= listY && ry <= listY + listH) {
                boolean listening = listeningModId.equals(m.id());
                ClickGuiLayout.Rect row = new ClickGuiLayout.Rect(listX, ry, rowW, ROW_H);
                boolean rowHover = !confirmClear.isOpen() && mx >= listX && mx < listX + rowW && my >= Math.max(listY, ry) && my < Math.min(listY + listH, ry + ROW_H);

                Gfx.fillRound(g, row.x(), row.y(), row.w(), row.h(), 6, rowHover || listening ? t.cardHoverFill : t.subtleSurface);
                Gfx.strokeRound(g, row.x(), row.y(), row.w(), row.h(), 6, 0.5f, listening ? accentInk : (rowHover ? t.elevatedBorder : t.border));

                ModTile.draw(g, m, m.enabled(cfg), row.x() + 5, row.y() + 4, 18);
                String keyLabel = ModKeys.label(m.id());
                boolean bound = !"None".equals(keyLabel);

                int unbindW = bound ? 18 : 0;
                int bindW = Math.min(104, Math.max(64, MapleUi.smallWidth(font, listening ? "Press key..." : keyLabel) + 18));
                int rightX = row.right() - 6;
                ClickGuiLayout.Rect clrBtn = null;
                if (bound) {
                    clrBtn = new ClickGuiLayout.Rect(rightX - unbindW, row.y() + 4, unbindW, ROW_H - 8);
                    boolean ch = !confirmClear.isOpen() && clrBtn.contains(mx, my);
                    Gfx.fillRound(g, clrBtn.x(), clrBtn.y(), clrBtn.w(), clrBtn.h(), 4, ch ? t.dangerBg : t.cardFill);
                    Gfx.strokeRound(g, clrBtn.x(), clrBtn.y(), clrBtn.w(), clrBtn.h(), 4, 0.5f, ch ? t.danger : t.border);
                    Glyphs.draw(g, Icons.CLOSE, clrBtn.x() + 5, clrBtn.y() + 5, 8, ch ? t.danger : t.muted);
                    if (ch) {
                        tipKey = "keybinds:clear:" + m.id();
                        tipText = "Unbind " + m.name();
                    }
                    rightX = clrBtn.x() - 4;
                }

                ClickGuiLayout.Rect bindBtn = new ClickGuiLayout.Rect(rightX - bindW, row.y() + 4, bindW, ROW_H - 8);
                boolean bh = !confirmClear.isOpen() && bindBtn.contains(mx, my);
                Gfx.fillRound(g, bindBtn.x(), bindBtn.y(), bindBtn.w(), bindBtn.h(), 5, listening ? t.accent : (bh ? t.cardHover : (bound ? t.accentMuted : t.cardFill)));
                Gfx.strokeRound(g, bindBtn.x(), bindBtn.y(), bindBtn.w(), bindBtn.h(), 5, 0.5f, listening ? accentInk : (bound ? Gfx.withAlpha(t.accent, 0x90) : (bh ? t.elevatedBorder : t.border)));
                String pillText = listening ? "Press key..." : keyLabel;
                MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, pillText, bindBtn.w() - 8),
                    bindBtn.centerX(), bindBtn.y() + 5, listening ? t.onAccent : (bound ? t.text : t.muted));
                if (bh) {
                    tipKey = "keybinds:bind:" + m.id();
                    tipText = "Click then press any key to bind " + m.name();
                }

                int textMax = bindBtn.x() - (row.x() + 30) - 8;
                MapleUi.text(g, font, MapleUi.fitBody(font, m.name(), Math.max(24, textMax)), row.x() + 30, row.y() + (ROW_H - MapleUi.LINE) / 2, t.text, false);
                entryRects.add(new EntryRect(m, row, bindBtn, clrBtn));
            }
            ry += ROW_H + ROW_GAP;
        }
        McCanvas.of(g).popClip();

        if (maxScroll > 0) {
            MapleUi.scrollbar(g, x + w - 4, listY, listH, scroll / maxScroll, (float) listH / totalH, t);
        }
    }

    public void renderModal(GuiGraphics g, int screenW, int screenH, int mx, int my, MapleTheme t) {
        if (confirmClear.isOpen()) {
            confirmClear.render(g, Minecraft.getInstance().font, screenW, screenH, mx, my, t);
        }
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (confirmClear.isOpen()) return confirmClear.mouseClicked(mx, my, button);
        if (!listeningModId.isEmpty()) {
            listeningModId = "";
            return true;
        }
        if (!contains(mx, my) || button != 0) return false;
        if (clearAllBtn != null && clearAllBtn.contains(mx, my)) {
            confirmClear.open("Clear All Keybinds", "Unbind every Maple module toggle keybind?", "Clear all", "Cancel", Icons.KEY, () -> {
                for (MapleMod m : entries()) ModKeys.bind(m.id(), -1);
            });
            return true;
        }
        for (EntryRect er : entryRects) {
            if (er.clearBtn() != null && er.clearBtn().contains(mx, my)) {
                ModKeys.bind(er.mod().id(), -1);
                return true;
            }
            if (er.bindBtn().contains(mx, my) || er.row().contains(mx, my)) {
                listeningModId = er.mod().id();
                return true;
            }
        }
        return true;
    }

    public boolean mouseScrolled(double mx, double my, double v) {
        if (confirmClear.isOpen() || !contains(mx, my)) return false;
        scroll = Math.max(0f, scroll - (float) (v * (ROW_H + ROW_GAP)));
        return true;
    }

    public boolean keyPressed(int key) {
        if (confirmClear.isOpen()) return confirmClear.keyPressed(key);
        if (!listeningModId.isEmpty()) {
            if (key == Keys.ESCAPE) {
                listeningModId = "";
            } else {
                ModKeys.bind(listeningModId, (key == Keys.BACKSPACE || key == Keys.DELETE) ? -1 : key);
                listeningModId = "";
            }
            return true;
        }
        return false;
    }
}
