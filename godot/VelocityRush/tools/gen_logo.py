#!/usr/bin/env python3
"""Generate Velocity Rush 3D logo + launcher icons (PIL, original art).

Design preset: assets/design/velocity.json — "Velocity — speed lines",
loud-sport register: condensed italic forward-lean uppercase wordmark in
Teko (bundled in assets/fonts/, SIL OFL 1.1), light-on-dark: dark navy/black
background, VELOCITY in white #ffffff, hero word RUSH in accent yellow
#ffd600 with white speed-trail echoes behind it (dx -10 @ opacity .22 blur 1,
dx -20 @ opacity .10 blur 2, scaled with hero size), speed lines, checkered
flag motif, "3D" badge, MAHAR GAMES pill.
"""
from PIL import Image, ImageDraw, ImageFont, ImageFilter
import os

ROOT = os.path.join(os.path.dirname(__file__), "..")
FONTS = os.path.join(ROOT, "assets", "fonts")
TEKO_BOLD = os.path.join(FONTS, "Teko-Bold.ttf")
TEKO_REG = os.path.join(FONTS, "Teko-Regular.ttf")

WHITE = (255, 255, 255)
YELLOW = (255, 214, 0)          # #ffd600 accent
NAVY_TOP = (4, 8, 20)           # near-black navy
NAVY_BOT = (10, 26, 51)         # dark navy
GLASS = (16, 34, 58)
DARK = (8, 12, 22)
RED = (230, 40, 40)
SS = 2                          # supersample factor for antialiasing


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def gradient(size, top, bottom):
    img = Image.new("RGB", size)
    d = ImageDraw.Draw(img)
    for y in range(size[1]):
        d.line([(0, y), (size[0], y)], fill=lerp(top, bottom, y / max(1, size[1] - 1)))
    return img.convert("RGBA")


def text_layer(text, font_path, size, color, tracking=0.015, shear=0.18):
    """Render uppercase text, italic forward-lean via affine shear."""
    font = ImageFont.truetype(font_path, size)
    track = int(size * tracking)
    widths = [font.getlength(ch) for ch in text]
    w = int(sum(widths) + track * (len(text) - 1)) + int(size * shear) + 8
    h = int(size * 1.25)
    layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    x = 4
    for ch, cw in zip(text, widths):
        d.text((x, h * 0.52), ch, font=font, fill=color + (255,), anchor="lm")
        x += cw + track
    # forward lean: top of glyphs shifted right
    layer = layer.transform(layer.size, Image.AFFINE,
                            (1, shear, -shear * h, 0, 1, 0),
                            resample=Image.BICUBIC)
    return layer


def paste(base, layer, x, y):
    base.alpha_composite(layer, (int(x), int(y)))


def hero_word(base, text, size, x, y):
    """Yellow hero word with white speed-trail echoes (preset hero.echoes)."""
    scale = size / 160.0  # preset dx/blur are tuned for ~160px hero text
    for dx, opacity, blur in ((-20, 0.10, 2), (-10, 0.22, 1)):
        echo = text_layer(text, TEKO_BOLD, size, WHITE)
        alpha = echo.split()[3].point(lambda v: int(v * opacity))
        echo.putalpha(alpha)
        echo = echo.filter(ImageFilter.GaussianBlur(blur * scale))
        paste(base, echo, x + dx * scale, y)
    paste(base, text_layer(text, TEKO_BOLD, size, YELLOW), x, y)


def speed_lines(d, x_right, y, lengths, gap, thick, colors=(WHITE, YELLOW)):
    """Horizontal speed streaks ending at x_right, stacked downwards."""
    for i, ln in enumerate(lengths):
        col = colors[i % len(colors)]
        yy = y + i * gap
        d.rounded_rectangle([x_right - ln, yy, x_right, yy + thick],
                            thick / 2, fill=col + (235 - i * 28,))


def checker_strip(d, x, y, w, cell, rows=2):
    cols = int(w // cell) + 1
    for r in range(rows):
        for c in range(cols):
            col = WHITE if (r + c) % 2 == 0 else (10, 10, 14)
            d.rectangle([x + c * cell, y + r * cell,
                         x + (c + 1) * cell, y + (r + 1) * cell],
                        fill=col + (255,))


def draw_car(w):
    """Stylised race-car side silhouette (facing right), width w px."""
    h = int(w * 0.40)
    layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer, "RGBA")

    def P(points):
        return [(px * w, py * h / 0.40 * 0.40) for px, py in points]

    def pts(points):  # unit box: x 0..1, y 0..0.40 (of width)
        return [(px * w, py * w) for px, py in points]

    # ground shadow / motion streak
    d.ellipse([w * 0.03, h * 0.86, w * 0.99, h * 0.99], fill=(0, 0, 0, 120))
    # rear spoiler
    d.polygon(pts([(0.10, 0.075), (0.145, 0.075), (0.16, 0.185), (0.115, 0.185)]),
              fill=DARK + (255,))
    d.polygon(pts([(0.0, 0.055), (0.175, 0.028), (0.195, 0.068), (0.015, 0.098)]),
              fill=DARK + (255,))
    d.polygon(pts([(0.0, 0.055), (0.175, 0.028), (0.182, 0.045), (0.008, 0.073)]),
              fill=YELLOW + (255,))
    # body
    body = [(0.045, 0.175), (0.175, 0.155), (0.295, 0.075), (0.375, 0.045),
            (0.545, 0.045), (0.655, 0.125), (0.875, 0.165), (0.975, 0.205),
            (0.995, 0.255), (0.955, 0.295), (0.075, 0.295), (0.03, 0.255)]
    d.polygon(pts(body), fill=YELLOW + (255,))
    # lower skirt + side stripe
    d.polygon(pts([(0.05, 0.262), (0.97, 0.262), (0.955, 0.295), (0.075, 0.295)]),
              fill=DARK + (255,))
    d.polygon(pts([(0.06, 0.225), (0.80, 0.205), (0.94, 0.235), (0.08, 0.252)]),
              fill=WHITE + (255,))
    # glasshouse
    d.polygon(pts([(0.325, 0.135), (0.40, 0.065), (0.53, 0.065), (0.625, 0.135)]),
              fill=GLASS + (255,))
    d.polygon(pts([(0.44, 0.065), (0.475, 0.065), (0.475, 0.135), (0.44, 0.135)]),
              fill=YELLOW + (255,))  # B-pillar
    # door cut line + handle
    d.line(pts([(0.40, 0.145), (0.40, 0.26)]), fill=(140, 110, 0, 255),
           width=max(2, int(w * 0.004)))
    d.line(pts([(0.60, 0.145), (0.635, 0.255)]), fill=(140, 110, 0, 255),
           width=max(2, int(w * 0.004)))
    # headlight / taillight
    d.polygon(pts([(0.90, 0.185), (0.985, 0.215), (0.99, 0.24), (0.905, 0.215)]),
              fill=(235, 248, 255, 255))
    d.polygon(pts([(0.035, 0.20), (0.085, 0.195), (0.085, 0.225), (0.04, 0.23)]),
              fill=RED + (255,))
    # wheels (arch cut-outs first)
    for cx in (0.215, 0.795):
        r = w * 0.088
        cy = w * 0.295
        d.ellipse([cx * w - r * 1.18, cy - r * 1.18, cx * w + r * 1.18, cy + r * 1.18],
                  fill=NAVY_BOT + (255,))
        d.ellipse([cx * w - r, cy - r, cx * w + r, cy + r], fill=(12, 12, 16, 255))
        rim = r * 0.58
        d.ellipse([cx * w - rim, cy - rim, cx * w + rim, cy + rim],
                  fill=(200, 208, 220, 255))
        for ang in range(0, 360, 72):
            import math
            ex = cx * w + rim * 0.92 * math.cos(math.radians(ang))
            ey = cy + rim * 0.92 * math.sin(math.radians(ang))
            d.line([(cx * w, cy), (ex, ey)], fill=(40, 46, 60, 255),
                   width=max(3, int(w * 0.012)))
        hub = r * 0.20
        d.ellipse([cx * w - hub, cy - hub, cx * w + hub, cy + hub],
                  fill=YELLOW + (255,))
    return layer


def badge_3d(size):
    """Rotated checkered '3D' badge."""
    layer = Image.new("RGBA", (size * 2, size * 2), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer, "RGBA")
    cx = cy = size
    bw, bh = size * 1.30, size * 0.92
    d.rounded_rectangle([cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2],
                        bh * 0.28, fill=YELLOW + (255,),
                        outline=WHITE + (255,), width=max(3, size // 22))
    # mini checker row along the bottom edge of the badge
    cell = bh * 0.16
    n = int(bw // cell)
    for i in range(n):
        col = (10, 10, 14) if i % 2 == 0 else WHITE
        d.rectangle([cx - bw / 2 + i * cell, cy + bh / 2 - cell,
                     cx - bw / 2 + (i + 1) * cell, cy + bh / 2],
                    fill=col + (255,))
    txt = text_layer("3D", TEKO_BOLD, int(size * 0.95), DARK, shear=0.14)
    paste(layer, txt, cx - txt.width / 2, cy - txt.height / 2 - size * 0.08)
    return layer.rotate(-8, resample=Image.BICUBIC, expand=False)


def mahar_pill(d, x, y, size):
    label = "MAHAR GAMES"
    txt = text_layer(label, TEKO_BOLD, size, WHITE, tracking=0.06, shear=0.12)
    pad_x, pad_y = int(size * 0.55), int(size * 0.10)
    d.rounded_rectangle([x, y, x + txt.width + pad_x * 2, y + txt.height + pad_y * 2],
                        (txt.height + pad_y * 2) / 2,
                        fill=(16, 34, 58, 255), outline=YELLOW + (255,),
                        width=max(2, size // 16))
    return txt, x + pad_x, y + pad_y


def bg_canvas(w, h):
    img = gradient((w, h), NAVY_TOP, NAVY_BOT)
    # (backdrop kept clean so streaks never cross the wordmark)
    # soft yellow glow low-right
    glow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse([w * 0.45, h * 0.35, w * 1.25, h * 1.25], fill=(255, 214, 0, 20))
    img.alpha_composite(glow.filter(ImageFilter.GaussianBlur(h // 8)))
    return img


def make_logo():
    W, H = 1600 * SS, 900 * SS
    img = bg_canvas(W, H)
    d = ImageDraw.Draw(img, "RGBA")

    # wordmark block, left-of-centre
    x0 = int(W * 0.075)
    vel = text_layer("VELOCITY", TEKO_BOLD, int(215 * SS), WHITE)
    paste(img, vel, x0, int(H * 0.055))
    speed_lines(d, x0 - int(28 * SS), int(H * 0.30),
                [int(v * SS) for v in (150, 230, 110, 190)],
                int(34 * SS), int(13 * SS))
    hero_word(img, "RUSH", int(430 * SS), x0 + int(6 * SS), int(H * 0.255))
    badge = badge_3d(int(120 * SS))
    paste(img, badge, x0 + int(560 * SS), int(H * 0.30))

    # car speeding along the bottom, speed lines trailing
    car_w = int(830 * SS)
    car = draw_car(car_w)
    car_x, car_y = int(W * 0.425), int(H * 0.605)
    d = ImageDraw.Draw(img, "RGBA")
    speed_lines(d, car_x - int(24 * SS), car_y + int(46 * SS),
                [int(v * SS) for v in (210, 300, 165, 255)],
                int(38 * SS), int(14 * SS))
    paste(img, car, car_x, car_y)

    # MAHAR GAMES pill bottom-left
    d = ImageDraw.Draw(img, "RGBA")
    txt, tx, ty = mahar_pill(d, x0, int(H * 0.815), int(64 * SS))
    paste(img, txt, tx, ty)

    # checkered strip along the very bottom
    checker_strip(d, 0, H - int(36 * SS), W, int(18 * SS), rows=2)

    img = img.resize((1600, 900), Image.LANCZOS)
    img.save(os.path.join(ROOT, "assets", "logo.png"))
    print("assets/logo.png", img.size)


def make_icon():
    S = 1024 * SS
    img = bg_canvas(S, S)
    d = ImageDraw.Draw(img, "RGBA")

    vel = text_layer("VELOCITY", TEKO_BOLD, int(150 * SS), WHITE)
    paste(img, vel, (S - vel.width) / 2, int(S * 0.045))
    hero_word(img, "RUSH", int(300 * SS), int(S * 0.16), int(S * 0.175))
    badge = badge_3d(int(92 * SS))
    paste(img, badge, int(S * 0.665), int(S * 0.20))

    car_w = int(800 * SS)
    car = draw_car(car_w)
    car_x, car_y = int(S * 0.16), int(S * 0.53)
    d = ImageDraw.Draw(img, "RGBA")
    speed_lines(d, car_x - int(16 * SS), car_y + int(52 * SS),
                [int(v * SS) for v in (65, 95, 50)],
                int(38 * SS), int(13 * SS))
    paste(img, car, car_x, car_y)

    txt, tx, ty = mahar_pill(d, int(S * 0.5) - int(215 * SS), int(S * 0.838),
                             int(58 * SS))
    paste(img, txt, tx, ty)
    checker_strip(d, 0, S - int(32 * SS), S, int(16 * SS), rows=2)

    # rounded corners for the launcher icon
    mask = Image.new("L", (S, S), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, S - 1, S - 1],
                                           int(190 * SS), fill=255)
    img.putalpha(mask)
    img.resize((1024, 1024), Image.LANCZOS).save(os.path.join(ROOT, "icon.png"))
    print("icon.png 1024x1024")

    # adaptive foreground: car + RUSH, transparent, safe-zone padded
    fg = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    hero_word(fg, "RUSH", int(215 * SS), int(S * 0.235), int(S * 0.215))
    car2 = draw_car(int(620 * SS))
    paste(fg, car2, int(S * 0.19), int(S * 0.52))
    fg.resize((1024, 1024), Image.LANCZOS).save(
        os.path.join(ROOT, "assets", "icon_foreground.png"))

    # adaptive background: dark navy + streaks + checker foot
    bg = bg_canvas(S, S)
    d = ImageDraw.Draw(bg, "RGBA")
    checker_strip(d, 0, S - int(32 * SS), S, int(16 * SS), rows=2)
    bg.resize((1024, 1024), Image.LANCZOS).save(
        os.path.join(ROOT, "assets", "icon_background.png"))
    print("assets/icon_foreground.png + icon_background.png 1024x1024")


if __name__ == "__main__":
    make_logo()
    make_icon()
    print("logo + icons written")
