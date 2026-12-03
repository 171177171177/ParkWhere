"""Render a synthetic trip on the map engine and screenshot it.

Verifies the new PW.showTrip() path (polyline + fitBounds + start/end markers) without
needing a recorded ride on a device.
"""
import io
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "app", "assets", "map.html")
OUT = os.path.join(ROOT, "out", "trip_diag.html")

# A plausible 1.2 km campus loop near the test coordinates (already GCJ-02).
pts = []
lat0, lng0 = 24.8532, 102.8540
for i in range(24):
    t = i / 23.0
    lat = lat0 + 0.0080 * t + 0.0006 * __import__("math").sin(t * 6.0)
    lng = lng0 + 0.0062 * t
    pts.append([round(lat, 6), round(lng, 6)])

html = io.open(SRC, encoding="utf-8").read()
inject = """
<script>
  (function () {
    function go() {
      if (!window.PW) { setTimeout(go, 120); return; }
      window.onerror = function (m, src, line, col, err) {
        document.title = 'JSERR ' + m + ' @line ' + line;
      };
      try {
        PW.clearCar();
        PW.setTrack(false);
        PW.showTrip(%s, true);
        setTimeout(function () {
          var st = PW.stats();
          var p0 = PW.debugPoint(24.8532, 102.854);
          var p1 = PW.debugPoint(24.8612, 102.8602);
          document.title = 'trip=' + st.trip + ' zoom=' + st.zoom + ' canvas=' + st.css[0] + 'x' + st.css[1] +
            ' p0=' + p0[0] + ',' + p0[1] + ' p1=' + p1[0] + ',' + p1[1];
        }, 1500);
      } catch (err) {
        document.title = 'ERR ' + err.message;
      }
    }
    go();
  })();
</script>
</body>""" % (str(pts).replace(" ", ""))

html = html.replace("</body>", inject, 1)
io.open(OUT, "w", encoding="utf-8", newline="").write(html)
print("wrote", OUT, "points:", len(pts))
