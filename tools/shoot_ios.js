/**
 * Screenshot the iOS web app with a simulated GPS position, over CDP.
 *
 * Headless Chrome refuses real geolocation, so the position is injected with
 * Emulation.setGeolocationOverride — which also lets the whole flow (locate → record →
 * distance) be exercised end to end instead of only rendering an empty map.
 *
 * Usage: node shoot_ios.js <url> <outPng> [lat] [lng] [clickRecord]
 */
const { spawn } = require("child_process");
const http = require("http");
const fs = require("fs");
const path = require("path");

const EDGE = "C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe";
const URL_ = process.argv[2];
const OUT_PNG = process.argv[3];
const LAT = parseFloat(process.argv[4] || "24.85801");
const LNG = parseFloat(process.argv[5] || "102.85754");
const CLICK = process.argv[6] === "record";
const PORT = 9344;

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function getJSON(p) {
  return new Promise((resolve, reject) => {
    const req = http.get({ host: "127.0.0.1", port: PORT, path: p }, (res) => {
      let d = "";
      res.on("data", (c) => (d += c));
      res.on("end", () => {
        try { resolve(JSON.parse(d)); } catch (e) { reject(e); }
      });
    });
    req.on("error", reject);
    req.setTimeout(3000, () => req.destroy(new Error("timeout")));
  });
}

class CDP {
  constructor(ws) {
    this.ws = ws;
    this.id = 0;
    this.pending = new Map();
    ws.onmessage = (ev) => {
      const m = JSON.parse(ev.data);
      if (m.id && this.pending.has(m.id)) {
        const p = this.pending.get(m.id);
        this.pending.delete(m.id);
        if (m.error) p.reject(new Error(JSON.stringify(m.error)));
        else p.resolve(m.result);
      }
    };
  }
  send(method, params) {
    const id = ++this.id;
    return new Promise((resolve, reject) => {
      this.pending.set(id, { resolve, reject });
      this.ws.send(JSON.stringify({ id, method, params: params || {} }));
    });
  }
}

async function connect(wsUrl) {
  const ws = new WebSocket(wsUrl);
  await new Promise((res, rej) => {
    ws.onopen = res;
    ws.onerror = () => rej(new Error("ws error"));
  });
  return new CDP(ws);
}

(async () => {
  const userDir = path.join(process.env.TEMP || ".", "edge-cdp-ios-" + Date.now());
  const child = spawn(EDGE, [
    "--headless=new",
    "--disable-gpu",
    "--hide-scrollbars",
    "--no-first-run",
    "--no-default-browser-check",
    "--remote-debugging-port=" + PORT,
    "--user-data-dir=" + userDir,
    "--window-size=390,844",
    URL_,
  ], { stdio: "ignore" });

  let target = null;
  for (let i = 0; i < 60; i++) {
    try {
      const list = await getJSON("/json/list");
      target = (list || []).find((t) => t.type === "page");
      if (target) break;
    } catch (e) { /* not up yet */ }
    await sleep(250);
  }
  if (!target) {
    console.error("devtools never came up");
    child.kill();
    process.exit(2);
  }

  const cdp = await connect(target.webSocketDebuggerUrl);
  await cdp.send("Page.enable");
  await cdp.send("Runtime.enable");

  // iPhone-ish viewport at 3x
  await cdp.send("Emulation.setDeviceMetricsOverride", {
    width: 390, height: 844, deviceScaleFactor: 3, mobile: true,
  });
  await cdp.send("Emulation.setGeolocationOverride", {
    latitude: LAT, longitude: LNG, accuracy: 8,
  });
  await cdp.send("Browser.grantPermissions", {
    origin: new URL(URL_).origin,
    permissions: ["geolocation"],
  });

  await cdp.send("Page.reload", { ignoreCache: false });
  await sleep(9000);

  if (CLICK) {
    await cdp.send("Runtime.evaluate", {
      expression: "document.getElementById('btnMain').click()",
    });
    await sleep(2500);
  }

  const state = await cdp.send("Runtime.evaluate", {
    expression: `(function(){
      var n = document.getElementById('note');
      var d = document.getElementById('dist');
      var c = document.getElementById('chip');
      var b = document.getElementById('btnMain');
      return JSON.stringify({
        note: n && n.textContent, dist: d && d.textContent,
        chip: c && c.textContent, btn: b && b.textContent,
        spots: (function(){ try { return JSON.parse(localStorage.getItem('parkwhere.spots')||'[]').length; } catch(e){ return -1; } })()
      });
    })()`,
    returnByValue: true,
  });
  console.log("state:", state.result.value);

  const shot = await cdp.send("Page.captureScreenshot", { format: "png" });
  fs.writeFileSync(OUT_PNG, Buffer.from(shot.data, "base64"));
  console.log("screenshot -> " + OUT_PNG);

  child.kill();
  process.exit(0);
})().catch((e) => {
  console.error("shoot failed: " + e.message);
  process.exit(1);
});
