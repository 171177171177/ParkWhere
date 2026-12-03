"""Check whether Amap actually has tiles at Kunming Chenggong at each zoom level.

A tile that returns 200 with a nearly uniform white image is "no data here", which is
why the map can look blank at high zoom even though every request succeeded.
"""
import io
import math
import urllib.request

UA = {"User-Agent": "Mozilla/5.0 (Linux; Android 13) Mobile Safari/537.36",
      "Referer": "file:///android_asset/map.html"}

LAT, LNG = 24.85801, 102.85754  # Kunming University of Science and Technology


def tile_xy(lat, lng, z):
    n = 2 ** z
    x = int((lng + 180) / 360 * n)
    r = math.radians(lat)
    y = int((1 - math.log(math.tan(r) + 1 / math.cos(r)) / math.pi) / 2 * n)
    return x, y


def stats(data):
    try:
        from PIL import Image
        import numpy as np
    except ImportError:
        return "no-pillow"
    im = Image.open(io.BytesIO(data)).convert("RGB")
    a = np.asarray(im).astype(int)
    # how much of the tile is non-background (i.e. actually contains drawn info)?
    white = ((a[:, :, 0] > 244) & (a[:, :, 1] > 244) & (a[:, :, 2] > 244)).mean()
    uniq = len(np.unique(a.reshape(-1, 3), axis=0))
    return "%dx%d  white=%.3f  colours=%d" % (im.size[0], im.size[1], white, uniq)


for z in (14, 15, 16, 17, 18, 19):
    x, y = tile_xy(LAT, LNG, z)
    url = ("https://webrd01.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8"
           "&x=%d&y=%d&z=%d" % (x, y, z))
    try:
        req = urllib.request.Request(url, headers=UA)
        with urllib.request.urlopen(req, timeout=20) as r:
            data = r.read()
        print("z%-3d %7d/%-7d %6d B  %s" % (z, x, y, len(data), stats(data)))
    except Exception as e:
        print("z%-3d %7d/%-7d ERROR %s" % (z, x, y, e))
