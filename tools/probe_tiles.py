"""Probe the tile servers at high zoom levels and report real pixel dimensions."""
import io
import urllib.request

UA = {"User-Agent": "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"}

POINTS = [(109763, 53556, 17), (219527, 107112, 18), (54881, 26778, 16)]

TEMPLATES = {
    "webrd": "https://webrd01.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x=%d&y=%d&z=%d",
    "wprd": "https://wprd01.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x=%d&y=%d&z=%d",
    "webst": "https://webst01.is.autonavi.com/appmaptile?style=6&x=%d&y=%d&z=%d",
}


def size_of(data):
    try:
        from PIL import Image
        im = Image.open(io.BytesIO(data))
        return "%dx%d" % im.size
    except Exception:
        return "not-an-image"


for name, tpl in TEMPLATES.items():
    for x, y, z in POINTS:
        url = tpl % (x, y, z)
        try:
            req = urllib.request.Request(url, headers=UA)
            with urllib.request.urlopen(req, timeout=20) as r:
                data = r.read()
            print("%-6s z%-3d %7s  %6d bytes  %s" % (name, z, size_of(data), len(data), r.status))
        except Exception as e:
            print("%-6s z%-3d ERROR %s" % (name, z, e))
