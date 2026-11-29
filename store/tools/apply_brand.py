#!/usr/bin/env python3
"""Propagates store/brand/logo.svg (the master logo) into the app.

Generates: launcher foreground + monochrome vectors, background colour, and
app/src/main/java/app/torann/ui/BrandMark.kt (paths for drawing the mark in code).
Run from the repo root: python3 store/tools/apply_brand.py
"""
import os, re

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
svg = open(os.path.join(ROOT, "store", "brand", "logo.svg")).read()
bg = re.search(r'<rect[^>]*fill="(#[0-9A-Fa-f]{6})"', svg).group(1)
paths = re.findall(r'<path d="([^"]+)" fill="(#[0-9A-Fa-f]{6})"', svg)
assert len(paths) == 4, paths

# Content bounds, measured from a render of the paths (path data mixes H/V commands,
# so naive number pairing is wrong) -> scale to fill the adaptive-icon safe zone.
import subprocess, io
from PIL import Image
mark_only = re.sub(r"<rect[^>]*/>", "", svg)
png = subprocess.run(["rsvg-convert", "-w", "2768", "-h", "2768"], input=mark_only.encode(),
                     capture_output=True, check=True).stdout
bx0, by0, bx1, by1 = Image.open(io.BytesIO(png)).getbbox()
x0, y0, x1, y1 = bx0 / 4, by0 / 4, bx1 / 4, by1 / 4
cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
w, h = x1 - x0, y1 - y0
# safe zone: circle of 66dp in a 108dp canvas -> radius 0.3056 of canvas; keep half-diagonal inside it
scale = (0.3056 * 692 * 0.98) / ((w / 2) ** 2 + (h / 2) ** 2) ** 0.5

def vector(fill_override=None):
    body = "".join(
        f'\n        <path\n            android:fillColor="{fill_override or c}"\n            android:pathData="{d}" />'
        for d, c in paths)
    return f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Generated from store/brand/logo.svg by store/tools/apply_brand.py — do not edit by hand. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="692"
    android:viewportHeight="692">
    <group
        android:pivotX="346"
        android:pivotY="346"
        android:scaleX="{scale:.4f}"
        android:scaleY="{scale:.4f}"
        android:translateX="{346 - cx:.2f}"
        android:translateY="{346 - cy:.2f}">{body}
    </group>
</vector>
'''

res = os.path.join(ROOT, "app", "src", "main", "res", "drawable")
open(os.path.join(res, "ic_launcher_foreground.xml"), "w").write(vector())
open(os.path.join(res, "ic_launcher_monochrome.xml"), "w").write(vector("#FFFFFFFF"))
open(os.path.join(res, "ic_launcher_background.xml"), "w").write(f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Generated from store/brand/logo.svg by store/tools/apply_brand.py -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path android:fillColor="{bg}" android:pathData="M0,0h108v108h-108z" />
</vector>
''')

kt_paths = ",\n".join(f'        "{d}" to 0xFF{c[1:].upper()}.toInt()' for d, c in paths)
open(os.path.join(ROOT, "app", "src", "main", "java", "app", "torann", "ui", "BrandMark.kt"), "w").write(f'''package app.torann.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.PathParser

/**
 * The Torann logo mark, drawn in code (share cards). Generated from
 * store/brand/logo.svg by store/tools/apply_brand.py — do not edit by hand.
 */
object BrandMark {{
    /** Bounds of the mark inside the 692-unit logo canvas. */
    const val LEFT = {x0:.2f}f
    const val TOP = {y0:.2f}f
    const val WIDTH = {w:.2f}f
    const val HEIGHT = {h:.2f}f
    const val BACKGROUND = 0xFF{bg[1:].upper()}.toInt()

    private val parts: List<Pair<String, Int>> = listOf(
{kt_paths}
    )
    private val parsed: List<Pair<Path, Int>> by lazy {{ parts.map {{ PathParser.createPathFromPathData(it.first) to it.second }} }}

    /** Draws the mark [width] px wide with its top-left corner at (x, y). */
    fun draw(canvas: Canvas, x: Float, y: Float, width: Float) {{
        val s = width / WIDTH
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(s, s)
        canvas.translate(-LEFT, -TOP)
        parsed.forEach {{ (path, color) -> p.color = color; canvas.drawPath(path, p) }}
        canvas.restore()
    }}

    fun heightFor(width: Float) = width * HEIGHT / WIDTH
}}
''')
print(f"bg {bg}; content {w:.0f}x{h:.0f} at ({x0:.0f},{y0:.0f}); icon scale {scale:.3f}")
print("colours:", [c for _, c in paths])
