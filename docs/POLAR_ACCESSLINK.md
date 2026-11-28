# ETAP 1 – Analiza możliwości Polar AccessLink dla Polar Loop

## Źródła i stopień weryfikacji

| Źródło | Status |
|---|---|
| Oficjalny klient Polar `polarofficial/accesslink-example-python` (kod źródłowy) | **odczytany** – potwierdza URL-e OAuth2, base URL, rejestrację, transakcje, `/v3/exercises`, `/v3/users/sleep`, `/v3/users/nightly-recharge` |
| Dokumentacja `https://www.polar.com/accesslink-api/` | **niedostępna ze środowiska budowania** (blokada sieci) – nazwy pól potwierdzone pośrednio |
| Klient open-source `StuMason/polar-flow` (pełne pokrycie v3) | **odczytany** – ścieżki `/v3/users/activities`, `continuous-heart-rate`, `cardio-load`, `sleepwise`, `biosensing/*`, nazwy pól |
| Strony produktowe Polar Loop (2025) | potwierdzają: tętno 24/7, HRV nocne, Sleep (fazy), Nightly Recharge, automatyczne wykrywanie treningu, obciążenie treningowe. **Brak potwierdzenia** temperatury skóry, SpO2, EKG |

**Wniosek:** aplikacja nie zakłada dostępności żadnego typu danych. Każdy endpoint jest sprawdzany na żywo podczas synchronizacji,
a wynik jest widoczny na ekranie *Ustawienia → Dostępność danych*. Brakujące dane są pokazywane jako „brak danych”.

## Wynik pomiaru na prawdziwym koncie (Polar Loop, 28.11.2026)

Pierwsza synchronizacja z rzeczywistym kontem Polar Flow i opaską Polar Loop:

| Typ danych | Wynik | Uwagi |
|---|---|---|
| Aktywność dzienna | ✅ 76 dni | zapytanie o 90 dni |
| Sen | ✅ 24 noce | limit API 28 nocy |
| Nightly Recharge / HRV | ✅ 23 noce | |
| Tętno 24/7 | ⚠️ 2 dni z 28 odpytanych | od v0.2.0: ponawianie brakujących dni + kody HTTP per dzień na ekranie Dostępność danych |
| Treningi | pusta odpowiedź | brak treningów w oknie 30 dni lub tylko treningi po rejestracji klienta |
| Cardio Load | ✅ 28 dni | |
| SleepWise (czujność) | ✅ 17 rekordów | **dostępne na Loop** – od v0.2.0 analizowane (czujność, okno snu, zgodność z oknem) |
| Temperatura skóry | ❌ pusta odpowiedź | |
| SpO2 | ❌ pusta odpowiedź | |
| EKG | ❌ pusta odpowiedź | |

Redirect URI `polaraicoach://oauth2callback` został zaakceptowany przez panel Polar, a autoryzacja przez Custom Tab wróciła do aplikacji.

## OAuth2 (Authorization Code)

| Krok | Wartość |
|---|---|
| Autoryzacja | `GET https://flow.polar.com/oauth2/authorization?response_type=code&client_id=…&redirect_uri=…&scope=accesslink.read_all&state=…` |
| Token | `POST https://polarremote.com/v2/oauth2/token`, nagłówek `Authorization: Basic base64(client_id:client_secret)`, body `grant_type=authorization_code&code=…&redirect_uri=…` |
| Odpowiedź | `access_token`, `token_type`, `expires_in`, `x_user_id` |
| Refresh token | **brak** – token jest długoterminowy; odwołanie przez `DELETE /v3/users/{user-id}` |
| Rejestracja | `POST /v3/users` z `{"member-id": "…"}` – wymagana przed pobieraniem danych; `409` = już zarejestrowany |

## Endpointy używane przez aplikację (wszystkie nietransakcyjne – odczyt nie „zużywa” danych)

| Typ danych | Endpoint | Okno danych | Polar Loop |
|---|---|---|---|
| Aktywność dzienna | `GET /v3/users/activities?from=&to=` | max 28 dni na zapytanie | oczekiwane |
| Sen | `GET /v3/users/sleep` → `{"nights":[…]}` | ostatnie 28 nocy | oczekiwane |
| Nightly Recharge | `GET /v3/users/nightly-recharge` → `{"recharges":[…]}` | ostatnie 28 nocy | oczekiwane |
| Tętno 24/7 | `GET /v3/users/continuous-heart-rate/{date}` | po jednym dniu | oczekiwane |
| Treningi | `GET /v3/exercises` | ostatnie 30 dni | jeśli zarejestrowane |
| Cardio Load | `GET /v3/users/cardio-load` | ok. 28 dni | zależne od treningów |
| SleepWise | `GET /v3/users/sleepwise/alertness` | – | **sprawdzane** |
| Temperatura skóry | `GET /v3/users/biosensing/skintemperature` | – | **sprawdzane** |
| SpO2 / EKG | `GET /v3/users/biosensing/spo2`, `/ecg` | – | **sprawdzane** (raczej niedostępne) |

Endpointy transakcyjne (`activity-transactions`, `exercise-transactions`) nie są używane: według zewnętrznych źródeł zostały
oznaczone jako przestarzałe w 2025 r., a do tego usuwają dane po zatwierdzeniu transakcji.

## Kluczowe pola

* **Sen:** `sleep_start_time`, `sleep_end_time`, `light_sleep`, `deep_sleep`, `rem_sleep`, `unrecognized_sleep_stage` (s),
  `continuity`, `continuity_class`, `sleep_score`, `sleep_charge`, `total/short/long_interruption_duration`, `sleep_cycles`,
  `hypnogram` (`"HH:mm": 0 WAKE / 1 REM / 2–3 LIGHT / 4 DEEP / 5 UNKNOWN`), `heart_rate_samples` (`"HH:mm": bpm`).
* **Nightly Recharge:** `heart_rate_avg`, `beat_to_beat_avg`, `heart_rate_variability_avg` (RMSSD, ms), `breathing_rate_avg`,
  `nightly_recharge_status` (1–6), `ans_charge` (−10…+10), `ans_charge_status`.
* **Aktywność:** `steps`, `calories`, `active-calories`, `active-duration` / `inactive-duration` (ISO 8601), `daily-activity`,
  `distance-from-steps`, `inactivity-alert-count`.
* **Tętno ciągłe:** `heart_rate_samples: [{heart_rate, sample_time "HH:mm:ss"}]`.
* **Cardio load:** `cardio_load`, `strain`, `tolerance`, `cardio_load_ratio`, `cardio_load_status`.

Parser jest tolerancyjny: akceptuje zarówno `snake_case`, jak i `kebab-case` (źródła różnią się zapisem pól Nightly Recharge),
a brakujące pola pozostają `null` (nigdy `0`).

## Obsługa błędów

| Kod | Zachowanie |
|---|---|
| 200 | zapis danych |
| 204 / 404 | „brak danych” dla danego typu |
| 401 | token odwołany → przerwanie synchronizacji, usunięcie tokenu, prośba o ponowne połączenie |
| 403 | brak zgody na dany typ danych (zgody w Polar Flow) → status „Brak zgody” |
| 429 | limit zapytań → przerwanie, ponowienie przez WorkManager z wykładniczym opóźnieniem (nagłówek `RateLimit-Reset`) |
| 5xx / sieć | błąd typu danych, pozostałe typy są pobierane dalej |

## Czego NIE wiemy na pewno (do potwierdzenia na Twoim koncie)

1. Czy Polar akceptuje redirect URI ze schematem `polaraicoach://`. Jeśli panel admin go odrzuci – użyj adresu `https://…`
   i funkcji „wklej adres przekierowania” w Ustawieniach.
2. Czy `/v3/users/activities` zwraca dane starsze niż 28 dni (zewnętrzne źródła mówią o 365 dniach) – aplikacja próbuje 90 dni
   i przerywa przy błędzie 400.
3. Które endpointy biosensing / SleepWise zwracają dane dla Polar Loop – wynik zobaczysz na ekranie *Dostępność danych*.
