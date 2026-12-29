# Maple in-game UI architecture

Status: 2026-12-28. This describes what the code does now, what was measured, and where it should go next.

## How a frame is made

1. **Core** (`src/core`, Java 8 bytecode, no Minecraft or loader dependency) owns themes, tokens, dashboard content, dashboard geometry, shape construction and the type scale.
2. **Maple-UI** (Rust, separate repository) owns the component tree: focus, input, animation and state. It paints into a compact byte stream.
3. **`UiFrame`** (Core) is the only reader of that stream. It validates the whole frame before drawing any of it, keeps the decoded commands while the bytes do not change, and always closes clips.
4. **`UiFrameHost`** (Core interface) is what a Minecraft version implements: a `Canvas`, text, gradients, and the optional blur, texture and host-widget commands.

| Per version | 1.21.11 | 1.8.9 |
| --- | --- | --- |
| Host | `McUiFrameHost` on `McCanvas` / `GuiGraphics` | `LegacyCanvas`, one texture and one vertex batch |
| Text | Minecraft font engine with Inter | Inter rasterized by Java2D at the display's pixel size (`LegacyFont`) |
| Region blur | Yes | No; surfaces keep their tint and border |
| Textures, HUD host widgets | Yes | Yes |
| Game data for widgets (`ModContext`) | `ClientModContext` | `LegacyModContext` |
| Without the native library | Separate Java widgets (`MapleComponentKit`) | "Unavailable" message |

Animation time comes from `UiClock` in real seconds. Before this, modern screens passed Minecraft's tick delta where seconds were expected.

### Contracts between the repositories

JNI links by method name only, so a parameter mismatch still loads. This happened: the HUD editor's Rust export had no palette parameter, read the colour array as the text measurer, and every label measured zero wide. Three things now guard the boundary:

- the native API version (currently **11**: it adds the title background), checked at load;
- `jni_signatures.txt`, generated from the Rust exports and checked against each adapter's Java declarations (`JniContractTest`);
- `all_commands.hex`, one frame with every draw command, written by Rust and decoded by `UiFrameTest`.

When either file changes, copy it from Maple-UI in the same change.

## Measurements

Linux container, software OpenGL (llvmpipe), 1280×720, GUI scale 2. Use these to compare before and after, not as player frame times; no GPU hardware was tested.

| 1.8.9 Dashboard, whole `render()`, 300 frames after 300 warm-up | Before | After |
| --- | --- | --- |
| GL draws per frame | 541 | 2 |
| CPU time, median | 1.00 ms | 0.50 ms |
| CPU time, p95 | 1.46 ms | 0.72 ms |
| Java allocation per frame | 4.7 KB | 9.2 KB |

Allocation went up because glyph lookups box their keys; it is small, and worth removing when text moves to more screens. Opening the Dashboard 16 times left one native tree and an unchanged texture count.

| 1.21.11 Dashboard body, 20-frame windows in the GameTest | Before | After |
| --- | --- | --- |
| CPU time, median (range over the last five windows) | 0.44–0.58 ms | 0.48–0.54 ms |
| Java allocation per frame | about 120 KB | about 120 KB |

The modern change is neutral within noise. The largest costs on 1.21.11 are the Java screens, from the suite's own `[maple-perf]` lines (1280×720, GUI scale 2):

| Screen | Draw operations per frame | CPU time, average |
| --- | --- | --- |
| Mods menu | 1016 | 3.2 ms |
| FPS settings | 797 | 2.0 ms |
| Profiles | 458 | 1.0 ms |

The Mods menu, its settings and the profiles have since moved to the shared tree; the feature tracker has the new figures.

Native engine alone (JNI, tree, paint, encode, decode; a plain timing loop on Java 8 and 21): 6–7 µs per frame. On an idle Dashboard every frame's bytes were identical. The engine is not the bottleneck; expanding shapes and text into Minecraft draws is.

## Findings

1. **Sharing was real for the tree but not for drawing.** Two decoders and two shape renderers had drifted apart. Fixed: one reader and one set of shapes.
2. **Every native screen still exists twice.** The Dashboard and HUD editor have a Rust and a Java version. The HUD editor now runs on 1.8.9 too. The Mods screen has a Rust version used by 1.8.9, and 1.21.11 still uses its Java one. All other screens (Social, Wardrobe, Title, Servers) are Java only and are not available on 1.8.9.
3. **The reason for the Java copies was distribution.** No Maple-Client workflow passed a native library to the mod build, so a CI build could only show the Java version. This is step 1 of the roadmap and is now in place; see "Shipping the library".
4. **Layout is specific to one screen.** The Dashboard passes 72 floats computed in Core. The Rust engine already has row and column layout, but no production Dashboard uses it.
5. **Styling is a palette, not a system.** Component states are colour choices in Rust code, and a missing role silently fell back to a default (the grey disabled cards).
6. **Game tests do not catch visual defects.** The HUD editor passed while its labels were cut off. Screenshots need looking at, or text-fit assertions.

## HUD widgets

A widget is written once in Core against `ModContext` (what the game knows) and `Canvas` (how to draw). `CoreWidgets` registers them all, and `HudEditorModel` connects them to the editor. A Minecraft version supplies only the two interfaces, the attack and tick hooks, and the key bindings. No widget has version-specific code; Friends is the one exception and is on hold.

Current features and their checks are in [the feature tracker](../FEATURE_PARITY.md).

## Direction

### Decision: keep the engine, ship it everywhere, then remove the Java copies

Taken on 2026-12-28 while this work is still on a branch, so it can change before a release. The trade-off accepted: a native file per platform to build, ship and possibly get past antivirus software, in exchange for one menu codebase without rewriting the engine.

| | A. Keep Rust and ship it on every platform (chosen) | B. Port the engine to Java 8 Core |
| --- | --- | --- |
| New screen | Written once, works on every version | Written once, works on every version |
| Cost to get there | CI wiring; then remove fallbacks screen by screen | Rewrite the tree, components and their tests first |
| Risk | An unsupported platform or a blocked DLL has no Maple menus, so vanilla menus must stay reachable | A long period with two engines |
| Speed | Measured: 6–7 µs | Unknown; unlikely to matter at this size |

Measured speed does not justify native code by itself. A wins because the engine exists, is tested, and is already built for three platforms.

### What moves to Rust, and what does not

Checked again in December 2026, after the drawing cost was reduced:

- The engine takes 0.006 to 0.007 ms of a menu frame. A page as a whole takes 0.06 to 0.3 ms, nearly all of it for turning commands into Minecraft's own text and shapes, which only Java can do. Moving more of the existing drawing would add calls across the boundary and save nothing measurable.
- A page is worth moving when that ends a second version or brings it to 1.8.9, not for speed. Friends and the wardrobe are the ones left; both wait for services that 1.8.9 does not have yet.
- **Moved: the title background** (`maple-ui-scenery`). Leaves, flickering lights, sparks on the water and the depth between the layers are computed there. It is new, so there is nothing to keep twice: without the library the same three pictures are shown at rest. One call per frame fills an array that is reused, with at most 64 quads, so nothing is allocated on the way. Both Minecraft versions only draw the quads.
- **Moved: reading cosmetics** (`maple-ui-cosmetics`). A Blockbench model or a cape picture is read once, beside the game, into corners that are already turned and in Minecraft's axes; the game only moves them with the player and draws them. The Java reader is gone, so there is one set of rules, and no second version is kept: without the library a cosmetic says "Unavailable" and the player looks as in Minecraft. Measured on 1.21.11 with 256 cubes: preparing one player fell from 122 to 68 µs per frame and from 72 KB to nothing allocated. A cape with 128 frames no longer stops the game's thread for 42 to 54 ms while its picture is read; reading itself is not faster.
- **Not moved: the raised layers of 3D skins** (`SkinShape`). They cost 0.3 ms per new skin on the game's thread. Building them on a background thread removes that wait without a second language, so that is what both versions do; the flat layer shows until the shape is ready.
- **Not moved: reading and scaling the icons and pictures.** The files are read beside the game, and the Java screens need them too. Only the pictures that Maple draws are read, and they live on the graphics card alone. The small icons are still scaled on the game's thread the first time each size is shown.

### Shipping the library

- `fabric-mod/maple-ui.ref` pins the Maple-UI commit. `maple-ui-native.yml` builds it for Windows x86-64, Linux x86-64, and macOS on Intel and Apple silicon, and reuses the result until the pin changes. After changing Maple-UI, update the pin and the two contract fixtures together.
- The macOS libraries are cross-compiled on Linux, so a shortage of macOS machines cannot block a build. A separate job that nothing waits for loads them on real Macs when one is free.
- Release builds pass `-PmapleUiNativeDir`; a missing platform fails the build. Local builds can pass one library with `-PmapleUiNativeFile`.
- `PackagedLibrary` copies the library to `config/maple-client/native/<sha-256>/` in the game folder, reuses it only when its contents match, and removes older versions.
- If the library is missing, blocked, damaged or has another API version, 1.21.11 uses its Java screens and 1.8.9 shows its "unavailable" message. A Java screen may only be removed once the native version has shipped and proven reliable, and Minecraft's own menus must stay reachable without it.
- The libraries are not code-signed. Other platforms, such as Windows and Linux on ARM, use the fallback.

### Styling

Build a small typed style system in Maple-UI, without a CSS parser or a browser:

- **Roles, not colours.** Components ask for `surface.disabled` or `text.on-backdrop`. A theme must define every role; a missing one fails a test instead of falling back.
- **Variants and states.** Each component has a style table keyed by variant and state (hover, pressed, focused, disabled), resolved once per theme change and cached.
- **Flex layout for screens.** Use the engine's row and column layout for new screens and replace the 72 floats. If wrapping or grids become necessary, [Taffy](https://github.com/DioxusLabs/taffy) provides flexbox, block and grid layout without styling or rendering; adopt it only when a screen needs it.
- **Text styles** come from one scale (`UiType` in Core).

A stylesheet format only becomes worthwhile if themes are edited outside the code.

### Roadmap

| Step | Why now | Risk |
| --- | --- | --- |
| 1. Ship Maple-UI libraries with the mod for each platform (built, awaiting release) | Unlocks everything after it; without it players never see this engine | Medium: signing, antivirus |
| 2. Shared header and navigation, on 1.8.9 too | 1.8.9 has an empty strip where the header belongs | Low |
| 3. Style roles and state tables | Must exist before more screens move | Low |
| 4. Move Settings and Mods to the shared tree, and enable them on 1.8.9 (done) | The most used screens | Medium |
| 5. Batch and cache drawing on 1.21.11 (the Mods menu fell from 1021 operations to 455 with step 4; 120 KB per Dashboard frame) | Largest measured cost | Medium |
| 6. HUD editor on 1.8.9 (done), then Social and Wardrobe | Largest screens | High |
| 7. Remove each Java copy once its shared screen has shipped | Ends double maintenance | Low after step 1 |

## Verification of the first milestone

Later checks are in [the feature tracker](../FEATURE_PARITY.md).

| Check | Result |
| --- | --- |
| Maple-UI `fmt`, clippy with warnings denied, workspace tests | Passed (95 tests) |
| 1.21.11 `check` (Core on Java 8, unit tests, artifact isolation) | Passed |
| 1.21.11 GameTest: Dashboard native, Dashboard Java fallback, HUD editor native | Passed; a sample of the captures inspected by eye |
| 1.21.11 full GameTest suite, native | **Fails** at "Rust button receives keyboard focus" near the end. The same check passes when its section runs alone, and the unchanged build fails at the same place. Cause not found |
| 1.21.11 in-world GameTests | **Not verified.** The test world times out while loading on the software-rendered test machine. The unchanged build stalls at the same point; its shutdown helper deadlocked there, which is fixed |
| 1.8.9 `build verifyLegacyArtifact` | Passed |
| 1.8.9 in the real client: GUI scales 1–4 at 1920×1080, Auto at 854×480, Tab, Enter, hover, click, disabled card, Escape, 16 reopenings | Driven by script, captures inspected by eye |
| 1.8.9 dark theme and Minecraft font option | Captures inspected by eye |
| Arabic text on 1.8.9 | **Not tested** |
| 1.8.9 while in a world | **Not tested** |
| Packaged library loads, 1.21.11 and 1.8.9 on Linux | Passed in the real client |
| Damaged packaged library on 1.21.11 | Falls back to the Java screens; Dashboard GameTest passed |
| Library loading inside Minecraft on Windows and macOS; real GPU | **Not tested** |

| 1.8.9 before | 1.8.9 after |
| --- | --- |
| ![Before](../multiversion/screenshots/legacy-1.8.9-dashboard-before-1280x720.png) | ![After](../multiversion/screenshots/legacy-1.8.9-dashboard-after-1280x720.png) |
