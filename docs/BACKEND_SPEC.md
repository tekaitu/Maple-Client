# Maple Client — Backend API & Identity Specification (`mapleclient.net`)

This specification documents the authoritative backend API contract expected by `tekaitu/Maple-Client` (Rust Tauri launcher + Minecraft Fabric mod) from `tekaitu/Maple-Website` (`https://mapleclient.net/api/v1` or allowlisted staging via `MAPLE_API_BASE`).

---

## 1. Host & Security Boundaries

- **Default Base URL:** `https://mapleclient.net/api/v1`
- **Allowlisted Overrides (`MAPLE_API_BASE`):** Must be strict `https://`, zero userinfo, and host within `mapleclient.net`, `api.mapleclient.net`, `staging.mapleclient.net`, `staging-api.mapleclient.net`, or `*.mapleclient.net`.
- **Token Isolation:**
  - `mpl_la_*` (Launcher Access) and `mpl_lr_*` (Rotating Refresh) stay strictly in Rust (`maple_auth.rs`) and Windows Credential Manager (`mpl_lr_*` only).
  - `mpl_md_*` (15m `mod:read`) stays strictly in Rust (`maple_auth.rs` + `bridge.rs`) and is never exposed to React or Java.
  - Loopback IPC bridge (`127.0.0.1:0`) accepts only per-launch CSPRNG `MAPLE_BRIDGE_TOKEN` Bearer auth from Java (`MapleBridgeClient`).

---

## 2. Authoritative Ranks vs. Single-Equipped Badge

Ranks and Badges are **strictly separated** across Rust, TypeScript, and Java:

### 2.1 Ranks (Pre-Name Official Maple Role Leaf)
Every player renders a permanent, unequippable Maple Role Leaf **before** their name (`[Maple Role Leaf] PlayerName`), resolved strictly by backend-verified `rank` / `role` fields:

| Wire ID | Display Label | Color Hex | Staff Privileges | Notes |
| --- | --- | --- | --- | --- |
| `regular` | Regular User | `#6366F1` | No | Default fallback for all users |
| `admin` / `administrator` / `owner` | Administration | `#DC2626` | Yes | Authoritative backend allowlist only |
| `development` / `dev` / `developer` | Development | `#2563EB` | Yes | Authoritative backend allowlist only |
| `head` / `manager` / `lead` | Head | `#9333EA` | Yes | Authoritative backend allowlist only |
| `moderation` / `mod` / `moderator` | Moderation | `#16A34A` | Yes | Authoritative backend allowlist only |
| `production` / `prod` / `team` / `maple_team` | Production | `#0D9488` | Yes | Authoritative backend allowlist only |
| `creator` / `creator_partner` | Creator | `#F97316` | No | Verified creator account |
| `partner` / `server_partner` | Partner | `#EC4899` | No | Verified partner representative |
| `booster` / `nitro_booster` | Booster | `#A855F7` | No | Verified Discord server booster |
| `maple_plus` / `+maple` | +Maple | `#956D00` | **NEVER** | **Tebex subscription only — strictly forbidden from granting staff/admin permissions** |

### 2.2 Badges (Post-Name Optional Badge — Max 1 Equipped)
Users may own any number of Badges, and **at most ONE Badge may be equipped at a time**, rendered **after** the player name (`[Maple Role Leaf] PlayerName [0 or 1 Equipped Badge]`):
- **Allowed Badge Categories:** `partner`, `event`, `special`, `creator`, `community`, `earned`, `purchasable`
- **Rank-only entries** (`admin`, `development`, `head`, `moderation`, `production`, `regular`, `maple_plus`) must **not** appear as equippable post-name badges (`MapleBadge.isRankOnly()` rejects them).
- **Partner Badges:** Support optional HTTPS `iconUrl` and `partnerId`. Granting occurs exclusively server-side after partner participation verification.

---

## 3. Authoritative Endpoints

### 3.1 Authentication & Sessions
| Method & Path | Auth | Contract |
| --- | --- | --- |
| `POST /api/v1/client/auth/exchange` | None | `{ minecraftAccessToken, deviceLabel }` -> `{ accessToken, refreshToken, accessExpiresAtIso, refreshExpiresAtIso, tokenType, account, snapshot }` |
| `POST /api/v1/client/auth/pkce/exchange` | None | `{ code, codeVerifier, redirectUri, deviceLabel }` -> `{ accessToken, refreshToken, ..., account, snapshot }` |
| `POST /api/v1/client/auth/refresh` | None | `{ refreshToken }` -> rotates single-use `mpl_lr_*`; reuse triggers `401 REFRESH_TOKEN_REUSE_DETECTED` |
| `POST /api/v1/client/auth/revoke` | `Bearer mpl_la_*` or refresh | `{ refreshToken, revokeAll }` -> revokes session family |
| `GET /api/v1/client/auth/sessions` | `Bearer mpl_la_*` | Returns `{ sessions: [{ id, familyId, deviceLabel, tokenScope, createdAtIso, lastSeenAtIso, accessExpiresAtIso, refreshExpiresAtIso, current }] }` |
| `DELETE /api/v1/client/auth/sessions/:id` | `Bearer mpl_la_*` | Revokes specific Launcher or Mod session |
| `POST /api/v1/client/auth/mod-token` | `Bearer mpl_la_*` | `{ deviceLabel }` -> 15m `mpl_md_*` token (`scope: "mod"`, `scopes: ["mod:read"]`) |

### 3.2 Account Snapshot, Badges & Partner Participation
| Method & Path | Auth | Contract |
| --- | --- | --- |
| `GET /api/v1/launcher/me` | `Bearer mpl_la_*` | Authoritative `LauncherSnapshot`: `accountId`, `username`, `minecraftUsername`, `minecraftUuid`, `skinUrl`, `skinVariant`, `minecraftVerified`, `rank`, `role`, `equippedBadge`, `badges`, `discord`, `maplePlus`, `maplePlusPlanId`, `maplePlusExpiresAtIso`, `betaAccess`, `cosmetics`, `syncedSettings`, `syncedAt`. |
| `GET /api/v1/client/badges/equipped` | `Bearer mpl_la_*` | Returns `{ badgeId, badge }` (or `null` when none equipped). |
| `PATCH /api/v1/client/badges/equipped` | `Bearer mpl_la_*` | Body `{ badgeId: string \| null }`. Validates ownership & non-rank badge eligibility; persists single equipped badge and returns updated snapshot or `{ badgeId, badge, badges }`. |
| `POST /api/v1/client/partners/participation` | `Bearer mpl_la_*` | Body `{ partnerId, serverAddress?, joinedAtIso? }`. Client reports a join intent / session participation on a partner server; backend verifies server eligibility/rules and optionally grants a `partner` badge (`{ granted, badge?, alreadyOwned?, message? }`). Client **never** grants badges locally. |
| `GET /api/v1/launcher/auth/discord-link-url` | `Bearer mpl_la_*` | Returns `{ authorizeUrl }` / `{ url }`. |
| `GET /api/v1/launcher/settings` & `PUT /api/v1/launcher/settings` | `Bearer mpl_la_*` | Reads/writes `{ reduceMotion, performancePackChoice }`. |

### 3.3 Backend-Driven Partner Servers
| Method & Path | Auth | Contract |
| --- | --- | --- |
| `GET /api/v1/client/servers/partners` | Optional `Bearer mpl_la_*` | Returns `{ servers: [...] }` (or array). Each item: `{ id, name, address, description?, motd?, bannerUrl?, logoUrl?, tags?, partnerTag?, featured?, rewardBadgeId?, websiteUrl?, discordUrl? }`. |

The answer also holds `banners: [{ address, bannerUrl }]`: servers that are no partners but were given a banner in the panel. In the game, `servers` get the star, and both lists can bring a banner.

Validation enforced by Maple Client (`maple_auth.rs` + `servers.ts`):
- `address` must pass `valid_address` (valid hostname/port, zero scheme/whitespace).
- `bannerUrl`, `logoUrl`, `websiteUrl`, `discordUrl` must be valid `https://` URLs with zero userinfo (otherwise stripped).
- Launcher renders live server status (`ping_server` MC SLP) rather than trusting fake static player counts.

### 3.4 Mod Bootstrap & Multiplayer Identity Lookup
| Method & Path | Auth | Contract |
| --- | --- | --- |
| `GET /api/v1/client/mod/bootstrap` | `Bearer mpl_md_*` | Supports `ETag` / `If-None-Match` (`304`). Returns `{ minecraftUuid, username, mapleVerified, tokenScope, scopes, maplePlus, rank, role, equippedBadge, badges, equippedCosmetics, features, approvedCdnHosts, assetDelivery, syncedAtIso }`. |
| `POST /api/v1/client/mod/players/lookup` | `Bearer mpl_md_*` | Body `{ uuids }` (max 50 UUIDs) -> `{ verifiedUuids, players: { "<uuid>": { minecraftUuid, username, mapleVerified, maplePlusActive, maplePlusPlanId, rank, role, equippedBadge, badges, equippedCosmetics } } }`. |

### 3.5 Cosmetics Catalog & `.bbmodel` Asset Delivery
| Method & Path | Auth | Contract |
| --- | --- | --- |
| `GET /api/v1/client/cosmetics` | `Bearer mpl_la_*` | Returns full owned + unequipped catalog list `{ cosmetics: [...] }` (`id`, `name`, `category`, `rarity`, `owned`, `equipped`, `modelFormat`, `assetVersion`, `modelUrl`, `modelSha256`, `textureUrl`, `textureSha256`, `previewUrl`, `source`, `grantedAtIso`, `expiresAtIso`, `metadata`). |
| `GET /api/v1/client/cosmetics/:id/model` | `Bearer mpl_la_*` / `mpl_md_*` | Returns Blockbench `.bbmodel` JSON with `ETag`, `X-Maple-Asset-Sha256`, and `403 ASSET_OWNERSHIP_REQUIRED` for unowned restricted assets. |
| `GET /api/v1/client/cosmetics/:id/textures/:textureIndex` | `Bearer mpl_la_*` / `mpl_md_*` | Returns PNG texture bytes with `ETag` and `X-Maple-Asset-Sha256`. |
| `PATCH /api/v1/client/cosmetics/equipped` | `Bearer mpl_la_*` | Body `{ cosmeticId, equipped }` -> updates equipped state (validates ownership & expiration server-side). |
| `POST /api/v1/client/cosmetics/refresh` | `Bearer mpl_la_*` | Recomputes server-authoritative cosmetics/entitlements. |

#### `.bbmodel` Security & Integrity Requirements
- `modelFormat` must be `"bbmodel"`.
- `modelUrl` and `textureUrl` must be strict `https://` URLs targeting `mapleclient.net` or a domain explicitly listed in `approvedCdnHosts` returned by `/mod/bootstrap` or `/cosmetics`.
- `modelSha256` and `textureSha256` (lowercase 64-hex SHA-256) and `X-Maple-Asset-Sha256` headers are verified by both Rust/React previewers and Java `MapleBridgeClient.fetchVerifiedAsset` (4–8 MiB size cap).

---

## 4. Client Implementation vs. Backend Readiness Matrix

| Feature Area | Client Implementation (`Maple-Client`) | Website Backend (`Maple-Website`, external repo) |
| --- | --- | --- |
| Themes & Accent Sync | Complete (`classic`/`dark`/`colorful`/`light` + `MAPLE_THEME`/`MAPLE_ACCENT`) | N/A (local launcher + JVM launch sync) |
| Official Role Leaf Pre-Name Rendering | Complete (11 PNGs, `\uE000`–`\uE009`, nametags, Tab list, Launcher UI) | Authoritative `rank` / `role` fields on `/launcher/me`, `/mod/bootstrap`, `/mod/players/lookup` |
| Single Equipped Badge (`0..1` Post-Name) | Complete (`MapleIdentityTag`, `maple_equip_badge`, `MapleBadge`, nametags, Tab list) | `GET/PATCH /api/v1/client/badges/equipped` & `equippedBadge` payload fields |
| Partner Participation Reporting | Complete (`maple_report_partner_participation`, Join hook in `Servers.tsx`) | `POST /api/v1/client/partners/participation` server-side verification & badge grant |
| Cosmetics Catalog & Live 3D `.bbmodel` Preview | Complete (`Skins.tsx` Owned+Catalog tabs, Three.js `.bbmodel` viewer, `WardrobeScreen`, `MapleCosmeticManager`, `MapleCosmeticLayer`) | Catalog metadata, `.bbmodel` JSON & PNG CDN assets (`approvedCdnHosts`, `modelSha256`, `textureSha256`) |
| Partner Servers Feed | Complete (`fetch_partner_servers`, HTTPS validation, `Servers.tsx` UI) | `GET /api/v1/client/servers/partners` returning verified partner server entries |
