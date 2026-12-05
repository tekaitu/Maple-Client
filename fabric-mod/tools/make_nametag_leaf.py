#!/usr/bin/env python3
"""Generates the leaf shown before a verified Maple player's name (the nametag / tab-list font glyph) from the Maple mark.

Reads  src/main/resources/assets/cirrus_fabric/textures/gui/maple-mark.png     (white leaf)
writes src/main/resources/assets/cirrus_fabric/textures/font/maple_glyph.png   (16x16, orange gradient leaf with a thin dark outline)

The outline keeps the leaf readable over bright sky and over dark nametag backgrounds alike; it stays orange whatever colour the name has.
Run: python3 tools/make_nametag_leaf.py
"""
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/resources/assets/cirrus_fabric/textures/gui/maple-mark.png"
OUT = ROOT / "src/main/resources/assets/cirrus_fabric/textures/font/maple_glyph.png"
SIZE, SS = 16, 8                      # final size and supersampling factor
TOP, BOTTOM, EDGE = (255, 156, 84), (226, 83, 3), (92, 30, 0)


def main():
    mark = Image.open(SRC).convert("RGBA").getchannel("A")
    box = mark.getbbox()
    leaf = mark.crop(box)
    inner = SIZE - 2                                  # one pixel of room all round for the outline
    scale = inner * SS / max(leaf.size)
    leaf = leaf.resize((max(1, round(leaf.width * scale)), max(1, round(leaf.height * scale))), Image.LANCZOS)
    big = Image.new("L", (SIZE * SS, SIZE * SS), 0)
    big.paste(leaf, ((SIZE * SS - leaf.width) // 2, (SIZE * SS - leaf.height) // 2))
    outline = big.filter(ImageFilter.MaxFilter(SS | 1))   # about one final pixel wide
    fill = np.asarray(big, dtype=np.float32) / 255.0
    ring = np.asarray(outline, dtype=np.float32) / 255.0
    h, w = fill.shape
    ys = np.linspace(0, 1, h, dtype=np.float32)[:, None, None]
    col = np.array(TOP, np.float32) * (1 - ys) + np.array(BOTTOM, np.float32) * ys
    col = np.broadcast_to(col, (h, w, 3))
    a_fill = fill[:, :, None]
    rgb = col * a_fill + np.array(EDGE, np.float32) * (1 - a_fill)
    alpha = np.maximum(ring, fill)
    img = Image.fromarray(np.dstack([rgb, alpha * 255]).astype(np.uint8), "RGBA").resize((SIZE, SIZE), Image.BOX)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    img.save(OUT, optimize=True)
    print(f"wrote {OUT} {img.size}")


if __name__ == "__main__":
    main()
