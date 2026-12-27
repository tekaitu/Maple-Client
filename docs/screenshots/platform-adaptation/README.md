# Minecraft and launcher visual review

The screenshots in `reviewed/native` and `reviewed/java-fallback` were captured from Minecraft 1.21.11 GameTests at the listed framebuffer sizes and GUI scales. The native run loaded the freshly built Maple-UI DLL; the fallback run set `maple.ui.native.disable=true`. A larger unfiltered capture archive remains in the local working tree.

## Responsive matrices

Dashboard, title screen, and HUD editor were captured at 1920×1080 with GUI scales 1–4. Each also has a compact 854×480 GUI-scale-3 capture.

| Screen | Native Maple-UI | Java fallback |
| --- | --- | --- |
| Dashboard, GUI 1 | [capture](reviewed/native/0000_maple-dashboard-rust-1920x1080-gui1.png) | [capture](reviewed/java-fallback/0000_maple-dashboard-java-fallback-1920x1080-gui1.png) |
| Dashboard, GUI 2 | [capture](reviewed/native/0001_maple-dashboard-rust-1920x1080-gui2.png) | [capture](reviewed/java-fallback/0001_maple-dashboard-java-fallback-1920x1080-gui2.png) |
| Dashboard, GUI 3 | [capture](reviewed/native/0002_maple-dashboard-rust-1920x1080-gui3.png) | [capture](reviewed/java-fallback/0002_maple-dashboard-java-fallback-1920x1080-gui3.png) |
| Dashboard, GUI 4 | [capture](reviewed/native/0003_maple-dashboard-rust-1920x1080-gui4.png) | [capture](reviewed/java-fallback/0003_maple-dashboard-java-fallback-1920x1080-gui4.png) |
| Title screen, GUI 1 | [capture](reviewed/native/0008_maple-title-parity-rust-1920x1080-gui1.png) | [capture](reviewed/java-fallback/0008_maple-title-parity-java-fallback-1920x1080-gui1.png) |
| Title screen, GUI 2 | [capture](reviewed/native/0009_maple-title-parity-rust-1920x1080-gui2.png) | [capture](reviewed/java-fallback/0009_maple-title-parity-java-fallback-1920x1080-gui2.png) |
| Title screen, GUI 3 | [capture](reviewed/native/0010_maple-title-parity-rust-1920x1080-gui3.png) | [capture](reviewed/java-fallback/0010_maple-title-parity-java-fallback-1920x1080-gui3.png) |
| Title screen, GUI 4 | [capture](reviewed/native/0011_maple-title-parity-rust-1920x1080-gui4.png) | [capture](reviewed/java-fallback/0011_maple-title-parity-java-fallback-1920x1080-gui4.png) |
| HUD editor, GUI 1 | [capture](reviewed/native/0000_hud-editor-native-1920x1080-gui1.png) | [capture](reviewed/java-fallback/0000_hud-editor-fallback-1920x1080-gui1.png) |
| HUD editor, GUI 2 | [capture](reviewed/native/0001_hud-editor-native-1920x1080-gui2.png) | [capture](reviewed/java-fallback/0001_hud-editor-fallback-1920x1080-gui2.png) |
| HUD editor, GUI 3 | [capture](reviewed/native/0002_hud-editor-native-1920x1080-gui3.png) | [capture](reviewed/java-fallback/0002_hud-editor-fallback-1920x1080-gui3.png) |
| HUD editor, GUI 4 | [capture](reviewed/native/0003_hud-editor-native-1920x1080-gui4.png) | [capture](reviewed/java-fallback/0003_hud-editor-fallback-1920x1080-gui4.png) |

The title screen uses Maple's shared Minecraft screen implementation in both test configurations; its “native” capture confirms the title remains intact while the optional native library is loaded, rather than indicating a separate Rust title renderer.

## Additional screen and interaction captures

- [Compact dashboard, Rust](reviewed/native/0004_maple-dashboard-rust-854x480-gui3.png) · [Java](reviewed/java-fallback/0004_maple-dashboard-java-fallback-854x480-gui3.png)
- [Dashboard hover state, Rust](reviewed/native/0007_maple-dashboard-rust-hero-hover-1280x720-gui2.png) · [Java](reviewed/java-fallback/0007_maple-dashboard-java-fallback-hero-hover-1280x720-gui2.png)
- [Dashboard keyboard focus, Rust](reviewed/native/0006_maple-dashboard-rust-keyboard-focus-1280x720-gui2.png) · [Java](reviewed/java-fallback/0006_maple-dashboard-java-fallback-keyboard-focus-1280x720-gui2.png)
- [HUD reset dialog, Rust](reviewed/native/0012_hud-editor-reset-dialog-1280x720-gui2.png) · [Java](reviewed/java-fallback/0012_hud-editor-reset-dialog-1280x720-gui2.png)
- [HUD context menu, Rust](reviewed/native/0006_hud-editor-context-menu-1280x720-gui2.png) · [Java](reviewed/java-fallback/0079_hud-editor-context-menu-1280x720-gui2.png)
- [HUD widget list, Rust](reviewed/native/0086_hud-editor-widgets-list-1280x720-gui2.png) · [Java](reviewed/java-fallback/0082_hud-editor-widgets-list-1280x720-gui2.png)
- [Settings preview, Rust](reviewed/native/0014_settings-armor_status-854x480-gui3.png) · [Java](reviewed/java-fallback/0013_settings-armor_status-854x480-gui3.png)
- [Settings dropdown, Rust](reviewed/native/0114_dropdown-fps-format-1280x720-gui2.png) · [Java](reviewed/java-fallback/0109_dropdown-fps-format-1280x720-gui2.png)
- [Multiplayer](reviewed/native/0019_multiplayer-1280x720-gui1.png) · [Wardrobe](reviewed/native/0026_wardrobe-default-1280x720-gui1.png) · [Social](reviewed/native/0027_social-1280x720-gui1.png) · [Settings](reviewed/native/0014_settings-armor_status-854x480-gui3.png)

## Visual review notes

- The dashboard uses the same Minecraft geometry snapshot in Java and Rust. Its cream Website surfaces, graphite text, orange action, session panel, and responsive card grid align at GUI scales 1–4; minor host-font rasterization differences remain.
- The animated Minecraft panorama and player model remain visible on the title screen. The official Maple leaf artwork was not edited.
- The HUD editor is not yet visually equivalent between renderers. Rust places the widget settings in a right-side surface and uses a top toolbar in the captured state; Java fallback uses its existing floating settings panel and collision-aware toolbar. Functionality remains available in both paths, but the differing composition is a known parity gap.
- At compact 854×480 / GUI scale 3, settings text is ellipsized where the host font and fixed compact panel leave insufficient width. The panel remains scrollable; the screenshot documents that density boundary rather than claiming all descriptions fit.
- The reset-options confirmation now uses the contextual **Reset / Cancel** labels in the native path. Both paths use the Website light palette, but their modal placement and surrounding HUD editor layout differ.

## Launcher check

The Tauri + React launcher was opened and inspected at its desktop development window size. A smaller native-window capture was not made because the active window reported external user input during the resize attempt. The frontend production build passed; launcher component tests still have five unrelated existing failures (details in the engineering report).
