# Call & SMS Kalendar

Lagana Android (Kotlin) aplikacija za beleženje dolaznih, odlaznih i propuštenih poziva, kao i dolaznih/odlaznih SMS poruka u izabrani Google kalendar na telefonu.

## Kako napraviti APK

### Opcija 1: GitHub Actions (bez instaliranja ičega na računar)
1. Napravi novi repozitorijum na GitHub-u i otpremi sav sadržaj ovog foldera.
2. Otvori tab **Actions** na GitHub-u i sačekaj da se završi workflow `Build Android APK` (ili ga pokreni ručno na *Run workflow*).
3. Preuzmi `CallSmsToCalendar-APK` iz sekcije **Artifacts** i instaliraj `.apk` na telefon.

### Opcija 2: Android Studio
1. Otvori ovaj folder u Android Studiju.
2. Sačekaj da Gradle preuzme zavisnosti.
3. Klikni **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
