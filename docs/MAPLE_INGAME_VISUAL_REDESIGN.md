# Maple Client — Feather-Inspired In-Game Visual Redesign

## Overview

This document details the architecture, visual design system, layout engines, local/launcher asset pipeline, and real-data integrations for the Feather-inspired redesign of Maple Client's Minecraft `1.21.11` Fabric in-game experience.

### Brand Identity & Clean-Room Boundaries
- **Original Maple Identity**: Built exclusively with Maple Client typography (`Inter`), ember orange `#E25303` (`Brand.MAIN`) primary accents, Maple rank leaves (`Regular`, `Plus`, `Media`, `Staff`), and Maple-owned vector/PNG assets under `assets/maple-client/v1/` and `maple_core:external/`.
- **Clean-Room & License Separation**: Zero Feather copyrighted logos, textures, or assets and zero GPL-3.0 code (`OneClient` / `OneLauncher` / `Polyfrost`) are included. Feather Client was used strictly as an architectural and layout reference for spatial hierarchy, floating card elevation, persistent left server rail, and two-panel social chat separation.
- **No Fabricated Data**: Server lists come strictly from Minecraft `servers.dat` and verified dashboard partner endpoints (`MapleDashboard`); social lists, friend requests, notifications, badges, and 3D cosmetics reflect real `MaplePlatformState` and `MapleSocialClient` (`/v1/social/*`) responses with explicit signed-out states.

---

## Core Design System & Themes (Java 8)

All theme and layout primitives remain inside `fabric-mod/src/core/java/dev/mapleclient/core/` under the strict **Java 8 + zero-Minecraft/Fabric/Gson import** boundary enforced by `CoreBoundaryTest`.

### Theme Tokens (`MapleTheme.java` & `Appearance.java`)
Seven synced surface palettes synchronize between the Maple Launcher and the in-game Click GUI via `Appearance.syncFromLauncher(...)`:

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
- `railBg`: Elevated translucent rail background for the left Server Rail and profile chip.
- `cardSelected`: Highlighted card surface mixing `surfaceHover` and `accent`.
- `elevatedBorder` & `divider`: Theme-reactive rim borders and `1px` structural hairline dividers.
- `accentMuted` & `badgeBg`: Restrained low-alpha accent tints for tags and active pills.
- `statusOnline`, `statusAway`, `statusPlaying`, `statusOffline`: Presence status indicator colors.

### Core Layout Engines
- **`MenuLayout.java`**: Preserves the original 5-argument constructor and adds the 6-argument constructor (`alwaysShowRail`), computing:
  - `menuCard`: Translucent backdrop framing the centered Maple leaf lockup + 5 stacked action buttons + quiet `QUIT GAME`.
  - `rail`: Persistent `52px` wide vertical Server Rail (`alwaysShowRail = true` renders cleanly even when zero saved servers exist, offering quick-launch to Multiplayer).
  - `serverPopup`: Anchored server detail card beside the selected rail slot.
  - `bell` & `profile`: Top-right Bell Notification button adjacent to the player Profile chip.
- **`SocialLayout.java`**: Responsive two-panel layout (`split` on wide viewports, stacked navigation on compact screens) defining `friendsPanel` (`selfCard`, `statusToggle`, `searchBar`, `sectionTabs`, `friendsList`), `chatWindow` (`chatHeader`, `recentStrip`, `chatFeed`, `loadOlderBtn`, `chatComposer`, `sendBtn`), `notificationsDrawer`, and `clampedPopover(...)`.

---

## Reusable UI Components (`dev.mapleclient.client.ui`)

Twenty modular UI components standardize rendering and input handling across all screens:

- **Containers & Chrome**: `MaplePanel` (`floating`, `rail`, `translucentCard`, `popup`, `card`, `divider`, `verticalDivider`), `MapleContentCard`, `MapleNavigationBar`, `MapleModal`, `MapleSidebar`
- **Navigation & Rail**: `MapleServerTile`, `MapleServerRail`, `MapleTab`
- **Controls & Inputs**: `MapleIconButton`, `MapleTextField`, `MapleToggle`, `MapleSlider`, `MapleDropdown`, `MapleContextMenu`, `MapleTooltip`
- **Identity & Alerts**: `MapleAvatar`, `MapleBadgePill`, `MaplePlayerRow`, `MapleNotificationIndicator`, `MapleNotificationTray`

---

## Redesigned Screens

1. **Main Menu (`MapleTitleScreen`)**:
   - Centered translucent backdrop card (`MaplePanel.translucentCard`) over a theme-tinted vanilla panorama scrim.
   - Left persistent vertical Server Rail (`MapleServerRail`) combining verified partners and local `servers.dat` entries; clicking a tile selects and previews its ping/player count/MOTD in an anchored card, clicking again launches directly, and an empty rail links straight to Multiplayer.
   - Top-right `MapleNavigationBar.drawProfileChip` + `BELL` notification drawer (`MapleNotificationTray`) with live alert dots for pending friend requests and unread DMs.
   - Bottom-right `MapleContentCard` spotlighting real dashboard promos or Maple-owned `featured-card` artwork.
2. **Social & Conversations (`SocialScreen`)**:
   - Two separated floating Feather-style panels on `SocialLayout`: left Friends & Identity rail (`selfCard` with status switcher, search bar, sub-tabs, `MaplePlayerRow` list with right-click `MapleContextMenu`), right dedicated 1-to-1 DM panel (`chatHeader`, `recentStrip` quick conversation switcher, scrollable `chatFeed`, `chatComposer` + `SEND` icon button).
   - Shared `MapleNotificationTray` anchored under the Bell button and honest signed-out empty state artwork (`empty-social`).
3. **Click GUI, Dashboard, Wardrobe, HUD Editor & Popovers**:
   - `MapleMenuScreen`, `MapleScreen`, `TopNavBar`, `SettingsPanel`, `AppearancePage`, `ModPane`, `ProfilesPage`, `MapleDashboardScreen`, `WardrobeScreen`, `MapleWelcomeScreen`, `HudEditorScreen`, `ModSettingsScreen`, `ValueEntryScreen`, and `ColorPickerScreen` updated to share unified `MaplePanel`, `MapleBadgePill`, `MapleAvatar`, `MapleToggle`, `MapleSlider`, `MapleDropdown`, and `MapleTextField` surfaces while preserving all `MapleScreenshotTest` coordinates and hooks.

---

## Asset Pipeline & Launcher Provisioning

1. **Dual-Copy Synchronized Assets**:
   - `tools/AssetPackGenerator.java` generates deterministic PNG assets and updates `glyphs.png` (`BELL = 62`, `SEND = 63` in `Icons.java`).
   - Identical copies + SHA-256 `asset-manifest.json` reside in both `/assets/maple-client/v1/` and `/fabric-mod/src/main/resources/assets/maple_core/external/`.
   - `MapleAssetTextures.java` draws `serverIcon`, `drawFeaturedCard`, `drawEmptyServers`, `drawEmptySocial`, rank leaves, and Maple marks.
2. **Launcher Embedded Bundle & Sync (`src-tauri`)**:
   - `src-tauri/build.rs` computes CRC-32 and packages `/assets/maple-client/v1/**` into an uncompressed STORE ZIP (`OUT_DIR/maple-assets-v1.zip`) at build time.
   - `src-tauri/src/maple_assets.rs` extracts and verifies SHA-256 integrity (with strict path-traversal rejection) into `<gameDir>/maple/assets/`, invoked automatically in `launch_game` (`src-tauri/src/lib.rs`) alongside `AssetManager.java` classpath fallback for standalone Fabric launches.

---

## Nametag & Identity Consistency

- **`MapleGlyph.java` & Mixins** (`EntityRendererMixin`, `AvatarRendererMixin`, `PlayerTabOverlayMixin`): Always enforce `[Maple Role Icon] PlayerName [0 or 1 Equipped Badge]` for verified Maple online-mode accounts (`UUID.version() != 3`), excluding offline/cracked accounts and rank-only entries.
- **`MapleNavigationBar`, `MaplePlayerRow`, `MapleDashboardScreen`, `WardrobeScreen`**: Guard `verifiedPlayer()` and `!badge.isRankOnly()` consistently so rank leaves and optional post-name badge pills match in-game nametags everywhere.

---

## Verification Plan

### Local Container Checks
- Byte-for-byte + SHA-256 parity audit across `/assets/maple-client/v1/**` and `/fabric-mod/src/main/resources/assets/maple_core/external/**`.
- Strict Java 8 & zero-Minecraft/Fabric/Gson import verification on `/fabric-mod/src/core/java/**`.
- Launcher TypeScript & unit test suite (`npm run typecheck`, `npx vitest run`, `compile_applet`, `lint_applet`).

### GitHub Actions CI Checks (JDK / Gradle / Rust / Headless Minecraft)
- `./gradlew test`: Runs `CoreBoundaryTest`, `MenuLayoutTest`, `SocialLayoutTest`, `AssetCatalogTest`, `AppearanceTest`, `MaplePlatformTest`, and `MapleBridgeClientTest`.
- `./gradlew runClientGameTest`: Drives real Minecraft `1.21.11` rendering and input across all resolutions (`854x480`, `1280x720`, `1920x1080`), verifies `MapleTitleScreen` persistent Server Rail & Bell drawer, tests `Maple`, `Light`, `Colorful`, `Midnight`, and `Glass` themes, `HudEditorScreen`, `WardrobeScreen`, `SocialScreen`, and `MapleGlyph`.
- `cargo check` / `cargo test` in `src-tauri`: Verifies `build.rs` asset bundling and `maple_assets.rs` SHA-256 extraction tests.
