#!/usr/bin/env python3
"""Generates Google Play graphics for Torann.

Outputs (store/graphics/):
  icon-512.png             512x512 app icon (full-bleed; Play applies the mask)
  feature-graphic.png      1024x500 feature graphic
  phone/NN-name.png        1080x1920 captioned phone screenshots
  tablet/NN-name.png       2560x1440 captioned tablet screenshots (7" and 10" slots)

Inputs: store/raw-screenshots/*.png (captured from the demo build), Inter font (OFL).
Requires Pillow and rsvg-convert (for the icon).
Run from the repo root:  python3 store/tools/make_store_assets.py
"""
import math
import os
import subprocess
import sys

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))  # store/
RAW = os.path.join(ROOT, "raw-screenshots")
OUT = os.path.join(ROOT, "graphics")
FONT = os.path.join(ROOT, "tools", "fonts", "Inter.ttf")

NAVY = (27, 40, 48)
BG_TOP = (30, 48, 60)
BG_BOTTOM = (16, 25, 31)
SKY = (93, 173, 226)
BLUE = (59, 130, 196)
DEEP = (35, 80, 160)
TEAL = (108, 212, 190)
TEXT = (236, 243, 247)
TEXT2 = (157, 179, 191)
OUTLINE = (52, 80, 94)

# ---- master logo (store/brand/logo.svg) ----
import re as _re
_LOGO = open(os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "brand", "logo.svg")).read()
LOGO_BG = _re.search(r'<rect[^>]*fill="(#[0-9A-Fa-f]{6})"', _LOGO).group(1)
LOGO_PATHS = _re.findall(r'<path d="([^"]+)" fill="(#[0-9A-Fa-f]{6})"', _LOGO)
LOGO_BOX = (86.2, 205.9, 520.0, 279.2)  # x, y, w, h of the mark in the 692-unit canvas
LOGO_WAVES = [(51, 208, 183), (176, 178, 179), (252, 143, 0), (227, 234, 237)]  # green, silver, orange, white

def logo_svg(size, scale_frac=0.72, background=True):
    """Square SVG of the mark; the mark spans scale_frac of the width."""
    x, y, w, h = LOGO_BOX
    k = size * scale_frac / w
    body = "".join(f'<path d="{d}" fill="{c}"/>' for d, c in LOGO_PATHS)
    bg = f'<rect width="{size}" height="{size}" fill="{LOGO_BG}"/>' if background else ""
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}">{bg}'
            f'<g transform="translate({size/2} {size/2}) scale({k}) translate({-(x + w/2)} {-(y + h/2)})">{body}</g></svg>')


def font(size, weight=400):
    f = ImageFont.truetype(FONT, size)
    f.set_variation_by_axes([min(32, max(14, size / 2)), weight])
    return f


def vertical_gradient(w, h, top, bottom):
    img = Image.new("RGB", (w, h))
    px = img.load()
    for y in range(h):
        t = y / (h - 1)
        c = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
        for x in range(w):
            px[x, y] = c
    return img


def draw_waves(img, cx0, cx1, cy, amp, width, alpha, phase=0.0, ss=3):
    """Four lens-shaped waves (zero at both ends), like the icon. Supersampled."""
    w, h = img.size
    layer = Image.new("RGBA", (w * ss, h * ss), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    waves = [(LOGO_WAVES[0], 1.0, 1.00, 0.0), (LOGO_WAVES[1], 1.5, 0.70, 1.3), (LOGO_WAVES[2], 1.0, -0.95, 2.1), (LOGO_WAVES[3], 1.6, 0.55, 0.6)]
    for color, cycles, a, ph in waves:
        pts = []
        for i in range(181):
            t = i / 180
            env = math.sin(math.pi * t)
            y = cy + a * amp * env * math.sin(2 * math.pi * cycles * t + ph + phase)
            pts.append(((cx0 + t * (cx1 - cx0)) * ss, y * ss))
        d.line(pts, fill=color + (alpha,), width=int(width * ss), joint="curve")
    layer = layer.resize((w, h), Image.LANCZOS)
    img.paste(layer, (0, 0), layer)


def radial_glow(img, cx, cy, r, color, alpha):
    w, h = img.size
    glow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(glow).ellipse([cx - r, cy - r, cx + r, cy + r], fill=color + (alpha,))
    glow = glow.filter(ImageFilter.GaussianBlur(r * 0.45))
    img.paste(glow, (0, 0), glow)


def icon_svg(size, scale_frac=0.72, background=True):
    return logo_svg(size, scale_frac, background)


def render_svg(svg, path, size):
    subprocess.run(["rsvg-convert", "-w", str(size), "-h", str(size), "-o", path],
                   input=svg.encode(), check=True)


def make_icon():
    path = os.path.join(OUT, "icon-512.png")
    render_svg(icon_svg(512), path, 512)
    # Play requires 32-bit PNG
    Image.open(path).convert("RGBA").save(path, optimize=True)
    return path


def framed(shot, width, radius, border=2):
    """Screenshot scaled to width with rounded corners and a thin outline (RGBA)."""
    h = int(width * shot.height / shot.width)
    shot = shot.convert("RGBA").resize((width, h), Image.LANCZOS)
    out = Image.new("RGBA", (width, h), (0, 0, 0, 0))
    out.paste(shot, (0, 0), rounded_mask((width, h), radius))
    ImageDraw.Draw(out).rounded_rectangle([0, 0, width - 1, h - 1], radius, outline=OUTLINE, width=border)
    return out


def paste_with_shadow(img, layer, x, y, blur=18, offset=10, alpha=150):
    sh = Image.new("RGBA", img.size, (0, 0, 0, 0))
    a = layer.split()[3].point(lambda v: alpha if v else 0)
    sh.paste((0, 0, 0, 255), (x, y + offset), a)
    sh = sh.filter(ImageFilter.GaussianBlur(blur))
    img.alpha_composite(sh)
    img.alpha_composite(layer, (x, y))


def make_feature_graphic():
    """Brand on the left; the tablet Live screen with a share card in front on the right."""
    W, H = 1024, 500
    img = vertical_gradient(W, H, BG_TOP, BG_BOTTOM).convert("RGBA")
    radial_glow(img, 760, 250, 260, BLUE, 60)
    draw_waves(img, -40, 470, 438, 26, 4, 110, phase=0.4)

    mark_path = os.path.join(OUT, "_mark.png")
    render_svg(icon_svg(150, scale_frac=0.9, background=False), mark_path, 150)
    mark = Image.open(mark_path).convert("RGBA")
    os.remove(mark_path)

    d = ImageDraw.Draw(img)
    img.alpha_composite(mark, (44, 70))
    d.text((52, 170), "Torann", font=font(84, 700), fill=TEXT)
    d.text((56, 280), "Measure, tag and map", font=font(30, 500), fill=TEXT2)
    d.text((56, 318), "the noise around you", font=font(30, 500), fill=TEXT2)

    # Tablet screen, bleeding off the right edge
    tab = framed(Image.open(os.path.join(RAW, "tablet", "live.png")), 600, 18)
    paste_with_shadow(img, tab, 500, 70)
    # Share card in front, slightly tilted
    card = framed(Image.open(os.path.join(RAW, "sharecard-post.png")), 270, 16)
    card = card.rotate(4, resample=Image.BICUBIC, expand=True)
    paste_with_shadow(img, card, 420, 118, blur=16, offset=12, alpha=170)

    path = os.path.join(OUT, "feature-graphic.png")
    img.convert("RGB").save(path, optimize=True)
    return path


SCREENS = [
    ("live.png", "Measure noise\nin real time", "A-weighted dBA readings with a live gauge"),
    ("note.png", "Tag what\nyou hear", "Construction, traffic, neighbours — or your own tags"),
    ("hist1.png", "Your noise history\nat a glance", "Averages, peaks and plain-language insights"),
    ("hist2.png", "Every note on\nthe timeline", "Min–max ranges with your notes in context"),
    ("rhythm.png", "Find the\nloudest hours", "Daily rhythm and time in each noise zone"),
    ("map2.png", "Map loud and\nquiet places", "Levels, sources and day–night profile per spot"),
    ("export2.png", "Export your\nnoise log", "Filter by tag, add measured levels, share as CSV"),
]


def rounded_mask(size, radius):
    m = Image.new("L", size, 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, size[0] - 1, size[1] - 1], radius, fill=255)
    return m


def make_screenshot(idx, raw, title, sub):
    W, H = 1080, 1920
    img = vertical_gradient(W, H, BG_TOP, BG_BOTTOM).convert("RGBA")
    radial_glow(img, W // 2, 330, 420, BLUE, 45)
    draw_waves(img, -40, W + 40, 412, 34, 4, 90, phase=idx * 0.9)  # in the gap above the phone

    d = ImageDraw.Draw(img)
    tf = font(76, 700)
    y = 92
    for line in title.split("\n"):
        tw = d.textlength(line, font=tf)
        d.text(((W - tw) / 2, y), line, font=tf, fill=TEXT)
        y += 90
    sf = font(36, 400)
    sw = d.textlength(sub, font=sf)
    d.text(((W - sw) / 2, y + 18), sub, font=sf, fill=TEXT2)

    shot = Image.open(os.path.join(RAW, raw)).convert("RGBA")
    sw_, sh_ = 830, int(830 * shot.height / shot.width)
    shot = shot.resize((sw_, sh_), Image.LANCZOS)
    top = 470
    x = (W - sw_) // 2
    radius = 46

    shadow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle([x, top + 18, x + sw_, top + sh_ + 18], radius, fill=(0, 0, 0, 150))
    shadow = shadow.filter(ImageFilter.GaussianBlur(28))
    img.paste(shadow, (0, 0), shadow)

    img.paste(shot, (x, top), rounded_mask((sw_, sh_), radius))
    ImageDraw.Draw(img).rounded_rectangle([x - 2, top - 2, x + sw_ + 1, top + sh_ + 1], radius + 2,
                                          outline=OUTLINE, width=3)
    # Fade the device bottom into the background (screen continues past the canvas)
    fade = Image.new("RGBA", (W, 160), (0, 0, 0, 0))
    fd = ImageDraw.Draw(fade)
    for i in range(160):
        a = int(255 * (i / 159) ** 1.6)
        fd.line([(0, i), (W, i)], fill=BG_BOTTOM + (a,))
    img.paste(fade, (0, H - 160), fade)

    name = f"{idx + 1:02d}-{os.path.splitext(raw)[0]}.png"
    path = os.path.join(OUT, "phone", name)
    img.convert("RGB").save(path, optimize=True)
    return path


TABLET_SCREENS = [
    ("live.png", "Measure noise in real time", "A-weighted dBA readings with a live gauge"),
    ("note.png", "Tag what you hear", "Construction, traffic, neighbours — or your own tags"),
    ("hist1.png", "Your noise history at a glance", "Sessions, averages, peaks and every note on the timeline"),
    ("map2.png", "Map loud and quiet places", "Levels, sources and day–night profile per spot"),
    ("share.png", "Share a concert, a race, a night out", "Turn any session into an image with its timeline and noise dose"),
    ("hist2.png", "Know what's making the noise", "Time in each noise zone, notes by tag, CSV export"),
]


def make_tablet_screenshot(idx, raw, title, sub):
    """2560x1440 (16:9 landscape, within Play's 1080–7680 px tablet range)."""
    W, H = 2560, 1440
    img = vertical_gradient(W, H, BG_TOP, BG_BOTTOM).convert("RGBA")
    radial_glow(img, W // 2, 200, 700, BLUE, 45)
    draw_waves(img, -60, W + 60, 268, 30, 5, 90, phase=idx * 0.9)

    d = ImageDraw.Draw(img)
    tf = font(92, 700)
    tw = d.textlength(title, font=tf)
    d.text(((W - tw) / 2, 64), title, font=tf, fill=TEXT)
    sf = font(44, 400)
    sw = d.textlength(sub, font=sf)
    d.text(((W - sw) / 2, 186), sub, font=sf, fill=TEXT2)

    shot = framed(Image.open(os.path.join(RAW, "tablet", raw)), 1900, 40, border=3)
    paste_with_shadow(img, shot, (W - shot.width) // 2, 320, blur=30, offset=18)
    fade = Image.new("RGBA", (W, 180), (0, 0, 0, 0))
    fd = ImageDraw.Draw(fade)
    for i in range(180):
        fd.line([(0, i), (W, i)], fill=BG_BOTTOM + (int(255 * (i / 179) ** 1.6),))
    img.alpha_composite(fade, (0, H - 180))

    path = os.path.join(OUT, "tablet", f"{idx + 1:02d}-{os.path.splitext(raw)[0]}.png")
    img.convert("RGB").save(path, optimize=True)
    return path


def main():
    os.makedirs(os.path.join(OUT, "phone"), exist_ok=True)
    os.makedirs(os.path.join(OUT, "tablet"), exist_ok=True)
    outs = [make_icon(), make_feature_graphic()]
    for i, (raw, title, sub) in enumerate(SCREENS):
        outs.append(make_screenshot(i, raw, title, sub))
    tablet = [make_tablet_screenshot(i, *t) for i, t in enumerate(TABLET_SCREENS)]
    # Mirror into the fastlane "supply" layout (metadata/android/en-US/images)
    import shutil
    img_dir = os.path.join(ROOT, "metadata", "android", "en-US", "images")
    shots_dir = os.path.join(img_dir, "phoneScreenshots")
    os.makedirs(shots_dir, exist_ok=True)
    for f in os.listdir(shots_dir):
        os.remove(os.path.join(shots_dir, f))
    shutil.copy(outs[0], os.path.join(img_dir, "icon.png"))
    shutil.copy(outs[1], os.path.join(img_dir, "featureGraphic.png"))
    for i, p in enumerate(outs[2:], start=1):
        shutil.copy(p, os.path.join(shots_dir, f"{i}_en-US.png"))
    # Same landscape set for both tablet slots
    for slot in ("sevenInchScreenshots", "tenInchScreenshots"):
        sd = os.path.join(img_dir, slot)
        os.makedirs(sd, exist_ok=True)
        for f in os.listdir(sd):
            os.remove(os.path.join(sd, f))
        for i, p in enumerate(tablet, start=1):
            shutil.copy(p, os.path.join(sd, f"{i}_en-US.png"))
    outs += tablet

    for p in outs:
        im = Image.open(p)
        print(f"{os.path.relpath(p, ROOT):44s} {im.size[0]}x{im.size[1]} {im.mode} {os.path.getsize(p)//1024} KB")


if __name__ == "__main__":
    sys.exit(main())
