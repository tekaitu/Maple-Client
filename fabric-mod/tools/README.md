# Maple's icons and leaf

Every icon and leaf the game and the launcher show is drawn from these vector files:

- `icons/icons.svg`: Maple's own icons, 24 by 24 units each, in the order of `dev.mapleclient.core.render.Icons`. Open it in a browser or an editor to see the whole set.
- `icons/mod-icons.svg`: the large icons on the cards and settings pages of the mods, 48 by 48 units each, in the same order. They are drawings of their own, not the small icons enlarged.
- `icons/launcher-icons.svg` and `icons/launcher-large.svg`: the few icons only the launcher needs, drawn the same two ways.
- `icons/maple-leaf.svg`: the logo, from the owner's `maple-leaf-editable.svg`, with smooth curves between the same tips and the vein inside the leaf.

After changing one of them, run this from `fabric-mod` (needs only a JDK, version 21 or later):

```
java tools/IconSheet.java
```

It writes `textures/gui/icons.png` (128 pixels per icon), one 256 pixel file per large icon in `textures/gui/mods`, `textures/gui/maple-mark.png`, and the marks beside names: `textures/font/marks_<height>.png`, one row per height, with the fonts that use them. The colours come from `MapleRank`, so a new rank only needs a line there. The game never draws the icon files directly at a smaller size: it averages each image to its exact size on screen first (`ImageScaler`), so one large sheet serves every GUI scale.

For the launcher it writes `src/assets/icons`: one sheet per size, each icon drawn for exactly that many pixels, so that it is sharp at every Windows scale, and `sheet.ts` with their order. `src/components/Icon.tsx` shows them.

How the icons are drawn: a 2 unit line with round ends, a 24% fill for the main body, solid shapes for the detail that matters, and one square corner on rounded boxes. An icon uses circles and paths with absolute `M L H V C A Z` commands only.

A large icon has two inks: lines in the text colour and details in the accent colour, so it follows every theme. White in the file is the first ink, orange the second. The classes at the top of the file name the ways to draw a shape: a line of 2.5 units, fills of different strength for bodies, `gap` for the space cut around a shape that crosses another, and accents. In the PNG, red is how much a pixel is covered by lines and green how much by details. Menus ask for the inks as icon `1000 + number` and `2000 + number` (`ModIcons` here, `LARGE_ICON_LINES` and `LARGE_ICON_DETAILS` in Maple-UI). Only icons used by a mod need a large one; without one the small icon is drawn.

New icons go at the end of the file and of `Icons`, because Maple-UI refers to some of the first 64 by number. `IconSheetTest` checks that both lists match, that no icon is empty or cut off at its edge, and that every mod has an icon of its own, small and large.

# The title background

`java tools/Scenery.java` draws the world behind the title screen and writes `textures/gui/scenery`: three layers as JPEG files with a mask each, and the small pictures of leaves and light. It follows light through a world of blocks that the file itself builds, so there are no source pictures. The shipped size of 1920 by 1080 with 170 samples takes about a quarter of an hour on four cores; `java tools/Scenery.java /tmp/try 480 16` shows a change in seconds.

The lights that Maple-UI adds sit on the sun, the lanterns and the windows of the picture. If those move, change `LIGHTS` in its `maple-ui-scenery` crate.

# Countries and flags of the server list

`assets/maple_core/geo/countries.bin` says which country an IPv4 address belongs to. To update it, download "IP to Country Lite" (CSV) from <https://db-ip.com/db/download/ip-to-country-lite>, unpack it, and run `java tools/CountryTable.java <file.csv>` from `fabric-mod`. Its licence asks for credit, which `licenses/DB-IP-Lite.txt` in the mod gives; change the month there too.

`assets/maple_core/textures/flags` holds one PNG of 80 by 60 pixels per country, drawn from the 4x3 flags of flag-icons (MIT) and saved with 64 colours. `CountryTest` checks that every country of the table has a flag.
