package dev.mapleclient.core.theme;

import org.junit.jupiter.api.Test;
import dev.mapleclient.compat.PlatformCapability;
import dev.mapleclient.compat.PlatformDescriptor;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.settings.ModSettings;

import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapleDashboardDesignTest {
    @Test
    void dashboardGeometryIsStableAndFitsTheSharedScaleVariants() {
        int[][] dimensions = {{1280, 720}, {640, 360}, {426, 240}, {320, 180}};
        for (int[] size : dimensions) {
            MapleDashboardDesign.Layout layout = MapleDashboardDesign.layout(size[0], size[1], 2);
            assertEquals(72, layout.nativeGeometry().length);
            assertEquals(4, layout.cards().size());
            assertTrue(layout.heroAccent().x() == MapleDashboardDesign.HERO_ACCENT_X);
            assertEquals(layout.hero().height() - MapleDashboardDesign.HERO_ACCENT_INSET_Y * 2, layout.heroAccent().height());
            assertTrue(layout.hero().width() + (layout.split() ? layout.sideWidth() + MapleDashboardDesign.GAP : 0) <= size[0]);
            assertTrue(layout.heroAction().x() + layout.heroAction().width() <= layout.mainWidth());
            assertTrue(!layout.split() || layout.sessionHeading().visible());
            assertTrue(layout.split() || !layout.sessionHeading().visible());
            for (MapleDashboardDesign.Rect card : layout.cards()) {
                assertTrue(card.visible());
                assertTrue(card.x() + card.width() <= layout.mainWidth());
                assertTrue(card.y() + card.height() <= size[1]);
            }
            if (layout.session().visible()) {
                MapleDashboardDesign.Rect lastCard = layout.cards().get(3);
                assertEquals(layout.hero().y(), layout.session().y(), "the panel starts level with the hero");
                assertEquals(lastCard.y() + lastCard.height(), layout.session().y() + layout.session().height(), "and ends level with the cards");
                assertTrue(layout.session().x() + layout.session().width() <= size[0]);
                for (MapleDashboardDesign.Rect row : layout.sessionRows()) {
                    assertTrue(!row.visible() || row.x() + row.width() <= size[0]);
                }
            }
            for (MapleDashboardDesign.Rect card : layout.featuredCards()) {
                assertTrue(!card.visible() || card.y() + card.height() <= size[1]);
            }
        }
    }

    @Test
    void featuredRowsAreHiddenWhenTheyWouldCrowdQuickAccess() {
        MapleDashboardDesign.Layout compact = MapleDashboardDesign.layout(426, 180, 2);
        assertTrue(compact.featuredCards().stream().noneMatch(MapleDashboardDesign.Rect::visible));

        MapleDashboardDesign.Layout roomy = MapleDashboardDesign.layout(780, 720, 2);
        assertTrue(roomy.featuredCards().stream().anyMatch(MapleDashboardDesign.Rect::visible));
    }

    @Test
    void minecraftSpacingUsesCompactPlatformValues() {
        assertEquals(2.0f, MapleWebsiteTokens.MINECRAFT_SPACING_1);
        assertEquals(4.0f, MapleWebsiteTokens.MINECRAFT_SPACING_2);
        assertEquals(8.0f, MapleWebsiteTokens.MINECRAFT_SPACING_4);
        assertEquals(4.0f, MapleWebsiteTokens.WEBSITE_SPACING_1);
        assertEquals(8.0f, MapleWebsiteTokens.WEBSITE_SPACING_2);
    }

    @Test
    void paletteUsesTheCurrentMapleThemeAndOrangeAccent() {
        int[] palette = MapleDashboardDesign.palette(MapleTheme.LIGHT);
        assertEquals(24, palette.length);
        assertEquals(1, palette[23]);
        assertEquals(MapleTheme.LIGHT.onBackdrop, palette[22]);
        assertEquals(Brand.MAIN, palette[7]);
        assertEquals(MapleTheme.LIGHT.onAccent, palette[14]);
        assertEquals(0xF5E25303, palette[20]);
        assertEquals(0x38FFFFFF, palette[21]);
        assertEquals(new MapleDashboardDesign.Typography(7, 9, 12, 9), MapleDashboardDesign.TYPOGRAPHY);
    }

    @Test
    void paletteTellsMapleUiWhenAnimationsAreOff(@org.junit.jupiter.api.io.TempDir java.nio.file.Path folder) {
        MapleConfig config = MapleConfig.get(folder);
        assertEquals(1, MapleDashboardDesign.palette(Appearance.theme(config))[23]);
        ModSettings.set(config, Appearance.ID, ModSettings.find(Appearance.settings(), "animations"), "false");
        assertEquals(0, MapleDashboardDesign.palette(Appearance.theme(config))[23]);
    }

    @Test
    void dashboardActionsHaveStableSharedIdentityAcrossRenderers() {
        assertEquals(4, MapleDashboardDesign.quickActions().size());
        assertEquals("Settings", MapleDashboardDesign.quickActions().get(0).title());
        assertEquals(2, MapleDashboardDesign.quickActions().get(0).id());
        assertEquals("Wardrobe", MapleDashboardDesign.quickActions().get(1).title());
        assertEquals(3, MapleDashboardDesign.quickActions().get(1).id());
        assertEquals("Friends", MapleDashboardDesign.quickActions().get(2).title());
        assertEquals(4, MapleDashboardDesign.quickActions().get(2).id());
        assertEquals("Edit HUD", MapleDashboardDesign.quickActions().get(3).title());
        assertEquals(5, MapleDashboardDesign.quickActions().get(3).id());
    }

    @Test
    void dashboardActionAvailabilityComesFromTheSharedPlatformContract() {
        PlatformDescriptor legacy = new PlatformDescriptor("1.8.9", "legacy-fabric", 8,
            EnumSet.of(PlatformCapability.SCREEN_LIFECYCLE, PlatformCapability.GUI_RENDERING,
                PlatformCapability.TEXT_MEASUREMENT, PlatformCapability.KEYBOARD_INPUT,
                PlatformCapability.POINTER_INPUT));
        assertTrue(MapleDashboardDesign.quickActions(legacy).stream().noneMatch(MapleDashboardDesign.Action::enabled));

        PlatformDescriptor modern = new PlatformDescriptor("1.21.11", "fabric", 21,
            EnumSet.of(PlatformCapability.MAPLE_MODULE_SETTINGS, PlatformCapability.MAPLE_COSMETICS,
                PlatformCapability.MAPLE_SOCIAL, PlatformCapability.MAPLE_HUD_EDITOR));
        assertTrue(MapleDashboardDesign.quickActions(modern).stream().allMatch(MapleDashboardDesign.Action::enabled));
        assertTrue(MapleDashboardDesign.quickActions(legacy).stream().allMatch(action -> !action.description().isEmpty()));
    }

    @Test
    void cardsWithoutAScreenGiveWayToOnesThatWork() {
        PlatformDescriptor legacy = new PlatformDescriptor("1.8.9", "legacy-fabric", 8,
            EnumSet.of(PlatformCapability.MAPLE_MODULE_SETTINGS, PlatformCapability.MAPLE_HUD_EDITOR));
        assertEquals(java.util.Arrays.asList("Settings", "Waypoints", "Profiles", "Edit HUD"),
            MapleDashboardDesign.quickActions(legacy).stream().map(MapleDashboardDesign.Action::title).collect(java.util.stream.Collectors.toList()));
        assertTrue(MapleDashboardDesign.quickActions(legacy).stream().allMatch(MapleDashboardDesign.Action::enabled));
    }
}
