// POLAR AI COACH – reference backend proxy (Node.js >= 18, zero dependencies).
//
// Purpose: keep secrets OFF the phone in production.
//   POST /v1/chat/completions  -> forwards to OpenAI with the server-side OPENAI_API_KEY
//   POST /polar/token          -> exchanges a Polar OAuth2 code using the server-side client secret
//   GET  /health               -> liveness
//
// Required env: APP_TOKEN (shared secret the app sends as "Authorization: Bearer <APP_TOKEN>"),
//               OPENAI_API_KEY, POLAR_CLIENT_ID, POLAR_CLIENT_SECRET, POLAR_REDIRECT_URI.
// Optional env: PORT (8787), ALLOWED_MODELS (comma list, default "gpt-4o-mini"), MAX_BODY_KB (64).
//
// Deploy behind HTTPS (e.g. Cloud Run, Fly.io, Render, a VPS with Caddy). Nothing is logged except status codes.

import http from "node:http";
import { timingSafeEqual } from "node:crypto";

const PORT = Number(process.env.PORT || 8787);
const APP_TOKEN = process.env.APP_TOKEN || "";
const ALLOWED_MODELS = (process.env.ALLOWED_MODELS || "gpt-4o-mini").split(",").map((s) => s.trim());
const MAX_BODY = Number(process.env.MAX_BODY_KB || 64) * 1024;
const RATE = { windowMs: 60_000, max: 20 };
const hits = new Map();

if (!APP_TOKEN || APP_TOKEN.length < 24) {
  console.error("APP_TOKEN must be set (>= 24 chars).");
  process.exit(1);
}

function authorized(req) {
  const h = req.headers["authorization"] || "";
  const got = Buffer.from(h.replace(/^Bearer\s+/i, ""));
  const exp = Buffer.from(APP_TOKEN);
  return got.length === exp.length && timingSafeEqual(got, exp);
}

function rateLimited(ip) {
  const now = Date.now();
  const arr = (hits.get(ip) || []).filter((t) => now - t < RATE.windowMs);
  arr.push(now);
  hits.set(ip, arr);
  return arr.length > RATE.max;
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    let size = 0;
    const chunks = [];
    req.on("data", (c) => {
      size += c.length;
      if (size > MAX_BODY) { reject(Object.assign(new Error("too large"), { status: 413 })); req.destroy(); return; }
      chunks.push(c);
    });
    req.on("end", () => resolve(Buffer.concat(chunks).toString("utf8")));
    req.on("error", reject);
  });
}

function send(res, status, obj) {
  res.writeHead(status, { "content-type": "application/json", "cache-control": "no-store" });
  res.end(typeof obj === "string" ? obj : JSON.stringify(obj));
}

async function chat(body, res) {
  const req = JSON.parse(body);
  if (!ALLOWED_MODELS.includes(req.model)) req.model = ALLOWED_MODELS[0];
  const payload = {
    model: req.model,
    temperature: typeof req.temperature === "number" ? Math.min(Math.max(req.temperature, 0), 1) : 0.2,
    messages: Array.isArray(req.messages) ? req.messages.slice(-12) : [],
    store: false,
  };
  const r = await fetch("https://api.openai.com/v1/chat/completions", {
    method: "POST",
    headers: { "content-type": "application/json", authorization: `Bearer ${process.env.OPENAI_API_KEY}` },
    body: JSON.stringify(payload),
  });
  send(res, r.status, await r.text());
}

async function polarToken(body, res) {
  const { code } = JSON.parse(body);
  if (!code) return send(res, 400, { error: "missing code" });
  const basic = Buffer.from(`${process.env.POLAR_CLIENT_ID}:${process.env.POLAR_CLIENT_SECRET}`).toString("base64");
  const r = await fetch("https://polarremote.com/v2/oauth2/token", {
    method: "POST",
    headers: {
      authorization: `Basic ${basic}`,
      "content-type": "application/x-www-form-urlencoded",
      accept: "application/json;charset=UTF-8",
    },
    body: new URLSearchParams({ grant_type: "authorization_code", code, redirect_uri: process.env.POLAR_REDIRECT_URI }),
  });
  send(res, r.status, await r.text());
}

http.createServer(async (req, res) => {
  try {
    if (req.method === "GET" && req.url === "/health") return send(res, 200, { ok: true });
    if (!authorized(req)) return send(res, 401, { error: "unauthorized" });
    if (rateLimited(req.socket.remoteAddress || "?")) return send(res, 429, { error: "rate limited" });
    if (req.method !== "POST") return send(res, 405, { error: "method" });
    const body = await readBody(req);
    if (req.url === "/v1/chat/completions") return await chat(body, res);
    if (req.url === "/polar/token") return await polarToken(body, res);
    send(res, 404, { error: "not found" });
  } catch (e) {
    send(res, e.status || 500, { error: e.status ? e.message : "internal" });
  } finally {
    console.log(`${req.method} ${req.url} -> ${res.statusCode}`);
  }
}).listen(PORT, () => console.log(`proxy listening on :${PORT}`));
