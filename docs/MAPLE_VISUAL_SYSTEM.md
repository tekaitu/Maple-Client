# Maple Client visual system

Maple's interface uses a quiet forest palette, warm bone text, and the official maple leaf as its signature. `#E25303` marks the main action and small active indicators; green carries healthy and enabled states. Surfaces stay opaque and calm so Minecraft content and launcher artwork remain legible.

## Shared rules

- Use forest graphite for application surfaces, warm off-white for primary text, and sage for secondary text and healthy state.
- Reserve Maple orange for the primary action, a selected marker, or a small accent. Do not fill every selected row or card with orange.
- Use a compact shape scale: 5 px controls, 8 px cards, 10 px panels, 12 px dialogs in game; the launcher uses 8 px controls and 12–16 px panels.
- Keep typography in Plus Jakarta Sans in the launcher and Maple's existing in-game font system. Use JetBrains Mono for technical values and Minecraft version identifiers.
- Draw icons in Maple's own set (`fabric-mod/tools/icons`), which the game and the launcher share. Keep the official Maple mark and licensed third-party marks as supplied image assets.
- Write labels in sentence case, without small caps headings above titles, and join facts with commas.
- Use restrained state motion and disable transitions under `prefers-reduced-motion` or the launcher's reduced-motion setting.
- Keep Minecraft's existing title-screen background and leave gameplay HUD surfaces transparent where their widget design calls for it.

## Implementation

- Launcher color, spacing, radii, typography, and state tokens live in `src/styles/tokens.css`; the components that match the Website (buttons, cards, menus, inputs, page headers) live in `src/styles/maple-kit.css`, which is loaded last.
- The launcher shows icons with `components/Icon.tsx`, from sheets drawn for each size. Cosmetics and wardrobes: `docs/LAUNCHER_COSMETICS.md`. Company marks stay in `BrandIcon`, sourced from `src/assets/brand`.
- In-game product geometry and palette live in `MapleDesignTokens`, `Brand`, `Appearance`, and `MapleTheme` under `fabric-mod/src/core/java/dev/mapleclient/core/theme`.
- `MapleChrome`, `MapleScreen`, and `ClickGuiLayout` consume the shared in-game spacing and width tokens. Each screen keeps its own layout and Minecraft rendering backend.
- The mod menu shows at most three module cards per row at the native Minecraft GUI scale. Enabled state uses sage and a small orange indicator rather than a full orange footer.

The launcher and game render through different systems, so token names are parallel rather than generated from a cross-runtime dependency. This keeps the Core independent of browser, Tauri, and Minecraft classes.
