# Website-first Maple design system

The canonical tokens live in `Maple-Website/src/design/maple-design-tokens.json`. The Website remains the authority for visual decisions; the files in this repository are generated platform adapters.

## Current mapping

- Launcher Light: Website cream `#FFF3EC`, white surfaces, `#0F172A` ink, and `#E25303` primary actions.
- Launcher Dark and Minecraft Dark: Website charcoal `#0D0D0F`, `#19191D` surfaces, warm ivory text, and the Website's muted ember `#C65A24` accent ramp.
- Forest: optional legacy palette, not the ecosystem default.
- Fonts: launcher uses the Website Plus Jakarta Sans family and JetBrains Mono; Minecraft retains its packaged Inter TTF and host text metrics because the Website font is not shipped as a Minecraft-compatible font asset. Both roles keep the same clear small/body/display hierarchy.
- Geometry: Website spacing and radii are the source. Minecraft maps the 12/16px Website radii to 9/12 logical GUI units and keeps its compact control heights.
- Focus: 2px accent outline with 2px offset; transitions use Website 150ms/200ms timing and reduced-motion handling remains in place.

## Regenerating consumers

From the Maple-Website checkout:

```sh
node scripts/generate-design-tokens.mjs --client-dir ../Maple --ui-dir ../Maple-UI
```

This refreshes `src/styles/maple-website-tokens.css`, `MapleWebsiteTokens.java`, and Maple-UI's generated Rust token module. Do not edit these generated files by hand. Run launcher and client tests after changing the token contract.

## Platform adaptation

React, Java and Rust keep their own component and rendering implementations. They share semantic token names and values, not runtime code. Dashboard native and Java fallback paths receive the same palette from `MapleDashboardDesign`, while Minecraft-specific fonts, scaling, clipping and lifecycle stay in the client adapter.
