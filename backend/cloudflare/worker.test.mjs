// Local test of the Worker with a mocked OpenAI (Node 18+ has fetch/Request/Response).
const mod = await import(new URL("./worker.js", import.meta.url));
const w = mod.default;
const env = { APP_TOKEN: "x".repeat(30), OPENAI_API_KEY: "sk-test", ALLOWED_MODELS: "gpt-4o-mini" };
let captured = null;
globalThis.fetch = async (url, init) => { captured = { url, init }; return new Response(JSON.stringify({ choices: [{ message: { role: "assistant", content: "ok" } }] }), { status: 200 }); };
const call = (path, { method = "POST", token, body } = {}) => w.fetch(new Request("https://w.example" + path, {
  method, headers: token ? { authorization: "Bearer " + token } : {}, body: method === "POST" ? JSON.stringify(body ?? {}) : undefined }), env);
const results = [];
const check = (name, cond) => { results.push(`${cond ? "PASS" : "FAIL"} ${name}`); };
check("health", (await call("/health", { method: "GET" })).status === 200);
check("no token -> 401", (await call("/v1/chat/completions", { body: {} })).status === 401);
check("wrong token -> 401", (await call("/v1/chat/completions", { token: "y".repeat(30) })).status === 401);
check("empty messages -> 400", (await call("/v1/chat/completions", { token: env.APP_TOKEN, body: { messages: [] } })).status === 400);
const r = await call("/v1/chat/completions", { token: env.APP_TOKEN, body: { model: "gpt-5-expensive", messages: [{ role: "system", content: "s" }, { role: "user", content: "q" }, { role: "tool", content: "x" }], temperature: 5 } });
const sent = JSON.parse(captured.init.body);
check("chat proxied 200", r.status === 200);
check("server key used", captured.init.headers.authorization === "Bearer sk-test");
check("model forced to allowlist", sent.model === "gpt-4o-mini");
check("bad roles stripped", sent.messages.length === 2);
check("temperature clamped", sent.temperature === 1);
check("store false", sent.store === false);
check("unknown path -> 404", (await call("/x", { token: env.APP_TOKEN })).status === 404);
check("polar not configured -> 500", (await call("/polar/token", { token: env.APP_TOKEN, body: { code: "c" } })).status === 500);
console.log(results.join("\n"));
if (results.some((r) => r.startsWith("FAIL"))) process.exit(1);
