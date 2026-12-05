/* CHAURE TRADING INTELLIGENCE - frontend */
"use strict";

const S = {
  section: "dashboard",
  feed: { status: "DISCONNECTED", last_tick_seconds_ago: null, last_error: null },
  ticks: {},
  signals: [],
  strategies: [],
  watchlist: [],
  scanner: {},
  ws: null,
  wsRetry: 1,
  chart: null, candleSeries: null, volSeries: null,
  fastLine: null, slowLine: null,
  chartKey: null, chartTf: "5m",
  pushSub: null,
};

const SECTIONS = [
  ["dashboard", "Dashboard"], ["scanner", "Scanner"], ["chart", "Charts"],
  ["signals", "Signals"], ["strategy", "Strategies"], ["backtest", "Backtest"],
  ["paper", "Paper"], ["watchlist", "Watchlist"],
  ["notifications", "Alerts"], ["settings", "Settings"],
];

const TFS = ["1m", "3m", "5m", "15m", "30m", "1h", "1D"];

/* ---------- helpers ---------- */
function el(id) { return document.getElementById(id); }
function esc(s) {
  return String(s == null ? "" : s).replace(/[&<>"']/g, c => (
    { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]
  ));
}
function num(v, d) {
  return (v === null || v === undefined || isNaN(v)) ? "-" : Number(v).toFixed(d === undefined ? 2 : d);
}
function money(v) {
  return (v === null || v === undefined) ? "-" :
    "Rs " + Number(v).toLocaleString("en-IN", { maximumFractionDigits: 2 });
}
function timeIST(iso) {
  if (!iso) return "-";
  try { return new Date(iso).toLocaleTimeString("en-IN", { hour12: false }); }
  catch (e) { return "-"; }
}
function today() { return new Date().toISOString().slice(0, 10); }
function daysAgo(n) {
  const d = new Date(); d.setDate(d.getDate() - n);
  return d.toISOString().slice(0, 10);
}
async function api(path, opts) {
  const r = await fetch(path, opts);
  if (!r.ok) {
    let msg = r.status + " " + r.statusText;
    try { const j = await r.json(); if (j.detail) msg = typeof j.detail === "string" ? j.detail : JSON.stringify(j.detail); }
    catch (e) { }
    throw new Error(msg);
  }
  return r.json();
}
function postJSON(path, body) {
  return api(path, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
}

/* ---------- boot ---------- */
document.addEventListener("DOMContentLoaded", async () => {
  buildNav();
  show("dashboard");
  try { await loadStrategies(); } catch (e) { }
  try { await loadWatchlist(); } catch (e) { }
  connectWS();
  if ("serviceWorker" in navigator) {
    navigator.serviceWorker.register("/sw.js").catch(() => { });
  }
  render();
});

function buildNav() {
  const nav = el("nav");
  nav.innerHTML = "";
  SECTIONS.forEach(([id, label]) => {
    const b = document.createElement("button");
    b.textContent = label;
    b.dataset.section = id;
    b.onclick = () => show(id);
    nav.appendChild(b);
  });
}

function show(id) {
  S.section = id;
  document.querySelectorAll("#nav button").forEach(b => {
    b.classList.toggle("active", b.dataset.section === id);
  });
  render();
}

function render() {
  const map = {
    dashboard: viewDashboard, scanner: viewScanner, chart: viewChart,
    signals: viewSignals, strategy: viewStrategy, backtest: viewBacktest,
    paper: viewPaper, watchlist: viewWatchlist,
    notifications: viewAlerts, settings: viewSettings,
  };
  (map[S.section] || viewDashboard)();
}

/* ---------- websocket ---------- */
function connectWS() {
  const proto = location.protocol === "https:" ? "wss" : "ws";
  let ws;
  try { ws = new WebSocket(proto + "://" + location.host + "/ws/live"); }
  catch (e) { setTimeout(connectWS, 3000); return; }
  S.ws = ws;

  ws.onopen = () => { S.wsRetry = 1; };
  ws.onmessage = ev => {
    let m;
    try { m = JSON.parse(ev.data); } catch (e) { return; }
    if (m.type === "status") { S.feed = m.data; paintStatus(); }
    else if (m.type === "tick") onTick(m.data);
    else if (m.type === "signal") onSignal(m.data);
  };
  ws.onclose = () => {
    S.feed = { status: "DISCONNECTED", last_tick_seconds_ago: null, last_error: null };
    paintStatus();
    const wait = Math.min(S.wsRetry * 1000, 30000);
    S.wsRetry = Math.min(S.wsRetry * 2, 30);
    setTimeout(connectWS, wait);
  };
  ws.onerror = () => { try { ws.close(); } catch (e) { } };
}

function paintStatus() {
  const b = el("feed-status");
  if (!b) return;
  const st = (S.feed.status || "DISCONNECTED").toUpperCase();
  b.textContent = st;
  b.className = "status-badge status-" + st.toLowerCase();
  const d = el("feed-detail");
  if (d) {
    const age = S.feed.last_tick_seconds_ago;
    d.textContent = age === null || age === undefined
      ? "Abhi koi live tick nahi mila."
      : "Last tick " + age + "s pehle.";
  }
}

function onTick(t) {
  S.ticks[t.instrument_key] = { price: t.price, ts: t.ts };
  const node = el("px-" + cssKey(t.instrument_key));
  if (node) node.textContent = money(t.price);
  if (S.chartKey === t.instrument_key && S.candleSeries) updateChartTick(t.price);
}

function onSignal(sig) {
  S.signals.unshift(sig);
  if (S.signals.length > 200) S.signals.pop();
  S.scanner[sig.instrument_key + "|" + sig.strategy_id + "|" + sig.timeframe] = sig;
  if (S.section === "dashboard") paintSignals("dash-signals", S.signals.slice(0, 20));
  if (S.section === "scanner") paintScanner();
}

function cssKey(k) { return String(k).replace(/[^A-Za-z0-9]/g, "_"); }

/* ---------- shared renders ---------- */
function signalHTML(s) {
  const side = String(s.signal_type || "").toLowerCase();
  const tag = s.signal_kind === "CONFIRMED" ? "tag-confirmed" : "tag-intrabar";
  return '<div class="signal ' + side + '">' +
    '<span class="badge">' + esc(s.signal_type) + '</span>' +
    '<div class="meta"><div class="nm">' + esc(s.instrument_name || s.instrument_key) + '</div>' +
    '<div class="dt">' + esc(s.strategy_name || "") + ' &middot; ' + esc(s.timeframe) +
    ' &middot; F ' + num(s.fast_ma_value) + ' / S ' + num(s.slow_ma_value) +
    ' &middot; ' + timeIST(s.detected_at) + '</div></div>' +
    '<div><div class="px">' + money(s.price) + '</div>' +
    '<div style="text-align:right;margin-top:3px"><span class="' + tag + '">' +
    esc(s.signal_kind) + '</span></div></div></div>';
}

function paintSignals(targetId, list) {
  const box = el(targetId);
  if (!box) return;
  box.innerHTML = list.length
    ? list.map(signalHTML).join("")
    : '<p class="muted">Abhi koi signal nahi. Live feed connect hone par signals yahan aayenge.</p>';
}

/* ---------- dashboard ---------- */
function viewDashboard() {
  el("main").innerHTML =
    '<div class="banner banner-info">Data label: live tick aane par hi LIVE dikhega. ' +
    'Simulated ya purana data kabhi live nahi dikhaya jaata.</div>' +
    '<div class="card"><h2>Feed <span id="feed-detail" class="muted"></span></h2>' +
    '<div id="feed-extra" class="muted"></div></div>' +
    '<div class="card"><h2>Live Signals</h2><div id="dash-signals"></div></div>' +
    '<div class="card"><h2>Watchlist Prices</h2><div id="dash-prices"></div></div>';
  paintStatus();
  paintSignals("dash-signals", S.signals.slice(0, 20));
  paintPrices();
  const ex = el("feed-extra");
  if (ex && S.feed.last_error) ex.textContent = "Last error: " + S.feed.last_error;
}

function paintPrices() {
  const box = el("dash-prices");
  if (!box) return;
  if (!S.watchlist.length) {
    box.innerHTML = '<p class="muted">Watchlist khali hai. Watchlist tab se instrument add karein.</p>';
    return;
  }
  box.innerHTML = S.watchlist.map(i => {
    const t = S.ticks[i.instrument_key];
    return '<div class="list-item"><span>' +
      esc(i.trading_symbol || i.name || i.instrument_key) + '</span>' +
      '<span id="px-' + cssKey(i.instrument_key) + '" style="font-weight:600">' +
      (t ? money(t.price) : "-") + '</span></div>';
  }).join("");
}

/* ---------- scanner ---------- */
function viewScanner() {
  el("main").innerHTML =
    '<div class="card"><h2>Live Scanner</h2>' +
    '<div class="row">' +
    '<div class="fg"><label>Signal</label><select id="f-type" onchange="paintScanner()">' +
    '<option value="">All</option><option value="BUY">BUY</option>' +
    '<option value="SELL">SELL</option></select></div>' +
    '<div class="fg"><label>Timeframe</label><select id="f-tf" onchange="paintScanner()">' +
    '<option value="">All</option>' + TFS.map(t => '<option>' + t + '</option>').join("") +
    '</select></div>' +
    '<div class="fg"><label>Kind</label><select id="f-kind" onchange="paintScanner()">' +
    '<option value="">All</option><option value="INTRABAR">Intrabar</option>' +
    '<option value="CONFIRMED">Confirmed</option></select></div></div>' +
    '<div style="overflow-x:auto"><table class="tbl"><thead><tr>' +
    '<th>Instrument</th><th>Price</th><th>Signal</th><th>Kind</th>' +
    '<th>Strategy</th><th>TF</th><th>Fast</th><th>Slow</th><th>Time</th>' +
    '</tr></thead><tbody id="scan-body"></tbody></table></div></div>';
  paintScanner();
}

function paintScanner() {
  const body = el("scan-body");
  if (!body) return;
  const ft = el("f-type") ? el("f-type").value : "";
  const ftf = el("f-tf") ? el("f-tf").value : "";
  const fk = el("f-kind") ? el("f-kind").value : "";
  let rows = Object.values(S.scanner);
  if (ft) rows = rows.filter(r => r.signal_type === ft);
  if (ftf) rows = rows.filter(r => r.timeframe === ftf);
  if (fk) rows = rows.filter(r => r.signal_kind === fk);
  rows.sort((a, b) => String(b.detected_at).localeCompare(String(a.detected_at)));
  if (!rows.length) {
    body.innerHTML = '<tr><td colspan="9" class="muted" style="text-align:center;padding:18px">' +
      'Koi signal nahi mila.</td></tr>';
    return;
  }
  body.innerHTML = rows.map(r => {
    const live = S.ticks[r.instrument_key];
    const tag = r.signal_kind === "CONFIRMED" ? "tag-confirmed" : "tag-intrabar";
    return '<tr><td>' + esc(r.instrument_name || r.instrument_key) + '</td>' +
      '<td>' + money(live ? live.price : r.price) + '</td>' +
      '<td class="' + (r.signal_type === "BUY" ? "up" : "down") +
      '" style="font-weight:700">' + esc(r.signal_type) + '</td>' +
      '<td><span class="' + tag + '">' + esc(r.signal_kind) + '</span></td>' +
      '<td>' + esc(r.strategy_name || "") + '</td><td>' + esc(r.timeframe) + '</td>' +
      '<td>' + num(r.fast_ma_value) + '</td><td>' + num(r.slow_ma_value) + '</td>' +
      '<td>' + timeIST(r.detected_at) + '</td></tr>';
  }).join("");
}

/* ---------- signal history ---------- */
async function viewSignals() {
  el("main").innerHTML = '<div class="card"><h2>Signal History</h2>' +
    '<div class="row"><div class="fg"><label>Signal</label>' +
    '<select id="h-type" onchange="viewSignals()"><option value="">All</option>' +
    '<option value="BUY">BUY</option><option value="SELL">SELL</option></select></div>' +
    '<div class="fg"><label>Timeframe</label><select id="h-tf" onchange="viewSignals()">' +
    '<option value="">All</option>' + TFS.map(t => '<option>' + t + '</option>').join("") +
    '</select></div></div><div id="hist">Loading...</div></div>';
  try {
    const data = await api("/api/signals/?limit=200");
    paintSignals("hist", data);
  } catch (e) {
    el("hist").innerHTML = '<p class="down">' + esc(e.message) + '</p>';
  }
}

async function loadStrategies() {
  S.strategies = await api("/api/strategies/");
}

async function loadWatchlist() {
  const w = await api("/api/instruments/watchlist");
  S.watchlist = w.instruments || [];
}

/* ================= PART 3d ================= */
const TF_SEC = { "1m": 60, "3m": 180, "5m": 300, "15m": 900, "30m": 1800, "1h": 3600, "1D": 86400 };
const IST_SHIFT = 19800;

function parseTs(iso) {
  if (!iso) return null;
  let s = String(iso);
  if (!/[zZ]|[+-]\d\d:?\d\d$/.test(s)) s += "Z";
  const d = new Date(s);
  return isNaN(d.getTime()) ? null : d;
}
function timeIST(iso) {
  const d = parseTs(iso);
  if (!d) return "-";
  return d.toLocaleTimeString("en-IN", { hour12: false, timeZone: "Asia/Kolkata" });
}

/* ---------- signal history (filters working) ---------- */
async function viewSignals() {
  const pt = el("h-type") ? el("h-type").value : "";
  const ptf = el("h-tf") ? el("h-tf").value : "";
  el("main").innerHTML = '<div class="card"><h2>Signal History</h2>' +
    '<div class="row"><div class="fg"><label>Signal</label>' +
    '<select id="h-type" onchange="viewSignals()"><option value="">All</option>' +
    '<option value="BUY">BUY</option><option value="SELL">SELL</option></select></div>' +
    '<div class="fg"><label>Timeframe</label><select id="h-tf" onchange="viewSignals()">' +
    '<option value="">All</option>' + TFS.map(t => '<option>' + t + '</option>').join("") +
    '</select></div></div><div id="hist">Loading...</div></div>';
  el("h-type").value = pt;
  el("h-tf").value = ptf;
  let q = "/api/signals/?limit=200";
  if (pt) q += "&signal_type=" + pt;
  if (ptf) q += "&timeframe=" + ptf;
  try {
    paintSignals("hist", await api(q));
  } catch (e) {
    el("hist").innerHTML = '<p class="down">' + esc(e.message) + '</p>';
  }
}

/* ---------- indicators for chart overlay ---------- */
function maSeries(closes, period, kind) {
  const out = new Array(closes.length).fill(null);
  kind = String(kind || "EMA").toUpperCase();
  if (closes.length < period) return out;
  if (kind === "SMA") {
    for (let i = period - 1; i < closes.length; i++) {
      let s = 0;
      for (let j = i - period + 1; j <= i; j++) s += closes[j];
      out[i] = s / period;
    }
  } else if (kind === "WMA") {
    const den = period * (period + 1) / 2;
    for (let i = period - 1; i < closes.length; i++) {
      let s = 0;
      for (let j = 0; j < period; j++) s += closes[i - period + 1 + j] * (j + 1);
      out[i] = s / den;
    }
  } else {
    const k = 2 / (period + 1);
    let seed = 0;
    for (let i = 0; i < period; i++) seed += closes[i];
    out[period - 1] = seed / period;
    for (let i = period; i < closes.length; i++) out[i] = closes[i] * k + out[i - 1] * (1 - k);
  }
  return out;
}

function bucketOf(epoch, tf) {
  const t = epoch + IST_SHIFT;
  const dayStart = Math.floor(t / 86400) * 86400;
  if (tf === "1D") return dayStart;
  const start = dayStart + 33300;
  if (t < start) return start;
  const sec = TF_SEC[tf] || 60;
  return start + Math.floor((t - start) / sec) * sec;
}

/* ---------- charts ---------- */
function viewChart() {
  S.chart = null; S.candleSeries = null; S.candles = [];
  const iopts = S.watchlist.map(i =>
    '<option value="' + esc(i.instrument_key) + '"' +
    (i.instrument_key === S.chartKey ? " selected" : "") + '>' +
    esc(i.trading_symbol || i.name || i.instrument_key) + '</option>').join("");
  const sopts = S.strategies.map(s =>
    '<option value="' + s.id + '">' + esc(s.name) + '</option>').join("");
  el("main").innerHTML =
    '<div class="card"><div class="row">' +
    '<div class="fg"><label>Instrument</label><select id="c-inst">' +
    (iopts || '<option value="">Watchlist khali hai</option>') + '</select></div>' +
    '<div class="fg"><label>Timeframe</label><select id="c-tf">' +
    TFS.map(t => '<option' + (t === S.chartTf ? " selected" : "") + '>' + t + '</option>').join("") +
    '</select></div>' +
    '<div class="fg"><label>Strategy (MA lines)</label><select id="c-strat">' + sopts + '</select></div></div>' +
    '<div class="row"><button class="btn btn-primary" onclick="loadChart()">Load</button>' +
    '<button class="btn btn-ghost" onclick="chartFull()">Full screen</button></div>' +
    '<div id="c-msg" class="muted"></div></div>' +
    '<div id="chart-box"><div id="chart"></div></div>' +
    '<p class="muted" style="margin-top:8px">Candles = HISTORICAL. Aakhri candle tabhi LIVE update hoti hai jab feed se tick aaye. ' +
    'Marker: ? wala = INTRABAR (provisional), arrow = CONFIRMED.</p>';
}

function chartFull() {
  const b = el("chart-box");
  if (b && b.requestFullscreen) b.requestFullscreen().catch(() => { });
}

window.addEventListener("resize", () => {
  if (S.chart && el("chart")) S.chart.applyOptions({ width: el("chart").clientWidth, height: el("chart").clientHeight });
});
document.addEventListener("fullscreenchange", () => {
  setTimeout(() => {
    if (S.chart && el("chart")) S.chart.applyOptions({ width: el("chart").clientWidth, height: el("chart").clientHeight });
  }, 150);
});

async function loadChart() {
  const key = el("c-inst").value;
  const tf = el("c-tf").value;
  const msg = el("c-msg");
  if (!key) { msg.textContent = "Pehle Watchlist mein instrument add karein."; return; }
  if (typeof LightweightCharts === "undefined") {
    msg.innerHTML = '<span class="down">Chart library load nahi hui (internet check karein).</span>';
    return;
  }
  S.chartKey = key; S.chartTf = tf;
  S.chartStrat = Number(el("c-strat").value) || null;
  msg.textContent = "Historical candles load ho rahe hain...";
  let data;
  try {
    data = await api("/api/market/candles?instrument_key=" + encodeURIComponent(key) + "&timeframe=" + tf);
  } catch (e) {
    msg.innerHTML = '<span class="down">' + esc(e.message) + '</span>';
    return;
  }
  const box = el("chart");
  box.innerHTML = "";
  if (S.chart) { try { S.chart.remove(); } catch (e) { } }
  S.chart = LightweightCharts.createChart(box, {
    width: box.clientWidth, height: box.clientHeight,
    layout: { background: { color: "#161b22" }, textColor: "#e6edf3" },
    grid: { vertLines: { color: "#21262d" }, horzLines: { color: "#21262d" } },
    timeScale: { timeVisible: tf !== "1D", borderColor: "#30363d" },
    rightPriceScale: { borderColor: "#30363d" },
    crosshair: { mode: 0 },
  });
  S.candleSeries = S.chart.addCandlestickSeries({
    upColor: "#3fb950", downColor: "#f85149",
    borderUpColor: "#3fb950", borderDownColor: "#f85149",
    wickUpColor: "#3fb950", wickDownColor: "#f85149",
  });
  S.candleSeries.priceScale().applyOptions({ scaleMargins: { top: 0.08, bottom: 0.25 } });
  S.volSeries = S.chart.addHistogramSeries({ priceFormat: { type: "volume" }, priceScaleId: "vol" });
  S.chart.priceScale("vol").applyOptions({ scaleMargins: { top: 0.8, bottom: 0 } });
  S.fastLine = S.chart.addLineSeries({ color: "#58a6ff", lineWidth: 2, priceLineVisible: false });
  S.slowLine = S.chart.addLineSeries({ color: "#d29922", lineWidth: 2, priceLineVisible: false });

  S.candles = (data.candles || []).map(c => ({
    time: c.time + IST_SHIFT, open: c.open, high: c.high,
    low: c.low, close: c.close, volume: c.volume || 0,
  }));
  S.candleSeries.setData(S.candles.map(c => ({
    time: c.time, open: c.open, high: c.high, low: c.low, close: c.close })));
  S.volSeries.setData(S.candles.map(c => ({
    time: c.time, value: c.volume,
    color: c.close >= c.open ? "rgba(63,185,80,.4)" : "rgba(248,81,73,.4)" })));
  paintOverlay(false);
  paintMarkers();
  S.chart.timeScale().fitContent();
  msg.textContent = "HISTORICAL: " + S.candles.length + " candles. Live update tick aane par shuru hoga.";
}

function chartStrategy() {
  return S.strategies.find(s => s.id === S.chartStrat) || S.strategies[0] || null;
}

function paintOverlay(lastOnly) {
  const st = chartStrategy();
  if (!st || !S.fastLine || !S.candles.length) return;
  const closes = S.candles.map(c => c.close);
  const f = maSeries(closes, st.fast_period, st.fast_indicator);
  const s = maSeries(closes, st.slow_period, st.slow_indicator);
  if (lastOnly) {
    const i = closes.length - 1;
    if (f[i] !== null) S.fastLine.update({ time: S.candles[i].time, value: f[i] });
    if (s[i] !== null) S.slowLine.update({ time: S.candles[i].time, value: s[i] });
    return;
  }
  const pts = (arr) => arr.map((v, i) => v === null ? null : { time: S.candles[i].time, value: v })
    .filter(x => x !== null);
  S.fastLine.setData(pts(f));
  S.slowLine.setData(pts(s));
}

function paintMarkers() {
  if (!S.candleSeries) return;
  const m = S.signals
    .filter(s => s.instrument_key === S.chartKey && s.timeframe === S.chartTf &&
      (!S.chartStrat || s.strategy_id === S.chartStrat))
    .map(s => {
      const buy = s.signal_type === "BUY";
      const conf = s.signal_kind === "CONFIRMED";
      const d = parseTs(s.detected_at);
      return {
        time: bucketOf(Math.floor((d ? d.getTime() : Date.now()) / 1000), S.chartTf),
        position: buy ? "belowBar" : "aboveBar",
        color: buy ? "#3fb950" : "#f85149",
        shape: conf ? (buy ? "arrowUp" : "arrowDown") : "circle",
        text: (buy ? "B" : "S") + (conf ? "" : "?"),
      };
    })
    .sort((a, b) => a.time - b.time);
  S.candleSeries.setMarkers(m);
}

function updateChartTick(price) {
  if (!S.candleSeries || !S.candles || !S.candles.length) return;
  const b = bucketOf(Math.floor(Date.now() / 1000), S.chartTf);
  let last = S.candles[S.candles.length - 1];
  if (b > last.time) {
    last = { time: b, open: price, high: price, low: price, close: price, volume: 0 };
    S.candles.push(last);
  } else if (b === last.time) {
    last.high = Math.max(last.high, price);
    last.low = Math.min(last.low, price);
    last.close = price;
  } else {
    return;
  }
  S.candleSeries.update({ time: last.time, open: last.open, high: last.high, low: last.low, close: last.close });
  paintOverlay(true);
}

/* ---------- strategy builder ---------- */
function viewStrategy() {
  const kinds = '<option>EMA</option><option>SMA</option><option>WMA</option>';
  el("main").innerHTML =
    '<div class="card"><h2>New Strategy</h2>' +
    '<div class="row"><div class="fg"><label>Name</label><input id="s-name" placeholder="EMA 9/21 Crossover"></div></div>' +
    '<div class="row">' +
    '<div class="fg"><label>Fast type</label><select id="s-ft">' + kinds + '</select></div>' +
    '<div class="fg"><label>Fast period</label><input id="s-fp" type="number" value="9" min="1" max="500"></div>' +
    '<div class="fg"><label>Slow type</label><select id="s-st">' + kinds + '</select></div>' +
    '<div class="fg"><label>Slow period</label><input id="s-sp" type="number" value="21" min="2" max="500"></div></div>' +
    '<label>Timeframes</label><div class="row" id="s-tfs" style="margin-top:6px">' +
    TFS.map(t => '<label style="display:flex;gap:5px;align-items:center;font-size:13px;color:var(--text)">' +
      '<input type="checkbox" style="width:auto" value="' + t + '" checked> ' + t + '</label>').join("") +
    '</div><button class="btn btn-primary" onclick="saveStrategy()">Save strategy</button>' +
    '<div id="s-msg" class="muted" style="margin-top:8px"></div></div>' +
    '<div class="card"><h2>Saved Strategies</h2><div id="s-list"></div></div>';
  paintStrategies();
}

function paintStrategies() {
  const box = el("s-list");
  if (!box) return;
  if (!S.strategies.length) { box.innerHTML = '<p class="muted">Koi strategy nahi.</p>'; return; }
  box.innerHTML = S.strategies.map(s =>
    '<div class="list-item"><div><div style="font-weight:600">' + esc(s.name) + '</div>' +
    '<div class="muted">' + esc(s.fast_indicator) + s.fast_period + ' / ' +
    esc(s.slow_indicator) + s.slow_period + ' &middot; ' + esc((s.timeframes || []).join(", ")) +
    '</div></div><div style="display:flex;gap:6px">' +
    '<button class="btn btn-sm ' + (s.enabled ? "btn-buy" : "btn-ghost") + '" onclick="toggleStrategy(' +
    s.id + ',' + (!s.enabled) + ')">' + (s.enabled ? "ON" : "OFF") + '</button>' +
    '<button class="btn btn-sm btn-sell" onclick="deleteStrategy(' + s.id + ')">Del</button></div></div>'
  ).join("");
}

async function saveStrategy() {
  const msg = el("s-msg");
  const name = el("s-name").value.trim();
  const fp = parseInt(el("s-fp").value, 10);
  const sp = parseInt(el("s-sp").value, 10);
  const tfs = [...document.querySelectorAll("#s-tfs input:checked")].map(i => i.value);
  if (!name) { msg.textContent = "Naam likhein."; return; }
  if (!(fp >= 1 && sp >= 2) || fp === sp) { msg.textContent = "Periods sahi daalein (fast aur slow alag hon)."; return; }
  if (!tfs.length) { msg.textContent = "Kam se kam ek timeframe chunein."; return; }
  try {
    await postJSON("/api/strategies/", {
      name: name, fast_indicator: el("s-ft").value, fast_period: fp,
      slow_indicator: el("s-st").value, slow_period: sp, timeframes: tfs, enabled: true,
    });
    await loadStrategies();
    msg.textContent = "Saved.";
    paintStrategies();
  } catch (e) { msg.innerHTML = '<span class="down">' + esc(e.message) + '</span>'; }
}

async function toggleStrategy(id, on) {
  try {
    await api("/api/strategies/" + id, {
      method: "PUT", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ enabled: on }),
    });
    await loadStrategies();
    paintStrategies();
  } catch (e) { alert(e.message); }
}

async function deleteStrategy(id) {
  if (!confirm("Is strategy ko delete karein?")) return;
  try {
    await api("/api/strategies/" + id, { method: "DELETE" });
    await loadStrategies();
    paintStrategies();
  } catch (e) { alert(e.message); }
}

/* ---------- backtest ---------- */
function sparkline(vals) {
  if (!vals || vals.length < 2) return "";
  const w = 320, h = 90;
  const mn = Math.min.apply(null, vals), mx = Math.max.apply(null, vals);
  const rng = (mx - mn) || 1;
  const pts = vals.map((v, i) =>
    (i / (vals.length - 1) * w).toFixed(1) + "," + (h - (v - mn) / rng * (h - 6) - 3).toFixed(1)).join(" ");
  return '<svg viewBox="0 0 ' + w + ' ' + h + '" style="width:100%;height:90px;background:var(--surface2);border-radius:6px">' +
    '<polyline fill="none" stroke="#58a6ff" stroke-width="2" points="' + pts + '"/></svg>';
}

function viewBacktest() {
  const kinds = '<option>EMA</option><option>SMA</option><option>WMA</option>';
  const iopts = S.watchlist.map(i => '<option value="' + esc(i.instrument_key) + '">' +
    esc(i.trading_symbol || i.name || i.instrument_key) + '</option>').join("");
  el("main").innerHTML =
    '<div class="card"><h2>Historical Backtest</h2>' +
    '<div class="row"><div class="fg"><label>Instrument</label><select id="b-inst">' +
    (iopts || '<option value="">Watchlist khali hai</option>') + '</select></div>' +
    '<div class="fg"><label>Timeframe</label><select id="b-tf">' +
    TFS.map(t => '<option' + (t === "15m" ? " selected" : "") + '>' + t + '</option>').join("") + '</select></div></div>' +
    '<div class="row"><div class="fg"><label>Fast</label><select id="b-ft">' + kinds + '</select></div>' +
    '<div class="fg"><label>Period</label><input id="b-fp" type="number" value="9"></div>' +
    '<div class="fg"><label>Slow</label><select id="b-st">' + kinds + '</select></div>' +
    '<div class="fg"><label>Period</label><input id="b-sp" type="number" value="21"></div></div>' +
    '<div class="row"><div class="fg"><label>From</label><input id="b-from" type="date" value="' + daysAgo(30) + '"></div>' +
    '<div class="fg"><label>To</label><input id="b-to" type="date" value="' + today() + '"></div></div>' +
    '<button class="btn btn-primary" onclick="runBacktest()">Run backtest</button>' +
    '<p class="muted" style="margin-top:8px">Candle-close testing hai. Intrabar (tick-level) execution ka replica nahi hai. ' +
    'P&amp;L 1 share ke hisaab se, costs aur slippage ke baad.</p></div>' +
    '<div class="card" id="b-out" style="display:none"></div>';
}

async function runBacktest() {
  const out = el("b-out");
  out.style.display = "block";
  const key = el("b-inst").value;
  if (!key) { out.innerHTML = '<p class="muted">Pehle Watchlist mein instrument add karein.</p>'; return; }
  out.innerHTML = "Running...";
  try {
    const d = await postJSON("/api/backtest/run", {
      instrument_key: key, timeframe: el("b-tf").value,
      fast_indicator: el("b-ft").value, fast_period: parseInt(el("b-fp").value, 10),
      slow_indicator: el("b-st").value, slow_period: parseInt(el("b-sp").value, 10),
      start_date: el("b-from").value, end_date: el("b-to").value,
    });
    const row = (k, v, cls) => '<tr><td>' + k + '</td><td style="text-align:right" class="' + (cls || "") + '">' + v + '</td></tr>';
    out.innerHTML = '<h2>Results <span class="status-badge status-connecting">' + esc(d.data_label) + '</span></h2>' +
      '<table class="tbl">' +
      row("Strategy", esc(d.strategy)) + row("Candles used", d.candles_used) +
      row("Trades", d.total_trades) + row("Win / Loss", d.win_trades + " / " + d.loss_trades) +
      row("Win rate", d.win_rate + "%") +
      row("Total P&L (1 share)", money(d.total_pnl), d.total_pnl >= 0 ? "up" : "down") +
      row("Max drawdown", d.max_drawdown_pct + "%") + row("Profit factor", d.profit_factor) +
      row("Avg win / loss", money(d.avg_profit) + " / " + money(d.avg_loss)) + '</table>' +
      '<div style="margin-top:10px">' + sparkline(d.equity_curve) + '</div>' +
      (d.note ? '<p class="muted" style="margin-top:8px">' + esc(d.note) + '</p>' : "");
  } catch (e) {
    out.innerHTML = '<p class="down">' + esc(e.message) + '</p>';
  }
}

/* ================= PART 3e ================= */

/* ---------- paper trading ---------- */
async function viewPaper() {
  const iopts = S.watchlist.map(i => '<option value="' + esc(i.instrument_key) + '">' +
    esc(i.trading_symbol || i.name || i.instrument_key) + '</option>').join("");
  el("main").innerHTML =
    '<div class="banner banner-info">PAPER: sab kuch virtual hai. Koi real broker order nahi jaata.</div>' +
    '<div class="card"><h2>Portfolio <span class="status-badge status-connecting">PAPER</span></h2>' +
    '<div id="p-pf">Loading...</div></div>' +
    '<div class="card"><h2>Virtual order</h2>' +
    '<div class="row"><div class="fg"><label>Instrument</label><select id="p-inst">' +
    (iopts || '<option value="">Watchlist khali hai</option>') + '</select></div>' +
    '<div class="fg"><label>Quantity</label><input id="p-qty" type="number" value="1" min="1"></div>' +
    '<div class="fg"><label>Manual price (optional)</label><input id="p-px" type="number" step="0.05" placeholder="Live tick use hoga"></div></div>' +
    '<div class="row"><button class="btn btn-buy" onclick="placePaper(\'BUY\')">Virtual BUY</button>' +
    '<button class="btn btn-sell" onclick="placePaper(\'SELL\')">Virtual SELL (close long)</button>' +
    '<button class="btn btn-ghost" onclick="viewPaper()">Refresh</button></div>' +
    '<div id="p-msg" class="muted"></div>' +
    '<p class="muted" style="margin-top:6px">Price khali chhodoge to sirf live tick ka price liya jayega. ' +
    'Manual price PAPER price hai, live nahi. Abhi sirf long (BUY phir SELL) support hai.</p></div>' +
    '<div class="card"><h2>Trade history</h2><div id="p-trades"></div></div>';
  try {
    const pf = await api("/api/paper/portfolio");
    const trades = await api("/api/paper/trades");
    paintPaper(pf, trades);
  } catch (e) {
    el("p-pf").innerHTML = '<p class="down">' + esc(e.message) + '</p>';
  }
}

function paintPaper(pf, trades) {
  const open = pf.open_positions || [];
  S.paperOpen = open;
  let unreal = 0, noTick = 0;
  const pos = open.map((p, idx) => {
    const t = S.ticks[p.instrument_key];
    let u = "-";
    if (t) {
      const v = (t.price - p.entry_price) * p.quantity;
      unreal += v;
      u = '<span class="' + (v >= 0 ? "up" : "down") + '">' + money(v) + '</span>';
    } else { noTick++; }
    return '<div class="list-item"><div><div style="font-weight:600">' + esc(p.instrument_name) + '</div>' +
      '<div class="muted">Qty ' + p.quantity + ' @ ' + money(p.entry_price) + ' &middot; Unrealized ' + u + '</div></div>' +
      '<button class="btn btn-sm btn-sell" onclick="closePaper(' + idx + ')">Close</button></div>';
  }).join("");
  const closed = trades.filter(t => t.status === "CLOSED");
  const realized = closed.reduce((a, t) => a + (t.realized_pnl || 0), 0);
  const wins = closed.filter(t => (t.realized_pnl || 0) > 0).length;
  el("p-pf").innerHTML =
    '<div class="kv"><div><div class="k">Virtual capital</div><div class="v">' + money(pf.virtual_capital) + '</div></div>' +
    '<div><div class="k">Cash</div><div class="v">' + money(pf.current_cash) + '</div></div>' +
    '<div><div class="k">Realized P&amp;L</div><div class="v ' + (realized >= 0 ? "up" : "down") + '">' + money(realized) + '</div></div>' +
    '<div><div class="k">Unrealized (live ticks)</div><div class="v">' + (open.length && noTick === open.length ? "-" : money(unreal)) + '</div></div>' +
    '<div><div class="k">Closed trades</div><div class="v">' + closed.length + '</div></div>' +
    '<div><div class="k">Win rate</div><div class="v">' + (closed.length ? (wins / closed.length * 100).toFixed(1) + "%" : "-") + '</div></div></div>' +
    '<h2 style="margin-top:14px">Open positions</h2>' +
    (pos || '<p class="muted">Koi open position nahi.</p>') +
    (noTick ? '<p class="muted">' + noTick + ' position ka live price nahi hai, isliye unrealized "-" hai.</p>' : "");
  el("p-trades").innerHTML = trades.length
    ? '<div style="overflow-x:auto"><table class="tbl"><thead><tr><th>Instrument</th><th>Qty</th><th>Entry</th><th>Exit</th><th>Net P&amp;L</th><th>Status</th></tr></thead><tbody>' +
      trades.slice(-50).reverse().map(t => '<tr><td>' + esc(t.instrument_name) + '</td><td>' + t.quantity + '</td><td>' +
        num(t.entry_price) + '</td><td>' + num(t.exit_price) + '</td><td class="' + ((t.realized_pnl || 0) >= 0 ? "up" : "down") + '">' +
        (t.realized_pnl === null || t.realized_pnl === undefined ? "-" : num(t.realized_pnl)) + '</td><td>' + esc(t.status) + '</td></tr>').join("") +
      '</tbody></table></div>'
    : '<p class="muted">Abhi koi trade nahi.</p>';
}

async function placePaper(action) {
  const msg = el("p-msg");
  const key = el("p-inst").value;
  const qty = parseInt(el("p-qty").value, 10);
  const manual = parseFloat(el("p-px").value);
  if (!key) { msg.textContent = "Pehle Watchlist mein instrument add karein."; return; }
  if (!(qty >= 1)) { msg.textContent = "Quantity sahi daalein."; return; }
  const tick = S.ticks[key];
  const price = manual > 0 ? manual : (tick ? tick.price : 0);
  if (!(price > 0)) { msg.textContent = "Live tick nahi hai. Manual price daalein ya feed connect hone ka wait karein."; return; }
  const inst = S.watchlist.find(i => i.instrument_key === key) || {};
  try {
    const r = await postJSON("/api/paper/order", {
      action: action, instrument_key: key,
      instrument_name: inst.trading_symbol || inst.name || key,
      price: price, quantity: qty,
    });
    await viewPaper();
    el("p-msg").textContent = r.status + (r.realized_pnl !== undefined ? " | Net P&L " + money(r.realized_pnl) : "") +
      (manual > 0 ? " (manual PAPER price)" : " (live tick price)");
  } catch (e) { msg.innerHTML = '<span class="down">' + esc(e.message) + '</span>'; }
}

async function closePaper(idx) {
  const p = (S.paperOpen || [])[idx];
  if (!p) return;
  const t = S.ticks[p.instrument_key];
  let price = t ? t.price : parseFloat(prompt("Live price nahi hai. Manual exit price (PAPER):"));
  if (!(price > 0)) return;
  try {
    await postJSON("/api/paper/order", {
      action: "SELL", instrument_key: p.instrument_key,
      instrument_name: p.instrument_name, price: price, quantity: p.quantity,
    });
    viewPaper();
  } catch (e) { alert(e.message); }
}

/* ---------- watchlist ---------- */
let searchTimer = null;
function viewWatchlist() {
  el("main").innerHTML =
    '<div class="card"><h2>Instrument search</h2>' +
    '<input id="w-q" placeholder="RELIANCE, TCS, Nifty 50, Nifty Bank..." oninput="searchInstr()">' +
    '<p class="muted" style="margin-top:6px">Instrument list Upstox ki official master file se aati hai. Pehli search mein file download hone se kuch second lag sakte hain.</p>' +
    '<div id="w-res" style="margin-top:8px;max-height:320px;overflow-y:auto"></div></div>' +
    '<div class="card"><h2>My watchlist <span class="muted" id="w-count"></span></h2><div id="w-list"></div></div>';
  paintWatchlist();
}

function searchInstr() {
  clearTimeout(searchTimer);
  searchTimer = setTimeout(async () => {
    const q = el("w-q").value.trim();
    const box = el("w-res");
    if (q.length < 2) { box.innerHTML = ""; return; }
    box.innerHTML = '<p class="muted">Searching...</p>';
    try {
      S.found = await api("/api/instruments/search?q=" + encodeURIComponent(q));
      box.innerHTML = S.found.length ? S.found.map((r, i) =>
        '<div class="list-item"><div><div style="font-weight:600">' + esc(r.trading_symbol) + '</div>' +
        '<div class="muted">' + esc(r.name) + ' &middot; ' + esc(r.instrument_type) + ' &middot; ' + esc(r.instrument_key) + '</div></div>' +
        '<button class="btn btn-sm btn-primary" onclick="addWL(' + i + ')">Add</button></div>').join("")
        : '<p class="muted">Kuch nahi mila.</p>';
    } catch (e) { box.innerHTML = '<p class="down">' + esc(e.message) + '</p>'; }
  }, 350);
}

function paintWatchlist() {
  const box = el("w-list");
  if (!box) return;
  el("w-count").textContent = "(" + S.watchlist.length + ")";
  box.innerHTML = S.watchlist.length ? S.watchlist.map((i, idx) =>
    '<div class="list-item"><div><div style="font-weight:600">' + esc(i.trading_symbol || i.name) + '</div>' +
    '<div class="muted">' + esc(i.instrument_key) + '</div></div>' +
    '<button class="btn btn-sm btn-sell" onclick="removeWL(' + idx + ')">Remove</button></div>').join("")
    : '<p class="muted">Watchlist khali hai. Upar search karke add karein.</p>';
}

async function saveWL() {
  await postJSON("/api/instruments/watchlist", { instruments: S.watchlist });
}

async function addWL(i) {
  const r = (S.found || [])[i];
  if (!r || S.watchlist.find(x => x.instrument_key === r.instrument_key)) return;
  S.watchlist.push({
    instrument_key: r.instrument_key, trading_symbol: r.trading_symbol,
    name: r.name, instrument_type: r.instrument_type,
  });
  try { await saveWL(); paintWatchlist(); }
  catch (e) { S.watchlist.pop(); alert(e.message); }
}

async function removeWL(idx) {
  const removed = S.watchlist.splice(idx, 1);
  try { await saveWL(); paintWatchlist(); }
  catch (e) { S.watchlist.splice(idx, 0, removed[0]); alert(e.message); }
}

/* ---------- alerts / push ---------- */
function b64ToU8(b64) {
  const pad = "=".repeat((4 - b64.length % 4) % 4);
  const raw = atob((b64 + pad).replace(/-/g, "+").replace(/_/g, "/"));
  return Uint8Array.from(raw, c => c.charCodeAt(0));
}

async function viewAlerts() {
  const perm = ("Notification" in window) ? Notification.permission : "unsupported";
  el("main").innerHTML =
    '<div class="card"><h2>Android notifications</h2>' +
    '<p class="muted">Permission abhi: <b>' + esc(perm) + '</b></p>' +
    '<div class="row" style="margin-top:10px">' +
    '<button class="btn btn-primary" onclick="enablePush()">Enable push</button>' +
    '<button class="btn btn-ghost" onclick="testLocal()">Test notification</button>' +
    '<button class="btn btn-ghost" onclick="disablePush()">Disable</button></div>' +
    '<div id="n-msg" class="muted" style="margin-top:8px"></div></div>' +
    '<div class="card"><h2>Zaroori sachchai</h2>' +
    '<p class="muted">1) Push ke liye VAPID keys .env mein chahiye. 2) Notification sirf secure page par chalti hai: 127.0.0.1 ya HTTPS. ' +
    '3) Phone mein Termux band ya process kill hua to server signal bana hi nahi sakta, notification nahi aayegi. ' +
    '4) Chrome band hone par delivery Android ke battery rules par depend karti hai, guaranteed nahi. ' +
    'Isliye dashboard hamesha signals dikhata hai, notification sirf extra hai.</p></div>';
}

async function testLocal() {
  const m = el("n-msg");
  if (!("Notification" in window) || !("serviceWorker" in navigator)) { m.textContent = "Ye browser support nahi karta."; return; }
  const p = await Notification.requestPermission();
  if (p !== "granted") { m.textContent = "Permission nahi mili: " + p; return; }
  const reg = await navigator.serviceWorker.ready;
  await reg.showNotification("TEST - Chaure", { body: "Ye sirf test hai, market signal nahi.", icon: "/static/icons/icon-192.png" });
  m.textContent = "Test notification bhej di (local test, server push nahi).";
}

async function enablePush() {
  const m = el("n-msg");
  try {
    if (!("PushManager" in window) || !("serviceWorker" in navigator)) throw new Error("Push is browser mein support nahi hai.");
    const p = await Notification.requestPermission();
    if (p !== "granted") throw new Error("Permission nahi mili: " + p);
    const k = await api("/api/notify/vapid-public-key");
    if (!k.public_key) throw new Error("Server par VAPID key set nahi hai (.env mein FCM_VAPID_PUBLIC_KEY).");
    const reg = await navigator.serviceWorker.ready;
    const sub = await reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: b64ToU8(k.public_key) });
    await postJSON("/api/notify/subscribe", sub.toJSON());
    S.pushSub = sub;
    m.innerHTML = '<span class="up">Push enabled.</span>';
  } catch (e) { m.innerHTML = '<span class="down">' + esc(e.message) + '</span>'; }
}

async function disablePush() {
  const m = el("n-msg");
  try {
    const reg = await navigator.serviceWorker.ready;
    const sub = await reg.pushManager.getSubscription();
    if (sub) {
      await api("/api/notify/unsubscribe", {
        method: "DELETE", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ endpoint: sub.endpoint }),
      });
      await sub.unsubscribe();
    }
    m.textContent = "Push disabled.";
  } catch (e) { m.innerHTML = '<span class="down">' + esc(e.message) + '</span>'; }
}

/* ---------- settings ---------- */
async function viewSettings() {
  el("main").innerHTML =
    '<div class="card"><h2>Upstox login</h2><div id="auth-info" class="muted">Checking...</div>' +
    '<a href="/auth/login" class="btn btn-primary" style="display:inline-block;margin-top:10px;text-decoration:none">Connect Upstox</a>' +
    '<p class="muted" style="margin-top:8px">Upstox token roz subah ke baad expire hota hai, isliye har trading din dobara login karna padega.</p></div>' +
    '<div class="card"><h2>Feed health</h2><div id="feed-health" class="muted">Checking...</div></div>' +
    '<div class="card"><h2>Data labels</h2><p class="muted">LIVE = taza tick (5 sec ke andar). DELAYED = feed connected par tick purana. ' +
    'DISCONNECTED = feed band. HISTORICAL = chart/backtest candles. PAPER = virtual trade.</p></div>' +
    '<div class="card"><h2>About</h2><p class="muted">Chaure Trading Intelligence. Personal use. Real order kabhi nahi jaata.</p></div>';
  try {
    const a = await api("/auth/status");
    el("auth-info").innerHTML = a.authenticated
      ? '<span class="up">Connected</span> &middot; expires ' + esc(a.expires_at)
      : '<span class="down">Not connected</span>';
  } catch (e) { el("auth-info").textContent = e.message; }
  try {
    const h = await api("/health");
    const f = h.feed || {};
    el("feed-health").innerHTML = 'Status: <b>' + esc(f.status) + '</b><br>Last tick: ' +
      (f.last_tick_seconds_ago === null || f.last_tick_seconds_ago === undefined ? "koi tick nahi" : f.last_tick_seconds_ago + "s pehle") +
      '<br>Subscribed: ' + (f.subscribed_instruments || []).length +
      (f.last_error ? '<br><span class="down">Error: ' + esc(f.last_error) + '</span>' : "");
  } catch (e) { el("feed-health").textContent = e.message; }
}
