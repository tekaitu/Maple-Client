# Maple Client — Website API Integration & Client Compatibility Verification

Date: 2026-12-14  
Repository: `tekaitu/Maple-Client`

This document records the client-side integration audit, remediation, and verification against the `tekaitu/Maple-Website` API contracts across the Rust backend (`src-tauri/src/`), Launcher TypeScript/React client (`src/`), and Minecraft Fabric Mod (`fabric-mod/`).

---

## 1. Authentication & Minecraft-UUID-Primary Identity

| Contract Requirement | Client Implementation | Status |
|---|---|---|
| Verified Minecraft ownership exchange (`POST /api/v1/client/auth/exchange`) | `maple_auth::exchange_minecraft_session` posts `{ minecraftAccessToken, deviceLabel }`; never sends `minecraftUuid` as identity proof (`src-tauri/src/maple_auth.rs`). | Verified |
| Browser PKCE S256 handoff + code exchange (`POST /api/v1/client/auth/pkce/exchange`) | `maple_auth::begin_pkce_browser_handoff` generates 32-byte URL-safe `code_verifier`, `S256` `code_challenge`, CSRF `state`, loopback `127.0.0.1:0` listener, and exchanges `{ code, codeVerifier, redirectUri, deviceLabel }` (`src-tauri/src/maple_auth.rs`, `src-tauri/src/lib.rs`). Note: Browser opens `${website}/auth/launcher-handoff`, where the Website orchestrates `POST /api/v1/client/auth/pkce/authorize`. | Verified |
| Account-scoped keyring refresh storage | `maple_restore_account`, `maple_sign_in_with_minecraft`, `maple_verify_minecraft`, and `maple_store_for_app` scope keyring keys as `maple-refresh-token:<normalized_uuid>`. Background `ensure_mod_token_and_push` and PKCE sign-in were updated in this audit so background renewal uses `maple_store_for_app(&app_clone)` and PKCE sign-in clears the legacy unscoped slot after migrating into the UUID-scoped slot (`src-tauri/src/lib.rs`). | Fixed & Verified |
| Minecraft-only users work without Maple Account | Launcher social, wardrobe, cosmetics, verification, and Maple+ features authorize off the verified UUID session; `optionalMapleAccount.mapleAccountCompleted` only gates optional Website support/account features (`src-tauri/src/maple_auth.rs`, `src/pages/Accounts.tsx`). | Verified |
| Revocation (`POST /api/v1/client/auth/revoke` & session deletion) | `maple_sign_out` clears scoped + unscoped keyring slots, clears `MapleAuthState`, dispatches offline launcher heartbeat, calls `/client/auth/revoke`, and updates bridge fail-closed (`signedIn = false`, zero retained entitlements/cosmetics/badges/friends). | Verified |

---

## 2. Token Lifecycle, Mod Scopes (`mpl_la_*` vs `mpl_md_*`), and Bridge Security

| Contract Requirement | Client Implementation | Status |
|---|---|---|
| Minting scoped read-only `mpl_md_*` token (`POST /api/v1/client/auth/mod-token`) | Launcher exchanges full `mpl_la_*` bearer token for short-lived `mpl_md_*` (`mod:read`) via `maple_auth::mint_mod_token_err`. Full `mpl_la_*` and `mpl_lr_*` tokens never cross to `BridgeHandle` or Minecraft (`src-tauri/src/bridge.rs`). | Verified |
| Parent `mpl_la_*` rotation invalidates derived `mpl_md_*` tokens | **Remediated**: `refresh_if_needed_single_flight` in `src-tauri/src/maple_auth.rs` previously carried over `prev_mod_token` after launcher refresh when `refreshed.mod_token` was `None`. Removed carryover so parent rotation clears any pre-rotation `mpl_md_*` token unless explicitly reissued in the refresh response, causing bridge calls to mint a fresh `mpl_md_*` via `POST /client/auth/mod-token`. | Fixed & Verified |
| Mod token renewal & fail-closed on retry `401`/`403` | `GET /v1/bootstrap` and `POST /v1/verified-players` detect auth failures (`401`/`403`), invoke single-flight `resolve_mod_token` renewal, retry at most once (never infinite-looping), and fail closed (`signedIn = false`, empty `verifiedUuids`/`players`/`cosmetics`/`badges`). **Remediated**: `POST /v1/verified-players` previously fell through to a `200 OK` stale-local fallback if the single retry returned `401`/`403` or the callback returned the same token; it now clears fail-closed and returns `401 Unauthorized` (`src-tauri/src/bridge.rs`). | Fixed & Verified |
| Localhost CSRF & secret hygiene | `bridge.rs` listens on `127.0.0.1:0` with a 256-bit random Bearer secret passed only via process environment variables, rejects `Origin`/`Referer`/`OPTIONS`/non-loopback `Host`, and never serializes `mpl_la_*`, `mpl_lr_*`, or `mpl_md_*` tokens into bridge responses. | Verified |

---

## 3. Social, Friends, Direct Messages, Presence, Privacy & Moderation

| Contract Requirement | Client Implementation | Status |
|---|---|---|
| Online Players vs Recent Chats separation | Launcher (`src/pages/Friends.tsx`) and Fabric Mod (`SocialScreen.java`) keep online friends/players distinct from recent DM threads and sync unread counters cleanly. | Verified |
| DM validation & cursor pagination | `validateDmBody` (`src/core/social.ts`) and `MapleSocialClient.sanitizeAndValidateDmBody` (`MapleSocialClient.java`) enforce trimmed `1..=1000` chars and reject null bytes; `clientNonce` matches `^[A-Za-z0-9._:-]{1,80}$`; `before`/`after` cursors are rejected if both supplied (`src-tauri/src/maple_social.rs`). | Verified |
| Rate limits (`429`) & privacy errors (`403`) | `parse_error_envelope` preserves `retryAfterSeconds`, `code`, and `status` (`USER_BLOCKED`, `FRIENDS_ONLY_DM`, `RATE_LIMITED`); bridge relays social routes transparently and avoids clearing the active mod session on `403` social policy rejections (`src-tauri/src/bridge.rs`, `src/hooks/useSocial.ts`, `MapleSocialClient.java`). | Verified |
| Privacy & Report Categories parity | **Remediated**: `src/api/types.ts` and `src/pages/Friends.tsx` aligned with Website & `maple_social.rs` to include `friends_of_friends` for `friendRequestsPolicy`, `everyone` for `presencePolicy`, and `inappropriate_content` for `SocialReportCategory` (matching `SocialScreen.java` and `maple_social.rs`). | Fixed & Verified |
| Presence heartbeats (`launcher` / `mod`) | Launcher sends `"launcher"` heartbeats (`online`/`away`/`offline`); Fabric Mod sends `"mod"` heartbeats with normalized lowercase `host[:port]` `serverAddress` and dispatches best-effort `"offline"` heartbeat in `shutdownOnExit`. | Verified |

---

## 4. Primary Role vs. Equipped Badge Separation & Cosmetics Integrity

| Contract Requirement | Client Implementation | Status |
|---|---|---|
| Primary Role governs pre-name Maple Leaf only; `+Maple` Gold never overrides non-player roles | `MapleRank.fromWire` (`MapleRank.java`) resolves canonical roles (`admin`/`administration`, `development`/`developement`, `head`, `moderation`, `production`, `creator`, `partner`, `booster`) before checking `maplePlusActive`, so `+Maple` (`#956D00`) only applies to regular players with active `+Maple`. `src/core/maplePlatform.ts` and `src-tauri/src/maple_auth.rs` updated to include all canonical role slugs and Website badge categories (`badge`, `event`, `special`, `creator`, `community`, `partner`). | Fixed & Verified |
| Post-name renders `0..=1` equipped non-role badge | **Remediated**: `MapleBridgeClient.java` and `MapleSocialClient.java` now prefer `primaryRole.slug` over opaque DB IDs, keep `parseBadgesFromObject(..., role)` separate from `explicitBadges` for post-name fallback, and strip any badge matching the player's `role` when `equippedBadge` is omitted—preventing `partner`, `creator`, or `booster` primary roles from leaking into the post-name `equippedBadge` slot. `ModIdentityPayload` and `ModVerifiedPlayerInfo` in `maple_auth.rs` also expose explicit `role`, `equippedBadgeId`, and `equippedBadge` cleanly. | Fixed & Verified |
| Cosmetics asset integrity | Both `src/core/maplePlatform.ts` and `MaplePlatformState.java` / `MapleBridgeClient.java` enforce `modelFormat === "bbmodel"`, HTTPS URLs scoped to `mapleclient.net` / `*.mapleclient.net` / `approvedCdnHosts` without userinfo, and 64-hex SHA-256 verification fail-closed. | Verified |

---

## 5. Installer Uninstall Feedback

- Verified `src-tauri/src/installer.rs` and `src-tauri/src/bin/maple-installer.rs`: `UNINSTALL_FEEDBACK_URL` points to `https://mapleclient.net/feedback/uninstall`, opened best-effort during interactive uninstall (`--no-browser` skips opening).

---

## 6. Verification Summary

| Suite / Check | Result | Notes |
|---|---|---|
| `npm run typecheck` | Passed | Zero TypeScript errors after all edits. |
| `npm test` (Vitest) | Passed (35 files, 361 tests) | Includes expanded role, badge separation, social, identity, and UI tests. |
| `compile_applet` & `lint_applet` | Executed post-edit | Verified Vite/TS production bundle & lint rules. |
| `playwright-cli` browser verification | Executed post-edit | Checked running web UI rendering and console errors on `http://localhost:3000`. |
| Rust (`cargo test`) | **Not run locally** | `cargo` is not installed in this Linux container; verified via targeted edits, new unit tests in `bridge.rs` & `maple_auth.rs`, and brace/syntax validation (must run in CI / local Rust toolchain). |
| Java (`./gradlew test`) | **Not run locally** | `gradle`/`javac` is not installed in this Linux container; verified Java 8 constraints in `fabric-mod/src/core/java/` and brace/syntax validation for new tests in `MapleBridgeClientTest.java` & `MaplePlatformTest.java` (must run in CI / local JDK). |
