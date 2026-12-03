/**
 * Headless Chrome/Edge benchmark harness driven over CDP.
 *
 * Measures the real per-frame cost of the map's two drawing paths at a phone-like
 * device scale factor, and captures a screenshot at that scale.
 *
 * Usage: node bench.js <url> <outPng>
 */
const { spawn } = require("child_process");
const http = require("http");
const fs = require("fs");
const path = require("path");

const EDGE = "C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe";
const URL_ = process.argv[2];
const OUT_PNG = process.argv[3];
const PORT = 9333;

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
    ws.onerror = (e) => rej(new Error("ws error"));
  });
  return new CDP(ws);
}

(async () => {
  const userDir = path.join(process.env.TEMP || ".", "edge-cdp-bench-" + Date.now());
  const child = spawn(EDGE, [
    "--headless=new",
    "--disable-gpu",
    "--hide-scrollbars",
    "--no-first-run",
    "--no-default-browser-check",
    "--remote-debugging-port=" + PORT,
    "--user-data-dir=" + userDir,
    "--window-size=1080,2340",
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

  // Phone-like metrics: 412 x 915 css px at dsf 2.5 ~= 1080 x 2340 physical.
  await cdp.send("Emulation.setDeviceMetricsOverride", {
    width: 412, height: 915, deviceScaleFactor: 2.5, mobile: true,
  });
  await cdp.send("Page.reload", { ignoreCache: false });

  await sleep(9000); // real time: let tiles load and flyTo settle

  const expr = `(function(){
    var w = frames[0] && frames[0].PW;
    if (!w) return JSON.stringify({error:'no PW'});
    var full = w.bench(25, 'full');
    var blit = w.bench(25, 'blit');
    var s = w.stats();
    var cvEl = frames[0].document.getElementById('cv');
    return JSON.stringify({
      full: full, blit: blit, stats: s,
      cssw: cvEl.clientWidth, cssh: cvEl.clientHeight,
      canvasw: cvEl.width, canvash: cvEl.height,
      dpr: window.devicePixelRatio,
      inner: [window.innerWidth, window.innerHeight]
    });
  })()`;

  const r = await cdp.send("Runtime.evaluate", { expression: expr, returnByValue: true });
  console.log(r.result.value);

  if (OUT_PNG) {
    const shot = await cdp.send("Page.captureScreenshot", { format: "png" });
    fs.writeFileSync(OUT_PNG, Buffer.from(shot.data, "base64"));
    console.log("screenshot -> " + OUT_PNG);
  }

  child.kill();
  process.exit(0);
})().catch((e) => {
  console.error("bench failed: " + e.message);
  process.exit(1);
});
