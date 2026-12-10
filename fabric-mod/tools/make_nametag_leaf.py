#!/usr/bin/env python3
"""Generates the Maple badge shown before a Maple player's name (the nametag and tab-list font glyph): an orange rounded square with the
white Maple leaf in its middle.

Reads  src/main/resources/assets/cirrus_fabric/textures/gui/maple-mark.png     (white leaf)
writes src/main/resources/assets/cirrus_fabric/textures/font/maple_glyph.png   (36x36, drawn 9 units high in the font, see font/maple_glyph.json)

Size and placement follow the game's own letters: capitals are 7 units tall and rest on the baseline (their middle is 3.5 above it); the
badge is 9 units tall and starts 8 above the baseline, so its middle is 3.5 above it too. The badge fills its whole cell, so the game measures
it as exactly 9 wide and there is no hidden padding to push it away from the name.
Run: python3 tools/make_nametag_leaf.py
"""
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/resources/assets/cirrus_fabric/textures/gui/maple-mark.png"
OUT = ROOT / "src/main/resources/assets/cirrus_fabric/textures/font/maple_glyph.png"
SIZE, SS = 36, 8                      # final size and supersampling factor
TOP, BOTTOM, EDGE = (255, 132, 48), (226, 83, 3), (150, 52, 0)
RADIUS = 8 * SS                       # two font units at 4 texels each
LEAF_SHARE = 0.72                     # the leaf's longest side as a share of the badge


def main():
    n = SIZE * SS
    # the rounded square
    mask = Image.new("L", (n, n), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, n - 1, n - 1), radius=RADIUS, fill=255)
    m = np.asarray(mask, np.float32) / 255.0
    ys = np.linspace(0, 1, n, dtype=np.float32)[:, None, None]
    body = np.array(TOP, np.float32) * (1 - ys) + np.array(BOTTOM, np.float32) * ys
    body = np.broadcast_to(body, (n, n, 3)).copy()
    # a darker lip along the bottom edge and a thin light edge along the top give it a little depth without any glow
    lip = np.asarray(mask.filter(ImageFilter.MinFilter(3)), np.float32) / 255.0
    inner = np.zeros((n, n), np.float32)
    inner[: n - 2 * SS, :] = np.asarray(mask, np.float32)[2 * SS :, :] / 255.0       # the mask shifted up by two texels
    edge = np.clip(m - inner, 0, 1)[:, :, None]                                       # the bottom rim
    body = body * (1 - edge) + np.array(EDGE, np.float32) * edge
    # the leaf, centred (the mark's own box, not the canvas)
    mark = Image.open(SRC).convert("RGBA").getchannel("A")
    leaf = mark.crop(mark.getbbox())
    scale = n * LEAF_SHARE / max(leaf.size)
    leaf = leaf.resize((max(1, round(leaf.width * scale)), max(1, round(leaf.height * scale))), Image.LANCZOS)
    layer = Image.new("L", (n, n), 0)
    layer.paste(leaf, ((n - leaf.width) // 2, (n - leaf.height) // 2 - SS))         # one texel above the middle: the bottom lip makes the face look lower
    la = np.asarray(layer, np.float32)[:, :, None] / 255.0
    rgb = body * (1 - la) + np.array((255, 255, 255), np.float32) * la
    img = Image.fromarray(np.dstack([rgb, m * 255]).astype(np.uint8), "RGBA").resize((SIZE, SIZE), Image.BOX)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    img.save(OUT, optimize=True)
    print(f"wrote {OUT} {img.size}")


if __name__ == "__main__":
    main()
