#!/usr/bin/env python3
"""Generates the full-colour Maple icon sheet from the white glyph sheet.

Reads  src/main/resources/assets/cirrus_fabric/textures/gui/glyphs.png      (white shapes, 64px cells, from tools/make_glyphs.py)
and    src/core/java/dev/cirrus/core/render/IconColors.java                (the per-icon top/bottom colours, between the PAIRS markers)
writes src/main/resources/assets/cirrus_fabric/textures/gui/glyphs_color.png (same layout, coloured and shaded).

Each icon gets a vertical gradient from its top to its bottom colour, a light edge on the upper rim, a darker edge on the lower rim,
a diagonal sheen and a soft drop shadow, so it reads as a small raised object instead of a flat white shape. Original artwork:
everything derives from the Maple glyph shapes. Run: python3 tools/make_glyphs_color.py
"""
import re
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/resources/assets/cirrus_fabric/textures/gui/glyphs.png"
OUT = ROOT / "src/main/resources/assets/cirrus_fabric/textures/gui/glyphs_color.png"
COLORS = ROOT / "src/core/java/dev/cirrus/core/render/IconColors.java"
CELL, COLS, ROWS = 64, 8, 8
FIT = 0.90                                   # glyph is drawn at this scale so the shadow stays inside its cell


def load_pairs():
    text = COLORS.read_text(encoding="utf-8")
    body = text.split("BEGIN-PAIRS", 1)[1].split("END-PAIRS", 1)[0]
    vals = [int(v, 16) for v in re.findall(r"0x([0-9A-Fa-f]{6})", body)]
    assert len(vals) == 2 * COLS * ROWS, f"expected {2 * COLS * ROWS} colours, found {len(vals)}"
    return [(vals[i], vals[i + 1]) for i in range(0, len(vals), 2)]


def rgb(v):
    return np.array([(v >> 16) & 255, (v >> 8) & 255, v & 255], dtype=np.float32)


def shift(a, dy):
    out = np.zeros_like(a)
    if dy > 0:
        out[dy:] = a[:-dy]
    elif dy < 0:
        out[:dy] = a[-dy:]
    else:
        out[:] = a
    return out


def paint(mask_img, top, bottom):
    """mask_img: 64x64 'L' alpha of one glyph. Returns a 64x64 RGBA cell."""
    size = round(CELL * FIT)
    small = mask_img.resize((size, size), Image.LANCZOS)
    m = Image.new("L", (CELL, CELL), 0)
    m.paste(small, ((CELL - size) // 2, (CELL - size) // 2 - 1))
    a = np.asarray(m, dtype=np.float32) / 255.0
    h, w = a.shape

    ys = np.linspace(0.0, 1.0, h, dtype=np.float32)[:, None, None]
    xs = np.linspace(0.0, 1.0, w, dtype=np.float32)[None, :, None]
    col = rgb(top)[None, None, :] * (1 - ys) + rgb(bottom)[None, None, :] * ys

    a3 = a[:, :, None]
    upper_edge = np.clip(a - shift(a, 2), 0, 1)[:, :, None]       # lit rim on the top side of every stroke
    lower_edge = np.clip(a - shift(a, -2), 0, 1)[:, :, None]      # shaded rim on the bottom side
    col = col + (255.0 - col) * 0.50 * upper_edge
    col = col * (1.0 - 0.28 * lower_edge)
    sheen = np.clip(1.0 - np.abs((xs + ys) - 0.55) * 3.2, 0, 1) * 0.14   # soft diagonal highlight
    col = col + (255.0 - col) * sheen * a3

    shadow = Image.fromarray((np.clip(shift(a, 2), 0, 1) * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(1.4))
    sh = np.asarray(shadow, dtype=np.float32) / 255.0 * 0.42

    out_a = a + sh * (1 - a)
    out_rgb = np.where(out_a[:, :, None] > 1e-4, (col * a3) / np.maximum(out_a[:, :, None], 1e-4), 0.0)  # shadow is black
    out = np.dstack([np.clip(out_rgb, 0, 255), np.clip(out_a, 0, 1) * 255]).astype(np.uint8)
    return Image.fromarray(out, "RGBA")


def main():
    pairs = load_pairs()
    src = Image.open(SRC).convert("RGBA")
    assert src.size == (COLS * CELL, ROWS * CELL), src.size
    alpha = src.getchannel("A")
    sheet = Image.new("RGBA", src.size, (0, 0, 0, 0))
    for i, (top, bottom) in enumerate(pairs):
        x, y = (i % COLS) * CELL, (i // COLS) * CELL
        cell = alpha.crop((x, y, x + CELL, y + CELL))
        if cell.getbbox() is None:
            continue
        sheet.paste(paint(cell, top, bottom), (x, y))
    OUT.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(OUT, optimize=True)
    print(f"wrote {OUT} {sheet.size}")


if __name__ == "__main__":
    main()
