<!doctype html>
<html lang="pl">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no, viewport-fit=cover">
  <title>Kaszmir AR Planer v4.1 — Kaszmir Meble</title>
  <style>
    .kmar-root,.kmar-root *,.kmar-root *::before,.kmar-root *::after{box-sizing:border-box;min-width:0}
    html,body{margin:0;padding:0;background:#121211}
    .kmar-root{--bg:#121211;--panel:#1b1a18;--panel2:#252320;--ink:#f5f1eb;--muted:#c4bcb0;--line:rgba(200,169,110,.36);--gold:#c8a96e;--gold-hi:#ebd19a;--wa:#047857;position:relative;width:100%;height:100dvh;min-height:560px;overflow:hidden;overflow-x:clip;background:var(--bg);color:var(--ink);font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,Inter,Arial,sans-serif;user-select:none;-webkit-user-select:none}
    .kmar-vp{position:absolute;inset:0;width:100%;height:100%;touch-action:none;background:radial-gradient(circle at 50% 35%,#2b2925 0%,#121211 78%)}
    .kmar-video,.kmar-canvas{position:absolute;inset:0;width:100%;height:100%;display:block}
    .kmar-video{object-fit:cover;opacity:0;pointer-events:none}
    .kmar-video.is-active{opacity:1}
    .kmar-canvas{pointer-events:none}

    .kmar-err{position:fixed;top:0;left:0;right:0;z-index:99;background:#991b1b;color:#fff;font-size:12px;padding:8px 12px;display:none}
    .kmar-err.is-show{display:block}

    .kmar-head{position:absolute;top:max(8px,env(safe-area-inset-top));left:8px;right:8px;z-index:20;display:flex;flex-direction:column;gap:6px;pointer-events:none}
    .kmar-top{display:flex;gap:6px;align-items:center;justify-content:space-between;flex-wrap:wrap;pointer-events:none}
    .kmar-grp{display:flex;gap:6px;align-items:center;pointer-events:auto;flex-wrap:wrap}
    .kmar-btn{appearance:none;min-height:44px;padding:0 11px;border-radius:11px;border:1px solid var(--line);background:rgba(20,19,17,.92);color:var(--ink);font-size:12px;font-weight:700;cursor:pointer;display:inline-flex;align-items:center;justify-content:center;gap:5px;white-space:nowrap}
    .kmar-btn.is-on{background:var(--gold);color:#141311;border-color:var(--gold-hi)}
    .kmar-btn.is-live{background:#14532d;color:#ecfdf5;border-color:#4ade80}
    .kmar-btn.is-danger{border-color:rgba(239,68,68,.55);color:#fecaca}
    .kmar-file{position:relative;overflow:hidden}
    .kmar-file input{position:absolute;inset:0;opacity:0;cursor:pointer}

    .kmar-banner{align-self:center;max-width:min(94vw,560px);padding:6px 14px;border-radius:999px;background:rgba(18,18,17,.9);border:1px solid var(--line);color:var(--gold-hi);font-size:12px;font-weight:700;text-align:center;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;pointer-events:none}

    .kmar-rail{position:absolute;right:8px;top:52%;transform:translateY(-50%);z-index:20;display:flex;flex-direction:column;gap:5px}
    .kmar-rail .kmar-btn{min-width:56px;min-height:44px;padding:0 6px;font-size:11px;flex-direction:column;gap:1px}

    .kmar-hud{position:absolute;left:8px;right:72px;bottom:calc(max(8px,env(safe-area-inset-bottom)) + 58px);z-index:18;display:flex;gap:8px;align-items:flex-end;pointer-events:none}
    .kmar-mini{width:106px;height:74px;flex:0 0 106px;border-radius:10px;background:rgba(20,19,17,.92);border:1px solid var(--line)}
    .kmar-readout{padding:7px 10px;border-radius:10px;background:rgba(20,19,17,.92);border:1px solid var(--line);font-size:11.5px;line-height:1.35}
    .kmar-readout strong{color:var(--gold-hi);display:block;font-size:12.5px}

    .kmar-dock{position:absolute;left:8px;right:8px;bottom:max(8px,env(safe-area-inset-bottom));z-index:20;display:grid;grid-template-columns:repeat(5,1fr);gap:5px}
    .kmar-dock .kmar-btn{min-height:48px;padding:0 4px;font-size:11.5px}

    .kmar-sheet{position:absolute;left:0;right:0;bottom:0;z-index:35;max-height:80dvh;overflow:auto;background:var(--panel);border-top:2px solid var(--gold);border-radius:18px 18px 0 0;padding:14px 14px calc(24px + env(safe-area-inset-bottom));display:none}
    .kmar-sheet.is-open{display:block}
    .kmar-sh-head{display:flex;align-items:center;justify-content:space-between;gap:8px;margin-bottom:10px}
    .kmar-sh-title{margin:0;font-size:15px;font-weight:800;color:var(--gold-hi)}
    .kmar-grid2{display:grid;grid-template-columns:1fr 1fr;gap:8px}
    .kmar-field{display:flex;flex-direction:column;gap:4px;margin-bottom:8px}
    .kmar-field label{font-size:12px;color:var(--muted);font-weight:700}
    .kmar-input,.kmar-select,.kmar-ta{width:100%;min-height:48px;padding:10px 12px;border-radius:10px;border:1px solid var(--line);background:var(--panel2);color:var(--ink);font-size:16px;font-family:inherit}
    .kmar-ta{min-height:78px;resize:vertical}
    .kmar-row{display:flex;gap:8px;flex-wrap:wrap;margin-top:8px;align-items:center}
    .kmar-item{display:flex;align-items:center;justify-content:space-between;gap:8px;padding:8px 10px;border-radius:10px;background:var(--panel2);border:1px solid var(--line);margin-bottom:6px;font-size:13px;line-height:1.35}
    .kmar-item-acts{display:flex;gap:6px;flex-shrink:0}
    .kmar-wa{background:var(--wa);color:#fff;border-color:#34d399}
    .kmar-note{font-size:12px;color:var(--muted);margin-top:8px;line-height:1.45}
  </style>
</head>
<body>
<div id="kmarErr" class="kmar-err"></div>
<div id="kmarApp" class="kmar-root">
  <div id="kmarVp" class="kmar-vp">
    <video id="kmarVideo" class="kmar-video" autoplay muted playsinline></video>
    <canvas id="kmarCanvas" class="kmar-canvas"></canvas>
  </div>

  <div class="kmar-head">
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
    <div id="kmarBanner" class="kmar-banner">Pomiar → X-Ray → 3D · Stuknij ekran lub dodaj 2 punkty</div>
  </div>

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
      <strong id="kmarReadoutMain">3.00 m · Pomiar</strong>
      <span id="kmarReadoutSub">Punkty: 0 · Wys.: 260 cm</span>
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
      <div class="kmar-field"><label id="lblHei" for="inpHei">Wysokość zabudowy (cm)</label><input id="inpHei" class="kmar-input" type="number" inputmode="numeric" value="260"></div>
      <div class="kmar-field"><label id="lblDep" for="inpDep">Głębokość (cm)</label><input id="inpDep" class="kmar-input" type="number" inputmode="numeric" value="60"></div>
      <div class="kmar-field"><label for="inpAng">Kąt narożnika (°)</label><input id="inpAng" class="kmar-input" type="number" inputmode="decimal" value="90"></div>
    </div>
    <div class="kmar-row">
      <button type="button" id="nudgeMinusBtn" class="kmar-btn" data-nudge="-1">-10 cm</button>
      <button type="button" id="nudgePlusBtn" class="kmar-btn" data-nudge="1">+10 cm</button>
      <button type="button" id="applyDimBtn" class="kmar-btn is-on">Zastosuj w X-Ray</button>
    </div>
    <p class="kmar-note">Standard Kaszmir Meble: wysokość zabudowy do sufitu maks. 280 cm, skrzydła szaf maks. 65 cm (szczeliny 3 mm).</p>
  </section>

  <section id="sh-elements" class="kmar-sheet">
    <div class="kmar-sh-head"><h2 class="kmar-sh-title">Przyłącza i kolizje</h2><button type="button" class="kmar-btn" data-close>Zamknij</button></div>
    <div class="kmar-grid2">
      <div class="kmar-field"><label for="elType">Typ</label><select id="elType" class="kmar-select"><option>Woda / Odpływ</option><option>Siła 400V</option><option>Gniazdko 230V</option><option>Okno / Parapet</option><option>Grzejnik</option></select></div>
      <div class="kmar-field"><label for="elPos">Pozycja od lewej (0–100%)</label><input id="elPos" class="kmar-input" type="number" inputmode="numeric" min="0" max="100" value="45"></div>
    </div>
    <button type="button" id="addElBtn" class="kmar-btn is-on">Dodaj element</button>
    <div id="elList" style="margin-top:10px"></div>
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
    <div class="kmar-field"><label for="cityInp">Miejscowość (Lubin, Głogów, Legnica, Polkowice, Ścinawa, Chocianów, Nowa Sól, Zielona Góra, Wrocław)</label><input id="cityInp" class="kmar-input" value="Lubin"></div>
    <div class="kmar-field"><label for="noteTa">Uwagi</label><textarea id="noteTa" class="kmar-ta" placeholder="Np. zabudowa 280 cm, zmywarka 60 cm, okucia Blum, Tip-On"></textarea></div>
    <div class="kmar-row">
      <button type="button" id="waBtn" class="kmar-btn kmar-wa">WhatsApp (500 310 600)</button>
      <button type="button" id="mailBtn" class="kmar-btn">E-mail (info@kaszmir-meble.pl)</button>
    </div>
    <p class="kmar-note">Wycena wstępna 0 zł. Pomiar laserowy Hilti PR 30-HVS z walizką 180 wzorników: 200 zł (100% odliczane przy umowie). Bazowe dekory do 2 tygodni.</p>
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
    { id: "5981 BS", name: "Kaszmir Mat", short: "Kaszmir", hex: "#d5cbbd", edge: "#bcae9d" },
    { id: "K003 PW", name: "Dąb Craft Złoty", short: "Craft", hex: "#b88752", edge: "#8f6538" },
    { id: "K105 PW", name: "Dąb Surowy", short: "Surowy", hex: "#cbb79a", edge: "#a99274" },
    { id: "8685 BS", name: "Biały Mat", short: "Biały", hex: "#f2f0eb", edge: "#dad5ca" },
    { id: "K521 SU", name: "Szałwia Mat", short: "Szałwia", hex: "#8e9b8c", edge: "#6f7d6e" },
    { id: "U164 PE", name: "Antracyt Mat", short: "Antracyt", hex: "#4a4d50", edge: "#34373a" }
  ];

  function lt(a, b) { return Math.sign(a - b) === -1; }
  function lte(a, b) { return Math.sign(a - b) !== 1; }
  function gt(a, b) { return Math.sign(a - b) === 1; }
  function gte(a, b) { return Math.sign(a - b) !== -1; }
  function clamp(val, min, max) { return Math.max(min, Math.min(max, val)); }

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
    role: "client",
    stage: "measure",
    kind: "kuchnia",
    led: "3000K",
    decorIdx: 0,
    lenMm: 3000,
    heiMm: 2600,
    depMm: 600,
    angleDeg: 90,
    points: [],
    elements: [],
    city: "Lubin",
    note: "",
    yaw: 0.28,
    zoom: 1,
    gyro: false,
    camStream: null,
    photoBg: null,
    photoUrl: "",
    folders: readFolders()
  };

  var vp = doc.getElementById("kmarVp");
  var video = doc.getElementById("kmarVideo");
  var canvas = doc.getElementById("kmarCanvas");
  var mini = doc.getElementById("kmarMini");
  var ctx = canvas.getContext("2d");
  var mctx = mini.getContext("2d");
  var banner = doc.getElementById("kmarBanner");
  var readoutMain = doc.getElementById("kmarReadoutMain");
  var readoutSub = doc.getElementById("kmarReadoutSub");
  var rafId = 0;

  function isPro() { return state.role === "pro"; }
  function unit() { return isPro() ? "mm" : "cm"; }
  function dispVal(mm) { return isPro() ? Math.round(mm) : Math.round(mm / 10); }
  function inputToMm(val) { return isPro() ? Math.round(val) : Math.round(val * 10); }
  function fmtPln(v) { return Number(v).toLocaleString("pl-PL") + " zł"; }

  function requestDraw() {
    if (rafId) return;
    rafId = win.requestAnimationFrame(function () {
      rafId = 0;
      draw();
    });
  }

  function toBase64Url(str) {
    var bin = "";
    if (typeof win.TextEncoder !== "undefined") {
      var bytes = new win.TextEncoder().encode(str);
      for (var i = 0; lt(i, bytes.length); i += 1) {
        bin += String.fromCharCode(bytes[i]);
      }
    } else {
      bin = encodeURIComponent(str).replace(/%([0-9A-F]{2})/g, function (_, p1) {
        return String.fromCharCode(parseInt(p1, 16));
      });
    }
    return win.btoa(bin)
      .replace(/\+/g, "-")
      .replace(new RegExp("/", "g"), "_")
      .replace(/=+$/g, "");
  }

  function syncUI(customBanner) {
    var u = unit();
    doc.getElementById("lblLen").textContent = "Długość ściany (" + u + ")";
    doc.getElementById("lblHei").textContent = "Wysokość zabudowy (" + u + ")";
    doc.getElementById("lblDep").textContent = "Głębokość (" + u + ")";
    doc.getElementById("inpLen").value = dispVal(state.lenMm);
    doc.getElementById("inpHei").value = dispVal(state.heiMm);
    doc.getElementById("inpDep").value = dispVal(state.depMm);
    doc.getElementById("inpAng").value = state.angleDeg;
    doc.getElementById("nudgeMinusBtn").textContent = isPro() ? "-10 mm" : "-10 cm";
    doc.getElementById("nudgePlusBtn").textContent = isPro() ? "+10 mm" : "+10 cm";

    doc.getElementById("kmarRoleBtn").textContent = isPro() ? "STOLARZ PRO (mm)" : "KLIENT (cm)";
    doc.getElementById("kmarKindBtn").textContent = state.kind === "kuchnia" ? "Kuchnia" : "Szafa";
    doc.getElementById("kmarLedBtn").textContent = state.led === "3000K" ? "LED 3K" : "LED 4K";
    doc.getElementById("kmarDecorBtn").textContent = DECORS[state.decorIdx].short;

    var sb = doc.getElementById("kmarStageBtn");
    sb.textContent = state.stage === "measure" ? "X-Ray" : (state.stage === "xray" ? "Pełny 3D" : "Pomiar");
    sb.classList.toggle("is-on", state.stage !== "measure");

    if (customBanner) {
      banner.textContent = customBanner;
    } else if (state.stage === "measure") {
      banner.textContent = "Pomiar (" + state.points.length + " pkt) — stuknij ekran lub kliknij X-Ray";
    } else if (state.stage === "xray") {
      banner.textContent = "X-Ray · " + (state.kind === "kuchnia" ? "Kuchnia" : "Szafa") + " " + dispVal(state.lenMm) + " " + u;
    } else {
      banner.textContent = "3D · " + DECORS[state.decorIdx].name + " (" + DECORS[state.decorIdx].id + ") · COB LED " + state.led;
    }

    var lbl = state.stage === "measure" ? "Pomiar" : (state.stage === "xray" ? "X-Ray" : "3D");
    readoutMain.textContent = (state.lenMm / 1000).toFixed(2) + " m · " + lbl;
    readoutSub.textContent = "Punkty: " + state.points.length + " · Wys.: " + dispVal(state.heiMm) + " " + u;
    requestDraw();
  }

  function closeSheets() {
    var list = doc.querySelectorAll(".kmar-sheet");
    for (var i = 0; lt(i, list.length); i += 1) {
      list[i].classList.remove("is-open");
    }
  }

  function calcEst() {
    var lenM = state.lenMm / 1000;
    var rate = state.kind === "kuchnia" ? 2900 : 1850;
    var base = Math.round((lenM * rate) / 50) * 50;
    return {
      low: Math.round((base * 0.95) / 50) * 50,
      high: Math.round((base * 1.1) / 50) * 50
    };
  }

  function buildKmToken() {
    var dec = DECORS[state.decorIdx];
    var payload = JSON.stringify({
      v: 41,
      typ: state.kind,
      w: state.lenMm,
      h: state.heiMm,
      d: state.depMm,
      ang: state.angleDeg,
      decor: dec.id,
      led: state.led,
      city: state.city,
      els: state.elements
    });
    var b64 = toBase64Url(payload);
    return "KM1|src=ar4|typ=" + state.kind +
      "|w=" + state.lenMm +
      "|h=" + state.heiMm +
      "|d=" + state.depMm +
      "|decor=" + dec.id.replace(/\s+/g, "_") +
      "|led=" + state.led +
      "\n#proj=" + b64;
  }

  function shortElLabel(type) {
    if (type.indexOf("Woda") === 0) return "Woda";
    if (type.indexOf("Siła") === 0) return "400V";
    if (type.indexOf("Gniazdko") === 0) return "230V";
    if (type.indexOf("Okno") === 0) return "Okno";
    return "Grzej.";
  }

  function renderElements() {
    var box = doc.getElementById("elList");
    box.textContent = "";
    if (!state.elements.length) {
      box.textContent = "Brak dodanych przyłączy.";
      return;
    }
    state.elements.forEach(function (el, idx) {
      var row = doc.createElement("div");
      row.className = "kmar-item";
      var sp = doc.createElement("span");
      sp.textContent = el.type + " · " + el.pos + "%";
      var btn = doc.createElement("button");
      btn.type = "button";
      btn.className = "kmar-btn is-danger";
      btn.textContent = "Usuń";
      btn.addEventListener("click", function () {
        state.elements.splice(idx, 1);
        renderElements();
        requestDraw();
      });
      row.appendChild(sp);
      row.appendChild(btn);
      box.appendChild(row);
    });
  }

  function renderFolders() {
    var box = doc.getElementById("fldList");
    box.textContent = "";
    if (!state.folders.length) {
      box.textContent = "Brak zapisanych folderów.";
      return;
    }
    state.folders.forEach(function (f, idx) {
      var row = doc.createElement("div");
      row.className = "kmar-item";
      var fLenMm = typeof f.lenMm === "number" ? f.lenMm : ((f.lenCm || 300) * 10);
      var fHeiMm = typeof f.heiMm === "number" ? f.heiMm : ((f.heiCm || 260) * 10);
      var sp = doc.createElement("span");
      sp.textContent = f.name + " · " + Math.round(fLenMm / 10) + "×" + Math.round(fHeiMm / 10) + " cm";

      var acts = doc.createElement("div");
      acts.className = "kmar-item-acts";

      var loadBtn = doc.createElement("button");
      loadBtn.type = "button";
      loadBtn.className = "kmar-btn";
      loadBtn.textContent = "Wczytaj";
      loadBtn.addEventListener("click", function () {
        state.lenMm = clamp(fLenMm, 800, 8000);
        state.heiMm = clamp(fHeiMm, 1900, 2800);
        state.depMm = clamp(typeof f.depMm === "number" ? f.depMm : ((f.depCm || 60) * 10), 350, 800);
        state.angleDeg = clamp(typeof f.angleDeg === "number" ? f.angleDeg : 90, 45, 135);
        state.kind = f.kind === "szafa" ? "szafa" : "kuchnia";
        state.decorIdx = clamp(typeof f.decorIdx === "number" ? f.decorIdx : 0, 0, DECORS.length - 1);
        state.led = f.led === "4000K" ? "4000K" : "3000K";
        state.points = Array.isArray(f.points) ? f.points.slice() : [];
        state.elements = Array.isArray(f.elements) ? f.elements.slice() : [];
        state.city = typeof f.city === "string" && f.city ? f.city : "Lubin";
        state.note = typeof f.note === "string" ? f.note : "";
        doc.getElementById("cityInp").value = state.city;
        doc.getElementById("noteTa").value = state.note;
        state.stage = gte(state.points.length, 2) ? "xray" : "measure";
        syncUI("Wczytano: " + f.name);
        closeSheets();
      });

      var delBtn = doc.createElement("button");
      delBtn.type = "button";
      delBtn.className = "kmar-btn is-danger";
      delBtn.textContent = "Usuń";
      delBtn.addEventListener("click", function () {
        state.folders.splice(idx, 1);
        writeFolders(state.folders);
        renderFolders();
      });

      acts.appendChild(loadBtn);
      acts.appendChild(delBtn);
      row.appendChild(sp);
      row.appendChild(acts);
      box.appendChild(row);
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
      var kindLbl = state.kind === "kuchnia" ? "Kuchnia" : "Szafa";
      doc.getElementById("estBox").textContent =
        kindLbl + " " + Math.round(state.lenMm / 10) + "×" + Math.round(state.heiMm / 10) +
        " cm (" + DECORS[state.decorIdx].name + ") · Widełki: " + fmtPln(est.low) + " – " + fmtPln(est.high);
    }
    if (name === "export") {
      doc.getElementById("tokenOut").value = buildKmToken();
    }
    sh.classList.add("is-open");
  }

  function stopCam() {
    if (state.camStream) {
      var tr = state.camStream.getTracks();
      for (var i = 0; lt(i, tr.length); i += 1) {
        tr[i].stop();
      }
      state.camStream = null;
    }
    video.classList.remove("is-active");
    var cb = doc.getElementById("kmarCamBtn");
    cb.classList.remove("is-live");
    cb.textContent = "Kamera LIVE";
    requestDraw();
  }

  function toggleCam() {
    if (state.camStream) {
      stopCam();
      banner.textContent = "Kamera wyłączona";
      return;
    }
    if (!win.isSecureContext || !navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      banner.textContent = "Kamera LIVE wymaga HTTPS — użyj „Zdjęcie” lub symulatora.";
      return;
    }
    navigator.mediaDevices.getUserMedia({ video: { facingMode: { ideal: "environment" } }, audio: false })
      .then(function (stream) {
        state.camStream = stream;
        video.srcObject = stream;
        video.play().catch(function () {});
        video.classList.add("is-active");
        var cb = doc.getElementById("kmarCamBtn");
        cb.classList.add("is-live");
        cb.textContent = "Stop LIVE";
        banner.textContent = "Kamera LIVE aktywna";
        requestDraw();
      })
      .catch(function (err) {
        banner.textContent = "Brak kamery (" + (err && err.name ? err.name : "blokada") + ") — użyj „Zdjęcie”.";
      });
  }

  function recalcLenFromPoints() {
    if (lt(state.points.length, 2)) return;
    var minX = state.points[0].x;
    var maxX = state.points[0].x;
    for (var i = 1; lt(i, state.points.length); i += 1) {
      if (lt(state.points[i].x, minX)) minX = state.points[i].x;
      if (gt(state.points[i].x, maxX)) maxX = state.points[i].x;
    }
    var span = maxX - minX;
    if (gt(span, 0.15)) {
      state.lenMm = clamp(Math.round((span * 2400) / 10) * 10, 800, 8000);
    }
  }

  function addMeasurePoint(worldX) {
    state.points.push({ x: worldX, z: 0 });
    recalcLenFromPoints();
    if (gte(state.points.length, 2) && state.stage === "measure") {
      state.stage = "xray";
    }
    syncUI();
  }

  function resize() {
    var dpr = Math.min(win.devicePixelRatio || 1, 2);
    var w = vp.clientWidth || 360;
    var h = vp.clientHeight || 600;
    canvas.width = Math.round(w * dpr);
    canvas.height = Math.round(h * dpr);
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    requestDraw();
  }

  function drawCabinet(w, h, floorY) {
    var dec = DECORS[state.decorIdx];
    var isXray = state.stage === "xray";
    var bw = Math.min(w * 0.72, (state.lenMm / 3000) * 230 * state.zoom);
    var bh = Math.min(h * 0.5, (state.heiMm / 2600) * 215 * state.zoom);
    var x = (w - bw) * 0.5 + state.yaw * 36;
    var y = floorY - bh;

    var depthPx = (state.depMm / 3000) * 230 * state.zoom * 0.55;
    var sideDx = -state.yaw * depthPx;
    var sideDy = -Math.abs(state.yaw) * depthPx * 0.2;

    ctx.save();

    /* Widoczna ścianka boczna (efekt głębi 3D przy obrocie) */
    if (gt(Math.abs(sideDx), 2)) {
      var sx = gt(sideDx, 0) ? x + bw : x;
      ctx.beginPath();
      ctx.moveTo(sx, y);
      ctx.lineTo(sx + sideDx, y + sideDy);
      ctx.lineTo(sx + sideDx, y + bh + sideDy);
      ctx.lineTo(sx, y + bh);
      ctx.closePath();
      ctx.fillStyle = isXray ? "rgba(200,169,110,.09)" : dec.edge;
      ctx.fill();
      ctx.strokeStyle = isXray ? "rgba(235,209,154,.7)" : "rgba(20,19,17,.5)";
      ctx.lineWidth = 1.5;
      ctx.stroke();
    }

    var fillMain = isXray ? "rgba(200,169,110,.16)" : dec.hex;
    var strokeMain = isXray ? "#ebd19a" : dec.edge;
    var lineDiv = isXray ? "rgba(232,207,157,.55)" : "rgba(23,23,22,.42)";
    var ledColor = state.led === "3000K" ? "rgba(255,214,132,.92)" : "rgba(224,242,254,.92)";
    var toeH = bh * (100 / state.heiMm);

    if (state.kind === "kuchnia") {
      var lowerH = bh * (860 / state.heiMm);
      var worktopH = Math.max(4, bh * (38 / state.heiMm));
      var gapH = bh * (600 / state.heiMm);
      var upperH = Math.max(24, bh - lowerH - gapH);
      var lowerY = floorY - lowerH;
      var colsK = Math.max(2, Math.round(state.lenMm / 600));

      /* Szafki dolne */
      ctx.fillStyle = fillMain;
      ctx.strokeStyle = strokeMain;
      ctx.lineWidth = 2;
      ctx.fillRect(x, lowerY, bw, lowerH);
      ctx.strokeRect(x, lowerY, bw, lowerH);

      /* Cokół 10 cm */
      ctx.fillStyle = isXray ? "rgba(200,169,110,.08)" : "rgba(18,18,17,.45)";
      ctx.fillRect(x, floorY - toeH, bw, toeH);

      /* Blat laminowany 38 mm */
      ctx.fillStyle = isXray ? "rgba(235,209,154,.45)" : "#2f2c28";
      ctx.fillRect(x - 2, lowerY, bw + 4, worktopH);

      /* Szafki górne do sufitu */
      ctx.fillStyle = fillMain;
      ctx.fillRect(x, y, bw, upperH);
      ctx.strokeRect(x, y, bw, upperH);

      /* Podziały modułów */
      ctx.strokeStyle = lineDiv;
      ctx.lineWidth = 1.5;
      for (var c = 1; lt(c, colsK); c += 1) {
        var cx = x + (bw / colsK) * c;
        ctx.beginPath();
        ctx.moveTo(cx, lowerY + worktopH);
        ctx.lineTo(cx, floorY - toeH);
        ctx.moveTo(cx, y);
        ctx.lineTo(cx, y + upperH);
        ctx.stroke();
      }

      /* Taśma COB LED 24V pod szafkami górnymi */
      ctx.fillStyle = ledColor;
      ctx.fillRect(x + 3, y + upperH, bw - 6, 4);
      var grad = ctx.createLinearGradient(0, y + upperH, 0, y + upperH + gapH * 0.55);
      grad.addColorStop(0, state.led === "3000K" ? "rgba(255,214,132,.32)" : "rgba(224,242,254,.28)");
      grad.addColorStop(1, "rgba(0,0,0,0)");
      ctx.fillStyle = grad;
      ctx.fillRect(x + 3, y + upperH + 4, bw - 6, gapH * 0.55);
    } else {
      /* Szafa do sufitu: wyłącznie drzwi uchylne maks. 650 mm, bez pawlaczy */
      var colsS = Math.max(2, Math.ceil(state.lenMm / 650));
      ctx.fillStyle = fillMain;
      ctx.strokeStyle = strokeMain;
      ctx.lineWidth = 2;
      ctx.fillRect(x, y, bw, bh);
      ctx.strokeRect(x, y, bw, bh);

      ctx.fillStyle = isXray ? "rgba(200,169,110,.08)" : "rgba(18,18,17,.45)";
      ctx.fillRect(x, floorY - toeH, bw, toeH);

      ctx.strokeStyle = lineDiv;
      ctx.lineWidth = 1.5;
      for (var s = 1; lt(s, colsS); s += 1) {
        var sxLine = x + (bw / colsS) * s;
        ctx.beginPath();
        ctx.moveTo(sxLine, y);
        ctx.lineTo(sxLine, floorY - toeH);
        ctx.stroke();
      }

      /* Delikatna poświata LED przy suficie (bez pasa w połowie frontu) */
      ctx.fillStyle = ledColor;
      ctx.fillRect(x + 4, y + 2, bw - 8, 3);
    }

    /* Przyłącza i kolizje z podpisem */
    state.elements.forEach(function (el) {
      var ex = x + (el.pos / 100) * bw;
      var ey = y + bh * 0.72;
      ctx.fillStyle = "#ef4444";
      ctx.beginPath();
      ctx.arc(ex, ey, 6, 0, Math.PI * 2);
      ctx.fill();
      ctx.strokeStyle = "#fff";
      ctx.lineWidth = 1.5;
      ctx.stroke();
      ctx.fillStyle = "#fff";
      ctx.font = "bold 10px sans-serif";
      ctx.textAlign = "center";
      ctx.fillText(shortElLabel(el.type), ex, ey - 10);
    });

    /* Etykieta wymiarów nad zabudową */
    ctx.fillStyle = "#ebd19a";
    ctx.font = "bold 12px sans-serif";
    ctx.textAlign = "center";
    ctx.fillText(
      dispVal(state.lenMm) + " × " + dispVal(state.heiMm) + " " + unit(),
      x + bw * 0.5,
      y - 10
    );

    ctx.restore();
  }

  function draw() {
    var w = vp.clientWidth || 360;
    var h = vp.clientHeight || 600;
    ctx.clearRect(0, 0, w, h);

    if (state.photoBg && !state.camStream) {
      var sc = Math.max(w / state.photoBg.width, h / state.photoBg.height);
      var dw = state.photoBg.width * sc;
      var dh = state.photoBg.height * sc;
      ctx.drawImage(state.photoBg, (w - dw) / 2, (h - dh) / 2, dw, dh);
      ctx.fillStyle = "rgba(18,18,17,.35)";
      ctx.fillRect(0, 0, w, h);
    }

    var floorY = h * 0.72;
    ctx.strokeStyle = "rgba(200,169,110,.22)";
    ctx.lineWidth = 1;
    for (var i = -5; lte(i, 5); i += 1) {
      ctx.beginPath();
      ctx.moveTo(w * 0.5 + i * 28 * state.zoom + state.yaw * 100, floorY - 120);
      ctx.lineTo(w * 0.5 + i * 80 * state.zoom + state.yaw * 190, h);
      ctx.stroke();
    }

    ctx.strokeStyle = "rgba(232,207,157,.85)";
    ctx.beginPath();
    ctx.arc(w * 0.5, floorY, 13, 0, Math.PI * 2);
    ctx.moveTo(w * 0.5 - 20, floorY);
    ctx.lineTo(w * 0.5 + 20, floorY);
    ctx.stroke();

    /* Punkty pomiarowe i linia pomiaru */
    if (gte(state.points.length, 2)) {
      ctx.save();
      ctx.strokeStyle = "rgba(235,209,154,.85)";
      ctx.lineWidth = 2;
      ctx.setLineDash([6, 4]);
      ctx.beginPath();
      state.points.forEach(function (p, idx) {
        var px = w * 0.5 + (p.x * 100 + state.yaw * 120) * state.zoom;
        var py = floorY + (idx % 2 === 0 ? 0 : -10);
        if (idx === 0) ctx.moveTo(px, py);
        else ctx.lineTo(px, py);
      });
      ctx.stroke();
      ctx.restore();
    }

    state.points.forEach(function (p, idx) {
      var px = w * 0.5 + (p.x * 100 + state.yaw * 120) * state.zoom;
      var py = floorY + (idx % 2 === 0 ? 0 : -10);
      ctx.fillStyle = "#e11d48";
      ctx.beginPath();
      ctx.arc(px, py, 6, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillStyle = "#fff";
      ctx.font = "bold 11px sans-serif";
      ctx.fillText("P" + (idx + 1), px + 8, py + 4);
    });

    if (state.stage !== "measure") {
      drawCabinet(w, h, floorY);
    }

    /* Minimapa rzutu z góry */
    mctx.clearRect(0, 0, mini.width, mini.height);
    var mw = clamp((state.lenMm / 4500) * 168, 42, 180);
    var mh = clamp((state.depMm / 800) * 52, 24, 52);
    mctx.strokeStyle = "#c8a96e";
    mctx.lineWidth = 2;
    mctx.strokeRect(16, 30, mw, mh);
    mctx.fillStyle = "#f5f1eb";
    mctx.font = "bold 16px sans-serif";
    mctx.fillText(dispVal(state.lenMm) + " × " + dispVal(state.depMm) + " " + unit(), 16, 122);
  }

  function copyText(text, onDone) {
    function fallback() {
      var ta = doc.createElement("textarea");
      ta.value = text;
      ta.setAttribute("readonly", "");
      ta.style.position = "fixed";
      ta.style.left = "-9999px";
      doc.body.appendChild(ta);
      ta.select();
      try { doc.execCommand("copy"); } catch (_) {}
      doc.body.removeChild(ta);
      onDone();
    }
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(onDone).catch(fallback);
    } else {
      fallback();
    }
  }

  function bindEvents() {
    var drag = false;
    var moved = false;
    var startX = 0;
    var startY = 0;
    var lx = 0;

    vp.addEventListener("pointerdown", function (e) {
      drag = true;
      moved = false;
      startX = e.clientX;
      startY = e.clientY;
      lx = e.clientX;
    });
    win.addEventListener("pointermove", function (e) {
      if (!drag) return;
      if (gt(Math.hypot(e.clientX - startX, e.clientY - startY), 8)) {
        moved = true;
      }
      state.yaw = clamp(state.yaw + (e.clientX - lx) * 0.006, -0.85, 0.85);
      lx = e.clientX;
      requestDraw();
    });
    win.addEventListener("pointerup", function (e) {
      if (!drag) return;
      drag = false;
      if (!moved && state.stage === "measure") {
        var rect = vp.getBoundingClientRect();
        var relX = (e.clientX - rect.left) - (rect.width * 0.5);
        var worldX = (relX / (100 * state.zoom)) - state.yaw * 1.2;
        addMeasurePoint(worldX);
      }
    });

    doc.getElementById("kmarRoleBtn").addEventListener("click", function () {
      state.role = isPro() ? "client" : "pro";
      syncUI();
    });
    doc.getElementById("kmarCamBtn").addEventListener("click", toggleCam);
    doc.getElementById("kmarPhotoInp").addEventListener("change", function (e) {
      var f = e.target.files && e.target.files[0];
      if (!f) return;
      stopCam();
      if (state.photoUrl) {
        URL.revokeObjectURL(state.photoUrl);
        state.photoUrl = "";
      }
      var nextUrl = URL.createObjectURL(f);
      state.photoUrl = nextUrl;
      var img = new Image();
      img.onload = function () {
        state.photoBg = img;
        syncUI("Wczytano zdjęcie ściany");
      };
      img.src = nextUrl;
    });

    doc.getElementById("kmarAddPtBtn").addEventListener("click", function () {
      var nextX = -state.yaw * 1.2;
      if (state.points.length) {
        var prev = state.points[state.points.length - 1];
        if (lt(Math.abs(nextX - prev.x), 0.15)) {
          nextX = prev.x + 0.85;
        }
      }
      addMeasurePoint(nextX);
    });
    doc.getElementById("kmarUndoBtn").addEventListener("click", function () {
      state.points.pop();
      recalcLenFromPoints();
      if (lt(state.points.length, 2)) state.stage = "measure";
      syncUI();
    });

    doc.getElementById("kmarStageBtn").addEventListener("click", function () {
      state.stage = state.stage === "measure" ? "xray" : (state.stage === "xray" ? "solid" : "measure");
      syncUI();
    });
    doc.getElementById("kmarKindBtn").addEventListener("click", function () {
      state.kind = state.kind === "kuchnia" ? "szafa" : "kuchnia";
      syncUI();
    });
    doc.getElementById("kmarLedBtn").addEventListener("click", function () {
      state.led = state.led === "3000K" ? "4000K" : "3000K";
      syncUI();
    });
    doc.getElementById("kmarDecorBtn").addEventListener("click", function () {
      state.decorIdx = (state.decorIdx + 1) % DECORS.length;
      syncUI();
    });

    doc.getElementById("kmarGyroBtn").addEventListener("click", function () {
      var btn = doc.getElementById("kmarGyroBtn");
      if (state.gyro) {
        state.gyro = false;
        btn.classList.remove("is-on");
        banner.textContent = "Żyroskop wyłączony";
        return;
      }
      if (typeof win.DeviceOrientationEvent === "undefined") {
        banner.textContent = "Brak czujnika żyroskopu w tej przeglądarce";
        return;
      }
      if (typeof win.DeviceOrientationEvent.requestPermission === "function") {
        win.DeviceOrientationEvent.requestPermission()
          .then(function (res) {
            if (res === "granted") {
              state.gyro = true;
              btn.classList.add("is-on");
              banner.textContent = "Żyroskop aktywny";
            } else {
              banner.textContent = "Brak zgody na żyroskop";
            }
          })
          .catch(function () { banner.textContent = "Nie udało się uruchomić żyroskopu"; });
      } else {
        state.gyro = true;
        btn.classList.add("is-on");
        banner.textContent = "Żyroskop aktywny — przechyl telefon";
      }
    });

    var opens = doc.querySelectorAll("[data-open]");
    for (var i = 0; lt(i, opens.length); i += 1) {
      (function (b) {
        b.addEventListener("click", function () { openSheet(b.getAttribute("data-open")); });
      })(opens[i]);
    }
    var closes = doc.querySelectorAll("[data-close]");
    for (var j = 0; lt(j, closes.length); j += 1) {
      closes[j].addEventListener("click", closeSheets);
    }

    var nudges = doc.querySelectorAll("[data-nudge]");
    for (var k = 0; lt(k, nudges.length); k += 1) {
      (function (b) {
        b.addEventListener("click", function () {
          var dir = Number(b.getAttribute("data-nudge")) || 0;
          var stepMm = isPro() ? 10 : 100;
          state.lenMm = clamp(state.lenMm + dir * stepMm, 800, 8000);
          syncUI();
        });
      })(nudges[k]);
    }

    doc.getElementById("applyDimBtn").addEventListener("click", function () {
      state.lenMm = clamp(inputToMm(Number(doc.getElementById("inpLen").value) || dispVal(3000)), 800, 8000);
      state.heiMm = clamp(inputToMm(Number(doc.getElementById("inpHei").value) || dispVal(2600)), 1900, 2800);
      state.depMm = clamp(inputToMm(Number(doc.getElementById("inpDep").value) || dispVal(600)), 350, 800);
      state.angleDeg = clamp(Number(doc.getElementById("inpAng").value) || 90, 45, 135);
      if (state.stage === "measure") state.stage = "xray";
      syncUI();
      closeSheets();
    });

    doc.getElementById("addElBtn").addEventListener("click", function () {
      var pos = clamp(Number(doc.getElementById("elPos").value) || 50, 0, 100);
      state.elements.push({ type: doc.getElementById("elType").value, pos: pos });
      renderElements();
      requestDraw();
    });

    doc.getElementById("cityInp").addEventListener("input", function (e) { state.city = e.target.value; });
    doc.getElementById("noteTa").addEventListener("input", function (e) { state.note = e.target.value; });

    doc.getElementById("fldSaveBtn").addEventListener("click", function () {
      var nameInp = doc.getElementById("fldName");
      var nm = (nameInp.value || ("Pomiar " + (state.folders.length + 1))).trim();
      state.folders.unshift({
        name: nm,
        kind: state.kind,
        lenMm: state.lenMm,
        heiMm: state.heiMm,
        depMm: state.depMm,
        angleDeg: state.angleDeg,
        decorIdx: state.decorIdx,
        led: state.led,
        points: state.points.slice(),
        elements: state.elements.slice(),
        city: state.city,
        note: state.note
      });
      nameInp.value = "";
      writeFolders(state.folders);
      renderFolders();
      banner.textContent = "Zapisano folder: " + nm;
    });

    doc.getElementById("fldNewBtn").addEventListener("click", function () {
      state.points = [];
      state.elements = [];
      state.lenMm = 3000;
      state.heiMm = 2600;
      state.depMm = 600;
      state.angleDeg = 90;
      state.stage = "measure";
      syncUI("Nowy czysty projekt");
      closeSheets();
    });

    doc.getElementById("fldExportJson").addEventListener("click", function () {
      var blob = new Blob([JSON.stringify(state.folders, null, 2)], { type: "application/json" });
      var url = URL.createObjectURL(blob);
      var a = doc.createElement("a");
      a.href = url;
      a.download = "kaszmir-foldery.json";
      a.click();
      setTimeout(function () { URL.revokeObjectURL(url); }, 1000);
    });

    doc.getElementById("fldImportJson").addEventListener("change", function (e) {
      var f = e.target.files && e.target.files[0];
      if (!f) return;
      var r = new FileReader();
      r.onload = function () {
        try {
          var d = JSON.parse(String(r.result || "[]"));
          if (Array.isArray(d)) {
            state.folders = d;
            writeFolders(d);
            renderFolders();
            banner.textContent = "Zaimportowano foldery (" + d.length + ")";
          }
        } catch (_) {
          banner.textContent = "Nieprawidłowy plik JSON";
        }
      };
      r.readAsText(f);
    });

    doc.getElementById("waBtn").addEventListener("click", function () {
      var est = calcEst();
      var txt = "Kaszmir Meble — " + (state.kind === "kuchnia" ? "Kuchnia" : "Szafa") + " " +
        Math.round(state.lenMm / 10) + "×" + Math.round(state.heiMm / 10) + " cm, dekor " +
        DECORS[state.decorIdx].name + " (" + DECORS[state.decorIdx].id + "), " +
        (state.city || "Lubin") + ", widełki " + est.low + "–" + est.high + " zł. " +
        (state.note || "");
      var waBase = "https:" + "\u002F\u002Fwa.me/48500310600?text=";
      win.open(waBase + encodeURIComponent(txt), "_blank", "noopener,noreferrer");
    });

    doc.getElementById("mailBtn").addEventListener("click", function () {
      win.location.href = "mailto:info@kaszmir-meble.pl?bcc=montaz.glogow@gmail.com&subject=" +
        encodeURIComponent("Szkic Kaszmir Meble (" + Math.round(state.lenMm / 10) + " cm)") +
        "&body=" + encodeURIComponent(buildKmToken());
    });

    doc.getElementById("copyTokenBtn").addEventListener("click", function () {
      var btn = doc.getElementById("copyTokenBtn");
      var orig = btn.textContent;
      copyText(doc.getElementById("tokenOut").value, function () {
        btn.textContent = "Skopiowano!";
        banner.textContent = "Skopiowano KM1 + #proj= do schowka";
        setTimeout(function () { btn.textContent = orig; }, 1800);
      });
    });

    doc.getElementById("csvBtn").addEventListener("click", function () {
      var csv = "\uFEFFtyp;dlugosc_mm;wysokosc_mm;glebokosc_mm;kat_st;dekor;led;miasto\n" +
        state.kind + ";" + state.lenMm + ";" + state.heiMm + ";" + state.depMm + ";" +
        state.angleDeg + ";" + DECORS[state.decorIdx].id + ";" + state.led + ";" +
        (state.city || "Lubin") + "\n";
      var blob = new Blob([csv], { type: "text/csv;charset=utf-8;" });
      var url = URL.createObjectURL(blob);
      var a = doc.createElement("a");
      a.href = url;
      a.download = "kaszmir-pomiar.csv";
      a.click();
      setTimeout(function () { URL.revokeObjectURL(url); }, 1000);
    });

    win.addEventListener("deviceorientation", function (e) {
      if (!state.gyro || typeof e.gamma !== "number") return;
      state.yaw = clamp((e.gamma / 45) * 0.7, -0.85, 0.85);
      requestDraw();
    });
    doc.addEventListener("visibilitychange", function () { if (doc.hidden) stopCam(); });
    win.addEventListener("pagehide", stopCam);
    win.addEventListener("resize", resize);
  }

  try {
    resize();
    syncUI();
    bindEvents();
  } catch (e) {
    showErr(e && e.message ? e.message : "init");
  }
})(window, document);
</script>
</body>
</html>
