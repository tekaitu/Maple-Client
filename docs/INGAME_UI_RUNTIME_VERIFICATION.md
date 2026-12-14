# Maple Client — In-Game UI Runtime Verification & Visibility Investigation

## 1. Why the previous changes were not visible

Three compounding runtime issues prevented the in-game Fabric UI redesign and launcher theme choices from visibly taking effect when launching Minecraft:

1. **Stale Cached `maple-core.jar` Shadowing Updated Embedded Mod Builds (`src-tauri/src/maple_core.rs`)**:
   - `resolve_source_bytes` checked the local launcher cache (`core-manifest.json` + `maple-core.jar`) before falling back to `EMBEDDED`.
   - When `core-manifest.json` was absent, `.unwrap_or(true)` treated the cached JAR as strictly newer than `EMBEDDED` and deployed the old cached JAR instead of the newly compiled embedded mod.
   - Even when `core-manifest.json` was present, an identical core version string (e.g. `0.1.0` vs `0.1.0`) was not rejected in favor of the fresh `EMBEDDED` build if the comparison path allowed cached parity to win, causing older compiled JAR bytes to keep loading into `.minecraft/mods/`.
   - **Fix**: Added `resolve_source_bytes_with_embedded`, changed missing/corrupt manifest fallback from `.unwrap_or(true)` to `.unwrap_or(false)`, and enforced that cached `maple-core.jar` only overrides `EMBEDDED` when `core-manifest.json` passes SHA-256 verification **and** either `EMBEDDED` is empty/uninspectable or `crate::updater::is_newer(&meta.version, &emb.version)` is strictly `true`. Added 4 Rust unit tests in `maple_core::tests`.

2. **Disconnected Launcher -> Fabric Theme & Accent Pipeline (`src/*`, `src-tauri/src/lib.rs`, `Appearance.java`)**:
   - `MapleFabricClient.onInitializeClient()` (`fabric-mod/src/client/java/dev/mapleclient/client/MapleFabricClient.java:49-52`) already called `Appearance.syncFromLauncher(mapleConfig, System.getenv("MAPLE_THEME"), System.getenv("MAPLE_ACCENT"))`.
   - However, neither `api.launchGame` (`src/api/client.ts`) nor Tauri's `launch_game` command (`src-tauri/src/lib.rs`) forwarded the active launcher theme or accent hex, so `MAPLE_THEME` and `MAPLE_ACCENT` were never injected into the spawned Minecraft JVM environment.
   - Furthermore, `Appearance.syncFromLauncher` mapped every theme except `"dark"`, `"colorful"`, and `"light"` to `"Maple"` and wrote `appearance.lastLauncherKey` even when both environment variables were null/empty.
   - **Fix**:
     - Added `getLauncherThemeAccent(theme)` in `src/core/theme.ts` and resolved `theme`/`accent` inside `api.launchGame` (`src/api/client.ts`) when invoking Tauri `launch_game` (plus optional params on `webFallback.ts` / `webClient.ts`).
     - Added `theme: Option<String>` and `accent: Option<String>` parameters to Tauri `launch_game` (`src-tauri/src/lib.rs`), validated via `normalize_launcher_theme_env`, exporting `MAPLE_THEME` and `MAPLE_ACCENT` onto the Minecraft `Command` process.
     - Updated `Appearance.syncFromLauncher` (`fabric-mod/src/core/java/dev/mapleclient/core/theme/Appearance.java`) to map `"classic"`/`"maple"` -> `"Maple"`, `"dark"`, `"colorful"`, `"light"`, `"graphite"`, `"midnight"`, and `"glass"`, while skipping config mutation when both launcher inputs are empty.

3. **Title Screen Visual Restraint, Fallback Routing, and Vanilla Sub-Screen Links (`fabric-mod/src/client/...`)**:
   - `MapleInitializationScreen.java` and `MapleWelcomeScreen.java` returned to raw `parent` (`TitleScreen`) instead of explicitly instantiating `MapleTitleScreen`, risking vanilla `TitleScreen` flash or fall-through on completion.
   - `MapleTitleScreen.java` rendered the main button column directly over an unshaded vanilla panorama with no vignette or column backing card, drew a monochrome white wordmark, routed `"Cosmetics"` to vanilla `SkinCustomizationScreen` instead of Maple's 3D `WardrobeScreen`, had no direct Title Screen shortcut to `Appearance & themes`, and had a static non-interactive profile chip.
   - `PartnerTile.java` hardcoded `MapleTheme.DARK` instead of tracking `Look.CURRENT`.
   - `MenuButton.java` used lower card opacity and lacked a clear hover accent bar, making buttons blend weakly into bright panorama frames.
   - `MapleDashboardScreen.java` lacked direct actions for `Wardrobe` and `Appearance`, and did not display the active theme pill/badge.

---

## 2. Which of the 58 files actually affected Fabric UI

**Workspace Audit Note**: The external archive path `/.aistudio/artifacts/brain/78ccc67c-7067-46f1-a305-21814560df70/export` is **not present** on this filesystem. Instead of guessing from external export metadata, every Fabric UI and core theme file currently present in `tekaitu/Maple-Client/fabric-mod/src/` was audited directly on disk:

- **Core Layout, Theme & Identity (`fabric-mod/src/core/java/dev/mapleclient/core/`)**:
  - `theme/Appearance.java`, `theme/MapleTheme.java`, `theme/Brand.java`
  - `layout/MenuLayout.java`, `layout/ClickGuiLayout.java`, `layout/HudEditorLayout.java`
  - `identity/MapleRank.java`, `identity/MapleBadge.java`, `identity/MaplePlatformState.java`, `identity/MapleIdentity.java`
- **In-Game Screens & Rendering (`fabric-mod/src/client/java/dev/mapleclient/client/`)**:
  - `MapleFabricClient.java` (entrypoint, `ScreenEvents.AFTER_INIT` screen interception, `HudElementRegistry`)
  - `MapleTitleScreen.java` (main menu, panorama vignette, centerpiece card, 2-tone logo, Wardrobe & Appearance routing, interactive profile chip)
  - `MapleWelcomeScreen.java` (first-launch onboarding -> `MapleTitleScreen`)
  - `asset/MapleInitializationScreen.java` (asset hydration -> `MapleWelcomeScreen` / `MapleTitleScreen`)
  - `MapleMenuScreen.java` (Click GUI, category rail, module cards, `.withAppearance()`)
  - `MapleDashboardScreen.java` (Overview cards, active theme indicator, `Open mods` / `Friends` / `Wardrobe` / `Edit HUD` / `Appearance` actions)
  - `WardrobeScreen.java` (Maple 3D `.bbmodel` cosmetics & cape selector)
  - `HudEditorScreen.java` (drag/snap/align HUD widget editor)
  - `MapleJoinMultiplayerScreen.java` (server browser with Partner strip)
  - `SocialScreen.java` (in-game Friends, DM, requests, presence)
  - `ModSettingsScreen.java` (standalone module settings screen)
  - `ColorPickerScreen.java` (HSB/Hex modal picker)
- **Shared Client UI Components (`fabric-mod/src/client/java/dev/mapleclient/client/ui/`)**:
  - `AppearancePage.java`, `MapleUi.java`, `MenuButton.java`, `PartnerTile.java`, `TopNavBar.java`, `ModCard.java`, `ModPane.java`, `SettingsPanel.java`, `ProfilesPage.java`, `MapleButton.java`, `MapleScreen.java`, `Look.java`, `Gfx.java`, `Glyphs.java`
- **3D Cosmetics, HUD, Mixins & Nametag Glyphs**:
  - `glyph/MapleGlyph.java`, `cosmetics/*`, `mixin/*` (`EntityRendererMixin`, `AvatarRendererMixin`, `PlayerTabOverlayMixin`, `GuiMixin`, etc.), `render/McCanvas.java`

---

## 3. Which files affected only Launcher/frontend UI

The following files affect **only** the Tauri/React desktop Launcher UI and desktop IPC bridge (never rendered inside the Minecraft Java window):

- **Launcher Frontend (`src/`)**:
  - `src/core/theme.ts` (`THEMES`, `WELCOME_THEMES`, `getTheme`, `setTheme`, `getLauncherThemeAccent`)
  - `src/api/client.ts` (`api.launchGame` injecting active `theme` & `accent` into Tauri IPC payload)
  - `src/api/webFallback.ts` & `src/api/webClient.ts` (signature alignment for `_theme`, `_accent`)
  - All `src/pages/*`, `src/components/*`, `src/styles/*`, `src/hooks/*`, `src/App.tsx` (launcher shell pages: Play, Versions, Mods, Skins, Servers, Friends, Settings, Accounts, etc.)
- **Launcher Tests (`tests/`)**:
  - `tests/theme.test.ts` (unit tests for `getLauncherThemeAccent` and `api.launchGame` `invoke("launch_game", ...)` args)
  - All other `tests/*.ts` / `tests/*.tsx` frontend/Vitest specs
- **Desktop Rust Backend (`src-tauri/src/`)**:
  - `src-tauri/src/lib.rs` (`launch_game` command receiving `theme` & `accent`, setting `MAPLE_THEME` & `MAPLE_ACCENT` on the spawned game `Command`)
  - `src-tauri/src/maple_core.rs` (`resolve_source_bytes_with_embedded`, preventing stale cached `maple-core.jar` from shadowing `EMBEDDED`)
  - `src-tauri/src/maple_auth.rs`, `src-tauri/src/maple_social.rs`, `src-tauri/src/bridge.rs`, `src-tauri/src/game.rs`, etc. (desktop launcher auth, social sync, asset downloading, JVM spawn)

---

## 4. Old vs new screen execution paths

### Title Screen & Startup Path
- **Before**:
  1. `ScreenEvents.AFTER_INIT` intercepted vanilla `TitleScreen`.
  2. When assets were unfinished or onboarding incomplete, `MapleInitializationScreen` or `MapleWelcomeScreen` called `minecraft.setScreen(parent)`, handing control back to vanilla `TitleScreen` (requiring a second `AFTER_INIT` pass).
  3. On `MapleTitleScreen`:
     - Main `"Cosmetics"` button opened vanilla `net.minecraft.client.gui.screens.options.SkinCustomizationScreen`.
     - Top-right `i[1]` icon opened vanilla `net.minecraft.client.gui.screens.options.ChatOptionsScreen`.
     - Top-right player profile badge was non-clickable.
     - Background drew raw vanilla panorama with no theme tint/vignette and no centerpiece column card.
     - `PartnerTile` forced `MapleTheme.DARK`.
- **After**:
  1. `MapleFabricClient.onInitializeClient()` calls `Appearance.syncFromLauncher(mapleConfig, MAPLE_THEME, MAPLE_ACCENT)` using the active launcher theme/accent.
  2. `MapleInitializationScreen.finish()` routes directly to `new MapleTitleScreen()` (or `new MapleWelcomeScreen(new MapleTitleScreen())`).
  3. `MapleWelcomeScreen.finish()` routes directly to `new MapleTitleScreen()` whenever `parent == null || parent.getClass() == TitleScreen.class`.
  4. On `MapleTitleScreen`:
     - `"Cosmetics"` -> `new WardrobeScreen(this)` (Maple 3D cosmetics & cape wardrobe).
     - Top-right icon `i[1]` (`Icons.SPARKLES`, tooltip `"Appearance & themes"`) -> `new MapleMenuScreen(this).withAppearance()`.
     - Top-right player profile chip click -> `new MapleDashboardScreen(this)`.
     - `renderBackground` renders `renderPanorama` + theme-reactive atmospheric tint + 5-band top/bottom vignette; `render` paints a translucent centerpiece column card, two-tone `MAPLE` + accent `CLIENT` heading, upgraded `MenuButton` cards with hover accent bar, and `Look.CURRENT`-aware `PartnerTile` cards.
     - `MapleDashboardScreen` renders `MapleUi.elevatedCard` panels, active theme badge chip top-right, and direct `Open mods`, `Friends`, `Wardrobe`, `Edit HUD`, and `Appearance` buttons.

---

## 5. Exact runtime registrations and rendering hooks

| Component | Entry / Registration Location | Runtime Mechanism |
|---|---|---|
| Fabric Client Entrypoint | `fabric-mod/src/client/java/dev/mapleclient/client/MapleFabricClient.java` (`onInitializeClient`) | Registers bridge, cosmetics, `ModRegistry` (HUD + PvP mods), `Appearance.syncFromLauncher`, `AssetManager`, `MapleKeyBindings`, `HudElementRegistry`, `ScreenEvents.AFTER_INIT`, `ClientTickEvents.END_CLIENT_TICK`. |
| Title & Pause Interception | `MapleFabricClient.java:64-88` | `ScreenEvents.AFTER_INIT` swaps `TitleScreen` -> `MapleInitializationScreen` / `MapleWelcomeScreen` / `MapleTitleScreen`; injects `"Maple  ·  Right Shift"` button + `TopNavBar` onto `PauseScreen`. |
| Click GUI Hotkey | `fabric-mod/src/client/java/dev/mapleclient/client/MapleKeyBindings.java` | Binds `key.maple.open_gui` (`Right Shift`) via `KeyBindingHelper` + `ClientTickEvents.END_CLIENT_TICK` to open `MapleMenuScreen`. |
| In-Game HUD Layer | `MapleFabricClient.java:57-62` | Attaches `maple_core:status` after `VanillaHudElements.MISC_OVERLAYS` via `HudElementRegistry.attachElementAfter(...)` delegating to `MapleHudSettings.render(graphics)`. |
| Mixins Config | `fabric-mod/src/client/resources/maple_core.mixins.json` (`dev.mapleclient.client.mixin`) | Registers all 11 client mixins: `PlayerTabOverlayMixin`, `EntityRendererMixin`, `AvatarRendererMixin`, `AvatarRenderStateMixin`, `LivingEntityRendererAccessor`, `GameRendererMixin`, `ScreenEffectRendererMixin`, `GuiMixin`, `HumanoidArmorLayerMixin`, `EquipmentLayerRendererMixin`, `EntityHitboxDebugRendererMixin`. |
| Theme Env Sync | `src/api/client.ts` -> `src-tauri/src/lib.rs` (`launch_game`) -> `MapleFabricClient.java:49-52` | Exports `MAPLE_THEME` and validated hex `MAPLE_ACCENT` to Minecraft process; read into `Appearance.syncFromLauncher` on startup. |
| Social / Platform Bridge | `MapleFabricClient.java:29, 91-102` -> `MapleBridgeClient` | Reads `MAPLE_BRIDGE_URL` + `MAPLE_BRIDGE_TOKEN` for identity verification, rank/badges, equipped 3D `.bbmodel` cosmetics, friends list, and server heartbeat. |

---

## 6. Fabric build results

- **Container Toolchain Constraint**: `java`, `javac`, `gradle` / `./gradlew`, `cargo` / `rustc`, and `git` are **not installed** in this Linux build container, so native Gradle/Fabric compilation and Cargo compilation could not be executed locally.
- **Static & Frontend Verification Executed Locally**:
  1. **Java Static Audit**: Verified all **81** Java files in `fabric-mod/src/core/java/` live under `dev/mapleclient/core/`, contain zero prohibited imports (`net.minecraft.*`, `net.fabricmc.*`, `dev.mapleclient.client.*`), and use zero post-Java-8 syntax (`record`, text blocks `"""`, arrow `switch` expressions). Checked all **191** `.java` files under `fabric-mod/src/` for structural balance; verified all **11** mixin classes referenced in `maple_core.mixins.json` and all **11** bitmap font texture providers referenced in `fabric-mod/src/main/resources/assets/maple_core/font/maple_glyph.json` exist on disk.
  2. **Rust Static Audit**: Audited all **31** `.rs` files in `src-tauri/src/` for raw-string / delimiter syntax; inspected `src-tauri/src/maple_core.rs` and `src-tauri/src/lib.rs` edits line-by-line.
  3. **Launcher TypeScript, Build & Unit Tests**:
     - `npm run typecheck` (`tsc --noEmit`): **PASSED (0 errors)**.
     - `npx vitest run`: **PASSED — 35 test files, 366 tests passed (0 failed)**, including `tests/theme.test.ts` (8 tests verifying `getLauncherThemeAccent` and `api.launchGame` forwarding `theme`/`accent` via Tauri `"launch_game"` IPC).
     - `compile_applet` (`vite build`) & `lint_applet` (`tsc --noEmit`): **PASSED**.

---

## 7. Screens actually verified

- **Static Code & Harness Verification (Verified on Disk)**:
  - `MapleTitleScreen`, `MapleWelcomeScreen`, `MapleInitializationScreen`, `MapleMenuScreen`, `AppearancePage`, `MapleDashboardScreen`, `WardrobeScreen`, `HudEditorScreen`, `MapleJoinMultiplayerScreen`, `SocialScreen`, `ModSettingsScreen`, `ColorPickerScreen`.
  - In `fabric-mod/src/client/java/dev/mapleclient/client/gametest/MapleScreenshotTest.java`, `FabricClientGameTest` tests `MapleTitleScreen`, `MapleJoinMultiplayerScreen`, `MapleMenuScreen` (main, profiles, module view), `MapleDashboardScreen`, `HudEditorScreen`, `ModSettingsScreen`, `WardrobeScreen`, and `SocialScreen` across window resolutions/GUI scales when executed via Gradle `runClientGameTest`.
- **Live Pixel / Runtime Minecraft Rendering**:
  - **Not locally executed**: No live Minecraft 1.21.11 window or `runClientGameTest` JVM process can run in this container because JDK/Gradle/LWJGL are absent. Launcher browser/Vitest checks verify React UI & IPC forwarding only, and are **not** counted as in-game Fabric screen proofs.

---

## 8. Nametag rendering results

- **End-to-End Runtime Trace**:
  1. `MapleBridgeClient` fetches the local session & platform player snapshots and populates `MapleIdentity` (UUID verification) + `MaplePlatformState` (role/rank and single equipped post-name badge).
  2. `EntityRendererMixin#maple$prefixVerified` (`EntityRenderer#getNameTag`), `AvatarRendererMixin#maple$extractCosmeticState` (`AvatarRenderer#extractRenderState`), and `PlayerTabOverlayMixin#maple$prefixVerified` (`PlayerTabOverlay#getNameForDisplay`) all delegate exclusively to `MapleGlyph.decorate(Component, UUID)`.
  3. `MapleGlyph.decorate` (`fabric-mod/src/client/java/dev/mapleclient/client/glyph/MapleGlyph.java:92-109`):
     - **Fail-closed gating**: Returns the original `Component` untouched if `name == null`, `playerId == null`, `playerId.version() == 3` (offline-mode UUID), or `!MapleIdentity.isVerified(playerId)`.
     - **Idempotence**: `hasMapleGlyphPrefix(name)` checks whether the leading character is already one of `MapleRank.glyphChar()` (`\uE000`–`\uE009`), preventing double-prefixing across `EntityRenderer` and `AvatarRenderer`.
     - **Pre-name rank leaf**: Prepends `MapleGlyph.prefix(rank)` using font `maple_core:maple_glyph` (11 bitmap providers in `fabric-mod/src/main/resources/assets/maple_core/font/maple_glyph.json` mapped to `maple_glyph.png` and `maple_glyph_regular.png`..`maple_glyph_administration.png`, all verified present on disk), inside an unstyled parent component so the custom font does not bleed into the player's team-formatted name.
     - **Single post-name badge**: Appends at most one `[Badge]` suffix via `MapleGlyph.badgeSuffix(equippedBadge)` when `equippedBadge != null && !equippedBadge.isRankOnly()`, preserving original team prefixes/colors.
- **GameTest Coverage Status**:
  - `MapleScreenshotTest.java` Part A verifies mixin attachment (`EntityRenderer`, `AvatarRenderer`, `PlayerTabOverlay`), offline/unverified fail-closed exclusion, and renders `tab-names-glyph-preview-1280x720-gui2`.
  - Part B (`MapleScreenshotTest.java:763-852`), which spawns an integrated singleplayer world, remote `Maple_Verified` / `Plain_Player` entities, tab list entries, and live nametag inspection (`world-nametags-1280x720-gui2`), is gated behind `-Dmaple.worldTests=true` and requires CI Gradle execution.

---

## 9. Remaining blockers

Because JDK/Gradle and Rust/Cargo are not installed in this container, the following CI/native verification steps must still run in GitHub Actions (or on a Windows/desktop build host) before calling the release visually signed off:

1. **Fabric Mod Compile, Unit Tests & GameTest**:
   - Run `./gradlew test` inside `fabric-mod/` (verifies Java 8 `core` boundary via `CoreBoundaryTest`, `AppearanceTest`, `MapleBridgeClientTest`, `MaplePlatformTest`, etc.).
   - Run `./gradlew runClientGameTest -Dmaple.worldTests=true` inside `fabric-mod/` and inspect the generated screenshots (`title-*`, `menu-*`, `dashboard-*`, `world-nametags-*`, `tab-names-glyph-*`).
2. **Rust / Tauri Desktop Build & Unit Tests**:
   - Run `cargo test` inside `src-tauri/` (verifies `maple_core::tests` cache/manifest precedence tests and `launcher_theme_env_normalizes_and_validates_hex_accent` in `lib.rs`).
3. **End-to-End Launcher -> Game Smoke Check**:
   - Launch Minecraft from the built Maple Tauri Launcher after toggling between **Classic**, **Colorful**, and **Light**, and confirm `MAPLE_THEME` / `MAPLE_ACCENT` sync visibly into `MapleTitleScreen`, `MapleMenuScreen`, `AppearancePage`, `WardrobeScreen`, and `MapleDashboardScreen`, and confirm fresh `maple-core.jar` deploys even when an older `0.1.0` cache exists without `core-manifest.json`.

---

## 10. Exact changed, added, and deleted file paths

### Modified Files
- `src/core/theme.ts`
- `src/api/client.ts`
- `src/api/webFallback.ts`
- `src/api/webClient.ts`
- `tests/theme.test.ts`
- `src-tauri/src/lib.rs`
- `src-tauri/src/maple_core.rs`
- `fabric-mod/src/core/java/dev/mapleclient/core/theme/Appearance.java`
- `fabric-mod/src/test/java/dev/mapleclient/core/theme/AppearanceTest.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/asset/MapleInitializationScreen.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/MapleWelcomeScreen.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/MapleMenuScreen.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/MapleTitleScreen.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/MapleDashboardScreen.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/ui/MenuButton.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/ui/PartnerTile.java`

### Added Files
- `docs/INGAME_UI_RUNTIME_VERIFICATION.md`

### Deleted Files
- None
