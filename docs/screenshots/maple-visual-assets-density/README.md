# Maple visual asset density verification

These captures are from Minecraft 1.21.11. The title and dashboard screens were photographed at GUI scales 1–4. Dashboard captures are split by renderer path so the optional native Maple-UI integration is not confused with the Java fallback.

- `native/`: Maple-UI Rust dashboard integration enabled, with scale and keyboard-focus captures.
- `fallback/`: MapleComponentKit Java fallback forced, with scale and keyboard-focus captures.
- `title/`: Maple title screen using the existing animated Minecraft panorama and the official Maple leaf mark.

The 64-glyph source atlas is rendered from the vector definitions in `fabric-mod/tools/make_glyphs.py`. The three packaged sheets are 512×512, 1024×1024 and 2048×2048 pixels, with 8×8 cells of 64, 128 and 256 pixels. Screenshot captures exercise repeated scale changes so the adapter selects the matching glyph density and releases the previous uploaded sheet.
