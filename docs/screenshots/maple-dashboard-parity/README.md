# Maple dashboard rendering parity

The dashboard now has one logical-coordinate layout and visual handoff shared by the Java fallback and Rust component tree. These captures were produced by Minecraft 1.21.11 client GameTests with the same 1920×1080 window, fixture data, UI settings, and Maple theme. The Java fallback was run with the native path explicitly disabled; the native run loaded the Windows release DLL from Maple-UI.

## Shared specification

[`MapleDashboardDesign`](../../../fabric-mod/src/core/java/dev/mapleclient/core/theme/MapleDashboardDesign.java) owns responsive geometry, typography roles, radii, spacing, and dashboard palette values in Minecraft logical GUI coordinates. Both renderers consume the same hero/action/card/session/featured rectangles and palette. The FFI contract carries 18 rectangles (72 floats) and 22 palette values.

The dashboard also sends the already measured and ellipsized hero description to Rust. Both paths use Maple's packaged small/body/display faces as semantic roles with their native 9px line box; the host font adapter no longer scales those faces a second time. The Rust action cards and info rows use the same medium face weight as Java. Primary button fill, hover/pressed blend, rim, corner/border treatment, and the hero accent stripe now follow the same Maple tokens.

## What caused the mismatch

- The Rust dashboard had its own layout while Java independently calculated columns, card heights, and featured-server placement.
- Rust text sizes were scaled again after selecting Maple's pre-sized font faces, which changed text widths and clipping.
- Action card and session-row text weights differed between paths.
- Primary-button alpha, hover/press blending, and border width differed.
- The native hero lacked Java's orange accent stripe, and Rust received an unellipsized hero description at narrow GUI sizes.

## Captures

Raw captures are in [`native/`](native/) and [`fallback/`](fallback/). The matching images below put native Rust on the left and Java fallback on the right. The screenshot basenames identify their GUI scale or interaction state.

| View | Comparison |
|---|---|
| Dashboard, GUI scale 1 | [dashboard-gui1-side-by-side.png](dashboard-gui1-side-by-side.png) |
| Dashboard, GUI scale 2 | [dashboard-gui2-side-by-side.png](dashboard-gui2-side-by-side.png) |
| Dashboard, GUI scale 3 | [dashboard-gui3-side-by-side.png](dashboard-gui3-side-by-side.png) |
| Dashboard, GUI scale 4 | [dashboard-gui4-side-by-side.png](dashboard-gui4-side-by-side.png) |
| Dashboard keyboard focus | [dashboard-keyboard-focus-side-by-side.png](dashboard-keyboard-focus-side-by-side.png) |
| Dashboard primary-action hover | [dashboard-hero-hover-side-by-side.png](dashboard-hero-hover-side-by-side.png) |
| Title screen, GUI scale 1 | [title-gui1-side-by-side.png](title-gui1-side-by-side.png) |
| Title screen, GUI scale 2 | [title-gui2-side-by-side.png](title-gui2-side-by-side.png) |
| Title screen, GUI scale 3 | [title-gui3-side-by-side.png](title-gui3-side-by-side.png) |
| Title screen, GUI scale 4 | [title-gui4-side-by-side.png](title-gui4-side-by-side.png) |

The title screen implementation was not changed. The title comparison checks that the panorama, Maple leaf, player skin, and title controls remain the same between native availability and Java fallback.

## Verification

- Maple-UI: `cargo test --workspace`, strict Clippy, and `cargo build --workspace --release`.
- Maple Client: `gradlew check build --no-daemon`.
- Minecraft runtime: `runClientGameTest` was executed once with `MAPLE_DASHBOARD_CAPTURE=1` and `-Dmaple.ui.test.path=native`, then again with `-Dmaple.ui.test.path=fallback -Dmaple.ui.native.disable=true`.
- Both runs used the same dashboard capture test, fixture, screen dimensions, and GUI-scale sequence. The focus capture waits for the Java header's focus transition to settle after tabbing to the hero action.

### Pixel comparison

The comparison images are generated directly from the raw PNGs. Each dashboard capture is 1920×1080; the title and dashboard interaction captures use the same 1920×1080 and 1280×720 conditions respectively. Changed-channel percentage and mean absolute RGB channel error (MAE) compare RGB channels in the raw image pair.

| Capture | Changed RGB channels | MAE |
|---|---:|---:|
| Dashboard GUI 1 | 0.129% | 0.1846 |
| Dashboard GUI 2 | 0.508% | 0.7190 |
| Dashboard GUI 3 | 1.162% | 1.6375 |
| Dashboard GUI 4 | 1.531% | 1.9420 |
| Dashboard keyboard focus | 2.590% | 1.8081 |
| Dashboard primary-action hover | 2.147% | 1.6626 |
| Title GUI 1 | 0.000% | 0.0000 |
| Title GUI 2 | 0.000% | 0.0000 |
| Title GUI 3 | 0.000% | 0.0000 |
| Title GUI 4 | 0.000% | 0.0000 |
