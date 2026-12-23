# Maple panorama title screen

The opening screen uses Minecraft's live title panorama through the native screen renderer. The attached 500 × 500 logo is bundled unchanged and drawn proportionally. A warm panel keeps the play actions readable while leaving the scene visible. The account, notifications and existing Maple shortcuts retain their existing handlers. Singleplayer is the primary action. Store retains its existing fallback to the Maple hub.

## Minecraft captures

- [854 × 480, GUI 3](panorama-title-854x480-gui3.png)
- [1280 × 720, GUI 1](panorama-title-1280x720-gui1.png)
- [1280 × 720, GUI 2](panorama-title-1280x720-gui2.png)
- [1920 × 1080, GUI 4](panorama-title-1920x1080-gui4.png)

These captures come from Minecraft 1.21.11 with Fabric Loader 0.20.1. The GameTest environment uses a test player. The native panorama happens to show a nighttime scene in these captures. Its lighting and rotation remain controlled by Minecraft.

## Review

The previous [title](../fabric-ui/after/title.png) used a fixed ambient backdrop and centered controls. The new layout exposes the game panorama, groups play actions on the left and retains account and shortcuts at the upper right. The official supplied logo stays intact. The layout draws from the reference's clear action hierarchy and compact utility grouping. The previous [source research](../ingame-design/research.md) distinguishes public OneClient source from visual references.

The screenshot review caught an incorrect texture region that hid the logo and a clipped account name. Both were corrected before the final captures. The navigation still uses existing Maple icon controls and tooltips. Hover, keyboard focus and press states are implemented for the new action buttons.

## Verification

The full `runClientGameTest` passed before the final surface refinements. The focused capture run passed after the final changes, including Java compilation. To reproduce in PowerShell from `fabric-mod`, set `$env:MAPLE_TITLE_CAPTURE = '1'` and run `.\gradlew.bat runClientGameTest --no-daemon`. Remove the environment variable afterward to restore the full suite.

## Remaining scope

The connected Figma file could not be updated. The Figma MCP returned its Starter-plan call-limit error on the design write. The existing file and previous research remain unchanged. The screenshots here are the implemented direction and can serve as review references once the connector is available.

The wardrobe, social, settings and HUD editor still use their existing designs. Their redesign and dedicated Figma frames remain pending. The full GameTest was not repeated after the last surface refinements. No runtime hover or keyboard-interaction screenshots were captured.
