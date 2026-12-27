package dev.mapleclient.legacy.ui;

import dev.mapleclient.compat.PlatformDescriptor;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.runtime.RuntimeEnvironment;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleDashboardDesign;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;

/** First real 1.8.9 screen using the same Core layout and runtime contract as modern Maple. */
public final class MapleLegacyDashboardScreen extends Screen {
    private static final int BACK_BUTTON_ID = 2742;
    private final Screen parent;
    private MapleTheme theme;

    public MapleLegacyDashboardScreen(Screen parent) {
        this.parent = parent;
    }

    @Override
    public void init() {
        buttons.clear();
        buttons.add(new ButtonWidget(BACK_BUTTON_ID, width - 112, height - 32, 100, 20, "Back"));
        theme = Appearance.theme(MapleConfig.get(client.runDirectory.toPath()));
    }

    @Override
    public void render(int mouseX, int mouseY, float partialTicks) {
        renderBackground();
        int margin = 22;
        int bottom = 48;
        int availableHeight = Math.max(0, height - margin * 2 - bottom);
        MapleDashboardDesign.Layout layout = MapleDashboardDesign.layout(
            Math.max(0, width - margin * 2), availableHeight, 0);
        int contentBottom = layout.hero().y() + layout.hero().height();
        contentBottom = Math.max(contentBottom, layout.quickHeading().y() + layout.quickHeading().height());
        for (MapleDashboardDesign.Rect card : layout.cards()) {
            contentBottom = Math.max(contentBottom, card.y() + card.height());
        }
        int originX = margin;
        int originY = margin + Math.max(0, (availableHeight - contentBottom) / 2);
        MapleTheme activeTheme = theme == null ? MapleTheme.LIGHT : theme;

        MapleDashboardDesign.Rect hero = layout.hero();
        fill(originX + hero.x(), originY + hero.y(), originX + hero.x() + hero.width(),
            originY + hero.y() + hero.height(), activeTheme.panel);
        MapleDashboardDesign.Rect accent = layout.heroAccent();
        fill(originX + accent.x(), originY + accent.y(), originX + accent.x() + accent.width(),
            originY + accent.y() + accent.height(), activeTheme.accent);
        textRenderer.draw("MAPLE CLIENT", originX + 22, originY + 22, activeTheme.text);
        textRenderer.draw("Shared product core - legacy Minecraft adapter", originX + 22,
            originY + 40, activeTheme.muted);

        PlatformDescriptor platform = RuntimeEnvironment.platformDescriptor();
        int sectionY = originY + hero.height() + 14;
        fill(originX, sectionY + 1, originX + 2, sectionY + 9, activeTheme.accent);
        textRenderer.draw("RUNTIME", originX + 7, sectionY, activeTheme.accent);
        String[] labels = {"Minecraft", "Java runtime", "Loader", "Core layout"};
        String[] values = {platform.minecraftVersion(), Integer.toString(platform.javaMajorVersion()),
            platform.loaderId(), "shared Maple Core"};
        for (int i = 0; i < layout.cards().size(); i++) {
            MapleDashboardDesign.Rect card = layout.cards().get(i);
            int left = originX + card.x();
            int top = originY + card.y();
            fill(left, top, left + card.width(), top + card.height(), activeTheme.cardSurface);
            // The 1.8.9 font line is eight logical pixels high. Keep both lines inside
            // Core's 26px minimum card even when native GUI scaling leaves a short viewport.
            textRenderer.draw(labels[i], left + 12, top + 5, activeTheme.muted);
            textRenderer.draw(values[i], left + 12, top + 16, activeTheme.text);
        }

        super.render(mouseX, mouseY, partialTicks);
    }

    @Override
    protected void buttonClicked(ButtonWidget button) {
        if (button.id == BACK_BUTTON_ID) {
            client.setScreen(parent);
        } else {
            super.buttonClicked(button);
        }
    }

    @Override
    protected void keyPressed(char typedChar, int keyCode) {
        if (keyCode == 1) {
            client.setScreen(parent);
        } else {
            super.keyPressed(typedChar, keyCode);
        }
    }
}
