# Maple Client — Platform Integration Architecture & Synchronized Website Contract

This document captures the synchronized **Maple Website Backend (`tekaitu/Maple-Website`)** OpenAPI 3.1 contract, authentication & token-isolation boundaries, loopback IPC bridge design, cosmetic integrity verification, and Staging verification checklist inside **`tekaitu/Maple-Client`**.

---

## 1. Authoritative Website Backend API Contract

All platform HTTP requests target `https://mapleclient.net/api/v1` by default, or an allowlisted Staging base overridden via `MAPLE_API_BASE` (strict HTTPS + allowlisted host check `["mapleclient.net", "api.mapleclient.net", "staging.mapleclient.net", "staging-api.mapleclient.net"]` and `*.mapleclient.net`, zero userinfo).

| Operation | Method & Authoritative Path | Auth | Request / Response Contract |
| --- | --- | --- | --- |
| Minecraft Session Exchange | `POST /api/v1/client/auth/exchange` | None (Mojang token proof) | Body `{ minecraftAccessToken, deviceLabel }` -> verifies Java profile & Minecraft ownership, returns `{ accessToken ("mpl_la_*"), refreshToken ("mpl_lr_*"), accessExpiresAtIso, refreshExpiresAtIso, tokenType: "Bearer", account, snapshot }` (`LauncherSnapshot`, no top-level `player`/`entitlements`). |
| PKCE Browser Handoff | Website `GET /auth/launcher-handoff` & `POST /api/v1/client/auth/pkce/exchange` | None (S256 PKCE + CSRF `state`) | Loopback listener (`127.0.0.1:0/callback`) opens `/auth/launcher-handoff` with `redirect_uri`, `code_challenge`, `code_challenge_method=S256`, `state`, and `device_label` (max 80 chars). Validates exact `/callback` path and matching `state` for both `code` and `error=access_denied`, then exchanges `{ code, codeVerifier, redirectUri, deviceLabel }` -> `{ accessToken, refreshToken, accessExpiresAtIso, refreshExpiresAtIso, tokenType: "Bearer", account, snapshot }`. |
| Rotating Refresh | `POST /api/v1/client/auth/refresh` | None (Single-use `mpl_lr_*`) | Body `{ refreshToken }` -> rotates refresh token and returns fresh `{ accessToken, refreshToken, accessExpiresAtIso, refreshExpiresAtIso, tokenType: "Bearer", account, snapshot }`. Normal rotation preserves unexpired in-memory `mod_token`, `mod_bootstrap`, `mod_bootstrap_etag`, and `approved_cdn_hosts`. Reuse triggers `401 REFRESH_TOKEN_REUSE_DETECTED` and clears local Credential Manager storage. |
| Session Revoke | `POST /api/v1/client/auth/revoke` | `Bearer mpl_la_*` or refresh token | Body `{ refreshToken, revokeAll }` -> revokes the active session family remotely (`maple_sign_out` always clears Credential Manager + Rust memory + Bridge state). |
| Active Sessions List | `GET /api/v1/client/auth/sessions` | `Bearer mpl_la_*` | Returns `{ sessions: [{ id, familyId, deviceLabel, tokenScope, createdAtIso, lastSeenAtIso, accessExpiresAtIso, refreshExpiresAtIso, current }] }` covering both Launcher (`launcher:full`) and Mod (`mod:read`) sessions. |
| Revoke Session by ID | `DELETE /api/v1/client/auth/sessions/:id` | `Bearer mpl_la_*` | Revokes a single Launcher or Mod session. Revoking the current Launcher session immediately clears Credential Manager, `MapleAuthState`, and `BridgeHandle`; revoking a Mod session immediately clears cached `mod_token`, `mod_bootstrap`, and bridge state. |
| Mint Read-Only Mod Token | `POST /api/v1/client/auth/mod-token` | `Bearer mpl_la_*` | Mints a 15-minute least-privilege `mpl_md_*` token (`scope: "mod"` / `scopes: ["mod:read"]`) with `{ deviceLabel }`. Cached in Rust (`MapleSession` + `BridgeHandle`), proactively renewed within 60s of expiry via `GET /v1/session` or lookup paths, and reactively rotated on `401`/`403` with single-flight + failure cooldown. |
| Mod Bootstrap | `GET /api/v1/client/mod/bootstrap` | `Bearer mpl_md_*` | Compact startup payload `{ minecraftUuid, username, mapleVerified, tokenScope, scopes, maplePlus, badges, equippedCosmetics, features, syncedAtIso, approvedCdnHosts?, assetDelivery? }`. Supports `ETag` / `If-None-Match` (`304 Not Modified`) without clobbering unequipped catalog items or `syncedSettings`. |
| Multiplayer Player Lookup | `POST /api/v1/client/mod/players/lookup` | `Bearer mpl_md_*` | Body `{ uuids }` (deduped, capped at `<= 50` UUIDs) -> returns `{ verifiedUuids, players: { "<uuid>": { minecraftUuid, username, mapleVerified, maplePlusActive, maplePlusPlanId, badges, equippedCosmetics } } }`. |
| Authoritative Account Snapshot | `GET /api/v1/launcher/me` | `Bearer mpl_la_*` | Returns full `LauncherSnapshot`: `accountId`, `username`, `minecraftUsername`, `minecraftUuid`, `skinUrl`, `skinVariant`, `minecraftVerified`, `verifiedBadge`, `rank`, `role`, `equippedBadge`, `badges`, `discord`, `maplePlus`, `maplePlusPlanId`, `maplePlusExpiresAtIso`, `betaAccess`, `cosmetics`, `syncedSettings`, `optionalMapleAccount`, `syncedAt`. |
| Discord Link URL | `GET /api/v1/launcher/auth/discord-link-url` | `Bearer mpl_la_*` | Returns `{ authorizeUrl }` / `{ url }` for `mapleclient.net` or `discord.com` (`409 MAPLE_ACCOUNT_LINK_REQUIRED` when Minecraft identity is not yet linked to a Maple web profile). |
| Equipped Badge | `GET` / `PATCH /api/v1/client/badges/equipped` | `Bearer mpl_la_*` | Reads or updates `{ badgeId }` for the player's **single equipped post-name badge** (`0` or `1` equipped badge at a time; never governs rank leaf or staff rights). |
| Partner Participation | `POST /api/v1/client/partners/participation` | `Bearer mpl_la_*` | Reports partner server join participation (`{ partnerId, serverAddress, joinedAtIso }`) for backend-verified Partner badge eligibility (`{ granted, badge?, alreadyOwned?, message? }`). |
| Partner Servers Directory | `GET /api/v1/client/servers/partners` | Optional `Bearer mpl_la_*` | Returns backend-curated `{ servers: [...] }` with validated `address` and strict HTTPS `logoUrl` / `bannerUrl` / `websiteUrl` / `discordUrl`. |
| Cosmetics Catalog & Assets | `GET /api/v1/client/cosmetics`, `GET /api/v1/client/cosmetics/:id/model`, `GET /api/v1/client/cosmetics/:id/textures/:textureIndex` | `Bearer mpl_la_*` / `mpl_md_*` | Returns owned/catalog cosmetics, `assetDelivery` (`approvedCdnHosts`, `modelFormat: "bbmodel"`), Blockbench `.bbmodel` JSON, and binary texture assets with `ETag`/`304`, `X-Maple-Asset-Sha256`, `modelSha256`, `textureSha256`, and `403 ASSET_OWNERSHIP_REQUIRED` enforcement. |
| Cosmetic Equip / Refresh | `PATCH /api/v1/client/cosmetics/equipped` & `POST /api/v1/client/cosmetics/refresh` | `Bearer mpl_la_*` | Toggles equip (`{ cosmeticId, equipped }`) or recomputes server-authoritative owned/equipped cosmetics. |
| Settings Sync | `GET /api/v1/launcher/settings` & `PUT /api/v1/launcher/settings` | `Bearer mpl_la_*` | Reads and updates `{ reduceMotion, performancePackChoice }` synced launcher preferences. |

See also [`BACKEND_SPEC.md`](./BACKEND_SPEC.md) for the complete `mapleclient.net` schema and Rank vs. Single-Equipped-Badge specification.

---

## 2. Process-to-Token Isolation Matrix

Every sensitive credential is strictly scoped by process boundary and redaction rules (`Debug` impls mask secrets as `<hidden>`):

| Token / Credential | Storage Location | Processes Allowed to Read | Exposed to React UI? | Exposed to Java Mod? | Written to Disk / Config? |
| --- | --- | --- | --- | --- | --- |
| **Microsoft / Mojang OAuth & MC Token** (`mc_token`) | Windows Credential Manager (`"Limited FPS"`) + Rust `AuthState` | Rust `auth.rs` & `maple_auth.rs` (exchange/verify only) | Never | Never | Credential Manager only (no `settings.json`) |
| **Maple Refresh Token** (`mpl_lr_*`, single-use rotating) | Windows Credential Manager (`"Maple Client"` / `"maple-refresh-token"`) + Rust `MapleSession` | Rust `maple_auth.rs` | Never | Never | Credential Manager only (never logs/JSON) |
| **Maple Launcher Access Token** (`mpl_la_*`) | Rust heap `MapleSession` (volatile) | Rust `maple_auth.rs` | Never | Never | Never |
| **Maple Read-Only Mod Token** (`mpl_md_*`, 15m `mod:read`) | Rust heap `MapleSession` & `BridgeHandle` (cleared on sign-out or session revoke) | Rust `maple_auth.rs` & `bridge.rs` worker | Never | Never (only `/v1/session` & `/v1/verified-players` data cross IPC) | Never |
| **Loopback IPC Bridge Token** (`MAPLE_BRIDGE_TOKEN`, 256-bit CSPRNG hex) | Rust `BridgeHandle` & spawned Java child env (`MAPLE_BRIDGE_TOKEN`) | Rust `bridge.rs` + Child Minecraft JVM (`MapleBridgeClient`) | Never | Yes (process env var, per-launch ephemeral) | Never (not in launch logs or args) |
| **Launcher Theme / Accent Sync** (`MAPLE_THEME`, `MAPLE_ACCENT`) | Launcher `localStorage` + Rust `LauncherAppearanceState` -> child JVM env | Rust `lib.rs` -> `MapleFabricClient` -> `Appearance.syncFromLauncher` | Theme/accent UI | Yes (read-only env on spawn) | `Appearance` settings in `MapleConfig` |

---

## 3. Loopback IPC Bridge Security Audit (`src-tauri/src/bridge.rs`)

- **Network & Port Binding:** Binds strictly to `127.0.0.1:0` (ephemeral OS-assigned port per launch). Stopped immediately when game exits, Stop is clicked, or `Drop` runs.
- **Constant-Time Bearer Auth:** Every request requires `Authorization: Bearer <64-hex-token>`, validated with byte-by-byte XOR comparison (`401 unauthorized`).
- **DNS Rebinding & Localhost CSRF Defense:**
  - Rejects `OPTIONS` preflight requests with `405 Method Not Allowed` (`method_not_allowed`).
  - Rejects any request carrying `Origin`, `Referer`, `Access-Control-Request-Method`, or `Access-Control-Request-Headers` with `403 Forbidden` (`cross_origin_forbidden`).
  - Rejects missing, duplicate, or non-loopback `Host` headers (`Host` must exactly match `127.0.0.1:<bound_port>`, `localhost:<bound_port>`, or `[::1]:<bound_port>`, case-insensitive) with `403 Forbidden` (`invalid_host`).
  - Sets `Cache-Control: no-store` and `X-Content-Type-Options: nosniff` on all HTTP responses.
- **Sign-Out & Session Revocation Cleanup:** `maple_sign_out` and current-session revocation via `maple_revoke_session` clear `MapleSession`, delete the Credential Manager entry, reset `BridgeHandle` payload to signed-out offline state, clear `bootstrap_etag`, and set `bridge.update_mod_token(None)`. Revoking a Mod session clears `mod_token` & `mod_bootstrap` and pushes the updated bridge state immediately.
- **Mod Bootstrap & Token Renewal Lifecycle:** `launch_game` fetches initial bootstrap via `GET /api/v1/client/mod/bootstrap`, and bridge `GET /v1/session` polls refresh `mod_bootstrap` conditionally with `If-None-Match` (`304 Not Modified`), renewing near-expiry `mpl_md_*` proactively (60s leeway) or reactively once on `401`/`403`. `MapleBridgeClient` wipes `VERIFIED_CACHE`, `ASSET_CACHE`, `MapleCosmeticManager`, and `MaplePlatformState` immediately when `signedIn` becomes `false` or on `401`/`403`.
- **Endpoints Exposed to Java (`MapleBridgeClient`):**
  - `GET /v1/session` -> `{ signedIn, accountId, username, minecraftUuid, verifiedPlayer, maplePlus, maplePlusExpiresAt, rank, role, badge, equippedBadge, badges, cosmetics, verifiedUuids, tokenScope, scopes, features, approvedCdnHosts, syncedAtIso }` (each cosmetic includes `modelFormat`, `assetVersion`, `modelUrl`, `modelSha256`, `textureSha256`)
  - `POST /v1/verified-players` (`{ uuids }` capped at 50 UUIDs) -> `{ verifiedUuids, players }` with `60s` client TTL
  - `POST /v1/server` (`{ serverAddress }`) -> updates active server IP for Discord Rich Presence

---

## 4. Authoritative Ranks & Single-Equipped Badges

Identity rendering strictly enforces **`[Maple Role Leaf] PlayerName [0 or 1 Equipped Badge]`** across nametags (`EntityRendererMixin`), Tab list (`PlayerTabOverlayMixin`), `MapleTitleScreen`, `WardrobeScreen`, and Launcher UI:

### 4.1 Ranks (Pre-Name Official Maple Leaf — Permanent & Unequippable)
| Rank ID | Display Label | Accent Hex | Staff Rights |
| --- | --- | --- | --- |
| `regular` | Regular User | `#6366F1` | No |
| `admin` | Administration | `#DC2626` | Yes (Allowlist only) |
| `development` | Development | `#2563EB` | Yes (Allowlist only) |
| `head` | Head | `#9333EA` | Yes (Allowlist only) |
| `moderation` | Moderation | `#16A34A` | Yes (Allowlist only) |
| `production` | Production | `#0D9488` | Yes (Allowlist only) |
| `creator` | Creator | `#F97316` | No |
| `partner` | Partner | `#EC4899` | No |
| `booster` | Booster | `#A855F7` | No |
| `maple_plus` | +Maple (Tebex) | `#956D00` | **Never** |

### 4.2 Badges (Post-Name — Max 1 Equipped at a Time)
Users may hold multiple earned/unlocked badges (`partner`, `event`, `special`, `creator`, `community`, `earned`, `purchasable`), and equip at most **one** via `maple_equip_badge` -> `PATCH /api/v1/client/badges/equipped`. Rank IDs are excluded from equippable badges (`MapleBadge.isRankOnly()`), and arbitrary local config files (`settings.json`, `localStorage`, `MapleConfig`) can never grant ranks or badges.

---

## 5. Cosmetics Delivery, 3D Preview & In-Game Rendering

1. **`.bbmodel` Metadata & Integrity Pipeline:**
   - Cosmetic items across Rust (`MapleCosmeticItem`), TypeScript (`MapleCosmeticItem` + `hasVerified3dModelAsset`), Java Core (`MaplePlatformState.Cosmetic` + `hasVerified3dModel`), and Java Bridge (`MapleBridgeClient.fetchVerifiedAsset`) propagate `modelFormat`, `assetVersion`, `modelUrl`, `modelSha256`, and `textureSha256`.
   - Category aliases `"cloaks"` and `"cloak"` normalize to `"Cape"` in both Launcher (`src/core/maplePlatform.ts`) and Fabric Mod (`MaplePlatformState.Cosmetic.matchesCategory` under `Capes`).
   - Asset downloads enforce HTTPS, zero userinfo, host validation against Maple hosts + backend `approvedCdnHosts`, `If-None-Match` / `ETag` (`304 Not Modified`), `X-Maple-Asset-Sha256`, expected SHA-256 verification, and 4–8 MiB size caps.
2. **Launcher & In-Game Mesh Rendering:**
   - Launcher `Skins.tsx` (`src/core/bbmodel.ts` + `src/components/SkinModel.tsx` + `SkinViewer.tsx`) renders interactive 3D `.bbmodel` cosmetics in Owned & Catalog tabs with live inspection.
   - Fabric Mod `MapleCosmeticManager`, `MapleCosmeticLayer`, and `WardrobeScreen` download, validate, triangulate `.bbmodel` cube geometry, bind DynamicTextures, and render equipped wings/hats/backpacks/halos/capes on `AbstractClientPlayer` entities.

---

## 6. Staging Integration & Verification Checklist

Point the launcher at Staging without touching Production by setting:

```bash
MAPLE_API_BASE=https://staging.mapleclient.net/api/v1
```

Native Rust and Java test suites require Rust stable and Temurin JDK 21 (e.g. on Windows or GitHub Actions `build-windows.yml`):

```bash
# 1. JS / TypeScript tests & typecheck
npm run typecheck && npx vitest run

# 2. Rust backend auth, bootstrap, PKCE state, and loopback IPC bridge suite
cd src-tauri && cargo test

# 3. Fabric Mod + Java 8 Core boundary + MapleBridgeClient suite
cd fabric-mod && ./gradlew test
```

Verify against a non-production/Staging account:

1. **PKCE Browser Authorization:** Launch browser handoff -> confirm `/auth/launcher-handoff` receives `redirect_uri`, `code_challenge`, `code_challenge_method=S256`, `state`, and `device_label` -> confirm `127.0.0.1:<port>/callback` rejects missing/forged `state` and exchanges valid `code` + matching `state` at `POST /api/v1/client/auth/pkce/exchange`.
2. **Minecraft-to-Maple Identity Exchange:** Exchange Microsoft token -> confirm `LauncherSnapshot` (`{ accessToken, refreshToken, ..., account, snapshot }`) populates UUID, role/badges, Discord link, and owned/equipped cosmetics.
3. **Mod Bootstrap & Conditional Polling:** Launch Minecraft -> confirm `GET /api/v1/client/mod/bootstrap` populates `/v1/session` with `tokenScope`, `scopes`, `features`, `approvedCdnHosts`, `equippedCosmetics`, and `304 Not Modified` on unchanged `ETag` polls.
4. **Cosmetic `.bbmodel` & Texture Fetch Verification:** Verify approved CDN / Maple asset URLs pass `isApprovedAssetUrl`, validate `X-Maple-Asset-Sha256` & expected SHA-256 hex, and cache `304` cleanly.
5. **Session Revocation (Launcher & Mod):** List sessions (`GET /api/v1/client/auth/sessions`), revoke a `mod:read` session -> confirm `mod_token` and `MapleBridgeClient` fail closed immediately; revoke current Launcher session -> confirm Credential Manager, React UI, and `BridgeHandle` reset cleanly to signed-out.
