# Maple Cosmetics — Cape Format & Rendering Audit (`Maple-Client`)

**Audit Scope:** Read-only code inspection and verification of cosmetics and cape rendering across `fabric-mod/`, `src/`, and `src-tauri/`. No application source code was modified during this audit.

**Later change, December 2026:** The parts about the Fabric mod describe the code at the time of the audit. `BbModelParser` and `BbModel` no longer exist; Maple-UI reads the files (`maple-ui-cosmetics`), and `docs/FEATURE_PARITY.md` says what the game supports now. The launcher has a new renderer too, described in `docs/LAUNCHER_COSMETICS.md`; `SkinModel.tsx` and `src/core/bbmodel.ts` are gone, and animated capes, GIFs and keyframes play there.

**Environment & Execution Scope:**
- **Launcher TypeScript / Vitest & Browser Preview (`node v22.23.5`, `playwright-cli` Headless Chromium):** Executed (`npm test`: 32 files / 351 tests passed; live `parseBbModel` & `SkinFigure` rendering verified in Chromium on `http://localhost:3000` using four custom non-third-party test assets).
- **Minecraft Fabric Mod & Rust Tauri (`java`, `gradle`, `rustc`, `cargo`):** Missing from this container (`command not found`). In-game Java rendering, Gradle unit tests, and Rust library tests are **`NOT VERIFIED` at runtime here** and are evaluated strictly from source code and existing test definitions in `MapleCosmeticManagerTest.java`, `BbModelParserTest.java`, and `MapleScreenshotTest.java`.

---

## 1. Format Support Classification

| Format | Overall Status | Launcher Preview (`SkinModel.tsx`) | Fabric Mod (`MapleCosmeticManager` / `MapleCosmeticLayer`) | Key Missing Pieces / Blockers |
| --- | --- | --- | --- | --- |
| **1. Static `64x32` PNG Cape** | **`PARTIALLY SUPPORTED`** | **Supported in CSS 3D (`Cape`), blocked on external CDN in Tauri CSP** | **`NOT SUPPORTED` as standalone PNG** (only via `.bbmodel` wrapper) | Fabric Mod has no standalone PNG cape renderer (`isEligible3dCosmetic` requires `modelFormat === "bbmodel"`). Tauri CSP `img-src` (`src-tauri/tauri.conf.json:27`) blocks external Maple CDN URLs (`https://mapleclient.net/...`), so only Mojang `data:` URIs render in Desktop builds. |
| **2. HD Cape (`128x64` / `256x128` PNG)** | **`PARTIALLY SUPPORTED`** | **Supported for proportional `2:1` PNGs, blocked on external CDN in Tauri CSP** | **Supported ONLY inside `.bbmodel`** (`NOT SUPPORTED` as standalone PNG) | Launcher `Cape` scales `2:1` PNGs cleanly via CSS `backgroundSize: 64*s x 32*s` with alpha preserved, but non-`2:1` sheets (`46x22`) misalign. Fabric Mod preserves native resolution and RGBA alpha (`entityTranslucent`) only when delivered as a `.bbmodel` with matching UVs (note `4 MiB` vs `8 MiB` download limit mismatch and `box_uv` scaling caveat). |
| **3. Animated Capes (GIF / Sprite-Sheet)** | **`NOT SUPPORTED`** | **GIF partially plays via Chromium CSS (outside Tauri CSP); Sprite-sheets broken** | **`NOT SUPPORTED`** | Fabric Mod enforces strict PNG magic bytes (`BbModelParser.hasPngSignature`), decodes a single static `NativeImage`, ignores `.mcmeta` sprite sheets, and ignores `.bbmodel` `animations`. Launcher `bbmodel.ts` rejects embedded GIFs and squashes vertical sprite sheets (`64x64`) into `64x32`. |
| **4. 3D Cosmetics (`.bbmodel`)** | **`PARTIALLY SUPPORTED`** | **Partial parity** (CSS 3D geometry + embedded PNG; missing keyframe animations, UV rotation/mirror, sway/flap, Z/X rot bug, CSP fetch block) | **Supported for static/simple-motion `.bbmodel`** (runtime execution `NOT VERIFIED` in-container) | Fabric Mod renders bone-anchored `.bbmodel` cubes with per-face UV rotation, `box_uv`, translucent PNGs, SHA-256 verification, simple wing flap/cape sway, and sign-out cleanup. Missing `.bbmodel` keyframe `animations`, launcher preview parity bugs, Tauri CSP/proxy gap, and single-model preview limit. |

---

## 2. Detailed Cape Verification Checklist

### 2.1 Does a dedicated cape renderer exist?
- **Fabric Mod (`fabric-mod/`): NO.**
  - `fabric-mod/src/client/resources/maple_core.mixins.json` contains **zero** mixins targeting `CapeLayer`, `PlayerSkin`, `PlayerInfo`, `AbstractClientPlayer`, or `SkinManager`.
  - `MapleCosmeticManager.isEligible3dCosmetic` (`MapleCosmeticManager.java:319-328`) rejects every Maple cosmetic whose `modelFormat` is not `"bbmodel"` and whose `modelUrl` is not an approved HTTPS `.bbmodel` URL. A standard PNG-only cape (`textureUrl` without `modelFormat: "bbmodel"` and `modelUrl`) is ignored by `MapleCosmeticManager`, never downloaded, and never rendered in-game.
  - `OptifineCapes.java:20` and `WardrobeScreen.java:24, 257-274` only download `https://s.optifine.net/capes/<username>.png` (`MAX_BYTES = 262_144`) or read Mojang `PlayerSkin.cape()` to draw a **flat 2D corner thumbnail** inside `WardrobeScreen`. Both files explicitly state they do not alter in-game player rendering.
  - In-game Maple capes currently render **only** if authored as a 3D `.bbmodel` with explicit cape geometry (`MapleCosmeticLayer.java:125-148`).
- **Launcher UI (`src/`): YES (CSS 3D `Cape`).**
  - `SkinModel.tsx:138-206` defines a dedicated 6-faced CSS 3D `Cape` component (`CAPE_W = 10`, `CAPE_H = 16`, `CAPE_D = 1`).
  - `Skins.tsx:329-336` renders `Cape` for Mojang owned capes (`data:image/png;base64,...` fetched by `src-tauri/src/skins.rs:480-525`) OR non-`.bbmodel` Maple cape items (`!previewBbModel && matchesCosmeticFilter(kind, "capes")`). Notice `chosenCape?.cape ?? previewMapleCapeUrl` (`Skins.tsx:336`) causes an active Mojang cape to override a Maple PNG cape preview, and **Desktop Tauri builds block external Maple CDN URLs** due to `img-src 'self' data: https://cdn.modrinth.com https://*.forgecdn.net` in `src-tauri/tauri.conf.json:27`.

### 2.2 Is the standard Minecraft `64x32` cape UV layout supported?
- **Launcher `SkinModel.Cape`: YES.**
  - `SkinModel.tsx:142-151` maps the exact Mojang `64x32` cape sheet:
    - Outer visible face (`back`, rotated `rotateY(180deg)` facing `-Z`): `u: 1, v: 1, w: 10, h: 16`
    - Inner torso-facing face (`front`): `u: 12, v: 1, w: 10, h: 16`
    - Right edge (`right`): `u: 0, v: 1, w: 1, h: 16`
    - Left edge (`left`): `u: 11, v: 1, w: 1, h: 16`
    - Top edge (`top`): `u: 1, v: 0, w: 10, h: 1`
    - Bottom edge (`bottom`): `u: 11, v: 0, w: 10, h: 1`
  - Confirmed in Chromium (`audit-capes-back.png`) with an asymmetric `"F"` + color-coded edge cape (`cape_static_64x32.png`): the outer face renders upright and un-mirrored on the back with correct colored edges.
- **Fabric Mod Wardrobe UI (`WardrobeScreen.drawCapeThumb`): PARTIAL (2D back panel only).**
  - `WardrobeScreen.java:267-272` slices `[f, f, 10*f, 16*f]` from `64x32`, HD multiples, and OptiFine `46x22` sheets for the 2D preview corner only.
- **Fabric Mod In-Game (`MapleCosmeticLayer` + `BbModelParser`): NO auto-mapping for PNG capes.**
  - Requires explicit `.bbmodel` element UVs or `uv_offset` (`box_uv`). `BbModelParser` has no standalone `64x32` PNG cape mesh generator.

### 2.3 Is the cape attached to the player's back correctly?
- **Launcher `SkinModel.Cape`: YES.**
  - Mounted inside `group.id === "body"` (`SkinModel.tsx:557`) inside `.skin-cape-anchor` at `translate3d(-5*s, -7.8*s, -2.75*s)` (`SkinModel.tsx:194-205`). Because the body box spans `y = [-8*s..+4*s]` and `z = [-2*s..+2*s]` (outer jacket `-2.25*s..+2.25*s`), a cape of thickness `1*s` centered at `z = -2.75*s` (`-2.25*s..-3.25*s`) sits flush against the upper back without clipping (`tests/skinCape.test.tsx:56-65`, visually confirmed in Chromium `audit-capes-side.png`).
- **Launcher `.bbmodel` capes: PARTIAL.**
  - `src/core/bbmodel.ts:79` maps `cape`/`cloak` bone names to `"body"` (`SkinLimbId` has no `"cape"` joint). A `.bbmodel` cape renders at its authored Blockbench back position `[x, 16-y, -z]` (`bbmodel.ts:67-69`), but cannot attach to `.skin-cape-sway`.
- **Fabric Mod `.bbmodel` capes (`BoneAnchor.CAPE`): YES (for `.bbmodel` assets), with vanilla overlap caveats.**
  - `MapleCosmeticLayer.java:125-148` calls `parentModel.body.translateAndRotate(poseStack)` (pivot at MC shoulders `y=0` / BB `y=24`), adds `CAPE_BACK_OFFSET_Z = 2.0f / 16.0f` when `!group.explicitAnchor()`, subtracts `origin` relative to MC neck `(0, 24, 2)` via `anchorPivotX/Y/Z` (`BbModel.java:23-26`), and renders quads behind the torso.
  - Note: Because `MapleCosmeticLayer` does not hook or suppress vanilla `CapeLayer` / chestplate armor / Elytra, equipping both a Mojang cape (or chestplate/Elytra) and a Maple `.bbmodel` cape/wings renders both overlapping on the back.

### 2.4 Does cape movement respond naturally to player movement?
- **Launcher `SkinModel.Cape`: YES (stylized CSS keyframes).**
  - `.skin-cape-sway` pivots at `transform-origin: top center` (`src/styles/pages.css:472`).
  - `front-design.css:3512-3531` animates `maple-idle-cape` (`rotateX(-5deg)` to `-12deg`) and `maple-walk-cape` (`rotateX(-13deg)` to `-22deg`), swinging outward away from the back (`-Z` in CSS 3D, verified in `audit-capes-side.png`).
  - **Gap:** `.bbmodel` capes and `.bbmodel` wings in the Launcher have **no** cape sway or wing flap animation (`SkinModel.tsx:308-357`).
- **Fabric Mod (`MapleCosmeticLayer.CAPE` & `WING`): SIMPLIFIED PROCEDURAL MOTION ONLY.**
  - `MapleCosmeticLayer.java:127-135` computes pitch strictly from horizontal walk speed + time sine:
    `capePitchDeg = clamp(6f + walk * 32f + sin(age * 0.14f) * 2.5f, 4f, 51f)`, applied via `Axis.XP.rotationDegrees(capePitchDeg)`.
  - Unlike Minecraft's vanilla `CapeLayer`, there is **no** `xCloak`/`yCloak`/`zCloak` positional inertia lag, falling/jumping flare, yaw turn twist, crouch angle compensation, or sprint FOV/elytra coupling.
  - `WING` flapping (`MapleCosmeticLayer.java:151-169`) applies `Axis.YP.rotationDegrees(±flap)` only if an outliner group name contains `"left"` or `"right"` AND `"wing"`; ungrouped wing cubes or non-matching group names stay rigid.

### 2.5 Do HD textures (`128x64`, `256x128`) preserve transparency and correct UV mapping?
- **Transparency:**
  - **Fabric Mod:** `MapleCosmeticLayer.java:58` uses `RenderTypes.entityTranslucent(cosmetic.textureId())`, preserving full 8-bit RGBA alpha transparency (both cutouts and semi-transparent gradients) when uploaded via `NativeImage` -> `DynamicTexture`.
  - **Launcher Preview:** CSS `background-image` preserves full RGBA alpha with `image-rendering: pixelated` (`src/styles/legacy.css:673`). Semi-transparent borders and `alpha=0` corner cutouts rendered cleanly in Chromium (`audit-capes-back.png`, Panel 2).
- **UV Mapping & Size Limits:**
  - **Launcher `SkinModel.Cape` (`SkinModel.tsx:160, 169-170`):** Hardcodes `backgroundSize: ${64 * s}px ${32 * s}px`. Because CSS `background-size` scales the entire bitmap regardless of intrinsic pixels, any proportional **`2:1`** HD cape (`128x64`, `256x128`, `512x256`) maps accurately onto the `64:32` UV coordinate system. Non-`2:1` sheets (e.g., OptiFine `46x22`) distort/misalign.
  - **`.bbmodel` in both Parser & Mod (`BbModelParser.java:272-276`, `bbmodel.ts:138-142`):** Per-face `uv` rects normalize by `resolution.width` / `resolution.height`, supporting `128x64` or `256x128` cleanly. **Caveat:** `box_uv: true` (`BbModelParser.java:290-311`, `bbmodel.ts:154-184`) steps UV regions in geometry cube pixel units (`dx, dy, dz`), so HD textures using `box_uv: true` must declare virtual `resolution: {width: 64, height: 32}` rather than `{256, 128}`, otherwise UVs cover only 1/4 of the texture.
  - **Validation / Size Cap Mismatch:**
    - `src-tauri/src/skins.rs:107-117` enforces `64x64`/`64x32` and `256 KB` **only** on player skins (not Maple cosmetics).
    - `src-tauri/src/maple_auth.rs:58` allows `MAX_COSMETIC_ASSET_BYTES = 8 MiB` for Maple cosmetics, whereas `MapleCosmeticManager.java:97` caps downloads at **`MAX_COSMETIC_BYTES = 4 MiB`** and `BbModelParser.java:20` caps embedded base64 PNGs at **`MAX_EMBEDDED_PNG_BYTES = 2 MiB`** (`resolution` clamped `1..4096`). Assets between 4 MiB and 8 MiB pass Launcher Rust verification (`fetch_verified_cosmetic_asset` does not exist yet; `maple_auth.rs` defines the constant) and fail in Fabric Mod.

### 2.6 Are animated textures supported, and what exact formats are accepted?
- **Accepted Cosmetic Texture Format:** **Static 8-bit PNG only** (`\x89PNG\r\n\x1a\n`).
  - `BbModelParser.hasPngSignature` (`BbModelParser.java:23-25, 371-381`) and `MapleCosmeticManager.loadAssetBlocking` (`MapleCosmeticManager.java:414-418`) reject anything without the 8-byte PNG signature.
  - `src/core/bbmodel.ts:207` requires `^data:image/png;base64,` for embedded `.bbmodel` textures; `data:image/gif;base64,...` returns `null` (verified via live `parseBbModel`).
- **GIF Capes (`GIF87a` / `GIF89a`):**
  - **Fabric Mod:** **`NOT SUPPORTED`**. Rejected by PNG signature check (`MapleCosmeticManager.java:414`).
  - **Launcher Preview (`SkinModel.Cape`):** `Skins.tsx:333` only accepts `https:` URLs in `safeHttpsImageUrl` (note Tauri CSP `src-tauri/tauri.conf.json:27` blocks external `mapleclient.net`/CDN images). In unconstrained web-browser mode, Chromium's `background-image: url(...)` natively animates multi-frame `GIF89a` (empirically verified in Chromium screenshots `audit-gif-f1.png` and `audit-gif-f2.png` alternating orange frame `"1"` and purple frame `"2"`), though this is accidental browser behavior rather than intentional frame management.
- **Sprite-Sheet + `.mcmeta` Capes (e.g., `64x64` / `64x320` vertical strip):**
  - **Fabric Mod:** **`NOT SUPPORTED`**. No `.mcmeta` parser, no frame counter, no UV sliding/sub-texture upload exists; `MapleCosmeticManager.java:641-645` uploads one static `DynamicTexture`.
  - **Launcher Preview:** **`BROKEN`** (`SkinModel.tsx:160` squashes the entire vertical `64x64` strip into `64*s x 32*s` CSS px, rendering frame 1 squeezed into the upper half and frame 2 leaking at the bottom — verified visually in Chromium `audit-capes-back.png` Panel 3b).
- **`.bbmodel` Keyframe Animations (`animations` array & `textures[].frame_time`):**
  - **Both Launcher & Fabric Mod:** **`NOT SUPPORTED`**. Neither `BbModelParser.java` nor `src/core/bbmodel.ts` parses `"animations"` or texture frame metadata (verified by running `parseBbModel` on `maple_test_wings.bbmodel`). Note `AssetManager.java:254` permits `.gif`/`.mcmeta` only for UI loading assets, not player cosmetics.

### 2.7 Does the launcher preview use the same rendering logic as the in-game mod?
**NO.** They are completely independent renderers (`src/components/SkinModel.tsx` pure CSS 3D `<span>` transforms + `src/core/bbmodel.ts` vs. `MapleCosmeticLayer.java` JOML `Quaternionf` + `VertexConsumer` + `BbModelParser.java`), with the following verified parity divergences:

| Behavior / Feature | Fabric Mod (`BbModelParser.java` + `MapleCosmeticLayer.java`) | Launcher Preview (`bbmodel.ts` + `SkinModel.tsx`) | Parity Verdict |
| --- | --- | --- | --- |
| **Rendering Pipeline** | OpenGL/RenderTypes `entityTranslucent` + `VertexConsumer` | Pure CSS 3D DOM elements (`transform-style: preserve-3d`) | Divergent (separate codebases) |
| **`.bbmodel` Cube & Group Rotation Signs** | `rotationZYX(-rz, +ry, -rx)` -> exact `0.000000` match for `diag(1,-1,1)` reflection (`MapleCosmeticLayer.java:238-241`) | `rotDeg: [-rotBb[0], -rotBb[1], rotBb[2]]` (`bbmodel.ts:196, 276`) -> **`0.469` matrix error** vs true `diag(1,-1,-1)` CSS reflection (`[+rx, -ry, -rz]`). Inverts X and Z tilts relative to Minecraft | **Bug in Launcher (`bbmodel.ts`)** |
| **Per-Face UV Rotation (`0/90/180/270`)** | Implemented via `FaceUv.shiftedCorner()` (`BbModel.java:148-165`, `BbModelParserTest.java:89-91`) | Parsed into `BbFaceRect.rotation` (`bbmodel.ts:127`) but **completely ignored** by `BbCubeView` (`SkinModel.tsx:214-253`) | **Missing in Launcher** |
| **Mirrored UVs (`u > u2` / `mirror_uv`)** | Supported via signed quad vertex UVs (`BbModel.java:132-168`) | Broken (`Math.min`/`Math.max` swaps `uMin`/`uMax` in `SkinModel.tsx:223-226`, erasing horizontal flip) | **Missing in Launcher** |
| **Simultaneous Multi-Cosmetic Preview** | Renders all equipped `.bbmodel` cosmetics on player (`cosmeticsForPlayer`) | `SkinFigure` takes single `cosmeticModel` prop (`SkinModel.tsx:374`) | **Missing in Launcher** |
| **Wing Flap & `.bbmodel` Cape Sway** | Procedural `WING` flap + `CAPE` pitch (`MapleCosmeticLayer.java:125-169`) | CSS `Cape` sways, but `.bbmodel` capes & wings stay static on `"body"` | **Missing in Launcher** |
| **Remote HTTPS Asset Loading** | `MapleBridgeClient.fetchVerifiedAsset` downloads & SHA-256 checks HTTPS URLs | Tauri CSP (`tauri.conf.json:27`) blocks `fetch(url)` and external `img-src`; no verified Rust asset proxy command (`fetch_verified_cosmetic_asset`) exists in `src/api/client.ts` | **Blocked in Desktop Tauri** |

---

## 3. Test Assets & Observed Verification Results

All tests were performed with four original programmatic test assets (no third-party paid assets):
1. **`cape_static_64x32.png`** (`64x32` RGBA PNG: orange `#F97316` outer face `(1,1,10x16)` with white border and upright `"F"`, teal inner face `(12,1,10x16)`, color-coded 1px side/top/bottom edges).
2. **`cape_hd_256x128.png`** (`256x128` 4x HD RGBA PNG: indigo gradient, `1px` corner checkerboard, sharp `"HD"` glyph, 53% alpha cyan aura border, `alpha=0` notched lower corners).
3. **`cape_animated.gif`** (`64x32` 2-frame looping `GIF89a` toggling orange `"1"` / purple `"2"` at 350ms) and **`cape_spritesheet_64x64.png` + `.mcmeta`** (`64x64` vertical 2-frame PNG sprite sheet).
4. **`maple_test_wings.bbmodel`** (`format_version: 4.10`, `resolution: 32x32`, `right_wing` & `left_wing` bone groups, embedded `32x32` RGBA translucent PNG, `south` face `rotation: 90`, and a Blockbench `"animations"` block).

| Test Asset | TypeScript Parser / Domain Check (`tsx` & `vitest`) | Headless Chromium Launcher Preview (`http://localhost:3000` `SkinFigure`) | Fabric Mod (`MapleCosmeticManager` / `MapleCosmeticLayer`) |
| --- | --- | --- | --- |
| **1. `cape_static_64x32.png`** | `npm test` (`tests/skinCape.test.tsx`) passed. `hasVerified3dModelAsset` = `false` for standalone PNG cape. | **Rendered cleanly** (`audit-capes-back.png`, `audit-capes-side.png`): upright `"F"`, exact edge colors, flush upper-back attachment, outward walk sway. External CDN blocked in Tauri CSP. | **Code check:** Rejected/ignored by `isEligible3dCosmetic` (`modelFormat !== "bbmodel"`). Runtime execution `NOT VERIFIED` in-container. |
| **2. `cape_hd_256x128.png`** | Standalone PNG rejected by `hasVerified3dModelAsset`. | **Rendered cleanly** (`audit-capes-back.png`): crisp `1px` checkerboard & `"HD"` glyph, translucent cyan aura & `alpha=0` corner notch preserved. External CDN blocked in Tauri CSP. | **Code check:** Standalone PNG ignored; RGBA transparency + HD resolution supported only if wrapped in `.bbmodel`. Runtime `NOT VERIFIED`. |
| **3a. `cape_animated.gif`** | `parseBbModel` returned `textureDataUrl: null` when embedded as `data:image/gif;base64,...`. | **Animated in Chromium web mode** (`audit-gif-f1.png` purple `"2"` -> `audit-gif-f2.png` orange `"1"` via `SkinFigure.Cape`), accidental browser behavior; blocked by Tauri CSP & `.bbmodel` parser. | **`NOT SUPPORTED`:** Fails `BbModelParser.hasPngSignature` (`MapleCosmeticManager.java:414`). Runtime `NOT VERIFIED`. |
| **3b. `cape_spritesheet_64x64.png` + `.mcmeta`** | No `.mcmeta` or sprite-sheet logic in `src/`. | **Visually broken** (`audit-capes-back.png` Panel 3b): 2-frame vertical sheet squashed 2x into `64x32` box showing `"1"` above clipped purple `"2"`. | **`NOT SUPPORTED`:** Uploads whole `64x64` sheet as one static texture; `.mcmeta` ignored. Runtime `NOT VERIFIED`. |
| **4. `maple_test_wings.bbmodel`** | `parseBbModel` parsed 4 cubes, 2 `"body"` groups, `resW/H=32`, and `south.rotation=90`; dropped `"animations"` (`"animations" in parsed === false`). Math check proved `[-rx,-ry,+rz]` error = `0.469` vs exact `0.0`. | **Rendered 3D translucent wings on back** (`audit-capes-back.png` Panel 4), but `right_spar` (`rotBb=[0,0,12]`) tilted **upward** instead of downward (Z-sign bug), wings stayed rigid during `idle` pose, and `rotation: 90` on `south` face was ignored. | **Code check:** `BbModelParser` parses groups, cubes, `south.rotation=90`, embedded PNG (`BbModelParserTest` / `MapleCosmeticManagerTest` / `MapleScreenshotTest`); drops `"animations"`. Runtime `NOT VERIFIED` in-container. |

---

## 4. Exact Gaps Required for Full Support

1. **Dedicated PNG / HD Cape Pipeline in Fabric Mod:**
   - Either add a dedicated `MapleCapeLayer` (supporting standard `64x32` and proportional `2:1` HD PNG capes attached with vanilla cloak inertia or `MapleCosmeticLayer.CAPE` pitch, suppressing overlapping vanilla `CapeLayer` when active), **or** synthesize a `BbModel` cape mesh in `MapleCosmeticManager` when `kind` is cape/cloak and `textureUrl` is verified without `modelUrl`.
2. **Sprite-Sheet / Animated Cape Support:**
   - **Fabric Mod:** Parse `.mcmeta` animation metadata (or website-supplied `frameTimeMs`/`frameCount`/`frameHeight` metadata on cosmetic payloads), split vertical PNG sprite strips (or decode multi-frame WebP/APNG/GIF into frame textures), and cycle `Identifier` frames or UV `v` offsets by `ageInTicks` on the render thread.
   - **Launcher Preview:** Add sprite-sheet frame stepping (`background-size` scaled by `frameCount` + stepped `background-position-y`) to `SkinModel.Cape` and `.bbmodel` face rendering.
3. **Launcher Preview Geometry & Animation Parity (`src/core/bbmodel.ts` & `SkinModel.tsx`):**
   - Fix `bbmodel.ts:196, 276` rotation sign mapping from `[-rotBb[0], -rotBb[1], rotBb[2]]` to `[rotBb[0], -rotBb[1], -rotBb[2]]` so CSS 3D tilts match Blockbench and `MapleCosmeticLayer`.
   - Apply `BbFaceRect.rotation` (`0/90/180/270`) and negative UV `scaleX(-1)`/`scaleY(-1)` mirroring in `BbCubeView` (`SkinModel.tsx:214-253`).
   - Support an array of simultaneous `cosmeticModels` on `SkinFigure` and add `.bbmodel` `"cape"` / `"wing"` procedural sway/flap classes matching `MapleCosmeticLayer`.
4. **Desktop Tauri Asset Delivery & Size Cap Alignment:**
   - Add a Rust-side verified cosmetic asset proxy command (returning `data:` PNG / `.bbmodel` JSON after `ALLOWED_ASSET_HOSTS` + `SHA-256` verification) rather than relying on direct browser `fetch()`/`<img>` blocked by `src-tauri/tauri.conf.json:27` CSP.
   - Align `MAX_COSMETIC_BYTES` between `src-tauri/src/maple_auth.rs` (`8 MiB`) and `MapleCosmeticManager.java` (`4 MiB`), and execute `./gradlew test`, `./gradlew runClientGameTest -Dmaple.worldTests=true`, and `cargo test --lib` on a Java 21 + Rust runner to verify in-game rendering visually.
