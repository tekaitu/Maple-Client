#!/usr/bin/env python3
"""Generates the pixel-art icons of the top navigation bar: Menu, Multiplayer, Mods, Options, Wardrobe, Social.

Original Maple artwork: hard-edged 16x16 pixels in the Maple palette (orange, light orange, cream, dark brown outline), drawn here from simple
shapes and the Maple leaf mark. Writes src/main/resources/assets/cirrus_fabric/textures/gui/nav_icons.png (96x16: six 16x16 cells, in the
order above). Run: python3 tools/make_nav_icons.py [out.png]
"""
import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
MARK = ROOT / "src/main/resources/assets/cirrus_fabric/textures/gui/maple-mark.png"
OUT = ROOT / "src/main/resources/assets/cirrus_fabric/textures/gui/nav_icons.png"
S = 16
ORANGE, LIGHT, CREAM, DARK = (226, 83, 3), (255, 156, 84), (255, 232, 210), (92, 30, 0)


def blank():
    return np.zeros((S, S), dtype=bool)


def disc(cx, cy, r):
    ys, xs = np.mgrid[0:S, 0:S]
    return (xs + 0.5 - cx) ** 2 + (ys + 0.5 - cy) ** 2 <= r * r


def rect(x0, y0, x1, y1, round_corners=True):
    m = blank()
    m[y0:y1 + 1, x0:x1 + 1] = True
    if round_corners:
        for (cx, cy) in ((x0, y0), (x1, y0), (x0, y1), (x1, y1)):
            m[cy, cx] = False
    return m


def paint(img, mask, base, highlight=None, detail=None):
    """Fill `mask` with a base colour, a lighter upper-left edge and a dark outline around it."""
    out = np.zeros((S, S), dtype=bool)
    grown = mask.copy()
    grown[1:, :] |= mask[:-1, :]; grown[:-1, :] |= mask[1:, :]; grown[:, 1:] |= mask[:, :-1]; grown[:, :-1] |= mask[:, 1:]
    img[grown & ~mask] = DARK + (255,)
    img[mask] = base + (255,)
    if highlight is not None:
        up = np.zeros_like(mask); up[1:, :] = mask[:-1, :]
        left = np.zeros_like(mask); left[:, 1:] = mask[:, :-1]
        edge = mask & (~up | ~left)                      # pixels on the top or left edge of the shape
        img[edge] = highlight + (255,)
    if detail is not None:
        img[detail & mask] = CREAM + (255,)
    return out


def menu():
    im = np.zeros((S, S, 4), np.uint8)
    paint(im, rect(3, 3, 6, 12), ORANGE, LIGHT)
    paint(im, rect(9, 3, 12, 12), ORANGE, LIGHT)
    return im


def person(im, cx, head_y, head_r, shoulder_r, base, hi):
    ys, xs = np.mgrid[0:S, 0:S]
    shoulders = disc(cx, 14.6, shoulder_r) & (ys >= head_y + head_r + 0.9)   # a rounded top, cut off by the bottom edge
    paint(im, shoulders, base, hi)
    paint(im, disc(cx, head_y, head_r), base, hi)


def multiplayer():
    im = np.zeros((S, S, 4), np.uint8)
    person(im, 5.2, 5.2, 2.2, 4.4, LIGHT, CREAM)         # the one behind
    person(im, 10.4, 6.4, 2.6, 4.9, ORANGE, LIGHT)       # the one in front
    return im


def mods():
    im = np.zeros((S, S, 4), np.uint8)
    a = Image.open(MARK).convert("RGBA").getchannel("A")
    a = a.crop(a.getbbox())
    side = 14
    scale = side / max(a.size)
    a = a.resize((max(1, round(a.width * scale)), max(1, round(a.height * scale))), Image.LANCZOS)
    m = blank()
    arr = np.asarray(a) > 110
    ox, oy = (S - arr.shape[1]) // 2, (S - arr.shape[0]) // 2
    m[oy:oy + arr.shape[0], ox:ox + arr.shape[1]] = arr
    paint(im, m, ORANGE, LIGHT)
    return im


def options():
    im = np.zeros((S, S, 4), np.uint8)
    ys, xs = np.mgrid[0:S, 0:S]
    dx, dy = xs + 0.5 - 8, ys + 0.5 - 8
    r = np.hypot(dx, dy)
    ang = (np.degrees(np.arctan2(dy, dx)) + 360) % 45
    tooth = (r <= 7.4) & ((ang < 12) | (ang > 33))
    mask = (r <= 5.0) | tooth
    mask &= ~(r <= 2.3)
    paint(im, mask, ORANGE, LIGHT)
    return im


def wardrobe():
    im = np.zeros((S, S, 4), np.uint8)
    m = rect(4, 4, 11, 13) | rect(1, 4, 4, 8) | rect(11, 4, 14, 8)   # a shirt: body and two short sleeves
    m[4:6, 6:10] = False                                              # the neckline
    paint(im, m, ORANGE, LIGHT)
    return im


def social():
    im = np.zeros((S, S, 4), np.uint8)
    m = rect(1, 2, 14, 10)                                            # a speech bubble with a tail
    m[11, 4:8] = True; m[12, 4:6] = True; m[13, 4] = True
    dots = blank()
    for x in (4, 7, 10):
        dots[5:7, x:x + 2] = True
    paint(im, m, ORANGE, LIGHT, dots)
    return im


def main():
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else OUT
    sheet = Image.new("RGBA", (S * 6, S), (0, 0, 0, 0))
    for i, make in enumerate((menu, multiplayer, mods, options, wardrobe, social)):
        sheet.paste(Image.fromarray(make(), "RGBA"), (i * S, 0))
    out.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(out, optimize=True)
    print(f"wrote {out} {sheet.size}")


if __name__ == "__main__":
    main()
