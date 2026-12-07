import http from "node:http";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import crypto from "node:crypto";

// AntiDev integration: providers registered in the control GUI (gui-config.json, mode 0600)
// are hot-loaded into the routing pools below — see loadCustomRoutes(). Everything else is
// the upstream CODEGOD V3 gateway, unchanged.

const APP = path.join(os.homedir(), ".codegod-router");
const ENV_FILE = path.join(APP, ".env");

function loadEnv() {
  if (!fs.existsSync(ENV_FILE)) return;
  for (const line of fs.readFileSync(ENV_FILE, "utf8").split(/\r?\n/)) {
    const m = line.match(/^([A-Z0-9_]+)=(.*)$/);
    if (m && process.env[m[1]] === undefined) process.env[m[1]] = m[2];
  }
}
loadEnv();

const PORT = Number(process.env.PORT || 4000);
const LOCAL_KEY = process.env.LOCAL_API_KEY || "";
const MAX_BODY = 20 * 1024 * 1024;
const MAX_CONCURRENT = Math.max(1, Number(process.env.MAX_CONCURRENT_REQUESTS || 10));
const TIMEOUT = Math.max(10000, Number(process.env.REQUEST_TIMEOUT_MS || 120000));
const COOLDOWN = Math.max(10000, Number(process.env.PROVIDER_COOLDOWN_MS || 60000));
const RATE_LIMIT = Math.max(1, Number(process.env.RATE_LIMIT_PER_MINUTE || 60));
const LOG_MAX = Math.max(1024 * 1024, Number(process.env.LOG_MAX_BYTES || 10485760));
const LOG_FILE = path.join(APP, "requests.jsonl");

const cooldowns = new Map();
const rateBuckets = new Map();
const providerCounts = {};
const stats = {
  requests: 0, successes: 0, failures: 0, inFlight: 0,
  started: new Date().toISOString(), providers: providerCounts,
  lastRequest: null, lastError: null
};

let hordeModels = [];
let hordeRefreshAt = 0;

function keys(name) {
  return (process.env[name] || "").split(",").map(x => x.trim()).filter(Boolean);
}
function splitList(value) {
  return String(value || "").split(",").map(x => x.trim()).filter(Boolean);
}
function makeChatRoutes() {
  const r = [];
  r.push({
    name: "kilo-free", provider: "Kilo",
    url: "https://ai-gateway.kilo.ai/api/v1/chat/completions",
    model: "kilo-auto/free", anonymous: true, free: true
  });
  r.push({
    name: "ai-horde", provider: "AI Horde",
    url: "https://oai.aihorde.net/v1/chat/completions",
    model: "", key: "0000000000", anonymous: true, horde: true, free: true
  });
  for (const [i, key] of keys("POLLINATIONS_API_KEYS").entries()) {
    if (process.env.POLLINATIONS_MODEL) r.push({
      name: `pollinations-${i+1}`, provider: "Pollinations",
      url: "https://gen.pollinations.ai/v1/chat/completions",
      model: process.env.POLLINATIONS_MODEL, key
    });
  }
  const account = process.env.CLOUDFLARE_ACCOUNT_ID;
  for (const [i, key] of keys("CLOUDFLARE_API_TOKENS").entries()) {
    if (account) r.push({
      name: `cloudflare-${i+1}`, provider: "Cloudflare",
      url: `https://api.cloudflare.com/client/v4/accounts/${account}/ai/v1/chat/completions`,
      model: process.env.CLOUDFLARE_MODEL || "@cf/meta/llama-3.1-8b-instruct", key
    });
  }
  for (const [i, key] of keys("GROQ_API_KEYS").entries()) r.push({
    name: `groq-${i+1}`, provider: "Groq",
    url: "https://api.groq.com/openai/v1/chat/completions",
    model: "llama-3.3-70b-versatile", key
  });
  for (const [i, key] of keys("GEMINI_API_KEYS").entries()) r.push({
    name: `gemini-${i+1}`, provider: "Gemini",
    url: "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
    model: "gemini-2.5-flash", key
  });
  for (const [i, key] of keys("OPENROUTER_API_KEYS").entries()) r.push({
    name: `openrouter-${i+1}`, provider: "OpenRouter",
    url: "https://openrouter.ai/api/v1/chat/completions",
    model: "openrouter/free", key
  });
  for (const [i, key] of keys("OPENAI_API_KEYS").entries()) r.push({
    name: `openai-${i+1}`, provider: "OpenAI",
    url: "https://api.openai.com/v1/chat/completions",
    model: process.env.OPENAI_MODEL || "gpt-4.1-mini", key, direct: true
  });
  return r;
}
const chatRoutes = makeChatRoutes();
const nativeAnthropic = keys("ANTHROPIC_API_KEYS").map((key, i) => ({
  name: `anthropic-${i+1}`, provider: "Anthropic",
  url: "https://api.anthropic.com/v1/messages", key,
  model: process.env.ANTHROPIC_MODEL || "claude-sonnet-4-5"
}));
const nativeOpenAI = keys("OPENAI_API_KEYS").map((key, i) => ({
  name: `openai-${i+1}`, provider: "OpenAI",
  url: "https://api.openai.com/v1/responses", key,
  model: process.env.OPENAI_MODEL || "gpt-4.1-mini"
}));

// --- AntiDev: custom providers from the control GUI vault (gui-config.json) ---
// Reloaded whenever the file changes (mtime), so providers added in the GUI at
// 127.0.0.1:4001 join the production routing pool without a router restart.
const GUI_CONFIG_FILE = path.join(APP, "gui-config.json");
let customCache = {mtimeMs: -1, chat: [], anthropic: []};
function joinApiUrl(base, suffix) {
  const b = String(base || "").replace(/\/+$/, "");
  return b.endsWith("/v1") ? b + suffix : b + "/v1" + suffix;
}
function loadCustomRoutes() {
  try {
    const mtimeMs = fs.statSync(GUI_CONFIG_FILE).mtimeMs;
    if (mtimeMs === customCache.mtimeMs) return customCache;
    const cfg = JSON.parse(fs.readFileSync(GUI_CONFIG_FILE, "utf8"));
    const chat = [], anthropic = [];
    for (const p of (Array.isArray(cfg.providers) ? cfg.providers : [])) {
      if (!p || p.enabled === false || !p.baseUrl || !p.model) continue;
      const name = `custom-${String(p.id || p.name || "provider").slice(0, 12)}`;
      const provider = String(p.name || "Custom");
      if (p.protocol === "anthropic") {
        anthropic.push({name, provider, url: joinApiUrl(p.baseUrl, "/messages"), key: p.key || "", model: p.model, custom: true});
      } else {
        chat.push({name, provider, url: joinApiUrl(p.baseUrl, "/chat/completions"), key: p.key || "", model: p.model, custom: true, anonymous: !p.key});
      }
    }
    customCache = {mtimeMs, chat, anthropic};
  } catch {
    customCache = {mtimeMs: -1, chat: [], anthropic: []};
  }
  return customCache;
}

function available(r) {
  return (cooldowns.get(r.name) || 0) <= Date.now();
}
function cool(r, ms = COOLDOWN) {
  cooldowns.set(r.name, Date.now() + ms);
}
function retryStatus(s) {
  return [400, 404, 408, 409, 422, 425, 429, 500, 502, 503, 504].includes(s);
}
function safeError(s) {
  return String(s || "").replace(/Bearer\s+\S+/gi, "Bearer [redacted]")
    .replace(/sk-[A-Za-z0-9_-]{12,}/g, "[redacted]").slice(0, 1200);
}
function logEvent(event) {
  try {
    const line = JSON.stringify({ts: new Date().toISOString(), ...event}) + "\n";
    try {
      if (fs.existsSync(LOG_FILE) && fs.statSync(LOG_FILE).size + Buffer.byteLength(line) > LOG_MAX) {
        const old = LOG_FILE + ".1";
        try { fs.rmSync(old); } catch {}
        fs.renameSync(LOG_FILE, old);
      }
    } catch {}
    fs.appendFileSync(LOG_FILE, line, {mode: 0o600});
  } catch {}
}
function send(res, status, data, headers = {}) {
  if (res.destroyed || res.headersSent) return;
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": "no-store",
    "X-Content-Type-Options": "nosniff",
    ...headers
  });
  res.end(JSON.stringify(data));
}
async function readBody(req) {
  const chunks = [];
  let size = 0;
  for await (const c of req) {
    size += c.length;
    if (size > MAX_BODY) throw new Error("Request exceeds 20 MB");
    chunks.push(c);
  }
  const raw = Buffer.concat(chunks).toString("utf8");
  return raw ? JSON.parse(raw) : {};
}
function authOK(req) {
  if (!LOCAL_KEY) return false;
  const auth = req.headers.authorization || "";
  const bearer = auth.match(/^Bearer\s+(.+)$/i)?.[1];
  const supplied = bearer || req.headers["x-api-key"] || req.headers["api-key"];
  if (typeof supplied !== "string" || supplied.length !== LOCAL_KEY.length) return false;
  return crypto.timingSafeEqual(Buffer.from(supplied), Buffer.from(LOCAL_KEY));
}
function rateOK(req) {
  const now = Date.now();
  const ip = req.socket.remoteAddress || "local";
  let b = rateBuckets.get(ip);
  if (!b || now - b.start >= 60000) b = {start: now, count: 0};
  b.count++;
  rateBuckets.set(ip, b);
  if (rateBuckets.size > 1000) {
    for (const [k,v] of rateBuckets) if (now-v.start > 120000) rateBuckets.delete(k);
  }
  return b.count <= RATE_LIMIT;
}
function modelForAlias(requested, route) {
  const m = String(requested || "codegod-auto");
  if (["free-auto","codegod-fast","codegod-code","codegod-auto"].includes(m)) return route.model;
  if (m === "openai/gpt") return process.env.OPENAI_MODEL || route.model;
  if (m.startsWith("openai/")) return m.slice(7);
  if (m.startsWith("anthropic/")) return m.slice(10);
  return m;
}
function cleanChatBody(body, model) {
  const out = {...body, model};
  delete out.logit_bias; delete out.logprobs; delete out.top_logprobs;
  delete out.user;
  if (out.n && out.n > 1) out.n = 1;
  if (Array.isArray(out.messages)) out.messages = out.messages.map(({name, ...rest}) => rest);
  return out;
}
function chatRoutesFor(model) {
  let candidates = [...chatRoutes, ...loadCustomRoutes().chat].filter(available);
  if (model === "free-auto") candidates = candidates.filter(r => r.free);
  if (model.startsWith("openai/")) candidates = candidates.filter(r => r.provider === "OpenAI");
  if (model.startsWith("anthropic/")) candidates = [];
  if (model === "codegod-fast") {
    const order = ["Groq", "OpenAI", "Gemini", "OpenRouter", "Kilo", "Cloudflare", "Pollinations", "AI Horde"];
    candidates.sort((a,b) => order.indexOf(a.provider)-order.indexOf(b.provider));
  } else if (model === "free-auto") {
    const order = ["Kilo", "AI Horde", "OpenRouter", "Groq", "Gemini", "Cloudflare", "Pollinations"];
    candidates.sort((a,b) => order.indexOf(a.provider)-order.indexOf(b.provider));
  } else {
    const order = ["OpenAI", "Groq", "Gemini", "OpenRouter", "Kilo", "Cloudflare", "Pollinations", "AI Horde"];
    candidates.sort((a,b) => order.indexOf(a.provider)-order.indexOf(b.provider));
  }
  return candidates;
}
async function getHordeModel(body) {
  if (Date.now() > hordeRefreshAt || !hordeModels.length) {
    try {
      const response = await fetch("https://oai.aihorde.net/v1/models", {signal: AbortSignal.timeout(10000)});
      if (response.ok) {
        const json = await response.json();
        hordeModels = (json.data || []).filter(m => Number(m.x_horde?.workers || 0) > 0)
          .sort((a,b) => Number(b.x_horde?.workers || 0)-Number(a.x_horde?.workers || 0));
        hordeRefreshAt = Date.now()+30000;
      }
    } catch {}
  }
  return hordeModels.find(m => !body.tools || (m.supported_parameters || []).includes("tools"))?.id || null;
}
async function upstreamFetch(route, url, body, incoming, protocol = "openai") {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), route.horde ? Math.max(TIMEOUT,180000) : TIMEOUT);
  const headers = {"Content-Type":"application/json", "User-Agent":"CODEGOD-AI-Router/3.0"};
  if (protocol === "anthropic") {
    headers["x-api-key"] = route.key;
    headers["anthropic-version"] = incoming.headers["anthropic-version"] || "2023-06-01";
    if (incoming.headers["anthropic-beta"]) headers["anthropic-beta"] = incoming.headers["anthropic-beta"];
  } else {
    headers.Authorization = `Bearer ${route.key}`;
    if (route.provider === "OpenRouter") {
      headers["HTTP-Referer"] = "http://localhost";
      headers["X-Title"] = "CODEGOD AI ROUTER";
    }
  }
  try {
    const response = await fetch(url, {
      method: "POST", headers, body: JSON.stringify(body), signal: controller.signal
    });
    return {response, controller, timer};
  } catch (e) {
    clearTimeout(timer);
    controller.abort();
    throw e;
  }
}
async function passthrough(req, res, upstream, route, model, requestId, timer) {
  const contentType = upstream.headers.get("content-type") || "application/json";
  res.writeHead(upstream.status, {
    "Content-Type": contentType,
    "Cache-Control": "no-cache, no-transform",
    "X-Request-ID": requestId,
    "X-Routed-Provider": route.provider,
    "X-Content-Type-Options": "nosniff"
  });
  if (!upstream.body) {
    clearTimeout(timer);
    return res.end();
  }
  const reader = upstream.body.getReader();
  const onClose = () => { if (!res.writableEnded) reader.cancel().catch(()=>{}); };
  res.on("close", onClose);
  try {
    while (true) {
      const {done,value} = await reader.read();
      if (done || res.destroyed) break;
      if (!res.write(value)) await new Promise(resolve => res.once("drain", resolve));
    }
    if (!res.destroyed) res.end();
    console.log(`[ROUTED] ${route.provider} ${model} ${requestId}`);
  } catch (e) {
    if (!res.destroyed) res.destroy(e);
  } finally {
    clearTimeout(timer);
    res.off("close", onClose);
  }
}
async function handleChat(req, res, body, requestId) {
  if (!Array.isArray(body.messages) || !body.messages.length)
    return send(res,400,{error:{message:"messages must be a non-empty array",type:"invalid_request_error"}});
  const requested = String(body.model || "codegod-auto");
  const candidates = chatRoutesFor(requested);
  let lastError = "No eligible OpenAI-compatible providers are configured";
  for (const r of candidates) {
    if (res.destroyed) return;
    if (r.horde && (body.tools || body.response_format)) continue;
    let model = modelForAlias(requested, r);
    if (r.horde) {
      model = await getHordeModel(body);
      if (!model) { lastError = "AI Horde has no active chat model"; cool(r,15000); continue; }
    }
    try {
      const upstreamReq = await upstreamFetch(r, r.url, cleanChatBody(body,model), req, "openai");
      const upstream = upstreamReq.response;
      if (!upstream.ok) {
        const detail = safeError(await upstream.text());
        lastError = `${r.name} HTTP ${upstream.status}: ${detail}`;
        clearTimeout(upstreamReq.timer);
        if (retryStatus(upstream.status) || [401,402,403].includes(upstream.status) || (r.horde && upstream.status===404)) {
          cool(r, upstream.status===429 ? 60000 : COOLDOWN);
          continue;
        }
        stats.lastError = lastError;
        return send(res,upstream.status,{error:{message:lastError,type:"upstream_error"}});
      }
      stats.successes++;
      providerCounts[r.name] = (providerCounts[r.name] || 0)+1;
      logEvent({requestId, provider:r.provider, model, endpoint:"chat.completions", status:200});
      return await passthrough(req,res,upstream,r,model,requestId,upstreamReq.timer);
    } catch(e) {
      lastError = `${r.name}: ${safeError(e.message)}`;
      cool(r);
    }
  }
  stats.failures++;
  stats.lastError = lastError;
  logEvent({requestId, endpoint:"chat.completions", status:502, error:lastError});
  return send(res,502,{error:{message:"All eligible providers failed",details:lastError,type:"provider_error"},request_id:requestId});
}
async function handleNative(req,res,body,requestId,protocol) {
  const pool = protocol === "anthropic" ? [...nativeAnthropic, ...loadCustomRoutes().anthropic] : nativeOpenAI;
  const label = protocol === "anthropic" ? "Anthropic" : "OpenAI";
  if (!pool.length) return send(res,503,{
    error:{type:"configuration_error",message:`No ${label} API keys configured. Add ${protocol === "anthropic" ? "ANTHROPIC_API_KEYS" : "OPENAI_API_KEYS"} to ~/.codegod-router/.env`}
  });
  if (protocol === "anthropic") {
    if (!Array.isArray(body.messages) || !body.messages.length)
      return send(res,400,{type:"error",error:{type:"invalid_request_error",message:"messages must be a non-empty array"}});
    if (!Number.isFinite(Number(body.max_tokens)) || Number(body.max_tokens) < 1)
      return send(res,400,{type:"error",error:{type:"invalid_request_error",message:"max_tokens is required and must be positive"}});
  } else {
    if (body.input === undefined)
      return send(res,400,{error:{message:"input is required",type:"invalid_request_error"}});
  }
  const requested = String(body.model || (protocol === "anthropic" ? "anthropic/claude" : "openai/gpt"));
  let lastError = "No upstream key available";
  for (const r of pool) {
    if (!available(r)) continue;
    const model = (requested === "openai/gpt" || requested === "anthropic/claude" ||
      requested === "codegod-auto" || requested === "codegod-fast" || requested === "free-auto")
      ? r.model
      : (requested.includes("/") ? requested.slice(requested.indexOf("/")+1) : r.model);
    const outgoing = {...body, model};
    try {
      const result = await upstreamFetch(r,r.url,outgoing,req,protocol);
      const upstream = result.response;
      if (!upstream.ok) {
        const detail = safeError(await upstream.text());
        lastError = `${label} HTTP ${upstream.status}: ${detail}`;
        clearTimeout(result.timer);
        if (retryStatus(upstream.status) || [401,402,403].includes(upstream.status)) {
          cool(r,upstream.status===429?60000:COOLDOWN);
          continue;
        }
        stats.failures++;
        stats.lastError = lastError;
        return send(res,upstream.status, protocol === "anthropic"
          ? {type:"error",error:{type:"api_error",message:lastError}}
          : {error:{type:"upstream_error",message:lastError}});
      }
      stats.successes++;
      providerCounts[r.name] = (providerCounts[r.name] || 0)+1;
      logEvent({requestId,provider:label,model,endpoint:protocol==="anthropic"?"messages":"responses",status:200});
      return await passthrough(req,res,upstream,r,model,requestId,result.timer);
    } catch(e) {
      lastError = `${label}: ${safeError(e.message)}`;
      cool(r);
    }
  }
  stats.failures++;
  stats.lastError = lastError;
  return send(res,502, protocol === "anthropic"
    ? {type:"error",error:{type:"api_error",message:lastError}}
    : {error:{type:"upstream_error",message:lastError},request_id:requestId});
}

const dashboard = `<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><meta name="theme-color" content="#080d19">
<title>CODEGOD | AI Gateway</title><style>
:root{color-scheme:dark;--bg:#080d19;--panel:#111a2b;--line:#26344b;--muted:#91a1b9;--text:#edf3ff;--blue:#6d9cff;--green:#46d6a0;--red:#ff7185}
*{box-sizing:border-box}body{margin:0;background:radial-gradient(ellipse at 10% 0%,#14294a 0,transparent 38%),var(--bg);color:var(--text);font:14px Inter,system-ui,Arial;padding:24px}
main{max-width:1100px;margin:auto}.top{display:flex;align-items:center;justify-content:space-between;gap:12px;flex-wrap:wrap}
.brand{font-size:22px;font-weight:800;letter-spacing:.12em}.brand span{color:var(--blue)}.sub{color:var(--muted);margin-top:6px}
.pill{border:1px solid #245b4c;color:var(--green);padding:7px 11px;border-radius:30px;font-size:12px}
.grid{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:12px;margin:22px 0}
.card{background:linear-gradient(145deg,#152138,#101827);border:1px solid var(--line);border-radius:15px;padding:17px;min-width:0}
.k{color:var(--muted);font-size:12px}.v{font-size:27px;font-weight:750;margin-top:8px;overflow-wrap:anywhere}
.section{margin-top:14px}.section h2{font-size:14px;letter-spacing:.04em;margin:0 0 14px}
.endpoint{font:13px ui-monospace,monospace;color:#c4d6ff;overflow-wrap:anywhere}
.row{display:flex;justify-content:space-between;align-items:center;gap:12px;padding:12px 0;border-bottom:1px solid var(--line)}
.row:last-child{border:0}.muted{color:var(--muted)}.ready{color:var(--green)}.cool{color:var(--red)}
button{background:#315fba;color:white;border:0;border-radius:9px;padding:10px 14px;font-weight:650}
.cols{display:grid;grid-template-columns:1fr 1fr;gap:14px}
@media(max-width:700px){body{padding:15px}.grid{grid-template-columns:repeat(2,minmax(0,1fr))}.cols{grid-template-columns:1fr}.v{font-size:23px}}
</style></head><body><main>
<div class="top"><div><div class="brand">CODEGOD <span>GATEWAY</span></div><div class="sub">AI orchestration · protocol gateway · provider resilience</div></div><div class="pill" id="state">CHECKING STATUS</div></div>
<div class="card section"><div class="k">LOCAL GATEWAY</div><div class="endpoint">http://127.0.0.1:${PORT}</div><div class="sub">OpenAI: /v1 · Anthropic: /v1/messages</div></div>
<div class="grid">
<div class="card"><div class="k">TOTAL REQUESTS</div><div class="v" id="req">—</div></div>
<div class="card"><div class="k">SUCCESSFUL</div><div class="v ready" id="ok">—</div></div>
<div class="card"><div class="k">FAILED</div><div class="v cool" id="fail">—</div></div>
<div class="card"><div class="k">IN FLIGHT</div><div class="v" id="flight">—</div></div></div>
<div class="cols">
<div class="card section"><h2>PROVIDER HEALTH</h2><div id="providers" class="muted">Loading providers…</div></div>
<div class="card section"><h2>API INTERFACES</h2>
<div class="row"><span>OpenAI Chat Completions</span><b class="ready">ACTIVE</b></div>
<div class="row"><span>OpenAI Responses endpoint</span><b class="ready">AVAILABLE</b></div>
<div class="row"><span>Anthropic Messages endpoint</span><b class="ready">AVAILABLE</b></div>
<div class="row"><span>Model discovery</span><b class="ready">ACTIVE</b></div>
<div class="row"><span>Request audit log</span><b class="ready">ACTIVE</b></div></div></div>
<div class="card section"><div class="top"><h2>CONNECTION SETTINGS</h2><button onclick="refresh()">Refresh</button></div>
<div class="row"><span class="muted">OpenAI base URL</span><code class="endpoint">http://127.0.0.1:${PORT}/v1</code></div>
<div class="row"><span class="muted">Anthropic base URL</span><code class="endpoint">http://127.0.0.1:${PORT}</code></div>
<div class="row"><span class="muted">Authentication</span><b>Local gateway key</b></div>
<p class="muted">Configure upstream credentials in ~/.codegod-router/.env. Never enter upstream keys into this dashboard.</p></div>
</main><script>
async function refresh(){try{const r=await fetch('/status');if(!r.ok)throw Error();const d=await r.json();
document.getElementById('state').textContent='● OPERATIONAL';
document.getElementById('req').textContent=d.requests;document.getElementById('ok').textContent=d.successes;
document.getElementById('fail').textContent=d.failures;document.getElementById('flight').textContent=d.inFlight;
document.getElementById('providers').innerHTML=d.providers.map(p=>'<div class="row"><span>'+p.name+'</span><b class="'+(p.cooling?'cool':'ready')+'">'+(p.cooling?'COOLDOWN':'READY')+'</b></div>').join('')||'No providers configured';
}catch(e){document.getElementById('state').textContent='● UNAVAILABLE'}}
refresh();setInterval(refresh,5000);
</script></body></html>`;

const server = http.createServer(async (req,res) => {
  const url = new URL(req.url,"http://127.0.0.1");
  const route = url.pathname;
  res.setHeader("Access-Control-Allow-Origin","*");
  res.setHeader("Access-Control-Allow-Headers","Authorization,Content-Type,X-API-Key,Anthropic-Version,Anthropic-Beta");
  res.setHeader("Access-Control-Allow-Methods","GET,POST,OPTIONS");
  if (req.method === "OPTIONS") return res.writeHead(204).end();

  if (req.method === "GET" && route === "/dashboard") {
    res.writeHead(200,{"Content-Type":"text/html; charset=utf-8","Cache-Control":"no-store"});
    return res.end(dashboard);
  }
  if (req.method === "GET" && route === "/health") {
    return send(res,200,{status:"ok",version:"3.0.0",uptime:process.uptime(),inFlight:stats.inFlight});
  }
  if (req.method === "GET" && route === "/status") {
    const custom = loadCustomRoutes();
    const all = [...chatRoutes,...custom.chat,...nativeAnthropic,...custom.anthropic,...nativeOpenAI];
    return send(res,200,{
      ...stats, active:all.filter(available).length,
      providers:all.map(r=>({name:r.name,provider:r.provider,cooling:!available(r)}))
    });
  }

  const isAPI = route.startsWith("/v1/");
  if (!isAPI) return send(res,404,{error:{message:"Endpoint not found"}});
  if (!authOK(req)) return send(res,401,{error:{message:"Invalid local API key",type:"authentication_error"}});
  if (!rateOK(req)) return send(res,429,{error:{message:"Local rate limit exceeded",type:"rate_limit_error"}});
  if (stats.inFlight >= MAX_CONCURRENT) return send(res,503,{error:{message:"Gateway concurrency limit reached",type:"overloaded_error"}});
  if (req.method === "GET" && route === "/v1/models") {
    const custom = loadCustomRoutes();
    const data = [
      "free-auto","codegod-auto","codegod-fast","codegod-code",
      ...nativeAnthropic.map(()=> "anthropic/claude"),
      ...nativeOpenAI.map(()=> "openai/gpt"),
      ...custom.chat.map(r => r.model),
      ...custom.anthropic.map(r => r.model)
    ].filter((v,i,a)=>a.indexOf(v)===i).map(id=>({id,object:"model",owned_by:"codegod"}));
    return send(res,200,{object:"list",data});
  }
  if (req.method !== "POST" || ![
    "/v1/chat/completions","/v1/responses","/v1/messages"
  ].includes(route)) return send(res,404,{error:{message:"Unsupported API endpoint"}});
  stats.requests++;
  stats.lastRequest = new Date().toISOString();
  stats.inFlight++;
  const requestId = crypto.randomUUID();
  try {
    const body = await readBody(req);
    if (!body || typeof body !== "object" || Array.isArray(body))
      return send(res,400,{error:{message:"JSON object body required"}});
    if (route === "/v1/chat/completions") return await handleChat(req,res,body,requestId);
    if (route === "/v1/messages") return await handleNative(req,res,body,requestId,"anthropic");
    return await handleNative(req,res,body,requestId,"openai");
  } catch(e) {
    stats.failures++;
    const message = safeError(e.message);
    stats.lastError = message;
    logEvent({requestId,status:400,error:message});
    if (!res.headersSent) return send(res,400,{error:{message,type:"invalid_request_error"},request_id:requestId});
    if (!res.destroyed) res.destroy(e);
  } finally {
    stats.inFlight = Math.max(0,stats.inFlight-1);
  }
});

server.requestTimeout = TIMEOUT + 10000;
server.headersTimeout = 15000;
server.keepAliveTimeout = 5000;
server.on("clientError",(err,socket)=>{if(socket.writable)socket.end("HTTP/1.1 400 Bad Request\r\n\r\n");});
process.on("uncaughtException",err=>{console.error("[FATAL]",safeError(err.stack||err.message));});
process.on("unhandledRejection",err=>{console.error("[REJECTION]",safeError(err?.stack||err));});
function shutdown(signal) {
  console.log(`[SHUTDOWN] ${signal}`);
  server.close(()=>process.exit(0));
  setTimeout(()=>process.exit(1),10000).unref();
}
process.on("SIGTERM",()=>shutdown("SIGTERM"));
process.on("SIGINT",()=>shutdown("SIGINT"));

server.listen(PORT,"127.0.0.1",()=>{
  console.log("==============================================");
  console.log(" CODEGOD AI ROUTER V3 — ENTERPRISE GATEWAY");
  console.log("==============================================");
  console.log(`OpenAI API:   http://127.0.0.1:${PORT}/v1`);
  console.log(`Anthropic:    http://127.0.0.1:${PORT}/v1/messages`);
  console.log(`Dashboard:    http://127.0.0.1:${PORT}/dashboard`);
  console.log(`Chat routes:  ${[...chatRoutes, ...loadCustomRoutes().chat].map(r=>r.name).join(", ")}`);
  console.log(`Anthropic:    ${nativeAnthropic.length} key(s)`);
  console.log(`OpenAI:       ${nativeOpenAI.length} key(s)`);
  console.log("==============================================");
  if (!LOCAL_KEY) console.error("[SECURITY] LOCAL_API_KEY is missing; API access will be denied.");
});
