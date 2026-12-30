#!/usr/bin/env python3
"""Build Approaching Darkness branding from REAL in-game Minecraft captures.

The source images in branding/screenshots/ are genuine 1920x1080 frames saved by
Minecraft's own ScreenShotHelper during the real 1.12.2 Forge client run of
.github/workflows/client-capture.yml (the mod's new-moon blackout active, with a
Minecraft /title rendered by the game itself). No pixels are drawn, painted or
synthesized here: this script only copies the banner capture and crops/resizes
the square in-game-titled frame into the CurseForge avatar and the mod icon.

Usage: python3 tools/make_branding.py
"""
from pathlib import Path
from shutil import copyfile

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
BRANDING = ROOT / "branding"
SHOTS = BRANDING / "screenshots"
BANNER_SRC = SHOTS / "blackout-banner.png"
AVATAR_SRC = SHOTS / "blackout-avatar.png"

# Square crop of the ""Approaching / Darkness"" in-game title frame, framed to
# leave out the HUD at the bottom.
AVATAR_CROP_SIDE = 900
AVATAR_CROP_TOP = 80


def main() -> None:
    banner = Image.open(BANNER_SRC).convert("RGB")
    if banner.size != (1920, 1080):
        raise SystemExit(f"unexpected banner capture size: {banner.size}")
    copyfile(BANNER_SRC, BRANDING / "approachingdarkness-banner.png")

    shot = Image.open(AVATAR_SRC).convert("RGB")
    if shot.size != (1920, 1080):
        raise SystemExit(f"unexpected avatar capture size: {shot.size}")
    side = AVATAR_CROP_SIDE
    left = (shot.width - side) // 2
    crop = shot.crop((left, AVATAR_CROP_TOP, left + side, AVATAR_CROP_TOP + side))

    icon_512 = crop.resize((512, 512), Image.LANCZOS)
    icon_512.save(BRANDING / "approachingdarkness-icon-512.png", optimize=True)

    icon_128 = icon_512.resize((128, 128), Image.LANCZOS)
    icon_128.save(BRANDING / "approachingdarkness-icon-128.png", optimize=True)
    copyfile(
        BRANDING / "approachingdarkness-icon-128.png",
        ROOT / "1.12.2-forge" / "src" / "main" / "resources" / "icon.png",
    )
    print("banner:", banner.size, "-> branding/approachingdarkness-banner.png")
    print("avatar:", (AVATAR_CROP_TOP, AVATAR_CROP_TOP + side, left, left + side), "-> 512/128/icon.png")


if __name__ == "__main__":
    main()
