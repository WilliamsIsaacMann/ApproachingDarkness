#!/usr/bin/env python3
"""Generates the Approaching Darkness mod icon (128x128 RGBA PNG)."""
import math
import os
import random

from PIL import Image, ImageDraw, ImageFilter

OUT = os.path.join(
    os.path.dirname(__file__), "..", "1.12.2-forge", "src", "main", "resources", "icon.png"
)
SIZE = 128


def main():
    rng = random.Random(412)
    img = Image.new("RGBA", (SIZE, SIZE), (4, 6, 12, 255))
    px = img.load()
    # Deep night gradient with a faint cold glow near the centre.
    for y in range(SIZE):
        for x in range(SIZE):
            cx, cy = x - 64.0, y - 62.0
            dist = math.sqrt(cx * cx + cy * cy) / 88.0
            glow = max(0.0, 1.0 - dist)
            r = int(4 + 7 * glow)
            g = int(7 + 12 * glow)
            b = int(16 + 28 * glow)
            px[x, y] = (min(255, r), min(255, g), min(255, b), 255)

    # Sparse stars (kept away from the moon disc).
    stars = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    draw = ImageDraw.Draw(stars)
    for _ in range(70):
        x = rng.randrange(6, SIZE - 6)
        y = rng.randrange(6, SIZE - 6)
        if (x - 64) ** 2 + (y - 62) ** 2 < 46 ** 2:
            continue
        a = rng.randrange(90, 235)
        s = 1 if rng.random() < 0.82 else 2
        tint = rng.choice([(210, 224, 255), (235, 240, 255), (180, 205, 255)])
        draw.rectangle([x, y, x + s - 1, y + s - 1], fill=tint + (a,))
    img = Image.alpha_composite(img, stars.filter(ImageFilter.GaussianBlur(0.35)))

    # The approaching new moon: almost-black disc with a thin cold rim.
    moon = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    md = ImageDraw.Draw(moon)
    md.ellipse([20, 18, 108, 106], fill=(1, 2, 5, 255))
    img = Image.alpha_composite(img, moon)

    rim = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    rd = ImageDraw.Draw(rim)
    # Draw an arc rim with varying brightness: eclipse-like cold edge.
    for deg in range(0, 360, 2):
        ang = math.radians(deg)
        rx, ry = 44.0, 44.0
        x = 64.0 + rx * math.cos(ang)
        y = 62.0 + ry * math.sin(ang)
        # Brighter on the upper-left, fading to almost gone at the lower-right.
        side = 0.5 + 0.5 * math.cos(ang - math.radians(225))
        alpha = int(30 + 150 * (side ** 2.2))
        col = (110, 150, 235, alpha)
        rd.ellipse([x - 1.4, y - 1.4, x + 1.4, y + 1.4], fill=col)
    rim = rim.filter(ImageFilter.GaussianBlur(1.1))
    img = Image.alpha_composite(img, rim)

    # Subtle crescent light catching the left rim, hinting at the absent moon.
    cres = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    cd = ImageDraw.Draw(cres)
    cd.arc([20, 18, 108, 106], 110, 250, fill=(170, 200, 255, 150), width=2)
    img = Image.alpha_composite(img, cres.filter(ImageFilter.GaussianBlur(0.8)))

    out_dir = os.path.dirname(os.path.abspath(OUT))
    os.makedirs(out_dir, exist_ok=True)
    img.save(OUT, "PNG")
    print("wrote", os.path.abspath(OUT), img.size)


if __name__ == "__main__":
    main()
