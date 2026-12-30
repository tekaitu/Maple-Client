# Maple Client — Cosmetics Rendering System Implementation Plan

**Repository:** `tekaitu/Maple-Client` (`src/`, `src-tauri/`, `fabric-mod/`)  
**Reference Audit:** `docs/CAPE_AND_COSMETIC_FORMAT_AUDIT.md`  
**Contract Reference:** `docs/BACKEND_SPEC.md`  
**Scope & Boundaries:** Implementation blueprint inside `Maple-Client` only. No `Maple-Website` source changes, no Partner Plugin work, no Maple Shards changes, and **no GIF support**.

**Later change, December 2026:** Maple-UI (`maple-ui-cosmetics`) now reads models and pictures for the game, instead of the Java classes named below. The launcher has a new renderer too, described in `docs/LAUNCHER_COSMETICS.md`; `SkinModel.tsx` and `src/core/bbmodel.ts` are gone, and animated capes, GIFs and keyframes play there.

---

## 1. Executive Summary & Architectural Goals

`Maple-Client` currently has a working 3D `.bbmodel` pipeline in Fabric (`MapleCosmeticManager` + `MapleCosmeticLayer` + `BbModelParser`), a CSS 3D previewer in the Launcher (`SkinModel.tsx` + `src/core/bbmodel.ts`), and verified URL/SHA-256 infrastructure in both Java and Rust (`maple_auth.rs`). However, critical gaps prevent full cosmetic and cape support:

1. **No standalone PNG or HD cape renderer in Minecraft** (`isEligible3dCosmetic` ignores any cosmetic without `modelFormat == "bbmodel"` and a `modelUrl`).
2. **No sprite-sheet animation support anywhere** (metadata is dropped across wire structs; Fabric uploads a single static frame; Launcher squashes vertical sprite strips into `64×32` bounds).
3. **Launcher preview diverges from Minecraft rendering** (confirmed X/Z Euler sign bug in `src/core/bbmodel.ts`, ignored per-face `0/90/180/270` UV rotations and mirrored UVs in `SkinModel.tsx`, single-cosmetic preview prop, Mojang cape hiding Maple cape previews, and unexposed Rust asset proxy blocked by `tauri.conf.json` CSP).
4. **No `.bbmodel` keyframe animation parser/evaluator** in either Java or TypeScript, and **size/validation mismatches** between Rust (`8 MiB`) and Fabric (`4 MiB`).

### Architectural Principles
- **Single Format Contract:** Launcher TypeScript (`src/core/`), Rust (`src-tauri/src/`), and Fabric Core (`fabric-mod/src/core/`, pure Java 8) enforce identical asset formats, byte/dimension limits, and animation metadata schemas.
- **Deterministic Dual Evaluators:** Geometry and animation evaluators in `src/core/` (TypeScript) and `fabric-mod/src/core/` (Java 8) follow identical mathematical definitions (coordinate spaces, Euler order, sprite UV windows, procedural sway/flap, and `.bbmodel` keyframe interpolation) without duplicating conflicting logic across UI/rendering layers.
- **Non-Blocking Minecraft Render Thread:** All network downloads, SHA-256 verification, disk cache reads/writes, `.bbmodel` JSON parsing, and PNG header/IHDR decoding run off-thread in `MapleCosmeticManager`'s worker pool. The render thread performs only fast `DynamicTexture` registration and $O(1)$ map lookups.
- **Security & Fail-Closed Delivery:** External asset fetches require `https://` URLs on `mapleclient.net` or `approvedCdnHosts`, `X-Maple-Asset-Sha256` + manifest SHA-256 verification, strict PNG magic/dimension checks, and Rust-proxied `data:` / JSON delivery so `tauri.conf.json`'s strict CSP (`img-src 'self' data: ...; connect-src 'self' ipc:`) never needs relaxation.
- **Backward Compatibility & Clean Lifecycle:** Existing static `.bbmodel` cosmetics continue rendering unchanged; metadata extensions are strictly optional (`null`/omitted = static). Equipping, swapping, unequipping, and signing out immediately evict unreferenced GPU textures (`DynamicTexture` release) and launcher object caches.

---

## 2. Official Asset Format Specifications

### 2.1 Static Capes (PNG Only)
- **Container & Encoding:** 8-bit/channel RGBA PNG (`\x89PNG\r\n\x1a\n`), preserving full translucency and cutout alpha (`alpha = 0`).
- **Allowed Resolutions:**
  - Standard: **`64 × 32`**
  - HD: **`128 × 64`** (2×) and **`256 × 128`** (4×)
  - Non-conforming aspect ratios (e.g., OptiFine `46 × 22`, square images without sprite metadata, or deformed sizes) **must be rejected** by validation for standalone capes.
- **UV Layout (Logical `64 × 32` Space, normalized `[u/64, v/32]`):**
  - Outer visible back face: `(1, 1)` size `10 × 16`
  - Inner torso-facing front face: `(12, 1)` size `10 × 16`
  - Left edge (`11, 1`, `1 × 16`), Right edge (`0, 1`, `1 × 16`), Top edge (`1, 0`, `10 × 1`), Bottom edge (`11, 0`, `10 × 1`)
  - Nearest-neighbor sampling (`image-rendering: pixelated` in CSS; `RenderTypes.entityTranslucent` + non-mipmapped `DynamicTexture` in Minecraft).

### 2.2 Animated Capes (PNG Sprite Sheets ONLY — No GIF)
- **Container & Validation:** Valid PNG (`\x89PNG\r\n\x1a\n`). **`GIF87a` / `GIF89a`, APNG, and WebP containers are explicitly rejected** at validation, asset proxy, and preview layers.
- **Cosmetic Metadata Schema (`metadata.animation` JSON object):**
  ```json
  {
    "animation": {
      "format": "sprite_sheet",
      "layout": "vertical",
      "frameWidth": 64,
      "frameHeight": 32,
      "frameCount": 8,
      "fps": 10,
      "playbackOrder": "forward",
      "frames": null,
      "loop": true
    }
  }
  ```
- **Field Rules & Invariants:**
  - `format`: Must equal `"sprite_sheet"` (case-insensitive). Missing `animation` object means static texture.
  - `layout`: `"vertical"` (frames stacked top-to-bottom) or `"horizontal"` (frames placed left-to-right).
  - `frameWidth`, `frameHeight`: Must match one of the official cape frame sizes: `(64, 32)`, `(128, 64)`, or `(256, 128)`.
  - `frameCount`: Integer `1..128`.
    - For `"vertical"`: `sheetWidth == frameWidth` and `sheetHeight == frameHeight * frameCount` (exact integer multiple, `sheetHeight <= 8192`, `sheetWidth * sheetHeight <= 8_388_608` pixels).
    - For `"horizontal"`: `sheetHeight == frameHeight` and `sheetWidth == frameWidth * frameCount` (`sheetWidth <= 8192`).
  - `fps` / `frameTimeMs`: `fps` clamped `1..60` (default `10`). If legacy `frameTimeMs` is supplied instead, convert `fps = clamp(1000 / frameTimeMs, 1, 60)`.
  - `playbackOrder`: `"forward"` (`0..N-1`), `"reverse"` (`N-1..0`), or `"ping_pong"` (`0..N-1..1` for `N > 2`).
  - `frames` (optional `number[]`): Explicit sequence of frame indices (length `1..512`, each `0 <= idx < frameCount`); overrides `playbackOrder` when present.
  - `loop`: Boolean (default `true`). When `false`, holds indefinitely on the final sequence frame after one pass (`t >= sequenceLength / fps`).
- **Rendering Rule:** Never squash the entire sprite sheet into `64 × 32`. Both renderers compute `(col, row)` for active sequence step `floor(elapsedSec * fps)` and crop only the `[frameWidth × frameHeight]` sub-rect inside the uploaded texture.

### 2.3 3D `.bbmodel` Cosmetics & Animations
- **Geometry & Limits (`maple-ui-cosmetics` in Maple-UI & `src/core/bbmodel.ts`):**
  - `MAX_ELEMENTS = 512`, `MAX_GROUPS = 128`, max nesting depth `24`, `MAX_RESOLUTION = 4096`, `MAX_EMBEDDED_PNG_BYTES = 2 MiB`.
  - Support both per-face `faces.{north,south,east,west,up,down}` (`uv`, `rotation`: `0/90/180/270`, `texture: null` disabled faces) and `box_uv: true` (`uv_offset`, `mirror_uv`).
  - **Coordinate & Rotation Alignment:** In Blockbench the player looks north, so `+X` (east) is the player's **right**, `+Y` up and `+Z` the back. It maps to:
    - Minecraft's player model, where `+X` is the player's left and Y points down: `(-X, 24 - Y, +Z)`. That is a turn. Flipping only Y draws a mirror image, which the game did until December 2026.
    - Launcher CSS 3D space: `[x, 16 - y, -z]`, CSS transform order `rotateZ(rz) rotateY(ry) rotateX(rx)` with angles `[+rotBb[0], -rotBb[1], -rotBb[2]]` (`diag(1, -1, -1)` reflection parity).
- **Textures on `.bbmodel`:** Verified external `textureUrl` PNG or embedded `data:image/png;base64,...` (`textures[0]`, expandable cleanly to per-face texture index if multiple textures exist in future packs). Optional `metadata.animation` applies uniform sprite-sheet UV scaling/offsetting to `.bbmodel` face UVs as well.
- **`.bbmodel` Keyframe Animations (`animations` array):**
  - Supports `name`, `loop` (`"loop" | "once" | "hold"`), `length` (seconds `> 0`, clamped `<= 120s`), and `animators` mapped by group UUID or normalized bone name.
  - Channels: `rotation` (degrees, converted cleanly per coordinate space), `position` (Blockbench `1/16` block units), and `scale` (positive scale multiplier clamped `[0.01, 4.0]`).
  - Keyframe `interpolation`: `"linear"`, `"step"`, and `"catmullrom"` (deterministic pure-math cubic spline; `"bezier"` gracefully degrades to `"catmullrom"`/`"linear"`). Non-numeric Molang string expressions are safely rejected/ignored (defaulting to `0` or `1` scale) with zero `eval`.
  - Procedural fallback: When no matching keyframe track targets a bone, `CAPE` sway, `WING` mirrored flap, and `PET` gentle bob execute identically in Minecraft and Launcher (and pause at $t = 0$ when `reduceMotion` is active).

---

## 3. Current vs. Target Capability Matrix

| Capability | Current State | Target State (End of Phase 8) |
| --- | --- | --- |
| Static `64×32` PNG Cape | Launcher CSS `Cape` works (CSP blocks CDN); Fabric ignores standalone PNG | Full parity: Fabric `MapleCapeLayer` + vanilla inertia & suppression; Launcher Rust proxy + CSS `Cape` |
| HD PNG Cape (`128×64`, `256×128`) | Launcher `2:1` scales; Fabric only inside `.bbmodel`; `4 MiB` vs `8 MiB` mismatch | Validated exact `64×32`, `128×64`, `256×128` RGBA PNGs across Rust, Java & TS (`8 MiB` unified cap) |
| Animated Cape (PNG Sprite Sheet) | Broken in Launcher (squashed), unsupported in Fabric; GIF leaks via Chromium | Strict PNG sprite sheets (`vertical`/`horizontal`, FPS, order, loop); single GPU texture + UV sliding; GIF blocked |
| `.bbmodel` Geometry & UVs | Fabric solid; Launcher has Z/X sign bug, ignores face `rotation` & UV mirror | Bit-accurate parity on cube/group rotations, `0/90/180/270` face rotation, `mirror_uv`, and multi-cosmetic stacking |
| `.bbmodel` Animations | Procedural `CAPE`/`WING`/`PET` in MC only; `"animations"` dropped everywhere | Shared deterministic keyframe + procedural evaluator in Java 8 `core` and TS `core` |
| Asset Delivery & Security | External URLs blocked in Tauri CSP; Rust lacks disk cache & proxy command | Rust `maple_fetch_verified_cosmetic_asset` + SHA-256 disk cache; synced `SpriteSheetSpec` metadata |

---

## 4. Eight-Phase Implementation Plan

---

### Phase 1: Static PNG Cape Rendering in Minecraft

#### Exact Files & Classes Involved
- **Modify:**
  - `fabric-mod/src/client/resources/maple_core.mixins.json`
  - `fabric-mod/src/core/java/dev/mapleclient/core/identity/MaplePlatformState.java`
  - `fabric-mod/src/client/java/dev/mapleclient/client/cosmetics/MapleCosmeticManager.java`
  - `fabric-mod/src/client/java/dev/mapleclient/client/cosmetics/MapleAvatarRenderStateAccess.java`
  - `fabric-mod/src/client/java/dev/mapleclient/client/mixin/AvatarRenderStateMixin.java`
  - `fabric-mod/src/client/java/dev/mapleclient/client/mixin/AvatarRendererMixin.java`
  - `fabric-mod/src/client/java/dev/mapleclient/client/WardrobeScreen.java`
- **Add:**
  - `fabric-mod/src/client/java/dev/mapleclient/client/cosmetics/MapleCapeLayer.java`
  - `fabric-mod/src/client/java/dev/mapleclient/client/mixin/CapeLayerMixin.java`

#### Current vs. Missing Behavior
- **Current:** `MapleCosmeticManager.isEligible3dCosmetic` (`MapleCosmeticManager.java:319-328`) requires `modelFormat == "bbmodel"` and a valid `modelUrl`. `maple_core.mixins.json` has zero mixins targeting `CapeLayer`, so standalone PNG capes (`kind: "cape"` / `"cloaks"` with `textureUrl` and no `modelUrl`) never download, upload, or render. `WardrobeScreen.drawCapeThumb` (`WardrobeScreen.java:258-274`) shows only Mojang/OptiFine capes.
- **Missing:** Dedicated standalone PNG cape eligibility, download/GPU upload, `AvatarRenderState` cape field extraction, dedicated `MapleCapeLayer` rendering with natural Minecraft cloak physics, and vanilla `CapeLayer` suppression when a Maple cape is active.

#### Proposed Changes
1. **Eligibility & Resolution (`MapleCosmeticManager`):**
   - Split eligibility checks into `isEligible3dCosmetic(...)` (existing `.bbmodel`) and `isEligibleCapeCosmetic(Cosmetic, List<String>)` (`matchesCategory("capes")` + valid `textureUrl` + empty/null `modelUrl` OR explicit `"png"` `modelFormat`).
   - Add `ResolvedCape(String id, String name, Identifier textureId, int width, int height, SpriteSheetSpec animationSpec)` resolved alongside 3D cosmetics via the existing async thread pool and SHA-256 disk cache (`maple/cache/cosmetics`).
   - Expose `capeForPlayer(UUID)` and `isCosmeticReady(Cosmetic, List<String>)` (marking ready once uploaded, removing misleading `"Pending"` chip in `WardrobeScreen`).
2. **Render-State Extraction (`MapleAvatarRenderStateAccess`, `AvatarRenderStateMixin`, `AvatarRendererMixin`):**
   - Add `maple$getCape()` / `maple$setCape(MapleCosmeticManager.ResolvedCape)` to `AvatarRenderState` via `MapleAvatarRenderStateAccess` and `AvatarRenderStateMixin`.
   - Populate `access.maple$setCape(MapleCosmeticManager.capeForPlayer(uuid))` in `AvatarRendererMixin.maple$extractCosmeticState`.
3. **In-Game Rendering (`MapleCapeLayer` + `CapeLayerMixin`):**
   - Register `MapleCapeLayer` on both classic and slim `AvatarRenderer` instances right alongside `MapleCosmeticLayer` in `AvatarRendererMixin.<init>`.
   - In `MapleCapeLayer.submit(...)`:
     - Return early if `state.isInvisible`, `cape == null`, or chest equipment is Elytra (`!state.chestEquipment.isEmpty()` check matching vanilla `CapeLayer`'s Elytra suppression; offset `+1.0f / 16.0f` Z when a chestplate is equipped, matching vanilla armor cape clearance).
     - Anchor to `parentModel.body.translateAndRotate(poseStack)` at shoulder pivot `(0, 0, 2/16f)`, apply vanilla `AvatarRenderState` cloak motion (`capeFlap`, `capeLean`, `capeLean2` + crouch pitch/offset) so the cape lags, flares on falls, twists with yaw turns, and sits flush against the back without clipping.
     - Emit a crisp `10 × 16 × 1` 6-face textured box (`VertexConsumer` + `RenderTypes.entityTranslucent(cape.textureId())`) with Mojang `64×32` UVs `(front 12,1; back 1,1; right 0,1; left 11,1; top 1,0; bottom 11,0)`.
   - In `CapeLayerMixin`: inject `@At("HEAD")` into `CapeLayer.submit(...)` (`cancellable = true, require = 0`); if `state instanceof MapleAvatarRenderStateAccess access && access.maple$getCape() != null`, `ci.cancel()` so Mojang's `CapeLayer` never overlaps or z-fights with an equipped Maple cape.

#### Required Asset Formats & Metadata
- Accepts `64 × 32` RGBA PNG (`textureUrl` + optional `textureSha256`) with `kind` in `{"cape", "capes", "cloak", "cloaks"}` and `modelUrl == null`.
- Existing `.bbmodel` capes (`modelFormat == "bbmodel"` + `modelUrl != null`) remain routed through `MapleCosmeticLayer` unless superseded by a standalone PNG cape slot rule (max 1 active cape slot).

#### Compatibility Risks
- **Minecraft 1.21.11 Field / Method Descriptors:** `CapeLayer.submit(...)` and `AvatarRenderState` cloak fields (`capeFlap`, `capeLean`, `capeLean2`, `chestEquipment`) must compile cleanly against 1.21.11 Mojang mappings in CI (`require = 0` prevents launch crash if stripped, but `CapeLayerMixin` unit/GameTest assertion via `hasHook` must verify injection succeeded).
- **Double Cape / Elytra Clash:** If a player equips both a Mojang cape and a Maple `.bbmodel` cape, also check `cosmetics` for `BoneAnchor.CAPE` in `CapeLayerMixin` so Mojang's cape suppresses cleanly for `.bbmodel` capes too.

#### Tests Needed
- `MapleCosmeticManagerTest`: verify standalone `64×32` PNG cape downloads asynchronously, verifies SHA-256, uploads `DynamicTexture`, returns via `capeForPlayer(uuid)`, and releases texture on unequip / sign-out.
- `MapleScreenshotTest`: verify `MapleCapeLayer` attaches to classic & slim `AvatarRenderer`s, `CapeLayerMixin` cancels Mojang cape overlap when Maple cape is equipped, and renders back-view + side-view screenshots cleanly.

#### Dependencies
- **None** (foundational Minecraft rendering phase; prerequisite for Phases 2, 3, and 8).

---

### Phase 2: Standard (`64×32`) and HD (`128×64`, `256×128`) Cape Resolution Support

#### Exact Files & Classes Involved
- **Modify:**
  - `fabric-mod/src/core/java/dev/mapleclient/core/cosmetics/BbModelParser.java`
  - `fabric-mod/src/client/java/dev/mapleclient/client/bridge/MapleBridgeClient.java`
  - `fabric-mod/src/client/java/dev/mapleclient/client/cosmetics/MapleCosmeticManager.java`
  - `src-tauri/src/maple_auth.rs`
  - `src/core/maplePlatform.ts`
  - `src/components/SkinModel.tsx`
- **Add:**
  - `fabric-mod/src/core/java/dev/mapleclient/core/cosmetics/CapeTextureValidator.java` (pure Java 8)
  - `src/core/capeFormat.ts`

#### Current vs. Missing Behavior
- **Current:** `src-tauri/src/maple_auth.rs:58` sets `MAX_COSMETIC_ASSET_BYTES = 8 * 1024 * 1024`, whereas `MapleBridgeClient.java` and `MapleCosmeticManager.java:97` cap at `4 * 1024 * 1024` (`4 MiB`). Java checks only PNG 8-byte magic (`BbModelParser.hasPngSignature`), not PNG `IHDR` dimensions or color/bit-depth safety prior to `NativeImage.read`. Launcher `SkinModel.Cape` (`SkinModel.tsx:160`) scales any `2:1` image without rejecting invalid dimensions (`46×22`).
- **Missing:** Shared exact PNG header dimension inspection (`64×32`, `128×64`, `256×128` for static capes), harmonized byte limits across Rust & Java, decompression-bomb pixel guards, and non-mipmapped crisp `DynamicTexture` upload settings check.

#### Proposed Changes
1. **Shared PNG IHDR & Dimension Guard (`CapeTextureValidator.java`, `maple_auth.rs`, `src/core/capeFormat.ts`):**
   - Inspect PNG magic (`\x89PNG\r\n\x1a\n`) + `IHDR` chunk (`bytes[12..16] == "IHDR"`) for width `w`, height `h`, bit depth `<= 16`, and valid PNG color types (`0, 2, 3, 4, 6`) **before** full decompression / GPU upload.
   - For static capes (`animation == null`): allow **only** `(64, 32)`, `(128, 64)`, or `(256, 128)`. Reject non-conforming sizes cleanly with a human-readable validation failure (`FAILED` cache in `MapleCosmeticManager`, error notice in Launcher).
   - For `.bbmodel` external/embedded PNGs: keep existing `1..4096` bounds with total decoded pixel cap `<= 8_388_608` pixels (`8 MP`) to prevent memory exhaustion on malformed PNGs.
2. **Harmonize Download Caps:**
   - Standardize external verified cosmetic download cap to **`8 MiB`** (`8 * 1024 * 1024`) in `MapleBridgeClient.java`, `MapleCosmeticManager.java`, and `src-tauri/src/maple_auth.rs`, keeping `MAX_EMBEDDED_PNG_BYTES = 2 MiB` inside `.bbmodel` JSON.
3. **UV Preservation & Crisp Filtering:**
   - In `MapleCapeLayer` (Phase 1): all UV coordinates are normalized floats relative to logical `64 × 32` (`u / 64f`, `v / 32f`), so `128×64` and `256×128` render automatically at 2×/4× texel density with identical proportions and zero UV drift.
   - Verify `NativeImage.read` + `DynamicTexture` in `MapleCosmeticManager` keeps nearest-neighbor min/mag filtering (explicitly disabling mipmap blur if `TextureManager` or `DynamicTexture` enables linear filtering on non-mipmapped textures) and full 8-bit RGBA alpha via `RenderTypes.entityTranslucent`.
   - Document `box_uv: true` warning/rule for `.bbmodel`: creators targeting HD textures on `.bbmodel` assets must use explicit per-face `uv` rects (preferred) or virtual `resolution: {64, 32}`.

#### Required Asset Formats & Metadata
- Official resolutions: `64×32`, `128×64`, `256×128` PNG (RGBA, transparent cutout & semi-transparent alpha supported).

#### Compatibility Risks
- Passing a high-res texture larger than OpenGL `GL_MAX_TEXTURE_SIZE` on old GPUs (unlikely for `256×128`, relevant for Phase 3 sprite sheets -> guarded by `4096px`/`8192px` max dimension check).
- Palette/indexed PNGs (`color_type == 3`) or 16-bit PNGs: verify `NativeImage.read` and browser `<img>`/CSS decode cleanly; prefer standard 8-bit RGBA (`color_type == 6`).

#### Tests Needed
- `CapeTextureValidatorTest` (Java 8 JUnit): accepts `64×32`, `128×64`, `256×128`; rejects `64×64` static, `46×22`, truncated headers, `GIF89a`, and `> 8 MP` headers.
- `MapleCosmeticManagerTest`: verify `128×64` and `256×128` PNG upload with intact alpha channel and `4 MiB..8 MiB` payload acceptance.
- `tests/skinCape.test.tsx`: verify HD `256×128` cape UV coordinates & `capeFormat` validation rules.

#### Dependencies
- Depends on **Phase 1** (`MapleCapeLayer`); prerequisite for **Phase 3** (sprite sheet frame sizes reuse `64×32` / `128×64` / `256×128` validation).

---

### Phase 3: Sprite Sheet Animation Format and Rendering

#### Exact Files & Classes Involved
- **Add:**
  - `fabric-mod/src/core/java/dev/mapleclient/core/cosmetics/SpriteSheetSpec.java` (pure Java 8)
  - `src/core/cosmeticsAnimation.ts`
- **Modify:**
  - `src/api/types.ts`
  - `src/core/maplePlatform.ts`
  - `src/components/SkinModel.tsx`
  - `src/pages/Skins.tsx`
  - `src-tauri/src/maple_auth.rs`
  - `src-tauri/src/bridge.rs`
  - `fabric-mod/src/core/java/dev/mapleclient/core/identity/MaplePlatformState.java`
  - `fabric-mod/src/client/java/dev/mapleclient/client/bridge/MapleBridgeClient.java`
  - `fabric-mod/src/client/java/dev/mapleclient/client/cosmetics/MapleCosmeticManager.java`
  - `fabric-mod/src/client/java/dev/mapleclient/client/cosmetics/MapleCapeLayer.java`
  - `fabric-mod/src/client/java/dev/mapleclient/client/cosmetics/MapleCosmeticLayer.java`

#### Current vs. Missing Behavior
- **Current:** `metadata` field described in `docs/BACKEND_SPEC.md:88` is ignored/dropped in `src-tauri/src/maple_auth.rs`, `src/api/types.ts`, `MapleBridgeClient.java`, and `MaplePlatformState.java`. Fabric uploads a single `DynamicTexture` and uses static `[0..1]` UVs. Launcher `SkinModel.Cape` hardcodes `backgroundSize: ${64*s}px ${32*s}px` (`SkinModel.tsx:160`), squashing vertical sprite strips into a single cape box, while `Skins.tsx` does not reject `.gif` cape URLs.
- **Missing:** Full end-to-end wire propagation of `metadata.animation`, strict sprite-sheet geometry/PNG verification, deterministic frame stepping in Java Core & TypeScript, GPU atlas-offset rendering in Minecraft (zero per-frame texture re-uploads), and CSS sprite-sheet stepping in Launcher.

#### Proposed Changes
1. **Wire Contract Propagation (Backward-Compatible):**
   - Add optional `animation: MapleCosmeticAnimationMetadata | null` (parsed from `metadata.animation` or top-level `animation` if provided) on:
     - Rust: `MapleCosmeticItem` (`#[serde(default)] pub metadata: Option<serde_json::Value>` + normalized typed `pub animation: Option<SpriteSheetAnimation>`), propagated through `bridge.rs` (`/v1/session` and `/v1/verified-players`).
     - TypeScript: `MapleCosmeticAnimation` on `MapleCosmeticItem` (`src/api/types.ts`).
     - Java: `SpriteSheetSpec` field on `MapleBridgeClient.EquippedCosmetic` and `MaplePlatformState.Cosmetic` (with backward-compatible constructors kept intact).
2. **Shared Deterministic Frame Math (`SpriteSheetSpec.java` & `src/core/cosmeticsAnimation.ts`):**
   - Validate `layout` (`vertical` | `horizontal`), `frameWidth`/`frameHeight` (`64×32`, `128×64`, `256×128`), `frameCount` (`1..128`), `fps` (`1..60`), `playbackOrder` (`forward` | `reverse` | `ping_pong`), optional `frames[]`, and `loop`.
   - Validate decoded PNG IHDR matches exact sheet dimensions (`vertical`: `w == frameWidth && h == frameHeight * frameCount`; `horizontal`: `h == frameHeight && w == frameWidth * frameCount`). Enforce `w <= 8192 && h <= 8192` (`<= 8_388_608` pixels).
   - Provide `uvWindowForElapsedMs(long elapsedMs)` -> `[uOffset, vOffset, uScale, vScale]`:
     - Example (`vertical`, 4 frames, active frame index `f`): `uOffset = 0`, `uScale = 1`, `vOffset = f / 4.0`, `vScale = 1 / 4.0`.
     - Example (`horizontal`, 4 frames, active frame index `f`): `uOffset = f / 4.0`, `uScale = 1 / 4.0`, `vOffset = 0`, `vScale = 1`.
3. **Minecraft Single-Texture UV-Window Rendering (`MapleCapeLayer` & `MapleCosmeticLayer`):**
   - Upload the verified sprite sheet PNG **once** into GPU memory (`DynamicTexture`).
   - Compute `elapsedMs = (long) (state.ageInTicks * 50.0f)` (or synchronized `System.currentTimeMillis() - epoch` smoothed by frame). Map face UVs via `u = uOffset + normU * uScale`, `v = vOffset + normV * vScale`. Zero per-frame texture uploads or allocations!
   - Also apply the same optional `SpriteSheetSpec` UV scaling inside `MapleCosmeticLayer` if a `.bbmodel` cosmetic supplies `metadata.animation`.
4. **Launcher Preview Sprite-Sheet Stepping (`SkinModel.tsx`, `Skins.tsx`):**
   - Reject `.gif` URLs and non-PNG data URIs in `Skins.tsx` and `src/core/capeFormat.ts`.
   - Update `SkinModel.Cape` to accept `animation?: SpriteSheetSpec | null` + `reduceMotion?: boolean`:
     - Compute `(cols, rows)` from `layout` & `frameCount`.
     - Step active frame index using a single lightweight `requestAnimationFrame` / interval timer at `1000 / fps` ms (locked to frame `0` when `reduceMotion` is true).
     - Set `backgroundSize: ${cols * 64 * s}px ${rows * 32 * s}px` and `backgroundPosition: -${(col * 64 + face.u) * s}px -${(row * 32 + face.v) * s}px`.

#### Required Asset Formats & Metadata
- PNG sprite sheet (`vertical` or `horizontal`) + `metadata.animation` (`format: "sprite_sheet"`, `layout`, `frameWidth`, `frameHeight`, `frameCount`, `fps`, `playbackOrder`/`frames`, `loop`). Zero GIFs.

#### Compatibility Risks
- **GPU `GL_MAX_TEXTURE_SIZE` Limits:** Very tall HD sprite sheets (e.g., `256×128` × 64 frames = `8192px` tall) exceed `4096px` on legacy OpenGL ES/older integrated GPUs. Mitigation: recommend horizontal `16×N` or <= `4096px` vertical strips (`32` frames at `256×128` = `4096px`), and clamp max sheet dimension to `min(8192, glMaxTextureSize)` on upload (or pack oversized vertical sheets into an even grid atlas during upload in `MapleCosmeticManager`).
- **Existing Static Capes:** Missing `metadata.animation` cleanly defaults `animationSpec` to `null` (1×1 frame, zero change).

#### Tests Needed
- `SpriteSheetSpecTest` (Java 8 JUnit) & `tests/cosmeticsAnimation.test.ts` (Vitest): verify vertical, horizontal, `reverse`, `ping_pong`, custom `frames[]`, `loop: false` clamping, FPS bounds, and mismatched PNG dimension rejection; assert Java & TS produce **bit-identical** frame indices and UV windows across timestamps.
- `tests/skinCape.test.tsx`: render 4-frame vertical & horizontal sprite sheets and verify `backgroundSize` (`64*s x 256*s` / `256*s x 32*s`) and stepped `backgroundPosition` without squashing.
- `MapleScreenshotTest`: render animated sprite-sheet cape in-world at tick $0$ and tick $N$ (`elapsedMs` shift), capturing comparative screenshots.

#### Dependencies
- Depends on **Phase 1** & **Phase 2** (cape renderer + HD frame validation) and **Phase 7** (propagating `metadata.animation` across Rust Tauri command & bridge).

---

### Phase 4: `.bbmodel` Rendering Corrections

#### Exact Files & Classes Involved
- **Modify:**
  - `src/core/bbmodel.ts`
  - `src/components/SkinModel.tsx`
  - `fabric-mod/src/core/java/dev/mapleclient/core/cosmetics/BbModel.java`
  - `fabric-mod/src/core/java/dev/mapleclient/core/cosmetics/BbModelParser.java`
  - `fabric-mod/src/client/java/dev/mapleclient/client/cosmetics/MapleCosmeticLayer.java`

#### Current vs. Missing Behavior
- **Current Bugs Identified in Audit (`docs/CAPE_AND_COSMETIC_FORMAT_AUDIT.md:99-101`):**
  1. `src/core/bbmodel.ts:196, 278` negates X and Y rotations instead of Y and Z (`rotDeg: [-rotBb[0], -rotBb[1], rotBb[2]]`), yielding a **`0.469` rotation matrix error** vs CSS 3D reflection `diag(1, -1, -1)` and tilting cubes/groups opposite to Minecraft (`MapleCosmeticLayer.java:238-241`).
  2. `SkinModel.tsx:221-252` (`BbCubeView`) completely ignores `BbFaceRect.rotation` (`0/90/180/270` degrees).
  3. `SkinModel.tsx:223-226` collapses mirrored UVs (`u > u2` or `v > v2`, including `mirror_uv: true` in `box_uv` mode) via `Math.min` / `Math.max`.
  4. Container root groups (`cubes: []`, `rotDeg: [0,0,0]`) work in MC (`MapleCosmeticLayer.java:90`), while `BbGroupView` (`SkinModel.tsx:329`) only filters `activeLimb === limbFilter` on leaf cubes, which needs verification when a parent group has a rotation and child groups target different limbs.
- **Missing:** Correct CSS Euler mapping, rotated & mirrored face UV rendering in `BbCubeView`, and full 6-face parity verification between `BbModel.Cube.buildQuads` (`BbModel.java:255-292`) and `SkinModel.BbCubeView` (`SkinModel.tsx:255-287`).

#### Proposed Changes
1. **Fix `bbmodel.ts` Euler Rotation Reflection:**
   - Change `src/core/bbmodel.ts:196` and `:278` from `[-rotBb[0], -rotBb[1], rotBb[2]]` to **`[rotBb[0], -rotBb[1], -rotBb[2]]`**.
   - Keep CSS transform composition `rotateZ(rz) rotateY(ry) rotateX(rx)` (`SkinModel.tsx:300, 351`), which now equals $S \cdot R_{ZYX}(\text{MC}) \cdot S^{-1}$ with `0.000000` error across arbitrary 3-axis rotations.
2. **Implement Per-Face `rotation` (`0/90/180/270`) and UV Mirroring in `SkinModel.tsx` (`BbCubeView`):**
   - Keep the outer `.skin-face` `<span>` fixed at `(drawW * s, drawH * s)` with `overflow: hidden` and directional `FACE_SHADE` brightness filter.
   - Render an inner `<span>` inside `.skin-face` responsible for texture sampling:
     - Detect horizontal/vertical flip directly from raw `(f.u > f.u2)` and `(f.v > f.v2)` **before** taking `uMin`/`vMin`.
     - For UV rotation `rot = ((f.rotation % 360) + 360) % 360`:
       - When `rot === 90 || rot === 270`, swap inner texture box pre-rotation dimensions (`drawH * s` × `drawW * s`) and compute `backgroundSize` / `backgroundPosition` accordingly, centered inside `.skin-face`, then apply `rotate(${rot}deg) scale(${flipX ? -1 : 1}, ${flipY ? -1 : 1})`!
       - Verify clockwise corner parity directly against `BbModel.FaceUv.shiftedCorner` (`BbModel.java:148-165`).
3. **Java `BbModel` / `MapleCosmeticLayer` Edge-Case Audit & Fixes:**
   - Audit `BbModelParser.parseCube` (`box_uv: true` `down` face vertical flip, `mirror_uv`, degenerate zero-thickness planes such as `from.z == to.z` for flat ribbons/feathers!). Notice `BbModel.java:274-276` skips faces with `zeroArea` (`< 1e-5f`), meaning a zero-thickness Blockbench plane (`0` depth) intentionally skips side faces (`east/west/up/down`) while keeping `north/south` front/back faces — verify `BbCubeView` does not expand `Math.max(0.01, ...)` into ugly z-fighting side faces when a Blockbench plane has `0` thickness!
   - Support multi-texture lookup (`face.texture` index -> `textures[idx]` in `BbModelParser` & `bbmodel.ts`) if an asset defines `textures.length > 1`, while remaining 100% compatible with single-texture `textures[0]`.

#### Required Asset Formats & Metadata
- Blockbench `.bbmodel` (v4+), supporting `box_uv: true/false`, `mirror_uv`, per-face `uv`, per-face `rotation` (`0/90/180/270`), cube/group `origin` & `rotation`, and `inflate`.

#### Compatibility Risks
- Changing `bbmodel.ts` rotation signs flips previously mis-rendered asymmetric preview cubes in the Launcher into their **true** Minecraft orientations; verify all existing `tests/bbmodel.test.ts` fixtures and update any fixture expecting the old buggy sign.
- Zero-thickness plane quads in CSS: if `d === 0`, omit `east`/`west`/`up`/`down` faces in `BbCubeView` matching `BbModel.java:279-291`.

#### Tests Needed
- `tests/bbmodel.test.ts` (Vitest): add 3×3 rotation matrix equivalence assertions (`CSS R = S * MC_R * S`), `0/90/180/270` UV corner tests, `u > u2` / `mirror_uv` tests, and zero-thickness plane checks.
- `BbModelParserTest.java` (JUnit): verify `0/90/180/270` rotations, `mirror_uv`, zero-thickness plane quads, and multi-texture fallback.
- Visual Playwright comparison (`tests/skinCape.test.tsx` + Chromium screenshot) verifying asymmetric test cube with 3-axis rotation + `90°` rotated face + mirrored UV matches expected reference render.

#### Dependencies
- Independent of Phases 1–3; prerequisite for **Phase 5** (`.bbmodel` animations build on corrected bone rotations) and **Phase 6** (Launcher/MC visual parity).

---

### Phase 5: `.bbmodel` Animation Support

#### Exact Files & Classes Involved
- **Add:**
  - `fabric-mod/src/core/java/dev/mapleclient/core/cosmetics/BbAnimation.java` (pure Java 8)
  - `fabric-mod/src/core/java/dev/mapleclient/core/cosmetics/BbAnimationEvaluator.java` (pure Java 8)
  - `src/core/cosmeticsAnimation.ts` (shared keyframe + procedural evaluator)
- **Modify:**
  - `fabric-mod/src/core/java/dev/mapleclient/core/cosmetics/BbModel.java`
  - `fabric-mod/src/core/java/dev/mapleclient/core/cosmetics/BbModelParser.java`
  - `fabric-mod/src/client/java/dev/mapleclient/client/cosmetics/MapleCosmeticLayer.java`
  - `src/core/bbmodel.ts`
  - `src/components/SkinModel.tsx`

#### Current vs. Missing Behavior
- **Current:** `BbModelParser` and `src/core/bbmodel.ts` ignore the top-level `.bbmodel` `"animations"` array. `MapleCosmeticLayer` applies simple hardcoded procedural sway for `BoneAnchor.CAPE`, Y-flap for `"wing"` groups, and Y-bob for `PET` (`MapleCosmeticLayer.java:131-169`), while `SkinModel.tsx` renders all `.bbmodel` cosmetics frozen.
- **Missing:** Parsing, validation, and runtime evaluation of Blockbench `.bbmodel` keyframe animations (`rotation`, `position`, `scale`) across group hierarchies, plus shared procedural wing/cape/pet evaluation in both Java and TypeScript.

#### Proposed Changes
1. **`.bbmodel` `"animations"` Schema & Safety Bounds (`BbModelParser.java` + `src/core/bbmodel.ts`):**
   - Parse `"animations"` array with strict bounds:
     - `MAX_ANIMATIONS = 16`, `MAX_ANIMATORS_PER_ANIM = 64`, `MAX_KEYFRAMES_PER_CHANNEL = 256`, `length` clamped `[0.01, 120.0]` seconds.
     - Parse `loop`: `"loop" | "once" | "hold"`.
     - Parse `animators` map (`animatorId` -> bone UUID or normalized bone name; channels `"rotation"`, `"position"`, `"scale"`).
     - Each `Keyframe`: `float timeSec`, `Interpolation { LINEAR, STEP, CATMULLROM }`, `float x, y, z` (clamped finite numbers; non-numeric Molang strings like `"math.sin(q.anim_time*90)"` safely default to numeric fallback or zero without dynamic code evaluation).
     - Pick primary clip deterministically: active `"walk"` clip when moving (`walkSpeed > 0.05`) if present, else `"idle"` / `"default"` / `animations[0]`.
2. **Deterministic Pose Evaluator (`BbAnimationEvaluator.java` & `src/core/cosmeticsAnimation.ts`):**
   - Given `(BbAnimation, elapsedSec, walkSpeed, reduceMotion)`, compute per-group `PoseDelta(posX, posY, posZ, rotXDeg, rotYDeg, rotZDeg, scaleX, scaleY, scaleZ)`.
   - When `reduceMotion` is enabled: return identity/rest frame (`t = 0`).
   - Support `"step"`, `"linear"`, and `"catmullrom"` cubic Hermite/Catmull-Rom interpolation identically in Java 8 and TypeScript.
3. **Application in `MapleCosmeticLayer` & `SkinModel.tsx`:**
   - **Minecraft (`MapleCosmeticLayer`):**
     - In `submitGroup(...)`: add evaluated `pos` translation `(dx + animPosX)/16f`, compose evaluated rotation `rot + animRot` around the group's pivot, and apply `poseStack.scale(sx, sy, sz)` around group origin!
     - If `.bbmodel` defines an explicit keyframe clip targeting a `CAPE`/`WING`/`PET` group, suppress the overlapping procedural `applyWingSubMotionIfNeeded` / `CAPE` sway on that animated bone so motion never double-stacks.
   - **Launcher (`SkinModel.tsx`):**
     - Drive `.bbmodel` cosmetic animation frames in `SkinFigure` from a lightweight `requestAnimationFrame` clock (only active when at least one animated cosmetic is present and `!reduceMotion`), updating bone CSS transforms without triggering full React tree reconciliation when isolated to ref/group transforms (or throttled `30–60 fps` React state for preview figures, well within desktop GPU budget).

#### Required Asset Formats & Metadata
- Standard Blockbench `.bbmodel` `"animations"` blocks exported from Blockbench (Free/Generic/Minecraft skins & Bedrock/Java models). No arbitrary Molang script execution.

#### Compatibility Risks
- `CoreBoundaryTest.coreCompilesAloneAtJava8()` enforces strict Java 8 + zero external imports inside `fabric-mod/src/core/java`. Both `BbAnimation.java` and `BbAnimationEvaluator.java` must use pure `java.util.*` / `java.lang.Math` only.
- **Rotation Composition Order:** Group static `rotation` + animated `rotation` must compose identically (`applyBbRotation(rx + animRx, ry + animRy, rz + animRz)` or quaternion multiply) in both Java and TypeScript; unit tests verify matrix parity.
- **Scale = 0 Pitfall:** Clamp animated `scale` to `>= 0.001f` or skip cube submission when scale collapses to `0` to avoid singular normal matrices in JOML (`PoseStack.scale`) and CSS `scale3d(0,0,0)`.

#### Tests Needed
- `CoreBoundaryTest`: must pass Java 8 empty-classpath compile check.
- `BbAnimationEvaluatorTest.java` + `tests/cosmeticsAnimation.test.ts`: test `step`, `linear`, `catmullrom`, `loop` vs `once` vs `hold`, `scale` bounds, Molang rejection/fallback, and compare Java vs TypeScript outputs across timestamps to `< 1e-4` tolerance.
- `MapleScreenshotTest`: render animated `.bbmodel` test asset at `t=0` and `t=0.5s` and confirm bone displacement/rotation.

#### Dependencies
- Depends on **Phase 4** (corrected `.bbmodel` rotation & face math).

---

### Phase 6: Launcher and Minecraft Rendering Consistency

#### Exact Files & Classes Involved
- **Modify:**
  - `src/core/skinGeometry.ts`
  - `src/core/bbmodel.ts`
  - `src/components/SkinModel.tsx`
  - `src/pages/Skins.tsx`
  - `src/styles/pages.css`
  - `src/styles/front-design.css`
  - `fabric-mod/src/client/java/dev/mapleclient/client/WardrobeScreen.java`
  - `fabric-mod/src/client/java/dev/mapleclient/client/cosmetics/MapleCosmeticLayer.java`

#### Current vs. Missing Behavior
- **Current:**
  1. `SkinFigure` accepts only **one** `cosmeticModel` + `cosmeticTexture` (`SkinModel.tsx:374`), whereas Minecraft renders **all** equipped cosmetics together (`MapleCosmeticManager.cosmeticsForPlayer`).
  2. `Skins.tsx:336` computes `chosenCape?.cape ?? previewMapleCapeUrl`, so an owned Mojang cape hides any Maple PNG cape previewed or equipped in the Wardrobe.
  3. `src/core/bbmodel.ts:79` collapses `cape`/`cloak` anchors to `"body"`, so `.bbmodel` capes cannot attach to `.skin-cape-sway`, and `.bbmodel` wings lack mirrored Y-flap in the Launcher.
  4. `WardrobeScreen.drawCapeThumb` (`WardrobeScreen.java:258-274`) ignores equipped Maple PNG/animated capes and shows only Mojang/OptiFine capes.
  5. `Skins.tsx` mixes a single preview item with equipped items ambiguously.

#### Proposed Changes
1. **Multi-Cosmetic Composition in `SkinFigure` (`SkinModel.tsx` & `Skins.tsx`):**
   - Replace single `cosmeticModel?: ParsedBbModel | null` with `cosmetics?: PreviewCosmeticLayer[]` (`{ id, kind, model, textureUrl, animation }`) plus `cape?: { textureUrl: string; animation?: SpriteSheetSpec | null } | null`.
   - Render all active equipped cosmetics simultaneously (plus the currently hovered/previewed cosmetic swapping into its category slot), matching how `MapleCosmeticManager` + `MapleCapeLayer` compose hats, wings, pets, and capes in-game.
2. **Resolve Cape Precedence & Toggle (`Skins.tsx`):**
   - Precedence inside `SkinFigure`: **Active Maple Cape (`preview` or equipped Maple PNG/sprite/3D cape) overrides Mojang fallback cape** (mirroring `CapeLayerMixin` in Minecraft!). Provide an explicit "Show Mojang Cape" / unequip toggle when no Maple cape is previewed.
3. **Align Bone Anchors & Procedural Motion (`bbmodel.ts`, `SkinModel.tsx`, `MapleCosmeticLayer`):**
   - Extend `SkinLimbId` / `BbAnchor` in TS (`src/core/bbmodel.ts`) with `"cape"` and `"pet"` metadata tags (mapping `cape`/`cloak` explicitly instead of generic `"body"`), mounting `.bbmodel` `cape` groups inside `.skin-cape-sway` at `(0, 0, +2px)` behind torso (`-Z` in CSS 3D) with matching idle/walk sway angles (`6°..45°`).
   - Implement mirrored `"left"`/`"right"` `"wing"` Y-flap and `"pet"` gentle Y-bob inside `SkinModel.tsx`'s shared `cosmeticsAnimation.ts` tick evaluator, matching `MapleCosmeticLayer.java:131-169` formulas verbatim (`swayDeg`, `flap`, `bob`).
   - Verify parent container group unwrapping (`!explicitAnchor && cubes.length === 0 && rot == 0`) behaves identically in `BbGroupView` and `MapleCosmeticLayer.submitRootEntry`.
4. **In-Game `WardrobeScreen` Maple Cape Thumbnail (`WardrobeScreen.java`):**
   - Extend `WardrobeScreen.CapeSource` / `drawCapeThumb` so if a Maple PNG or sprite-sheet cape is active via `MapleCosmeticManager.capeForPlayer(selfUuid)`, its `(1, 1, 10, 16)` back panel renders inside the Wardrobe cape corner preview (using `SpriteSheetSpec` frame `0` UV bounds so animated sheets aren't squashed!).

#### Required Asset Formats & Metadata
- Same unified `MapleCosmeticItem` + `SpriteSheetSpec` + `.bbmodel` schema across Launcher and Mod.

#### Compatibility Risks
- Nested `.bbmodel` limb routing: When a root bone `body` contains a rotated child bone `left_arm`, ensure parent transform vs child limb attachment behaves consistently (`BbGroupView` filters `activeLimb === limbFilter`, whereas `MapleCosmeticLayer.submitRootEntry` attaches each root branch by its root `anchor`). Document explicit rule: limb attachment is resolved at **top-level non-container group** in both renderers (`BbGroup` children inherit their root bone attachment so hierarchical pivots never tear apart when walking!).
- Performance in `SkinModel.tsx`: Keep DOM node count bounded and avoid re-creating CSS keyframe styles per frame.

#### Tests Needed
- `tests/skinCape.test.tsx`: verify multi-cosmetic rendering (hat + wings + PNG cape together), Maple cape overriding Mojang cape preview, `.bbmodel` cape sway attachment, and wing flap transform progression across walk/idle states.
- Playwright Chromium verification: capture side-by-side comparison of Crown + Wings + HD/Animated Cape on both Classic (`Steve`) and Slim (`Alex`) skin models.

#### Dependencies
- Depends on **Phases 1, 3, 4, and 5** (shared sprite-sheet math, corrected `.bbmodel` UVs/rotations, animation evaluator).

---

### Phase 7: Asset Delivery, Caching, Validation, and Security

#### Exact Files & Classes Involved
- **Modify:**
  - `src-tauri/src/maple_auth.rs`
  - `src-tauri/src/lib.rs`
  - `src-tauri/src/bridge.rs`
  - `src-tauri/tauri.conf.json` (verify remains strict; **no** wildcard `img-src` / `connect-src` relaxation needed)
  - `src/api/client.ts`
  - `src/api/types.ts`
  - `src/api/webFallback.ts`
  - `src/pages/Skins.tsx`
  - `fabric-mod/src/client/java/dev/mapleclient/client/bridge/MapleBridgeClient.java`
  - `fabric-mod/src/client/java/dev/mapleclient/client/cosmetics/MapleCosmeticManager.java`

#### Current vs. Missing Behavior
- **Current:**
  1. `src-tauri/tauri.conf.json:27` restricts `img-src` to `'self' data: https://cdn.modrinth.com https://*.forgecdn.net` and `connect-src` to `'self' ipc: http://ipc.localhost`. Consequently, `Skins.tsx:310` `fetch(url)` and `SkinModel` `url(https://mapleclient.net/...)` fail inside Tauri Desktop builds.
  2. `src-tauri/src/maple_auth.rs:3464` (`fetch_cosmetics_catalog_err`) and `:3539` (`fetch_verified_cosmetic_asset_err`) already exist in Rust, **but neither is wired to a Tauri command in `src-tauri/src/lib.rs` or `src/api/client.ts`**!
  3. Rust has no persistent content-addressed disk cache for cosmetic `.bbmodel` JSON or PNG textures (unlike Java's `maple/cache/cosmetics/<sha256>` cache).
  4. Byte limit discrepancy (`8 MiB` in Rust vs `4 MiB` in Java).
- **Missing:** Rust Tauri commands (`maple_cosmetics_catalog`, `maple_fetch_verified_cosmetic_asset`), Rust SHA-256 disk cache with safe permissions, full `metadata.animation` propagation across Rust -> bridge -> Java & Rust -> Tauri -> React, harmonized `8 MiB` cap, and strict GIF rejection before returning `data:image/png;base64,...` to WebView.

#### Proposed Changes
1. **Wire Verified Cosmetic Proxy Commands in Tauri (`src-tauri/src/lib.rs` & `maple_auth.rs`):**
   - Expose `#[tauri::command] async fn maple_cosmetics_catalog(...)`: calls `fetch_cosmetics_catalog_err` with active `MapleSession` + cached `ETag`, updates owned/equipped/catalog cosmetics & `approvedCdnHosts` cleanly, and merges `metadata.animation` onto `MapleAccountSnapshot` / catalog response.
   - Expose `#[tauri::command] async fn maple_fetch_verified_cosmetic_asset(url, expected_sha256, kind: "bbmodel" | "png")`:
     - Checks SHA-256 disk cache (`<app_data>/maple/cache/cosmetics/<sha256>.bbmodel` / `.png`) first, verifying cached SHA-256 on read and auto-deleting corrupt cache files.
     - Otherwise calls `fetch_verified_cosmetic_asset_err` (`maple_auth.rs:3539`) enforcing strict `https://`, `approved_cdn_hosts` + `mapleclient.net`, zero userinfo, `X-Maple-Asset-Sha256`, and expected manifest SHA-256.
     - For `"png"`: runs PNG signature + `IHDR` validation (rejecting `.gif` / SVG / HTML / >`8 MP` bombs) and returns `"data:image/png;base64,..."` (plus verified `width`, `height`, `sha256Hex`).
     - For `"bbmodel"`: parses JSON, checks size <= `2 MiB`, enforces element/group caps, and strips or validates any embedded texture (`data:image/png;base64,...` only).
   - Expose `api.mapleCosmeticsCatalog()` and `api.mapleFetchVerifiedCosmeticAsset(...)` in `src/api/client.ts` (+ safe stubs in `webFallback.ts`).
2. **Update `Skins.tsx` to Route All Cosmetic Assets Through Verified Proxy:**
   - Replace direct `fetch(url)` (`Skins.tsx:310`) and raw external `https://` `textureUrl` strings with `api.mapleFetchVerifiedCosmeticAsset(...)` (passing `approvedCdnHosts` handled natively inside Rust session state, never trusting arbitrary client URLs).
   - Keep `tauri.conf.json` CSP locked tight (`'self' data: ...`) so untrusted external images/scripts can never execute or leak referrer/IPs from WebView.
3. **Propagate `metadata.animation` & Harmonize Caps (`bridge.rs`, `MapleBridgeClient`, `MapleCosmeticManager`):**
   - Pass `animation` (`SpriteSheetSpec`) inside `/v1/session` and `/v1/verified-players` JSON payloads (`bridge.rs`), deserialize in `MapleBridgeClient.parseCosmetics`, and store in `MaplePlatformState.Cosmetic`.
   - Harmonize `MAX_COSMETIC_BYTES` to **`8 * 1024 * 1024`** (`8 MiB`) in both `MapleBridgeClient.java` and `MapleCosmeticManager.java`, while clamping `.bbmodel` JSON payloads to `2 MiB`.
   - Ensure disk cache eviction bounds (`MAX_DISK_CACHE_FILES = 256` or `MAX_DISK_CACHE_BYTES = 128 MiB` LRU sweep on startup) prevent unbounded cache growth across seasons/updates.
   - Verify sign-out & account-switch cleanup wipes in-memory resolved maps, `DynamicTexture` GPU handles, and active session asset caches cleanly (leaving disk cache strictly content-addressed by verified SHA-256 or scoped cleanly without auth tokens).

#### Required Asset Formats & Metadata
- Backend endpoints (`GET /api/v1/client/cosmetics`, `/mod/bootstrap`, `/players/lookup`) continue using `docs/BACKEND_SPEC.md` contract; optional `metadata.animation` degrades gracefully to static when omitted.

#### Compatibility Risks
- **Unauthenticated / Standalone Web Mode:** `webFallback.ts` must continue gracefully supporting local unit/Playwright preview testing without crashing when `__TAURI_INTERNALS__` is absent.
- **Tauri IPC Payload Size:** Base64-encoding an `8 MiB` sprite sheet over Tauri IPC produces a ~`10.7 MiB` string. Keep sprite sheet targets concise (`<= 4 MiB` recommended, `8 MiB` hard ceiling) and cache parsed `data:` URLs in memory cleanly by `sha256` with LRU eviction in `Skins.tsx` so switching tabs doesn't bloat WebView memory.

#### Tests Needed
- Rust (`src-tauri/src/maple_auth.rs` & `bridge.rs`): test SHA-256 mismatch rejection, unapproved host rejection, PNG vs GIF magic rejection, `304 Not Modified` ETag catalog handling, disk cache read/write/corrupt-delete, and `metadata.animation` round-trip in `/v1/session` + `/v1/verified-players`.
- `MapleCosmeticManagerTest`: verify `8 MiB` bound, SHA-256 verification, `SpriteSheetSpec` propagation, and clean sign-out release.
- Vitest: verify `Skins.tsx` invokes `mapleFetchVerifiedCosmeticAsset` rather than raw external `fetch()`.

#### Dependencies
- Required by **Phase 3** and **Phase 6** for Tauri Desktop previews and full end-to-end delivery.

---

### Phase 8: Automated Tests and Final Integration Verification

#### Exact Files & Classes Involved
- **Modify / Expand:**
  - `tests/bbmodel.test.ts`
  - `tests/skinCape.test.tsx`
  - `tests/cosmeticsAnimation.test.ts` (new)
  - `src-tauri/src/maple_auth.rs` (unit test module)
  - `src-tauri/src/bridge.rs` (unit test module)
  - `fabric-mod/src/test/java/dev/mapleclient/core/cosmetics/BbModelParserTest.java`
  - `fabric-mod/src/test/java/dev/mapleclient/core/cosmetics/SpriteSheetSpecTest.java` (new)
  - `fabric-mod/src/test/java/dev/mapleclient/core/cosmetics/BbAnimationEvaluatorTest.java` (new)
  - `fabric-mod/src/test/java/dev/mapleclient/client/cosmetics/MapleCosmeticManagerTest.java`
  - `fabric-mod/src/client/java/dev/mapleclient/client/gametest/MapleScreenshotTest.java`
  - `.github/workflows/fabric-ingame.yml` (artifact collection for newly generated cosmetic screenshots & test XMLs)

#### Current vs. Missing Behavior
- **Current:** Existing unit & GameTest fixtures cover basic static `.bbmodel` download/cleanup (`MapleScreenshotTest:879-1096`), `BbModelParserTest`, and basic `SkinModel` DOM checks. Zero automated tests exist for standalone PNG capes in Fabric, HD `128×64`/`256×128` PNG validation, sprite-sheet frame stepping, `.bbmodel` face UV rotation/mirroring in Launcher, `.bbmodel` keyframe animations, or Rust verified asset proxy caching.
- **Missing:** End-to-end test matrix covering every supported format, cross-renderer parity, and live GameTest world verification + screenshot artifacts.

#### Proposed Changes & Required Test Matrix
1. **Launcher TypeScript & Browser Suite (Local Node + Headless Chromium):**
   - `npm test` (Vitest) + `npx tsc --noEmit`:
     - Exact matrix parity (`S * R_mc * S == R_css`), `0/90/180/270` rotated UVs, `mirror_uv`, sprite-sheet frame timing (`vertical`/`horizontal`, `ping_pong`, `loop:false`), GIF rejection, multi-cosmetic stacking, and `mapleFetchVerifiedCosmeticAsset` mock integration.
   - Playwright Chromium screenshot verification (`http://localhost:3000`):
     - Render synthetic test suite (`cape_static_64x32.png`, `cape_hd_256x128.png`, `cape_spritesheet_vertical_64x128.png`, `cape_spritesheet_horizontal_256x32.png`, rotated/mirrored/animated `.bbmodel` wings + crown) on classic & slim models, verifying visual orientation, transparency, frame progression, and zero squashing.
2. **Rust Windows CI Suite (`cargo test --lib` in `windows-latest` job):**
   - Catalog ETag (`304`), verified asset download, `X-Maple-Asset-Sha256` & manifest hash checks, untrusted host rejection, GIF magic rejection, `8 MiB` size limit, SHA-256 disk cache persistence/corruption recovery, and `metadata.animation` bridge delivery.
3. **Fabric Unit & Core Boundary Suite (`./gradlew test`):**
   - `CoreBoundaryTest` (confirms all new `dev.mapleclient.core.cosmetics.*` classes compile under `--release 8` with zero prohibited imports).
   - `CapeTextureValidatorTest`, `SpriteSheetSpecTest`, `BbAnimationEvaluatorTest`, `BbModelParserTest`, `MapleCosmeticManagerTest` (standalone PNG + HD + sprite-sheet upload, live swap eviction, unequip/sign-out release, invalid/GIF rejection).
4. **Minecraft Headless World GameTest (`./gradlew runClientGameTest -Dmaple.worldTests=true` in CI):**
   - Expand `MapleScreenshotTest.verifyWorldCosmeticRendering`:
     - Verify `CapeLayerMixin` merged (`hasHook`) and `MapleCapeLayer` attached to both classic and slim `AvatarRenderer`s.
     - Capture screenshots & state assertions for:
       1. Local + remote verified players wearing `64×32` and `256×128` PNG capes (back + side camera, verifying vanilla cape suppression and chestplate/Elytra handling).
       2. Animated sprite-sheet cape at tick $t_0$ vs $t_1$ (`elapsedMs` frame progression check).
       3. Animated `.bbmodel` wings + crown simultaneous equip, live swap, unequip (`cachedResolvedCount() == 0`), and sign-out GPU cleanup.
       4. Confirm render-path lookup stays sub-millisecond across 2,000 calls (`[maple-perf]`).
5. **Post-CI Two-Client Multiplayer Visual Inspection (Explicit External Dependency):**
   - Automated CI `MapleScreenshotTest` spawns `RemotePlayer` entities locally in a headless world; real **two-client networked multiplayer rendering** + end-to-end CDN delivery from `Maple-Website` remains an explicit manual verification gate using two authenticated accounts on a test server once compatible backend assets exist.

#### Dependencies
- Depends on completion of **Phases 1–7**.

---

## 5. Complete Affected Files Index

| Layer | Action | File Path | Phases |
| --- | --- | --- | --- |
| **Java Core (Java 8)** | Add | `fabric-mod/src/core/java/dev/mapleclient/core/cosmetics/CapeTextureValidator.java` | 2, 7 |
| **Java Core (Java 8)** | Add | `fabric-mod/src/core/java/dev/mapleclient/core/cosmetics/SpriteSheetSpec.java` | 3, 7 |
| **Java Core (Java 8)** | Add | `fabric-mod/src/core/java/dev/mapleclient/core/cosmetics/BbAnimation.java` | 5 |
| **Java Core (Java 8)** | Add | `fabric-mod/src/core/java/dev/mapleclient/core/cosmetics/BbAnimationEvaluator.java` | 5 |
| **Java Core (Java 8)** | Modify | `fabric-mod/src/core/java/dev/mapleclient/core/cosmetics/BbModel.java` | 4, 5 |
| **Java Core (Java 8)** | Modify | `fabric-mod/src/core/java/dev/mapleclient/core/cosmetics/BbModelParser.java` | 2, 4, 5 |
| **Java Core (Java 8)** | Modify | `fabric-mod/src/core/java/dev/mapleclient/core/identity/MaplePlatformState.java` | 1, 3, 7 |
| **Fabric Client** | Add | `fabric-mod/src/client/java/dev/mapleclient/client/cosmetics/MapleCapeLayer.java` | 1, 2, 3 |
| **Fabric Client** | Add | `fabric-mod/src/client/java/dev/mapleclient/client/mixin/CapeLayerMixin.java` | 1 |
| **Fabric Client** | Modify | `fabric-mod/src/client/resources/maple_core.mixins.json` | 1 |
| **Fabric Client** | Modify | `fabric-mod/src/client/java/dev/mapleclient/client/cosmetics/MapleCosmeticManager.java` | 1, 2, 3, 7 |
| **Fabric Client** | Modify | `fabric-mod/src/client/java/dev/mapleclient/client/cosmetics/MapleCosmeticLayer.java` | 3, 4, 5, 6 |
| **Fabric Client** | Modify | `fabric-mod/src/client/java/dev/mapleclient/client/cosmetics/MapleAvatarRenderStateAccess.java` | 1 |
| **Fabric Client** | Modify | `fabric-mod/src/client/java/dev/mapleclient/client/mixin/AvatarRenderStateMixin.java` | 1 |
| **Fabric Client** | Modify | `fabric-mod/src/client/java/dev/mapleclient/client/mixin/AvatarRendererMixin.java` | 1 |
| **Fabric Client** | Modify | `fabric-mod/src/client/java/dev/mapleclient/client/bridge/MapleBridgeClient.java` | 2, 3, 7 |
| **Fabric Client** | Modify | `fabric-mod/src/client/java/dev/mapleclient/client/WardrobeScreen.java` | 1, 6 |
| **Fabric Tests** | Add | `fabric-mod/src/test/java/dev/mapleclient/core/cosmetics/CapeTextureValidatorTest.java` | 2, 8 |
| **Fabric Tests** | Add | `fabric-mod/src/test/java/dev/mapleclient/core/cosmetics/SpriteSheetSpecTest.java` | 3, 8 |
| **Fabric Tests** | Add | `fabric-mod/src/test/java/dev/mapleclient/core/cosmetics/BbAnimationEvaluatorTest.java` | 5, 8 |
| **Fabric Tests** | Modify | `fabric-mod/src/test/java/dev/mapleclient/core/cosmetics/BbModelParserTest.java` | 4, 5, 8 |
| **Fabric Tests** | Modify | `fabric-mod/src/test/java/dev/mapleclient/client/cosmetics/MapleCosmeticManagerTest.java` | 1, 2, 3, 7, 8 |
| **Fabric GameTest** | Modify | `fabric-mod/src/client/java/dev/mapleclient/client/gametest/MapleScreenshotTest.java` | 1, 3, 5, 8 |
| **Rust Tauri** | Modify | `src-tauri/src/maple_auth.rs` | 2, 3, 7, 8 |
| **Rust Tauri** | Modify | `src-tauri/src/bridge.rs` | 3, 7, 8 |
| **Rust Tauri** | Modify | `src-tauri/src/lib.rs` | 7 |
| **Launcher TS/React** | Add | `src/core/capeFormat.ts` | 2, 3, 7 |
| **Launcher TS/React** | Add | `src/core/cosmeticsAnimation.ts` | 3, 5, 6 |
| **Launcher TS/React** | Modify | `src/api/types.ts`, `src/api/client.ts`, `src/api/webFallback.ts` | 3, 7 |
| **Launcher TS/React** | Modify | `src/core/maplePlatform.ts`, `src/core/bbmodel.ts`, `src/core/skinGeometry.ts` | 2, 3, 4, 5, 6 |
| **Launcher TS/React** | Modify | `src/components/SkinModel.tsx`, `src/pages/Skins.tsx` | 2, 3, 4, 5, 6, 7 |
| **Launcher CSS** | Modify | `src/styles/pages.css`, `src/styles/front-design.css` | 6 |
| **Launcher Tests** | Add / Modify | `tests/cosmeticsAnimation.test.ts`, `tests/bbmodel.test.ts`, `tests/skinCape.test.tsx` | 2, 3, 4, 5, 6, 8 |
| **CI Workflow** | Modify | `.github/workflows/fabric-ingame.yml` | 8 |

---

## 6. Dependencies & Recommended Implementation Order

```
Phase 7 (Asset Proxy, CSP & Metadata Wire) ──┐
                                             ├──► Phase 3 (Sprite-Sheet Animation) ──┐
Phase 1 (Static PNG Cape) ──► Phase 2 (HD) ──┘                                       ├──► Phase 6 (Launcher/MC Parity) ──► Phase 8 (Tests & CI)
                                                                                     │
Phase 4 (.bbmodel Fixes) ───────────────────────► Phase 5 (.bbmodel Animations) ─────┘
```

### Recommended Execution Sequence
1. **First — Phase 7 (Asset Proxy, Wire Metadata, & Validation Harmonization) + Phase 1 (Static PNG Cape Renderer):** Unblocks desktop preview asset loading under `tauri.conf.json` CSP, aligns `8 MiB` caps, and delivers the missing standalone PNG cape layer in Minecraft immediately.
2. **Second — Phase 2 (HD Cape Validation) + Phase 4 (`.bbmodel` Geometry, Rotation & UV Fixes):** Fixes known math/UV parity bugs (`bbmodel.ts` X/Z sign, `BbCubeView` UV rotation/mirroring) and locks down strict `64×32` / `128×64` / `256×128` PNG checking.
3. **Third — Phase 3 (PNG Sprite Sheet Animation) + Phase 5 (`.bbmodel` Keyframe Animations):** Implements `SpriteSheetSpec` + single-upload UV-window rendering and pure Java 8 / TS `.bbmodel` keyframe evaluation cleanly on top of corrected bone math.
4. **Fourth — Phase 6 (Launcher & In-Game Parity Polish):** Combines multi-cosmetic rendering, Maple-over-Mojang cape precedence, procedural cape/wing parity, and `WardrobeScreen` Maple cape thumbnails.
5. **Finally — Phase 8 (Full Automated Verification Suite):** Validates Vitest, Playwright Chromium visual renders, Cargo Windows tests, Fabric JUnit tests (`CoreBoundaryTest` Java 8 check), and headless `MapleScreenshotTest` captures in GitHub Actions.
