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

# ---------- Social preview images (Open Graph / Twitter), 1200x630 ----------
import math
from PIL import ImageDraw, ImageFilter, ImageFont
FONT = os.path.join(ROOT, "store", "tools", "fonts", "Inter.ttf")

def font(size, weight):
    f = ImageFont.truetype(FONT, size)
    f.set_variation_by_axes([min(32, max(14, size / 2)), weight])
    return f

def rounded(im, r):
    m = Image.new("L", im.size, 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, im.width - 1, im.height - 1], r, fill=255)
    out = im.convert("RGBA"); out.putalpha(m); return out

def device(src, height, radius=34, bezel=10):
    shot = Image.open(os.path.join(RAW, src)).convert("RGB")
    w = int(shot.width * (height - 2 * bezel) / shot.height)
    shot = rounded(shot.resize((w, height - 2 * bezel), Image.LANCZOS), radius - bezel)
    frame = Image.new("RGBA", (w + 2 * bezel, height), (0, 0, 0, 0))
    ImageDraw.Draw(frame).rounded_rectangle([0, 0, frame.width - 1, height - 1], radius, fill=(10, 17, 21, 255),
                                            outline=(47, 69, 82, 255), width=2)
    frame.paste(shot, (bezel, bezel), shot)
    return frame

def paste_shadowed(base, im, xy, angle=0.0):
    if angle:
        im = im.rotate(angle, resample=Image.BICUBIC, expand=True)
    sh = Image.new("RGBA", base.size, (0, 0, 0, 0))
    alpha = im.split()[3].point(lambda a: int(a * 0.6))
    blk = Image.new("RGBA", im.size, (0, 0, 0, 255)); blk.putalpha(alpha)
    sh.paste(blk, (xy[0] + 10, xy[1] + 24), blk)
    base.alpha_composite(sh.filter(ImageFilter.GaussianBlur(22)))
    base.alpha_composite(im, xy)

def waves(base, cy, amp, alpha):
    W, H = base.size; ss = 2
    layer = Image.new("RGBA", (W * ss, H * ss), (0, 0, 0, 0)); d = ImageDraw.Draw(layer)
    for col, cyc, a, ph in [((35, 80, 160), 1.0, 1.0, 0.0), ((59, 130, 196), 1.5, 0.7, 1.3),
                            ((93, 173, 226), 1.0, -0.95, 2.1), ((108, 212, 190), 1.6, 0.55, 0.6)]:
        pts = [((x / 160) * W * ss, (cy + a * amp * math.sin(math.pi * x / 160) * math.sin(2 * math.pi * cyc * x / 160 + ph)) * ss)
               for x in range(161)]
        d.line(pts, fill=col + (alpha,), width=4 * ss, joint="curve")
    base.alpha_composite(layer.resize((W, H), Image.LANCZOS))

def social_base():
    W, H = 1200, 630
    im = Image.new("RGBA", (W, H))
    px = im.load()
    for y in range(H):
        t = y / (H - 1)
        c = (int(30 + (14 - 30) * t), int(48 + (22 - 48) * t), int(60 + (28 - 60) * t), 255)
        for x in range(W): px[x, y] = c
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(glow).ellipse([700, 60, 1260, 620], fill=(59, 130, 196, 90))
    im.alpha_composite(glow.filter(ImageFilter.GaussianBlur(120)))
    waves(im, 400, 70, 70)
    mark_png = os.path.join(OUT, "_mark.png")
    subprocess.run(["rsvg-convert", "-w", "120", "-o", mark_png], input=mark_svg(False).encode(), check=True)
    mark = Image.open(mark_png).convert("RGBA"); os.remove(mark_png)
    im.alpha_composite(mark, (64, 66))
    d = ImageDraw.Draw(im)
    d.text((200, 80), "Torann", font=font(46, 700), fill=(236, 243, 247))
    return im, d

def make_og_home():
    im, d = social_base()
    d.text((64, 196), "Know how loud", font=font(70, 760), fill=(236, 243, 247))
    d.text((64, 276), "it really is.", font=font(70, 760), fill=(108, 212, 190))
    d.text((66, 380), "Decibel meter & noise diary for Android.", font=font(28, 450), fill=(169, 191, 202))
    d.text((66, 418), "Measure in dBA, tag what you hear, share it.", font=font(28, 450), fill=(169, 191, 202))
    # pill
    pill = "No account · No ads · No tracking"
    f = font(22, 550); tw = d.textlength(pill, font=f)
    d.rounded_rectangle([64, 500, 64 + tw + 40, 548], 24, fill=(34, 51, 61), outline=(52, 80, 94), width=2)
    d.text((84, 512), pill, font=f, fill=(236, 243, 247))
    # share card behind, phone in front
    card = rounded(Image.open(os.path.join(RAW, "sharecard-post.png")).convert("RGB").resize((330, 412), Image.LANCZOS), 18)
    paste_shadowed(im, card, (835, 150), angle=6)
    paste_shadowed(im, device("live.png", 560), (700, 52), angle=-4)
    return im

def make_og_privacy():
    im, d = social_base()
    d.text((64, 196), "Your sound stays", font=font(70, 760), fill=(236, 243, 247))
    d.text((64, 276), "on your phone.", font=font(70, 760), fill=(108, 212, 190))
    d.text((66, 380), "Torann privacy policy: audio is analysed on the", font=font(28, 450), fill=(169, 191, 202))
    d.text((66, 418), "device and never recorded. No account, no tracking.", font=font(28, 450), fill=(169, 191, 202))
    # shield + lock motif
    cx, cy = 960, 330
    d.rounded_rectangle([cx - 150, cy - 170, cx + 150, cy + 170], 60, fill=(27, 40, 48), outline=(52, 80, 94), width=3)
    d.ellipse([cx - 70, cy - 120, cx + 70, cy + 20], outline=(108, 212, 190), width=18)
    d.rounded_rectangle([cx - 100, cy - 40, cx + 100, cy + 120], 28, fill=(108, 212, 190))
    d.ellipse([cx - 16, cy + 10, cx + 16, cy + 42], fill=(11, 20, 25))
    d.rectangle([cx - 6, cy + 30, cx + 6, cy + 80], fill=(11, 20, 25))
    return im

for name, fn in [("og-image.png", make_og_home), ("og-privacy.png", make_og_privacy)]:
    fn().convert("RGB").save(os.path.join(OUT, name), optimize=True)

for f in sorted(os.listdir(OUT)):
    print(f"{f:26s} {os.path.getsize(os.path.join(OUT, f)) // 1024} KB")
