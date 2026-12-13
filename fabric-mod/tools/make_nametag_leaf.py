#!/usr/bin/env python3
"""Generates the Maple leaf shown before a Maple player's name (the nametag and tab-list font glyph): just the leaf, no badge or box behind it.

Reads  src/main/resources/assets/cirrus_fabric/textures/gui/maple-mark.png     (white leaf)
writes src/main/resources/assets/cirrus_fabric/textures/font/maple_glyph.png   (36x36, drawn 9 units high in the font, see font/maple_glyph.json)

The leaf is 8 units tall and centred vertically in its 9-unit cell, so its middle sits at the middle of the game's capital letters (7 units
tall, resting on the baseline; the cell starts 8 above the baseline). It is flush with the left edge of the cell: the game measures a glyph from
its left edge to its last used column, so the name follows right after it with no hidden padding. The leaf is orange, light at the top and
darker at the bottom; the game's own text shadow separates it from the background.
Run: python3 tools/make_nametag_leaf.py
"""
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/resources/assets/cirrus_fabric/textures/gui/maple-mark.png"
OUT = ROOT / "src/main/resources/assets/cirrus_fabric/textures/font/maple_glyph.png"
SIZE, SS = 36, 8                      # final size and supersampling factor
TOP, BOTTOM = (255, 150, 70), (222, 78, 2)
LEAF = 32                             # leaf height in texels: 8 font units at 4 texels each


def main():
    n = SIZE * SS
    mark = Image.open(SRC).convert("RGBA").getchannel("A")
    leaf = mark.crop(mark.getbbox())
    scale = LEAF * SS / leaf.height
    leaf = leaf.resize((max(1, round(leaf.width * scale)), LEAF * SS), Image.LANCZOS)
    layer = Image.new("L", (n, n), 0)
    layer.paste(leaf, (0, (n - leaf.height) // 2))
    a = np.asarray(layer, np.float32) / 255.0
    ys = np.linspace(0, 1, n, dtype=np.float32)[:, None, None]
    col = np.broadcast_to(np.array(TOP, np.float32) * (1 - ys) + np.array(BOTTOM, np.float32) * ys, (n, n, 3))
    img = Image.fromarray(np.dstack([col, a * 255]).astype(np.uint8), "RGBA").resize((SIZE, SIZE), Image.BOX)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    img.save(OUT, optimize=True)
    print(f"wrote {OUT} {img.size}, leaf {leaf.width / SS:.1f}x{leaf.height / SS:.1f} texels")


if __name__ == "__main__":
    main()
