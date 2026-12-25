# Maple UI native integration

Maple UI is a separate Cargo repository. The Minecraft adapter lives in this project and talks to Rust through one optional JNI library. Minecraft continues to own the window, event loop, GUI scaling, and rendering context; Rust returns a bounded draw-command buffer which Maple renders through `GuiGraphics` and the existing `Gfx` helper.

Build from the Maple Client checkout on Windows:

```powershell
cargo build --manifest-path ../Maple-UI/Cargo.toml -p maple-ui-ffi --release
.\gradlew.bat runClientGameTest -PmapleUiNativeFile=../Maple-UI/target/release/maple_ui_ffi.dll
```

`mapleUiNativeFile` is optional. When provided, Gradle packages the library into `natives/<os>-<arch>/` and the Java adapter extracts it once to the process temp directory. The library is released with the screen's lifecycle, and Rust sessions are removed when the screen closes. If no artifact is provided, normal Maple startup and the production jar do not depend on Rust; only the isolated GameTest's Rust prototype cannot run.

The test-only `MapleUiRustDemoScreen` is the integration proof. It exercises component paint, resize relayout, mouse down/up, Tab focus, Enter activation, and screenshots at the existing four game-test viewport/GUI-scale combinations. `MapleComponentKit` remains the production UI system during this first integration milestone.
