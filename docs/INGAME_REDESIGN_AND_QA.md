# Maple Client — In-Game Redesign, Social UX & Quality Assurance

This document summarizes the cohesive in-game Fabric UI redesign, identity/nametag fixes, canonical server tracking, Launcher UX updates, and local vs. CI verification coverage across `tekaitu/Maple-Client`.

---

## 1. Visual Language & Theme Synchronization (`Dark`, `Light`, `Colorful`, `Maple`, `Graphite`, `Midnight`, `Glass`)

- **Shared Launcher Palette & Tokens (`MapleTheme`, `Appearance`, `Look`)**:
  - Added and synchronized `Dark`, `Light` (warm parchment `#F7F4ED` / `#EAE5DC`, deep ink `#2D2822`, Maple ember `#E55416`), and `Colorful` (deep botanical charcoal-green `#141E19` / `#1B2822`) alongside `Maple`, `Graphite`, `Midnight`, and `Glass`.
  - Replaced `Look` static-dark fallbacks (`Look.SURFACE`, `Look.FIELD`, `Look.SCENE`, `Look.HEADER`, `Look.BAR_BG`) with theme-aware surfaces so Light and Colorful themes render cleanly across every in-game screen and dialog.
- **High-Contrast Controls & Typography**:
  - Standardized active accent ink (`accentInk = t.light ? t.accent : t.accentLight`), button foreground contrast (`Colors.onColor(...)` / `t.onAccent`), `EditBox` input/hint colors (`t.text` / `t.muted`), slider tracks/knobs, dropdowns, and dialogs across `MapleUi`, `MapleButton`, `MenuButton`, `ModTile`, `ColorField`, `TopNavBar`, `MapleScreen`, `SettingsPanel`, `ModPane`, `AppearancePage`, `ProfilesPage`, `MapleMenuScreen`, `MapleTitleScreen`, `MapleDashboardScreen`, `WardrobeScreen`, `SocialScreen`, `ModSettingsScreen`, `HudEditorScreen`, `ColorPickerScreen`, `ValueEntryScreen`, and `MapleJoinMultiplayerScreen`.
  - Replaced legacy flat black multiplayer toolbar buttons and cyan selection borders in `MapleJoinMultiplayerScreen` with rounded Maple-styled cards and accent highlights.

---

## 2. In-Game Mod Manager & Core Identity Protection

- **Category Sidebar, Search & Cards (`MapleMenuScreen`, `ModPane`)**:
  - Filtered user-facing module lists with `ModRegistry.userVisible()`, hiding internal/infrastructure modules (`isInternalOnly() == true`).
  - Preserved core Maple identity modules (`NametagMod`, `isCoreProtected() == true`) with a non-disableable `"Core"` badge and toggle guards so Maple player recognition cannot be accidentally turned off.

---

## 3. Verified Maple Identity, Nametags & Tab List

- **Strict Maple Leaf Gating (`MapleGlyph`, `AvatarRendererMixin`, `PlayerTabOverlayMixin`, UI Screens)**:
  - The Maple Role Leaf renders beside verified Maple players' names in the Tab List (`PlayerTabOverlayMixin`), above player heads (`AvatarRendererMixin`), and on Launcher/in-game UI chips (`MapleTitleScreen`, `MapleDashboardScreen`, `WardrobeScreen`, `SocialScreen`).
  - Leaf decoration is strictly suppressed for signed-out sessions, unverified players, and offline v3 UUIDs.
  - Scoreboard team prefixes, suffixes, and formatting colors stay intact, and decoration avoids duplicating glyphs across repeated renders.

---

## 4. Canonical Server Recognition & Presence Tracking

- **Backend-Transfer Continuity (`CanonicalServerTracker`, `serverRecognition.ts`, `server_recognition.rs`)**:
  - Added `CanonicalServerTracker` in `fabric-mod/src/core` and synchronized canonical server recognition in both TypeScript (`src/core/serverRecognition.ts`, `useDiscordPresence.ts`) and Rust (`src-tauri/src/server_recognition.rs`, `src-tauri/src/lib.rs`).
  - Moving across proxy backend shards preserves the canonical recognized server host (for example `mc.hypixel.net`) instead of overwriting status with internal shard IDs, and resets cleanly on disconnect or switching to a distinct server.

---

## 5. Social UX: Recent Chats, Online/Offline Friends & Unread Dots

- **Separated Lists & Recent Chats (`SocialScreen`)**:
  - Split the Friends directory into **Online Players (`N`)** and **Offline Friends (`M`)** sections.
  - Added `SubTab.CHATS` (**Recent Chats**) sorted with unread threads first, preview snippet, and unread count badge.
  - Normalized player labels via `displayPlayerName(...)` so raw UUIDs are never shown in display headers or friend/chat rows.
- **Live Unread Indicators**:
  - Added red unread indicators (`0xFFEF4444`) on unread chat rows, `Chats` / `Requests` sub-tabs, `TopNavBar` `Social` tab, `MapleScreen` `Friends` tab, and `MapleDashboardScreen` `Friends` action.

---

## 6. UI Spacing, Scaling & Widget Quality Rework

- **Sidebar & Navigation Bounds (`ClickGuiLayout`, `MapleMenuScreen`)**:
  - Enforced minimum sidebar height (`h >= 262`) so short windows cleanly switch to top chrome instead of overlapping the bottom player footer, and aligned sidebar section headings (`MODS & OPTIONS`, `PERSONALIZATION`) with non-overlapping item heights and gaps.
- **Title, Onboarding, Modals & Initialization (`MapleTitleScreen`, `MapleWelcomeScreen`, `ColorPickerScreen`, `ValueEntryScreen`, `MapleInitializationScreen`)**:
  - Expanded `MapleTitleScreen` profile popover height (`popH = 190`) so all four profile actions fit comfortably, clamped `versionLine` width against the corner `Quit` button on tiny viewports, and fitted popover status/action labels.
  - Made `MapleWelcomeScreen`, `ColorPickerScreen`, and `ValueEntryScreen` dynamically size to compact viewports/high GUI scales with wrapped body copy, fitted headers, and full SV gradient coverage.
  - Updated `MapleInitializationScreen` to use theme-semantic accent/track tokens (`t.accent` / `t.accentLight`, `t.controlTrack`) and brand width clamping.
- **Social, HUD Editor, Mod Pane, Profiles & Wardrobe (`SocialScreen`, `HudEditorScreen`, `ModPane`, `ProfilesPage`, `WardrobeScreen`)**:
  - Guarded zero-height `recentStrip` when the wide conversation rail is active, fitted `drawPrivacyPanel` row and policy labels, and wrapped narrow empty-state notices across `SocialScreen`, `ModPane`, and `ProfilesPage`.
  - Refined `HudEditorScreen` widgets popup padding/search centering, customize header baseline (`popY + 10`), and narrow `WardrobeScreen` button labels.
  - Added JUnit bounds tests in `ClickGuiLayoutTest` and `SocialLayoutTest`.

---

## 7. Verification Scope (Local Container vs. GitHub Actions CI)

| Check | Environment | Result | Notes |
| --- | --- | --- | --- |
| TypeScript (`npm run typecheck`) | Local container | Verified | Checked across React + Vite + tests |
| Vitest (`npx vitest run`) | Local container | Verified | 38 test files, 381 tests passed |
| Production Bundle & ESLint (`compile_applet` + `lint_applet`) | Local container | Verified | Full Vite build + ESLint validation |
| Static Java 8 / Core Boundary / Import & Syntax Check (`python3`) | Local container | Verified | Audited all 215 Java files (83 `dev.mapleclient.core.*`) for balanced delimiters, package isolation, unresolved `dev.mapleclient.*` imports, and strict Java 8 compliance |
| Native Fabric Gradle Compile, JUnit & GameTest (`.github/workflows/fabric-ingame.yml`) | GitHub Actions CI | Pending CI run | JDK/Gradle is not installed in this container |
| Native Rust Format, Compile, Tests & Tauri Build (`.github/workflows/build-windows.yml`) | GitHub Actions CI | Pending CI run | Cargo/MSVC toolchain is not installed in this container |
