# Architektura POLAR AI COACH

```
┌─────────────────────────── :app (Android) ───────────────────────────┐
│ UI (Jetpack Compose, Material 3)                                      │
│   ui/screens: Dzisiaj · Aktywność · Sen · Regeneracja · AI Coach      │
│               Raporty · Ustawienia · Dostępność danych                │
│   ui/components: StatTile, SectionCard, TrendChart (z pasem normy),   │
│                  HypnogramChart, HeartRateDayChart, Gauge, StageBar   │
│ ViewModel (MVVM): HealthViewModel, CoachViewModel                     │
│─────────────────────────────────────────────────────────────────────│
│ data/                                                                 │
│   remote/polar  PolarAuth (OAuth2), AccessLinkApi (Retrofit),         │
│                 PolarParsers, PolarAccessLinkSource : HealthDataSource│
│   remote/ai     OpenAiCompatibleClient : LlmClient (OpenAI / proxy)   │
│   local         Room + SQLCipher (szyfrowana baza)                    │
│   security      KeystoreCipher (AES-256-GCM, Android Keystore),       │
│                 SecureStore (tokeny, klucze, hasło bazy)              │
│   sync          SyncWorker (WorkManager, okresowo + na żądanie)       │
│   repository    HealthRepository → Flow<HealthSnapshot>               │
└───────────────────────────────┬──────────────────────────────────────┘
                                │ zależy od
┌───────────────────────────── :domain (czysty Kotlin/JVM) ────────────┐
│ model     DailyActivity, SleepNight, NightlyRecharge, HeartRateDay,   │
│           Exercise, CardioLoadDay, DataAvailability, HealthSnapshot   │
│ source    HealthDataSource (interfejs dla Polar / Garmin / Oura /     │
│           Health Connect w przyszłości)                               │
│ analytics Stats (mediana, MAD, regresja), BaselineCalculator,         │
│           TrendAnalyzer, Sleep/Activity/RecoveryAnalyzer,             │
│           AnomalyDetector, ReportGenerator                            │
│ coach     CoachContextBuilder (kontekst faktów dla LLM),              │
│           RuleBasedCoach (offline), LlmClient (interfejs)             │
└──────────────────────────────────────────────────────────────────────┘
```

## Zasady projektowe

* **Brak fałszywych danych.** Każde pole domenowe jest nullable. `null` = „źródło nie dostarczyło”. UI pokazuje „brak danych”.
* **Własna norma.** Mediana z poprzednich 30 dni (bez ocenianego dnia), min. 7 punktów; odchylenie = 1.4826·MAD
  (odporne na pojedyncze skrajne noce). Anomalia: |z| ≥ 2. Sygnał obciążenia: |z| ≥ 1.5.
* **Trend.** Regresja liniowa; „rosnący/malejący” tylko gdy zmiana ≥ 5% średniej i R² ≥ 0.1, inaczej „stabilny”.
* **Regularność snu.** Odchylenie standardowe godziny zaśnięcia/pobudki (z ciągłością przez północ):
  ≤ 30 min wysoka, ≤ 60 min umiarkowana, > 60 min niska.
* **Fakty vs przypuszczenia.** Każdy wniosek ma typ: FAKT / PRZYPUSZCZENIE / SUGESTIA / BRAK DANYCH.
* **Bez diagnoz.** Sygnały obciążenia są opisowe; teksty nie sugerują chorób.
* **Rozszerzalność.** Nowe urządzenie = nowa implementacja `HealthDataSource` zapisująca do tych samych tabel (kolumna `sourceId`).

## AI

* `RuleBasedCoach` działa zawsze, offline, deterministycznie (rozpoznaje intencje: zmęczenie, sen, regeneracja, aktywność, zmiany 30 dni).
* `LlmClient` jest używany tylko gdy: tryb AI ≠ lokalny **i** użytkownik wyraził zgodę **i** konfiguracja jest kompletna.
* Do modelu trafia wyłącznie tekstowy kontekst agregatów (`CoachContextBuilder`) – bez identyfikatorów, tokenów i surowych próbek.
* Produkcja: aplikacja → **backend proxy** (`/backend`) → OpenAI. Klucz OpenAI i Client Secret Polar są tylko na serwerze.

## Bezpieczeństwo i prywatność

| Element | Rozwiązanie |
|---|---|
| Baza danych | SQLCipher AES-256, losowe 32-bajtowe hasło |
| Hasło bazy, token Polar, Client Secret, klucz AI | AES-256-GCM, klucz w Android Keystore |
| Backup / transfer urządzenia | wyłączone (`allowBackup=false`, `data_extraction_rules`) |
| Ruch sieciowy | tylko HTTPS (`network_security_config`), logi HTTP bez nagłówków i treści |
| OAuth | parametr `state` (ochrona CSRF), Custom Tabs |
| Odłączenie Polar | `DELETE /v3/users/{id}` + usunięcie tokenu |
| Usunięcie danych | czyszczenie wszystkich tabel, sekretów i ustawień |
| Udostępnianie | tylko systemowy arkusz „Udostępnij” po kliknięciu użytkownika |
