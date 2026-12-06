"""Generates the HQ Player launcher icons into an Android res folder.
Usage: python3 make_icon.py android/app/src/main/res"""
import os, sys
from PIL import Image, ImageDraw, ImageFilter

S = 1024
res = sys.argv[1]

def glyph(w):
    cx = cy = S / 2
    x0, x1 = cx - 0.32 * w, cx + 0.58 * w
    m = Image.new('L', (S, S), 0)
    ImageDraw.Draw(m).polygon([(x0, cy - 0.5 * w), (x0, cy + 0.5 * w), (x1, cy)], fill=255)
    m = m.filter(ImageFilter.GaussianBlur(w * 0.012)).point(lambda v: 255 if v > 128 else 0).filter(ImageFilter.GaussianBlur(w * 0.006))
    grad = Image.new('RGB', (S, S))
    d = ImageDraw.Draw(grad)
    for y in range(S):
        t = y / S
        d.line([(0, y), (S, y)], fill=(int(192 - 68 * t), int(132 - 74 * t), int(252 - 20 * t)))
    out = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    glow = Image.new('RGBA', (S, S), (168, 85, 247, 0))
    glow.putalpha(m.filter(ImageFilter.GaussianBlur(w * 0.07)).point(lambda v: int(v * .75)))
    out = Image.alpha_composite(out, glow)
    t = Image.new('RGBA', (S, S))
    t.paste(grad, (0, 0))
    t.putalpha(m)
    out = Image.alpha_composite(out, t)
    b = ImageDraw.Draw(out)
    for dx, hh in ((-0.17, 0.30), (0.03, 0.24), (0.23, 0.12)):
        x = cx + dx * w
        bw = 0.045 * w
        b.rounded_rectangle([x - bw, cy - hh * w, x + bw, cy + hh * w], radius=bw, fill=(14, 8, 28, 255))
    return out

def legacy(round_=False):
    im = Image.new('RGBA', (S, S))
    g = ImageDraw.Draw(im)
    for y in range(S):
        t = y / S
        g.line([(0, y), (S, y)], fill=(int(30 - 19 * t), int(16 - 5 * t), int(56 - 38 * t), 255))
    im = Image.alpha_composite(im, glyph(S * 0.5))
    m = Image.new('L', (S, S), 0)
    dd = ImageDraw.Draw(m)
    if round_:
        dd.ellipse([0, 0, S - 1, S - 1], fill=255)
    else:
        dd.rounded_rectangle([0, 0, S - 1, S - 1], radius=int(S * 0.22), fill=255)
    im.putalpha(m)
    return im

sq, rd, fg = legacy(), legacy(True), glyph(S * 0.40)
for k, (l, f) in {'mdpi': (48, 108), 'hdpi': (72, 162), 'xhdpi': (96, 216), 'xxhdpi': (144, 324), 'xxxhdpi': (192, 432)}.items():
    d = os.path.join(res, 'mipmap-' + k)
    os.makedirs(d, exist_ok=True)
    sq.resize((l, l), Image.LANCZOS).save(os.path.join(d, 'ic_launcher.png'))
    rd.resize((l, l), Image.LANCZOS).save(os.path.join(d, 'ic_launcher_round.png'))
    fg.resize((f, f), Image.LANCZOS).save(os.path.join(d, 'ic_launcher_foreground.png'))
v = os.path.join(res, 'values')
os.makedirs(v, exist_ok=True)
open(os.path.join(v, 'ic_launcher_background.xml'), 'w').write('<?xml version="1.0" encoding="utf-8"?>\n<resources>\n    <color name="ic_launcher_background">#0B0B12</color>\n</resources>\n')
print('icons written to', res)
