# Backend pośredniczący AI – POLAR AI COACH

Po co: **klucz OpenAI nie trafia do telefonu.** Aplikacja zna tylko adres backendu i token aplikacji (`APP_TOKEN`);
klucz OpenAI jest sekretem po stronie serwera. Backend przepuszcza wyłącznie zapytania czatu, wymusza dozwolony model,
odrzuca nieznane role wiadomości i wyłącza zapisywanie rozmów po stronie OpenAI (`store: false`).

Dwie wersje, ten sam protokół:

| Plik | Gdzie |
|---|---|
| `cloudflare/worker.js` | **Cloudflare Workers** – zalecane, darmowe, wdrożenie z przeglądarki |
| `server.mjs` | dowolny serwer z Node.js ≥ 18 (VPS, Cloud Run, Render…) |

## Wdrożenie na Cloudflare (z telefonu lub komputera, ok. 10 min)

### 1. Klucz OpenAI
1. https://platform.openai.com → zaloguj się → **Billing**: doładuj konto (np. 5 USD; API jest płatne osobno od ChatGPT Plus).
2. **API keys → Create new secret key** → skopiuj klucz `sk-…` (pokazywany tylko raz).
3. Zalecane: w **Limits** ustaw miesięczny limit wydatków.

### 2. Token aplikacji
W aplikacji: **⚙ → AI Coach → „Własny backend pośredniczący” → „Wygeneruj token i skopiuj”**.
Token trafia do schowka i jednocześnie zostaje w polu „Token aplikacji (APP_TOKEN)”. Zapisz go na chwilę w notatce.

### 3. Worker
1. https://dash.cloudflare.com → załóż darmowe konto / zaloguj się.
2. **Compute (Workers) → Workers & Pages → Create → Create Worker** (szablon „Hello World”) → nazwa np. `polar-ai-coach-proxy` → **Deploy**.
3. **Edit code** → usuń całą zawartość edytora → wklej zawartość pliku
   [`backend/cloudflare/worker.js`](cloudflare/worker.js) (na GitHubie przycisk „Raw” → zaznacz wszystko → kopiuj) → **Deploy**.
4. Worker → **Settings → Variables and Secrets → Add**:
   * `OPENAI_API_KEY` – typ **Secret** – klucz `sk-…`
   * `APP_TOKEN` – typ **Secret** – token z kroku 2
   * (opcjonalnie) `ALLOWED_MODELS` – typ Text – np. `gpt-4o-mini`
   → **Deploy**.
5. Skopiuj adres workera, np. `https://polar-ai-coach-proxy.twoja-nazwa.workers.dev`.
   Test w przeglądarce: `…workers.dev/health` powinno pokazać `{"ok":true}`.

### 4. Aplikacja
**⚙ → AI Coach**:
* tryb **„Własny backend pośredniczący”**,
* **URL backendu**: adres z kroku 3.5,
* **Token aplikacji**: ten sam co `APP_TOKEN`,
* **Model**: `gpt-4o-mini` (musi być na liście `ALLOWED_MODELS`, inaczej backend użyje pierwszego dozwolonego),
* **„Zapisz i testuj połączenie”** → komunikat „Połączenie działa…”,
* włącz **zgodę na wysyłanie zagregowanych statystyk** – bez niej AI Coach działa tylko lokalnie.

## Co jest wysyłane do OpenAI
Tylko tekstowe podsumowanie: średnie 7/30/90 dni, trendy, odchylenia od normy, anomalie, fakty SleepWise.
**Nie** są wysyłane: identyfikator Polar, tokeny, e-mail, surowe próbki tętna, hipnogramy.

## Kody błędów
| Kod | Znaczenie |
|---|---|
| 401 | zły `APP_TOKEN` w aplikacji lub w Cloudflare |
| 500 `OPENAI_API_KEY not configured` | brak sekretu w Cloudflare |
| 429 (z OpenAI) | brak środków na koncie OpenAI lub limit zapytań |

## Testy
`node backend/cloudflare/worker.test.mjs` – uruchamiane też w GitHub Actions (OpenAI jest mockowane).
