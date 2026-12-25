# Source map and foundation decision

See the [source reuse and language bridge assessment](REUSE_ASSESSMENT.md) for a component-by-component decision on direct reuse, porting, licensing, and Kotlin/Rust/C++ integration.

## Revisions inspected

| Repository | Revision | Ownership and license |
| --- | --- | --- |
| [OneClient](https://github.com/Polyfrost/OneClient/tree/ccdbd8380e4c9b4e2b1898e153b1d4ba0aa687c5) | ccdbd8380e4c9b4e2b1898e153b1d4ba0aa687c5 | GPLv3. Its title integration adds a bundle-manager button when PolyPlus is absent. It does not own the full lobby. |
| [OneLauncher](https://github.com/Polyfrost/OneLauncher/tree/ffcb75ce390b9eb0cf15b0cfec6feabd5b98e1d3) | ffcb75ce390b9eb0cf15b0cfec6feabd5b98e1d3 | GPLv3 with separate notices. Desktop launcher, bundle installation and attribution. No in-game renderer. |
| [PolyPlus](https://github.com/Polyfrost/PolyPlus/tree/293434a209c1cdfc3106426b2a428451705ae9cf) | 293434a209c1cdfc3106426b2a428451705ae9cf | GPLv3. Owns the OneClient lobby and classic menu. Its code and art are not incorporated. |
| [OneConfig](https://github.com/Polyfrost/OneConfig/tree/c92b639a2696dc6d8ad89d671ab2a61dedf92d1f) | c92b639a2696dc6d8ad89d671ab2a61dedf92d1f | LGPLv3 plus additional OneConfig terms, including visible attribution on covered interfaces subject to exceptions. |
| [PolyCompose](https://github.com/Polyfrost/PolyCompose/tree/8c89797f12c2a2121f8aa014c53b323e13d1deb3) | 8c89797f12c2a2121f8aa014c53b323e13d1deb3 | LGPLv3 plus the OneConfig additional terms. Kotlin/Compose host with Fabric API and Fabric Language Kotlin integration. |
| [WalksyLib](https://github.com/Walksy/WalksyLib/tree/4fc94eebb191d9a233f7022276a99cab4cf2419d) | 4fc94eebb191d9a233f7022276a99cab4cf2419d | MIT, Copyright (c) 2026 Walksy. Individual assets and dependencies require separate review. |

## Source ownership

Paths below are relative to the pinned repositories above.

| Capability | Source and behavior |
| --- | --- |
| Title entry | OneClient `src/main/java/org/polyfrost/oneclient/mixin/MixinTitleScreen.java` handles legacy injection. `src/main/kotlin/org/polyfrost/oneclient/ui/OneClientUi.kt` adds a native sprite button and defers when PolyPlus owns the menu. |
| Launcher | The OneLauncher monorepo's `packages/oneclient_app/src/components/button.rs` and `src/view/app/home/index.rs` implement desktop controls and home. They do not render Minecraft screens. Its `ATTRIBUTION.md` lists separately licensed material. |
| Classic menu composition | PolyPlus `src/main/kotlin/org/polyfrost/polyplus/client/gui/PolyPlusMainMenuScreen.kt` owns centered play actions, side quickplay and player preview, edge controls and account dialog. In the same directory, `MenuScale.kt`, `MenuWidgets.kt`, `MenuChrome.kt` and `MenuPanorama.kt` handle scale, controls, chrome and backdrop. `MenuWidgets.PillButton` uses OneConfig's TextButton, `MenuPlayerPreview` renders the player and `lobbyshell/LobbyKit.kt` defines `sceneFrost`. `src/main/java/org/polyfrost/polyplus/mixin/client/MixinTitleScreen.java` delegates replacement. |
| Lobby and navigation | PolyPlus `client/gui/PolyPlusLobbyScreen.kt`, `client/gui/lobbyshell/LobbyShell.kt`, `LobbyDock.kt`, `LobbyChrome.kt`, `LobbyPlayUnit.kt` own page state, navigation, dock and play actions. Its live world scene is separate from the classic panorama. |
| Screens and overlays | OneClient `src/main/kotlin/org/polyfrost/oneclient/ui/UiKit.kt`, `BundleManagerScreen.kt`, `Prompts.kt` compose a bounded window, header, scrolling cards, tooltips and modal prompts. Shared controls come from OneConfig/PolyCompose. |
| Controls and themes | OneConfig `modules/ui-compat/src/main/kotlin/org/polyfrost/oneconfig/api/ui/v1/components/` includes Button, IconButton, Dropdown, HoverTooltip and RangeSlider. In the same package root, `theme/OneConfigTheme.kt` supplies theme integration. These are compatibility wrappers over the design UI. |
| HUD | OneConfig `minecraft/src/main/kotlin/org/polyfrost/oneconfig/internal/ui/compose/impls/HudEditorUIScreen.kt` connects the editor to HUD services. WalksyLib `src/main/java/main/walksy/lib/core/hud/HudEditScreen.java` handles editing and `api/hud/HudPlacement.java` defines placement. |
| Layout and input | PolyCompose `core/src/main/kotlin/org/polyfrost/compose/layout/PolyLayoutEngine.kt` measures and arranges; `host/GameInputLayer.kt` orders input. `src/main/kotlin/org/polyfrost/compose/minecraft/screen/ComposeScreen.kt` owns Minecraft integration. |
| Drawing, text and resources | PolyCompose `core/src/main/kotlin/org/polyfrost/compose/backend/PolyCanvas.kt`, `backend/PolyText.kt`, `mc/McFontQueue.kt`, `render/BitmapTextureCache.kt` bridge drawing, metrics and texture retention. |
| Shapes and shadows | PolyCompose `core/src/main/kotlin/org/polyfrost/compose/render/ShapeDrawing.kt` and `PolyShadow.kt` implement shape and shadow drawing. `effect/BackdropModifier.kt` handles backdrop effects. `composables/PolyModifier.kt` composes modifiers. |
| Fonts and input | PolyCompose `core/src/main/kotlin/org/polyfrost/compose/render/FontManager.kt`, `text/MinecraftText.kt` and `host/GameInputLayer.kt` manage fonts, Minecraft text and input routing. |
| Walksy screen and controls | `src/main/java/main/walksy/lib/core/gui/WLScreen.java` bridges screen rendering and overlay routing. `core/gui/widget/WLButton.java` owns hover, press and keyboard activation. `core/gui/widget/ScrollPanel.java` clips and recycles rows. `core/gui/modal/PopoverHost.java` owns popover layering. |
| Walksy motion | `core/gui/widget/ScrollGlide.java` preserves scroll velocity across retargeting. `core/utils/MathUtils.java` supplies exponential approach. `core/gui/animation/ScreenAnimation.java` computes transitions. |
| Walksy rendering and styling | `core/render/WLGraphics2D.java`, `WLRenderSystem.java`, `core/gui/style/Theme.java` own drawing and material behavior. `WLGraphics2D.GlassBuilder` submits glass render state, and its rounded gradient and blit methods carry the current scissor. Version-specific `versions/1.21.11/` supplies Minecraft bindings. |
| Walksy configuration | `src/main/java/main/walksy/lib/api/config/ConfigBuilder.java` collects categories and builds a Config, while `api/config/option/builder/OptionPageBuilder.java` and the typed option builders describe options. `core/gui/WalksyLibPanelScreen.java` hosts the configuration UI. Maple retains its own configuration and persistence. |

## Decision

WalksyLib's MIT motion utilities are suitable for a small source adaptation. The screen and button implementation depend on Walksy's renderer, global instance, theme, fonts, input and version-specific bindings. Direct integration would replace Maple's rendering lifecycle and introduce a second set of settings. Its rendering also includes separately sourced material and font assets. We retain Minecraft's native screen, widget and clipping infrastructure and reuse the MIT motion algorithms in a client-side adapter. No Walksy assets are copied.

OneClient and PolyPlus GPL code cannot be incorporated into the current Maple distribution under its restrictive [LICENSE](../../LICENSE) without resolving the resulting GPL obligations. OneConfig and PolyCompose require review of LGPL combined-work and additional visible-attribution terms. PolyCompose also brings Kotlin, Compose, Fabric Language Kotlin and Fabric API dependencies. Neither is added. A separate dependency or fork would still require the applicable licensing and distribution analysis. This is an engineering assessment, not legal advice.

OneConfig's additional terms require a visible attribution on covered adapted interfaces, with exceptions for the standard version, certain noncommercial adaptations and GPL conveyance. See the [pinned license](https://github.com/Polyfrost/OneConfig/blob/c92b639a2696dc6d8ad89d671ab2a61dedf92d1f/LICENSE) for the conditions. The reference repositories also contain separately licensed dependencies and artwork. No artwork from them is packaged here.

The independent Maple menu follows the classic reference's functional grouping. It preserves Maple actions and uses the native panorama. It omits unavailable featured data and a full 3D preview when space is insufficient. The shared motion adapter stays in the client source set. Core and Services remain independent of Minecraft and Fabric.

## Visual comparison

The [PolyPlus classic reference](screenshots/polyplus-classic-1280x720-gui2.png) was captured in Minecraft 1.21.11 using PolyPlus 2.7.12, OneConfig 1.12.1 and PolyCompose 3.2.2. The temporary development launch required Loom version validation to be bypassed and extra remapping/classpath setup for the published nested dependencies. Those changes were confined to temporary files and the test launch. The capture uses a test player and does not establish a signed-in account. The temporary capture harness saved the image but failed Fabric's final title-screen assertion because PolyPlus replaced the screen. The harness was removed after capture.

The reference has a centered logo and action stack, a quick-play area on the left, a player area on the right, and utility controls at the top. Maple uses its own supplied leaf, real Maple actions and Minecraft's native panorama. The reference screenshot is for visual comparison and is not packaged with the mod.

The [previous Maple title](screenshots/maple-before-1280x720-gui2.png) and [reconstructed title](screenshots/maple-title-1280x720-gui2.png) show the before and after at 1280 × 720, GUI scale 2. The reference blurs its panorama and shows a cropped player; Maple retains the native panorama and uses Minecraft's live skin widget. Maple's quick access contains available Maple actions, and its settings and mods share a row. The title uses Maple's orange for the primary action and its own leaf artwork.

## Maple implementation

| Area | Changes |
| --- | --- |
| Title | `SceneMenuLayout` calculates center, side and compact regions. `MapleTitleScreen` owns navigation, the live skin preview, notifications and account controls. `SceneTitleButton` supplies the shared title action treatment. |
| Controls | `MapleButton`, `MenuButton` and `ModPane` use the adapted motion helper for interaction feedback. Menu, wardrobe and social scrolling use `WalksyScrollGlide`. Existing Minecraft widgets retain keyboard focus and input handling. |
| Wardrobe | The wide layout gives the cosmetics list more space beside the preview. Themes opens on demand and can be closed without leaving the wardrobe. Existing equip and theme controls remain available. |
| Social | The signed-out view centers its message and illustration within the available content area. The signed-in friends and chat layout remains in place. |
| Settings and HUD | Existing settings controls share the updated button feedback. The HUD editor places the selected widget's toolbar beside it where space permits, avoiding other widgets and drawing the toolbar above the canvas. Right-click actions remain available. |

The settings and signed-in social screen retain their existing layouts. No full replacement rendering engine, Fabric dependency, or new asset pack was introduced. The HUD placement helper is client-side and does not change saved widget positions.

## Screenshot review

The following captures came from the Minecraft 1.21.11 client GameTest.

| View | Capture |
| --- | --- |
| Compact title, 854 × 480, GUI 3 | [Screenshot](screenshots/maple-title-854x480-gui3.png) |
| Title, 1280 × 720, GUI 1 | [Screenshot](screenshots/maple-title-1280x720-gui1.png) |
| Title, 1280 × 720, GUI 2 | [Screenshot](screenshots/maple-title-1280x720-gui2.png) |
| Title, 1920 × 1080, GUI 4 | [Screenshot](screenshots/maple-title-1920x1080-gui4.png) |
| Wardrobe | [Screenshot](screenshots/maple-wardrobe-default-1280x720-gui2.png) |
| Social signed out | [Screenshot](screenshots/maple-social-1280x720-gui2.png) |
| FPS settings | [Screenshot](screenshots/maple-settings-fps-1280x720-gui2.png) |
| HUD editor | [Screenshot](screenshots/maple-hud-editor-fps-1280x720-gui2.png) |
| Dropdown | [Screenshot](screenshots/maple-dropdown-fps-format-1280x720-gui2.png) |
| Dashboard | [Screenshot](screenshots/maple-dashboard-1280x720-gui2.png) |

GUI scale is Minecraft's native setting. The compact title replaces the side regions with a vertical action list. The reference capture covers the classic menu at GUI 2 only. Signed-in social and live production accounts were not visually verified.

## Verification

With Temurin Java 21 and `JAVA_TOOL_OPTIONS=-Dmaple.worldTests=true`, `gradlew.bat test build runClientGameTest --console=plain --no-daemon` completed successfully in 4m 39s. The unit run passed 283 tests across 42 suites, with zero failures, errors or skips. The build completed `verifyClientRuntimeWithoutFabricApi`, `verifyClientWithoutFabric`, `verifyServicesIndependent` and `verifyRemapJarIsolation`. These are build checks, not proof of a Vanilla launch.

The GameTest exercised title keyboard focus and mouse navigation, wardrobe theme controls, HUD selection and dragging, scrolling, context menus, settings, dropdowns and modal actions. Opt-in world checks ran in an isolated test world, including name tags, tab-list identity, cosmetic swaps, unequipping and sign-out. Cosmetic cache counts were asserted during the lifecycle checks. No live signed-in session or remote multiplayer server was tested.

The production JAR contains the WalksyLib MIT notice. The inspected title and Core class headers reported major version 65. No third-party UI runtime was added.

## Rendering measurements

The final GameTest reported the following existing CPU-side instrumentation at 1280 × 720, GUI 2. It measures Maple menu drawing and counts instrumented draw operations. It does not measure GPU time or establish a before/after speedup.

| Screen | Samples | Average ms | p95 ms | p99 ms | Max ms | Average draw ops/frame |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Mod menu | 598 | 1.321 | 1.775 | 2.012 | 5.214 | 597 |
| FPS settings | 598 | 3.058 | 3.908 | 4.912 | 5.907 | 809 |
| Profiles | 599 | 1.115 | 1.430 | 1.595 | 3.551 | 465 |

These are results from one local software-rendered run. The world test also reported 7,635 microseconds for 2,000 cosmetic lookups. Neither measurement is a controlled comparative benchmark.

## Incorporated source

`WalksyScrollGlide` adapts WalksyLib's `ScrollGlide` to accept a caller-supplied rate and leaves pixel snapping to Minecraft. `WalksyMotion` adapts `MathUtils.approach` with an explicit reduced-motion argument. The MIT notice is packaged in `META-INF/licenses/WalksyLib-MIT.txt`. No Walksy runtime or third-party artwork is included.
