# Maple UI asset pack v1

Original, reusable Maple artwork (`#E25303` ember palette) for the Fabric companion (`maple_core`). All imagery is UI art or texture; no complete interface screenshots or third-party client assets are used. Sources are generated reproducibly by `tools/AssetPackGenerator.java`. The desktop launcher embeds and verifies these assets into `<gameDir>/maple/assets/` before launch, and `AssetManager` verifies/syncs them locally with bundled classpath fallbacks so offline launches remain seamless. SVG is retained as editable source for the icon atlas; Minecraft's GUI renderer does not consume SVG directly.

| Asset | Source size | Required | Use |
|---|---:|---|---|
| `icons/maple-mark.png` | 256 × 256 | Yes | Official Maple leaf mark texture |
| `backgrounds/main-menu-ambient.png` | 2048 × 1152 | Yes | Cropped-to-cover title and shared Maple screen backdrop |
| `backgrounds/dashboard-ambient.png` | 1600 × 900 | Yes | Subtle ember orbital light accents on Dashboard |
| `textures/glass-panel-frame.png` | 96 × 96 | Yes | Nine-slice panel border and glass highlights |
| `textures/button-states.png` | 384 × 64 | Yes | Three 128 × 64 nine-slice idle, hover, and active states |
| `icons/ui-symbols.png` | 1024 × 256 | Yes | 16 × 64 px symbols with neutral, ember, dark, and amber rows |
| `animations/loading-ring.png` | 512 × 64 | Yes | Eight 64 px ember loading frames |
| `illustrations/empty-library.png` | 640 × 384 | Yes | Functional empty-results state in Mods |
| `illustrations/featured-card.png` | 640 × 360 | No | Local Maple spotlight backdrop when offline or unconfigured |
| `illustrations/empty-servers.png` | 256 × 256 | No | Clean empty-rail illustration when no servers are saved |
| `illustrations/empty-social.png` | 320 × 200 | No | Clean empty-conversation illustration in Social |
| `fonts/inter-regular.ttf` | TTF | No | Inter Regular under SIL OFL 1.1 (`fonts/OFL-Inter.txt`) |
| `fonts/inter-semibold.ttf` | TTF | No | Inter SemiBold under SIL OFL 1.1 (`fonts/OFL-Inter.txt`) |

The generated UI art is original and has no third-party asset license. The official Maple leaf mark (`icons/maple-mark.png`) is the project's supplied logo. Inter regular and semibold are distributed under the SIL Open Font License; the license text is included in `fonts/OFL-Inter.txt` and in the mod resources. The canonical external source is the `tekaitu/Maple-Client` `main` branch (`assets/maple-client/v1/`). Each manifest entry records exact size and SHA-256; a byte-for-byte fallback ships both inside `maple_core` and inside the Maple Launcher executable.
