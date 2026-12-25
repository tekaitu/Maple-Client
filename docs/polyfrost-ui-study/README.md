# Maple in-game UI reconstruction

## What the reference interfaces do

The captures in [screenshots](screenshots/) are Minecraft 1.21.11 at 1280 × 720 with GUI scale 2. They use a local, isolated PolyPlus build from the pinned source revisions recorded in [the existing source and license inventory](../source-ui/README.md). The local run changed only test launch settings and suppressed the first-run tour for the capture process.

- **Lobby navigation and home.** PolyPlus `PolyPlusLobbyScreen.kt`, `lobbyshell/LobbyShell.kt`, `LobbyChrome.kt`, `LobbyDock.kt`, `LobbyPlayUnit.kt` and `LobbyPageScaffold.kt` separate persistent navigation from page content. The home page gives play actions, account and player identity, friends, and recent content distinct regions. In the Maple capture, the title remains the Minecraft panorama and the home screen is a different page.
- **Multiplayer.** `LobbyMultiplayerPage.kt` uses a page header with back, title, search and contextual actions, followed by restrained tabs and the server content. The layout gives server rows room while keeping social context on the side.
- **Wardrobe.** `MenuWardrobePage.kt` places categories in a narrow left rail, the live Minecraft player in a broad middle scene, and the current cosmetic source and controls in a right content region. It avoids turning the player preview into another small card.
- **Social.** `lobbysocial/SocialPage.kt` has a signed-out consent screen and, for a connected account, separate people/conversation navigation and message content. The captured reference was signed out. Its signed-in appearance is described from source, not claimed as a captured state.
- **Settings and controls.** OneConfig `components/PanelLayout.kt`, `Button.kt`, `IconButton.kt`, `Dropdown.kt`, `RangeSlider.kt` and `Slider.kt` define shared control behavior. Its Minecraft pages in `OneConfigPages.kt` organize categories in a searchable rail and controls into named groups. Rows keep labels, descriptions and values aligned. OneConfig's `HudEditorUIScreen.kt` hosts the HUD placement workflow.
- **Composition and input.** PolyCompose `PolyLayoutEngine.kt` measures layouts, `GameInputLayer.kt` routes focus and input, and `PolyCanvas.kt`, `PolyText.kt` and `ShapeDrawing.kt` implement the Minecraft drawing backend.
- **WalksyLib.** `WLScreen.java`, `OptionPageWidget.java`, `CategorySidebarWidget.java`, `OptionRowWidget.java`, typed control widgets, `ScrollPanel.java` and `PopoverHost.java` show configuration navigation, measured rows, clipped scrolling and overlay ownership. Maple's previous client already contained small motion adaptations. This pass takes its spacing and row structure as study material and keeps Maple's own input and rendering ownership.

The source consistently uses a small set of useful patterns: navigation remains stable while pages change, page headers gather title/search/actions, categories stay separate from content, settings are grouped into aligned rows, and major pages use distinct compositions. The reference's blue OneConfig accent, logos, artwork and exact brand treatment are not part of Maple's design.

## License review

The full pinned revision, license, and source inventory is in [docs/source-ui](../source-ui/README.md). PolyPlus and OneClient are GPLv3, OneConfig and PolyCompose include LGPL and additional attribution terms, and WalksyLib is MIT. PolyCompose also carries Kotlin, Compose, Fabric API and Fabric Language Kotlin dependency requirements. Maple's project license is not treated as permission to import these implementations. This reconstruction is independent Java and uses no Polyfrost or Walksy UI code or images. Existing Walksy motion adaptations and their packaged MIT notice predate this visual pass. Reference screenshots are retained here for internal comparison and are not packaged in the game mod.

## Maple before and after

The seven baseline captures were made by Maple's Minecraft GameTest before this pass. After captures came from the same 1280 × 720, GUI 2 run.

| Maple screen | Before | After | Main change |
| --- | --- | --- | --- |
| Title | [Before](screenshots/maple-before-title.png) | [After](screenshots/maple-after-title.png) | Native animated panorama and Maple leaf retained; current play stack and top utility rail are visible |
| Home/dashboard | [Before](screenshots/maple-before-dashboard.png) | [After](screenshots/maple-after-dashboard.png) | Compact session summary, destination tiles, and featured server entries when the validated dashboard feed contains them |
| Multiplayer | [Before](screenshots/maple-before-multiplayer.png) | [After](screenshots/maple-after-multiplayer.png) | Maple top navigation, a dedicated server page header and details region, while retaining Minecraft's saved servers, LAN scanning and buttons |
| Wardrobe | [Before](screenshots/maple-before-wardrobe-default.png) | [After](screenshots/maple-after-wardrobe-default.png) | Separate category rail, larger player preview, cosmetic collection and optional theme panel |
| Social, signed out | [Before](screenshots/maple-before-social.png) | [After](screenshots/maple-after-social.png) | Page header and compact account-connection panel |
| HUD editor | [Before](screenshots/maple-before-hud-editor-fps.png) | [After](screenshots/maple-after-hud-editor-fps.png) | Editor actions placed in a compact toolbar at an edge with fewer visible HUD widgets behind it |
| Module settings | [Before](screenshots/maple-before-settings-fps.png) | [After](screenshots/maple-after-settings-fps.png) | Same settings controls and live preview, preserving the existing screen layout |

The [PolyPlus home](screenshots/polyplus-home-1280x720-gui2.png), [multiplayer](screenshots/polyplus-multiplayer-1280x720-gui2.png), [wardrobe](screenshots/polyplus-wardrobe-1280x720-gui2.png), [signed-out social](screenshots/polyplus-social-1280x720-gui2.png) and [settings](screenshots/polyplus-settings-1280x720-gui2.png) captures allow side-by-side visual review. The signed-in social state could not be captured without a real Polyfrost account and remains unverified.

Responsive Maple captures are included for 854 × 480 requested GUI 3, 1280 × 720 GUI 1, 1280 × 720 GUI 2, and 1920 × 1080 GUI 4. Minecraft clamps the 854 × 480 request to effective GUI scale 2 to preserve its minimum logical width; the compact Wardrobe layout is selected from the measured logical content height. See [compact Wardrobe](screenshots/maple-after-wardrobe-854x480-requested-gui3.png), [GUI 1 Wardrobe](screenshots/maple-after-wardrobe-1280x720-gui1.png), and [GUI 4 Wardrobe](screenshots/maple-after-wardrobe-1920x1080-gui4.png). Multiplayer, Dashboard and Social variants are linked in the same screenshot folder.

## Maple components and screens

`MapleChrome` presents persistent navigation with labels at comfortable widths and icon-only tabs when space is tight. `MaplePage` provides shared page headers, section labels, surfaces and empty states. `MapleActionCard` is a reusable navigation item with an icon, title, description, hover response and keyboard focus. These pieces use Maple's leaf, existing glyphs, theme tokens and `#E25303`; no Polyfrost assets or new icon artwork were copied or introduced.

The dashboard has a primary play destination, four quick destinations, session facts read from Maple and Minecraft, and featured servers only when present in the validated dashboard feed. Multiplayer composes Maple navigation and a contextual details rail around Minecraft's saved server list and LAN scan. Wardrobe uses a category rail, open 3D player preview and cosmetic collection at wide sizes; the compact version collapses categories to a previous/next selector and cosmetic tiles to rows. Search remains available at larger sizes, and equip, OptiFine cape lookup and the theme option remain wired. Social keeps existing signed-in communication and privacy logic while changing the signed-out state and content placement. The module browser changes from large icon tiles into compact setting rows. HUD editing relocates the toolbar and chooses an edge with fewer intersections against visible widgets. The title keeps Minecraft's panorama and the supplied Maple leaf. Module setting forms keep their previous composition in this pass.

No Core, Services, Fabric adapter or public API boundary moved. No new runtime dependency or third-party graphic was added. `MaplePage` and `MapleActionCard` are client-side primitives, not a new retained-mode UI engine. Signed-in Social was not captured, and no live account or online server behavior was simulated. The server failures in GameTest screenshots are expected because test fixtures use example hostnames.

## Validation and limitations

Final command on Java 21: `gradlew test build runClientGameTest --console=plain --no-daemon` from `fabric-mod/`, with `JAVA_TOOL_OPTIONS=-Dmaple.worldTests=true`. The final run completed successfully in 4m25s. `test` was then forced to execute with `gradlew test --rerun-tasks --console=plain --no-daemon`: 284 tests, 0 failures, 0 errors, 0 skipped. `verifyClientWithoutFabric`, `verifyClientRuntimeWithoutFabricApi` and `verifyRemapJarIsolation` passed. The no-Fabric compile emitted 42 `EnvType.CLIENT` annotation warnings. The client GameTest wrote 119 screenshots across requested GUI scales 1, 2, 3 and 4 and completed the in-world HUD/name-tag/cosmetic checks. The test asserted that verified names receive the Maple glyph and plain names stay unchanged; the in-world captures are `world-hud-editor.png` and the numbered `0111`–`0118` files in `fabric-mod/build/run/clientGameTest/screenshots/`.

Renderer instrumentation is diagnostic only, not a hardware benchmark. The final software-rendered sample at 1280 × 720 / GUI 2 reported menu 4.029 ms average, FPS module 3.560 ms, and profiles 1.325 ms. These single-run figures establish no performance improvement or player-GPU performance claim.

The component fidelity pass records concrete deltas and implemented proportions in [component-fidelity.md](../source-ui/component-fidelity.md). It ports the source-visible state vocabulary and proportions independently into Maple's Java/GuiGraphics kit; it does not link PolyCompose, OneConfig's separately published design-ui runtime, or PolyPlus source. Signed-in Social and live account/server states remain unverified because the test run has no authenticated account or reachable fixture servers. No launcher, Rust, or native changes were part of this UI task.
