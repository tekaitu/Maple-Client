#!/usr/bin/env python3
"""Generates the unified Maple UI vector icon sheets using ImageMagick MVG + 4x Lanczos supersampling:

1. textures/gui/glyphs.png (512x512, 8x8 grid of 64x64 pure white RGBA icons, matching dev.mapleclient.core.render.Icons 0..63)
2. external/icons/ui-symbols.png & assets/maple-client/v1/icons/ui-symbols.png (1024x256, 16x4 grid matching MapleUi.ICON_*)
3. textures/gui/nav_icons.png (384x64, 6x1 grid of 64x64 white icons for TopNavBar compatibility)
4. Automatically updates sha256 + size for maple-icons in asset-manifest.json and assets/maple-client/v1/manifest.json.

Requires only Python 3 stdlib + ImageMagick `convert` (no PIL/numpy dependency).
Run from anywhere: python3 fabric-mod/tools/make_glyphs.py
"""
import hashlib
import json
import os
import subprocess
import sys
import tempfile
from pathlib import Path

CELL = 64
SS_PX = 256
SCALE = SS_PX / 24.0
STROKE_W = 1.95

ROOT = Path(__file__).resolve().parent.parent
REPO_ROOT = ROOT.parent
OUT_GLYPHS = ROOT / "src/main/resources/assets/maple_core/textures/gui/glyphs.png"
OUT_NAV = ROOT / "src/main/resources/assets/maple_core/textures/gui/nav_icons.png"
OUT_UI_EXT = ROOT / "src/main/resources/assets/maple_core/external/icons/ui-symbols.png"
OUT_UI_V1 = REPO_ROOT / "assets/maple-client/v1/icons/ui-symbols.png"
MOD_MANIFEST = ROOT / "src/main/resources/assets/maple_core/asset-manifest.json"
V1_MANIFEST = REPO_ROOT / "assets/maple-client/v1/manifest.json"

# Order MUST match dev.mapleclient.core.render.Icons (0..63)
NAMES = [
    "singleplayer", "multiplayer", "cosmetics", "screenshots", "store", "power", "grid", "chat",
    "settings", "gem", "box", "list", "add", "refresh", "back", "external",
    "edit", "delete", "star", "globe", "check", "search", "server", "close",
    "sword", "move", "eye", "hud", "tools", "droplet", "heart", "cube",
    "toggle", "orbit", "zoom", "sun", "fall", "layers", "sparkles", "blur",
    "flame", "cloud", "mouse", "tilt", "shield", "flask", "crosshair", "gauge",
    "signal", "keycap", "cursor", "pin", "clock", "lockchat", "mic", "headset",
    "film", "eye_off", "chevron", "grip", "key", "info", "bell", "send",
]

# UI_SYMBOLS indices 0..15 MUST match MapleUi.ICON_*
UI_SYMBOL_MAP = [
    "globe",         # 0  ICON_DASHBOARD
    "list",          # 1  ICON_LIBRARY
    "grid",          # 2  ICON_MODS
    "sparkles",      # 3  ICON_THEMES
    "search",        # 4  ICON_SEARCH
    "star",          # 5  ICON_FAVORITE
    "hud",           # 6  ICON_HUD
    "sword",         # 7  ICON_PVP
    "eye",           # 8  ICON_VISUALS
    "gauge",         # 9  ICON_PERFORMANCE
    "tools",         # 10 ICON_UTILITY
    "settings",      # 11 ICON_SETTINGS
    "singleplayer",  # 12 ICON_SINGLEPLAYER
    "multiplayer",   # 13 ICON_MULTIPLAYER
    "back",          # 14 ICON_BACK
    "close",         # 15 ICON_CLOSE
]

NAV_ICON_MAP = [
    "globe",         # 0 MENU / HOME
    "multiplayer",   # 1 MULTIPLAYER
    "grid",          # 2 MODS
    "settings",      # 3 OPTIONS
    "cosmetics",     # 4 WARDROBE
    "chat",          # 5 SOCIAL
]


def path(d: str, fill: bool = False, sw: float = STROKE_W) -> str:
    if fill:
        return f'fill white stroke none path "{d}"'
    return f'fill none stroke white stroke-width {sw:.2f} path "{d}"'


def line(x1: float, y1: float, x2: float, y2: float, sw: float = STROKE_W) -> str:
    return f'fill none stroke white stroke-width {sw:.2f} line {x1:.2f},{y1:.2f} {x2:.2f},{y2:.2f}'


def circle(cx: float, cy: float, r: float, fill: bool = False, sw: float = STROKE_W) -> str:
    px = cx + r
    if fill:
        return f'fill white stroke none circle {cx:.2f},{cy:.2f} {px:.2f},{cy:.2f}'
    return f'fill none stroke white stroke-width {sw:.2f} circle {cx:.2f},{cy:.2f} {px:.2f},{cy:.2f}'


def rrect(x: float, y: float, w: float, h: float, rx: float, fill: bool = False, sw: float = STROKE_W) -> str:
    x2, y2 = x + w, y + h
    if fill:
        return f'fill white stroke none roundRectangle {x:.2f},{y:.2f} {x2:.2f},{y2:.2f} {rx:.2f},{rx:.2f}'
    return f'fill none stroke white stroke-width {sw:.2f} roundRectangle {x:.2f},{y:.2f} {x2:.2f},{y2:.2f} {rx:.2f},{rx:.2f}'


def icon_cmds(name: str) -> list[str]:
    if name == "singleplayer":
        return [
            circle(12, 8, 3.6),
            path("M 5,20 C 5,16.5 8,14.5 12,14.5 C 16,14.5 19,16.5 19,20"),
        ]
    if name == "multiplayer":
        return [
            circle(9.2, 8.2, 3.1),
            path("M 3.5,19.5 C 3.5,16.4 6.0,14.6 9.2,14.6 C 12.4,14.6 14.9,16.4 14.9,19.5"),
            circle(16.2, 8.8, 2.4),
            path("M 16.5,14.8 C 19.0,15.3 20.6,16.9 20.6,19.5"),
        ]
    if name == "cosmetics":
        # Crisp apparel / cape shirt silhouette outline
        return [
            path("M 8.5,4.5 L 4.5,7.0 L 2.8,11.2 L 6.2,12.8 L 7.2,10.5 L 7.2,19.5 L 16.8,19.5 L 16.8,10.5 L 17.8,12.8 L 21.2,11.2 L 19.5,7.0 L 15.5,4.5 C 14.5,6.2 9.5,6.2 8.5,4.5 Z"),
        ]
    if name == "screenshots":
        return [
            rrect(3.2, 6.2, 17.6, 13.0, 2.4),
            path("M 8.2,6.2 L 9.6,4.0 L 14.4,4.0 L 15.8,6.2"),
            circle(12, 12.6, 3.1),
        ]
    if name == "store":
        return [
            rrect(4.2, 8.0, 15.6, 12.2, 2.2),
            path("M 8.2,8.0 L 8.2,6.8 C 8.2,4.7 9.9,3.2 12,3.2 C 14.1,3.2 15.8,4.7 15.8,6.8 L 15.8,8.0"),
            path("M 9.0,11.8 C 9.0,13.6 10.3,14.8 12,14.8 C 13.7,14.8 15.0,13.6 15.0,11.8"),
        ]
    if name == "power":
        return [
            line(12, 3.2, 12, 11.2),
            path("M 7.2,6.2 C 5.1,7.8 3.9,10.2 3.9,13.0 C 3.9,17.5 7.5,21.0 12,21.0 C 16.5,21.0 20.1,17.5 20.1,13.0 C 20.1,10.2 18.9,7.8 16.8,6.2"),
        ]
    if name == "grid":
        return [
            rrect(3.8, 3.8, 6.8, 6.8, 1.5),
            rrect(13.4, 3.8, 6.8, 6.8, 1.5),
            rrect(3.8, 13.4, 6.8, 6.8, 1.5),
            rrect(13.4, 13.4, 6.8, 6.8, 1.5),
        ]
    if name == "chat":
        return [
            path("M 4.2,6.0 C 4.2,4.8 5.2,3.8 6.4,3.8 L 17.6,3.8 C 18.8,3.8 19.8,4.8 19.8,6.0 L 19.8,14.5 C 19.8,15.7 18.8,16.7 17.6,16.7 L 9.2,16.7 L 4.5,20.2 L 4.5,16.7 L 4.2,16.7 Z"),
            circle(8.6, 10.3, 0.9, fill=True),
            circle(12.0, 10.3, 0.9, fill=True),
            circle(15.4, 10.3, 0.9, fill=True),
        ]
    if name == "settings":
        import math
        cx, cy = 12.0, 12.0
        r_out, r_in = 9.0, 6.7
        teeth = 8
        pts = []
        for i in range(teeth):
            a0 = i * (2 * math.pi / teeth)
            for da, r in ((-0.21, r_in), (-0.11, r_out), (0.11, r_out), (0.21, r_in)):
                ang = a0 + da - math.pi / 2
                pts.append(f"{cx + r * math.cos(ang):.2f},{cy + r * math.sin(ang):.2f}")
        return [
            circle(12, 12, 3.0, sw=1.85),
            path("M " + " L ".join(pts) + " Z", sw=1.75),
        ]
    if name == "gem":
        return [
            path("M 6.5,4.2 L 17.5,4.2 L 21.0,9.2 L 12.0,20.2 L 3.0,9.2 Z"),
            line(3.0, 9.2, 21.0, 9.2, sw=1.7),
            path("M 9.2,4.2 L 12.0,9.2 L 14.8,4.2", sw=1.6),
            line(12.0, 9.2, 12.0, 20.2, sw=1.6),
        ]
    if name == "box":
        return [
            rrect(3.5, 4.2, 17.0, 4.4, 1.4),
            path("M 5.0,8.6 L 5.0,18.2 C 5.0,19.1 5.8,19.8 6.7,19.8 L 17.3,19.8 C 18.2,19.8 19.0,19.1 19.0,18.2 L 19.0,8.6"),
            line(9.6, 12.4, 14.4, 12.4),
        ]
    if name == "list":
        return [
            circle(5.0, 6.5, 1.1, fill=True),
            line(8.8, 6.5, 20.0, 6.5),
            circle(5.0, 12.0, 1.1, fill=True),
            line(8.8, 12.0, 20.0, 12.0),
            circle(5.0, 17.5, 1.1, fill=True),
            line(8.8, 17.5, 20.0, 17.5),
        ]
    if name == "add":
        return [line(12, 4.8, 12, 19.2, sw=2.2), line(4.8, 12, 19.2, 12, sw=2.2)]
    if name == "refresh":
        return [
            path("M 19.5,11.2 C 19.1,7.3 15.9,4.3 12.0,4.3 C 8.9,4.3 6.2,6.2 5.0,9.0"),
            path("M 16.5,11.2 L 19.8,11.6 L 20.4,8.2"),
            path("M 4.5,12.8 C 4.9,16.7 8.1,19.7 12.0,19.7 C 15.1,19.7 17.8,17.8 19.0,15.0"),
            path("M 7.5,12.8 L 4.2,12.4 L 3.6,15.8"),
        ]
    if name == "back":
        return [line(19.0, 12, 5.2, 12), path("M 11.2,6.0 L 5.0,12.0 L 11.2,18.0")]
    if name == "external":
        return [
            path("M 18.0,13.5 L 18.0,18.5 C 18.0,19.5 17.2,20.2 16.2,20.2 L 5.5,20.2 C 4.5,20.2 3.8,19.5 3.8,18.5 L 3.8,7.8 C 3.8,6.8 4.5,6.0 5.5,6.0 L 10.5,6.0"),
            path("M 14.5,3.8 L 20.2,3.8 L 20.2,9.5"),
            line(10.5, 13.5, 20.0, 4.0),
        ]
    if name == "edit":
        return [
            path("M 15.5,4.2 L 19.8,8.5 L 8.5,19.8 L 4.0,20.0 L 4.2,15.5 Z"),
            line(13.5, 6.2, 17.8, 10.5, sw=1.7),
        ]
    if name == "delete":
        return [
            line(4.5, 6.5, 19.5, 6.5),
            path("M 9.2,6.5 L 9.8,4.0 L 14.2,4.0 L 14.8,6.5"),
            path("M 6.2,6.5 L 7.2,19.2 C 7.3,19.9 7.9,20.4 8.6,20.4 L 15.4,20.4 C 16.1,20.4 16.7,19.9 16.8,19.2 L 17.8,6.5"),
            line(10.2, 10.2, 10.2, 16.8, sw=1.7),
            line(13.8, 10.2, 13.8, 16.8, sw=1.7),
        ]
    if name == "star":
        return [
            path("M 12.0,3.2 L 14.7,8.7 L 20.8,9.6 L 16.4,13.9 L 17.4,20.0 L 12.0,17.1 L 6.6,20.0 L 7.6,13.9 L 3.2,9.6 L 9.3,8.7 Z"),
        ]
    if name == "globe":
        return [
            circle(12, 12, 8.5),
            path("M 12.0,3.5 C 9.2,6.5 9.2,17.5 12.0,20.5", sw=1.7),
            path("M 12.0,3.5 C 14.8,6.5 14.8,17.5 12.0,20.5", sw=1.7),
            line(3.8, 12.0, 20.2, 12.0, sw=1.7),
            line(5.0, 8.0, 19.0, 8.0, sw=1.5),
            line(5.0, 16.0, 19.0, 16.0, sw=1.5),
        ]
    if name == "check":
        return [path("M 4.5,12.5 L 9.5,17.5 L 19.5,6.5", sw=2.3)]
    if name == "search":
        return [circle(10.5, 10.5, 6.2), line(15.2, 15.2, 20.2, 20.2, sw=2.2)]
    if name == "server":
        return [
            rrect(3.5, 4.0, 17.0, 6.6, 1.8),
            rrect(3.5, 13.4, 17.0, 6.6, 1.8),
            circle(7.0, 7.3, 1.0, fill=True),
            circle(7.0, 16.7, 1.0, fill=True),
            line(10.5, 7.3, 17.2, 7.3, sw=1.7),
            line(10.5, 16.7, 17.2, 16.7, sw=1.7),
        ]
    if name == "close":
        return [line(5.5, 5.5, 18.5, 18.5, sw=2.2), line(18.5, 5.5, 5.5, 18.5, sw=2.2)]
    if name == "sword":
        return [
            path("M 19.5,4.5 L 16.0,4.8 L 8.2,12.6 L 11.4,15.8 L 19.2,8.0 Z"),
            line(6.8, 11.2, 12.8, 17.2),
            line(4.5, 19.5, 8.8, 15.2, sw=2.2),
        ]
    if name == "move":
        return [
            line(12, 3.6, 12, 20.4),
            line(3.6, 12, 20.4, 12),
            path("M 9.2,6.4 L 12,3.4 L 14.8,6.4"),
            path("M 9.2,17.6 L 12,20.6 L 14.8,17.6"),
            path("M 6.4,9.2 L 3.4,12 L 6.4,14.8"),
            path("M 17.6,9.2 L 20.6,12 L 17.6,14.8"),
        ]
    if name == "eye":
        return [
            path("M 2.8,12.0 C 5.5,7.0 8.5,5.2 12.0,5.2 C 15.5,5.2 18.5,7.0 21.2,12.0 C 18.5,17.0 15.5,18.8 12.0,18.8 C 8.5,18.8 5.5,17.0 2.8,12.0 Z"),
            circle(12, 12, 3.0),
            circle(12, 12, 1.1, fill=True),
        ]
    if name == "hud":
        return [
            rrect(3.2, 4.4, 17.6, 12.4, 2.0),
            line(8.2, 20.0, 15.8, 20.0),
            line(12.0, 16.8, 12.0, 20.0),
            rrect(5.8, 7.0, 5.2, 3.2, 0.8, fill=True),
            rrect(13.2, 7.0, 5.0, 6.8, 0.8),
        ]
    if name == "tools":
        return [
            path("M 20.2,6.6 L 17.0,9.8 L 14.2,7.0 L 17.4,3.8 C 15.6,3.1 13.4,3.5 12.0,4.9 C 10.6,6.3 10.3,8.5 11.1,10.3 L 4.0,17.4 C 3.2,18.2 3.2,19.4 4.0,20.1 C 4.7,20.9 5.9,20.9 6.7,20.1 L 13.8,13.0 C 15.6,13.8 17.8,13.5 19.2,12.1 C 20.6,10.7 21.0,8.5 20.2,6.6 Z"),
        ]
    if name == "droplet":
        return [
            path("M 12.0,3.2 C 12.0,3.2 18.2,10.4 18.2,14.6 C 18.2,18.0 15.4,20.8 12.0,20.8 C 8.6,20.8 5.8,18.0 5.8,14.6 C 5.8,10.4 12.0,3.2 12.0,3.2 Z"),
            path("M 9.2,14.6 C 9.2,16.2 10.3,17.4 11.8,17.7", sw=1.5),
        ]
    if name == "heart":
        return [
            path("M 12.0,19.8 C 12.0,19.8 4.0,14.8 4.0,9.2 C 4.0,6.4 6.2,4.4 8.8,4.4 C 10.4,4.4 11.5,5.3 12.0,6.4 C 12.5,5.3 13.6,4.4 15.2,4.4 C 17.8,4.4 20.0,6.4 20.0,9.2 C 20.0,14.8 12.0,19.8 12.0,19.8 Z"),
        ]
    if name == "cube":
        return [
            path("M 12.0,3.2 L 19.8,7.6 L 19.8,16.4 L 12.0,20.8 L 4.2,16.4 L 4.2,7.6 Z"),
            path("M 4.2,7.6 L 12.0,12.0 L 19.8,7.6", sw=1.7),
            line(12.0, 12.0, 12.0, 20.8, sw=1.7),
        ]
    if name == "toggle":
        return [
            rrect(2.8, 7.0, 18.4, 10.0, 5.0),
            circle(16.2, 12.0, 3.0, fill=True),
        ]
    if name == "orbit":
        return [
            circle(12, 12, 3.2),
            path("M 4.5,15.5 C 2.5,13.5 5.0,9.2 10.2,6.8 C 15.4,4.4 20.2,4.8 21.2,7.6 C 22.2,10.4 18.4,14.4 13.2,16.8 C 9.2,18.6 5.8,18.2 4.5,15.5 Z", sw=1.6),
        ]
    if name == "zoom":
        return [
            circle(10.5, 10.5, 6.2),
            line(15.2, 15.2, 20.2, 20.2, sw=2.2),
            line(8.2, 10.5, 12.8, 10.5, sw=1.7),
            line(10.5, 8.2, 10.5, 12.8, sw=1.7),
        ]
    if name == "sun":
        return [
            circle(12, 12, 4.2),
            line(12, 2.8, 12, 5.0), line(12, 19.0, 12, 21.2),
            line(2.8, 12, 5.0, 12), line(19.0, 12, 21.2, 12),
            line(5.5, 5.5, 7.1, 7.1), line(16.9, 16.9, 18.5, 18.5),
            line(18.5, 5.5, 16.9, 7.1), line(7.1, 16.9, 5.5, 18.5),
        ]
    if name == "fall":
        return [
            line(12, 3.8, 12, 15.2),
            path("M 7.8,11.4 L 12.0,15.6 L 16.2,11.4"),
            line(4.5, 19.8, 19.5, 19.8),
        ]
    if name == "layers":
        return [
            path("M 12.0,3.6 L 20.4,8.0 L 12.0,12.4 L 3.6,8.0 Z"),
            path("M 3.6,12.2 L 12.0,16.6 L 20.4,12.2"),
            path("M 3.6,16.2 L 12.0,20.6 L 20.4,16.2"),
        ]
    if name == "sparkles":
        return [
            path("M 10.5,3.2 L 12.1,8.2 L 17.0,9.8 L 12.1,11.4 L 10.5,16.4 L 8.9,11.4 L 4.0,9.8 L 8.9,8.2 Z"),
            path("M 18.0,14.0 L 18.8,16.4 L 21.2,17.2 L 18.8,18.0 L 18.0,20.4 L 17.2,18.0 L 14.8,17.2 L 17.2,16.4 Z", sw=1.5),
        ]
    if name == "blur":
        return [
            circle(15.2, 12.0, 4.8),
            line(3.2, 8.4, 9.2, 8.4),
            line(2.2, 12.0, 7.8, 12.0),
            line(4.2, 15.6, 9.2, 15.6),
        ]
    if name == "flame":
        return [
            path("M 12.4,3.0 C 14.8,6.0 17.8,8.5 17.8,13.0 C 17.8,17.0 15.2,20.2 12.0,20.2 C 8.4,20.2 6.0,17.2 6.0,13.6 C 6.0,11.0 7.4,9.0 9.0,7.6 C 8.8,9.6 9.8,10.6 11.0,10.8 C 10.6,8.0 11.2,5.0 12.4,3.0 Z"),
        ]
    if name == "cloud":
        return [
            path("M 7.2,18.5 L 17.2,18.5 C 19.4,18.5 21.0,16.9 21.0,14.8 C 21.0,12.8 19.5,11.2 17.5,11.1 C 16.9,8.0 14.2,6.0 11.2,6.2 C 8.4,6.4 6.2,8.7 6.2,11.5 C 4.3,11.8 3.0,13.3 3.0,15.1 C 3.0,17.0 4.6,18.5 7.2,18.5 Z"),
        ]
    if name == "mouse":
        return [
            rrect(6.2, 3.2, 11.6, 17.6, 5.8),
            line(12.0, 6.8, 12.0, 10.4),
        ]
    if name == "tilt":
        return [
            path("M 4.5,16.5 L 19.5,7.5"),
            circle(12, 12, 7.6),
        ]
    if name == "shield":
        return [
            path("M 12.0,3.2 L 19.2,6.2 L 19.2,11.6 C 19.2,16.2 16.0,19.4 12.0,20.8 C 8.0,19.4 4.8,16.2 4.8,11.6 L 4.8,6.2 Z"),
            path("M 9.2,12.2 L 11.2,14.2 L 15.2,9.8", sw=1.8),
        ]
    if name == "flask":
        return [
            line(9.2, 3.6, 14.8, 3.6),
            path("M 10.2,3.6 L 10.2,8.8 L 5.4,17.4 C 4.8,18.5 5.6,19.8 6.8,19.8 L 17.2,19.8 C 18.4,19.8 19.2,18.5 18.6,17.4 L 13.8,8.8 L 13.8,3.6"),
            line(7.4, 15.0, 16.6, 15.0, sw=1.6),
        ]
    if name == "crosshair":
        return [
            circle(12, 12, 6.2),
            circle(12, 12, 1.3, fill=True),
            line(12, 2.8, 12, 7.2),
            line(12, 16.8, 12, 21.2),
            line(2.8, 12, 7.2, 12),
            line(16.8, 12, 21.2, 12),
        ]
    if name == "gauge":
        return [
            path("M 4.2,16.8 C 3.4,15.3 3.0,13.7 3.0,12.0 C 3.0,7.0 7.0,3.2 12.0,3.2 C 17.0,3.2 21.0,7.0 21.0,12.0 C 21.0,13.7 20.6,15.3 19.8,16.8"),
            line(12.0, 14.2, 16.4, 8.6),
            circle(12.0, 14.6, 1.6, fill=True),
        ]
    if name == "signal":
        return [
            line(5.0, 19.5, 5.0, 15.5, sw=2.4),
            line(9.6, 19.5, 9.6, 12.2, sw=2.4),
            line(14.4, 19.5, 14.4, 8.8, sw=2.4),
            line(19.0, 19.5, 19.0, 5.2, sw=2.4),
        ]
    if name == "keycap":
        return [
            rrect(8.6, 3.6, 6.8, 6.8, 1.6),
            rrect(3.2, 13.2, 6.8, 6.8, 1.6),
            rrect(14.0, 13.2, 6.8, 6.8, 1.6),
            line(12.0, 6.0, 12.0, 8.0, sw=1.5),
        ]
    if name == "cursor":
        return [
            path("M 5.5,3.8 L 19.0,11.6 L 12.8,13.5 L 10.6,19.8 Z"),
            line(13.0, 13.8, 17.6, 18.4),
        ]
    if name == "pin":
        return [
            path("M 12.0,21.0 C 12.0,21.0 18.2,14.8 18.2,10.2 C 18.2,6.7 15.4,4.0 12.0,4.0 C 8.6,4.0 5.8,6.7 5.8,10.2 C 5.8,14.8 12.0,21.0 12.0,21.0 Z"),
            circle(12.0, 10.2, 2.3),
        ]
    if name == "clock":
        return [
            circle(12, 12, 8.5),
            path("M 12.0,7.2 L 12.0,12.0 L 15.4,14.2"),
        ]
    if name == "lockchat":
        return [
            rrect(5.2, 10.6, 13.6, 9.6, 2.2),
            path("M 8.2,10.6 L 8.2,7.6 C 8.2,5.5 9.9,3.8 12.0,3.8 C 14.1,3.8 15.8,5.5 15.8,7.6 L 15.8,10.6"),
            circle(12.0, 15.2, 1.2, fill=True),
        ]
    if name == "mic":
        return [
            rrect(9.0, 3.2, 6.0, 10.4, 3.0),
            path("M 5.6,11.0 C 5.6,14.5 8.4,17.2 12.0,17.2 C 15.6,17.2 18.4,14.5 18.4,11.0"),
            line(12.0, 17.2, 12.0, 20.6),
            line(8.8, 20.6, 15.2, 20.6),
        ]
    if name == "headset":
        return [
            path("M 4.4,14.2 L 4.4,11.6 C 4.4,7.3 7.8,4.0 12.0,4.0 C 16.2,4.0 19.6,7.3 19.6,11.6 L 19.6,14.2"),
            rrect(3.6, 13.2, 3.6, 6.2, 1.5),
            rrect(16.8, 13.2, 3.6, 6.2, 1.5),
        ]
    if name == "film":
        return [
            rrect(3.2, 4.8, 17.6, 14.4, 2.0),
            line(7.6, 4.8, 7.6, 19.2, sw=1.6),
            line(16.4, 4.8, 16.4, 19.2, sw=1.6),
            line(3.2, 12.0, 7.6, 12.0, sw=1.6),
            line(16.4, 12.0, 20.8, 12.0, sw=1.6),
        ]
    if name == "eye_off":
        return [
            path("M 3.2,12.0 C 5.8,7.4 8.6,5.6 12.0,5.6 C 15.4,5.6 18.2,7.4 20.8,12.0"),
            path("M 5.6,15.6 C 7.6,17.6 9.7,18.4 12.0,18.4 C 15.4,18.4 18.2,16.6 20.8,12.0"),
            line(4.0, 4.0, 20.0, 20.0),
        ]
    if name == "chevron":
        return [path("M 8.5,5.5 L 15.5,12.0 L 8.5,18.5", sw=2.2)]
    if name == "grip":
        return [
            circle(16.5, 7.5, 1.3, fill=True),
            circle(16.5, 12.0, 1.3, fill=True),
            circle(12.0, 12.0, 1.3, fill=True),
            circle(16.5, 16.5, 1.3, fill=True),
            circle(12.0, 16.5, 1.3, fill=True),
            circle(7.5, 16.5, 1.3, fill=True),
        ]
    if name == "key":
        return [
            circle(8.2, 14.8, 4.0),
            line(11.2, 11.8, 19.2, 3.8),
            line(16.4, 6.6, 19.0, 9.2),
            line(19.0, 4.0, 21.0, 6.0),
        ]
    if name == "info":
        return [
            circle(12, 12, 8.5),
            circle(12, 8.2, 1.1, fill=True),
            line(12, 11.4, 12, 16.2),
        ]
    if name == "bell":
        return [
            path("M 17.6,15.2 L 17.6,10.4 C 17.6,7.1 15.1,4.6 12.0,4.6 C 8.9,4.6 6.4,7.1 6.4,10.4 L 6.4,15.2 L 4.4,17.4 L 19.6,17.4 Z"),
            path("M 9.8,19.8 C 10.4,20.7 11.1,21.1 12.0,21.1 C 12.9,21.1 13.6,20.7 14.2,19.8"),
        ]
    if name == "send":
        return [
            path("M 20.4,3.8 L 3.4,10.8 L 10.2,13.6 L 13.0,20.4 Z"),
            line(10.2, 13.6, 19.8, 4.4, sw=1.7),
        ]
    raise ValueError(f"Unknown icon name: {name}")


def render_cell(name: str, out_png: Path, tint_color: str = "white") -> None:
    cmds = icon_cmds(name)
    body = "\n".join(cmds)
    mvg = (
        f"push graphic-context\n"
        f"scale {SCALE:.6f},{SCALE:.6f}\n"
        f"stroke-linecap round\n"
        f"stroke-linejoin round\n"
        f"{body}\n"
        f"pop graphic-context"
    )
    cmd = [
        "convert",
        "-size", f"{SS_PX}x{SS_PX}",
        "xc:none",
        "-draw", mvg,
        "-filter", "Lanczos",
        "-resize", f"{CELL}x{CELL}",
    ]
    if tint_color != "white":
        cmd += ["-fill", tint_color, "-colorize", "100"]
    cmd.append("PNG32:" + str(out_png))
    subprocess.run(cmd, check=True)


def montage_grid(cells: list[Path], cols: int, rows: int, out_png: Path) -> None:
    out_png.parent.mkdir(parents=True, exist_ok=True)
    # Build rows cleanly via +append then -append so cell offsets stay exact (Nx64)
    row_imgs = []
    with tempfile.TemporaryDirectory() as td:
        for r in range(rows):
            row_path = Path(td) / f"row_{r}.png"
            row_cells = [str(c) for c in cells[r * cols:(r + 1) * cols]]
            subprocess.run(["convert", *row_cells, "+append", "PNG32:" + str(row_path)], check=True)
            row_imgs.append(str(row_path))
        if len(row_imgs) == 1:
            subprocess.run(["convert", row_imgs[0], "-strip", "PNG32:" + str(out_png)], check=True)
        else:
            subprocess.run(["convert", *row_imgs, "-append", "-strip", "PNG32:" + str(out_png)], check=True)


def update_manifest(manifest_path: Path, asset_id: str, target_file: Path) -> None:
    data_bytes = target_file.read_bytes()
    sha = hashlib.sha256(data_bytes).hexdigest()
    size = len(data_bytes)
    lines = manifest_path.read_text(encoding="utf-8").splitlines()
    out_lines = []
    updated = False
    for ln in lines:
        if f'"id":"{asset_id}"' in ln or f'"id": "{asset_id}"' in ln:
            stripped = ln.rstrip()
            comma = "," if stripped.endswith(",") else ""
            obj = json.loads(stripped.rstrip(","))
            obj["sha256"] = sha
            obj["size"] = size
            indent = ln[:len(ln) - len(ln.lstrip())]
            out_lines.append(indent + json.dumps(obj, separators=(",", ":")) + comma)
            updated = True
        else:
            out_lines.append(ln)
    if not updated:
        raise RuntimeError(f"Asset {asset_id} not found in {manifest_path}")
    manifest_path.write_text("\n".join(out_lines) + "\n", encoding="utf-8")
    print(f"updated {manifest_path.name}: {asset_id} sha256={sha[:12]}... size={size}")


def main() -> None:
    assert len(NAMES) == 64
    assert len(UI_SYMBOL_MAP) == 16
    assert len(NAV_ICON_MAP) == 6

    with tempfile.TemporaryDirectory() as td:
        tmp = Path(td)
        # Cache rendered white cells by name
        white_cache: dict[str, Path] = {}
        needed = set(NAMES) | set(UI_SYMBOL_MAP) | set(NAV_ICON_MAP)
        for name in sorted(needed):
            p = tmp / f"{name}_white.png"
            render_cell(name, p, "white")
            white_cache[name] = p

        # 1. glyphs.png (512x512, 8x8)
        montage_grid([white_cache[n] for n in NAMES], 8, 8, OUT_GLYPHS)
        print(f"wrote {OUT_GLYPHS} ({OUT_GLYPHS.stat().st_size} bytes)")

        # 2. nav_icons.png (384x64, 6x1)
        montage_grid([white_cache[n] for n in NAV_ICON_MAP], 6, 1, OUT_NAV)
        print(f"wrote {OUT_NAV} ({OUT_NAV.stat().st_size} bytes)")

        # 3. ui-symbols.png (1024x256, 16x4: white, sky, muted, ember)
        row_tints = ["white", "#5AA9FF", "#9CA3AF", "#E25303"]
        ui_cells: list[Path] = []
        for r_idx, tint in enumerate(row_tints):
            for name in UI_SYMBOL_MAP:
                if tint == "white":
                    ui_cells.append(white_cache[name])
                else:
                    p = tmp / f"{name}_r{r_idx}.png"
                    render_cell(name, p, tint)
                    ui_cells.append(p)
        montage_grid(ui_cells, 16, 4, OUT_UI_EXT)
        OUT_UI_V1.parent.mkdir(parents=True, exist_ok=True)
        OUT_UI_V1.write_bytes(OUT_UI_EXT.read_bytes())
        print(f"wrote {OUT_UI_EXT} & {OUT_UI_V1} ({OUT_UI_EXT.stat().st_size} bytes)")

    # 4. Sync manifest hashes & sizes
    update_manifest(MOD_MANIFEST, "maple-icons", OUT_UI_EXT)
    update_manifest(V1_MANIFEST, "maple-icons", OUT_UI_V1)


if __name__ == "__main__":
    main()
