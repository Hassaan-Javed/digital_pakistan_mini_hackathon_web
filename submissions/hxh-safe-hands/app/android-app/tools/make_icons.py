"""Generate SafeHands adaptive launcher foreground and in-app shield logo from assets/logo.jpeg.

Requires Pillow: pip install pillow
Usage: python tools/make_icons.py
"""
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "assets" / "logo.jpeg"
OUT_DIR = ROOT / "app" / "src" / "main" / "res" / "drawable-nodpi"


def key_out_blush(img: Image.Image) -> Image.Image:
    rgba = img.convert("RGBA")
    px = rgba.load()
    w, h = rgba.size
    bg = px[0, 0][:3]
    for y in range(h):
        for x in range(w):
            r, g, b, _ = px[x, y]
            dist = ((r - bg[0]) ** 2 + (g - bg[1]) ** 2 + (b - bg[2]) ** 2) ** 0.5
            if dist < 18:
                px[x, y] = (r, g, b, 0)
            elif dist < 34:
                alpha = int((dist - 18) / 16 * 255)
                px[x, y] = (r, g, b, alpha)
    return rgba


def main() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    src = Image.open(SRC)
    transparent = key_out_blush(src)
    bbox = transparent.getbbox()
    if bbox:
        transparent = transparent.crop(bbox)

    # In-app shield logo (512x512, 16px margin)
    logo = Image.new("RGBA", (512, 512), (0, 0, 0, 0))
    scaled = transparent.copy()
    scaled.thumbnail((464, 464), Image.Resampling.LANCZOS)
    logo.paste(scaled, ((512 - scaled.width) // 2, (512 - scaled.height) // 2), scaled)
    logo.save(OUT_DIR / "ic_logo_shield.png")

    # Adaptive icon foreground (432x432 canvas, shield fits inside 264x264 safe zone = 66/108)
    fg = Image.new("RGBA", (432, 432), (0, 0, 0, 0))
    fg_scaled = transparent.copy()
    fg_scaled.thumbnail((256, 256), Image.Resampling.LANCZOS)
    fg.paste(fg_scaled, ((432 - fg_scaled.width) // 2, (432 - fg_scaled.height) // 2), fg_scaled)
    fg.save(OUT_DIR / "ic_launcher_foreground_logo.png")
    print(f"Wrote logos to {OUT_DIR}")


if __name__ == "__main__":
    main()
