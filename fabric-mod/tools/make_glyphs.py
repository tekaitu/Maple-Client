#!/usr/bin/env python3
"""Generates the Maple UI glyph sheet (white on transparent, 64px cells, 8 columns x 8 rows).

Style: solid silhouettes with the detail cut out of them (not thin outlines), so every icon stays readable at the 10-16 px it is
drawn at in the game. All shapes are built here from primitives, so the sheet is original Maple artwork. It is tinted at draw time
by dev.mapleclient.client.ui.Glyphs. Run: python3 tools/make_glyphs.py  (writes src/main/resources/assets/maple_core/textures/gui/glyphs.png)
Glyph order must match NAMES and dev.mapleclient.core.render.Icons.
"""
import math
import sys
from pathlib import Path
from PIL import Image, ImageDraw

CELL, COLS, ROWS, SS = 64, 8, 8, 8          # supersample factor
K = SS
W = (255, 255, 255, 255)
CLEAR = (0, 0, 0, 0)
OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/maple_core/textures/gui/glyphs.png"


class Pen:
    """Draws in a 64-unit grid. Every call takes cut=True to remove pixels instead of adding them (the detail inside a solid shape)."""
    def __init__(self, img, ox, oy):
        self.d = ImageDraw.Draw(img); self.ox = ox; self.oy = oy

    def p(self, x, y): return (self.ox + x * K, self.oy + y * K)
    def col(self, cut): return CLEAR if cut else W

    def circle(self, c, r, cut=False):
        x, y = self.p(*c); rp = r * K
        self.d.ellipse((x - rp, y - rp, x + rp, y + rp), fill=self.col(cut))

    def ring(self, c, r, w, cut=False):
        x, y = self.p(*c); rp = r * K
        self.d.ellipse((x - rp, y - rp, x + rp, y + rp), outline=self.col(cut), width=int(w * K))

    def oval(self, box, w, cut=False):
        a = self.p(box[0], box[1]); b = self.p(box[2], box[3])
        self.d.ellipse((a[0], a[1], b[0], b[1]), outline=self.col(cut), width=int(w * K))

    def rrect(self, box, r, cut=False):
        a = self.p(box[0], box[1]); b = self.p(box[2], box[3])
        self.d.rounded_rectangle((a[0], a[1], b[0], b[1]), radius=r * K, fill=self.col(cut))

    def rrect_line(self, box, r, w, cut=False):
        a = self.p(box[0], box[1]); b = self.p(box[2], box[3])
        self.d.rounded_rectangle((a[0], a[1], b[0], b[1]), radius=r * K, outline=self.col(cut), width=int(w * K))

    def poly(self, pts, round_=0.0, cut=False):
        """A filled polygon; round_ softens its corners (it also grows the shape by about round_/2 on every side)."""
        self.d.polygon([self.p(*a) for a in pts], fill=self.col(cut))
        if round_ > 0: self.line(pts + [pts[0]], round_, cut)

    def line(self, pts, w, cut=False):
        pts = [self.p(*a) for a in pts]; wp = w * K; c = self.col(cut)
        self.d.line(pts, fill=c, width=int(wp), joint="curve")
        for x, y in pts:
            self.d.ellipse((x - wp / 2, y - wp / 2, x + wp / 2, y + wp / 2), fill=c)

    def arc(self, box, a0, a1, w, cut=False):
        x0, y0 = self.p(box[0], box[1]); x1, y1 = self.p(box[2], box[3]); wp = int(w * K); c = self.col(cut)
        self.d.arc((x0, y0, x1, y1), a0, a1, fill=c, width=wp)
        cx, cy, rx, ry = (x0 + x1) / 2, (y0 + y1) / 2, (x1 - x0) / 2 - wp / 2, (y1 - y0) / 2 - wp / 2
        for a in (a0, a1):
            px, py = cx + rx * math.cos(math.radians(a)), cy + ry * math.sin(math.radians(a))
            self.d.ellipse((px - wp / 2, py - wp / 2, px + wp / 2, py + wp / 2), fill=c)

    def pie(self, box, a0, a1, cut=False):
        x0, y0 = self.p(box[0], box[1]); x1, y1 = self.p(box[2], box[3])
        self.d.pieslice((x0, y0, x1, y1), a0, a1, fill=self.col(cut))


def q(a, c, b, n=14):
    return [((1 - t) ** 2 * a[0] + 2 * (1 - t) * t * c[0] + t * t * b[0], (1 - t) ** 2 * a[1] + 2 * (1 - t) * t * c[1] + t * t * b[1]) for t in [i / n for i in range(n + 1)]]


def rot(pts, c, deg):
    a = math.radians(deg); ca, sa = math.cos(a), math.sin(a)
    return [(c[0] + (x - c[0]) * ca - (y - c[1]) * sa, c[1] + (x - c[0]) * sa + (y - c[1]) * ca) for x, y in pts]


def star_pts(cx, cy, ro, ri, n=5, start=-90):
    pts = []
    for i in range(n * 2):
        r = ro if i % 2 == 0 else ri; a = math.radians(start + i * 180 / n); pts.append((cx + r * math.cos(a), cy + r * math.sin(a)))
    return pts


def spark(p, cx, cy, r):
    k = r * 0.3
    p.poly([(cx, cy - r), (cx + k, cy - k), (cx + r, cy), (cx + k, cy + k), (cx, cy + r), (cx - k, cy + k), (cx - r, cy), (cx - k, cy - k)], 1.6)


# ---- navigation and main menu -------------------------------------------------------------------------------------------
def person_shape(p, cx, cy, s=1.0, cut=False, grow=0.0):
    p.circle((cx, cy), 10 * s + grow, cut)
    p.rrect((cx - 20 * s - grow, cy + 15 * s - grow, cx + 20 * s + grow, cy + 48 * s + grow), 14 * s, cut)

def person(p):
    person_shape(p, 32, 19); p.rrect((8, 52, 56, 70), 0, cut=True)   # shoulders end in a clean flat edge
def people(p):
    person_shape(p, 44, 21, 0.72); p.rrect((0, 52, 64, 70), 0, cut=True)
    person_shape(p, 24, 24, 0.9, cut=True, grow=3.2); person_shape(p, 24, 24, 0.9); p.rrect((0, 54, 64, 70), 0, cut=True)
def shirt(p):
    p.poly([(23, 9), (7, 18), (13, 31), (21, 27), (21, 55), (43, 55), (43, 27), (51, 31), (57, 18), (41, 9)], 3)
    p.poly([(25, 8), (39, 8), (32, 19)], 0, cut=True)
def camera(p):
    p.rrect((6, 17, 58, 54), 8); p.poly([(21, 18), (25, 10), (39, 10), (43, 18)], 3)
    p.circle((32, 35), 12.5, cut=True); p.circle((32, 35), 7)
def bag(p):
    p.arc((21, 6, 43, 34), 180, 360, 5.2); p.rrect((10, 22, 54, 57), 7)
    p.circle((23, 30), 2.8, cut=True); p.circle((41, 30), 2.8, cut=True)
def power(p):
    p.arc((11, 11, 53, 53), 305, 235, 7.4); p.line([(32, 7), (32, 30)], 7.4)
def grid(p):
    for x in (7, 35):
        for y in (7, 35): p.rrect((x, y, x + 22, y + 22), 6)
def bubbles(p):
    p.rrect((5, 7, 43, 38), 10); p.poly([(11, 34), (11, 50), (26, 36)], 2)
    p.rrect((24, 22, 61, 52), 10, cut=True); p.poly([(40, 47), (50, 62), (53, 47)], 2, cut=True)
    p.rrect((27, 25, 59, 50), 9); p.poly([(44, 46), (52, 59), (54, 46)], 2)
    for x in (37, 43, 49): p.circle((x, 37.5), 2.2, cut=True)
def gear(p):
    for i in range(8):
        a = i * 45; p.poly(rot([(32 + 13, 32 - 5.2), (32 + 26, 32 - 4), (32 + 26, 32 + 4), (32 + 13, 32 + 5.2)], (32, 32), a), 1.4)
    p.circle((32, 32), 19); p.circle((32, 32), 8, cut=True)
def gem(p):
    p.poly([(17, 9), (47, 9), (60, 24), (32, 58), (4, 24)], 3)
    p.line([(4.5, 24), (59.5, 24)], 2.6, cut=True); p.line([(22, 9), (27, 24), (32, 55)], 2.6, cut=True); p.line([(42, 9), (37, 24), (32, 55)], 2.6, cut=True)
def box(p):
    p.rrect((5, 9, 59, 25), 5); p.rrect((9, 28, 55, 56), 5); p.rrect((25, 35, 39, 40), 2.5, cut=True)
def lst(p):
    for y in (15, 32, 49):
        p.circle((12, y), 4.6); p.line([(24, y), (55, y)], 7.2)
def plus(p): p.line([(32, 9), (32, 55)], 9.4); p.line([(9, 32), (55, 32)], 9.4)
def refresh(p):
    p.arc((11, 11, 53, 53), 30, 310, 7.4)
    a = math.radians(310); cx = cy = 32; r = 21
    px, py = cx + r * math.cos(a), cy + r * math.sin(a); tx, ty = -math.sin(a), math.cos(a); nx, ny = math.cos(a), math.sin(a)
    p.poly([(px + tx * 13, py + ty * 13), (px + nx * 13, py + ny * 13), (px - nx * 13, py - ny * 13)], 2)
def back(p): p.line([(54, 32), (12, 32)], 8.4); p.line([(28, 15), (11, 32), (28, 49)], 8.4)
def ext(p):
    p.rrect((7, 17, 45, 57), 8); p.rrect((14, 24, 38, 50), 3, cut=True)
    p.line([(30, 36), (55, 11)], 7.4); p.line([(36, 9), (56, 9), (56, 29)], 7.4)
def pencil(p):
    c = (32, 32)
    p.poly(rot([(24, 5), (40, 5), (40, 42), (32, 58), (24, 42)], c, 45), 1.6)
    p.line(rot([(22, 15), (42, 15)], c, 45), 2.8, cut=True); p.line(rot([(22, 42), (42, 42)], c, 45), 2.8, cut=True)
def trash(p):
    p.rrect((8, 14, 56, 22), 4); p.rrect((22, 7, 42, 17), 3)
    p.poly([(14, 25), (50, 25), (47, 55), (17, 55)], 5)
    p.line([(26, 32), (26, 49)], 3.6, cut=True); p.line([(38, 32), (38, 49)], 3.6, cut=True)
def star(p):
    p.poly(star_pts(32, 34, 26, 11.5), 3)
def globe(p):
    p.circle((32, 32), 27); p.oval((20, 5, 44, 59), 3.4, cut=True); p.line([(5, 32), (59, 32)], 3.4, cut=True)
    p.line(q((9, 19), (32, 24), (55, 19), 10), 3, cut=True); p.line(q((9, 45), (32, 40), (55, 45), 10), 3, cut=True)
def check(p): p.line([(11, 34), (26, 49), (53, 17)], 9)
def search(p):
    p.ring((27, 27), 18, 7.6); p.line([(40, 40), (56, 56)], 8.4)
def server(p):
    p.rrect((6, 8, 58, 29), 7); p.rrect((6, 35, 58, 56), 7)
    for y in (18.5, 45.5): p.circle((17, y), 3, cut=True); p.line([(28, y), (46, y)], 3.6, cut=True)
def close(p): p.line([(14, 14), (50, 50)], 8.6); p.line([(50, 14), (14, 50)], 8.6)

# ---- categories ---------------------------------------------------------------------------------------------------------
def sword(p):
    p.poly(rot([(32, 3), (38, 13), (38, 40), (26, 40), (26, 13)], (32, 32), 45), 1.6)
    p.line(rot([(16, 42), (48, 42)], (32, 32), 45), 6.2)
    p.line(rot([(32, 42), (32, 55)], (32, 32), 45), 6.6)
    x, y = rot([(32, 58)], (32, 32), 45)[0]; p.circle((x, y), 4.4)
def move(p):
    p.poly([(36, 12), (58, 32), (36, 52), (36, 40), (22, 40), (22, 24), (36, 24)], 3)
    p.line([(5, 25), (13, 25)], 5.6); p.line([(5, 39), (13, 39)], 5.6)
def eye(p):
    pts = q((3, 32), (32, -2), (61, 32), 24) + q((61, 32), (32, 66), (3, 32), 24)[1:]
    p.poly(pts); p.circle((32, 32), 13, cut=True); p.circle((32, 32), 7.2)
def hudframe(p):
    p.rrect((4, 9, 60, 55), 9); p.rrect((11, 16, 31, 27), 3.2, cut=True); p.rrect((37, 39, 53, 48), 3.2, cut=True)
def wrench(p):
    p.line([(37, 27), (13, 51)], 11.4)
    p.circle((41, 23), 16.5)
    c = (41, 23); p.poly([c, (c[0] + 30 * math.cos(math.radians(-80)), c[1] + 30 * math.sin(math.radians(-80))), (c[0] + 30 * math.cos(math.radians(-10)), c[1] + 30 * math.sin(math.radians(-10)))], 0, cut=True)
# ---- combat / movement / render / player --------------------------------------------------------------------------------
def droplet(p):
    pts = [(32 + 24 * math.sin(math.radians(t)) * math.sin(math.radians(t / 2)), 34 - 27 * math.cos(math.radians(t))) for t in range(0, 361, 4)]
    p.poly(pts, 1.2); p.arc((17, 27, 43, 53), 105, 165, 3, cut=True)
def heart(p):
    pts = []
    for i in range(121):
        t = math.radians(i * 3); x = 16 * math.sin(t) ** 3
        y = 13 * math.cos(t) - 5 * math.cos(2 * t) - 2 * math.cos(3 * t) - math.cos(4 * t)
        pts.append((32 + x * 1.72, 29 - y * 1.72))
    p.poly(pts, 1.4)
def cube(p):
    p.poly([(32, 5), (57, 19), (57, 45), (32, 59), (7, 45), (7, 19)], 3)
    p.line([(7.5, 19.5), (32, 33), (56.5, 19.5)], 3.2, cut=True); p.line([(32, 33), (32, 58)], 3.2, cut=True)
def toggle(p):
    p.rrect((4, 17, 60, 47), 15); p.circle((44, 32), 9.5, cut=True); p.circle((44, 32), 5.4)
def orbit(p):
    p.arc((9, 9, 55, 55), 20, 300, 6.6); p.circle((32, 32), 8)
    a = math.radians(300); px, py = 32 + 23 * math.cos(a), 32 + 23 * math.sin(a); tx, ty = -math.sin(a), math.cos(a); nx, ny = math.cos(a), math.sin(a)
    p.poly([(px + tx * 12, py + ty * 12), (px + nx * 12, py + ny * 12), (px - nx * 12, py - ny * 12)], 2)
def zoom(p):
    p.ring((27, 27), 18, 7.6); p.line([(40, 40), (56, 56)], 8.4); p.line([(18, 27), (36, 27)], 4.6); p.line([(27, 18), (27, 36)], 4.6)
def sun(p):
    p.circle((32, 32), 12.5)
    for i in range(8):
        a = math.radians(i * 45); p.line([(32 + 20 * math.cos(a), 32 + 20 * math.sin(a)), (32 + 27 * math.cos(a), 32 + 27 * math.sin(a))], 5.6)
def fall(p):
    p.rrect((19, 5, 45, 31), 6); p.line([(26, 39), (26, 47)], 5.2); p.line([(38, 39), (38, 47)], 5.2); p.line([(6, 56), (58, 56)], 6)
def layers(p):
    p.poly([(32, 6), (59, 20), (32, 34), (5, 20)], 3)
    p.line([(8, 32), (32, 44), (56, 32)], 6.2); p.line([(8, 44), (32, 56), (56, 44)], 6.2)
def sparkles(p):
    spark(p, 26, 37, 22); spark(p, 50, 14, 10.5); spark(p, 52, 49, 8)
def blur(p):
    p.circle((46, 32), 14)
    for y, x1 in ((15, 29), (32, 29), (49, 29)): p.line([(5, y), (x1, y)], 6.2)
def flame(p):
    pts = q((32, 3), (48, 20), (50, 39), 12) + q((50, 39), (51, 60), (32, 60), 12)[1:] + q((32, 60), (13, 60), (14, 39), 12)[1:] + q((14, 39), (15, 28), (24, 23), 8)[1:] + q((24, 23), (25, 33), (28, 36), 8)[1:] + q((28, 36), (24, 18), (32, 3), 10)[1:]
    p.poly(pts, 1.2)
    p.poly(q((32, 38), (42, 47), (32, 56), 8) + q((32, 56), (22, 47), (32, 38), 8)[1:], 0, cut=True)
def cloud(p):
    p.circle((19, 40), 12); p.circle((34, 29), 16); p.circle((48, 40), 11.5); p.rrect((12, 38, 55, 52), 7)
def mouse(p):
    p.rrect((15, 4, 49, 60), 17); p.line([(15.5, 28), (48.5, 28)], 3.2, cut=True); p.line([(32, 11), (32, 21)], 4.6, cut=True)
def tilt(p):
    p.poly([(9, 21), (47, 6), (56, 42), (18, 58)], 5); p.line([(22, 34), (43, 27)], 4.4, cut=True)
# ---- HUD ----------------------------------------------------------------------------------------------------------------
def shield(p):
    p.poly([(32, 4), (57, 13), (55, 37), (32, 60), (9, 37), (7, 13)], 4); p.line([(32, 12), (32, 49)], 3.6, cut=True)
def flask(p):
    p.rrect((24, 5, 40, 12), 3); p.poly([(26, 11), (38, 11), (38, 24), (57, 52), (50, 59), (14, 59), (7, 52), (26, 24)], 4)
    p.line([(18, 42), (46, 42)], 3.8, cut=True)
def crosshair(p):
    p.ring((32, 32), 17, 6.4); p.circle((32, 32), 5)
    for a, b in (((32, 4), (32, 17)), ((32, 47), (32, 60)), ((4, 32), (17, 32)), ((47, 32), (60, 32))): p.line([a, b], 6.2)
def gauge(p):
    p.pie((4, 8, 60, 64), 180, 360); p.circle((32, 36), 6.4, cut=True); p.line([(32, 36), (44, 19)], 5, cut=True)
    for a in (205, 270, 335):
        r = math.radians(a); p.line([(32 + 19 * math.cos(r), 36 + 19 * math.sin(r)), (32 + 24 * math.cos(r), 36 + 24 * math.sin(r))], 3, cut=True)
    p.rrect((4, 41, 60, 52), 4)
def signal(p):
    for i, x in enumerate((6, 21, 36, 51)):
        h = 15 + i * 13; p.rrect((x, 58 - h, x + 9, 58), 3)
def keycap(p):
    p.rrect((22, 5, 42, 25), 6); p.rrect((1, 31, 21, 51), 6); p.rrect((22, 31, 42, 51), 6); p.rrect((43, 31, 63, 51), 6)
def cursor(p):
    p.poly([(14, 6), (14, 50), (26, 39), (34, 58), (44, 54), (36, 36), (51, 36)], 4)
def pin(p):
    pts = q((32, 60), (6, 34), (12, 20), 12) + q((12, 20), (18, 4), (32, 4), 12)[1:] + q((32, 4), (46, 4), (52, 20), 12)[1:] + q((52, 20), (58, 34), (32, 60), 12)[1:]
    p.poly(pts, 1.4); p.circle((32, 24), 9, cut=True)
def clock(p):
    p.circle((32, 32), 27); p.line([(32, 15), (32, 32), (44, 40)], 5.2, cut=True)
# ---- utility / social ----------------------------------------------------------------------------------------------------
def lockchat(p):
    p.rrect((4, 6, 46, 40), 10); p.poly([(11, 36), (11, 52), (27, 38)], 2)
    p.rrect((29, 29, 63, 63), 9, cut=True)
    p.arc((38, 28, 54, 48), 180, 360, 4.6); p.rrect((34, 40, 58, 59), 5)
    p.circle((46, 49), 2.8, cut=True)
def mic(p):
    p.rrect((21, 3, 43, 38), 11); p.arc((12, 18, 52, 50), 0, 180, 5.2); p.line([(32, 50), (32, 58)], 5.2); p.line([(21, 59), (43, 59)], 5.2)
def headset(p):
    p.arc((8, 6, 56, 54), 180, 360, 6); p.rrect((4, 28, 20, 52), 6); p.rrect((44, 28, 60, 52), 6)
def film(p):
    p.rrect((3, 13, 41, 51), 9); p.poly([(40, 28), (60, 15), (60, 49), (40, 36)], 3)
# ---- UI actions ----------------------------------------------------------------------------------------------------------
def eyeoff(p):
    pts = q((3, 32), (32, -2), (61, 32), 24) + q((61, 32), (32, 66), (3, 32), 24)[1:]
    p.poly(pts); p.circle((32, 32), 13, cut=True); p.circle((32, 32), 7.2)
    p.line([(11, 56), (53, 8)], 12, cut=True); p.line([(11, 56), (53, 8)], 6)
def chevron(p): p.line([(22, 10), (44, 32), (22, 54)], 9)
def grip(p):
    p.line([(57, 17), (17, 57)], 5.4); p.line([(57, 33), (33, 57)], 5.4); p.line([(57, 49), (49, 57)], 5.4)
def keyglyph(p):
    p.circle((19, 32), 15); p.circle((19, 32), 5.4, cut=True); p.line([(32, 32), (58, 32)], 7.2); p.line([(48, 32), (48, 45)], 6); p.line([(57, 32), (57, 42)], 6)
def info(p):
    p.circle((32, 32), 28); p.circle((32, 19), 4, cut=True); p.line([(32, 29), (32, 47)], 6.2, cut=True)


GLYPHS = [person, people, shirt, camera, bag, power, grid, bubbles,
          gear, gem, box, lst, plus, refresh, back, ext,
          pencil, trash, star, globe, check, search, server, close,
          sword, move, eye, hudframe, wrench, droplet, heart, cube,
          toggle, orbit, zoom, sun, fall, layers, sparkles, blur,
          flame, cloud, mouse, tilt, shield, flask, crosshair, gauge,
          signal, keycap, cursor, pin, clock, lockchat, mic, headset,
          film, eyeoff, chevron, grip, keyglyph, info]
NAMES = "SINGLEPLAYER MULTIPLAYER COSMETICS SCREENSHOTS STORE POWER GRID CHAT SETTINGS GEM BOX LIST ADD REFRESH BACK EXTERNAL EDIT DELETE STAR GLOBE CHECK SEARCH SERVER CLOSE SWORD MOVE EYE HUD TOOLS DROPLET HEART CUBE TOGGLE ORBIT ZOOM SUN FALL LAYERS SPARKLES BLUR FLAME CLOUD MOUSE TILT SHIELD FLASK CROSSHAIR GAUGE SIGNAL KEYCAP CURSOR PIN CLOCK LOCKCHAT MIC HEADSET FILM EYE_OFF CHEVRON GRIP KEY INFO".split()


def main():
    assert len(GLYPHS) == len(NAMES) <= COLS * ROWS
    sheet = Image.new("RGBA", (COLS * CELL * SS, ROWS * CELL * SS), (0, 0, 0, 0))
    for i, fn in enumerate(GLYPHS):
        fn(Pen(sheet, (i % COLS) * CELL * SS, (i // COLS) * CELL * SS))
    sheet = sheet.resize((COLS * CELL, ROWS * CELL), Image.LANCZOS)
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else OUT
    out.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(out, optimize=True)
    print(f"wrote {out} {sheet.size}")
    print("indices:", ", ".join(f"{n}={i}" for i, n in enumerate(NAMES)))


if __name__ == "__main__": main()
