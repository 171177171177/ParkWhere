"""Build a standalone diagnostic copy of map.html at a chosen centre and zoom.

Headless screenshots of an <iframe> do not wait for the iframe's images, so render
paths are exercised in a top-level document instead.

Usage: python make_diag.py [zoom] [lat] [lng] [name]
"""
import io
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "app", "assets", "map.html")

zoom = sys.argv[1] if len(sys.argv) > 1 else "16.2"
lat = sys.argv[2] if len(sys.argv) > 2 else "31.231450"
lng = sys.argv[3] if len(sys.argv) > 3 else "121.475200"
name = sys.argv[4] if len(sys.argv) > 4 else ("diag_" + zoom.replace(".", "_"))
OUT = os.path.join(ROOT, "out", name + ".html")

html = io.open(SRC, encoding="utf-8").read()

needle = "var view = { lat: 39.9087, lng: 116.3975, zoom: 15 };"
replacement = "var view = { lat: %s, lng: %s, zoom: %s };" % (lat, lng, zoom)
assert needle in html, "init line changed"
html = html.replace(needle, replacement)

inject = """
<script>
  (function () {
    function go() {
      if (!window.PW) { setTimeout(go, 120); return; }
      PW.setCar(%s, %s, %s, %s, "B2 137");
      PW.setMe(%s, %s, %s, %s, 12);
      PW.setHeading(22);
      PW.setTrack(true);
    }
    go();
  })();
</script>
</body>""" % (lat, lng, lat, lng, lat, lng, lat, lng)

html = html.replace("</body>", inject, 1)
io.open(OUT, "w", encoding="utf-8", newline="").write(html)
print("wrote", OUT, "center", lat, lng, "zoom", zoom)
