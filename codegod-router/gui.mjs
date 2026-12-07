// CodeGod Router control-plane GUI (AntiDev repo: codegod-router/gui.mjs).
// Installed to ~/.codegod-router/gui.mjs by scripts/install-codegod-router-gui.sh.
// Binds 127.0.0.1:4001 only; management API requires LOCAL_API_KEY from ~/.codegod-router/.env.
import http from "node:http";
import fs from "node:fs";
import path from "node:path";
import crypto from "node:crypto";

const APP = path.dirname(new URL(import.meta.url).pathname);
const ENV = path.join(APP, ".env");
const CONFIG = path.join(APP, "gui-config.json");
const PORT = Number(process.env.CODEGOD_GUI_PORT || 4001);
const HOST = "127.0.0.1";

function readEnv() {
  const out = {};
  if (!fs.existsSync(ENV)) return out;
  for (const line of fs.readFileSync(ENV, "utf8").split(/\r?\n/)) {
    const m = line.match(/^\s*([A-Za-z_][A-Za-z0-9_]*)=(.*)$/);
    if (m) out[m[1]] = m[2].replace(/^["']|["']$/g, "");
  }
  return out;
}
function readConfig() {
  try { return JSON.parse(fs.readFileSync(CONFIG, "utf8")); }
  catch { return {providers: [], settings: {}}; }
}
function saveConfig(c) {
  const tmp = CONFIG + ".tmp";
  fs.writeFileSync(tmp, JSON.stringify(c, null, 2), {mode: 0o600});
  fs.renameSync(tmp, CONFIG);
  try { fs.chmodSync(CONFIG, 0o600); } catch {}
}
function keyOK(req) {
  const expected = readEnv().LOCAL_API_KEY || "";
  const got = req.headers.authorization?.replace(/^Bearer\s+/i, "") ||
              req.headers["x-api-key"] || "";
  if (!expected || typeof got !== "string") return false;
  const a = Buffer.from(got), b = Buffer.from(expected);
  return a.length === b.length && crypto.timingSafeEqual(a, b);
}
function send(res, status, obj) {
  if (res.destroyed || res.headersSent) return;
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": "no-store",
    "X-Content-Type-Options": "nosniff",
    "Referrer-Policy": "no-referrer"
  });
  res.end(JSON.stringify(obj));
}
async function body(req) {
  let raw = "";
  for await (const c of req) {
    raw += c;
    if (raw.length > 100000) throw Error("Request too large");
  }
  return raw ? JSON.parse(raw) : {};
}
function safeProvider(p) {
  return {
    id:p.id, name:p.name, baseUrl:p.baseUrl, model:p.model,
    protocol:p.protocol, enabled:p.enabled, hasKey:!!p.key,
    keyHint:p.key ? "••••••••" + p.key.slice(-4) : "Not configured"
  };
}
function validHttpUrl(value) {
  try {
    const u = new URL(value);
    return ["https:","http:"].includes(u.protocol) && !u.username && !u.password;
  } catch { return false; }
}
function cleanText(s, max=160) {
  return String(s ?? "").trim().slice(0,max);
}

const html = String.raw`<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<meta name="theme-color" content="#080d18">
<title>CODEGOD | Gateway Operations</title>
<style>
:root{color-scheme:dark;--bg:#080d18;--side:#0b1220;--panel:#101a2b;--panel2:#131f33;--panel3:#182740;--line:#22334c;--text:#edf3ff;--muted:#8496b2;--blue:#6b9cff;--cyan:#5bd8e8;--green:#45d6a0;--amber:#f4bd67;--red:#ff7185;--shadow:0 16px 45px #0005}
*{box-sizing:border-box}html{scroll-behavior:smooth}body{margin:0;background:var(--bg);color:var(--text);font:14px Inter,ui-sans-serif,system-ui,-apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif}
button,input,select{font:inherit}button{cursor:pointer}a{color:inherit;text-decoration:none}
.shell{min-height:100vh;display:grid;grid-template-columns:252px minmax(0,1fr)}
.sidebar{position:sticky;top:0;height:100vh;background:linear-gradient(180deg,#0d1728,#0a111e);border-right:1px solid var(--line);padding:22px 15px;display:flex;flex-direction:column;z-index:8}
.logo{display:flex;align-items:center;gap:11px;padding:3px 9px 25px}
.logo-mark{width:36px;height:36px;border-radius:11px;background:linear-gradient(145deg,#6e9dff,#4667db);display:grid;place-items:center;font-weight:900;color:white;box-shadow:0 7px 24px #4775e955}
.logo-name{font-size:16px;font-weight:850;letter-spacing:.12em}.logo-name span{color:var(--blue)}.logo-sub{font-size:10px;color:var(--muted);letter-spacing:.16em;margin-top:3px}
.nav-label{font-size:10px;font-weight:800;letter-spacing:.16em;color:#627591;padding:15px 11px 8px}
.nav{display:grid;gap:5px}.nav button{width:100%;border:1px solid transparent;background:transparent;color:#9eacc2;text-align:left;padding:11px 12px;border-radius:9px;display:flex;align-items:center;gap:12px;font-weight:600}
.nav button:hover{background:#15233a;color:white}.nav button.active{background:linear-gradient(90deg,#1a3154,#172841);border-color:#29466f;color:#eaf2ff}
.ico{width:18px;text-align:center;font-size:15px;color:#91a9ce}
.side-bottom{margin-top:auto}.node-card{border:1px solid var(--line);background:#101b2d;border-radius:12px;padding:13px;margin:12px 2px}
.node-head{display:flex;justify-content:space-between;align-items:center;font-size:11px;font-weight:750}.dot{width:7px;height:7px;border-radius:50%;background:var(--green);display:inline-block;box-shadow:0 0 12px #45d6a0}
.node-meta{font-size:11px;color:var(--muted);margin-top:8px;line-height:1.7}
.main{min-width:0}.topbar{height:70px;border-bottom:1px solid var(--line);display:flex;align-items:center;justify-content:space-between;padding:0 30px;background:#0a1220d9;backdrop-filter:blur(18px);position:sticky;top:0;z-index:7}
.crumb{font-size:12px;color:var(--muted)}.crumb b{color:var(--text);font-weight:700}.top-actions{display:flex;align-items:center;gap:10px}
.env-chip,.live-chip{border:1px solid var(--line);border-radius:30px;padding:7px 11px;color:#aab9ce;font-size:11px;display:flex;align-items:center;gap:7px;background:#101a2a}
.avatar{width:32px;height:32px;border-radius:10px;background:#1d3150;color:#b9d0ff;display:grid;place-items:center;font-weight:800}
.content{max-width:1500px;padding:29px 30px 55px;margin:auto}
.page{display:none}.page.active{display:block}
.page-heading{display:flex;justify-content:space-between;align-items:flex-start;gap:18px;margin-bottom:22px}
.eyebrow{font-size:10px;color:var(--cyan);font-weight:800;letter-spacing:.19em;text-transform:uppercase;margin-bottom:8px}
h1{font-size:26px;letter-spacing:-.035em;margin:0;font-weight:780}h2{font-size:14px;margin:0;font-weight:750}h3{font-size:12px;margin:0;font-weight:750}
.subtitle{color:var(--muted);font-size:12px;margin-top:7px;line-height:1.6}
.btn{border:1px solid #34588a;border-radius:9px;padding:10px 14px;color:white;background:linear-gradient(135deg,#477bd1,#315ca8);font-weight:700;font-size:12px;box-shadow:0 5px 18px #315ca833}
.btn:hover{filter:brightness(1.12)}.btn.ghost{background:#142238;border-color:var(--line);box-shadow:none;color:#c4d3e9}.btn.danger{background:#3b1d2a;border-color:#703247;color:#ffb1bf}.btn.small{padding:7px 10px;font-size:11px}
.grid{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:13px;margin:17px 0}
.panel{background:linear-gradient(145deg,#121e31,#0f1929);border:1px solid var(--line);border-radius:13px;box-shadow:var(--shadow);min-width:0}
.metric{padding:17px 18px;position:relative;overflow:hidden}.metric:after{content:"";position:absolute;width:100px;height:100px;border-radius:50%;right:-40px;top:-45px;background:#548cff0b}
.metric-top{display:flex;justify-content:space-between;align-items:center;color:var(--muted);font-size:11px;font-weight:650}
.metric-icon{width:28px;height:28px;border-radius:8px;background:#1a2c48;color:#8fb4ff;display:grid;place-items:center}
.metric-value{font-size:29px;font-weight:800;letter-spacing:-.04em;margin-top:14px}.metric-foot{font-size:10px;color:var(--muted);margin-top:5px}
.good{color:var(--green)}.bad{color:var(--red)}.warn{color:var(--amber)}.muted{color:var(--muted)}
.two-col{display:grid;grid-template-columns:minmax(0,1.45fr) minmax(280px,1fr);gap:14px}
.panel-head{padding:16px 18px;border-bottom:1px solid var(--line);display:flex;align-items:center;justify-content:space-between;gap:12px}
.panel-body{padding:16px 18px}.tag{font-size:10px;padding:5px 8px;border-radius:30px;border:1px solid var(--line);color:#aabbd3;background:#111e31}
.provider-list{display:grid}.provider-row{display:grid;grid-template-columns:minmax(0,1fr) auto auto;gap:14px;align-items:center;padding:13px 0;border-bottom:1px solid #1d2b40}.provider-row:last-child{border:0}
.provider-main{display:flex;align-items:center;gap:11px;min-width:0}.provider-logo{width:34px;height:34px;border-radius:10px;background:#1b2c46;border:1px solid #2c4261;display:grid;place-items:center;font-weight:800;color:#a8c4ff;flex:none}
.provider-name{font-weight:700;font-size:12px}.provider-detail{font-size:10px;color:var(--muted);margin-top:4px;overflow-wrap:anywhere}
.state{font-size:9px;letter-spacing:.08em;font-weight:800;padding:5px 8px;border-radius:30px;background:#12372f;color:var(--green);white-space:nowrap}.state.off{background:#38232b;color:#ff9cab}.state.cool{background:#3a3020;color:var(--amber)}
.table-wrap{overflow:auto}.table{width:100%;border-collapse:collapse;min-width:600px}.table th{text-align:left;color:#7185a2;font-size:9px;letter-spacing:.13em;padding:12px;border-bottom:1px solid var(--line)}.table td{padding:13px 12px;border-bottom:1px solid #1b2a3e;font-size:11px}.table tr:last-child td{border:0}
.endpoint{font:11px ui-monospace,SFMono-Regular,monospace;color:#a9c7ff;overflow-wrap:anywhere}
.form-grid{display:grid;grid-template-columns:1fr 1fr;gap:13px}.field{margin-bottom:13px}.field label{display:block;color:#9aabc4;font-size:10px;font-weight:700;margin-bottom:7px;letter-spacing:.04em}
input,select{width:100%;background:#0a1423;color:var(--text);border:1px solid #293b55;border-radius:8px;padding:11px 12px;outline:none;font-size:12px}
input:focus,select:focus{border-color:#6799ef;box-shadow:0 0 0 3px #528cff18}
input[type=checkbox]{width:auto;accent-color:#6395f0}.help{font-size:10px;color:#7185a2;line-height:1.6;margin-top:6px}
.callout{border:1px solid #2d496e;background:#11213a;border-radius:10px;padding:12px 14px;color:#b4c9e8;font-size:11px;line-height:1.6;margin:12px 0}
.actions{display:flex;gap:8px;flex-wrap:wrap;margin-top:15px}
.chart{height:160px;display:flex;align-items:end;gap:7px;padding:12px 3px 0}.bar{flex:1;min-width:4px;border-radius:4px 4px 0 0;background:linear-gradient(180deg,#6ca2ff,#315da8);opacity:.85;position:relative}.bar:hover{opacity:1}
.stat-line{display:flex;justify-content:space-between;padding:10px 0;border-bottom:1px solid #1d2b40;font-size:11px}.stat-line:last-child{border:0}
.modal-backdrop{position:fixed;inset:0;background:#020611c9;backdrop-filter:blur(7px);display:none;align-items:center;justify-content:center;padding:16px;z-index:20}.modal-backdrop.open{display:flex}
.modal{width:min(650px,100%);max-height:90vh;overflow:auto;background:#101b2d;border:1px solid #304564;border-radius:15px;box-shadow:0 30px 90px #000a}.modal-head{padding:17px 20px;border-bottom:1px solid var(--line);display:flex;justify-content:space-between;align-items:center}.modal-body{padding:20px}
.close{background:transparent;border:0;color:#9badc6;font-size:22px}
#toast{position:fixed;right:22px;bottom:22px;z-index:40;padding:12px 16px;background:#1b2d49;border:1px solid #395a87;border-radius:10px;box-shadow:var(--shadow);display:none;font-size:12px;max-width:min(400px,90vw)}
.empty{padding:25px;text-align:center;color:var(--muted);font-size:12px}
.mobile-menu{display:none;background:transparent;border:1px solid var(--line);color:white;border-radius:8px;padding:7px 10px}
@media(max-width:1050px){.shell{grid-template-columns:215px 1fr}.grid{grid-template-columns:repeat(2,1fr)}.content{padding:23px 20px}}
@media(max-width:760px){.shell{display:block}.sidebar{position:fixed;left:-270px;width:250px;transition:left .2s;box-shadow:var(--shadow)}.sidebar.open{left:0}.mobile-menu{display:block}.topbar{padding:0 14px;height:60px}.content{padding:20px 13px 45px}.page-heading{align-items:flex-start}h1{font-size:22px}.two-col{grid-template-columns:1fr}.grid{gap:9px}.metric{padding:13px}.metric-value{font-size:25px}.env-chip{display:none}.provider-row{grid-template-columns:minmax(0,1fr) auto}.provider-row .provider-actions{grid-column:1/-1;justify-content:flex-end}.form-grid{grid-template-columns:1fr}}
</style>
</head>
<body>
<div class="shell">
<aside class="sidebar" id="sidebar">
  <div class="logo"><div class="logo-mark">CG</div><div><div class="logo-name">CODEGOD<span>.</span></div><div class="logo-sub">GATEWAY OPERATIONS</div></div></div>
  <div class="nav-label">OPERATIONS</div>
  <div class="nav">
    <button class="active" data-page="overview"><span class="ico">◫</span>Overview</button>
    <button data-page="providers"><span class="ico">◈</span>Provider registry</button>
    <button data-page="models"><span class="ico">⌘</span>Models & routes</button>
    <button data-page="activity"><span class="ico">≋</span>Activity & health</button>
  </div>
  <div class="nav-label">CONFIGURATION</div>
  <div class="nav">
    <button data-page="credentials"><span class="ico">▣</span>Credentials</button>
    <button data-page="settings"><span class="ico">⚙</span>Gateway settings</button>
  </div>
  <div class="side-bottom">
    <div class="node-card"><div class="node-head"><span>LOCAL NODE</span><span><i class="dot"></i> ONLINE</span></div><div class="node-meta">127.0.0.1:4000<br>Control plane · 4001<br>Runtime · Node.js</div></div>
    <div style="padding:8px 10px;color:#647894;font-size:10px">CODEGOD V3 · CONTROL PLANE</div>
  </div>
</aside>
<div class="main">
<header class="topbar">
  <div style="display:flex;align-items:center;gap:12px"><button class="mobile-menu" id="menu">☰</button><div class="crumb">CODEGOD <span style="color:#536782">/</span> <b id="crumb">Overview</b></div></div>
  <div class="top-actions"><div class="env-chip">◉ LOCAL ENVIRONMENT</div><div class="live-chip"><i class="dot"></i> LIVE MONITORING</div><div class="avatar">CG</div></div>
</header>
<main class="content">
<section class="page active" id="page-overview">
  <div class="page-heading"><div><div class="eyebrow">SYSTEM OVERVIEW / 01</div><h1>Gateway operations</h1><div class="subtitle">Monitor orchestration performance, provider availability and runtime activity.</div></div><button class="btn ghost" onclick="refreshAll()">↻ &nbsp;Refresh data</button></div>
  <div class="grid">
    <div class="panel metric"><div class="metric-top">TOTAL REQUESTS <span class="metric-icon">⇧</span></div><div class="metric-value" id="m-requests">—</div><div class="metric-foot">Since current process start</div></div>
    <div class="panel metric"><div class="metric-top">SUCCESSFUL <span class="metric-icon">✓</span></div><div class="metric-value good" id="m-success">—</div><div class="metric-foot">Completed upstream requests</div></div>
    <div class="panel metric"><div class="metric-top">FAILED REQUESTS <span class="metric-icon">!</span></div><div class="metric-value bad" id="m-failed">—</div><div class="metric-foot">Failed or rejected requests</div></div>
    <div class="panel metric"><div class="metric-top">IN FLIGHT <span class="metric-icon">◌</span></div><div class="metric-value" id="m-flight">—</div><div class="metric-foot">Currently processing</div></div>
  </div>
  <div class="two-col">
    <div class="panel"><div class="panel-head"><div><h2>Provider availability</h2><div class="subtitle">Current routing pool health</div></div><span class="tag" id="provider-count">— PROVIDERS</span></div><div class="panel-body"><div class="provider-list" id="overview-providers"><div class="empty">Loading provider telemetry…</div></div></div></div>
    <div class="panel"><div class="panel-head"><div><h2>Gateway interfaces</h2><div class="subtitle">Local API surface</div></div><span class="state">OPERATIONAL</span></div><div class="panel-body">
      <div class="stat-line"><span>OpenAI Chat Completions</span><b class="good">ACTIVE</b></div>
      <div class="stat-line"><span>OpenAI Responses</span><b class="good">DIRECT</b></div>
      <div class="stat-line"><span>Anthropic Messages</span><b class="good">DIRECT</b></div>
      <div class="stat-line"><span>Model discovery</span><b class="good">ACTIVE</b></div>
      <div class="stat-line"><span>Management API</span><b class="good">LOCAL</b></div>
      <div class="callout">Management is bound to localhost. Keep this control plane private to your device.</div>
    </div></div>
  </div>
  <div class="panel" style="margin-top:14px"><div class="panel-head"><div><h2>Gateway endpoints</h2><div class="subtitle">Use these addresses in compatible clients</div></div></div><div class="panel-body">
    <div class="stat-line"><span>OpenAI-compatible base URL</span><code class="endpoint">http://127.0.0.1:4000/v1</code></div>
    <div class="stat-line"><span>Anthropic-compatible base URL</span><code class="endpoint">http://127.0.0.1:4000</code></div>
    <div class="stat-line"><span>Management console</span><code class="endpoint">http://127.0.0.1:4001</code></div>
  </div></div>
</section>

<section class="page" id="page-providers">
  <div class="page-heading"><div><div class="eyebrow">ORCHESTRATION / 02</div><h1>Provider registry</h1><div class="subtitle">Manage upstream connections, credentials, models and provider availability.</div></div><button class="btn" onclick="openProvider()">＋ Add provider</button></div>
  <div class="callout">Built-in V3 routes are monitored from the live router. Custom provider entries are stored securely in the control plane; they do not enter the production routing pool until the router's routing engine is explicitly integrated with them.</div>
  <div class="panel"><div class="panel-head"><h2>Configured providers</h2><span class="tag" id="registry-total">0 CONFIGURED</span></div><div class="panel-body" id="registry"><div class="empty">Loading registry…</div></div></div>
</section>

<section class="page" id="page-models">
  <div class="page-heading"><div><div class="eyebrow">ROUTING / 03</div><h1>Models & routes</h1><div class="subtitle">Inspect the models exposed by the active V3 gateway.</div></div><button class="btn ghost" onclick="loadModels()">↻ Refresh models</button></div>
  <div class="panel"><div class="panel-head"><h2>Model catalogue</h2><span class="tag">LIVE API</span></div><div class="panel-body table-wrap"><table class="table"><thead><tr><th>MODEL ID</th><th>OWNER</th><th>OBJECT</th></tr></thead><tbody id="models"><tr><td colspan="3" class="muted">Loading models…</td></tr></tbody></table></div></div>
  <div class="callout">The catalogue reflects the existing router's /v1/models endpoint. Adding a custom provider here does not automatically publish its models to the production API.</div>
</section>

<section class="page" id="page-activity">
  <div class="page-heading"><div><div class="eyebrow">OBSERVABILITY / 04</div><h1>Activity & health</h1><div class="subtitle">Runtime counters, provider cooldown state and latest request metadata.</div></div><button class="btn ghost" onclick="refreshAll()">↻ Refresh</button></div>
  <div class="two-col">
    <div class="panel"><div class="panel-head"><h2>Provider health telemetry</h2><span class="tag">LIVE</span></div><div class="panel-body" id="activity-providers"></div></div>
    <div class="panel"><div class="panel-head"><h2>Runtime diagnostics</h2></div><div class="panel-body" id="diagnostics"></div></div>
  </div>
</section>

<section class="page" id="page-credentials">
  <div class="page-heading"><div><div class="eyebrow">SECRETS / 05</div><h1>Credentials vault</h1><div class="subtitle">Manage custom provider credentials stored on this device.</div></div></div>
  <div class="panel"><div class="panel-head"><h2>Credential inventory</h2><span class="tag">MASKED</span></div><div class="panel-body" id="vault"></div></div>
  <div class="callout">Secrets are stored in the local control-plane configuration file with restrictive file permissions. They are never sent back in API responses. This is local device storage, not hardware-backed encryption.</div>
</section>

<section class="page" id="page-settings">
  <div class="page-heading"><div><div class="eyebrow">PLATFORM / 06</div><h1>Gateway settings</h1><div class="subtitle">Inspect local runtime configuration and security boundaries.</div></div></div>
  <div class="two-col">
    <div class="panel"><div class="panel-head"><h2>Runtime configuration</h2></div><div class="panel-body" id="runtime-settings"></div></div>
    <div class="panel"><div class="panel-head"><h2>Security posture</h2></div><div class="panel-body">
      <div class="stat-line"><span>Control plane bind</span><b class="good">127.0.0.1</b></div>
      <div class="stat-line"><span>Credential response masking</span><b class="good">ENABLED</b></div>
      <div class="stat-line"><span>Authenticated management API</span><b class="good">ENABLED</b></div>
      <div class="stat-line"><span>Transport</span><b class="warn">LOCAL HTTP</b></div>
      <div class="callout">Do not expose port 4001 to a public network. Localhost HTTP is appropriate only while the console remains on-device.</div>
    </div></div>
  </div>
</section>
</main>
</div>
</div>

<div class="modal-backdrop" id="provider-modal">
<div class="modal">
  <div class="modal-head"><div><div class="eyebrow">PROVIDER CONFIGURATION</div><h2 id="modal-title">Register upstream provider</h2></div><button class="close" onclick="closeModal()">×</button></div>
  <div class="modal-body">
    <input type="hidden" id="f-id">
    <div class="form-grid">
      <div class="field"><label>DISPLAY NAME</label><input id="f-name" placeholder="My AI Provider"></div>
      <div class="field"><label>PROTOCOL</label><select id="f-protocol"><option value="openai">OpenAI-compatible</option><option value="anthropic">Anthropic Messages</option></select></div>
    </div>
    <div class="field"><label>BASE URL</label><input id="f-url" placeholder="https://api.example.com/v1"><div class="help">Use the upstream API base URL. Do not include credentials in the URL.</div></div>
    <div class="form-grid">
      <div class="field"><label>DEFAULT MODEL</label><input id="f-model" placeholder="provider/model-name"></div>
      <div class="field"><label>API KEY</label><input id="f-key" type="password" autocomplete="new-password" placeholder="Paste API key"><div class="help" id="key-help">Secret is masked after saving. Leave blank when editing to keep the existing key.</div></div>
    </div>
    <label style="display:flex;align-items:center;gap:9px;color:#a9bad2;font-size:11px"><input type="checkbox" id="f-enabled" checked> Enable this provider record</label>
    <div id="test-output" class="help" style="margin-top:12px"></div>
    <div class="actions"><button class="btn" onclick="saveProvider()">Save provider</button><button class="btn ghost" onclick="testProvider()">Test connection</button><button class="btn ghost" onclick="closeModal()">Cancel</button></div>
  </div>
</div>
</div>
<div id="toast"></div>

<script>
const $=id=>document.getElementById(id);
let gateway={},registry=[];
let token=sessionStorage.getItem('codegod_admin_key')||'';
function notify(s){const t=$('toast');t.textContent=s;t.style.display='block';clearTimeout(window.toastTimer);window.toastTimer=setTimeout(()=>t.style.display='none',3200)}
function esc(s){return String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]))}
async function adminKey(){
 if(token)return token;
 token=prompt('Enter your CODEGOD LOCAL_API_KEY to unlock management controls:')||'';
 if(token)sessionStorage.setItem('codegod_admin_key',token);
 return token;
}
async function api(url,method='GET',data){
 const k=await adminKey();
 if(!k)throw Error('Management key required');
 const r=await fetch(url,{method,headers:{'Content-Type':'application/json','Authorization':'Bearer '+k},body:data===undefined?undefined:JSON.stringify(data),cache:'no-store'});
 const d=await r.json().catch(()=>({error:'Invalid server response'}));
 if(r.status===401){token='';sessionStorage.removeItem('codegod_admin_key');throw Error('Invalid admin key. Reload and enter the correct LOCAL_API_KEY.')}
 if(!r.ok)throw Error(d.error||('HTTP '+r.status));
 return d;
}
function nav(page){
 document.querySelectorAll('.nav button').forEach(b=>b.classList.toggle('active',b.dataset.page===page));
 document.querySelectorAll('.page').forEach(p=>p.classList.toggle('active',p.id==='page-'+page));
 const names={overview:'Overview',providers:'Provider registry',models:'Models & routes',activity:'Activity & health',credentials:'Credentials vault',settings:'Gateway settings'};
 $('crumb').textContent=names[page]||page;
 $('sidebar').classList.remove('open');
 if(page==='models')loadModels();if(page==='credentials')renderVault();if(page==='settings')renderSettings();
}
document.querySelectorAll('.nav button').forEach(b=>b.addEventListener('click',()=>nav(b.dataset.page)));
$('menu').onclick=()=>$('sidebar').classList.toggle('open');
function statusClass(p){return p.cooling?'cool':'good'}
function renderHealth(list){
 const html=list.map(p=>'<div class="provider-row"><div class="provider-main"><div class="provider-logo">'+esc((p.provider||p.name||'?').slice(0,2).toUpperCase())+'</div><div><div class="provider-name">'+esc(p.name)+'</div><div class="provider-detail">'+esc(p.provider||'Upstream provider')+'</div></div></div><span class="state '+(p.cooling?'cool':'')+'">'+(p.cooling?'COOLDOWN':'AVAILABLE')+'</span></div>').join('')||'<div class="empty">No providers reported by router.</div>';
 $('overview-providers').innerHTML=html;
 $('activity-providers').innerHTML=html;
 $('provider-count').textContent=list.length+' ROUTES';
}
async function refreshAll(){
 try{
  const d=await api('/api/status');gateway=d;
  $('m-requests').textContent=d.requests??0;$('m-success').textContent=d.successes??0;$('m-failed').textContent=d.failures??0;$('m-flight').textContent=d.inFlight??0;
  renderHealth(d.providers||[]);
  $('diagnostics').innerHTML=[
   ['Process uptime',Math.floor(d.uptime||0)+' seconds'],
   ['Active providers',String(d.active??0)],
   ['In-flight requests',String(d.inFlight??0)],
   ['Last request',d.lastRequest||'No requests yet'],
   ['Last error',d.lastError||'None reported']
  ].map(([a,b])=>'<div class="stat-line"><span>'+esc(a)+'</span><b>'+esc(b)+'</b></div>').join('');
  await loadRegistry();
 }catch(e){$('m-requests').textContent='—';notify(e.message)}
}
async function loadRegistry(){
 try{const d=await api('/api/providers');registry=d.providers||[];renderRegistry()}catch(e){$('registry').innerHTML='<div class="empty">Unlock the console to load provider records.</div>'}
}
function renderRegistry(){
 $('registry-total').textContent=registry.length+' CUSTOM RECORDS';
 $('registry').innerHTML=registry.map(p=>'<div class="provider-row">'+
 ' <div class="provider-main"><div class="provider-logo">'+esc(p.name.slice(0,2).toUpperCase())+'</div><div style="min-width:0"><div class="provider-name">'+esc(p.name)+'</div><div class="provider-detail">'+esc(p.baseUrl)+' · '+esc(p.model)+' · '+esc(p.protocol)+'</div><div class="provider-detail">Credential: '+esc(p.keyHint)+'</div></div></div>'+ 
 ' <span class="state '+(p.enabled?'':'off')+'">'+(p.enabled?'ENABLED':'DISABLED')+'</span>'+ 
 ' <div class="provider-actions" style="display:flex;gap:6px"><button class="btn small ghost" onclick="editProvider(\''+p.id+'\')">Edit</button><button class="btn small ghost" onclick="toggleProvider(\''+p.id+'\')">Toggle</button><button class="btn small danger" onclick="deleteProvider(\''+p.id+'\')">Delete</button></div>'+ 
 ' </div>').join('')||'<div class="empty">No custom provider records. Select “Add provider” to register one.</div>';
}
function openProvider(p){
 $('f-id').value=p?.id||'';$('f-name').value=p?.name||'';$('f-url').value=p?.baseUrl||'';$('f-model').value=p?.model||'';$('f-protocol').value=p?.protocol||'openai';$('f-key').value='';$('f-enabled').checked=p?.enabled??true;
 $('modal-title').textContent=p?'Edit provider':'Register upstream provider';
 $('test-output').textContent='';$('provider-modal').classList.add('open');
}
function closeModal(){$('provider-modal').classList.remove('open')}
function editProvider(id){const p=registry.find(x=>x.id===id);if(p)openProvider(p)}
async function saveProvider(){
 const data={id:$('f-id').value,name:$('f-name').value,baseUrl:$('f-url').value,model:$('f-model').value,protocol:$('f-protocol').value,key:$('f-key').value,enabled:$('f-enabled').checked};
 try{await api('/api/providers','POST',data);notify('Provider configuration saved');closeModal();await loadRegistry()}catch(e){notify(e.message)}
}
async function testProvider(){
 $('test-output').textContent='Testing upstream connection…';
 try{
  const d=await api('/api/test','POST',{baseUrl:$('f-url').value,protocol:$('f-protocol').value,model:$('f-model').value,key:$('f-key').value});
  $('test-output').textContent=d.message;$('test-output').style.color=d.ok?'#45d6a0':'#f4bd67';
 }catch(e){$('test-output').textContent=e.message;$('test-output').style.color='#ff7185'}
}
async function toggleProvider(id){try{await api('/api/providers/'+id+'/toggle','POST',{});notify('Provider state updated');await loadRegistry()}catch(e){notify(e.message)}}
async function deleteProvider(id){if(!confirm('Permanently delete this provider record and stored credential?'))return;try{await api('/api/providers/'+id,'DELETE');notify('Provider deleted');await loadRegistry()}catch(e){notify(e.message)}}
async function loadModels(){
 try{const d=await api('/api/models');$('models').innerHTML=(d.data||[]).map(m=>'<tr><td><code class="endpoint">'+esc(m.id)+'</code></td><td>'+esc(m.owned_by||'—')+'</td><td>'+esc(m.object||'model')+'</td></tr>').join('')||'<tr><td colspan="3">No models returned.</td></tr>'}catch(e){$('models').innerHTML='<tr><td colspan="3">'+esc(e.message)+'</td></tr>'}
}
async function renderVault(){
 try{$('vault').innerHTML=registry.map(p=>'<div class="stat-line"><span>'+esc(p.name)+' <small>('+esc(p.protocol)+')</small></span><b>'+esc(p.keyHint)+'</b></div>').join('')||'<div class="empty">No custom credentials stored.</div>'}catch(e){notify(e.message)}
}
async function renderSettings(){
 $('runtime-settings').innerHTML=[['Router endpoint','127.0.0.1:4000'],['Control plane','127.0.0.1:4001'],['Process uptime',Math.floor(gateway.uptime||0)+' seconds'],['Active routes',String(gateway.active??'—')],['Management bind','127.0.0.1']].map(([a,b])=>'<div class="stat-line"><span>'+esc(a)+'</span><b>'+esc(b)+'</b></div>').join('');
}
$('provider-modal').addEventListener('click',e=>{if(e.target===$('provider-modal'))closeModal()});
refreshAll();setInterval(refreshAll,6000);
</script>
</body>
</html>`;

const server = http.createServer(async (req,res) => {
  const url = new URL(req.url, `http://${HOST}:${PORT}`);
  if (req.method === "GET" && url.pathname === "/") {
    res.writeHead(200, {"Content-Type":"text/html; charset=utf-8","Cache-Control":"no-store","Content-Security-Policy":"default-src 'self' 'unsafe-inline'; connect-src 'self'; img-src 'self' data:; object-src 'none'; base-uri 'none'; frame-ancestors 'none'"});
    return res.end(html);
  }
  if (!url.pathname.startsWith("/api/")) { res.writeHead(404); return res.end(); }
  if (!keyOK(req)) return send(res,401,{error:"Unauthorized"});
  try {
    if (req.method==="GET" && url.pathname==="/api/status") {
      const r=await fetch("http://127.0.0.1:4000/status",{signal:AbortSignal.timeout(5000)});
      return send(res,r.status,await r.json());
    }
    if (req.method==="GET" && url.pathname==="/api/models") {
      const env=readEnv(), r=await fetch("http://127.0.0.1:4000/v1/models",{headers:{Authorization:"Bearer "+(env.LOCAL_API_KEY||"")},signal:AbortSignal.timeout(5000)});
      return send(res,r.status,await r.json());
    }
    const config=readConfig();
    if (req.method==="GET" && url.pathname==="/api/providers")
      return send(res,200,{providers:config.providers.map(safeProvider)});
    if (req.method==="POST" && url.pathname==="/api/providers") {
      const b=await body(req);
      const name=cleanText(b.name), model=cleanText(b.model), baseUrl=cleanText(b.baseUrl,500);
      if(!name||!model||!validHttpUrl(baseUrl))return send(res,400,{error:"A name, model and valid HTTP(S) base URL are required"});
      let p=config.providers.find(x=>x.id===b.id);
      if(p){p.name=name;p.model=model;p.baseUrl=baseUrl.replace(/\/+$/,"");p.protocol=b.protocol==="anthropic"?"anthropic":"openai";p.enabled=!!b.enabled;if(b.key)p.key=String(b.key).slice(0,2000)}
      else{p={id:crypto.randomUUID(),name,model,baseUrl:baseUrl.replace(/\/+$/,""),protocol:b.protocol==="anthropic"?"anthropic":"openai",enabled:!!b.enabled,key:String(b.key||"").slice(0,2000)};config.providers.push(p)}
      saveConfig(config);return send(res,200,{ok:true,id:p.id});
    }
    const match=url.pathname.match(/^\/api\/providers\/([a-f0-9-]+)(?:\/(toggle))?$/i);
    if(match){
      const p=config.providers.find(x=>x.id===match[1]);if(!p)return send(res,404,{error:"Provider not found"});
      if(req.method==="POST"&&match[2]==="toggle"){p.enabled=!p.enabled;saveConfig(config);return send(res,200,{ok:true})}
      if(req.method==="DELETE"&&!match[2]){config.providers=config.providers.filter(x=>x.id!==p.id);saveConfig(config);return send(res,200,{ok:true})}
    }
    if(req.method==="POST"&&url.pathname==="/api/test"){
      const b=await body(req),base=cleanText(b.baseUrl,500).replace(/\/+$/,""),model=cleanText(b.model);
      if(!validHttpUrl(base)||!model)return send(res,400,{error:"Valid base URL and model are required"});
      const key=String(b.key||"");const protocol=b.protocol==="anthropic"?"anthropic":"openai";
      const controller=new AbortController(),timer=setTimeout(()=>controller.abort(),12000);
      try{
        let endpoint,headers,method="GET",payload;
        if(protocol==="anthropic"){
          endpoint=base.endsWith("/v1")?base+"/messages":base+"/v1/messages";
          method="POST";headers={"content-type":"application/json","x-api-key":key,"anthropic-version":"2023-06-01"};
          payload=JSON.stringify({model,max_tokens:8,messages:[{role:"user",content:"Reply with OK"}]});
        }else{
          endpoint=base.endsWith("/v1")?base+"/models":base+"/v1/models";
          headers=key?{Authorization:"Bearer "+key}:{};
        }
        const r=await fetch(endpoint,{method,headers,body:payload,signal:controller.signal});
        return send(res,200,{ok:r.ok,message:r.ok?"Connection successful (HTTP "+r.status+")":"Endpoint responded with HTTP "+r.status});
      }catch(e){return send(res,200,{ok:false,message:e.name==="AbortError"?"Connection timed out":String(e.message||e).slice(0,180)})}
      finally{clearTimeout(timer)}
    }
    return send(res,404,{error:"Unknown management endpoint"});
  }catch(e){return send(res,500,{error:String(e.message||e).slice(0,300)})}
});
server.headersTimeout=10000;server.requestTimeout=15000;
server.listen(PORT,HOST,()=>console.log(`[CODEGOD CONTROL PLANE] http://${HOST}:${PORT}`));
