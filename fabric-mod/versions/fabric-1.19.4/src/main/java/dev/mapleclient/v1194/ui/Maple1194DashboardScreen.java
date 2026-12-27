package dev.mapleclient.v1194.ui;

import dev.mapleclient.compat.PlatformDescriptor;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.runtime.RuntimeEnvironment;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleDashboardDesign;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.vertex.PoseStack;

/** Minimal 1.19.4 production-shaped screen using shared Core layout, runtime, and theme decisions. */
public final class Maple1194DashboardScreen extends Screen {
    private static final int MARGIN = 22;
    private final Screen parent;
    private MapleTheme theme;

    public Maple1194DashboardScreen(Screen parent) {
        super(Component.literal("Maple Client"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        theme = Appearance.theme(MapleConfig.get(minecraft.gameDirectory.toPath()));
        addRenderableWidget(Button.builder(Component.literal("Back"), button -> minecraft.setScreen(parent))
            .bounds(Math.max(10, width - 112), Math.max(10, height - 32), 100, 20).build());
    }

    @Override
    public void render(PoseStack poseStack, int mouseX, int mouseY, float partialTick) {
        renderBackground(poseStack);
        int bottom = 48;
        int availableHeight = Math.max(0, height - MARGIN * 2 - bottom);
        MapleDashboardDesign.Layout layout = MapleDashboardDesign.layout(
            Math.max(0, width - MARGIN * 2), availableHeight, 0);
        int contentBottom = layout.hero().y() + layout.hero().height();
        contentBottom = Math.max(contentBottom, layout.quickHeading().y() + layout.quickHeading().height());
        for (MapleDashboardDesign.Rect card : layout.cards()) {
            contentBottom = Math.max(contentBottom, card.y() + card.height());
        }
        int originX = MARGIN;
        int originY = MARGIN + Math.max(0, (availableHeight - contentBottom) / 2);
        MapleTheme activeTheme = theme == null ? MapleTheme.LIGHT : theme;

        MapleDashboardDesign.Rect hero = layout.hero();
        drawRect(poseStack, originX + hero.x(), originY + hero.y(),
            originX + hero.x() + hero.width(), originY + hero.y() + hero.height(), activeTheme.panel);
        MapleDashboardDesign.Rect accent = layout.heroAccent();
        drawRect(poseStack, originX + accent.x(), originY + accent.y(), originX + accent.x() + accent.width(),
            originY + accent.y() + accent.height(), activeTheme.accent);
        font.draw(poseStack, "MAPLE CLIENT", originX + 22, originY + 22, activeTheme.text);
        font.draw(poseStack, "Shared product core - PoseStack-era adapter", originX + 22,
            originY + 40, activeTheme.muted);

        PlatformDescriptor platform = RuntimeEnvironment.platformDescriptor();
        int sectionY = originY + hero.height() + 14;
        drawRect(poseStack, originX, sectionY + 1, originX + 2, sectionY + 9, activeTheme.accent);
        font.draw(poseStack, "RUNTIME", originX + 7, sectionY, activeTheme.accent);
        String[] labels = {"Minecraft", "Java runtime", "Loader", "Core layout"};
        String[] values = {platform.minecraftVersion(), Integer.toString(platform.javaMajorVersion()),
            platform.loaderId(), "shared Maple Core"};
        for (int i = 0; i < layout.cards().size(); i++) {
            MapleDashboardDesign.Rect card = layout.cards().get(i);
            int left = originX + card.x();
            int top = originY + card.y();
            drawRect(poseStack, left, top, left + card.width(), top + card.height(), activeTheme.cardSurface);
            font.draw(poseStack, labels[i], left + 12, top + 5, activeTheme.muted);
            font.draw(poseStack, values[i], left + 12, top + 16, activeTheme.text);
        }

        super.render(poseStack, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    private static void drawRect(PoseStack poseStack, int x1, int y1, int x2, int y2, int color) {
        GuiComponent.fill(poseStack, x1, y1, x2, y2, color);
    }
}
