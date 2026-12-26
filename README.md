
# ar-program-
```html
<!doctype html>
<html lang="pl">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no, viewport-fit=cover">
  <title>Kaszmir AR Planer v4.0 — Kaszmir Meble</title>
  <style>
    .kmar-root,.kmar-root *,.kmar-root *::before,.kmar-root *::after{box-sizing:border-box;min-width:0}
    .kmar-root{--bg:#121211;--panel:#1b1a18;--panel2:#252320;--ink:#f5f1eb;--muted:#c4bcb0;--line:rgba(200,169,110,.36);--gold:#c8a96e;--gold-hi:#ebd19a;--wa:#047857;position:relative;width:100%;height:100dvh;min-height:560px;overflow:hidden;background:var(--bg);color:var(--ink);font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,Inter,Arial,sans-serif;user-select:none;-webkit-user-select:none}
    .kmar-vp{position:absolute;inset:0;width:100%;height:100%;touch-action:none;background:radial-gradient(circle at 50% 35%,#2b2925 0%,#121211 78%)}
    .kmar-video,.kmar-canvas{position:absolute;inset:0;width:100%;height:100%;display:block}
    .kmar-video{object-fit:cover;opacity:0;pointer-events:none}
    .kmar-video.is-active{opacity:1}
    .kmar-canvas{pointer-events:none}

    .kmar-err{position:fixed;top:0;left:0;right:0;z-index:99;background:#991b1b;color:#fff;font-size:12px;padding:8px 12px;display:none}
    .kmar-err.is-show{display:block}

    .kmar-top{position:absolute;top:max(8px,env(safe-area-inset-top));left:8px;right:8px;z-index:20;display:flex;gap:6px;align-items:center;justify-content:space-between;flex-wrap:wrap;pointer-events:none}
    .kmar-grp{display:flex;gap:6px;align-items:center;pointer-events:auto;flex-wrap:wrap}
    .kmar-btn{appearance:none;min-height:42px;padding:0 11px;border-radius:11px;border:1px solid var(--line);background:rgba(20,19,17,.9);color:var(--ink);font-size:12px;font-weight:700;cursor:pointer;display:inline-flex;align-items:center;justify-content:center;gap:5px;white-space:nowrap}
    .kmar-btn.is-on{background:var(--gold);color:#141311;border-color:var(--gold-hi)}
    .kmar-btn.is-live{background:#14532d;color:#ecfdf5;border-color:#4ade80}
    .kmar-file{position:relative;overflow:hidden}
    .kmar-file input{position:absolute;inset:0;opacity:0;cursor:pointer}

    .kmar-banner{position:absolute;top:60px;left:50%;transform:translateX(-50%);z-index:18;max-width:min(94vw,560px);padding:6px 14px;border-radius:999px;background:rgba(18,18,17,.9);border:1px solid var(--line);color:var(--gold-hi);font-size:12px;font-weight:700;text-align:center;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;pointer-events:none}

    .kmar-rail{position:absolute;right:8px;top:114px;z-index:20;display:flex;flex-direction:column;gap:6px}
    .kmar-rail .kmar-btn{min-width:52px;min-height:46px;padding:0 6px;font-size:11px;flex-direction:column;gap:1px}

    .kmar-hud{position:absolute;left:8px;right:70px;bottom:76px;z-index:18;display:flex;gap:8px;align-items:flex-end;pointer-events:none}
    .kmar-mini{width:106px;height:74px;flex:0 0 106px;border-radius:10px;background:rgba(20,19,17,.92);border:1px solid var(--line)}
    .kmar-readout{padding:7px 10px;border-radius:10px;background:rgba(20,19,17,.92);border:1px solid var(--line);font-size:11.5px;line-height:1.3}
    .kmar-readout strong{color:var(--gold-hi);display:block;font-size:12.5px}

    .kmar-dock{position:absolute;left:8px;right:8px;bottom:max(8px,env(safe-area-inset-bottom));z-index:20;display:grid;grid-template-columns:repeat(5,1fr);gap:5px}
    .kmar-dock .kmar-btn{min-height:48px;padding:0 4px;font-size:11.5px}

    .kmar-sheet{position:absolute;left:0;right:0;bottom:0;z-index:35;max-height:78dvh;overflow:auto;background:var(--panel);border-top:2px solid var(--gold);border-radius:18px 18px 0 0;padding:14px 14px 24px;display:none}
    .kmar-sheet.is-open{display:block}
    .kmar-sh-head{display:flex;align-items:center;justify-content:space-between;gap:8px;margin-bottom:10px}
    .kmar-sh-title{margin:0;font-size:15px;font-weight:800;color:var(--gold-hi)}
    .kmar-grid2{display:grid;grid-template-columns:1fr 1fr;gap:8px}
    .kmar-field{display:flex;flex-direction:column;gap:4px;margin-bottom:8px}
    .kmar-field label{font-size:11.5px;color:var(--muted);font-weight:700}
    .kmar-input,.kmar-select,.kmar-ta{width:100%;min-height:44px;padding:8px 10px;border-radius:10px;border:1px solid var(--line);background:var(--panel2);color:var(--ink);font-size:15px;font-family:inherit}
    .kmar-ta{min-height:72px;resize:vertical}
    .kmar-row{display:flex;gap:8px;flex-wrap:wrap;margin-top:8px}
    .kmar-item{display:flex;align-items:center;justify-content:space-between;gap:8px;padding:8px 10px;border-radius:10px;background:var(--panel2);border:1px solid var(--line);margin-bottom:6px;font-size:12.5px}
    .kmar-wa{background:var(--wa);color:#fff;border-color:#34d399}
    .kmar-note{font-size:11.5px;color:var(--muted);margin-top:6px;line-height:1.4}
  </style>
</head>
<body>
<div id="kmarErr" class="kmar-err"></div>
<div id="kmarApp" class="kmar-root">
  <div id="kmarVp" class="kmar-vp">
    <video id="kmarVideo" class="kmar-video" autoplay muted playsinline></video>
    <canvas id="kmarCanvas" class="kmar-canvas"></canvas>
  </div>

  <div class="kmar-top">
    <div class="kmar-grp">
      <button type="button" id="kmarRoleBtn" class="kmar-btn is-on">KLIENT (cm)</button>
      <button type="button" id="kmarCamBtn" class="kmar-btn">Kamera LIVE</button>
      <label class="kmar-btn kmar-file">
        <span>Zdjęcie</span>
        <input id="kmarPhotoInp" type="file" accept="image/*" capture="environment">
      </label>
    </div>
    <div class="kmar-grp">
      <button type="button" id="kmarAddPtBtn" class="kmar-btn is-on">+ Punkt</button>
      <button type="button" id="kmarUndoBtn" class="kmar-btn">Cofnij</button>
    </div>
  </div>

  <div id="kmarBanner" class="kmar-banner">Pomiar → X-Ray → 3D · Gotowe do testu</div>

  <div class="kmar-rail">
    <button type="button" id="kmarStageBtn" class="kmar-btn">X-Ray</button>
    <button type="button" id="kmarKindBtn" class="kmar-btn">Kuchnia</button>
    <button type="button" id="kmarLedBtn" class="kmar-btn">LED 3K</button>
    <button type="button" id="kmarDecorBtn" class="kmar-btn">Kaszmir</button>
    <button type="button" id="kmarGyroBtn" class="kmar-btn">Żyroskop</button>
  </div>

  <div class="kmar-hud">
    <canvas id="kmarMini" class="kmar-mini" width="212" height="148"></canvas>
    <div id="kmarReadout" class="kmar-readout">
      <strong>3.00 m · Pomiar</strong>
      <span>Punkty: 0 · Wys.: 260 cm</span>
    </div>
  </div>

  <div class="kmar-dock">
    <button type="button" class="kmar-btn" data-open="laser">Laser/123</button>
    <button type="button" class="kmar-btn" data-open="elements">Przyłącza</button>
    <button type="button" class="kmar-btn" data-open="folders">Foldery</button>
    <button type="button" class="kmar-btn" data-open="summary">Wycena</button>
    <button type="button" class="kmar-btn" data-open="export">Eksport</button>
  </div>

  <section id="sh-laser" class="kmar-sheet">
    <div class="kmar-sh-head"><h2 class="kmar-sh-title">Wymiary (123 / Laser Hilti)</h2><button type="button" class="kmar-btn" data-close>Zamknij</button></div>
    <div class="kmar-grid2">
      <div class="kmar-field"><label id="lblLen" for="inpLen">Długość ściany (cm)</label><input id="inpLen" class="kmar-input" type="number" inputmode="numeric" value="300"></div>
      <div class="kmar-field"><label id="lblHei" for="inpHei">Wysokość monolitu (cm)</label><input id="inpHei" class="kmar-input" type="number" inputmode="numeric" value="260"></div>
      <div class="kmar-field"><label for="inpDep">Głębokość (cm)</label><input id="inpDep" class="kmar-input" type="number" inputmode="numeric" value="60"></div>
      <div class="kmar-field"><label for="inpAng">Kąt narożnika (°)</label><input id="inpAng" class="kmar-input" type="number" inputmode="decimal" value="90"></div>
    </div>
    <div class="kmar-row">
      <button type="button" class="kmar-btn" data-nudge="-10">-10</button>
      <button type="button" class="kmar-btn" data-nudge="10">+10</button>
      <button type="button" id="applyDimBtn" class="kmar-btn is-on">Zastosuj w X-Ray</button>
    </div>
  </section>

  <section id="sh-elements" class="kmar-sheet">
    <div class="kmar-sh-head"><h2 class="kmar-sh-title">Przyłącza i kolizje</h2><button type="button" class="kmar-btn" data-close>Zamknij</button></div>
    <div class="kmar-grid2">
      <div class="kmar-field"><label for="elType">Typ</label><select id="elType" class="kmar-select"><option>Woda / Odpływ</option><option>Siła 400V</option><option>Gniazdko 230V</option><option>Okno / Parapet</option><option>Grzejnik</option></select></div>
      <div class="kmar-field"><label for="elPos">Pozycja od lewej (0–100%)</label><input id="elPos" class="kmar-input" type="number" min="0" max="100" value="45"></div>
    </div>
    <button type="button" id="addElBtn" class="kmar-btn is-on">Dodaj element</button>
    <div id="elList" style="margin-top:8px"></div>
  </section>

  <section id="sh-folders" class="kmar-sheet">
    <div class="kmar-sh-head"><h2 class="kmar-sh-title">Foldery + Backup JSON</h2><button type="button" class="kmar-btn" data-close>Zamknij</button></div>
    <div class="kmar-row" style="margin-bottom:8px">
      <input id="fldName" class="kmar-input" style="flex:1" placeholder="Nazwa, np. Lubin — Kuchnia">
      <button type="button" id="fldSaveBtn" class="kmar-btn is-on">Zapisz</button>
      <button type="button" id="fldNewBtn" class="kmar-btn">+ Czysty</button>
    </div>
    <div class="kmar-row" style="margin-bottom:8px">
      <button type="button" id="fldExportJson" class="kmar-btn">Eksport JSON</button>
      <label class="kmar-btn kmar-file"><span>Import JSON</span><input id="fldImportJson" type="file" accept="application/json,.json"></label>
    </div>
    <div id="fldList"></div>
  </section>

  <section id="sh-summary" class="kmar-sheet">
    <div class="kmar-sh-head"><h2 class="kmar-sh-title">Wycena orientacyjna (−5% / +10%)</h2><button type="button" class="kmar-btn" data-close>Zamknij</button></div>
    <div id="estBox" class="kmar-item"></div>
    <div class="kmar-field"><label for="cityInp">Miejscowość (Lubin, Głogów, Legnica, Polkowice, Wrocław…)</label><input id="cityInp" class="kmar-input" value="Lubin"></div>
    <div class="kmar-field"><label for="noteTa">Uwagi</label><textarea id="noteTa" class="kmar-ta" placeholder="Np. zabudowa 280 cm, zmywarka 60 cm, PUR"></textarea></div>
    <div class="kmar-row">
      <button type="button" id="waBtn" class="kmar-btn kmar-wa">WhatsApp (500 310 600)</button>
      <button type="button" id="mailBtn" class="kmar-btn">E-mail (info@kaszmir-meble.pl)</button>
    </div>
    <p class="kmar-note">Wycena wstępna 0 zł. Pomiar laserowy Hilti PR 30-HVS: 200 zł (100% odliczane przy umowie).</p>
  </section>

  <section id="sh-export" class="kmar-sheet">
    <div class="kmar-sh-head"><h2 class="kmar-sh-title">Eksport KM1| · #proj= · CSV</h2><button type="button" class="kmar-btn" data-close>Zamknij</button></div>
    <textarea id="tokenOut" class="kmar-ta" readonly></textarea>
    <div class="kmar-row">
      <button type="button" id="copyTokenBtn" class="kmar-btn is-on">Kopiuj KM1 + #proj=</button>
      <button type="button" id="csvBtn" class="kmar-btn">Pobierz CSV (UTF-8 BOM)</button>
    </div>
  </section>
</div>

<script>
(function (win, doc) {
  "use strict";
  var STORAGE_KEY = "kaszmir_ar_v4_folders";
  var DECORS = [
    { id: "5981 BS", name: "Kaszmir", short: "Kaszmir", hex: "#d5cbbd", edge: "#bcae9d" },
    { id: "K003 FP", name: "Dąb Craft Złoty", short: "Craft", hex: "#b88752", edge: "#8f6538" },
    { id: "K105 PW", name: "Dąb Surowy", short: "Surowy", hex: "#cbb79a", edge: "#a99274" },
    { id: "8685 BS", name: "Biały Mat", short: "Biały", hex: "#f2f0eb", edge: "#dad5ca" },
    { id: "U164 PE", name: "Szałwia Mat", short: "Szałwia", hex: "#8e9b8c", edge: "#6f7d6e" }
  ];

  var errEl = doc.getElementById("kmarErr");
  function showErr(msg) {
    if (!errEl) return;
    errEl.textContent = "Błąd: " + msg;
    errEl.classList.add("is-show");
  }
  win.addEventListener("error", function (e) { showErr(e && e.message ? e.message : "JS"); });

  function readFolders() {
    try {
      var raw = win.localStorage.getItem(STORAGE_KEY);
      var arr = raw ? JSON.parse(raw) : [];
      return Array.isArray(arr) ? arr : [];
    } catch (_) { return []; }
  }
  function writeFolders(arr) {
    try { win.localStorage.setItem(STORAGE_KEY, JSON.stringify(arr)); } catch (_) {}
  }

  var state = {
    role: "client", stage: "measure", kind: "kuchnia", led: "3000K", decorIdx: 0,
    lenCm: 300, heiCm: 260, depCm: 60, angleDeg: 90,
    points: [], elements: [], city: "Lubin", note: "",
    yaw: 0.3, zoom: 1, gyro: false, camStream: null, photoBg: null,
    folders: readFolders()
  };

  var vp = doc.getElementById("kmarVp");
  var video = doc.getElementById("kmarVideo");
  var canvas = doc.getElementById("kmarCanvas");
  var mini = doc.getElementById("kmarMini");
  var ctx = canvas.getContext("2d");
  var mctx = mini.getContext("2d");
  var banner = doc.getElementById("kmarBanner");
  var readout = doc.getElementById("kmarReadout");

  function factor() { return state.role === "pro" ? 10 : 1; }
  function unit() { return state.role === "pro" ? "mm" : "cm"; }

  function syncUI() {
    var f = factor(), u = unit();
    doc.getElementById("lblLen").textContent = "Długość ściany (" + u + ")";
    doc.getElementById("lblHei").textContent = "Wysokość monolitu (" + u + ")";
    doc.getElementById("inpLen").value = Math.round(state.lenCm * f);
    doc.getElementById("inpHei").value = Math.round(state.heiCm * f);
    doc.getElementById("inpDep").value = Math.round(state.depCm * f);
    doc.getElementById("inpAng").value = state.angleDeg;
    doc.getElementById("kmarRoleBtn").textContent = state.role === "pro" ? "STOLARZ PRO (mm)" : "KLIENT (cm)";
    doc.getElementById("kmarKindBtn").textContent = state.kind === "kuchnia" ? "Kuchnia" : "Szafa";
    doc.getElementById("kmarLedBtn").textContent = state.led === "3000K" ? "LED 3K" : "LED 4K";
    doc.getElementById("kmarDecorBtn").textContent = DECORS[state.decorIdx].short;
    var sb = doc.getElementById("kmarStageBtn");
    sb.textContent = state.stage === "measure" ? "X-Ray" : (state.stage === "xray" ? "Pełny 3D" : "Pomiar");
    sb.classList.toggle("is-on", state.stage !== "measure");
    if (state.stage === "measure") banner.textContent = "Pomiar (" + state.points.length + " pkt) — postaw min. 2 pkt lub kliknij X-Ray";
    else if (state.stage === "xray") banner.textContent = "X-Ray — " + (state.kind === "kuchnia" ? "Kuchnia" : "Szafa") + " " + state.lenCm + " cm";
    else banner.textContent = "3D · " + DECORS[state.decorIdx].name + " · COB LED " + state.led;
  }

  function closeSheets() {
    var list = doc.querySelectorAll(".kmar-sheet");
    for (var i = 0; i < list.length; i++) list[i].classList.remove("is-open");
  }

  function calcEst() {
    var base = Math.round(((state.lenCm / 100) * (state.kind === "kuchnia" ? 2900 : 1850)) / 50) * 50;
    return { low: Math.round((base * 0.95) / 50) * 50, high: Math.round((base * 1.1) / 50) * 50 };
  }

  function buildKmToken() {
    var dec = DECORS[state.decorIdx];
    var payload = JSON.stringify({ v: 40, typ: state.kind, w: state.lenCm * 10, h: state.heiCm * 10, d: state.depCm * 10, decor: dec.id, led: state.led, els: state.elements });
    var b64 = win.btoa(unescape(encodeURIComponent(payload))).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
    return "KM1|src=ar4|typ=" + state.kind + "|w=" + (state.lenCm * 10) + "|h=" + (state.heiCm * 10) + "|decor=" + dec.id.replace(/\s+/g, "_") + "|led=" + state.led + "\n#proj=" + b64;
  }

  function renderElements() {
    var box = doc.getElementById("elList");
    box.textContent = "";
    if (!state.elements.length) { box.textContent = "Brak dodanych przyłączy."; return; }
    state.elements.forEach(function (el, i) {
      var row = doc.createElement("div"); row.className = "kmar-item";
      var sp = doc.createElement("span"); sp.textContent = el.type + " · " + el.pos + "%";
      var btn = doc.createElement("button"); btn.type = "button"; btn.className = "kmar-btn"; btn.textContent = "Usuń";
      btn.addEventListener("click", function () { state.elements.splice(i, 1); renderElements(); });
      row.appendChild(sp); row.appendChild(btn); box.appendChild(row);
    });
  }

  function renderFolders() {
    var box = doc.getElementById("fldList");
    box.textContent = "";
    if (!state.folders.length) { box.textContent = "Brak zapisanych folderów."; return; }
    state.folders.forEach(function (f, i) {
      var row = doc.createElement("div"); row.className = "kmar-item";
      var sp = doc.createElement("span"); sp.textContent = f.name + " · " + f.lenCm + " cm";
      var btn = doc.createElement("button"); btn.type = "button"; btn.className = "kmar-btn"; btn.textContent = "Wczytaj";
      btn.addEventListener("click", function () {
        state.lenCm = f.lenCm || 300; state.heiCm = f.heiCm || 260; state.kind = f.kind || "kuchnia";
        state.points = Array.isArray(f.points) ? f.points.slice() : [];
        state.stage = state.points.length >= 2 ? "xray" : "measure";
        syncUI(); closeSheets();
      });
      row.appendChild(sp); row.appendChild(btn); box.appendChild(row);
    });
  }

  function openSheet(name) {
    closeSheets();
    var sh = doc.getElementById("sh-" + name);
    if (!sh) return;
    if (name === "elements") renderElements();
    if (name === "folders") renderFolders();
    if (name === "summary") {
      var est = calcEst();
      doc.getElementById("estBox").textContent = (state.kind === "kuchnia" ? "Kuchnia" : "Szafa") + " " + state.lenCm + "×" + state.heiCm + " cm · Widełki: " + est.low + " – " + est.high + " zł";
    }
    if (name === "export") doc.getElementById("tokenOut").value = buildKmToken();
    sh.classList.add("is-open");
  }

  function stopCam() {
    if (state.camStream) {
      var tr = state.camStream.getTracks();
      for (var i = 0; i < tr.length; i++) tr[i].stop();
      state.camStream = null;
    }
    video.classList.remove("is-active");
    var cb = doc.getElementById("kmarCamBtn");
    cb.classList.remove("is-live"); cb.textContent = "Kamera LIVE";
  }

  function toggleCam() {
    if (state.camStream) { stopCam(); return; }
    if (!win.isSecureContext || !navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      banner.textContent = "Kamera LIVE wymaga HTTPS — użyj „Zdjęcie” lub symulatora.";
      return;
    }
    navigator.mediaDevices.getUserMedia({ video: { facingMode: { ideal: "environment" } }, audio: false })
      .then(function (stream) {
        state.camStream = stream; video.srcObject = stream; video.play().catch(function () {});
        video.classList.add("is-active");
        var cb = doc.getElementById("kmarCamBtn");
        cb.classList.add("is-live"); cb.textContent = "Stop LIVE";
        banner.textContent = "Kamera LIVE aktywna";
      })
      .catch(function (err) {
        banner.textContent = "Brak kamery (" + (err && err.name ? err.name : "blokada") + ") — użyj „Zdjęcie”.";
      });
  }

  function resize() {
    var dpr = Math.min(win.devicePixelRatio || 1, 2);
    var w = vp.clientWidth || 360;
    var h = vp.clientHeight || 600;
    canvas.width = Math.round(w * dpr); canvas.height = Math.round(h * dpr);
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  }

  function draw() {
    var w = vp.clientWidth || 360, h = vp.clientHeight || 600;
    ctx.clearRect(0, 0, w, h);

    if (state.photoBg && !state.camStream) {
      var sc = Math.max(w / state.photoBg.width, h / state.photoBg.height);
      var dw = state.photoBg.width * sc, dh = state.photoBg.height * sc;
      ctx.drawImage(state.photoBg, (w - dw) / 2, (h - dh) / 2, dw, dh);
      ctx.fillStyle = "rgba(18,18,17,.35)"; ctx.fillRect(0, 0, w, h);
    }

    var floorY = h * 0.72;
    ctx.strokeStyle = "rgba(200,169,110,.22)"; ctx.lineWidth = 1;
    for (var i = -5; i <= 5; i++) {
      ctx.beginPath();
      ctx.moveTo(w * 0.5 + i * 28 * state.zoom + state.yaw * 100, floorY - 120);
      ctx.lineTo(w * 0.5 + i * 80 * state.zoom + state.yaw * 190, h);
      ctx.stroke();
    }

    ctx.strokeStyle = "rgba(232,207,157,.85)";
    ctx.beginPath(); ctx.arc(w * 0.5, floorY, 13, 0, Math.PI * 2);
    ctx.moveTo(w * 0.5 - 20, floorY); ctx.lineTo(w * 0.5 + 20, floorY); ctx.stroke();

    state.points.forEach(function (p, idx) {
      var px = w * 0.5 + (p.x * 100 + state.yaw * 120) * state.zoom;
      var py = floorY + (idx % 2 === 0 ? 0 : -12);
      ctx.fillStyle = "#e11d48"; ctx.beginPath(); ctx.arc(px, py, 6, 0, Math.PI * 2); ctx.fill();
      ctx.fillStyle = "#fff"; ctx.font = "bold 11px sans-serif"; ctx.fillText("P" + (idx + 1), px + 8, py + 4);
    });

    if (state.stage !== "measure") {
      var dec = DECORS[state.decorIdx];
      var bw = Math.min(w * 0.76, (state.lenCm / 300) * 240 * state.zoom);
      var bh = Math.min(h * 0.48, (state.heiCm / 260) * 210 * state.zoom);
      var x = (w - bw) * 0.5 + state.yaw * 40, y = floorY - bh;
      ctx.save();
      ctx.fillStyle = state.stage === "xray" ? "rgba(200,169,110,.16)" : dec.hex;
      ctx.strokeStyle = state.stage === "xray" ? "#ebd19a" : dec.edge;
      ctx.lineWidth = 2;
      ctx.fillRect(x, y, bw, bh); ctx.strokeRect(x, y, bw, bh);
      var cols = state.kind === "szafa" ? Math.max(2, Math.ceil(state.lenCm / 65)) : Math.max(2, Math.round(state.lenCm / 60));
      ctx.strokeStyle = state.stage === "xray" ? "rgba(232,207,157,.55)" : "rgba(23,23,22,.45)";
      for (var c = 1; c < cols; c++) { var cx = x + (bw / cols) * c; ctx.beginPath(); ctx.moveTo(cx, y); ctx.lineTo(cx, y + bh); ctx.stroke(); }
      ctx.fillStyle = state.led === "3000K" ? "rgba(255,212,130,.85)" : "rgba(224,242,254,.85)";
      ctx.fillRect(x + 4, y + bh * 0.54, bw - 8, 5);
      state.elements.forEach(function (el) {
        ctx.fillStyle = "#ef4444"; ctx.beginPath(); ctx.arc(x + (el.pos / 100) * bw, y + bh * 0.72, 5, 0, Math.PI * 2); ctx.fill();
      });
      ctx.restore();
    }

    mctx.clearRect(0, 0, mini.width, mini.height);
    mctx.strokeStyle = "#c8a96e"; mctx.lineWidth = 2;
    mctx.strokeRect(16, 36, Math.min(180, (state.lenCm / 400) * 165), 48);
    mctx.fillStyle = "#f5f1eb"; mctx.font = "bold 16px sans-serif";
    mctx.fillText(Math.round(state.lenCm * factor()) + " " + unit(), 16, 118);

    var lbl = state.stage === "measure" ? "Pomiar" : (state.stage === "xray" ? "X-Ray" : "3D");
    readout.innerHTML = "<strong>" + (state.lenCm / 100).toFixed(2) + " m · " + lbl + "</strong><span>Punkty: " + state.points.length + " · Wys.: " + Math.round(state.heiCm * factor()) + " " + unit() + "</span>";
  }

  function bindEvents() {
    var drag = false, lx = 0;
    vp.addEventListener("pointerdown", function (e) { drag = true; lx = e.clientX; });
    win.addEventListener("pointermove", function (e) {
      if (!drag) return;
      state.yaw = Math.max(-0.9, Math.min(0.9, state.yaw + (e.clientX - lx) * 0.006));
      lx = e.clientX;
    });
    win.addEventListener("pointerup", function () { drag = false; });

    doc.getElementById("kmarRoleBtn").addEventListener("click", function () { state.role = state.role === "client" ? "pro" : "client"; syncUI(); });
    doc.getElementById("kmarCamBtn").addEventListener("click", toggleCam);
    doc.getElementById("kmarPhotoInp").addEventListener("change", function (e) {
      var f = e.target.files && e.target.files[0]; if (!f) return; stopCam();
      var img = new Image(); img.onload = function () { state.photoBg = img; banner.textContent = "Wczytano zdjęcie ściany"; };
      img.src = URL.createObjectURL(f);
    });
    doc.getElementById("kmarAddPtBtn").addEventListener("click", function () {
      state.points.push({ x: (state.points.length - 0.5) * 0.6, z: 0 });
      if (state.points.length >= 2 && state.stage === "measure") state.stage = "xray";
      syncUI();
    });
    doc.getElementById("kmarUndoBtn").addEventListener("click", function () { state.points.pop(); if (state.points.length < 2) state.stage = "measure"; syncUI(); });
    doc.getElementById("kmarStageBtn").addEventListener("click", function () { state.stage = state.stage === "measure" ? "xray" : (state.stage === "xray" ? "solid" : "measure"); syncUI(); });
    doc.getElementById("kmarKindBtn").addEventListener("click", function () { state.kind = state.kind === "kuchnia" ? "szafa" : "kuchnia"; syncUI(); });
    doc.getElementById("kmarLedBtn").addEventListener("click", function () { state.led = state.led === "3000K" ? "4000K" : "3000K"; syncUI(); });
    doc.getElementById("kmarDecorBtn").addEventListener("click", function () { state.decorIdx = (state.decorIdx + 1) % DECORS.length; syncUI(); });
    doc.getElementById("kmarGyroBtn").addEventListener("click", function () { state.gyro = !state.gyro; doc.getElementById("kmarGyroBtn").classList.toggle("is-on", state.gyro); });

    var opens = doc.querySelectorAll("[data-open]");
    for (var i = 0; i < opens.length; i++) (function (b) { b.addEventListener("click", function () { openSheet(b.getAttribute("data-open")); }); })(opens[i]);
    var closes = doc.querySelectorAll("[data-close]");
    for (var j = 0; j < closes.length; j++) closes[j].addEventListener("click", closeSheets);

    var nudges = doc.querySelectorAll("[data-nudge]");
    for (var k = 0; k < nudges.length; k++) (function (b) { b.addEventListener("click", function () { state.lenCm = Math.max(80, Math.min(800, state.lenCm + Number(b.getAttribute("data-nudge")))); syncUI(); }); })(nudges[k]);

    doc.getElementById("applyDimBtn").addEventListener("click", function () {
      var f = factor();
      state.lenCm = Math.max(80, Math.min(800, Math.round((Number(doc.getElementById("inpLen").value) || 300) / f)));
      state.heiCm = Math.max(190, Math.min(285, Math.round((Number(doc.getElementById("inpHei").value) || 260) / f)));
      state.depCm = Math.max(35, Math.min(80, Math.round((Number(doc.getElementById("inpDep").value) || 60) / f)));
      state.angleDeg = Number(doc.getElementById("inpAng").value) || 90;
      if (state.stage === "measure") state.stage = "xray";
      syncUI(); closeSheets();
    });

    doc.getElementById("addElBtn").addEventListener("click", function () {
      state.elements.push({ type: doc.getElementById("elType").value, pos: Math.max(0, Math.min(100, Number(doc.getElementById("elPos").value) || 50)) });
      renderElements();
    });

    doc.getElementById("fldSaveBtn").addEventListener("click", function () {
      var nm = (doc.getElementById("fldName").value || ("Pomiar " + (state.folders.length + 1))).trim();
      state.folders.unshift({ name: nm, lenCm: state.lenCm, heiCm: state.heiCm, kind: state.kind, points: state.points.slice() });
      writeFolders(state.folders); renderFolders();
    });
    doc.getElementById("fldNewBtn").addEventListener("click", function () { state.points = []; state.elements = []; state.stage = "measure"; syncUI(); closeSheets(); });
    doc.getElementById("fldExportJson").addEventListener("click", function () {
      var blob = new Blob([JSON.stringify(state.folders, null, 2)], { type: "application/json" });
      var url = URL.createObjectURL(blob); var a = doc.createElement("a"); a.href = url; a.download = "kaszmir-foldery.json"; a.click();
      setTimeout(function () { URL.revokeObjectURL(url); }, 1000);
    });
    doc.getElementById("fldImportJson").addEventListener("change", function (e) {
      var f = e.target.files && e.target.files[0]; if (!f) return;
      var r = new FileReader(); r.onload = function () {
        try { var d = JSON.parse(String(r.result || "[]")); if (Array.isArray(d)) { state.folders = d; writeFolders(d); renderFolders(); } } catch (_) {}
      }; r.readAsText(f);
    });

    doc.getElementById("waBtn").addEventListener("click", function () {
      var est = calcEst();
      var txt = "Kaszmir Meble — " + (state.kind === "kuchnia" ? "Kuchnia" : "Szafa") + " " + state.lenCm + "×" + state.heiCm + " cm (" + (doc.getElementById("cityInp").value || "Lubin") + "), widełki " + est.low + "-" + est.high + " zł. " + (doc.getElementById("noteTa").value || "");
      win.open("https://wa.me/48500310600?text=" + encodeURIComponent(txt), "_blank", "noopener,noreferrer");
    });
    doc.getElementById("mailBtn").addEventListener("click", function () {
      win.location.href = "mailto:info@kaszmir-meble.pl?bcc=montaz.glogow@gmail.com&subject=" + encodeURIComponent("Szkic Kaszmir Meble (" + state.lenCm + " cm)") + "&body=" + encodeURIComponent(buildKmToken());
    });
    doc.getElementById("copyTokenBtn").addEventListener("click", function () {
      var t = doc.getElementById("tokenOut").value;
      if (navigator.clipboard && navigator.clipboard.writeText) navigator.clipboard.writeText(t).catch(function () {});
    });
    doc.getElementById("csvBtn").addEventListener("click", function () {
      var csv = "\uFEFFtyp;dlugosc_mm;wysokosc_mm;glebokosc_mm;dekor;led\n" + state.kind + ";" + (state.lenCm * 10) + ";" + (state.heiCm * 10) + ";" + (state.depCm * 10) + ";" + DECORS[state.decorIdx].id + ";" + state.led + "\n";
      var blob = new Blob([csv], { type: "text/csv;charset=utf-8;" });
      var url = URL.createObjectURL(blob); var a = doc.createElement("a"); a.href = url; a.download = "kaszmir-pomiar.csv"; a.click();
      setTimeout(function () { URL.revokeObjectURL(url); }, 1000);
    });

    win.addEventListener("deviceorientation", function (e) {
      if (!state.gyro || typeof e.gamma !== "number") return;
      state.yaw = Math.max(-0.9, Math.min(0.9, (e.gamma / 45) * 0.7));
    });
    doc.addEventListener("visibilitychange", function () { if (doc.hidden) stopCam(); });
    win.addEventListener("pagehide", stopCam);
    win.addEventListener("resize", resize);
  }

  function loop() { draw(); win.requestAnimationFrame(loop); }

  try {
    resize(); syncUI(); bindEvents(); loop();
  } catch (e) { showErr(e && e.message ? e.message : "init"); }
})(window, document);
</script>
</body>
</html>
```