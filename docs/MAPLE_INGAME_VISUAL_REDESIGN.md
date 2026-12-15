# Maple Client — Feather-Inspired In-Game Visual Redesign

## Overview

This document details the verified architecture, visual design system, layout engines, local/launcher asset pipeline, and real-data integrations for the Feather-inspired redesign of Maple Client's Minecraft `1.21.11` Fabric in-game experience.

### Brand Identity & Clean-Room Boundaries
- **Original Maple Identity**: Built exclusively with Maple Client typography (`Inter`), ember orange `#E25303` (`Brand.MAIN`) primary accents, Maple rank leaves (`Regular`, `Plus`, `Booster`, `Partner`, `Creator`, `Prod`, `Mod`, `Head`, `Dev`, `Admin`), and Maple-owned vector/PNG assets under `assets/maple-client/v1/` and `maple_core:external/`.
- **Clean-Room & License Separation**: Zero Feather copyrighted logos, textures, or assets and zero GPL-3.0 code (`OneClient` / `OneLauncher` / `Polyfrost`) are included. Feather Client was used strictly as an architectural and spatial hierarchy reference for unified top header/tab chrome, unboxed main-menu ergonomics, floating card elevation, and two-panel social chat separation.
- **No Fabricated Data**: Server lists come strictly from Minecraft `servers.dat` and verified dashboard partner endpoints (`MapleDashboard`); social lists, friend requests, notifications, badges, and 3D cosmetics reflect real `MaplePlatformState` and `MapleSocialClient` (`/v1/social/*`) responses with explicit signed-out states.

---

## Core Design System & Themes (Java 8)

All theme and layout primitives remain inside `fabric-mod/src/core/java/dev/mapleclient/core/` under the strict **Java 8 + zero-Minecraft/Fabric/Gson import** boundary enforced by `CoreBoundaryTest`.

### Theme Tokens (`MapleTheme.java` & `Appearance.java`)
Seven synced surface palettes synchronize between the Maple Launcher and the in-game Click GUI via `Appearance.syncFromLauncher(...)` (`MAPLE_THEME` / `MAPLE_ACCENT` forwarded from `src-tauri/src/lib.rs`):

| Theme | Panel RGB | Popup RGB | Tint / Ink | Character |
|---|---|---|---|---|
| **Maple** *(default)* | `#14161A` | `#181A1F` | `#FFFFFF` | Deep slate charcoal with ember `#E25303` |
| **Dark** | `#181B19` | `#202421` | `#F3F5F4` | Neutral obsidian-graphite |
| **Colorful** | `#141E19` | `#1B2822` | `#CBEAD7` | Emerald forest dusk |
| **Light** | `#F7F4ED` | `#FFFDF9` | `#44372B` (`light = true`) | Warm parchment with espresso ink (`#2D2822`) |
| **Graphite** | `#1E1E1E` | `#242424` | `#FFFFFF` | Matte neutral studio grey |
| **Midnight** | `#0D1530` | `#121B3A` | `#9DB8FF` | Deep navy midnight |
| **Glass** | `#0F141B` *(62% alpha)* | `#20252E` *(85% alpha)* | `#FFFFFF` (`glass = true`) | Frosted translucent glass with top sheen + blur |

Extended tokens computed on `MapleTheme`:
- `cardSurface`, `cardFill`, `cardHover`, `cardHoverFill`, `cardSelected`: Layered elevated card fill states.
- `headerFill`, `railBg`, `subtleSurface`: Header strip and nested card surfaces.
- `elevatedBorder`, `border`, `divider`: Theme-reactive rim borders and `1px` structural hairline dividers.
- `accentMuted`, `accentGlow`, `badgeBg`: Restrained low-alpha accent tints for tags and active pills.
- `statusOnline`, `statusAway`, `statusPlaying`, `statusOffline`: Presence status indicator colors.

### Core Layout Engines
- **`MenuLayout.java`**: Pure Java 8 main menu geometry centered over the darkened panorama:
  - `logoMark`, `logoTextX`, `logoTextY`: Centered Maple brand leaf + two-tone `MAPLE CLIENT` wordmark.
  - `buttons[5]` & `quit`: Clean unboxed vertical stack of five action buttons (`Singleplayer`, `Multiplayer`, `Cosmetics`, `Screenshots`, primary `STORE`) and separated subtle `QUIT GAME` button + version line (`menuCard`, `sidebar`, `partnerTiles`, and `banner` are intentionally omitted and verified `null`/empty by `MenuLayoutTest`).
  - `profile`, `bell`, `icons[5]`: Top-right interactive Player Identity chip, Notification Bell button, and 5 utility square icon tiles (`Mod Menu`, `Friends & Chat`, `Appearance & Themes`, `Maple Home`, `Minecraft Options`).
- **`ClickGuiLayout.java`**: Responsive 1–4 column Click GUI geometry reserving top chrome (`MapleChrome.reserve`) and supporting resizable container width/height and split module settings pane.
- **`SocialLayout.java`**: Responsive two-panel layout (`split` on wide viewports, stacked navigation on compact screens) defining `friendsPanel` (`selfCard`, `statusToggle`, `searchBar`, `sectionTabs`, `friendsList`), `chatWindow` (`convsRail`, `chatHeader`, `recentStrip`, `chatFeed`, `chatComposer`, `sendBtn`), `notificationsDrawer`, and `clampedPopover(...)`.

---

## Reusable UI Components (`dev.mapleclient.client.ui`)

Shared rendering and input primitives powering the in-game interface:

- **Chrome & Containers**: `MapleChrome` (shared header, clock pill, player avatar chip, notification bell, Appearance/HUD shortcuts, expanded active tab + icon navigation strip, close button), `MapleScreen`, `MaplePanel` (`floating`, `rail`, `translucentCard`, `popup`, `card`, `divider`, `verticalDivider`), `TopNavBar` (used for Pause Screen overlay shortcut), `MapleModal`, `MapleSidebar`
- **Navigation & Controls**: `MenuButton`, `MapleButton`, `MapleIconButton`, `MapleTab`, `MapleTextField`, `MapleToggle`, `MapleSlider`, `MapleDropdown`, `MapleContextMenu`, `MapleTooltip`, `ModCard`, `ModPane`, `SettingsPanel`, `AppearancePage`, `ProfilesPage`
- **Identity & Alerts**: `MapleAvatar`, `MapleBadgePill`, `MaplePlayerRow`, `MapleNavigationBar`, `MapleNotificationIndicator`, `MapleNotificationTray`

---

## Redesigned Screens

1. **Main Menu (`MapleTitleScreen`)**:
   - Theme-tinted darkened panorama scrim + 5-band vignette (`renderBackground`), centered `MAPLE CLIENT` two-tone wordmark lockup, unboxed matte action stack (`MenuButton.list` + ember `MenuButton.primary`), and spaced `QUIT GAME` tile.
   - Top-right `MapleNavigationBar.drawProfileChip` (clickable -> `MapleDashboardScreen`), `BELL` notification drawer (`MapleNotificationTray`) with live alert dots for pending friend requests and unread DMs, and five quick-launch square tiles.
2. **Unified Menu Chrome Screens (`MapleMenuScreen`, `MapleDashboardScreen`, `WardrobeScreen`, `SocialScreen`)**:
   - All four primary Maple screens share `MapleChrome`: left Maple mark + section title (`MOD MENU`, `APPEARANCE`, `PROFILES`, `COSMETICS`, `FRIENDS`, `HOME`, `SERVERS`), live clock pill, verified identity chip, single Bell notification drawer, Appearance & HUD Editor shortcuts, expanded active ember tab, and close tile.
3. **Social & Conversations (`SocialScreen`)**:
   - Uses unified `MapleChrome` (`Tab.FRIENDS`) above `SocialLayout`: right-docked Friends & Identity panel (`selfCard` with status switcher & sync refresh, search bar, sub-tabs, `MaplePlayerRow` list with right-click `MapleContextMenu`), center-left 1-to-1 DM window (`convsRail`, `chatHeader` with block/report, `recentStrip`, scrollable `chatFeed`, pagination, `chatComposer` + `SEND` button), and honest signed-out empty state (`empty-social`).
4. **Click GUI, Dashboard, Wardrobe, Multiplayer, HUD Editor & Popovers**:
   - `MapleMenuScreen` (`MODS`, `APPEARANCE`, `PROFILES`), `MapleDashboardScreen` (system + Maple social/identity overview), `WardrobeScreen` (3D skin/cape preview + Maple 3D `.bbmodel` equipped items), `MapleJoinMultiplayerScreen` (Maple-styled buttons & partner entries), `MapleWelcomeScreen`, `MapleInitializationScreen`, `HudEditorScreen`, `ModSettingsScreen`, `ValueEntryScreen`, and `ColorPickerScreen`.

---

## Asset Pipeline & Launcher Provisioning

1. **Dual-Copy Synchronized Assets**:
   - `tools/AssetPackGenerator.java` generates deterministic PNG assets and updates `glyphs.png` (`BELL = 62`, `SEND = 63` in `Icons.java`).
   - All 13 manifest-tracked asset binaries and SHA-256 `manifest.json` / `asset-manifest.json` match byte-for-byte between `/assets/maple-client/v1/` and `/fabric-mod/src/main/resources/assets/maple_core/external/`.
   - `MapleAssetTextures.java` loads and renders `serverIcon`, `drawFeaturedCard`, `drawEmptyServers`, `drawEmptySocial`, rank leaves, and Maple marks.
2. **Launcher Embedded Bundle & Sync (`src-tauri`)**:
   - `src-tauri/build.rs` computes CRC-32 and packages `/assets/maple-client/v1/**` into an uncompressed STORE ZIP (`OUT_DIR/maple-assets-v1.zip`) at build time.
   - `src-tauri/src/maple_assets.rs` extracts and verifies SHA-256 integrity into `<gameDir>/maple/assets/`, and `src-tauri/src/maple_core.rs` prevents stale unsigned/unverified cached `maple-core.jar` builds from shadowing `EMBEDDED`.
   - `src-tauri/src/lib.rs` exports normalized `MAPLE_THEME` and hex `MAPLE_ACCENT` in `launch_game`.

---

## Nametag & Identity Consistency

- **`MapleGlyph.java` & Mixins** (`EntityRendererMixin`, `AvatarRendererMixin`, `PlayerTabOverlayMixin`): Always enforce `[Maple Role Icon] PlayerName [0 or 1 Equipped Badge]` for verified Maple online-mode accounts (`UUID.version() != 3`), excluding offline/cracked accounts and rank-only entries, with idempotent prefix checks.
- **`MapleNavigationBar`, `MaplePlayerRow`, `MapleDashboardScreen`, `WardrobeScreen`**: Guard `verifiedPlayer()` and `!badge.isRankOnly()` consistently so rank leaves and optional post-name badge pills match in-game nametags everywhere.

---

## Verification Status

### Verified Locally in Container
- **Java 8 Core & Symbol Audit**: All **83** files under `fabric-mod/src/core/java/` live in `dev/mapleclient/core/`, use zero forbidden imports, and use zero Java 9+ syntax; all **214** Java files pass delimiter balance, import resolution, and cross-class symbol/method checks; all **11** mixins in `maple_core.mixins.json` and bitmap font textures in `maple_glyph.json` exist on disk.
- **Asset Parity Audit**: All **13** manifest-tracked assets match SHA-256 across `/assets/maple-client/v1/` and `/fabric-mod/src/main/resources/assets/maple_core/external/`, and both `manifest.json` and `asset-manifest.json` internal checksums match 100%.
- **Launcher TypeScript, Build & Unit Tests**: `npm run typecheck`, `npx vitest run` (**38 test files, 381 tests passed**), `compile_applet`, and `lint_applet` all passed after the final edits.

### Requires GitHub Actions CI (`fabric-ingame.yml` & `build-windows.yml`)
*(JDK/Gradle and Rust/Cargo are not installed in this Linux container.)*
- `./gradlew build --no-daemon`: Compiles `core`, `client`, and runs JUnit tests (`CoreBoundaryTest`, `MenuLayoutTest`, `SocialLayoutTest`, `AppearanceTest`, `AssetCatalogTest`, `MapleBridgeClientTest`, etc.).
- `./gradlew runClientGameTest --no-daemon`: Launches real Minecraft `1.21.11` via `MapleScreenshotTest` across all resolutions, themes, `MapleTitleScreen`, `MapleMenuScreen`, `MapleDashboardScreen`, `WardrobeScreen`, `SocialScreen`, `HudEditorScreen`, and `MapleGlyph`.
- `cargo fmt --check`, `cargo check`, `cargo test` in `src-tauri`: Verifies Rust formatting, `build.rs` asset bundling, `maple_assets.rs`, and `maple_core.rs`.
