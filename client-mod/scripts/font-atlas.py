#!/usr/bin/env python3
"""Bakes the smooth UI font into glyph atlases, one per pixel density.

Each atlas k draws the font at k window pixels per GUI unit, so text lands
1:1 on screen pixels at GUI scale k and needs no texture filtering. Writes
inter-<k>.png (white, coverage in alpha) and inter-<k>.txt (metrics) into
common/src/main/resources/assets/cairn_client/font/.

Usage: python3 scripts/font-atlas.py   (needs Pillow)
"""
import os
from PIL import Image, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FONT = os.path.join(ROOT, "fonts", "Inter-Medium.ttf")
OUT = os.path.join(ROOT, "common", "src", "main", "resources", "assets", "cairn_client", "font")
EM = 9.0          # GUI units per em: capitals end up about 6.5 units tall, like Minecraft's 7
BASELINE = 7      # GUI units from the top of a text line to the baseline, as in Minecraft
SCALES = range(1, 7)
WIDTH = 1024

CHARS = [c for c in range(0x20, 0x7F)] + list(range(0xA0, 0x180)) + [0x218, 0x219, 0x21A, 0x21B] + \
    [0x2013, 0x2014, 0x2018, 0x2019, 0x201C, 0x201D, 0x2022, 0x2026, 0x20AC, 0x2122, 0x2190, 0x2191, 0x2192, 0x2193, 0x2713]


def bake(k):
    font = ImageFont.truetype(FONT, round(EM * k))
    missing = bytes(font.getmask(chr(0xE000)))
    glyphs = []
    for code in CHARS:
        ch = chr(code)
        if code != 0x20 and bytes(font.getmask(ch)) == missing:
            continue
        advance = font.getlength(ch)
        box = font.getbbox(ch, anchor="ls")
        w, h = box[2] - box[0], box[3] - box[1]
        img = None
        if w > 0 and h > 0:
            img = Image.new("L", (w, h), 0)
            from PIL import ImageDraw
            ImageDraw.Draw(img).text((-box[0], -box[1]), ch, font=font, fill=255, anchor="ls")
            # Light text on dark panels reads thin with linear blending; lift partial coverage a little.
            img = img.point(lambda a: 0 if a == 0 else min(255, round(255 * (a / 255) ** 0.8)))
        glyphs.append((code, advance, box[0], box[1], w, h, img))
    # Shelf packing with a one-pixel gap so neighbors never bleed in.
    x = y = row = 1
    placed = []
    for code, advance, ox, oy, w, h, img in glyphs:
        if x + w + 1 > WIDTH:
            x, y, row = 1, y + row + 1, 0
        placed.append((code, advance, ox, oy, w, h, img, x, y))
        x += w + 1
        row = max(row, h)
    height = 1
    while height < y + row + 1:
        height *= 2
    atlas = Image.new("LA", (WIDTH, height), (255, 0))
    lines = ["# code advance xoff yoff w h u v (pixels at %d per GUI unit), baseline %d" % (k, BASELINE * k)]
    for code, advance, ox, oy, w, h, img, px, py in placed:
        if img is not None:
            atlas.paste(Image.merge("LA", (Image.new("L", img.size, 255), img)), (px, py))
        lines.append("%d %.3f %d %d %d %d %d %d" % (code, advance, ox, oy, w, h, px, py))
    atlas.convert("RGBA").save(os.path.join(OUT, "inter-%d.png" % k), optimize=True)
    with open(os.path.join(OUT, "inter-%d.txt" % k), "w") as f:
        f.write("%d %d %d\n" % (k, WIDTH, height))
        f.write("\n".join(lines) + "\n")
    return len(placed), height


os.makedirs(OUT, exist_ok=True)
for k in SCALES:
    print("scale", k, bake(k))
