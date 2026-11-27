# POLAR AI COACH (Android)

Osobisty, **analityczny** asystent snu, aktywności i regeneracji dla opaski **Polar Loop** (model bez ekranu).
Dane pochodzą z oficjalnego **Polar AccessLink API v3**, są analizowane lokalnie (norma osobista, trendy, anomalie,
raporty), a opcjonalny moduł AI odpowiada na pytania wyłącznie na podstawie Twoich danych.

> Niezależny projekt, nie jest produktem Polar Electro. Aplikacja nie stawia diagnoz medycznych.

## Status (uczciwie)

| Element | Stan |
|---|---|
| Moduł `:domain` (analityka, raporty, coach offline) | ✅ kompiluje się, **11/11 testów jednostkowych przechodzi** |
| Backend proxy (`/backend`) | ✅ uruchomiony lokalnie, routing/autoryzacja sprawdzone (bez prawdziwych kluczy) |
| Moduł `:app` (Android, UI, Room, OAuth, sync) | ⚠️ kod kompletny, **jeszcze nieskompilowany** – środowisko, w którym powstał, nie ma dostępu do Android SDK / Google Maven. Kompilację i APK wykonuje workflow GitHub Actions (`.github/workflows/android.yml`) |
| Synchronizacja z prawdziwym kontem Polar | ❌ **nieprzetestowana** – wymaga Twoich danych klienta AccessLink i konta Polar Flow |

## Funkcje

* **Dzisiaj** – kroki, kalorie, czas aktywności, dystans, sen ostatniej nocy, tętno nocne, min. tętno dobowe, HRV,
  poziom sygnałów obciążenia, ostatnia synchronizacja, „na co zwrócić uwagę”.
* **Aktywność** – wykresy 7/30/90 dni z celem i pasem normy, dni z celem, porównanie tydzień-do-tygodnia, trend,
  wzorzec dni tygodnia, lista treningów (HR, load, dystans).
* **Sen** – sleep score, efektywność, hipnogram, fazy, przerwy, ciągłość, regularność zasypiania i pobudki (SD), trendy 30/90 dni.
* **Regeneracja** – Nightly Recharge (ANS charge, status), HRV i tętno nocne względem normy (z-score), oddech,
  cardio load (strain/tolerance), tętno 24/7, sygnały obciążenia (opisowe, bez diagnoz).
* **AI Coach** – czat; tryb lokalny (zawsze dostępny) lub LLM (OpenAI / własny backend) po wyrażeniu zgody.
  Odpowiedzi dzielone na: *Fakty · Możliwe interpretacje · Proponowane działania · Ograniczenia danych*.
* **Raporty** – dzienny / tygodniowy / miesięczny, porównanie z poprzednim okresem, anomalie, braki danych,
  podsumowanie AI, udostępnianie tylko na żądanie.
* **Dostępność danych** – na żywo sprawdza, które typy danych AccessLink faktycznie zwraca dla Twojego Polar Loop.

## Co musisz przygotować

1. **Konto Polar Flow** z sparowanym Polar Loop i zsynchronizowanymi danymi (aplikacja Polar Flow na telefonie).
2. **Klient AccessLink** na <https://admin.polaraccesslink.com/> (logowanie kontem Polar):
   * utwórz klienta, zapisz **Client ID** i **Client Secret**,
   * ustaw **Redirect URL** = `polaraicoach://oauth2callback`
     (jeśli panel nie przyjmie schematu niestandardowego – podaj adres `https://…`, a po logowaniu wklej adres z paska
     przeglądarki w *Ustawienia → Adres przekierowania*).
3. Uprawnienia: aplikacja potrzebuje tylko `INTERNET` i `ACCESS_NETWORK_STATE`. Zakres OAuth: `accesslink.read_all`.
   Podczas logowania Polar poprosi o zgody na udostępnianie danych – bez nich część endpointów zwróci 403.
4. (Opcjonalnie) AI: klucz OpenAI (tylko do testów) **albo** własny backend z `/backend`.

## Budowanie APK

### GitHub Actions (zalecane)
Każdy push uruchamia `Android build`: testy → `assembleDebug` + `assembleRelease` → APK w zakładce *Actions → Artifacts*
(`polar-ai-coach-debug-apk`, `polar-ai-coach-release-apk`). Wersja release bez `keystore.properties` jest podpisana kluczem debug.

### Lokalnie (Android Studio Ladybug+ / JDK 17)
```bash
./gradlew :domain:test :app:testDebugUnitTest
./gradlew :app:assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
Własny podpis release: utwórz `keystore.properties` (poza repozytorium):
```
storeFile=../polar-release.jks
storePassword=…
keyAlias=polar
keyPassword=…
```

### Instalacja na telefonie
Pobierz APK → otwórz na telefonie → zezwól na instalację z tego źródła. Następnie: *Dzisiaj → ⚙ Ustawienia* → wpisz
Client ID / Secret → **Połącz z Polar** → zaloguj się → pierwsza synchronizacja pobierze do 90 dni aktywności i 28 nocy.

## Backend proxy (produkcja)
```bash
cd backend && cp .env.example .env   # uzupełnij
APP_TOKEN=… OPENAI_API_KEY=… node server.mjs
```
W aplikacji: *Ustawienia → AI Coach → Własny backend*, URL `https://twoj-serwer`, token = `APP_TOKEN`.
Endpoint `/polar/token` pozwala też przenieść wymianę kodu OAuth (Client Secret) na serwer.

## Dokumentacja
* [docs/POLAR_ACCESSLINK.md](docs/POLAR_ACCESSLINK.md) – Etap 1: możliwości API dla Polar Loop, endpointy, pola, błędy
* [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) – architektura, algorytmy analityczne, bezpieczeństwo

## Stos
Kotlin 2.0 · Jetpack Compose (Material 3) · MVVM + moduł domenowy · Room + SQLCipher · WorkManager · Retrofit/OkHttp ·
kotlinx.serialization · Android Keystore · Custom Tabs · minSdk 26 / targetSdk 35.
