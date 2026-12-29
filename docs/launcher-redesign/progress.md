# Maple Launcher redesign progress

## Scope and architecture

This work is isolated on `codex/maple-launcher-redesign`, based on `37b39dd`. The original dirty Maple Client, Maple Website, and Maple-UI checkouts remain untouched.

- React and TypeScript own launcher presentation and frontend state.
- `src/api/client.ts` is the typed Tauri IPC boundary and web fallback selector.
- Rust owns application commands and domain services. Domain code is split into modules under `src-tauri/src`; `lib.rs` remains the large Tauri command-registration/orchestration module.
- Website colors, typography identity, motion, and launcher geometry come from `Maple-Website/src/design/maple-design-tokens.json` and generated client mirrors. Website source is read-only during this task.

## Baseline findings

- `src/main.tsx` imports twenty overlapping stylesheet files. The latest identity layer still had hard-coded colors that bypassed active theme tokens.
- `maple-identity.css` pinned the Home hero to Website Light, used white copy and cream overlays in Dark mode, rendered the instance selector with a dark forest fill, and selected sidebar items with Forest colors. The live Dark Home capture showed low-contrast hero text and controls.
- Tauri's native window background was fixed to dark despite Website Light being the default, creating an incorrect pre-paint surface for first-run users.
- Changing the launcher language called `saveSettings` from both the application callback and Settings form, causing duplicate competing writes. The application callback also discarded write failures.
- Rust business services are modular, but the Tauri command layer remains concentrated in `src-tauri/src/lib.rs`; this phase will avoid moving command APIs wholesale.

## Changes implemented

- Rebound the Home hero to semantic surface and text tokens, adapted navigation and selected rows to the active accent, and made panel surfaces use the active theme. Reduced Home hero height and control dimensions so the launch action and instance selector can sit together at common desktop widths.
- Updated the native Tauri window color to Website Light for first paint and added an active-theme background update through Tauri's window API.
- Made the Settings language selector use the app-level settings persistence path once. Added localized failure notification text for English, Spanish, Arabic, Portuguese, and French.
- Added regression coverage for native window theme colors, single-write language persistence, and visible language-save failures.

## Verification record

### Baseline before implementation

- `pnpm build`: passed; Vite reported the existing 698 kB main JS chunk warning.
- `pnpm test`: 403 passed, 1 failed. The Alt+4 lazy-page test timed out under the full parallel run; rerunning only that test with one worker passed. The failure is a test-run contention issue, not a reproducible shortcut failure.
- `cargo test` on Windows: 312 passed. Existing warnings include two unused functions in `runtime.rs`.
- `cargo fmt --check`: failed on pre-existing formatting differences across the Rust workspace; no files were formatted to avoid unrelated churn.
- Native Tauri development window launched against the local Vite server. Baseline capture is in `screenshots/baseline-dark-home.jpg`.

## Continuation verification — 2026-12-28

### Frontend corrections

- Fixed the language dropdown test locator to match the actual localized option accessible name (`Español…`) instead of requiring an exact label.
- The Alt+number shortcut test targets lazy-loaded pages. Under the full parallel suite, its default one-second element wait was too short; raised only those three `findByRole` waits to five seconds while keeping every heading and navigation assertion intact.
- Added coverage that changing the language calls the shared app persistence path once and reports backend rejection to the user.
- Added the missing keys to all five locale catalogs and their `TranslationCatalog` type.
- Added a Vite watch exclusion for generated `src-tauri/target` artifacts after Rust executable/PDB writes caused dev-server watch errors and reload churn.

### Results

- `pnpm test`: **passed**, 41 files and 407 tests.
- `pnpm build`: **passed**, exit 0; Vite built 223 modules. Existing large-main-chunk warning remains (~700 kB).
- `cargo test`: **passed**, 312 passed, 0 failed; `src/main.rs`, installer binary and doc-test targets had 0 tests. Windows installer tests printed expected registry-key-missing diagnostics from their test environment while passing.
- `cargo clippy --all-targets --all-features --message-format short -- -D warnings`: **failed**, 32 existing library findings plus one additional `items_after_test_module` finding in the library test target. None are in changed code. They cover large enums, too-many-arguments functions, checked unwraps, range checks, simplifiable `map_or`/`map().flatten()`, type complexity, sorting, `contains`, collapsible branches, manual character comparison, unused lifetime and unit binding. The two `runtime.rs` findings are at the pre-existing host lookup and archive length checks; this change only removes two unused wrappers.
- `cargo fmt --check`: **failed** on extensive pre-existing formatting differences across the Rust crate (12,829 lines of diff output). No repository-wide formatting rewrite was applied.
- `pnpm tauri build --config .codex-tauri.build.json`: **passed**, exit 0, optimized Windows executable created at `src-tauri/target/release/maple-client.exe` after a clean 9m49s compile. Build output warned that no Maple Core Fabric mod JAR was present, so the launcher build uses its configured cached/downloaded Core or placeholder behavior. Bundling remains disabled in the checked-in Tauri config, so this produced the executable rather than an installer.

### Desktop runtime review

- Ran the built Windows release executable, not a browser preview. At the configured 1100×720 size, inspected Home in Light and Dark, Settings in Light, and the account overlay in Dark. Maple logo, selected navigation, text contrast, and theme surfaces looked consistent; changing theme also changed the native window background without a visible mismatched surface.
- Settings navigation and Escape close were verified. Dashboard scrolling revealed the lower server/insight/task sections; the lower-left whitespace under the shorter Quick Join card is caused by the taller Recent Servers column and remains a layout refinement opportunity.
- Maximize to the available 1440×900 desktop and restore to the configured window size worked. This verifies maximize/restore responsiveness; a custom arbitrary 900×600 resize was not separately captured.
- The close control hides to the system tray as designed. For the restart check, stopped only the release process built from this worktree, relaunched the same executable, and confirmed the window returned with the Light theme retained. No account, installation, download, or Minecraft launch action was performed.
- The valid before image is [screenshots/baseline-dark-home.jpg](screenshots/baseline-dark-home.jpg), captured at 1100×720. Fresh Light and Dark production captures were visually inspected inline in the Codex computer-use session. The capture API did not provide a filesystem path or export, so the new images are not stored as repository files; an earlier 631-byte invalid after-image from the interrupted session was removed rather than reported as a screenshot.

### Worktree and remaining audit priorities

- The branch remains `codex/maple-launcher-redesign`; changes are uncommitted and unpushed. The Tauri config override is kept outside the repository. A `src-tauri/Cargo.lock` generated by the release build is retained in the worktree for reproducible binary builds.
- The frontend IPC wrapper (`src/api/client.ts`) is centralized and typed; settings state and save sequencing remain split between app-level language persistence and the Settings form. A follow-up audit found that the Performance Pack choice save path does not surface a returned `{ ok: false }` outcome before continuing. This is a concrete settings reliability item for the next increment.
- Rust commands are still registered/orchestrated in the large `src-tauri/src/lib.rs`; moving command ownership is intentionally deferred to a scoped follow-up.
- Several ignored promise rejections remain in cancellation, telemetry, clipboard and optional external-link paths. They need individual classification before changing because some are intentionally best-effort; they were not mass-rewritten here.
- Microsoft sign-in, multiplayer server join, game download/install, and actual Minecraft launch were not exercised end to end in this desktop pass. Their existing Rust tests passed, but that is not a substitute for external-service runtime verification.

## Next priorities

1. Persist and surface settings outcomes consistently, beginning with the Performance Pack choice path.
2. Split the large Tauri command registration/orchestration module only where a behavior-preserving boundary is evident.
3. Continue reviewing authentication, game installation/launch, download progress/error states, and frontend/Rust DTO duplication with integration-level tests.
4. Keep Clippy and formatting debt tracked separately from launcher redesign changes; fix narrowly scoped findings when a touched module is next edited.

## Phase 2 continuation — persistence and failure-path reliability

### Implemented

- Added a serialized frontend settings command queue for load, full save, partial update, and reset. `updateSettings` applies patches against the latest successfully persisted settings, so independent changes (for example language and memory) no longer race as stale whole-document writes.
- Serialized Rust settings file write/rename operations with a process-wide mutex and added a concurrent-save regression test. Extracted settings path resolution, defaults, load/save/reset, and command response DTOs into `settings_service.rs`; Tauri command names and payloads remain unchanged.
- Performance Pack choice handling now waits for persistence and stops before install when saving fails. Settings autosave tracks its active operation, and one-off settings writes use the queued partial-update API.
- Setup now treats unavailable Minecraft/Core status checks as errors and requires Core status to be explicitly ready before enabling the relevant next step. Cancellation and stop failures in setup/install/game flows now restore controls and surface a notification.
- Added one frontend clipboard helper and visible failure notifications for settings-path copies, friend usernames, and Microsoft device codes. Folder, community, external-link, and support-copy actions touched earlier in this branch also report user-triggered failures. A failed application quit request is now surfaced.
- Kept optional Discord presence, social refresh, and version-catalog fallback behavior best-effort; version selection retains the built-in catalog if the optional lookup fails.

### Verification for this continuation

- `pnpm test`: **passed**, 44 files and 417 tests.
- `pnpm exec tsc --noEmit`: **passed**.
- `pnpm build`: **passed**, 224 modules. The existing large entry chunk warning remains (about 703 kB raw / 223 kB gzip); page-specific screens remain split. No startup benchmark was run, so no startup-performance claim is made.
- `cargo test`: **passed**, 313 tests, including the concurrent settings-save test.
- `cargo clippy --all-targets --all-features --message-format short -- -D warnings`: **not clean**; the previously observed 32 library findings plus the test-target ordering lint remain. No changed settings-service/settings code produced a Clippy finding. These findings are not suppressed.
- `cargo fmt --check`: **not clean** due to existing repository-wide formatting drift; no mass formatting rewrite was applied.
- Windows Tauri release build: **passed**, final `pnpm tauri build --config %TEMP%\maple-launcher-redesign-dev-20261228.json` exited 0 and produced `src-tauri/target/release/maple-client.exe`. The first attempt was blocked because the release executable used for the runtime review was still open; only that exact worktree process was stopped, then the build was rerun successfully. Build warnings remain for the existing `.app`-suffixed bundle identifier and absent bundled Maple Core Fabric JAR (configured cache/download/placeholder behavior; bundling is disabled).

### Runtime and audit limits

- Launched the release executable built from this worktree. At 1100×720, inspected Home in Light and Dark; theme changes also updated the native window background. The UI settled into the expected theme after its transition, and Dark was restored at the end. The Dashboard remains scrollable at this size; content below the fold is reachable by scrolling. Existing baseline and fresh captures were inspected at identical dimensions. The computer-use capture tool displayed the fresh images inline but did not expose an export path, so no new screenshot file is claimed. The valid baseline remains [screenshots/baseline-dark-home.jpg](screenshots/baseline-dark-home.jpg).
- Microsoft sign-in, account switching, real game download/installation, and launching Minecraft were not run end-to-end. No credential or external-service test was attempted. Existing automated auth and game-pipeline tests are not treated as proof of a real account or installation.
- Remaining audit scope includes the large command orchestration surface in `lib.rs`, complete auth/install lifecycle verification, and remaining intentional best-effort background catches. Credential-store cleanup after a revoked session still ignores cleanup failure and should be made observable in a later narrowly scoped auth change.
- Changes remain uncommitted and unpushed on `codex/maple-launcher-redesign`. The isolated worktree and original dirty checkouts remain preserved.

## Screenshot-led Home and launch UX continuation — 2026-12-29

### Implemented

- Rebuilt Home into a desktop launch console based on the supplied Maple Client reference: centered Maple identity and launch controls, a compact recent-server strip, release preview, existing activity/instance widgets, and a live Friends rail. The original Maple leaf asset remains the visible mark; no unrelated promotional background was added. Existing home widgets remain rendered through the existing configurable layout.
- The compact launch action now swaps to a smaller stop control while Minecraft is running and shows a ticking session timer. Launch failure/log controls remain in the Play panel.
- Added two server pins persisted in local storage. Pinned servers sort to the left in their pin order as new visits arrive; the cap is enforced and removed servers are unpinned. The compact strip keeps refresh and remove through its overflow menu rather than dropping those actions.
- Added game/Fabric verification and Java runtime check/repair actions to the version dropdown footer. Instance verification uses the existing `repair_instance` command; Java setup uses the existing installer verification/download flow. These actions are blocked while Minecraft or the relevant installer is active and report the returned result.
- Added a Friends rail based on the live social API data. The numeric badge/pill reflects pending incoming friend requests only, and appears only when the pending count is nonzero.
- Added an official-release Changelog / News route and sidebar unread pip. The pip compares the latest checked release against the locally stored last-seen release and clears when that release page is opened, including when the launcher already updated to that release.
- Added the Home/News style sheet on existing Maple theme variables so the composition supports the current themes instead of hardcoding a dark-only palette.

### Verification

- `pnpm exec tsc --noEmit`: **passed**.
- `pnpm test`: **passed**, 44 files and 421 tests. Coverage includes running CTA/timer, release unread clearing, version-dropdown repair action wiring, recent-server pin ordering/limit, compact overflow refresh/remove, join flow and removal.
- `pnpm build`: **passed**, Vite transformed 228 modules. The Home/News changes are included. Vite still reports the large entry bundle warning: `index` 718.23 kB raw / 227.81 kB gzip.
- The provided reference was used as a layout target during implementation. No desktop app was opened and no actual launcher screenshot was captured in this continuation, honoring the request not to control the PC. Therefore exact live appearance, desktop resizing, hover rendering and light/dark visual QA are **not verified here**. Existing historical runtime notes above refer to the earlier dashboard version and are not evidence for this new Home composition.
- No Rust/Tauri release build, external auth test, Minecraft installation/launch, or CI job was run in this increment.

### Worktree

- Current branch: `codex/maple-launcher-redesign`.
- Existing changes in this isolated worktree and the separate parent/other repositories are preserved. No commit or push was made.

## Mod library (2026-12-29)

- Engine: `src-tauri/src/mod_library.rs`. Installed files are recognised by checksum, not by name. An install is planned first,
  downloaded into a folder beside `mods`, checked against what the jars say about themselves, and then moved in as a whole. If a step
  fails, everything is put back.
- Screens: `src/components/library/`, `src/hooks/useModLibrary.ts`, `src/hooks/useModJobs.ts`, `src/core/library.ts`.
  Picture addresses all go through `libraryPicture`, so a picture cache can take over in one place.
- When a mod's newest version is a test version, its newest release is looked up once per test version and kept.
- "Install what it needs" installs or switches on missing requirements. The mod itself is not downloaded again.

### Measured in the real desktop window (Linux, stand-in site on the same machine, 4,800 mods, 40 installed)

Two runs each, against `origin/main` (00bfa18).

| | Before | Now |
|---|---|---|
| Update check, requests | 40, one after another | 10 the first time (8 mods had a newer test version), then 1 |
| Update check, time | 2.0 to 2.1 s | about 0.01 s when repeated |
| Result after the last typed letter | 238 to 246 ms | 153 to 154 ms |
| Next page | 105 to 130 ms | 78 to 91 ms |
| Mods per page | 20 | 24 |
| Memory after 30 pages | 331 to 337 MB | 349 to 354 MB |
| Memory after leaving the page | 306 to 327 MB | 345 to 357 MB |

The site answers without network delay here, so real times are longer on both sides. Memory went up.

### Not tested

- The real Modrinth: it is blocked in the build environment.
- The library on Windows.
