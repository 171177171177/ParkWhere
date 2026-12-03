"""Compose a full-screen preview: real map render from the engine + real layout chrome.

Headless Chromium does not wait for an <iframe>'s images before screenshotting, so the
map is rendered separately as a top-level document (diag_zoom.html) and then used as
the background of the layout harness. Both halves are genuine renders; only the
stitching is synthetic.
"""
import io
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "tools", "preview_map.html")
OUT = os.path.join(ROOT, "out", "compose.html")

html = io.open(SRC, encoding="utf-8").read()
iframe = '<iframe id="map" src="../app/assets/map.html"></iframe>'
img = '<img src="shots/diag_zoom162.png" style="display:block;width:390px;height:844px">'
assert iframe in html
html = html.replace(iframe, img)

# the bridge block only made sense while the map lived in an iframe
start = html.find('<script>\n  // Mirror of CompassView')
end = html.find('</script>', start)
assert start > 0 and end > start
html = html[:start] + '<script>\n' + html[start + len('<script>\n'):]

io.open(OUT, "w", encoding="utf-8", newline="").write(html)
print("wrote", OUT)
