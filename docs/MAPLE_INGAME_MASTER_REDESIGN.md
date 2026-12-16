# Maple Client — Complete In-Game UI & UX Master Redesign

## Overview

This document captures the master UI/UX redesign of **Maple Client** across the Minecraft Fabric mod (`fabric-mod`), desktop launcher (`src`), and Rust presence backend (`src-tauri`), aligning the in-game Click GUI, HUD Design Studio, Main Menu, Multiplayer Server List, Social system, and launcher companion views around the OneConfig architectural model and Feather Client visual polish while preserving the Maple `#E25303` identity.

---

## 1. Visual System, Typography & Opaque Surface Policy

- **Opaque Solid-Surface Default:**
  - `MapleTheme` defaults (`Maple Dark`, `Maple Light`, `Midnight`) render crisp, opaque `#FF...` card/sidebar/panel/window fills (`0xFF0E1015`, `0xFF14171F`, `0xFF181C26`, `0xFF1D222E` in dark mode; `0xFFF4F6FA`, `0xFFFFFFFF`, `0xFFF8FAFC` in light mode).
  - Translucency applies only when `Glass` theme is active, when rendering in-game HUD overlays (`HudMod` / `MapleTheme.overlay`), or when the user explicitly lowers `menuOpacity`.
- **Two-Layer Typography (`TextStyle` + `McTextMetrics` + `McCanvas`):**
  - **Menus & Click GUI (`HEADING`, `BODY`, `CAPTION`, `LABEL`, `MONO`):** Clean antialiased geometric sans UI font for headings, descriptions, controls, sidebar entries, and inspector fields.
  - **In-Game HUD Widgets (`TextStyle.HUD`):** Every gameplay HUD module (`FpsMod`, `PingMod`, `CpsMod`, `CoordinatesMod`, `PotionEffectsMod`, `KeystrokesMod`, `FriendsListMod`, `CosmeticsMod`, `ArmorStatusMod`) renders with the crisp Minecraft bitmap pixel font (`TextStyle.HUD`) inside both live gameplay and `HudEditorScreen`.
- **Theme Preview Gallery & Animations Toggle (`Appearance` + `AppearancePage`):**
  - Replaced plain colored swatch boxes with wireframe OneConfig-style miniature GUI cards generated from `Appearance.previewColors(int)`.
  - Added persisted `animations` toggle alongside theme preset selection, `#E25303` accent color swatches/hex editor, opacity slider, and Reset confirmation.

---

## 2. OneConfig Click GUI & Navigation (`MapleMenuScreen`, `MapleNavigationBar`, `ModPane`, `KeybindsPage`)

- **Persistent Opaque Sidebar & Breadcrumb History Header:**
  - `MapleNavigationBar` renders the persistent left rail (`Edit HUD`, `Mods`, `Profiles`, `Keybinds`, `Themes`, `Cosmetics`, `Preferences`) plus bottom player card showing username, `"Fabric"` loader subtitle, live 5-status indicator dot, and Notification Bell trigger.
  - Header provides Back/Forward breadcrumb navigation history across tabs and individual mod settings pages, search bar, and close control.
- **Mod Showcase Grid (`ModPane` + `ModSettingsScreen`):**
  - 4-column mod showcase cards (`ClickGuiLayout`) with bold accent/state footer bars, category filter tabs (`All`, `Favorites`, `HUD`, `Visual`, `Performance`, `Utility`, `Social`), star favorite toggles, and settings gear triggers.
  - Dedicated `KeybindsPage` for inspecting and rebinding client/mod keybinds (`Click GUI`, `Edit HUD`, `Quick Social`, and individual mod toggles).

---

## 3. HUD Design Studio (`HudEditorScreen`, `HudLayout`, `HudDrag`)

- **Selection & Floating Micro-Toolbar:**
  - Selected HUD widgets display a sharp `#E25303` selection outline, top `WxH · x, y` coordinate/dimension badge, Lock indicator badge, and a 4-icon floating micro-toolbar (`Settings`, `Visibility`, `Lock Position`, `Remove`) anchored cleanly inside viewport bounds.
- **Right Customize Inspector & Lock Support:**
  - Supports `Lock position`, scale/shadow/background toggles, and guarded **Reset** action behind `MapleModal.ConfirmDialog`.

---

## 4. Main Menu & Multiplayer Server List

- **Main Menu (`MapleTitleScreen` + `MenuLayout`):**
  - Preserves 5 centered primary menu buttons, corner `Quit` button, and interactive top-right Profile Popover with `View Profile`, `Friends & Chat`, `Conversations`, `Settings & Appearance`, and an interactive 5-status picker (`Online`, `Away`, `Idle`, `Do Not Disturb`, `Offline`).
- **Multiplayer (`MapleJoinMultiplayerScreen` + `PartnerTile` + `MapleFabricClient`):**
  - Official partner servers pin cleanly above personal servers with an inline yellow star marker (`0xFFFACC15`) aligned beneath standard ping bars instead of intrusive promotional banners or full-row highlights.
  - `MapleFabricClient.drawMapleButtons` styles only recognized vanilla action buttons without tinting unrelated widgets.

---

## 5. Unified Delayed Tooltips & Scoped Confirmation Modals

- **~250ms Hover Tooltip Delay (`MapleTooltip`):**
  - Standardized all hover tooltips across screens (`MapleScreen.render(...)` -> `MapleTooltip.renderTracked(...)` and `MapleFabricClient` pause menu hooks) to use `MapleTooltip.track(targetKey, text, mouseX, mouseY)` with automatic screen clamping, zero instant-pop flicker, zero vanilla `Tooltip.create` / `setTooltipForNextFrame`, and zero direct `MapleTooltip.draw` calls bypassing delay.
- **Scoped Confirmation Dialogs (`MapleModal.ConfirmDialog`):**
  - Applied strictly to destructive **Reset** actions (`ModPane`, `AppearancePage`, `ModSettingsScreen`, `KeybindsPage`, `HudEditorScreen`). Everyday switches, sliders, and theme changes apply immediately.

---

## 6. Five-Status Presence & Clean Player-Facing Copy

- **Unified 5-Status Social Model (`online`, `away`, `idle`, `dnd`, `offline`):**
  - Updated `FriendEntry`, `MapleTheme` (`statusIdle`, `statusDnd`), `CanonicalServerTracker`, `MapleSocialClient`, `SocialScreen`, `MapleTitleScreen`, `MapleNavigationBar`, `src-tauri/src/maple_social.rs` (`validate_presence_status`), `src/api/types.ts`, `src/core/social.ts`, `src/hooks/useSocial.ts`, `src/pages/Friends.tsx`, and `src/styles/friends.css`.
  - When playing via the Fabric mod without an active multiplayer server (`serverAddress` blank and `clientSurface == "mod"`), status displays **`"In Menu"`** rather than `"In Minecraft"`.
- **Clean Player Copy in Launcher (`Accounts.tsx`, `Skins.tsx`, `Friends.tsx`, `i18n/locales/*.ts`):**
  - Removed technical metadata badges (`Classic model` / `Slim model`), raw UUID / PKCE / contract jargon, and verified zero `"Game launched"` / `"Game stopped"` launcher toasts.
  - Fixed a missing temporary Maple+ sidebar image path in `src/components/Navigation.tsx` to use `/assets/ranks/maple_plus.png`.

---

## 7. Changed & Added Files

### `fabric-mod/src/core/`
- `fabric-mod/src/core/java/dev/mapleclient/core/text/TextStyle.java`
- `fabric-mod/src/core/java/dev/mapleclient/core/hud/HudMod.java`
- `fabric-mod/src/core/java/dev/mapleclient/core/hud/FpsMod.java`
- `fabric-mod/src/core/java/dev/mapleclient/core/hud/PingMod.java`
- `fabric-mod/src/core/java/dev/mapleclient/core/hud/CpsMod.java`
- `fabric-mod/src/core/java/dev/mapleclient/core/hud/CoordinatesMod.java`
- `fabric-mod/src/core/java/dev/mapleclient/core/hud/PotionEffectsMod.java`
- `fabric-mod/src/core/java/dev/mapleclient/core/hud/KeystrokesMod.java`
- `fabric-mod/src/core/java/dev/mapleclient/core/hud/FriendsListMod.java`
- `fabric-mod/src/core/java/dev/mapleclient/core/hud/CosmeticsMod.java`
- `fabric-mod/src/core/java/dev/mapleclient/core/hud/HudLayout.java`
- `fabric-mod/src/core/java/dev/mapleclient/core/hud/HudDrag.java`
- `fabric-mod/src/core/java/dev/mapleclient/core/social/FriendEntry.java`
- `fabric-mod/src/core/java/dev/mapleclient/core/social/CanonicalServerTracker.java`
- `fabric-mod/src/core/java/dev/mapleclient/core/theme/MapleTheme.java`
- `fabric-mod/src/core/java/dev/mapleclient/core/theme/Appearance.java`
- `fabric-mod/src/core/java/dev/mapleclient/core/layout/MenuLayout.java`
- `fabric-mod/src/core/java/dev/mapleclient/core/layout/ClickGuiLayout.java`
- `fabric-mod/src/core/java/dev/mapleclient/core/i18n/MapleLanguage.java`

### `fabric-mod/src/client/`
- `fabric-mod/src/client/java/dev/mapleclient/client/render/McCanvas.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/render/McTextMetrics.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/mod/ArmorStatusMod.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/ui/MapleUi.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/ui/MapleTooltip.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/ui/MapleModal.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/ui/MaplePanel.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/ui/MapleButton.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/ui/MenuButton.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/ui/MapleIconButton.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/ui/MapleChrome.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/ui/TopNavBar.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/ui/PartnerTile.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/ui/MapleScreen.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/ui/MapleNavigationBar.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/ui/KeybindsPage.java` *(new)*
- `fabric-mod/src/client/java/dev/mapleclient/client/ui/AppearancePage.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/ui/ModPane.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/ModSettingsScreen.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/MapleFabricClient.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/MapleTitleScreen.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/MapleJoinMultiplayerScreen.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/MapleMenuScreen.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/HudEditorScreen.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/bridge/MapleSocialClient.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/SocialScreen.java`
- `fabric-mod/src/client/java/dev/mapleclient/client/gametest/MapleScreenshotTest.java`

### `fabric-mod/src/test/`
- `fabric-mod/src/test/java/dev/mapleclient/core/theme/AppearanceTest.java`
- `fabric-mod/src/test/java/dev/mapleclient/core/layout/ClickGuiLayoutTest.java`
- `fabric-mod/src/test/java/dev/mapleclient/core/layout/MenuLayoutTest.java`

### `src-tauri/`
- `src-tauri/src/maple_social.rs`

### `src/`, `tests/` & `docs/`
- `src/api/types.ts`
- `src/core/social.ts`
- `src/hooks/useSocial.ts`
- `src/components/Navigation.tsx`
- `src/pages/Friends.tsx`
- `src/styles/friends.css`
- `src/pages/Accounts.tsx`
- `src/pages/Skins.tsx`
- `src/i18n/locales/en.ts`
- `src/i18n/locales/es.ts`
- `src/i18n/locales/fr.ts`
- `src/i18n/locales/pt.ts`
- `src/i18n/locales/ar.ts`
- `tests/mrpack.test.tsx`
- `tests/social.logic.test.ts`
- `tests/todo.features.test.tsx`
- `tests/ui.app.test.tsx`
- `docs/MAPLE_INGAME_MASTER_REDESIGN.md` *(new)*

---

## 8. Verification Status

- **TypeScript & Frontend Unit Tests:** `npm run typecheck` and `npx vitest run` passed (38/38 test files, 381/381 tests).
- **Web Build & Lint:** `npm run build` (`compile_applet`) and ESLint (`lint_applet`) passed cleanly.
- **Browser Visual Verification (`playwright-cli` on `http://localhost:3000`):** Verified rendered Play, Friends, Skins, and Accounts screens with zero console errors, confirmed clean copy, and resolved a broken Maple+ sidebar leaf image reference.
- **Static Java / Localization / Asset Checks:** Resolved all 14 `:compileClientJava` symbol/import errors (`HudEditorScreen` missing `ClickGuiLayout` import, `MenuLayout.Rect` / `ClickGuiLayout.Rect` missing `centerX()`/`centerY()`, and `MapleUi.wrapBody(...)`). Confirmed pure Java 8 compliance and zero Minecraft/Fabric/Gson imports across `fabric-mod/src/core/`, 0 missing `dev.mapleclient.*` imports across all 215 `.java` files, 77-key locale parity across all 5 `MapleLanguage` locales, zero vanilla `Tooltip` or un-delayed `MapleTooltip.draw` calls across `fabric-mod/src/client/`, and verified shipped texture assets remain intact.
- **Not Executed in Container:** Native Gradle/Minecraft (`./gradlew :compileClientJava`, `./gradlew test`, Fabric GameTest) and Cargo (`cargo test`) toolchains are not installed in this Linux container environment, so Java compilation/GameTest and Rust compilation must be run in CI / local Gradle & Cargo environments.
