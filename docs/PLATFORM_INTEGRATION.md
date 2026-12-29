# Maple Client — Platform Integration Architecture & Verified Backend Contract

This document captures the verified **Maple Website Backend (`tekaitu/Maple-Website`)** OpenAPI 3.1 contract, authentication & token-isolation boundaries, loopback IPC bridge audit, badge/cosmetic synchronization, and remaining backend dependencies inside **`tekaitu/Maple-Client`**.

---

## 1. Authoritative Website Backend API Contract

All platform HTTP requests target `https://mapleclient.net/api/v1` (strict HTTPS + allowlisted host check `["mapleclient.net", "api.mapleclient.net"]`).

| Operation | Method & Authoritative Path | Auth | Request / Response Contract |
| --- | --- | --- | --- |
| Minecraft Session Exchange | `POST /api/v1/client/auth/exchange` | None (Mojang token proof) | Body `{ minecraftAccessToken, deviceLabel }` -> verifies Java profile & Minecraft ownership against Mojang, returns `{ accessToken ("mpl_la_*"), refreshToken ("mpl_lr_*"), accessExpiresAtIso, refreshExpiresAtIso, tokenType, snapshot }` (`account` / `expiresInSec` aliases also accepted). |
| PKCE Authorization Handoff | `POST /api/v1/client/auth/pkce/authorize` & `POST /api/v1/client/auth/pkce/exchange` | None (CSRF header on authorize; PKCE S256 verifier on exchange) | Loopback listener on `127.0.0.1:0` with 32-byte URL-safe `code_verifier` (`S256` `code_challenge`) + CSRF `state`. Exchanges `{ code, codeVerifier, redirectUri, deviceLabel }` -> `{ accessToken, refreshToken, accessExpiresAtIso, snapshot }`. Note: deployed Website SPA does not yet bundle `/auth/launcher-handoff`. |
| Rotating Refresh | `POST /api/v1/client/auth/refresh` | None (Single-use `mpl_lr_*`) | Body `{ refreshToken }` -> rotates refresh token and returns fresh `{ accessToken, refreshToken, accessExpiresAtIso, snapshot }`. Reuse of an already-rotated token triggers `401 REFRESH_TOKEN_REUSE_DETECTED`, invalidates the session family remotely, and clears local Windows Credential Manager storage. |
| Session Revoke | `POST /api/v1/client/auth/revoke` | `Bearer mpl_la_*` or refresh token | Body `{ refreshToken }` -> revokes the active session family remotely (`maple_sign_out` always clears Credential Manager + Rust memory + Bridge state regardless of network status). |
| Active Sessions List | `GET /api/v1/client/auth/sessions` | `Bearer mpl_la_*` | Returns `{ sessions: [{ id, familyId, deviceLabel, tokenScope, createdAtIso, lastSeenAtIso, accessExpiresAtIso, refreshExpiresAtIso, current }] }`. |
| Revoke Session by ID | `DELETE /api/v1/client/auth/sessions/:id` | `Bearer mpl_la_*` | Revokes a single non-current or active session (`id` validated as non-empty safe identifier). |
| Mint Mod Token (reads, plus own presence) | `POST /api/v1/client/auth/mod-token` | `Bearer mpl_la_*` | Mints a 15-minute least-privilege `mpl_md_*` token (`scope: "mod:read"`) with `{ deviceLabel }`. Cached in Rust (`MapleSession` + `BridgeHandle`), proactively renewed within 60s of expiry via `GET /v1/session` or lookup paths, and reactively rotated on `401`/`403` with single-flight + 15s failure cooldown. |
| Authoritative Account Snapshot | `GET /api/v1/launcher/me` | `Bearer mpl_la_*` | Returns `LauncherSnapshot` (`{ snapshot }`, `{ account }`, or flat object): `accountId` (alias `userId`), `username`, `minecraftUsername`, `minecraftUuid`, `skinUrl`, `skinVariant`, `minecraftVerified`, `verifiedBadge`, `role`, `badges` (string IDs + `PlayerBadge` objects), `discord`, `maplePlus`, `maplePlusPlanId`, `maplePlusExpiresAtIso`, `betaAccess`, `shardsBalance`, `pendingShardsBalance`, `cosmetics`, `syncedSettings`, `optionalMapleAccount`, `syncedAt` (alias `syncedAtIso`). |
| Discord Link URL | `GET /api/v1/launcher/auth/discord-link-url` *(implemented live; omitted from OpenAPI)* | `Bearer mpl_la_*` | Live server enforces `401 UNAUTHORIZED` unauthenticated; returns `{ authorizeUrl }` / `{ url }` for `mapleclient.net` or `discord.com` (`409 MAPLE_ACCOUNT_LINK_REQUIRED` when Minecraft identity is not yet linked to a Maple web profile). |
| Shards Ledger | `GET /api/v1/launcher/transactions` *(implemented live; omitted from OpenAPI)* | `Bearer mpl_la_*` | Live server enforces `401 UNAUTHORIZED` unauthenticated; returns `{ transactions: [{ id, amount, reason, entryType, balanceAfter, referenceId, createdAt }] }` (`createdAtIso` alias supported). |
| Cosmetic Equip Toggle | `PATCH /api/v1/client/cosmetics/equipped` | `Bearer mpl_la_*` | Body `{ cosmeticId, equipped }` -> server enforces ownership & category slot exclusivity and accepts `{ snapshot }`, `{ account }`, `{ cosmetics }`, or `{ equippedCosmetics }`. |
| Recompute Cosmetics | `POST /api/v1/client/cosmetics/refresh` | `Bearer mpl_la_*` | Recomputes server-authoritative owned/equipped cosmetics -> accepts `{ snapshot }`, `{ account }`, `{ ownedCosmetics }`, or `{ cosmetics }`. |
| Settings Sync | `PUT /api/v1/launcher/settings` *(implemented live; omitted from OpenAPI)* | `Bearer mpl_la_*` | Live server enforces `401 UNAUTHORIZED` unauthenticated; body `{ reduceMotion, performancePackChoice }` -> server persists & returns updated snapshot envelope. |
| Multiplayer Player Lookup | `POST /api/v1/client/mod/players/lookup` | `Bearer mpl_md_*` | Body `{ uuids }` (deduped, capped at `<= 50` UUIDs) -> returns `{ verifiedUuids, activeUuids, players: { "<uuid>": { minecraftUuid, username, mapleVerified, maplePlusActive, maplePlusPlanId, badges, equippedCosmetics } } }`. |
| In-Game Presence | `POST /api/v1/client/mod/presence` and `/mod/presence/end` | `Bearer mpl_md_*` | Body `{ sessionId }` (32 hex characters, new for each game). The UUID comes from the token. Expires after 100 s; reported about every 40 s. No server address. |

---

## 2. Process-to-Token Isolation Matrix

Every sensitive credential is strictly scoped by process boundary and redaction rules (`Debug` impls mask secrets as `<hidden>`):

| Token / Credential | Storage Location | Processes Allowed to Read | Exposed to React UI? | Exposed to Java Mod? | Written to Disk / Config? |
| --- | --- | --- | --- | --- | --- |
| **Microsoft / Mojang OAuth & MC Token** (`mc_token`) | Windows Credential Manager (`"Limited FPS"`) + Rust `AuthState` | Rust `auth.rs` & `maple_auth.rs` (exchange/verify only) | Never | Never | Credential Manager only (no `settings.json`) |
| **Maple Refresh Token** (`mpl_lr_*`, single-use rotating) | Windows Credential Manager (`"Maple Client"` / `"maple-refresh-token"`) + Rust `MapleSession` | Rust `maple_auth.rs` | Never | Never | Credential Manager only (never logs/JSON) |
| **Maple Launcher Access Token** (`mpl_la_*`) | Rust heap `MapleSession` (volatile) | Rust `maple_auth.rs` | Never | Never | Never |
| **Maple Read-Only Mod Token** (`mpl_md_*`, 15m `mod:read`) | Rust heap `MapleSession` & `BridgeHandle` (cleared on sign-out) | Rust `maple_auth.rs` & `bridge.rs` worker | Never | Never (only `/v1/verified-players` responses cross IPC) | Never |
| **Loopback IPC Bridge Token** (`MAPLE_BRIDGE_TOKEN`, 256-bit CSPRNG hex) | Rust `BridgeHandle` & spawned Java child env (`MAPLE_BRIDGE_TOKEN`) | Rust `bridge.rs` + Child Minecraft JVM (`MapleBridgeClient`) | Never | Yes (process env var, per-launch ephemeral) | Never (not in launch logs or args) |

---

## 3. Loopback IPC Bridge Security Audit (`src-tauri/src/bridge.rs`)

- **Network & Port Binding:** Binds strictly to `127.0.0.1:0` (ephemeral OS-assigned port per launch). Stopped immediately when game exits, Stop is clicked, or `Drop` runs.
- **Constant-Time Bearer Auth:** Every request requires `Authorization: Bearer <64-hex-token>`, validated with byte-by-byte XOR comparison (`401 unauthorized`).
- **DNS Rebinding & Localhost CSRF Defense:**
  - Rejects `OPTIONS` preflight requests with `405 Method Not Allowed` (`method_not_allowed`).
  - Rejects any request carrying `Origin`, `Referer`, `Access-Control-Request-Method`, or `Access-Control-Request-Headers` with `403 Forbidden` (`cross_origin_forbidden`).
  - Rejects missing, duplicate, or non-loopback `Host` headers (`Host` must exactly match `127.0.0.1:<bound_port>`, `localhost:<bound_port>`, or `[::1]:<bound_port>`, case-insensitive) with `403 Forbidden` (`invalid_host`).
  - Sets `Cache-Control: no-store` and `X-Content-Type-Options: nosniff` on all HTTP responses.
- **Sign-Out Cleanup:** `maple_sign_out` clears `MapleSession`, revokes the session remotely, deletes the Credential Manager entry, resets `BridgeHandle` payload to signed-out offline state, and sets `bridge.update_mod_token(None)`.
- **Mod Token Renewal & Fail-Closed Lifecycle:** `BridgeHandle` receives a 15-minute `mpl_md_*` token at launch (`maple_auth::renew_mod_token_for_bridge`), renews proactively when within 60s of expiry during `MapleBridgeClient`'s 20s `/v1/session` poll or lookup path, and reacts once to `401`/`403` from `/client/mod/players/lookup` using single-flight locking (`mod_token_lock` + `refresh_lock`) and a 15s cooldown on transient failures. If `mpl_lr_*` rotation or `mod-token` minting returns `401`/`403`/`REFRESH_TOKEN_REUSE_DETECTED`, Rust clears Credential Manager + `MapleAuthState` + `BridgeHandle`, and `MapleBridgeClient` wipes its verified-player caches immediately when `signedIn` becomes `false` or on `401`/`403`.
- **Endpoints Exposed to Java (`MapleBridgeClient`):**
  - `GET /v1/session` -> `{ signedIn, accountId, username, minecraftUuid, verifiedPlayer, maplePlus, maplePlusExpiresAt, badge, role, badges, cosmetics, verifiedUuids }`
  - `POST /v1/verified-players` (`{ uuids }` capped at 50 UUIDs) -> `{ verifiedUuids, activeUuids, players }`; `activeUuids` are those using Maple right now, `null` when the website could not be asked. See `docs/fabric-ui/MAPLE_GLYPH.md`
  - `POST /v1/presence` (`{ visible }`) -> keeps or ends the player's own presence
  - `POST /v1/server` (`{ serverAddress }`) -> updates active server IP for Discord Rich Presence

---

## 4. Role, Partner, Entitlement & Catalog Badges

Authoritative badge mapping implemented consistently across Rust (`maple_auth.rs`), TypeScript (`src/core/maplePlatform.ts`), CSS (`src/styles/ember.css`), and Java (`MapleBadge.java`):

| Badge ID | Display Label | Category | Color Hex | Fail-Closed Rule |
| --- | --- | --- | --- | --- |
| `owner` / `manager` / `admin` | Owner / Manager / Admin | Role | `#EF4444` (Red) | Allowlist only |
| `developer` | Developer | Role | `#3B82F6` (Blue) | Allowlist only |
| `maple_team` | Maple Team | Role | `#22C55E` (Green) | Allowlist only |
| `creator_partner` | Creator Partner | Partner | `#A855F7` (Purple) | Allowlist only |
| `server_partner` | Server Partner | Partner | `#F59E0B` (Amber) | Allowlist only |
| `maple_plus` | Maple+ | Subscription | `#E25303` (Orange) | Requires `signedIn && maplePlus && future expiresAt` |
| Backend catalog items | Backend label | `purchasable` / `earned` | Backend color token | Requires `equipped !== false` & valid non-expired `expiresAtIso` |

Unknown arbitrary `"role"` or `"partner"` IDs and local config files (`settings.json`, `localStorage`, `CirrusConfig`) can never grant badges.

---

## 5. Cosmetics Delivery & Remaining Website Backend Dependencies

1. **`.bbmodel` Delivery & Store Catalog Status:**
   - Live `GET /api/v1/store/catalog` returns `200 OK` with Tebex Headless enabled (`tebexCheckoutConfigured: true`, `tebexWebhookConfigured: true`), Shard bundles (`bundle-1200` to `bundle-12000`), and Maple+ plans (`maple-plus-3m`, `maple-plus-6m`, `maple-plus-12m`), while `cosmeticBundles: []` and `purchasableBadges: []` are currently empty in the live catalog.
   - Category aliases `"cloaks"` and `"cloak"` normalize cleanly to `"Cape"` in both Launcher (`src/core/maplePlatform.ts`) and Fabric Mod (`MaplePlatformState.Cosmetic.matchesCategory` under `Capes`).
   - **Remaining Asset Gap:** No CDN `textureUrl` host or `sha256` integrity hash field is populated yet by the backend catalog; custom `.bbmodel` mesh geometry rendering in-world awaits backend CDN/mesh asset metadata.
2. **Website PKCE Browser Consent Screen (`/auth/launcher-handoff`):**
   - Backend endpoints `POST /api/v1/client/auth/pkce/authorize` (requires CSRF header `403`) and `POST /api/v1/client/auth/pkce/exchange` (`400`) are live, and Launcher PKCE S256 listener/exchange is implemented end-to-end.
   - **Remaining Website SPA Gap:** The live `mapleclient.net` SPA bundle does not yet include `/auth/launcher-handoff` or `pkce`/`code_challenge` handling (`GET /auth/launcher-handoff` renders only the generic SPA shell), so **1-click Microsoft Token Exchange (`POST /api/v1/client/auth/exchange`)** is the primary live sign-in path today.
3. **Live Server Probes & OpenAPI Spec Drift:**
   - Unauthenticated `GET /api/v1/client/launcher/config`, `GET /api/v1/client/cosmetics`, and `GET /api/v1/client/badges` currently return `500 INTERNAL_ERROR` on `mapleclient.net` (Launcher does not depend on those 3 unauthenticated routes; it calls `GET /api/v1/launcher/me`, `POST /api/v1/client/cosmetics/refresh`, and `PATCH /api/v1/client/cosmetics/equipped` with Bearer auth).
   - Live endpoints `GET /api/v1/launcher/auth/discord-link-url`, `GET /api/v1/launcher/transactions`, and `PUT /api/v1/launcher/settings` enforce `401 UNAUTHORIZED` as expected, though they are omitted from the published `openapi.json` (`1.0.0`).

---

## 6. End-to-End Verification Checklist (Non-Production / Post-Website Blockers)

Run native unit suites first on Windows or GitHub Actions (`build-windows.yml`) with Rust stable + Temurin JDK 21:

```bash
# 1. Rust backend auth, renewal, and loopback IPC bridge suite
cd src-tauri && cargo test

# 2. Fabric Mod + Java 8 Core boundary + MapleBridgeClient suite
cd fabric-mod && ./gradlew test
```

Once `tekaitu/Maple-Website` deploys `/auth/launcher-handoff` and cosmetic CDN metadata (`textureUrl` + SHA-256), verify all scenarios against a non-production/staging account:

1. **PKCE Browser Authorization:** Trigger browser PKCE sign-in in Launcher -> confirm `127.0.0.1:<port>/callback` receives `code` + matching `state` -> confirm `POST /api/v1/client/auth/pkce/exchange` issues `mpl_la_*`/`mpl_lr_*` stored in Windows Credential Manager without exposing secrets to React or Java logs.
2. **Minecraft-to-Maple Identity Exchange:** Sign in with Microsoft (`mc_token`) -> trigger `maple_sign_in_with_minecraft` (`POST /api/v1/client/auth/exchange`) -> confirm `GET /api/v1/launcher/me` snapshot populates verified Minecraft UUID, role/badges, and Shards balance.
3. **Maple+ Synchronization:** Confirm active `maple_plus` + future `expiresAt` renders badge & status in Launcher and `/v1/session`, while past/invalid expiry fails closed (`false`).
4. **Cosmetics Ownership & Equipping:** Call refresh (`POST /api/v1/client/cosmetics/refresh`) and toggle equip (`PATCH /api/v1/client/cosmetics/equipped`) -> verify `/v1/session` reflects equipped cosmetics in-game (`MaplePlatformState` + `SocialData`).
5. **Multiplayer Badge & Cosmetic Lookups (>15 min Session):** Keep Minecraft running past 15 minutes without manual Launcher sync or game restart -> confirm `/v1/session` & `/v1/verified-players` renew `mpl_md_*` (and rotate `mpl_la_*` via `POST /api/v1/client/auth/refresh` as needed) cleanly, returning remote player badges and equipped cosmetics with zero game/render-thread stalls and no `mpl_*` token leaks in logs/IPC.
6. **Discord Linking:** Trigger Discord link flow (`GET /api/v1/launcher/auth/discord-link-url`), complete browser link, then sync account -> confirm `discord.linked === true` and username displays.
7. **Settings Synchronization:** Change Launcher appearance/performance-pack choice and sync (`PUT /api/v1/launcher/settings`) -> confirm updated `syncedSettings` persists across `maple_sync_account` / `maple_restore_account`.
8. **Session Revocation & Sign-Out:** Revoke the active session remotely (or click Sign Out -> `POST /api/v1/client/auth/revoke`) while Minecraft is running -> confirm Launcher clears Credential Manager + `MapleAuthState`, `BridgeHandle` flips `/v1/session` to `signedIn: false`, and `MapleBridgeClient` clears `VERIFIED_CACHE` and `MaplePlatformState` immediately (failing closed).
