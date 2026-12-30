#!/usr/bin/env python3
"""Build Approaching Darkness branding (CurseForge avatar + description banner)
from the vanilla Minecraft 1.12.2 textures.

Source assets (direct Minecraft 1.12.2 files):
  assets/minecraft/textures/environment/moon_phases.png  -> phase 4 (New Moon)
  assets/minecraft/textures/blocks/{grass_top,grass_side,dirt,stone,log_oak,leaves_oak,torch_on}.png

Usage: python3 tools/make_branding.py --jar /path/to/minecraft_merged-1.12.2.jar
"""
import argparse
import io
import math
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "branding"

NIGHT_CENTER = (13, 20, 38)
NIGHT_EDGE = (1, 2, 4)


def load_asset(jar, name):
    with zipfile.ZipFile(jar) as z:
        data = z.read("assets/minecraft/textures/" + name)
    return Image.open(io.BytesIO(data)).convert("RGBA")


def radial_background(size, center_rgb, edge_rgb, cy_ratio=0.47):
    w, h = size
    img = Image.new("RGB", (w, h), edge_rgb)
    px = img.load()
    cx, cy = w / 2.0, h * cy_ratio
    max_d = math.hypot(w / 2.0, max(cy, h - cy))
    for y in range(h):
        for x in range(w):
            d = math.hypot(x - cx, y - cy) / max_d
            t = min(1.0, max(0.0, d)) ** 1.35
            px[x, y] = tuple(
                int(round(center_rgb[i] + (edge_rgb[i] - center_rgb[i]) * t)) for i in range(3)
            )
    return img.convert("RGBA")


def new_moon_disc(moon_sheet, diameter, enhance=1.0):
    """Crop the vanilla phase-4 (new moon, col 0 row 1) cell, mask it to a disc,
    brighten its faint earthshine pixels so the pixel texture reads, and upscale
    nearest-neighbour (keeps Minecraft's 16x16-ish pixel look)."""
    cell_w, cell_h = moon_sheet.width // 4, moon_sheet.height // 2
    cell = moon_sheet.crop((0, cell_h, cell_w, cell_h * 2)).convert("RGB")
    # Vanilla phase 4 is almost black with a faint blue-grey rim (max ~12,18,31).
    boosted = Image.new("RGBA", cell.size, (0, 0, 0, 0))
    src, dst = cell.load(), boosted.load()
    for y in range(cell.height):
        for x in range(cell.width):
            r, g, b = src[x, y]
            lum = (r + g + b) / 3.0
            # map 0..31 to a visible 8..118 cool earthshine, keep darker pixels darker
            v = min(1.0, lum / 22.0)
            v = (v ** 0.75) * enhance
            dst[x, y] = (
                int(8 + 34 * v),
                int(12 + 50 * v),
                int(22 + 88 * v),
                255,
            )
    # Circular alpha mask: the vanilla cell is a square texture with a round moon.
    mask = Image.new("L", cell.size, 0)
    md = ImageDraw.Draw(mask)
    md.ellipse((1, 1, cell.width - 2, cell.height - 2), fill=255)
    boosted.putalpha(mask)
    return boosted.resize((diameter, diameter), Image.Resampling.NEAREST)


def add_glow(canvas, center, radius, color=(54, 82, 128), strength=110):
    glow = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    cx, cy = center
    for i in range(9, 0, -1):
        r = radius + i * radius * 0.055
        a = int(strength * (1.0 - i / 10.0) ** 2.1)
        gd.ellipse((cx - r, cy - r, cx + r, cy + r), fill=color + (a,))
    glow = glow.filter(ImageFilter.GaussianBlur(radius * 0.045))
    return Image.alpha_composite(canvas, glow)


def make_icon(moon):
    size = 512
    canvas = radial_background((size, size), NIGHT_CENTER, NIGHT_EDGE, cy_ratio=0.5)
    # subtle cold vignette ring around the moonless disc
    canvas = add_glow(canvas, (size / 2, size / 2), 180, (55, 83, 132), 105)
    disc = new_moon_disc(moon, 348, enhance=1.0)
    canvas.alpha_composite(disc, (int((size - disc.width) / 2), int((size - disc.height) / 2)))
    # 2px faint pixel ring to mark the moonless outline (still pitch black inside)
    d = ImageDraw.Draw(canvas)
    r = 174
    cx = cy = size // 2
    d.ellipse((cx - r, cy - r, cx + r, cy + r), outline=(58, 82, 124, 150), width=2)
    out = canvas.convert("RGB")
    OUT.mkdir(parents=True, exist_ok=True)
    big = OUT / "approachingdarkness-icon-512.png"
    out.save(big, optimize=True)
    out.resize((128, 128), Image.Resampling.LANCZOS).save(
        OUT / "approachingdarkness-icon-128.png", optimize=True
    )
    print("icon", big.stat().st_size, "bytes", out.size)


def block_tile(tex, tile, shade=1.0):
    t = tex.resize((tile, tile), Image.Resampling.NEAREST).convert("RGBA")
    if shade != 1.0:
        r, g, b, a = t.split()
        rgb = Image.merge("RGB", (r, g, b)).point(lambda v: int(v * shade))
        t = Image.merge("RGBA", (*rgb.split(), a))
    return t


def make_banner(jar, moon):
    w, h = 1280, 720
    canvas = radial_background((w, h), (10, 16, 30), (1, 1, 3), cy_ratio=0.36)
    # moonless disc high in the sky, with a faint cold halo
    canvas = add_glow(canvas, (930, 220), 150, (46, 70, 110), 95)
    disc = new_moon_disc(moon, 300, enhance=0.95)
    canvas.alpha_composite(disc, (930 - 150, 220 - 150))
    dr = ImageDraw.Draw(canvas)
    dr.ellipse((930 - 151, 220 - 151, 930 + 151, 220 + 151), outline=(50, 72, 108, 140), width=2)

    tex = {
        "grass_top": load_asset(jar, "blocks/grass_top.png"),
        "grass_side": load_asset(jar, "blocks/grass_side.png"),
        "dirt": load_asset(jar, "blocks/dirt.png"),
        "stone": load_asset(jar, "blocks/stone.png"),
        "log": load_asset(jar, "blocks/log_oak.png"),
        "leaves": load_asset(jar, "blocks/leaves_oak.png"),
        "torch": load_asset(jar, "blocks/torch_on.png"),
    }
    tile = 64
    cols = w // tile + 1
    rows = h // tile + 1
    # blocky terrain silhouette: heights per column (in tiles from the top)
    heights = []
    for i in range(cols):
        wave = 0.5 + 0.5 * math.sin(i * 0.55) * math.cos(i * 0.21)
        heights.append(int(h / tile) - 3 - int(round(wave * 1.8)))
    # compose world (a spare row above ground so dips render cleanly)
    for i in range(cols):
        top = heights[i]
        x = i * tile
        for y in range(top, rows):
            if y == top:
                tile_img = block_tile(tex["grass_top"], tile, 0.34)
            elif y == top + 1:
                tile_img = block_tile(tex["grass_side"], tile, 0.36)
            elif y == top + 2:
                tile_img = block_tile(tex["dirt"], tile, 0.30)
            else:
                tile_img = block_tile(tex["stone"] if (i + y) % 5 == 0 else tex["dirt"], tile, 0.22)
            canvas.alpha_composite(tile_img, (x, y * tile))

    # two oak trees on the terrain (dark silhouettes): trunk of 5 logs + leaf crown
    def tree(col, trunk_h):
        base_y = heights[col] - 1  # sits on the grass block top
        x = col * tile
        for k in range(1, trunk_h + 1):
            canvas.alpha_composite(block_tile(tex["log"], tile, 0.30), (x, (base_y - k) * tile))
        crown_top = base_y - trunk_h - 2
        for dx in (-1, 0, 1, 2):
            for dy in range(0, 3):
                if dx in (-1, 2) and dy in (0, 2):
                    continue
                canvas.alpha_composite(
                    block_tile(tex["leaves"], tile, 0.24), (x + dx * tile, (crown_top + dy) * tile)
                )

    tree(4, 6)
    tree(8, 5)
    tree(15, 7)

    # a single torch glow on the ground showing block light still works
    torch_col, torch_row = 11, heights[11] - 1
    tx, ty = torch_col * tile + 16, (torch_row * tile) - 12
    glow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    gp = glow.load()
    cx, cy = tx + 16, ty + 34
    for yy in range(max(0, cy - 150), min(h, cy + 150)):
        for xx in range(max(0, cx - 150), min(w, cx + 150)):
            dist = math.hypot(xx - cx, yy - cy) / 150.0
            if dist < 1.0:
                a = int(120 * (1.0 - dist) ** 2.4)
                r, g, b, old = gp[xx, yy]
                gp[xx, yy] = (255, 170, 70, min(255, a + old))
    canvas = Image.alpha_composite(canvas, glow.filter(ImageFilter.GaussianBlur(10)))
    torch = tex["torch"].resize((32, 64), Image.Resampling.NEAREST)
    canvas.alpha_composite(torch, (tx, ty))

    # title text (dark-to-white, clean)
    font_paths = [
        "/System/Library/Fonts/Supplemental/Andale Mono.ttf",
        "/System/Library/Fonts/Menlo.ttc",
        "/Library/Fonts/Arial.ttf",
    ]
    from PIL import ImageFont

    font = None
    for fp in font_paths:
        if Path(fp).exists():
            font = ImageFont.truetype(fp, 64)
            small = ImageFont.truetype(fp, 24)
            break
    if font is not None:
        d = ImageDraw.Draw(canvas)
        d.text((64, 64), "APPROACHING DARKNESS", font=font, fill=(224, 230, 240, 255))
        d.text((68, 146), "New Moon nights are pitch black - no natural light", font=small, fill=(142, 158, 184, 255))
    else:
        d = ImageDraw.Draw(canvas)
        d.text((64, 64), "APPROACHING DARKNESS", fill=(224, 230, 240, 255))

    OUT.mkdir(parents=True, exist_ok=True)
    path = OUT / "approachingdarkness-banner-1280x720.png"
    canvas.convert("RGB").save(path, optimize=True)
    print("banner", path.stat().st_size, "bytes")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--jar", default="/Users/stevennovak/.gradle/caches/minecraft/net/minecraft/minecraft_merged/1.12.2/minecraft_merged-1.12.2.jar")
    args = ap.parse_args()
    moon = load_asset(args.jar, "environment/moon_phases.png")
    make_icon(moon)
    make_banner(args.jar, moon)


if __name__ == "__main__":
    main()
