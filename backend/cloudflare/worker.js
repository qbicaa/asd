// POLAR AI COACH – backend pośredniczący (Cloudflare Workers, bez zależności).
//
// Telefon wysyła: Authorization: Bearer <APP_TOKEN>
// Worker dokleja klucz OpenAI (sekret OPENAI_API_KEY) i przekazuje zapytanie dalej.
//
// Sekrety (Workers → Settings → Variables and Secrets, typ "Secret"):
//   APP_TOKEN        – losowy ciąg min. 24 znaki (aplikacja potrafi go wygenerować)
//   OPENAI_API_KEY   – klucz z platform.openai.com
// Zmienne opcjonalne (typ "Text"):
//   ALLOWED_MODELS   – np. "gpt-4o-mini,gpt-4.1-mini" (domyślnie gpt-4o-mini)
//   POLAR_CLIENT_ID, POLAR_CLIENT_SECRET (Secret), POLAR_REDIRECT_URI – dla /polar/token
//
// Endpointy:
//   GET  /health
//   POST /v1/chat/completions   (format OpenAI Chat Completions)
//   POST /polar/token           {"code": "..."} – wymiana kodu OAuth Polar po stronie serwera

const MAX_BODY = 64 * 1024;
const MAX_MESSAGES = 12;

function json(status, obj) {
  return new Response(typeof obj === "string" ? obj : JSON.stringify(obj), {
    status,
    headers: { "content-type": "application/json", "cache-control": "no-store" },
  });
}

function safeEqual(a, b) {
  const x = new TextEncoder().encode(a);
  const y = new TextEncoder().encode(b);
  let diff = x.length ^ y.length;
  for (let i = 0; i < Math.max(x.length, y.length); i++) diff |= (x[i] ?? 0) ^ (y[i] ?? 0);
  return diff === 0;
}

async function readJson(request) {
  const text = await request.text();
  if (text.length > MAX_BODY) throw Object.assign(new Error("too large"), { status: 413 });
  try { return JSON.parse(text || "{}"); } catch { throw Object.assign(new Error("invalid json"), { status: 400 }); }
}

async function chat(request, env) {
  if (!env.OPENAI_API_KEY) return json(500, { error: "OPENAI_API_KEY not configured" });
  const req = await readJson(request);
  const allowed = (env.ALLOWED_MODELS || "gpt-4o-mini").split(",").map((s) => s.trim()).filter(Boolean);
  const model = allowed.includes(req.model) ? req.model : allowed[0];
  const messages = Array.isArray(req.messages)
    ? req.messages.slice(-MAX_MESSAGES)
        .filter((m) => m && ["system", "user", "assistant"].includes(m.role) && typeof m.content === "string")
        .map((m) => ({ role: m.role, content: m.content }))
    : [];
  if (messages.length === 0) return json(400, { error: "no messages" });
  const temperature = typeof req.temperature === "number" ? Math.min(Math.max(req.temperature, 0), 1) : 0.2;

  const r = await fetch("https://api.openai.com/v1/chat/completions", {
    method: "POST",
    headers: { "content-type": "application/json", authorization: `Bearer ${env.OPENAI_API_KEY}` },
    body: JSON.stringify({ model, messages, temperature, store: false }),
  });
  return new Response(await r.text(), { status: r.status, headers: { "content-type": "application/json", "cache-control": "no-store" } });
}

async function polarToken(request, env) {
  if (!env.POLAR_CLIENT_ID || !env.POLAR_CLIENT_SECRET) return json(500, { error: "Polar client not configured" });
  const { code } = await readJson(request);
  if (!code) return json(400, { error: "missing code" });
  const r = await fetch("https://polarremote.com/v2/oauth2/token", {
    method: "POST",
    headers: {
      authorization: "Basic " + btoa(`${env.POLAR_CLIENT_ID}:${env.POLAR_CLIENT_SECRET}`),
      "content-type": "application/x-www-form-urlencoded",
      accept: "application/json;charset=UTF-8",
    },
    body: new URLSearchParams({
      grant_type: "authorization_code",
      code,
      redirect_uri: env.POLAR_REDIRECT_URI || "polaraicoach://oauth2callback",
    }),
  });
  return new Response(await r.text(), { status: r.status, headers: { "content-type": "application/json", "cache-control": "no-store" } });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    try {
      if (request.method === "GET" && url.pathname === "/health") return json(200, { ok: true });
      if (!env.APP_TOKEN || env.APP_TOKEN.length < 24) return json(500, { error: "APP_TOKEN not configured (min 24 chars)" });
      const auth = (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, "");
      if (!safeEqual(auth, env.APP_TOKEN)) return json(401, { error: "unauthorized" });
      if (request.method !== "POST") return json(405, { error: "method not allowed" });
      if (url.pathname === "/v1/chat/completions") return await chat(request, env);
      if (url.pathname === "/polar/token") return await polarToken(request, env);
      return json(404, { error: "not found" });
    } catch (e) {
      return json(e.status || 500, { error: e.status ? e.message : "internal error" });
    }
  },
};
