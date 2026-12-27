# Maple Dashboard convergence

## Technical choice

The 1.8.9 adapter hosts Maple-UI's existing Rust Dashboard through the same JNI API v3 entry point used by the 1.21.11 native path. JNI is appropriate here because both Java 8 and Java 21 can call the stable JNI ABI, and the native library owns the Dashboard tree, interaction state, and draw-command generation. The Minecraft adapters translate host input and implement the draw commands with the APIs available to each runtime.

The Java 8 adapter does not implement a second Dashboard component hierarchy. A native library with an incompatible API or no native library produces an explicit unavailable state on this legacy screen. Modern 1.21.11 keeps its existing Java fallback for installations without a compatible native library.

## Shared Dashboard responsibilities

| Responsibility | Shared owner | Notes |
| --- | --- | --- |
| Product capabilities, theme selection, live dashboard data | Maple Core / compatibility contract | Core is Java 8 bytecode and has no Minecraft or Fabric dependency. Legacy exposes only the capabilities it actually implements. |
| Dashboard logical geometry | `MapleDashboardDesign` in Maple Core | Both native adapters pass the same flattened geometry contract and palette to Rust. |
| Dashboard component hierarchy and states | Maple-UI Rust `Session::dashboard_from_shared_spec` | Modern native and legacy JNI create the same tree, component IDs, enabled/disabled action states, action IDs, focus/input behavior, and render command stream. |
| Keyboard/mouse behavior and action queue | Maple-UI Rust | Each adapter translates host events and dispatches returned shared action IDs through its own screen lifecycle. |
| Text metrics | Host callback | Rust layout asks the active Minecraft font backend for measurements. |

The Dashboard currently consumes Core-computed geometry rather than the generic Rust flex layout engine. The tree and behavior are shared; the logical geometry algorithm is the Core Dashboard contract.

## Version-specific rendering and lifecycle

- **1.21.11 native:** Java 21 Fabric screen lifecycle, Minecraft `GuiGraphics`/render pipelines, Minecraft font and texture management, and modern input translation.
- **1.8.9:** Java 8 Legacy Fabric screen lifecycle, LWJGL 2 input translation, Minecraft `TextRenderer` metrics, and a fixed-function OpenGL 2D draw-command backend. The backend restores texture/blend/scissor/cull enable state after a frame. Region blur and texture/host-widget draw commands are not implemented by this backend; the current Dashboard does not rely on those commands.
- **Modern Java fallback:** MapleComponentKit remains a separate Java component renderer. It consumes the shared Core layout/theme/action/data contract, but it does not execute the Rust component tree. Its continued existence is intentional for native-unavailable 1.21.11 installs; exact component-tree parity with the Rust path is not claimed.
- **Screen shell:** The Minecraft panorama and each version's enclosing screen/navigation lifecycle remain host-owned. This slice shares the Dashboard body, not every surrounding title-screen or global navigation element.

## Runtime capability behavior

The Core descriptor determines whether each quick action is enabled. The 1.8.9 adapter currently advertises Multiplayer only; module/settings, cosmetics/wardrobe, social, and HUD actions are rendered disabled with an unavailable explanation instead of being routed to non-existent services. 1.21.11 retains its existing live actions.

Native loading checks API version 3 before creating a session. A mismatch logs a warning and selects the Java fallback on modern Minecraft. On legacy, native absence/incompatibility is displayed explicitly because this slice does not add an independent Java Dashboard implementation.

## Verification record

- Modern 1.21.11 native GameTest: passed with the built Windows Maple-UI DLL; exercised dashboard layout combinations and interaction checks.
- Modern Java fallback GameTest: passed with native disabled.
- Incompatible JNI API test: passed; the API v1 library was rejected against API v3 and Java fallback was selected.
- Modern Java/Core checks: `check`, `build`, `verifyCoreJava8`, and `verifyRemapJarIsolation` passed after the client-side API v3 changes. Core class files remain Java 8 major 52.
- Maple-UI Rust: `cargo fmt --check`, workspace tests (86 passed), strict Clippy, and release build passed.
- Legacy artifact checks: `build` and `verifyLegacyArtifact` passed after both renderer fixes. The check verifies Java class major 52 and requires the shared glyph atlas to be copied into the 1.8.9 mod namespace.
- Legacy runtime: launched as Java 8 under the JDK 21 Gradle host and loaded the packaged `maple_ui_ffi.dll` (verified through the Java process module list). The shared Dashboard opened; Browse Servers reached Minecraft's Multiplayer screen, and Escape returned through the Dashboard to the vanilla title screen. The runtime was closed with Alt+F4. Legacy logs are unusable for app diagnostics because this 1.8.9 toolchain's Log4j configuration is invalid; it also emits the existing Twitch initialization warning.
- Legacy visual inspection: the live screenshot at 856×512 after the triangle-fan fix showed complete panel surfaces, with no diagonal holes. It also showed the missing-texture block in icon slots. Runtime lookup traced this to `maple_core:textures/gui/glyphs.png` not being visible through the 1.8.9 resource manager despite the file being packaged. The adapter now mirrors the authoritative atlas into its own `maple_client_legacy` namespace and points its backend there; artifact verification confirms the mirror is packaged. The corrected atlas path has not yet been visually verified in a fresh runtime capture.
- Screenshot captured before the glyph namespace fix: [`2026-12-27_22.45.27.png`](../../fabric-mod/versions/legacy-1.8.9/build/run/screenshots/2026-12-27_22.45.27.png). This screenshot is diagnostic evidence for the panel fix, not final visual acceptance evidence.

## Remaining limitations

1. Capture and visually inspect a fresh legacy Dashboard after the adapter-namespace atlas fix, at more than one GUI scale/window size.
2. Exercise legacy Dashboard open, primary action, Escape return, repeated open/close, and clean shutdown again after the atlas fix.
3. Add a Java fallback backed by the shared tree only if modern deployments require identical component-tree execution without native libraries; the current compatibility fallback is separate by design.
4. Implement legacy blur and texture commands only if a shared production Dashboard starts requiring them.

The project should not describe the legacy Dashboard as fully runtime-qualified until the first two items are completed.
