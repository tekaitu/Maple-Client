# Maple Ecosystem — Client Integration Audit (`Maple-Client`)

**Scope:** Read-only code-grounded integration audit of `tekaitu/Maple-Client` (Rust Tauri Launcher `src-tauri/`, React/TypeScript UI `src/`, and Minecraft Fabric Mod `fabric-mod/`) documenting every interaction required from `tekaitu/Maple-Website` (`https://mapleclient.net`).

**Audit Rule:** No live HTTP verification against `mapleclient.net` was performed in this workspace. Every Website endpoint response/availability against Staging or Production is classified **`NOT VERIFIED`** even where client HTTP logic is **`WORKING IN CODE`**.

---

## 1. Authentication and Identity

### 1.1 Launcher User Authentication
Maple-Client implements two Website authentication flows in `src-tauri/src/maple_auth.rs`, resolved via `api_base()` (`https://mapleclient.net/api/v1` default, or compile/runtime `MAPLE_API_BASE` validated by `validate_api_url`, `src-tauri/src/maple_auth.rs:2055-2124`):
- **Allowed API hosts (`ALLOWED_API_HOSTS`):** Strict `https://`, no userinfo, host must be `mapleclient.net`, `api.mapleclient.net`, `staging.mapleclient.net`, `staging-api.mapleclient.net`, or `*.mapleclient.net` (`src-tauri/src/maple_auth.rs:51-56, 2085-2124`).

1. **Option A — Microsoft-to-Maple Session Exchange (`exchange_minecraft_session`, `src-tauri/src/maple_auth.rs:2628`):**
   - Triggered by Tauri commands `maple_sign_in_with_minecraft` (`src-tauri/src/lib.rs:2852`) and `maple_verify_minecraft` (`src-tauri/src/lib.rs:3077`).
   - Sends `POST /api/v1/client/auth/exchange` with `{ minecraftAccessToken, deviceLabel }`.
   - `Maple-Website` is expected to verify the Mojang token server-side and return `{ accessToken, refreshToken, accessExpiresAtIso, refreshExpiresAtIso, tokenType, modToken?, snapshot | account }`.
   - Note: Only the official Minecraft Services access token (`mc_token`) is sent; client-submitted UUIDs are never trusted as proof of ownership.

2. **Option B — Browser OAuth PKCE S256 Handoff (`begin_pkce_browser_handoff_with_label` + `exchange_pkce_code`, `src-tauri/src/maple_auth.rs:2676, 2817`):**
   - Triggered by `maple_begin_sign_in` (`src-tauri/src/lib.rs:2902`), `maple_sign_in` (`src-tauri/src/lib.rs:2988`, manual code paste), and `maple_cancel_sign_in` (`src-tauri/src/lib.rs:2979`).
   - Generates a random 256-bit `code_verifier` (`S256` challenge) and CSRF `state`, binds a one-shot loopback HTTP listener (`127.0.0.1:<port>/callback`, 180s timeout), and opens the system browser to:
     `GET <websiteBase>/auth/launcher-handoff?redirect_uri=http://127.0.0.1:<port>/callback&code_challenge=<S256>&code_challenge_method=S256&state=<state>&device_label=<url-encoded, max 80 chars>`
   - Loopback callback validates exact path `/callback` and constant-check `state` before reading `code` or `error` (`src-tauri/src/maple_auth.rs:2740-2795`).
   - Exchanges code via `POST /api/v1/client/auth/pkce/exchange` with `{ code, codeVerifier, redirectUri, deviceLabel }`.

### 1.2 Minecraft Identity & UUID Verification
- **Launcher Mojang Flow (`src-tauri/src/auth.rs:1-120`):**
  1. Microsoft OAuth 2.0 device-code flow (`https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode` & `/token`).
  2. Xbox Live user auth (`https://user.auth.xboxlive.com/user/authenticate`).
  3. XSTS token (`https://xsts.auth.xboxlive.com/xsts/authorize` for `rp://api.minecraftservices.com/`).
  4. Mojang login (`https://api.minecraftservices.com/authentication/login_with_xbox`) yielding `mc_token`.
  5. Profile lookup (`https://api.minecraftservices.com/minecraft/profile`) yielding official UUID (`id`), `name`, and `skins`.
  6. `ms_refresh_token` is stored in Windows Credential Manager (`service = "Limited FPS"`, `user = "microsoft-refresh-token:<account_id>"`); `mc_token` lives only in volatile Rust `AuthState`.
- **Verification Authority:**
  - Website determines `minecraftVerified` (fallback in `WireLauncherSnapshot::into_snapshot`: `minecraftUuid.is_some()`, `src-tauri/src/maple_auth.rs:686`) and `mapleVerified` in Mod payloads (`ModBootstrapPayload`, `ModVerifiedPlayerInfo`).
  - **Fabric Mod Fail-Closed Offline UUID Rejection:** `MapleCosmeticManager.cosmeticsForPlayer(UUID)` (`fabric-mod/.../MapleCosmeticManager.java:165`) and `MaplePlatformState` reject offline/cracked UUIDs (`uuid.version() == 3`), never rendering Maple ranks, badges, or 3D cosmetics for unverified or offline UUIDs.

### 1.3 Token Issuance, Storage, Refresh, and Revocation
| Token Type | Format / Scope | Storage & Boundary | Lifetime & Renewal |
| --- | --- | --- | --- |
| `accessToken` | `mpl_la_*` (`Bearer`) | **Rust only** (`MapleSession.access_token`). Never sent to React or Fabric Mod (`src-tauri/src/maple_auth.rs:29, 745`). | Checked via `accessExpiresAtIso` / `expiresAt` / `expiresIn` with `ACCESS_EXPIRY_LEEWAY_SECS = 30` (`src-tauri/src/maple_auth.rs:59, 758`). |
| `refreshToken` | `mpl_lr_*` (single-use rotating) | **Windows Credential Manager** (`keyring`, `service = "Maple Client"`, `user = "maple-refresh-token"`, `src-tauri/src/maple_auth.rs:47-48, 169-195`) + volatile `MapleSession.refresh_token`. | Single-flight mutex `refresh_lock` (`execute_with_refresh`, `src-tauri/src/maple_auth.rs:3078`) on near-expiry or `401`. Reuse error `401/403` (`REFRESH_TOKEN_REUSE_DETECTED`) immediately wipes keyring + `MapleAuthState` (`maple_auth.rs:2866-2884`). |
| `modToken` | `mpl_md_*` (`scope: "mod"`, `scopes: ["mod:read"]`) | **Rust only** (`MapleSession.mod_token`, `maple_auth.rs:30, 747`). Explicitly rejects tokens starting with `mpl_la_` / `mpl_lr_` or `scope == "launcher"` (`maple_auth.rs:2604, 2939-2946`). | Minted on demand via `POST /api/v1/client/auth/mod-token` (default 15m TTL if `expiresInSec` omitted). Proactively renewed with `MOD_EXPIRY_LEEWAY_SECS = 60` (`renew_mod_token_for_bridge`, `maple_auth.rs:2971`). Backoff on transient failures (`15s`–`300s`, respecting `retryAfterSeconds`); fails closed on `401`/`403`. |
| `MAPLE_BRIDGE_TOKEN` | 64-hex CSPRNG (256-bit) | Rust `BridgeHandle` <-> Fabric Mod env var `MAPLE_BRIDGE_TOKEN` (`src-tauri/src/lib.rs:1895-1905`, `src-tauri/src/bridge.rs`). | Per-Minecraft-launch ephemeral secret for loopback HTTP `127.0.0.1:0` only. |

- **Startup Restore (`maple_restore_account`, `src-tauri/src/lib.rs:2818`):**
  1. Reads `mpl_lr_*` from Windows Credential Manager (`MapleKeyringStore::load`).
  2. Refreshes via `POST /api/v1/client/auth/refresh` (preserving `refresh_token` if rotation returns one, clearing keyring on `401`/`403`).
  3. Mints `mpl_md_*` (`ensure_mod_token_and_push`, `src-tauri/src/lib.rs:1703`) and pushes updated state to active IPC bridges.
  4. `useMapleAccount.ts` initializes `DEFAULT_SNAPSHOT` and calls `mapleRestoreAccount()` on mount.
- **Sign-Out & Remote Session Revocation:**
  - `maple_sign_out` (`src-tauri/src/lib.rs:3023`) clears keyring, `MapleAuthState`, and pushes signed-out state to active IPC bridges *before* firing `POST /api/v1/client/auth/revoke` (`{ refreshToken, revokeAll: false }`).
  - `maple_revoke_session` (`src-tauri/src/lib.rs:3162`) calls `DELETE /api/v1/client/auth/sessions/:id` (`revoke_session_by_id_with_state`, `src-tauri/src/maple_auth.rs:3272`):
    - If `current == true` or `revokedCurrentSession == true` or target scope is `"launcher"`: clears full Launcher session + keyring + bridge.
    - If target scope starts with `"mod"` or `revokedModSession == true`: calls `clear_mod_token()` so the next bridge poll stops receiving mod authority.

### 1.4 Fabric Mod Authorization & Launcher <-> Mod Identity Sharing
1. **Launch Injection (`launch_game`, `src-tauri/src/lib.rs:1802-1920`):**
   - Calls `ensure_mod_token_and_push` (`lib.rs:1703`) to mint `mpl_md_*` if a Maple session exists.
   - Starts `BridgeHandle` (`src-tauri/src/bridge.rs`) bound to `127.0.0.1:0` (OS-assigned ephemeral port).
   - Passes `MAPLE_BRIDGE_URL`, `MAPLE_BRIDGE_TOKEN`, `MAPLE_THEME`, and `MAPLE_ACCENT` into the spawned Minecraft process environment.
2. **Loopback IPC Bridge Security (`src-tauri/src/bridge.rs:418-483`):**
   - Rejects `OPTIONS` (`405`), rejects any `Origin`, `Referer`, or `Access-Control-Request-*` header (`403`), requires exact single `Host` in `{127.0.0.1:<port>, localhost:<port>, [::1]:<port>}` (`403`), enforces constant-time Bearer `MAPLE_BRIDGE_TOKEN` comparison (`401`), and emits `Cache-Control: no-store` and `X-Content-Type-Options: nosniff`.
3. **Mod Polling & Fail-Closed Lifecycle (`MapleBridgeClient.java`):**
   - Polls `GET /v1/session` every **20s** (exponential backoff up to **160s** on failures, `MapleBridgeClient.java`).
   - Bridge translates `/v1/session` into `GET /api/v1/client/mod/bootstrap` (with `If-None-Match` ETag caching and automatic `mpl_md_*` renewal via `POST /api/v1/client/auth/mod-token`) and returns sanitized `ModIdentityPayload` (zero tokens/secrets).
   - On `401`/`403`, `signedIn: false`, or 3 consecutive bridge failures, `MapleBridgeClient.clearSessionState()` (`MapleBridgeClient.java:503-510`) clears `MaplePlatformState`, `SocialData`, `VERIFIED_CACHE`, `ASSET_CACHE`, and `MapleCosmeticManager` releases all GPU `DynamicTexture`s (`MapleCosmeticManager.java:203-229`).

---

## 2. Player Data

| Data Domain | Website Endpoint(s) | Client Storage & Consumers |
| --- | --- | --- |
| **Player Profile & Verification** | `GET /api/v1/launcher/me`, `POST /api/v1/client/auth/exchange`, `POST /api/v1/client/auth/pkce/exchange`, `GET /api/v1/client/mod/bootstrap` | `WireLauncherSnapshot` (`maple_auth.rs:565`) -> `MapleAccountSnapshot` (`src/api/types.ts:770`). Consumed by `Accounts.tsx`, `Skins.tsx`, `MapleIdentityTag.tsx`, `ModIdentityPayload`. |
| **Primary Role & Pre-Name Maple Leaf** | `rank` / `role` on `/launcher/me`, `/mod/bootstrap`, `/mod/players/lookup` | Normalized via `resolve_authoritative_rank` (`maple_auth.rs`), `resolveMapleRank` (`src/core/maplePlatform.ts:319-418`), `MapleRank.java:13-112`. Rendered before name (`\uE000`–`\uE009` in MC, leaf icon + color in UI). |
| **`+Maple` Subscription Entitlement** | `maplePlus`, `maplePlusActive`, `maplePlusPlanId`, `maplePlusExpiresAtIso`, `entitlement` on `/launcher/me`, `/mod/bootstrap`, `/mod/players/lookup` | Checked fail-closed against UTC timestamp via `is_entitlement_active_at` (`maple_auth.rs:1164`), `isEntitlementActive` (`useSubscription.ts` / `maplePlatform.ts`). Never grants staff privileges (`BACKEND_SPEC.md:36`). |
| **Owned & Single-Equipped Badges** | `badges`, `equippedBadgeId`, `equippedBadge` on `/launcher/me`, `/mod/bootstrap`, `/mod/players/lookup`, `PATCH /api/v1/client/badges/equipped` *(plus documented `GET /api/v1/client/badges/equipped`)* | Parsed by `WireBadge` (`maple_auth.rs:532`) -> `MapleBadgeInfo`. `normalize_equipped_badge_selection` enforces **0 or 1** post-name equipped badge. Rendered in `Accounts.tsx`, `MapleIdentityTag.tsx`, MC nametags & Tab list. |
| **Multiplayer Other-Player Identities** | `POST /api/v1/client/mod/players/lookup` (via bridge `POST /v1/verified-players`) | Batched up to 50 UUIDs (`MapleBridgeClient.java:541-618`), 60s positive / 20s negative TTL (`VERIFIED_CACHE`), stored in `MaplePlatformState.VerifiedPlayerProfile`. |
| **Owned & Catalog Cosmetics** | `cosmetics` & `catalogCosmetics` on `/launcher/me`; `equippedCosmetics` on `/mod/bootstrap` & `/mod/players/lookup`; `GET /api/v1/client/cosmetics` *(unwired in `lib.rs`)*; `POST /api/v1/client/cosmetics/refresh`; `PATCH /api/v1/client/cosmetics/equipped` | Normalized into `MapleCosmeticItem` (`maple_auth.rs:249`). Launcher `Skins.tsx` renders Owned + Catalog tabs and 3D `.bbmodel`/cape previews (`SkinModel.tsx`). Mod `MapleCosmeticManager` loads `equippedCosmetics` with `modelFormat == "bbmodel"`. |
| **Partner Servers** | `GET /api/v1/client/servers/partners` | Validated by `fetch_partner_servers_err` (`maple_auth.rs:3996`): rejects invalid host/port, strips non-HTTPS URLs. Displayed on `Servers.tsx` with live MC SLP pings (`ping_server`). |
| **Launcher Synced Settings** | `syncedSettings` on `/launcher/me`; `PUT /api/v1/launcher/settings`; `GET /api/v1/launcher/settings` *(unwired in `lib.rs`)* | `MapleSyncedSettings { reduceMotion, performancePackChoice, updatedAt }` (`maple_auth.rs:381`). Only synced manually via `Accounts.tsx:437`. |
| **Shards Balance & Ledger** | `shardsBalance`, `pendingShardsBalance` on `/launcher/me`; `GET /api/v1/launcher/transactions` | Exposed via `maple_transactions` (`lib.rs:3133`) -> `useMapleAccount.loadTransactions` (`useMapleAccount.ts:184`). **No UI component currently renders Shards balance or transaction history.** |
| **Active Client Sessions** | `GET /api/v1/client/auth/sessions` | Rendered in `Accounts.tsx` with per-session revoke (`DELETE /api/v1/client/auth/sessions/:id`). |
| **Mod Dashboard & Social Data** | `-Dmaple.dashboard.url` (Mod standalone JSON), no Website endpoint for `SocialScreen`/`FriendsListMod` | `DashboardRepository.java` loads bundled empty `default-dashboard.json` unless `-Dmaple.dashboard.url` is set. `SocialData.friends()` has no backend producer. |

---

## 3. Actions

| Action | Trigger Location | Client-Side Flow | Backend Endpoint & Expected Behavior |
| --- | --- | --- | --- |
| **Sign in (PKCE Browser)** | `Accounts.tsx` | Opens browser with `S256` challenge & loopback `/callback`; exchanges code via `maple_begin_sign_in` / `maple_sign_in`. | `GET /auth/launcher-handoff` -> `POST /api/v1/client/auth/pkce/exchange` |
| **Sign in / Verify MC Ownership** | `Accounts.tsx` (`maple_sign_in_with_minecraft` / `maple_verify_minecraft`) | Uses volatile Rust `mc_token` (`AuthState`), posts to exchange endpoint, updates `MapleSession`, keyring, and bridge. | `POST /api/v1/client/auth/exchange` |
| **Sign Out** | `Accounts.tsx` (`maple_sign_out`) | Immediately clears keyring, Rust session, and IPC bridge, then revokes session server-side. | `POST /api/v1/client/auth/revoke` |
| **Equip / Unequip Badge** | `Accounts.tsx` (`maple_equip_badge`) | Sends `badgeId: string \| null`. Expects updated `snapshot`/`account` (or `{ equippedBadgeId, badge, badges }`). Pushes updated state to bridge (`modBootstrap` ETag invalidated). | `PATCH /api/v1/client/badges/equipped` |
| **Equip / Unequip Cosmetic** | `Skins.tsx` (`maple_equip_cosmetic`) | Sends `{ cosmeticId, equipped: boolean }`. Preserves prior metadata if backend returns partial items, pushes bridge update. | `PATCH /api/v1/client/cosmetics/equipped` |
| **Preview Cosmetic (3D / `.bbmodel`)** | `Skins.tsx:290-339`, `SkinModel.tsx` | **Launcher-side only**: fetches `cos.modelUrl` directly in browser `fetch(url)` (currently blocked by CSP — see §6.1) or renders `textureUrl`. Mod `WardrobeScreen.java` is **read-only** for vanilla/OptiFine capes and cannot trigger Maple equip/preview. | `GET /api/v1/client/cosmetics/:id/model` & `/textures/:index` or CDN URLs |
| **Refresh Player Data / Cosmetics** | `Accounts.tsx` (`maple_sync_account`) & `Skins.tsx` (`maple_refresh_cosmetics`) | `maple_sync_account` fetches `/launcher/me`; `maple_refresh_cosmetics` calls `POST /client/cosmetics/refresh` and updates `MapleAuthState` + bridge. | `GET /api/v1/launcher/me`, `POST /api/v1/client/cosmetics/refresh` |
| **Join Partner Server & Grant Participation** | `Servers.tsx:266-278` | Fires `reportPartnerParticipation(server.id || server.address)` (ignoring errors `.catch(() => {})`) when launching MC with `--quickPlayMultiplayer`. **In-game joins (`MapleBridgeClient.reportServer`) do NOT trigger this endpoint.** | `POST /api/v1/client/partners/participation` (**schema mismatch — see §6.2**) |
| **Update / Push Synced Settings** | `Accounts.tsx:437` (`maple_sync_settings`) | Pushes local `reduceMotion` and `performancePackChoice` when button clicked. Saving in `Settings.tsx` does **not** push or pull synced settings. | `PUT /api/v1/launcher/settings` |
| **Start Discord Account Link** | `Accounts.tsx` (`maple_start_discord_link`) | Requests OAuth URL from backend and opens in system browser (`tauri-plugin-shell`). Handles `409 Conflict` if Maple account setup is incomplete. | `GET /api/v1/launcher/auth/discord-link-url` |
| **List & Revoke Active Sessions** | `Accounts.tsx` (`maple_sessions`, `maple_revoke_session`) | Lists Launcher & Mod sessions; deleting `:id` revokes remotely and purges local Launcher or Mod token if affected. | `GET /api/v1/client/auth/sessions`, `DELETE /api/v1/client/auth/sessions/:id` |

---

## 4. Asset Delivery

### 4.1 Approved Hosts & URL Validation
- **API & Website Origin (`maple_auth.rs:51-56, 2085-2124`):** Strictly `https://` without userinfo, host in `mapleclient.net`, `api.mapleclient.net`, `staging.mapleclient.net`, `staging-api.mapleclient.net`, or `*.mapleclient.net`.
- **Cosmetic Asset Hosts:**
  - `ModBootstrapPayload` (`maple_auth.rs:1029-1031`) and `WireCosmeticsCatalogResponse` (`maple_auth.rs:2381`) accept `approvedCdnHosts: string[]` and `assetDelivery: { supportedModelFormats, approvedCdnHosts, assetBaseUrl, modelEndpointTemplate, textureEndpointTemplate, checksumHeader, versionQueryParam }`.
  - **Rust validation (`validate_cosmetic_asset_url`, `maple_auth.rs`):** Requires `https://`, no userinfo, host matches `mapleclient.net` / `*.mapleclient.net` / `ALLOWED_API_HOSTS` or `approvedCdnHosts` (exact host or subdomain of an approved host).
  - **Java validation (`MaplePlatformState.isApprovedAssetUrl`, called at `MapleBridgeClient.java:714` & `MapleCosmeticManager.java:184`):** Same strict `https://` + `mapleclient.net` / `*.mapleclient.net` / `approvedCdnHosts` rule (no arbitrary third-party domains).

### 4.2 `.bbmodel` & Texture Delivery, Checksums, Caching, and Caps
- **Model Format Gate:** Both `Skins.tsx` (`isBbModelCosmetic`) and `MapleCosmeticManager.isEligible3dCosmetic` (`MapleCosmeticManager.java:184`) require `modelFormat == "bbmodel"` for 3D Blockbench loading.
- **Size Caps (MISMATCHED across Rust vs. Java):**
  - Rust `fetch_verified_cosmetic_asset_err` (`maple_auth.rs:58`): `MAX_COSMETIC_ASSET_BYTES = 8 * 1024 * 1024` (**8 MiB**).
  - Java `MapleCosmeticManager` (`MapleCosmeticManager.java:97`): `MAX_COSMETIC_BYTES = 4 * 1024 * 1024` (**4 MiB**), and `MapleBridgeClient.java:752` checks against `MAX_COSMETIC_ASSET_BYTES` (**4 MiB**). Assets between 4 MiB and 8 MiB pass Rust but fail in Minecraft!
- **SHA-256 Verification:**
  - Expected hashes (`modelSha256`, `textureSha256`) must be 64-character hex (`is_valid_sha256_hex`, `maple_auth.rs:303`; `MaplePlatformState.normalizeSha256Hex`, `MapleBridgeClient.java:727`).
  - HTTP responses may include `X-Maple-Asset-Sha256` (`ASSET_CHECKSUM_HEADER`, `maple_auth.rs:66`, `MapleBridgeClient.java:756-764`); both Rust and Java compute SHA-256 of downloaded bytes and reject if mismatched against `X-Maple-Asset-Sha256` or descriptor SHA-256.
  - Java `MapleCosmeticManager` additionally validates PNG magic bytes (`NativeImage` decode) and `.bbmodel` JSON object structure (`BbModelParser`) before uploading `DynamicTexture` to GPU.
- **Caching & Retry Backoff:**
  - `GET /api/v1/client/mod/bootstrap` (`maple_auth.rs`): sends `If-None-Match`, handles `304 Not Modified`, stores `ETag` in `MapleSession.mod_bootstrap_etag` (reset on mutations like equip badge/cosmetic).
  - `MapleBridgeClient.fetchVerifiedAsset` (`MapleBridgeClient.java:734-780`): sends `If-None-Match`, handles `304`, caches bytes + SHA-256 + `ETag` in `ASSET_CACHE` (cleared on sign-out).
  - `MapleCosmeticManager`: persists verified assets on disk under `<gameDir>/maple/cache/cosmetics` (`MapleCosmeticManager.java:121`), verifying SHA-256 on disk reads before parsing/GPU upload. Failed fetches enter backoff (`30s` transient / `300s` permanent, `MapleCosmeticManager.java:98-99`).

### 4.3 Asset Delivery Gaps (React WebView & Legacy Mod Assets)
- **React WebView Preview Gap:**
  - Rust implements `fetch_verified_cosmetic_asset_err` (`maple_auth.rs:3539`), which sends `Bearer mpl_la_*` for Maple API hosts and omits auth headers for external CDNs, plus verifies SHA-256. **However, no `#[tauri::command]` exposes it to React.**
  - Instead, `Skins.tsx:310` uses raw browser `fetch(url)` (which sends no Bearer token and is blocked by `tauri.conf.json:27` `connect-src 'self' ipc: http://ipc.localhost`). Likewise `img-src` in `tauri.conf.json:27` blocks `mapleclient.net` and arbitrary `approvedCdnHosts` for `<img src={...}>` and `SkinModel.tsx` CSS `url(...)`.
- **Mod Unauthenticated Asset Requests:** `MapleBridgeClient.fetchVerifiedAsset` (`MapleBridgeClient.java:736-738`) sends plain unauthenticated `GET` requests (no `Bearer mpl_md_*` header). If `/api/v1/client/cosmetics/:id/model` or `/textures/:textureIndex` requires `Bearer mpl_md_*` (`BACKEND_SPEC.md:89-90`), direct Mod asset fetches will return `401` unless either assets are served from unauthenticated signed/public CDN URLs OR Java routes API asset downloads through the Rust loopback bridge.
- **Legacy Cirrus Asset URLs Still Present:** `fabric-mod/src/client/java/dev/mapleclient/client/asset/AssetManager.java:35-36` and `fabric-mod/src/main/resources/assets/maple_core/asset-manifest.json` still reference `https://raw.githubusercontent.com/tekaitu/Cirrus-Client/codex/cirrus-fabric-foundation/assets/cirrus-client/v1/...`.
- **Compile-Time Release & Core Manifest URLs (`updater.rs:19-20`, `maple_core.rs`):** Launcher self-update (`MAPLE_RELEASE_FEED_URL`) and Maple Core mod sync (`MAPLE_CORE_MANIFEST_URL`) are optional compile-time env vars (not hardcoded to `mapleclient.net`), falling back to GitHub Releases or disabled state.

---

## 5. Exact API Contract for EVERY Endpoint

### 5.1 Maple Website Backend Endpoints (`https://mapleclient.net`)

#### 1. `POST /api/v1/client/auth/exchange`
- **Auth:** None (validates official Minecraft Services token server-side)
- **Status:** `WORKING IN CODE` (Rust caller) | `NOT VERIFIED` (live server)
- **Callers:** `exchange_minecraft_session` (`src-tauri/src/maple_auth.rs:2628`) <- `maple_sign_in_with_minecraft` (`src-tauri/src/lib.rs:2852`), `maple_verify_minecraft` (`src-tauri/src/lib.rs:3077`)
- **Request JSON:**
```json
{
  "minecraftAccessToken": "<mc_services_token>",
  "deviceLabel": "Maple Launcher"
}
```
- **Expected Response JSON (`200 OK`, `AuthExchangeResponse`):**
```json
{
  "accessToken": "mpl_la_...",
  "refreshToken": "mpl_lr_...",
  "modToken": "mpl_md_... (optional)",
  "tokenType": "Bearer",
  "accessExpiresAtIso": "2026-12-13T14:00:00Z",
  "refreshExpiresAtIso": "2027-01-12T12:00:00Z",
  "expiresIn": 3600,
  "snapshot": { "...WireLauncherSnapshot (or `account`)..." }
}
```

#### 2. `GET /auth/launcher-handoff` *(Browser Navigation)*
- **Auth:** Browser session on `mapleclient.net`
- **Status:** `WORKING IN CODE` (Rust browser launch & loopback callback) | `NOT VERIFIED`
- **Callers:** `begin_pkce_browser_handoff_with_label` (`src-tauri/src/maple_auth.rs:2676`) <- `maple_begin_sign_in` (`src-tauri/src/lib.rs:2902`)
- **Query Params:** `redirect_uri=http://127.0.0.1:<port>/callback`, `code_challenge`, `code_challenge_method=S256`, `state`, `device_label` (max 80 chars)
- **Expected Redirect:** `http://127.0.0.1:<port>/callback?code=...&state=...` (or `?error=...&state=...`)

#### 3. `POST /api/v1/client/auth/pkce/exchange`
- **Auth:** None (PKCE `codeVerifier` proof)
- **Status:** `WORKING IN CODE` | `NOT VERIFIED`
- **Callers:** `exchange_pkce_code` (`src-tauri/src/maple_auth.rs:2817`) <- `maple_begin_sign_in` (`lib.rs:2902`), `maple_sign_in` (`lib.rs:2988`)
- **Request JSON:**
```json
{
  "code": "<auth_code>",
  "codeVerifier": "<pkce_verifier>",
  "redirectUri": "http://127.0.0.1:<port>/callback",
  "deviceLabel": "Maple Launcher"
}
```
- **Expected Response JSON (`200 OK`):** Same `AuthExchangeResponse` as `/api/v1/client/auth/exchange`.

#### 4. `POST /api/v1/client/auth/refresh`
- **Auth:** None (rotating single-use `refreshToken`)
- **Status:** `WORKING IN CODE` | `NOT VERIFIED`
- **Callers:** `refresh_session` (`maple_auth.rs:2850`), `execute_with_refresh` (`maple_auth.rs:3078`), `maple_restore_account` (`lib.rs:2818`)
- **Request JSON:** `{ "refreshToken": "mpl_lr_..." }`
- **Expected Response JSON (`200 OK`):** Same `AuthExchangeResponse` (rotated `refreshToken` + fresh `accessToken` + optional `snapshot`). On reuse detection, client explicitly inspects `401`/`403` error `code == "REFRESH_TOKEN_REUSE_DETECTED"` and wipes keyring.

#### 5. `POST /api/v1/client/auth/revoke`
- **Auth:** Optional `Bearer mpl_la_*` + `refreshToken` body
- **Status:** `WORKING IN CODE` | `NOT VERIFIED`
- **Callers:** `revoke_session` (`maple_auth.rs`) <- `maple_sign_out` (`src-tauri/src/lib.rs:3023`)
- **Request JSON:** `{ "refreshToken": "mpl_lr_... | null", "revokeAll": false }`
- **Expected Response:** `200 OK` / `204 No Content` (client clears local session & keyring prior to request completion).

#### 6. `GET /api/v1/client/auth/sessions`
- **Auth:** `Bearer mpl_la_*`
- **Status:** `WORKING IN CODE` | `NOT VERIFIED`
- **Callers:** `list_sessions_err` (`src-tauri/src/maple_auth.rs:3207`) <- `maple_sessions` (`src-tauri/src/lib.rs:3148`)
- **Expected Response JSON (`200 OK`, `SessionsListResponse`):**
```json
{
  "sessions": [
    {
      "id": "sess_...",
      "familyId": "fam_...",
      "tokenScope": "launcher",
      "deviceLabel": "Maple Launcher",
      "createdAtIso": "2026-12-13T12:00:00Z",
      "lastSeenAtIso": "2026-12-13T12:05:00Z",
      "accessExpiresAtIso": "2026-12-13T13:00:00Z",
      "refreshExpiresAtIso": "2027-01-12T12:00:00Z",
      "current": true
    }
  ]
}
```

#### 7. `DELETE /api/v1/client/auth/sessions/:id`
- **Auth:** `Bearer mpl_la_*`
- **Status:** `WORKING IN CODE` | `NOT VERIFIED`
- **Callers:** `revoke_session_by_id_with_state` (`src-tauri/src/maple_auth.rs:3272`) <- `maple_revoke_session` (`src-tauri/src/lib.rs:3162`)
- **Request Body:** None
- **Expected Response JSON (`200 OK` or `204`):** Optional JSON `{ "revokedCount": 1, "revokedCurrentSession": false, "revokedModSession": true }`.

#### 8. `POST /api/v1/client/auth/mod-token`
- **Auth:** `Bearer mpl_la_*`
- **Status:** `WORKING IN CODE` | `NOT VERIFIED`
- **Callers:** `mint_mod_token_err` (`src-tauri/src/maple_auth.rs:2924`), `renew_mod_token_for_bridge` (`maple_auth.rs:2971`), `ensure_mod_token_and_push` (`lib.rs:1703`)
- **Request JSON:** `{ "deviceLabel": "Maple Fabric Mod" }`
- **Expected Response JSON (`200 OK`, `MintedModToken`):**
```json
{
  "accessToken": "mpl_md_...",
  "tokenType": "Bearer",
  "scope": "mod",
  "scopes": ["mod:read"],
  "expiresInSec": 900,
  "accessExpiresAtIso": "2026-12-13T12:15:00Z"
}
```
*(Client strictly rejects `mpl_la_*`/`mpl_lr_*` prefixes or `"launcher"` scope.)*

#### 9. `GET /api/v1/client/mod/bootstrap`
- **Auth:** `Bearer mpl_md_*` (plus optional `If-None-Match: <etag>`)
- **Status:** `WORKING IN CODE` | `NOT VERIFIED`
- **Callers:** `fetch_mod_bootstrap_err` (`maple_auth.rs`) <- `bridge.rs` `/v1/session` handler
- **Expected Response (`200 OK` with `ETag`, or `304 Not Modified`):**
```json
{
  "minecraftUuid": "uuid",
  "username": "PlayerName",
  "mapleVerified": true,
  "tokenScope": "mod",
  "scopes": ["mod:read"],
  "maplePlus": true,
  "maplePlusPlanId": "maple_plus_monthly",
  "maplePlusExpiresAtIso": "2027-01-01T00:00:00Z",
  "rank": "regular",
  "role": "regular",
  "equippedBadgeId": "badge_id",
  "equippedBadge": { "...WireBadge Object..." },
  "badges": [ { "...WireBadge..." } ],
  "equippedCosmetics": [ { "...MapleCosmeticItem..." } ],
  "features": { "cosmetics3d": true },
  "approvedCdnHosts": ["cdn.mapleclient.net"],
  "assetDelivery": {
    "supportedModelFormats": ["bbmodel"],
    "approvedCdnHosts": ["cdn.mapleclient.net"],
    "assetBaseUrl": "https://cdn.mapleclient.net",
    "modelEndpointTemplate": "/api/v1/client/cosmetics/{id}/model",
    "textureEndpointTemplate": "/api/v1/client/cosmetics/{id}/textures/{textureIndex}",
    "checksumHeader": "X-Maple-Asset-Sha256",
    "versionQueryParam": "v"
  },
  "syncedAtIso": "2026-12-13T12:00:00Z"
}
```

#### 10. `POST /api/v1/client/mod/players/lookup`
- **Auth:** `Bearer mpl_md_*`
- **Status:** `WORKING IN CODE` | `NOT VERIFIED`
- **Callers:** `lookup_verified_players_err` (`src-tauri/src/maple_auth.rs:4085`) <- `bridge.rs:519` (`/v1/verified-players`)
- **Request JSON:** `{ "uuids": ["<uuid1>", "..."] }` (capped at 50 entries)
- **Expected Response JSON (`200 OK`, `VerifiedPlayersResponse`):**
```json
{
  "verifiedUuids": ["<uuid1>"],
  "players": {
    "<uuid_or_stripped_hex>": {
      "minecraftUuid": "<uuid1>",
      "username": "Player1",
      "mapleVerified": true,
      "maplePlusActive": true,
      "maplePlusPlanId": "maple_plus_monthly",
      "rank": "regular",
      "role": "regular",
      "equippedBadgeId": "partner_hypixel",
      "equippedBadge": { "...WireBadge..." },
      "badges": [ { "...WireBadge..." } ],
      "equippedCosmetics": [ { "...MapleCosmeticItem..." } ]
    }
  }
}
```

#### 11. `GET /api/v1/launcher/me`
- **Auth:** `Bearer mpl_la_*`
- **Status:** `WORKING IN CODE` | `NOT VERIFIED`
- **Callers:** `sync_account_err` (`src-tauri/src/maple_auth.rs:3196`) <- `maple_sync_account` (`src-tauri/src/lib.rs:3009`)
- **Expected Response JSON (`200 OK`, `SnapshotEnvelope` -> `{ snapshot }` or `{ account }` or flat `WireLauncherSnapshot`):**
```json
{
  "signedIn": true,
  "accountId": "usr_...",
  "username": "PlayerName",
  "minecraftUsername": "PlayerName",
  "minecraftUuid": "xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx",
  "skinUrl": "https://...",
  "skinVariant": "classic",
  "minecraftVerified": true,
  "verifiedBadge": true,
  "role": "regular",
  "equippedBadgeId": "partner_1",
  "badges": [
    {
      "id": "partner_1",
      "name": "Partner",
      "label": "Partner",
      "category": "partner",
      "colorHex": "#A855F7",
      "colorToken": "purple",
      "iconKey": "star",
      "iconUrl": "https://...",
      "partnerId": "srv_1",
      "priority": 60,
      "source": "partner_participation",
      "equipped": true,
      "expiresAtIso": null
    }
  ],
  "discord": { "linked": false, "discordId": null, "username": null, "linkedAt": null },
  "entitlement": { "maplePlus": false, "tier": "free", "planId": null, "expiresAt": null, "badge": "none" },
  "maplePlus": false,
  "maplePlusActive": false,
  "maplePlusPlanId": null,
  "maplePlusExpiresAtIso": null,
  "betaAccess": false,
  "shardsBalance": 0,
  "pendingShardsBalance": 0,
  "cosmetics": [ { "...MapleCosmeticItem (owned)..." } ],
  "catalogCosmetics": [ { "...MapleCosmeticItem (catalog; or alias `catalog`)..." } ],
  "syncedSettings": { "reduceMotion": false, "performancePackChoice": "performance", "updatedAt": "2026-12-13T12:00:00Z" },
  "syncedAt": "2026-12-13T12:00:00Z"
}
```
*(Cosmetic item fields: `id`, `cosmeticId?`, `kind`, `name`, `cosmeticName?`, `description?`, `previewUrl?`, `owned?`, `equipped`, `textureUrl?`, `modelFormat?`, `assetVersion?`, `modelUrl?`, `modelSha256?`, `textureSha256?`, `grantedAtIso?`.)*

#### 12. `GET /api/v1/launcher/auth/discord-link-url`
- **Auth:** `Bearer mpl_la_*`
- **Status:** `WORKING IN CODE` | `NOT VERIFIED`
- **Callers:** `start_discord_link_err` (`src-tauri/src/maple_auth.rs:3654`) <- `maple_start_discord_link` (`src-tauri/src/lib.rs:3120`)
- **Expected Response JSON (`200 OK`):** `{ "authorizeUrl": "https://..." }` (or `{ "url": "https://..." }`). On `409`, prompts user to finish Maple website onboarding.

#### 13. `GET /api/v1/launcher/transactions`
- **Auth:** `Bearer mpl_la_*`
- **Status:** `WORKING IN CODE` (backend client & Tauri hook wired; **UI missing**) | `NOT VERIFIED`
- **Callers:** `fetch_transactions_err` (`maple_auth.rs:3696`) <- `maple_transactions` (`lib.rs:3133`) <- `useMapleAccount.loadTransactions` (`src/hooks/useMapleAccount.ts:184`, unused by any JSX)
- **Expected Response JSON (`200 OK`):**
```json
{
  "transactions": [
    {
      "id": "tx_1",
      "amount": 100,
      "reason": "Reward",
      "createdAt": "2026-12-13T12:00:00Z",
      "entryType": "credit",
      "balanceAfter": 100,
      "referenceId": "ref_1"
    }
  ]
}
```

#### 14. `PATCH /api/v1/client/badges/equipped`
- **Auth:** `Bearer mpl_la_*`
- **Status:** `WORKING IN CODE` | `NOT VERIFIED`
- **Callers:** `equip_badge_err` (`src-tauri/src/maple_auth.rs:3834`) <- `maple_equip_badge` (`src-tauri/src/lib.rs:3212`)
- **Request JSON:** `{ "badgeId": "badge_id_or_null" }`
- **Expected Response JSON (`200 OK`):** `SnapshotEnvelope` (`{ snapshot }` / `{ account }` / flat) OR `{ "equippedBadgeId": "...", "badge": {...}, "badges": [...] }`.

#### 15. `GET /api/v1/client/badges/equipped`
- **Auth:** `Bearer mpl_la_*`
- **Status:** **`DOCUMENTED ONLY`** (`docs/BACKEND_SPEC.md:63`, zero callers in Rust/TS/Java)
- **Expected Response (per spec):** `{ "badgeId": "string | null", "badge": {...} }`.

#### 16. `GET /api/v1/client/cosmetics`
- **Auth:** `Bearer mpl_la_*` (+ optional `If-None-Match`)
- **Status:** **`MISSING` in Runtime Wiring** (`fetch_cosmetics_catalog_err` exists at `maple_auth.rs:3464` and is unit-tested, **never wired into `lib.rs` commands or `Skins.tsx`**) | `NOT VERIFIED`
- **Expected Response JSON (`200 OK`, `WireCosmeticsCatalogResponse`, or `304`):**
```json
{
  "assetDelivery": { "...AssetDeliveryDescriptor..." },
  "ownedCosmetics": [ { "...MapleCosmeticItem..." } ],
  "equippedCosmetics": [ { "...MapleCosmeticItem..." } ],
  "catalogCosmetics": [ { "...MapleCosmeticItem (alias `catalog`)..." } ]
}
```

#### 17. `GET /api/v1/client/cosmetics/:id/model` & `GET /api/v1/client/cosmetics/:id/textures/:textureIndex`
- **Auth:** Documented as `Bearer mpl_la_*` / `Bearer mpl_md_*` (`BACKEND_SPEC.md:89-90`)
- **Status:** **`DOCUMENTED ONLY` / `MISMATCHED`** — Client has no hardcoded calls to these paths; URLs must be supplied dynamically via `modelUrl`/`textureUrl`. However:
  1. React WebView (`Skins.tsx:310`) calls unauthenticated browser `fetch(url)` (blocked by CSP & missing token).
  2. Java (`MapleBridgeClient.fetchVerifiedAsset`, `MapleBridgeClient.java:736`) sends unauthenticated `GET` (missing `Bearer mpl_md_*`).
- **Expected Response:** `.bbmodel` JSON or PNG bytes (`<= 4 MiB` Java cap, `<= 8 MiB` Rust cap) with `ETag` and `X-Maple-Asset-Sha256` lowercase 64-hex header.

#### 18. `PATCH /api/v1/client/cosmetics/equipped`
- **Auth:** `Bearer mpl_la_*`
- **Status:** `WORKING IN CODE` | `NOT VERIFIED`
- **Callers:** `equip_cosmetic_err` (`maple_auth.rs:3736`) <- `maple_equip_cosmetic` (`lib.rs:3192`)
- **Request JSON:** `{ "cosmeticId": "cos_1", "equipped": true }`
- **Expected Response JSON (`200 OK`):** `SnapshotEnvelope` (`{ snapshot }`/`{ account }`) or `{ "cosmetics": [...], "equippedCosmetics": [...] }`.

#### 19. `POST /api/v1/client/cosmetics/refresh`
- **Auth:** `Bearer mpl_la_*`
- **Status:** `WORKING IN CODE` | `NOT VERIFIED`
- **Callers:** `refresh_cosmetics_err` (`maple_auth.rs:3710`) <- `maple_refresh_cosmetics` (`lib.rs:3179`)
- **Request Body:** `{}` (empty JSON object)
- **Expected Response JSON (`200 OK`):** `SnapshotEnvelope` or `{ "ownedCosmetics": [...], "cosmetics": [...] }`.

#### 20. `GET /api/v1/client/servers/partners`
- **Auth:** Optional `Bearer mpl_la_*`
- **Status:** `WORKING IN CODE` | `NOT VERIFIED`
- **Callers:** `fetch_partner_servers_err` (`maple_auth.rs:3996`) <- `fetch_partner_servers` (`lib.rs:3260`) <- `Servers.tsx`
- **Expected Response JSON (`200 OK`):** `{ "servers": [ ... ] }` or top-level array `[ ... ]`:
```json
{
  "servers": [
    {
      "id": "srv_1",
      "name": "Example Network",
      "address": "play.example.net",
      "description": "...",
      "logoUrl": "https://...",
      "bannerUrl": "https://...",
      "tags": ["PvP"],
      "websiteUrl": "https://...",
      "discordUrl": "https://...",
      "featured": true,
      "partnerTag": "Partner"
    }
  ]
}
```

#### 21. `POST /api/v1/client/partners/participation`
- **Auth:** `Bearer mpl_la_*`
- **Status:** **`MISMATCHED`** (Rust code disagrees with `BACKEND_SPEC.md:65` on both request & response) | `NOT VERIFIED`
- **Callers:** `report_partner_participation_err` (`src-tauri/src/maple_auth.rs:3898`) <- `maple_report_partner_participation` (`src-tauri/src/lib.rs:3233`) <- `Servers.tsx:272`
- **Actual Request JSON sent by Rust (`maple_auth.rs:3916`):** `{ "partnerIdOrAddress": "<id_or_address>" }` *(Spec wrote `{ partnerId, serverAddress?, joinedAtIso? }`)*
- **Actual Response JSON read by Rust (`maple_auth.rs:3919`):** `{ "snapshot": {...}, "account": {...} }` *(Spec wrote `{ granted, badge?, alreadyOwned?, message? }`)*

#### 22. `GET /api/v1/launcher/settings`
- **Auth:** `Bearer mpl_la_*`
- **Status:** **`MISSING` in Runtime Wiring** (`fetch_launcher_settings_err` exists at `maple_auth.rs:3524`, **never exposed in `lib.rs`**) | `NOT VERIFIED`
- **Expected Response JSON (`200 OK`):** `{ "settings": { "reduceMotion": false, "performancePackChoice": "performance", "updatedAt": "..." } }`.

#### 23. `PUT /api/v1/launcher/settings`
- **Auth:** `Bearer mpl_la_*`
- **Status:** `WORKING IN CODE` (manual trigger only from `Accounts.tsx:437`; not called on `Settings.tsx` save) | `NOT VERIFIED`
- **Callers:** `sync_remote_settings_err` (`maple_auth.rs:4052`) <- `maple_sync_settings` (`lib.rs:3248`)
- **Request JSON:** `{ "reduceMotion": true, "performancePackChoice": "performance" }`
- **Expected Response JSON (`200 OK`):** `{ "settings": { "reduceMotion": true, "performancePackChoice": "performance", "updatedAt": "..." } }` *(or `SnapshotEnvelope`)*.

---

### 5.2 Launcher <-> Fabric Mod Loopback IPC Bridge (`http://127.0.0.1:<port>`)

All routes require `Authorization: Bearer <MAPLE_BRIDGE_TOKEN>` (256-bit CSPRNG), exact loopback `Host`, and zero browser `Origin`/`Referer`/`OPTIONS` headers (`src-tauri/src/bridge.rs:418-483`).

1. **`GET /v1/session`** (`MapleBridgeClient.java` 20s poll):
   - Refreshes `GET /api/v1/client/mod/bootstrap` (`If-None-Match`), renews `mpl_md_*` on expiry, and returns `ModIdentityPayload` (`maple_auth.rs:1040`): `{ signedIn, accountId, username, minecraftUuid, verifiedPlayer, maplePlus, maplePlusExpiresAt, badge, role, rank, equippedBadge, badges, cosmetics, verifiedUuids, tokenScope, scopes, features, approvedCdnHosts, syncedAtIso }`. Returns fail-closed defaults on unsigned/error state.
2. **`POST /v1/verified-players`** (`MapleBridgeClient.java:562`):
   - Request: `{ "uuids": ["..."] }` (max 50).
   - Bridge merges verified local user + calls `POST /api/v1/client/mod/players/lookup`, returning `{ "verifiedUuids": [...], "players": { "<stripped_hex_uuid>": ModVerifiedPlayerInfo } }`.
3. **`POST /v1/server`** (`MapleBridgeClient.java:664`):
   - Request: `{ "serverAddress": "play.example.net" | null }`.
   - Updates Discord Rich Presence (`lib.rs:1842 update_active_server`) and returns `204 No Content`. Does **not** call Website backend.

---

## 6. Integration Problems

### 6.1 Critical Security & Asset-Loading Blockers
1. **Tauri WebView CSP Blocks Website/CDN Cosmetic Previews, Models, Badges, and Server Artwork (`src-tauri/tauri.conf.json:27`):**
   - Current CSP: `"default-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: https://cdn.modrinth.com https://*.forgecdn.net; connect-src 'self' ipc: http://ipc.localhost"`.
   - `Skins.tsx:310` executes browser `fetch(url)` directly against `cos.modelUrl`, which fails CSP `connect-src`, lacks `Authorization: Bearer mpl_la_*` if `/api/v1/client/cosmetics/:id/model` is auth-gated, and skips SHA-256 verification.
   - `Skins.tsx:1154`, `SkinModel.tsx:42,159,231`, `Servers.tsx:81,88`, and `MapleIdentityTag.tsx:54` load `<img src>` / CSS `url()` from `mapleclient.net` / `approvedCdnHosts`, which CSP `img-src` blocks.
   - Meanwhile, Rust's `fetch_verified_cosmetic_asset_err` (`maple_auth.rs:3539`) already handles authenticated + SHA-256-verified `.bbmodel`/texture fetching, **but has no `#[tauri::command]` wrapper in `lib.rs`**.
2. **Mod Cannot Fetch Auth-Gated `/api/v1/client/cosmetics/:id/model` or `/textures/:index`:**
   - `BACKEND_SPEC.md:89-90` specifies `Bearer mpl_la_*` / `mpl_md_*` on those routes, whereas `MapleBridgeClient.fetchVerifiedAsset` (`MapleBridgeClient.java:736`) sends unauthenticated `GET` requests (because `mpl_md_*` is strictly forbidden from leaving Rust). Unless CDN URLs are public/signed HTTPS on `approvedCdnHosts`, Mod 3D asset loads will fail `401`, or must be proxied via the Rust loopback bridge.

### 6.2 Request/Response & Data Model Mismatches
3. **`POST /api/v1/client/partners/participation` Contract Mismatch (`maple_auth.rs:3898-3932` vs `BACKEND_SPEC.md:65`):**
   - Docs specify request `{ partnerId, serverAddress?, joinedAtIso? }` and response `{ granted, badge?, alreadyOwned?, message? }`.
   - Rust actually sends `{ "partnerIdOrAddress": "..." }` and expects `{ snapshot?, account? }`, silently discarding `{ granted, badge, alreadyOwned, message }` if `snapshot`/`account` are omitted!
4. **Rank Color, Alias (`manager`), and Badge Category Divergence Across Spec / Rust / TS / Java:**
   - **`manager` alias conflict:** `BACKEND_SPEC.md:30` maps `manager` -> `head` (`#9333EA`), whereas `maple_auth.rs:1211`, `MapleRank.java:82`, `maplePlatform.ts:407`, and `MapleBadge.java:105` all map `manager` -> `admin` (`RED`).
   - **Hex Palette Mismatch:** `BACKEND_SPEC.md:25-36`, `MapleRank.java` + `maplePlatform.ts` leaf hexes, and `maple_auth.rs` `canonical_badge_entry` + `MapleBadge.Color` disagree on nearly every rank hex (e.g., `regular`: `#6366F1` spec vs `#DF4D0E` code; `admin`: `#DC2626` spec vs `#B70000`/`#EF4444` code; `production`: `#0D9488` spec vs `#5EF072`/`#22C55E` code; `booster`: `#A855F7` spec vs `#FF74DC` code).
   - **Badge Category Normalization Conflicts:**
     - `MapleBadge.java:247` rejects custom `category: "partner"` unless `partnerId != null`, whereas Rust (`maple_auth.rs:1617`) and TS (`maplePlatform.ts:458`) allow `partnerId: null`.
     - `MapleBadge.java:135` classifies `booster` as category `EARNED` (`isRankOnly() == false`, equippable post-name), while `maple_auth.rs:1489` sets `category: "partner"`, and `MapleRank.java:106` treats `booster` as a pre-name Rank.
     - `maple_auth.rs:1201` treats `"staff" | "role" | "subscription"` as rank-only (non-equippable), whereas `maplePlatform.ts:236` allows custom non-allowlist badges with `category: "subscription"`.
5. **Cosmetic Size Limit Mismatch (`8 MiB` vs `4 MiB`):**
   - Rust `MAX_COSMETIC_ASSET_BYTES` (`maple_auth.rs:58`) permits 8 MiB, while Java `MapleCosmeticManager` (`MapleCosmeticManager.java:97`) and `MapleBridgeClient` (`MapleBridgeClient.java:752`) reject anything over 4 MiB.
6. **`players/lookup` Map Key Format:**
   - Rust `lookup_verified_players_err` (`maple_auth.rs:4122`) normalizes keys to hyphenless lowercase 32-hex UUIDs before forwarding to Java. (`MapleBridgeClient.java:594-596` handles both via `pObj.minecraftUuid` fallback, which avoids breakage as long as `minecraftUuid` or the key is a valid UUID.)

### 6.3 Unwired Endpoints, Partial Flows, & Missing UI
7. **Cosmetics Catalog Endpoint Never Wired (`fetch_cosmetics_catalog_err`, `maple_auth.rs:3464`):**
   - No `#[tauri::command]` calls `fetch_cosmetics_catalog_err`. Consequently:
     - `Skins.tsx:245` Catalog tab relies solely on `/launcher/me` embedding `catalogCosmetics` (`catalog`).
     - `assetDelivery` on `GET /client/cosmetics` is never stored or forwarded by the Launcher snapshot.
8. **Settings Sync Is One-Way & Manual (`GET /api/v1/launcher/settings` Unwired):**
   - `fetch_launcher_settings_err` (`maple_auth.rs:3524`) is dead code in `lib.rs`.
   - `Settings.tsx` `save()` never calls `mapleSyncSettings()`, and `load_settings()` never applies `syncedSettings` from `/launcher/me`. Only clicking "Sync settings" in `Accounts.tsx:437` pushes `{ reduceMotion, performancePackChoice }`.
9. **Shards Balance & `GET /api/v1/launcher/transactions` Have Zero UI:**
   - `maple_transactions` (`lib.rs:3133`) and `useMapleAccount.loadTransactions` (`useMapleAccount.ts:184`) are implemented, and `MapleAccountSnapshot` holds `shardsBalance` / `pendingShardsBalance`, but zero UI pages display or invoke them.
10. **`GET /api/v1/client/badges/equipped` Is Documented Only:**
    - Client relies exclusively on `/launcher/me` and `PATCH /api/v1/client/badges/equipped`.

### 6.4 Fabric Mod Disconnections & Legacy Hardcoded URLs
11. **In-Game Server Joins Do Not Report Partner Participation:**
    - `Servers.tsx:272` fires `reportPartnerParticipation` (ignoring failures) on Launcher quick-play, whereas joining from inside Minecraft (`MapleBridgeClient.reportServer` -> `POST /v1/server` -> `lib.rs:1842 update_active_server`) only updates Discord Rich Presence.
12. **In-Game Cosmetics Button & Wardrobe Disconnected from Maple Cosmetics:**
    - `MapleTitleScreen.java:79` "Cosmetics" button opens vanilla `SkinCustomizationScreen` instead of `WardrobeScreen`.
    - `WardrobeScreen.java` only toggles Minecraft/OptiFine cape parts and has no equip/unequip/preview controls or bridge write path.
13. **Two Disconnected Partner/Store Systems & Missing Social Backend:**
    - `MapleTitleScreen` reads partner tiles & store promotions from `DashboardRepository` (`-Dmaple.dashboard.url`, defaulting to empty `default-dashboard.json`), completely ignoring `GET /api/v1/client/servers/partners`.
    - `SocialScreen.java` and `FriendsListMod.java` read `SocialData.friends()`, which has no Website backend endpoint or bridge route.
14. **Legacy Cirrus GitHub URLs & Unset Release Manifests:**
    - `AssetManager.java:35-36` and `fabric-mod/src/main/resources/assets/maple_core/asset-manifest.json` still point to `https://raw.githubusercontent.com/tekaitu/Cirrus-Client/codex/cirrus-fabric-foundation/assets/cirrus-client/v1/...`.
    - `MAPLE_RELEASE_FEED_URL` and `MAPLE_CORE_MANIFEST_URL` (`updater.rs:19-20`) are unset compile-time env vars rather than configured `mapleclient.net` feeds.

---

## 7. End Summary

### 7.1 Exact List of Website Endpoints Required by Maple-Client
**Core Auth & Mod Loop (10):**
1. `GET /auth/launcher-handoff` (Browser PKCE entry)
2. `POST /api/v1/client/auth/pkce/exchange`
3. `POST /api/v1/client/auth/exchange`
4. `POST /api/v1/client/auth/refresh`
5. `POST /api/v1/client/auth/revoke`
6. `GET /api/v1/client/auth/sessions`
7. `DELETE /api/v1/client/auth/sessions/:id`
8. `POST /api/v1/client/auth/mod-token`
9. `GET /api/v1/client/mod/bootstrap`
10. `POST /api/v1/client/mod/players/lookup`

**Player Account, Badges, Cosmetics, Servers, Settings & Economy (10 active/needed + 2 optional/unwired):**
11. `GET /api/v1/launcher/me`
12. `GET /api/v1/launcher/auth/discord-link-url`
13. `GET /api/v1/launcher/transactions`
14. `PATCH /api/v1/client/badges/equipped` *(+ optional `GET /api/v1/client/badges/equipped`)*
15. `GET /api/v1/client/cosmetics`
16. `PATCH /api/v1/client/cosmetics/equipped`
17. `POST /api/v1/client/cosmetics/refresh`
18. `GET /api/v1/client/servers/partners`
19. `POST /api/v1/client/partners/participation`
20. `PUT /api/v1/launcher/settings` *(+ optional `GET /api/v1/launcher/settings`)*
21. Cosmetic asset endpoints/CDN (`modelUrl` & `textureUrl` on `mapleclient.net` or `approvedCdnHosts`, e.g., `/api/v1/client/cosmetics/:id/model`, `/api/v1/client/cosmetics/:id/textures/:textureIndex`)

### 7.2 Minimum JSON Contracts Expected by the Client
- **Tokens:** `accessToken` (`mpl_la_*`), `refreshToken` (`mpl_lr_*`, rotating), `modToken` (`mpl_md_*`, 15m `mod:read`), `tokenType: "Bearer"`, ISO-8601 expiry timestamps (`accessExpiresAtIso`, `refreshExpiresAtIso`).
- **Identity & Ranks:** `accountId`, `username`, `minecraftUuid`, `minecraftVerified`, `rank` / `role`, `maplePlus` (+ `maplePlusPlanId`, `maplePlusExpiresAtIso`).
- **Badges:** `equippedBadgeId`, `equippedBadge`, `badges: [{ id, label|name, category, colorHex, colorToken, iconKey, iconUrl?, partnerId?, priority, source?, equipped, expiresAtIso? }]`.
- **Cosmetics:** `{ id, kind, name, description?, previewUrl?, owned?, equipped, modelFormat: "bbmodel", assetVersion?, modelUrl, modelSha256, textureUrl, textureSha256, grantedAtIso? }` plus `approvedCdnHosts` and `X-Maple-Asset-Sha256` / `ETag` headers on binary/JSON asset responses.
- **Partner Servers & Participation:** `/servers/partners` returning `{ servers: [{ id, name, address, description?, bannerUrl?, logoUrl?, tags?, featured?, partnerTag?, websiteUrl?, discordUrl? }] }`. *(Align `/partners/participation` schema immediately—see §7.3.)*

### 7.3 Top 5 Highest-Priority Integration Blockers
1. **CSP & Auth Gap Blocking Cosmetic Previews & Images (`tauri.conf.json:27`, `Skins.tsx:310`, `MapleBridgeClient.java:736`):** WebView CSP blocks `mapleclient.net`/CDN `img-src` and `connect-src` `fetch()`, `fetch_verified_cosmetic_asset_err` has no Tauri command for React, and Java sends unauthenticated GETs to `modelUrl`/`textureUrl`.
2. **`POST /api/v1/client/partners/participation` Request & Response Schema Mismatch (`maple_auth.rs:3916-3931` vs `BACKEND_SPEC.md:65`):** Rust sends `{ partnerIdOrAddress }` and reads `{ snapshot | account }`, while the spec specifies `{ partnerId, serverAddress?, joinedAtIso? }` -> `{ granted, badge?, alreadyOwned?, message? }`.
3. **Unwired `GET /api/v1/client/cosmetics` (`maple_auth.rs:3464`) & Size Cap Mismatch (`8 MiB` Rust vs `4 MiB` Java):** Catalog tab is starved unless `/launcher/me` embeds full `catalogCosmetics`, and assets between 4–8 MiB render in Launcher but fail in Minecraft.
4. **Authoritative Rank/Badge Hex, `manager`, and `booster`/`partner` Normalization Drift (`BACKEND_SPEC.md:25-36` vs Rust/TS/Java):** Color hexes, `manager` (`head` vs `admin`), `booster` category (`EARNED` vs `partner` vs rank), and `partnerId` requirement differ across layers.
5. **Mod UX & Participation Disconnections (`MapleTitleScreen.java:79`, `WardrobeScreen.java`, `DashboardRepository.java`, `AssetManager.java`):** Mod "Cosmetics" button opens vanilla screen, `WardrobeScreen` is read-only, in-game joins don't report partner participation, `DashboardRepository` ignores `servers/partners`, and `AssetManager.java` still references old Cirrus GitHub URLs.

### 7.4 Recommended Implementation & Fix Order
1. **Unify & Lock Shared Contracts First:** Align `POST /client/partners/participation` payload/response and Rank/Badge rules (`manager`, `booster`, hex palette, `partnerId` rules, 4 MiB asset cap) between `Maple-Website` and `Maple-Client` (`BACKEND_SPEC.md` <-> `maple_auth.rs` / `maplePlatform.ts` / `MapleRank.java` / `MapleBadge.java`).
2. **Stand Up Website Auth, Snapshot, Mod Bootstrap & Lookup Routes:** Implement and verify `/auth/*`, `/launcher/me`, `/mod/bootstrap`, `/mod/players/lookup`, and `/servers/partners` in `Maple-Website` Staging.
3. **Fix Asset Delivery End-to-End:** Configure public/signed CDN host in `approvedCdnHosts` (or proxy asset downloads through Rust for both React and the Java loopback bridge), update `tauri.conf.json` CSP `img-src`, and wire `fetch_verified_cosmetic_asset_err` + `GET /api/v1/client/cosmetics` Tauri commands.
4. **Wire Remaining Settings, Shards & Badge/Cosmetic Mutations:** Expose `GET /launcher/settings`, apply synced settings automatically, add Shards balance/transactions UI for `maple_transactions`, and verify `PATCH /badges/equipped` & `PATCH /cosmetics/equipped`.
5. **Connect Fabric Mod Screens & Retire Legacy Endpoints:** Point `MapleTitleScreen` Cosmetics to `WardrobeScreen`, add read/equip bridge actions or feed `MapleDashboard` from `servers/partners`, trigger partner participation on verified in-game server joins, and migrate `AssetManager.java` off legacy Cirrus GitHub URLs.

### 7.5 Endpoint & Feature Classification Matrix

| Area / Endpoint | Classification | Notes |
| --- | --- | --- |
| `POST /api/v1/client/auth/exchange` | `WORKING IN CODE` \| `NOT VERIFIED` | Wired in `maple_auth.rs:2628` & `lib.rs` |
| `GET /auth/launcher-handoff` + `POST /api/v1/client/auth/pkce/exchange` | `WORKING IN CODE` \| `NOT VERIFIED` | Wired in `maple_auth.rs:2676,2817` |
| `POST /api/v1/client/auth/refresh` | `WORKING IN CODE` \| `NOT VERIFIED` | Single-flight + reuse wipe implemented |
| `POST /api/v1/client/auth/revoke` | `WORKING IN CODE` \| `NOT VERIFIED` | Wired in `maple_sign_out` |
| `GET /api/v1/client/auth/sessions` & `DELETE .../sessions/:id` | `WORKING IN CODE` \| `NOT VERIFIED` | Wired in `Accounts.tsx` + `lib.rs` |
| `POST /api/v1/client/auth/mod-token` | `WORKING IN CODE` \| `NOT VERIFIED` | Wired with proactive 60s renewal & cooldown |
| `GET /api/v1/client/mod/bootstrap` | `WORKING IN CODE` \| `NOT VERIFIED` | `If-None-Match` / `304` + bridge `/v1/session` |
| `POST /api/v1/client/mod/players/lookup` | `WORKING IN CODE` \| `NOT VERIFIED` | Batched 50 UUIDs via bridge `/v1/verified-players` |
| `GET /api/v1/launcher/me` | `WORKING IN CODE` \| `NOT VERIFIED` | Wired in `maple_sync_account` |
| `GET /api/v1/launcher/auth/discord-link-url` | `WORKING IN CODE` \| `NOT VERIFIED` | Wired in `maple_start_discord_link` |
| `GET /api/v1/launcher/transactions` | `WORKING IN CODE` \| `MISSING` (UI) \| `NOT VERIFIED` | Command & hook exist; no UI renders it |
| `PATCH /api/v1/client/badges/equipped` | `WORKING IN CODE` \| `NOT VERIFIED` | Wired in `maple_equip_badge` & `Accounts.tsx` |
| `GET /api/v1/client/badges/equipped` | `DOCUMENTED ONLY` \| `NOT VERIFIED` | Spec only; no client HTTP caller |
| `GET /api/v1/client/cosmetics` | `MISSING` (Tauri wiring) \| `NOT VERIFIED` | `maple_auth.rs:3464` exists; unexposed in `lib.rs` |
| `GET /api/v1/client/cosmetics/:id/model` & `/textures/:index` | `DOCUMENTED ONLY` \| `MISMATCHED` \| `NOT VERIFIED` | Blocked by WebView CSP & Mod lacks auth header |
| `PATCH /api/v1/client/cosmetics/equipped` & `POST .../refresh` | `WORKING IN CODE` \| `NOT VERIFIED` | Wired in `Skins.tsx` & `lib.rs` |
| `GET /api/v1/client/servers/partners` | `WORKING IN CODE` \| `NOT VERIFIED` | Wired in Launcher `Servers.tsx`; unused in Mod |
| `POST /api/v1/client/partners/participation` | `MISMATCHED` \| `NOT VERIFIED` | Request & response fields differ vs `BACKEND_SPEC.md` |
| `GET /api/v1/launcher/settings` | `MISSING` (Tauri wiring) \| `NOT VERIFIED` | `maple_auth.rs:3524` exists; unexposed in `lib.rs` |
| `PUT /api/v1/launcher/settings` | `WORKING IN CODE` \| `NOT VERIFIED` | Manual button in `Accounts.tsx` only |
| Loopback IPC (`/v1/session`, `/v1/verified-players`, `/v1/server`) | `WORKING IN CODE` | Local Rust <-> Java contract complete |
| Rank & Badge Taxonomy (`manager`, `booster`, hexes, `partnerId`) | `MISMATCHED` | Diverges across `BACKEND_SPEC.md`, Rust, TS, and Java |
| Mod Social / Friends & Standalone Dashboard & Cirrus Asset URLs | `MISSING` / `MISMATCHED` | `SocialData` has no API; `AssetManager` uses Cirrus GitHub |
