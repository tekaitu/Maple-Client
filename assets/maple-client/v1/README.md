# Maple UI asset pack v1

Original, reusable Maple artwork (`#E25303` ember palette) for the Fabric companion (`maple_core`). All imagery is UI art or texture; no complete interface screenshots or third-party client assets are used. The icon atlas source is kept separately in `assets/maple-client/source/icons/ui-symbols.svg`; PNGs in this version directory are generated outputs. `tools/AssetPackGenerator.java` renders the atlas at native 1×, 2× and 4× density, copies the files to the bundled Fabric fallback, and updates both SHA-256 manifests. The desktop launcher embeds and verifies the versioned pack into `<gameDir>/maple/assets/`; Fabric chooses the smallest suitable icon atlas for the actual framebuffer-to-GUI ratio and uploads only that selected variant. Bundled fallbacks keep offline launches seamless.

| Asset | Source size | Required | Use |
|---|---:|---|---|
| `icons/maple-mark.png` | 256 × 256 | Yes | Official Maple leaf mark texture |
| `icons/ui-symbols.png` | 1024 × 256 (64 px cells) | Yes | 16 original Maple symbols at 1× density |
| `icons/ui-symbols@2x.png` | 2048 × 512 (128 px cells) | Optional | Native 2× render for high-density surfaces |
| `icons/ui-symbols@4x.png` | 4096 × 1024 (256 px cells) | Optional | Native 4× render for larger icons and high-DPI surfaces |
| `backgrounds/main-menu-ambient.png` | 2048 × 1152 | Yes | Cropped-to-cover title and shared Maple screen backdrop |
| `backgrounds/dashboard-ambient.png` | 1600 × 900 | Yes | Subtle ember orbital light accents on Dashboard |
| `textures/glass-panel-frame.png` | 96 × 96 | Yes | Nine-slice panel border and glass highlights |
| `textures/button-states.png` | 384 × 64 | Yes | Three 128 × 64 nine-slice idle, hover, and active states |
| `animations/loading-ring.png` | 512 × 64 | Yes | Eight 64 px ember loading frames |
| `illustrations/empty-library.png` | 640 × 384 | Yes | Functional empty-results state in Mods |
| `illustrations/featured-card.png` | 640 × 360 | No | Local Maple spotlight backdrop when offline or unconfigured |
| `illustrations/empty-servers.png` | 256 × 256 | No | Clean empty-rail illustration when no servers are saved |
| `illustrations/empty-social.png` | 320 × 200 | No | Clean empty-conversation illustration in Social |
| `fonts/inter-regular.ttf` | TTF | No | Inter Regular under SIL OFL 1.1 (`fonts/OFL-Inter.txt`) |
| `fonts/inter-semibold.ttf` | TTF | No | Inter SemiBold under SIL OFL 1.1 (`fonts/OFL-Inter.txt`) |

The generated UI art is original and has no third-party asset license. The official Maple leaf mark (`icons/maple-mark.png`) is the project's supplied logo and is never tinted by the renderer. Inter regular and semibold are distributed under the SIL Open Font License; the license text is included in `fonts/OFL-Inter.txt` and in the mod resources. The canonical runtime pack is `assets/maple-client/v1/`; editable artwork remains outside that pack. Each manifest entry records exact size and SHA-256; a byte-for-byte fallback ships both inside `maple_core` and inside the Maple Launcher executable.
