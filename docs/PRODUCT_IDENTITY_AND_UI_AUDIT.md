# Maple Client — Product Identity, Social Architecture, UI Polish & Installer Repair Audit

## 1. Minecraft UUID as Primary Identity
- **Verified Microsoft -> Maple Exchange**: Signed-in Minecraft sessions (`mc_token` validated server-side via Mojang/Xbox/MC ownership checks) automatically bind or restore a UUID-scoped Maple session in `src-tauri/src/maple_auth.rs`, `src-tauri/src/bridge.rs`, `src/hooks/useMapleAccount.ts`, and `src/hooks/useAppData.ts`.
- **UUID-Scoped Credential Isolation**: Saved Maple credentials and cached snapshots are keyed by normalized verified Minecraft UUID (`maple_account::<uuid>`). Switching or signing out of Microsoft accounts clears or swaps the Maple session deterministically; arbitrary client-submitted UUIDs are never trusted.
- **Zero Second-Account Requirement**: Friends, live presence, 1-to-1 private DMs, pre-name role leaves, badges, cosmetics, and Maple+ work immediately after Microsoft sign-in. Optional website login on `Accounts` remains available strictly for website-only tools (support tickets, Shards, Discord link).

## 2. Launcher Social UX & Architecture
- **Three-Part Workspace (`src/pages/Friends.tsx`, `src/hooks/useSocial.ts`, `src/core/social.ts`, `src/styles/friends.css`)**:
  1. **Friends & Online Players**: Grouped Online, Away, and Offline presence lists with quick search/filter, incoming & outgoing friend request workflows, add/accept/decline/cancel/remove/block/unblock actions, and blocked/privacy tabs.
  2. **Recent Chats**: Direct-message conversation summaries with last message snippet, timestamp, and unread counters.
  3. **1-to-1 Private Chat**: Direct message thread with lazy history pagination, `clientNonce` deduplicated sending, read receipts, and privacy/block enforcement.
- **No Fake Data & No Group Chats**: Zero invented users/messages; strictly 1-to-1 conversations gated by verified backend session state.

## 3. Player Identity Rules & Launcher UI Polish
- **Pre-Name Primary-Role Maple Leaf (`src/core/mapleIdentity.ts`)**: `18px` role-colored Maple Leaf before player names across Friend rows, Recent Chats, DM headers, Request rows, Find results, and Inspect Profile modal.
- **Zero Role Labels & Post-Name Badge Rule**: Role text labels (`Member`, `Admin`, `Developer`, `Creator Partner`, etc.) are omitted across player cards; at most `1` equipped non-rank badge is rendered strictly after the player name when equipped. Raw UUIDs are hidden from Friend/Search cards and shown read-only/copyable inside Inspect Profile and Accounts.
- **Custom Right-Click Context Menus (`src/components/ContextMenu.tsx`)**: Viewport-edge clamping and flipping, keyboard navigation (`ArrowUp`/`ArrowDown`/`Home`/`End`/`Enter`/`Escape`), icons, dividers, and destructive `danger` tone wired across Friend rows, Recent chat rows, `InstanceCard`, `VersionsPage`, and `FooterBar`.
- **Zero Native `<select>` Elements**: All dropdowns (including `Friends.tsx` Privacy selects and `SetupWizard.tsx` Loader/Java selectors) use Maple's custom `Select` / `CustomSelect` portal components.
- **Single-Active Popover Layering (`src/core/floating.ts`, `src/styles/front-design.css`)**: Opening any `Select`, `ContextMenu`, `VersionSelector`, `NotificationBell`, or `AccountDrawer` automatically dismisses sibling popovers, with predictable z-index layering and ordered `Escape` handling in `src/App.tsx`.
- **Player-Facing Copy Cleanup**: Removed internal component jargon (`"Maple Core (Built-In)"`, `"Component ID: maple_core"`, `"Integrity SHA-256"`, `"Dev build"`) from user-visible Launcher UI and `fabric.mod.json`.

## 4. Minecraft Fabric Mod Visual Polish
- **Pre-Name Role Leaf (`12px`)**: Enlarged in `MapleTitleScreen.java`, `TopNavBar.java`, `MapleScreen.java`, `MapleDashboardScreen.java`, `WardrobeScreen.java`, `AppearancePage.java`, and `SocialScreen.java`.
- **No Role Text Row**: Removed the `"Badge"` role-text line in `MapleDashboardScreen.java`, displaying `[12px Leaf] PlayerName [0..1 Equipped Badge]` instead.
- **Microsoft-First Guidance**: Updated signed-out guidance in `SocialScreen.java`, `WardrobeScreen.java`, and `MapleSocialClient.java`.
- **Bounds Clamping & Escape Layering**: Updated `SettingsPanel.ddRect()` and `MapleMenuScreen.profilePopup()` to clamp horizontally and vertically inside window bounds, and ensured `HudEditorScreen` / `MapleMenuScreen` view changes close any open nested `SettingsPanel` dropdown. Core module `fabric-mod/src/core/java/` maintains Java 8 syntax compatibility.

## 5. Maple Setup & Uninstallation Experience (`src-tauri/`)
- **`custom-protocol` Release Fix**: Added `custom-protocol = ["tauri/custom-protocol"]` to `src-tauri/Cargo.toml` and enabled `--features custom-protocol` in `.github/workflows/build-windows.yml` so release installers never point WebView2 at `http://localhost:1420`.
- **Clean Install Payload & Binary Handling**: Removed unsafe fallback copying the setup binary as the installed launcher binary, copied a dedicated uninstaller binary, and registered HKCU `Add/Remove Programs` (`UninstallString`) metadata in `src-tauri/src/installer.rs` and `src-tauri/src/bin/maple-installer.rs`.
- **Silent Uninstall & Feedback Page**: Clean uninstaller removes installed binaries, manifest, shortcuts, and HKCU Uninstall registry entries while preserving AppData game saves/instances, and non-blockingly opens `https://mapleclient.net/feedback/uninstall` (skipped with `--no-browser` in CI smoke checks) sending zero personal telemetry.

## 6. Verification Summary
- TypeScript typecheck & Vitest suite (`npm run typecheck && npm test`): executed in container.
- Live headless Chromium visual/interaction audit (`playwright-cli` on `http://localhost:3000`, Dark & Light themes): executed in container.
- Rust (`src-tauri/`) and Fabric Java (`fabric-mod/`) changes: verified by static code & Java 8 syntax checks in this container (full Cargo/Gradle compilation runs in GitHub Actions).
