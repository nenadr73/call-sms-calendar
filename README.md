# Call & SMS Kalendar

Lagana Android (Kotlin) aplikacija za automatsko beleženje dolaznih, odlaznih, propuštenih i odbijenih poziva, kao i dolaznih i odlaznih SMS poruka u izabrani Google kalendar na telefonu — bez eksternih servera, naloga trećih strana ili složenih API podešavanja.

---

## Funkcionalnosti

- **Pozivi:** beleži dolazne (`📞`), odlazne (`📤`), propuštene (`❌`) i odbijene (`🚫`) pozive, sa tačnim trajanjem razgovora (odnosno 5 min za propuštene/odbijene) i imenom kontakta iz imenika.
- **SMS poruke:** beleži primljene i poslate SMS poruke (`💬`), uz opciju uključivanja kompletnog teksta poruke u opis događaja.
- **Izbor ciljnog kalendara:** podržava bilo koji upisivi kalendar na telefonu (prioritet imaju Google kalendari), sa oznakom `[SYNC OFF]` ako je sinhronizacija isključena, automatskim uključivanjem `SYNC_EVENTS = 1` i dugmetom **Osveži**.
- **Period provere unazad (1–365 dana):** brzi tasteri (`7d`, `30d`, `90d`) ili ručni unos broja dana.
- **Zaštita od Google Calendar rate-limita:** sinhronizuje **najnovije događaje prvo** (`DATE DESC`) i upisuje najviše **30 događaja po sinhronizaciji**, kako masovan uvoz istorije ne bi zaglavio Androidov Google Calendar Sync Adapter. Stariji događaji se automatski dopunjuju u sledećim ciklusima.
- **Pametna deduplikacija:** sprečava dupliranje događaja pomoću `[log_id:...]` oznake, filtera `DELETED = 0` i 10-sekundnog prozora za Dual-SIM duple SMS poruke.
- **Automatska sinhronizacija u pozadini:** `BroadcastReceiver` okida sinhronizaciju po završetku poziva i prijemu SMS-a, dok `WorkManager` radi periodičnu sinhronizaciju na svakih 15 minuta (uključujući i nakon restarta telefona).
- **Ugrađena dijagnostika:** čuva istoriju do **500 redova** (`[Ručno]`, `[Otvaranje]`, `[Pozadina]`), sa detaljnim brojačima, proverom upisa u bazu i dugmetom za brisanje loga.

---

## Preuzimanje i instalacija APK-a

### Najlakše: Preuzimanje gotovog APK-a (javno, bez naloga)
1. Otvori stranicu **[Releases](https://github.com/nenadr73/call-sms-calendar/releases/latest)**.
2. Preuzmi fajl **`CallSmsToCalendar-v*.apk`** direktno na telefon i instaliraj ga.

> **Direktan update bez deinstalacije:** Repozitorijum koristi fiksni `app/debug.keystore` i automatski povećava `versionCode` / `versionName`, pa se svaka nova verzija instalira direktno preko postojeće bez gubitka podešavanja i dozvola.

### Kako objaviti novu javnu verziju (za autora)
Dovoljno je da napraviš i push-uješ git tag u formatu `v*` (npr. `v1.1`):
```bash
git tag v1.1
git push origin v1.1
```
GitHub Actions će automatski napraviti APK i objaviti ga kao javni **Release**.

### Lokalni build (Android Studio / Gradle)
1. Otvori projekat u Android Studiju (JDK 17, `compileSdk = 35`, `minSdk = 26`).
2. Pokreni **Build → Build Bundle(s) / APK(s) → Build APK(s)** ili iz terminala:
   ```bash
   ./gradlew assembleDebug
   ```
3. Gotov APK nalazi se u `app/build/outputs/apk/debug/app-debug.apk`.

---

## Podešavanje na telefonu (posebno za Honor / MagicOS)

1. Pokreni aplikaciju i klikni **Dodeli dozvole** (pozivi, SMS, kontakti, kalendar).
2. Izaberi ciljni **Google kalendar** (preporuka: namenski pomoćni kalendar, npr. `Calls&Messages`).
3. Za pouzdan pozadinski rad na Honor MagicOS uređajima (dugme **Optimizacija** u aplikaciji):
   - **Podešavanja → Baterija → Pokretanje aplikacija** → isključi *Automatski* za ovu aplikaciju i uključi sva 3 prekidača (*Automatsko pokretanje*, *Sekundarno pokretanje*, *Pokretanje u pozadini*).
   - **Optimizacija baterije** → postavi na *Ne dozvoli*.
   - U pregledu nedavnih aplikacija (*Recents*) prevuci karticu nadole da zaključaš aplikaciju.

---

## Rešavanje čestih problema

- **Događaji se vide u lokalnom (Honor) kalendaru, ali ne i u Google Kalendaru:**
  - Proveri u dijagnostici da li pored kalendara piše `sync=1`.
  - Ako je sistemska sinhronizacija Androida zaglavljena (*Podešavanja → Nalozi → Google → Sinhronizacija naloga → Kalendar* stoji na starom datumu), resetuj sistemsku bazu:
    **Podešavanja → Aplikacije → Prikaži sistemske procese → Memorija kalendara (`Calendar Storage`) → Memorija → Obriši podatke**, pa ponovo pokreni sinhronizaciju Google naloga.
- **Neke poruke ili pozivi se ne pojavljuju:**
  - Aplikacija čita standardne sistemske baze (`CallLog` i `Telephony.Sms`). RCS poruke (Google Messages *Ćaskanje*) i VoIP pozivi (Viber, WhatsApp) ne upisuju se u klasičnu SMS/CallLog bazu pa ih aplikacija ne vidi.

---

## Struktura projekta

- `app/src/main/java/com/example/callsmstocalendar/MainActivity.kt` — UI, dozvole, izbor kalendara i prikaz dijagnostike.
- `app/src/main/java/com/example/callsmstocalendar/SyncEngine.kt` — čitanje poziva/SMS-a, deduplikacija, rate-limit zaštita (30/sync), upis u `CalendarContract` i dijagnostički log.
- `app/src/main/java/com/example/callsmstocalendar/SyncWorker.kt` — periodični i odloženi `WorkManager` zadaci.
- `app/src/main/java/com/example/callsmstocalendar/EventReceiver.kt` — `BroadcastReceiver` za pozive, SMS i restart uređaja.
- `app/src/main/java/com/example/callsmstocalendar/PrefsManager.kt` — čuvanje podešavanja i 500-linijske istorije loga.
- `.github/workflows/build.yml` — automatski GitHub Actions build debug APK-a.
