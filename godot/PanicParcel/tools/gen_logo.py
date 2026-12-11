#!/usr/bin/env python3
"""Generate Panic Parcel logo + launcher icon (PIL, original art)."""
from PIL import Image, ImageDraw, ImageFont, ImageFilter
import math, os

ROOT = os.path.join(os.path.dirname(__file__), "..")
BLACK = "/usr/share/fonts/truetype/noto/NotoSans-Black.ttf"
XBOLD = "/usr/share/fonts/truetype/noto/NotoSans-ExtraBold.ttf"
BOLD = "/usr/share/fonts/truetype/noto/NotoSans-Bold.ttf"

NAVY = (13, 42, 74)
TEAL = (0, 168, 168)
ORANGE = (245, 124, 18)
ORANGE_D = (214, 92, 6)
CREAM = (255, 248, 235)
RED = (220, 48, 48)


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def gradient(size, top, bottom):
    img = Image.new("RGB", size)
    d = ImageDraw.Draw(img)
    for y in range(size[1]):
        d.line([(0, y), (size[0], y)], fill=lerp(top, bottom, y / size[1]))
    return img


def rounded_mask(size, radius):
    m = Image.new("L", size, 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, size[0] - 1, size[1] - 1], radius, fill=255)
    return m


def draw_parcel(d, cx, cy, s, tilt=-6):
    """Isometric-ish cardboard parcel with tape, label and speed lines.
    Drawn on its own layer then rotated."""
    layer = Image.new("RGBA", (int(s * 2.4), int(s * 2.0)), (0, 0, 0, 0))
    ld = ImageDraw.Draw(layer)
    w, h = layer.size
    bx, by = w * 0.30, h * 0.30          # front face top-left
    bw, bh = s * 1.05, s * 0.92          # front face size
    dx, dy = s * 0.34, -s * 0.26         # depth offset
    front = [(bx, by), (bx + bw, by), (bx + bw, by + bh), (bx, by + bh)]
    top = [(bx, by), (bx + dx, by + dy), (bx + bw + dx, by + dy), (bx + bw, by)]
    side = [(bx + bw, by), (bx + bw + dx, by + dy), (bx + bw + dx, by + dy + bh), (bx + bw, by + bh)]
    # speed lines behind
    for i, (yy, ln) in enumerate([(0.42, 0.34), (0.58, 0.46), (0.74, 0.30)]):
        y = by + bh * yy
        ld.rounded_rectangle([bx - s * ln - s * 0.12, y, bx - s * 0.10, y + s * 0.075],
                             s * 0.04, fill=(255, 255, 255, 215))
    ld.polygon(top, fill=(247, 178, 96, 255))
    ld.polygon(side, fill=(176, 112, 52, 255))
    ld.polygon(front, fill=(222, 152, 78, 255))
    # tape cross
    tx = bx + bw * 0.44
    ld.rectangle([tx, by, tx + bw * 0.14, by + bh], fill=(250, 240, 214, 255))
    ld.polygon([(tx, by), (tx + dx, by + dy), (tx + bw * 0.14 + dx, by + dy),
                (tx + bw * 0.14, by)], fill=(252, 246, 226, 255))
    ld.rectangle([bx, by + bh * 0.40, bx + bw, by + bh * 0.52], fill=(250, 240, 214, 235))
    # shipping label
    lx, ly = bx + bw * 0.58, by + bh * 0.60
    ld.rounded_rectangle([lx, ly, lx + bw * 0.34, ly + bh * 0.30], s * 0.03, fill=(255, 255, 255, 255))
    for i in range(3):
        yy = ly + bh * (0.07 + i * 0.075)
        ld.line([(lx + bw * 0.05, yy), (lx + bw * (0.28 - i * 0.05), yy)],
                fill=(120, 130, 145, 255), width=max(2, int(s * 0.018)))
    # red "!" panic badge
    r = s * 0.21
    ex, ey = bx + bw + dx * 0.55, by + dy - r * 0.35
    ld.ellipse([ex - r, ey - r, ex + r, ey + r], fill=RED + (255,), outline=(255, 255, 255, 255),
               width=max(3, int(s * 0.035)))
    f = ImageFont.truetype(BLACK, int(r * 1.55))
    ld.text((ex, ey - r * 0.08), "!", font=f, fill=(255, 255, 255, 255), anchor="mm")
    layer = layer.rotate(tilt, resample=Image.BICUBIC, expand=False)
    return layer, (cx - w / 2, cy - h / 2)


def shadowed(base, layer, pos, blur=18, alpha=110, dy=16):
    sh = Image.new("RGBA", layer.size, (0, 0, 0, 0))
    a = layer.split()[3].point(lambda v: int(v * alpha / 255))
    sh.putalpha(a)
    sh = sh.filter(ImageFilter.GaussianBlur(blur))
    base.alpha_composite(sh, (int(pos[0]), int(pos[1] + dy)))
    base.alpha_composite(layer, (int(pos[0]), int(pos[1])))


def make_icon():
    S = 1024
    img = gradient((S, S), (10, 62, 110), (0, 150, 150)).convert("RGBA")
    d = ImageDraw.Draw(img, "RGBA")
    # sun glow + skyline silhouette
    d.ellipse([S * 0.55, -S * 0.28, S * 1.25, S * 0.42], fill=(255, 205, 90, 70))
    sky = (8, 44, 78, 160)
    for x, w, h in [(0.02, 0.13, 0.34), (0.16, 0.10, 0.46), (0.72, 0.12, 0.40),
                    (0.85, 0.13, 0.30), (0.60, 0.09, 0.26)]:
        d.rectangle([S * x, S * (0.86 - h), S * (x + w), S * 0.86], fill=sky)
    # road
    d.polygon([(0, S * 0.84), (S, S * 0.78), (S, S), (0, S)], fill=(24, 34, 52, 255))
    for i in range(6):
        x = S * (0.04 + i * 0.17)
        d.polygon([(x, S * 0.925), (x + S * 0.09, S * 0.92), (x + S * 0.10, S * 0.945),
                   (x + S * 0.01, S * 0.95)], fill=(255, 214, 64, 255))
    layer, pos = draw_parcel(d, S * 0.52, S * 0.47, S * 0.42)
    shadowed(img, layer, pos, blur=22, alpha=130, dy=22)
    # wordmark
    d = ImageDraw.Draw(img, "RGBA")
    f1 = ImageFont.truetype(BLACK, 104)
    for txt, col, y in [("PANIC", (255, 255, 255), S * 0.828), ("PARCEL", (255, 176, 32), S * 0.922)]:
        d.text((S / 2 + 4, y + 5), txt, font=f1, fill=(0, 0, 0, 140), anchor="mm")
        d.text((S / 2, y), txt, font=f1, fill=col + (255,), anchor="mm",
               stroke_width=3, stroke_fill=(10, 40, 70, 255))
    img.putalpha(rounded_mask((S, S), 190))
    img.save(os.path.join(ROOT, "icon.png"))
    # adaptive foreground: parcel only, transparent, safe-zone padded
    fg = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    layer, pos = draw_parcel(ImageDraw.Draw(fg), S * 0.5, S * 0.52, S * 0.40)
    shadowed(fg, layer, pos, blur=16, alpha=90, dy=14)
    fg.save(os.path.join(ROOT, "assets", "icon_foreground.png"))
    bg = gradient((S, S), (10, 62, 110), (0, 150, 150)).convert("RGBA")
    bg.save(os.path.join(ROOT, "assets", "icon_background.png"))


def make_logo():
    W, H = 1500, 560
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    layer, pos = draw_parcel(ImageDraw.Draw(img), 300, 285, 300)
    shadowed(img, layer, pos, blur=16, alpha=100, dy=14)
    d = ImageDraw.Draw(img, "RGBA")
    f_panic = ImageFont.truetype(BLACK, 205)
    f_parcel = ImageFont.truetype(BLACK, 205)
    x = 545
    d.text((x + 5, 178), "PANIC", font=f_panic, fill=(0, 0, 0, 90), anchor="lm")
    d.text((x, 172), "PANIC", font=f_panic, fill=ORANGE + (255,), anchor="lm")
    d.text((x + 5, 372), "PARCEL", font=f_parcel, fill=(0, 0, 0, 90), anchor="lm")
    d.text((x, 366), "PARCEL", font=f_parcel, fill=NAVY + (255,), anchor="lm")
    # Mahar Games pill
    f_sub = ImageFont.truetype(XBOLD, 52)
    label = "MAHAR GAMES"
    tw = d.textlength(label, font=f_sub)
    px, py = x + 6, 478
    d.rounded_rectangle([px, py, px + tw + 56, py + 72], 36, fill=TEAL + (255,))
    d.text((px + 28, py + 38), label, font=f_sub, fill=(255, 255, 255, 255), anchor="lm")
    img.save(os.path.join(ROOT, "assets", "logo.png"))


if __name__ == "__main__":
    make_icon()
    make_logo()
    print("logo + icon written")
