# Maple UI native integration

Maple UI is a separate Cargo repository. The Minecraft adapter lives in this project and talks to Rust through one optional JNI library. Minecraft continues to own the window, event loop, GUI scaling, and rendering context; Rust returns a bounded draw-command buffer which Maple renders through `GuiGraphics` and the existing `Gfx` helper.

Build from the Maple Client checkout on Windows:

```powershell
cargo build --manifest-path ../Maple-UI/Cargo.toml -p maple-ui-ffi --release
.\gradlew.bat runClientGameTest -PmapleUiNativeFile=../Maple-UI/target/release/maple_ui_ffi.dll
```

`mapleUiNativeFile` is optional. When provided, Gradle packages the library into `natives/<os>-<arch>/` and the Java adapter extracts it once to the process temp directory. The library is released with the screen's lifecycle, and Rust sessions are removed when the screen closes. If no artifact is provided, normal Maple startup and the production jar do not depend on Rust; the dashboard uses its existing Java/MapleComponentKit implementation as a fallback.

`MapleDashboardScreen` and `HudEditorScreen` are the current production adoptions. For the dashboard, Rust owns the responsive body layout, hero action, quick-access cards, featured partner rows, session summary, component state, hit testing, and navigation action IDs. For the HUD editor, Rust owns the widget component tree, editor layout, selection, hit testing, drag/resize gestures, keyboard nudging, popups, settings controls, and navigation. The Minecraft adapter supplies live HUD widget bounds and settings, renders each live HUD element through a host-widget draw command, applies configuration changes through Maple's existing `HudElement`/`ModSettings` APIs, translates Minecraft input, and measures/draws host text. Both screens retain their Java implementations as fallbacks whenever the optional library cannot be loaded or a Rust session cannot be created. HUD config keys and existing widget settings remain unchanged.

The focused HUD migration check can capture all four GUI scales and then exercise editor interactions. Set `MAPLE_HUD_EDITOR_CAPTURE=1` and run `runClientGameTest` with `-Dmaple.worldTests=true -Dmaple.ui.test.path=native` plus `-PmapleUiNativeFile=<path-to-maple_ui_ffi.dll>` to require Rust. To require the Java fallback, use `-Dmaple.ui.test.path=fallback -Dmaple.ui.native.disable=true`. The test verifies widget selection, keyboard movement, context actions, settings reset, resizing, dragging, navigation, and restoration of the prior `hideGui` value on close.

The test-only `MapleUiRustDemoScreen` remains an isolated component showcase. `MAPLE_DASHBOARD_CAPTURE=1` runs focused production dashboard captures at the four existing viewport/GUI-scale combinations and verifies keyboard and Minecraft mouse navigation. The ordinary `runClientGameTest` still covers the whole client and can run with `JAVA_TOOL_OPTIONS=-Dmaple.worldTests=true`.

Final production captures are checked into [`docs/screenshots/maple-ui`](../docs/screenshots/maple-ui/):

| Viewport | GUI scale | Capture |
| --- | ---: | --- |
| 854×480 | 3 | [Compact dashboard](../docs/screenshots/maple-ui/dashboard-854x480-gui3.png) |
| 1280×720 | 1 | [Scale 1](../docs/screenshots/maple-ui/dashboard-1280x720-gui1.png) |
| 1280×720 | 2 | [Dashboard](../docs/screenshots/maple-ui/dashboard-1280x720-gui2.png) · [Keyboard focus](../docs/screenshots/maple-ui/dashboard-keyboard-focus-gui2.png) |
| 1920×1080 | 4 | [Scale 4](../docs/screenshots/maple-ui/dashboard-1920x1080-gui4.png) |
