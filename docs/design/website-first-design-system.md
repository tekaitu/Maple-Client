# Website-first Maple design system

The canonical tokens live in `Maple-Website/src/design/maple-design-tokens.json`. The Website remains the authority for visual identity and theme semantics. Numeric dimensions are independently defined for Website, Launcher and Minecraft; Minecraft does not scale Website control sizes to fit the game.

## Current mapping

- Launcher Light: Website cream `#FFF3EC`, white surfaces, `#0F172A` ink, and `#E25303` primary actions.
- Launcher Dark and Minecraft Dark: Website charcoal `#0D0D0F`, `#19191D` surfaces, warm ivory text, and the Website's muted ember `#C65A24` accent ramp.
- Forest: optional legacy palette, not the ecosystem default.
- Fonts: launcher uses the Website Plus Jakarta Sans family and JetBrains Mono; Minecraft retains its packaged Inter TTF and host text metrics because the Website font is not shipped as a Minecraft-compatible font asset. Both roles keep the same clear small/body/display hierarchy.
- Geometry: the token source has separate Website, Launcher and Minecraft spacing, radii, controls, type scales and layout limits. Minecraft controls use 24/28/36 logical GUI units, 9/9/12 radius levels and Minecraft text metrics. GUI scale changes framebuffer pixels per logical unit; it does not change the layout contract.
- Focus: 2px accent outline with 2px offset; transitions use Website 150ms/200ms timing and reduced-motion handling remains in place.

## Regenerating consumers

From the Maple-Website checkout:

```sh
node scripts/generate-design-tokens.mjs --client-dir ../Maple --ui-dir ../Maple-UI
```

This refreshes `src/styles/maple-website-tokens.css`, `MapleWebsiteTokens.java`, and Maple-UI's generated Rust token module. Do not edit these generated files by hand. Run launcher and client tests after changing the token contract.

## Platform adaptation

React, Java and Rust keep their own component and rendering implementations. They share semantic names and theme values, while each platform owns its numerical dimensions. Minecraft dashboard geometry lives under `platforms.minecraft.dashboard`; the generated Java specification supplies the same geometry and palette to the Java fallback and Rust FFI path. Minecraft-specific font metrics, scaling, clipping and lifecycle stay in the client adapter.

The Minecraft dashboard capture covers GUI scales 1–4 at 1920×1080 and a compact 854×480 / GUI 3 case. Native and fallback captures use the same fixture, window sizes and screen state. Current captures are stored under `docs/screenshots/platform-adaptation/` after visual review.
