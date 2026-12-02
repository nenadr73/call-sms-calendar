# Call & SMS Calendar (Call & SMS Kalendar)

[🇷🇸 Srpski](#srpski) | [🇬🇧 English](#english)

---

<a id="srpski"></a>
## 🇷🇸 Srpski

Lagana Android (Kotlin) aplikacija za automatsko beleženje dolaznih, odlaznih, propuštenih i odbijenih poziva, kao i dolaznih i odlaznih SMS poruka u izabrani Google kalendar na telefonu — bez eksternih servera, naloga trećih strana ili složenih API podešavanja.

### Funkcionalnosti

- **Pozivi:** beleži dolazne (`📞`), odlazne (`📤`), propuštene (`❌`) i odbijene (`🚫`) pozive, sa tačnim trajanjem razgovora (odnosno 5 min za propuštene/odbijene) i imenom kontakta iz imenika.
- **SMS poruke:** beleži primljene i poslate SMS poruke (`💬`), uz opciju uključivanja kompletnog teksta poruke u opis događaja.
- **Izbor ciljnog kalendara:** podržava bilo koji upisivi kalendar na telefonu (prioritet imaju Google kalendari), sa oznakom `[SYNC OFF]` ako je sinhronizacija isključena, automatskim uključivanjem `SYNC_EVENTS = 1` i dugmetom **Osveži**.
- **Period provere unazad (1–365 dana):** brzi tasteri (`7d`, `30d`, `90d`) ili ručni unos broja dana.
- **Zaštita od Google Calendar rate-limita:** sinhronizuje **najnovije događaje prvo** (`DATE DESC`) i upisuje najviše **30 događaja po sinhronizaciji**, kako masovan uvoz istorije ne bi zaglavio Androidov Google Calendar Sync Adapter. Stariji događaji se automatski dopunjuju u sledećim ciklusima.
- **Pametna deduplikacija:** sprečava dupliranje događaja pomoću `[log_id:...]` oznake, filtera `DELETED = 0` i 10-sekundnog prozora za Dual-SIM duple SMS poruke.
- **Automatska sinhronizacija u pozadini:** `BroadcastReceiver` okida sinhronizaciju po završetku poziva i prijemu SMS-a, dok `WorkManager` radi periodičnu sinhronizaciju na svakih 15 minuta (uključujući i nakon restarta telefona).
- **Ugrađena dijagnostika:** čuva istoriju do **500 redova** (`[Ručno]`, `[Otvaranje]`, `[Pozadina]`), sa detaljnim brojačima, proverom upisa u bazu i dugmetom za brisanje loga.

### Preuzimanje i instalacija APK-a

#### Najlakše: Preuzimanje gotovog APK-a (javno, bez naloga)
1. Otvori stranicu **[Releases](https://github.com/nenadr73/call-sms-calendar/releases/latest)**.
2. Preuzmi fajl **`CallSmsToCalendar-v*.apk`** direktno na telefon i instaliraj ga.

> **Direktan update bez deinstalacije:** Repozitorijum koristi fiksni `app/debug.keystore` i automatski povećava `versionCode` / `versionName`, pa se svaka nova verzija instalira direktno preko postojeće bez gubitka podešavanja i dozvola.

#### Kako objaviti novu javnu verziju (za autora)
Dovoljno je da napraviš i push-uješ git tag u formatu `v*` (npr. `v1.1`):
```bash
git tag v1.1
git push origin v1.1
```
GitHub Actions će automatski napraviti APK i objaviti ga kao javni **Release**.

#### Lokalni build (Android Studio / Gradle)
1. Otvori projekat u Android Studiju (JDK 17, `compileSdk = 35`, `minSdk = 26`).
2. Pokreni **Build → Build Bundle(s) / APK(s) → Build APK(s)** ili iz terminala:
   ```bash
   ./gradlew assembleDebug
   ```
3. Gotov APK nalazi se u `app/build/outputs/apk/debug/app-debug.apk`.

### Podešavanje na telefonu (posebno za Honor / MagicOS)

1. Pokreni aplikaciju i klikni **Dodeli dozvole** (pozivi, SMS, kontakti, kalendar).
2. Izaberi ciljni **Google kalendar** (preporuka: namenski pomoćni kalendar, npr. `Calls&Messages`).
3. Za pouzdan pozadinski rad na Honor MagicOS uređajima (dugme **Optimizacija** u aplikaciji):
   - **Podešavanja → Baterija → Pokretanje aplikacija** → isključi *Automatski* za ovu aplikaciju i uključi sva 3 prekidača (*Automatsko pokretanje*, *Sekundarno pokretanje*, *Pokretanje u pozadini*).
   - **Optimizacija baterije** → postavi na *Ne dozvoli*.
   - U pregledu nedavnih aplikacija (*Recents*) prevuci karticu nadole da zaključaš aplikaciju.

### Rešavanje čestih problema

- **Događaji se vide u lokalnom (Honor) kalendaru, ali ne i u Google Kalendaru:**
  - Proveri u dijagnostici da li pored kalendara piše `sync=1`.
  - Ako je sistemska sinhronizacija Androida zaglavljena (*Podešavanja → Nalozi → Google → Sinhronizacija naloga → Kalendar* stoji na starom datumu), resetuj sistemsku bazu:
    **Podešavanja → Aplikacije → Prikaži sistemske procese → Memorija kalendara (`Calendar Storage`) → Memorija → Obriši podatke**, pa ponovo pokreni sinhronizaciju Google naloga.
- **Neke poruke ili pozivi se ne pojavljuju:**
  - Aplikacija čita standardne sistemske baze (`CallLog` i `Telephony.Sms`). RCS poruke (Google Messages *Ćaskanje*) i VoIP pozivi (Viber, WhatsApp) ne upisuju se u klasičnu SMS/CallLog bazu pa ih aplikacija ne vidi.

---

<a id="english"></a>
## 🇬🇧 English

A lightweight Android (Kotlin) app that automatically logs incoming, outgoing, missed, and rejected phone calls, as well as incoming and outgoing SMS messages, into any selected Google Calendar on your device — with no external servers, third-party accounts, or OAuth/API setup required.

### Features

- **Call logging:** records incoming (`📞`), outgoing (`📤`), missed (`❌`), and rejected (`🚫`) calls with exact call duration (or 5 minutes for missed/rejected calls) and contact names resolved from your address book.
- **SMS logging:** records received and sent SMS messages (`💬`), with an option to include the full message body in the calendar event description.
- **Target calendar picker:** supports any writable calendar on the phone (prioritizing Google calendars), flags `[SYNC OFF]` calendars, automatically enables `SYNC_EVENTS = 1`, and includes a **Refresh** button.
- **Configurable lookback window (1–365 days):** quick presets (`7d`, `30d`, `90d`) or custom day count.
- **Google Calendar rate-limit protection:** syncs **newest events first** (`DATE DESC`) and caps each run at **30 events per sync** so large historical backfills never jam Android's Google Calendar Sync Adapter. Older history catches up automatically over subsequent sync cycles.
- **Smart deduplication:** prevents duplicate entries using `[log_id:...]` tags, a `DELETED = 0` filter, and a 10-second deduplication window for Dual-SIM duplicate SMS messages.
- **Automatic background sync:** a `BroadcastReceiver` triggers sync after calls end and SMS messages arrive, while `WorkManager` runs periodic catch-up syncs every 15 minutes (including after device reboot).
- **Built-in diagnostics:** keeps up to **500 lines** of sync history (`[Ručno]`, `[Otvaranje]`, `[Pozadina]`) with detailed counts, read-back verification, and a clear-log button.

### Download & Installation

#### Easiest: Download the prebuilt APK (public, no account needed)
1. Open the **[Releases](https://github.com/nenadr73/call-sms-calendar/releases/latest)** page.
2. Download **`CallSmsToCalendar-v*.apk`** directly onto your Android phone and install it.

> **In-place updates without uninstalling:** The repository uses a fixed `app/debug.keystore` and auto-increments `versionCode` / `versionName`, so future updates install cleanly over the existing app without losing settings or permissions.

#### Publishing a new public release (for maintainers)
Create and push a `v*` git tag (e.g. `v1.1`):
```bash
git tag v1.1
git push origin v1.1
```
GitHub Actions will automatically build the APK and publish it as a public **Release**.

#### Local build (Android Studio / Gradle)
1. Open the project in Android Studio (JDK 17, `compileSdk = 35`, `minSdk = 26`).
2. Run **Build → Build Bundle(s) / APK(s) → Build APK(s)** or via CLI:
   ```bash
   ./gradlew assembleDebug
   ```
3. The output APK will be at `app/build/outputs/apk/debug/app-debug.apk`.

### Device Setup (especially for Honor / MagicOS)

1. Launch the app and grant all required permissions (Call Log, SMS, Contacts, Calendar).
2. Choose your target **Google Calendar** (recommended: a dedicated secondary calendar such as `Calls&Messages`).
3. For reliable background execution on Honor MagicOS devices (see the **Optimizacija** button in the app):
   - **Settings → Battery → App launch** → disable *Manage automatically* for this app and enable all 3 switches (*Auto-launch*, *Secondary launch*, *Run in background*).
   - **Battery optimization** → set to *Don't allow*.
   - In **Recents**, swipe down on the app card to lock it in memory.

### Troubleshooting

- **Events appear in the local (Honor) calendar, but not in Google Calendar:**
  - Check the diagnostics panel to confirm `sync=1` next to your selected calendar.
  - If Android's system calendar sync is stuck (*Settings → Accounts → Google → Account sync → Calendar* stuck on an old timestamp), clear system calendar storage:
    **Settings → Apps → Show system processes → Calendar Storage → Storage → Clear data**, then re-trigger Google account calendar sync.
- **Some messages or calls are missing:**
  - The app reads Android's standard `CallLog` and `Telephony.Sms` providers. RCS messages (Google Messages *Chat*) and VoIP calls (Viber, WhatsApp) are not stored in the standard SMS/CallLog tables and therefore are not visible to the app.

---

### Project Structure / Struktura projekta

- `app/src/main/java/com/example/callsmstocalendar/MainActivity.kt` — UI, permissions, calendar picker, and diagnostics panel.
- `app/src/main/java/com/example/callsmstocalendar/SyncEngine.kt` — CallLog/SMS queries, deduplication, rate-limit protection (30/sync), `CalendarContract` inserts, and diagnostic logging.
- `app/src/main/java/com/example/callsmstocalendar/SyncWorker.kt` — Periodic and delayed `WorkManager` sync jobs.
- `app/src/main/java/com/example/callsmstocalendar/EventReceiver.kt` — `BroadcastReceiver` for call state changes, incoming SMS, and boot completed.
- `app/src/main/java/com/example/callsmstocalendar/PrefsManager.kt` — Settings persistence and 500-line log history.
- `.github/workflows/build.yml` — Automated GitHub Actions APK build and public Release publishing.
