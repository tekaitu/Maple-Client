# Maple's icons and leaf

Every icon and leaf the game shows is drawn from two vector files:

- `icons/icons.svg`: Maple's own icons, 24 by 24 units each, in the order of `dev.mapleclient.core.render.Icons`. Open it in a browser or an editor to see the whole set.
- `icons/maple-leaf.svg`: the logo, from the owner's `maple-leaf-editable.svg`, with smooth curves between the same tips and the vein inside the leaf.

After changing one of them, run this from `fabric-mod` (needs only a JDK, version 21 or later):

```
java tools/IconSheet.java
```

It writes `textures/gui/icons.png` (128 pixels per icon), `textures/gui/maple-mark.png`, and the small leaves of the name tag font in `textures/font`. The game never draws these files directly at a smaller size: it averages each image to its exact size on screen first (`ImageScaler`), so one large sheet serves every GUI scale.

How the icons are drawn: a 2 unit line with round ends, a 24% fill for the main body, solid shapes for the detail that matters, and one square corner on rounded boxes. An icon uses circles and paths with absolute `M L H V C A Z` commands only.

New icons go at the end of the file and of `Icons`, because Maple-UI refers to some of the first 64 by number. `IconSheetTest` checks that both lists match, that no icon is empty or cut off at its edge, and that every mod has an icon of its own.

# Countries and flags of the server list

`assets/maple_core/geo/countries.bin` says which country an IPv4 address belongs to. To update it, download "IP to Country Lite" (CSV) from <https://db-ip.com/db/download/ip-to-country-lite>, unpack it, and run `java tools/CountryTable.java <file.csv>` from `fabric-mod`. Its licence asks for credit, which `licenses/DB-IP-Lite.txt` in the mod gives; change the month there too.

`assets/maple_core/textures/flags` holds one PNG of 80 by 60 pixels per country, drawn from the 4x3 flags of flag-icons (MIT) and saved with 64 colours. `CountryTest` checks that every country of the table has a flag.
