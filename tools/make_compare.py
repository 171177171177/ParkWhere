"""Sharpness comparison on identical coordinate windows.

Both renders use the same CSS viewport, so scaling the 1x frame up by 3 puts both on
the same pixel grid. Cropping the SAME box from each then shows exactly the same
geography — if the two disagree, the viewport itself differs and the test is invalid,
which the script reports.
"""
import os

import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SHOTS = os.path.join(ROOT, "out", "shots")

CW, CH = 200, 130  # crop size in DPR-3 pixels


def load3x(path):
    im = Image.open(path).convert("RGB")
    return im


im1 = load3x(os.path.join(SHOTS, "diag_zoom162.png"))
im3 = load3x(os.path.join(SHOTS, "diag_zoom162_dpr3.png"))

im1_big = im1.resize((im1.width * 3, im1.height * 3), Image.NEAREST)

cx, cy = im3.width // 2, im3.height // 2
# aim at a text-dense patch (road names + a label) instead of open parkland
box = (cx - 20, cy - 190, cx + CW - 20, cy - 190 + CH)

c1 = im1_big.crop(box)
c3 = im3.crop(box)

# rough agreement check: how different are the two crops?
a = np.asarray(c1).astype(int)
b = np.asarray(c3).astype(int)
diff = float(np.abs(a - b).mean())

label_h = 28
out = Image.new("RGB", (CW * 2 + 20, CH + label_h), (11, 15, 20))
out.paste(c1, (0, label_h))
out.paste(c3, (CW + 20, label_h))

font = None
for cand in (r"C:\Windows\Fonts\msyh.ttc", r"C:\Windows\Fonts\segoeui.ttf"):
    if os.path.exists(cand):
        try:
            font = ImageFont.truetype(cand, 14)
            break
        except OSError:
            pass
d = ImageDraw.Draw(out)
d.text((6, 7), "DPR 1.0 · 256px tiles upscaled x3", fill=(147, 162, 180), font=font)
d.text((CW + 26, 7), "DPR 3.0 · one zoom level finer", fill=(61, 220, 151), font=font)

path = os.path.join(SHOTS, "sharpness_compare.png")
out.save(path)
print("mean abs diff between the two crops: %.1f (0 = identical framing)" % diff)
print("wrote", path, out.size)
