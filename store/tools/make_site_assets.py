#!/usr/bin/env python3
"""Builds web assets for the GitHub Pages site (docs/assets/img) from store/ sources.
Run from the repo root: python3 store/tools/make_site_assets.py   (needs Pillow + rsvg-convert)"""
import os, subprocess
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
RAW = os.path.join(ROOT, "store", "raw-screenshots")
OUT = os.path.join(ROOT, "docs", "assets", "img")
os.makedirs(OUT, exist_ok=True)

PATHS = [
    ("M26,54 C34,62 44,73.5 58,73.5 C70,73.5 78,62 82,54", "#2350A0"),
    ("M26,54 C30,50 34,46 39,46 C48,46 54,58 64,58 C72,58 78,56 82,54", "#3B82C4"),
    ("M26,54 C36,56 44,34.5 58,34.5 C70,34.5 78,46 82,54", "#5DADE2"),
    ("M26,55 C38,60 48,46 62,46 C72,46 78,50 82,54", "#6CD4BE"),
]

def mark_svg(bg):
    paths = "".join(f'<path d="{d}" fill="none" stroke="{c}" stroke-width="3.2" stroke-linecap="round"/>' for d, c in PATHS)
    rect = '<rect x="18" y="18" width="72" height="72" rx="18" fill="#1B2830"/>' if bg else ""
    vb = "18 18 72 72" if bg else "22 30 64 48"
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{vb}">{rect}{paths}</svg>'

def write(name, data):
    with open(os.path.join(OUT, name), "w") as f:
        f.write(data)

write("logo.svg", mark_svg(False))
write("favicon.svg", mark_svg(True))
subprocess.run(["rsvg-convert", "-w", "180", "-h", "180", "-o", os.path.join(OUT, "apple-touch-icon.png")],
               input=mark_svg(True).encode(), check=True)

def webp(src, dst, width, q=82):
    im = Image.open(os.path.join(RAW, src)).convert("RGB")
    h = int(im.height * width / im.width)
    im.resize((width, h), Image.LANCZOS).save(os.path.join(OUT, dst), "WEBP", quality=q, method=6)

for name in ["live", "note", "hist1", "hist2", "rhythm", "map2", "export2", "notes"]:
    webp(f"{name}.png", f"{name}.webp", 600)
webp("sharecard-post.png", "sharecard-post.webp", 760)
webp("sharecard-story.png", "sharecard-story.webp", 560)

# Social preview (Open Graph): the Play feature graphic, upscaled onto 1200x630
fg = Image.open(os.path.join(ROOT, "store", "graphics", "feature-graphic.png")).convert("RGB")
og = Image.new("RGB", (1200, 630), (20, 31, 38))
scaled = fg.resize((1200, int(500 * 1200 / 1024)), Image.LANCZOS)
og.paste(scaled, (0, (630 - scaled.height) // 2))
og.save(os.path.join(OUT, "og-image.png"), optimize=True)

for f in sorted(os.listdir(OUT)):
    print(f"{f:26s} {os.path.getsize(os.path.join(OUT, f)) // 1024} KB")
