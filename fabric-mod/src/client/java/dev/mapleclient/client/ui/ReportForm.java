package dev.mapleclient.client.ui;

import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/** Reports a player to the Maple team: what it is about, what happened, and what became of it. The screen sends it. */
public final class ReportForm {
    private static final int LEAST = 4, MOST = 1000, CHIP = 16, GAP = 4;
    /** What Maple's service calls the reasons, and what the player reads. */
    private static final String[] IDS = {"spam", "harassment", "impersonation", "scam", "inappropriate_content", "other"},
        LABELS = {"Spam", "Harassment", "Impersonation", "Scam", "Inappropriate content", "Something else"};

    private enum State { WRITING, SENDING, SENT }

    private State state = State.WRITING;
    private int category = -1;
    private String text = "", error = "";
    private Rect field;
    private int footerY;
    private MultiLineEditBox box;
    private MapleButton send;

    public String category() { return IDS[category]; }
    public String text() { return text.trim(); }
    public boolean typing() { return box != null && box.isFocused(); }

    public void sending() { state = State.SENDING; error = ""; }
    public void sent() { state = State.SENT; }
    public void failed(String why) { state = State.WRITING; error = why == null || why.isBlank() ? "The report could not be sent." : why; }

    private boolean ready() { return state == State.WRITING && category >= 0 && text().length() >= LEAST; }

    /** Adds the controls for {@code area}. {@code rebuild} runs when they must be made again. */
    public void build(Rect area, Font font, MapleTheme t, Consumer<AbstractWidget> add, Runnable rebuild, Runnable submit, Runnable close) {
        box = null;
        send = null;
        footerY = area.bottom() - 20;
        if (state == State.SENT) {
            add.accept(MapleButton.primary(area.x(), area.y() + 34, 70, 20, Component.literal("Done"), b -> close.run()));
            return;
        }
        int x = area.x(), y = area.y() + 15;
        for (int i = 0; i < LABELS.length; i++) {
            int w = MapleUi.bodyWidth(font, LABELS[i]) + 16, index = i;
            if (x > area.x() && x + w > area.right()) {
                x = area.x();
                y += CHIP + GAP;
            }
            add.accept(MapleButton.tab(x, y, w, CHIP, Component.literal(LABELS[i]), -1, i == category, b -> {
                category = index;
                rebuild.run();
            }));
            x += w + GAP;
        }
        y += CHIP + 6;
        field = new Rect(area.x(), y, area.w(), Math.max(20, Math.min(110, footerY - 6 - y)));
        footerY = Math.min(footerY, field.bottom() + 6);
        box = MultiLineEditBox.builder().setX(field.x() + 2).setY(field.y() + 1).setTextColor(t.text).setTextShadow(false).setCursorColor(t.text)
            .setShowBackground(false).setShowDecorations(false).build(InputFont.small(font), field.w() - 4, field.h() - 2, Component.literal("What happened"));
        box.setCharacterLimit(MOST);
        box.setValue(text);
        box.setValueListener(value -> {
            text = value;
            send.active = ready();
        });
        add.accept(box);
        send = MapleButton.primary(area.x(), footerY, 84, 20, Component.literal(state == State.SENDING ? "Sending..." : "Send report"), b -> submit.run());
        send.active = ready();
        add.accept(send);
        add.accept(MapleButton.of(area.x() + 90, footerY, 60, 20, Component.literal("Cancel"), b -> close.run()));
    }

    /** Draws under the controls. */
    public void draw(GuiGraphics g, Font font, Rect area, String player, MapleTheme t) {
        if (state == State.SENT) {
            int y = area.y() + 2;
            MapleUi.text(g, font, MapleUi.fitBody(font, "Report about " + player + " sent", area.w()), area.x(), y, t.text, false);
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, "The Maple team reviews it.", area.w()), area.x(), y + 13, t.muted, false);
            return;
        }
        MapleUi.text(g, font, MapleUi.fitBody(font, "Report " + player, area.w()), area.x(), area.y(), t.text, false);
        MapleTextField.drawChrome(g, field.x(), field.y(), field.w(), field.h(), 6, typing(), t);
        if (text.isEmpty() && !typing()) MapleUi.smallText(g, font, MapleUi.fitSmall(font, "What happened? The Maple team reads this.", field.w() - 16), field.x() + 7, field.y() + 6, t.muted, false);
        int x = area.x() + 158, w = area.right() - x;
        String note = !error.isEmpty() ? error : state == State.SENDING ? "" : category < 0 ? "Choose a reason above" : text().length() < LEAST ? "Describe what happened" : text.length() + " / " + MOST;
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, note, w), x, footerY + 6, error.isEmpty() ? t.muted : t.danger, false);
    }
}
