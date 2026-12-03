"""Generate the launcher icon set: a teardrop map-pin holding a parking "P",
on a dark rounded square. Rendered supersampled 4x, then downscaled."""
import math
import os
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "app", "res")
SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
MASTER = 512
SS = 4  # supersample factor

ACCENT_TOP = (91, 240, 180)
ACCENT_BOT = (34, 193, 132)
BG_TOP = (18, 32, 42)
BG_BOT = (11, 15, 20)
DARK = (6, 32, 24)


def rounded_gradient(size, radius):
    big = size * SS
    img = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    grad = Image.new("RGB", (1, big))
    px = grad.load()
    for y in range(big):
        t = y / max(1, big - 1)
        px[0, y] = tuple(round(BG_TOP[i] + (BG_BOT[i] - BG_TOP[i]) * t) for i in range(3))
    grad = grad.resize((big, big))
    mask = Image.new("L", (big, big), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, big - 1, big - 1], radius=radius * SS, fill=255)
    img.paste(grad, (0, 0), mask)
    return img


def pin_path(big):
    """Teardrop: a circular cap with tangent lines meeting at a point below it.

    The tangent points sit at +/- beta around "straight down", where
    cos(beta) = r / d (right triangle O-T-point). Getting this angle wrong is
    what turns a map pin into a random wedge.
    """
    s = big / 512.0
    cx = big / 2.0
    r = 118 * s
    cy = 200 * s
    tip_y = 408 * s
    d = tip_y - cy
    beta = math.acos(max(-1.0, min(1.0, r / d)))

    start = math.pi / 2 - beta                  # right tangent point (screen y grows down)
    end = math.pi / 2 + beta - 2 * math.pi      # left tangent point, wrapped past the top
    steps = 320
    pts = []
    for i in range(steps + 1):
        t = start + (end - start) * (i / steps)
        pts.append((cx + r * math.cos(t), cy + r * math.sin(t)))
    pts.append((cx, tip_y))
    return pts


def render_master():
    big = MASTER * SS
    img = rounded_gradient(MASTER, 116)

    p = pin_path(big)
    layer = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    # soft shadow
    shadow = [(x + 10 * SS * 0.4, y + 16 * SS * 0.4) for (x, y) in p]
    d.polygon(shadow, fill=(0, 0, 0, 90))
    layer = layer.filter(ImageFilter.GaussianBlur(14 * SS))
    img.alpha_composite(layer)

    layer = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    d.polygon(p, fill=ACCENT_BOT)
    # inner gradient by compositing a vertical ramp masked to the pin
    ramp = Image.new("RGB", (1, big))
    rp = ramp.load()
    for y in range(big):
        t = y / max(1, big - 1)
        rp[0, y] = tuple(round(ACCENT_TOP[i] + (ACCENT_BOT[i] - ACCENT_TOP[i]) * t) for i in range(3))
    ramp = ramp.resize((big, big))
    mask = Image.new("L", (big, big), 0)
    ImageDraw.Draw(mask).polygon(p, fill=255)
    img.paste(ramp, (0, 0), mask)

    # ring + P
    d = ImageDraw.Draw(img)
    cx = big / 2.0
    cy = 200 * SS * (1.0)
    cy = big * (200.0 / 512.0)
    rr = big * (62.0 / 512.0)
    d.ellipse([cx - rr, cy - rr, cx + rr, cy + rr], fill=DARK)

    font = None
    for cand in (
        r"C:\Windows\Fonts\segoeuib.ttf",
        r"C:\Windows\Fonts\arialbd.ttf",
        r"C:\Windows\Fonts\seguisb.ttf",
    ):
        if os.path.exists(cand):
            try:
                font = ImageFont.truetype(cand, int(big * 0.105))
                break
            except OSError:
                pass
    if font is None:
        font = ImageFont.load_default()
    bbox = d.textbbox((0, 0), "P", font=font)
    tx = cx - (bbox[2] + bbox[0]) / 2.0
    ty = cy - (bbox[3] + bbox[1]) / 2.0
    d.text((tx, ty), "P", font=font, fill=ACCENT_TOP)

    return img.resize((MASTER, MASTER), Image.LANCZOS)


def main():
    master = render_master()
    for bucket, size in SIZES.items():
        folder = os.path.join(OUT, "mipmap-" + bucket)
        os.makedirs(folder, exist_ok=True)
        master.resize((size, size), Image.LANCZOS).save(
            os.path.join(folder, "ic_launcher.png"), optimize=True)
    # a 512 preview for humans
    prev = os.path.join(ROOT, "out")
    os.makedirs(prev, exist_ok=True)
    master.save(os.path.join(prev, "icon_preview.png"))
    print("icons written")


if __name__ == "__main__":
    main()
